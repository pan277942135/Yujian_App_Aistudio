package com.yujian.ai.waterlight.orbv3.host

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import android.view.TextureView
import com.yujian.ai.waterlight.orbv3.config.AIOrbConfig
import com.yujian.ai.waterlight.orbv3.config.OrbSceneMode
import com.yujian.ai.waterlight.orbv3.scene.AIOrbScene
import com.yujian.ai.waterlight.orbv3.scene.AIOrbTelemetry
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production carrier for the migrated Orb V3 kernel: an **OpenGL ES 3.0 `TextureView`**.
 *
 * Why not `GLSurfaceView`: the recognition page already composes its photo + perimeter inside a
 * `TextureView` (`RecognitionPerimeterTextureView`). A `TextureView` is a regular View, so it takes
 * part in normal View alpha/blending and needs no `setZOrderOnTop`; a `SurfaceView` would fight the
 * Compose hierarchy for Z order and could not be alpha-blended onto the photo.
 *
 * The ES3 context is created here and never shared with the production ES2 host
 * (`WaterLightGlSupport`) or with the ES2 perimeter overlay — no cross-context texture sharing, no
 * mutation of existing code.
 *
 * Feed it by setting [AIOrbConfig.compositeOverExternalPhoto] = true so the kernel emits
 * premultiplied alpha over an empty (alpha 0) frame; the photo below shows through untouched.
 */
class OrbV3TextureView @JvmOverloads constructor(
    context: Context,
    mode: OrbSceneMode = OrbSceneMode.ORB_ONLY,
    initialConfig: AIOrbConfig = AIOrbConfig.Default,
) : TextureView(context), TextureView.SurfaceTextureListener {

    private val worker = HandlerThread("OrbV3Gles3").apply { start() }
    private val handler = Handler(worker.looper)
    private val running = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var surface: Surface? = null
    private var initialized = false
    private var lastWidth = 0
    private var lastHeight = 0

    @Volatile
    private var surfaceEpoch = 0L

    /** Latest telemetry pushed by the kernel, for receipts and debug HUDs. */
    @Volatile
    var latestTelemetry: AIOrbTelemetry = AIOrbTelemetry()
        private set

    @Volatile
    var frameCount: Long = 0L
        private set

    /** Frames that actually reached the surface via eglSwapBuffers (independent of telemetry rate). */
    @Volatile
    var drawnFrames: Long = 0L
        private set

    @Volatile
    var glVendor: String = "PENDING"
        private set

    @Volatile
    var glRenderer: String = "PENDING"
        private set

    @Volatile
    var glVersion: String = "PENDING"
        private set

    @Volatile
    var max3dTextureSize: Int = 0
        private set

    @Volatile
    var volumeTextureId: Int = 0
        private set

    @Volatile
    var lastEglError: Int = 0
        private set

    /** `GL_TEXTURE_2D` handle of the host photo used as the refraction source (0 = none). */
    @Volatile
    var photoTextureId: Int = 0
        private set

    private var pendingPhoto: android.graphics.Bitmap? = null

    /** Last photo handed in, kept so a viewport resize can re-fit the refraction source. */
    private var uploadedSource: android.graphics.Bitmap? = null

    /**
     * Milliseconds between frames. Raise it to give the CPU back to competing work such as ONNX
     * inference; the Orb degrades in smoothness, never in correctness.
     */
    @Volatile
    var frameIntervalMs: Long = FRAME_INTERVAL_MS

    private val scene = AIOrbScene(
        // G07: the recognition page can only afford a handful of frames (ONNX owns the CPU), so the
        // simulation is primed to the settled state instead of presenting launch-frame 1.
        initialConfig = initialConfig.copy(
            sceneMode = mode,
            primeSimTimeSec = initialConfig.primeSimTimeSec.takeIf { it > 0.0 } ?: PRIME_SIM_TIME_SEC,
        ),
        assetManager = context.applicationContext.assets,
        onTelemetryUpdated = { telemetry ->
            latestTelemetry = telemetry
            frameCount += 1L
        },
    )

    init {
        // Transparent participation in View composition: WITHOUT this the surface is treated as
        // opaque and the photo underneath is replaced by black.
        isOpaque = false
        surfaceTextureListener = this
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
        isClickable = false
        Log.i(TAG, "ORBV3_TEXTURE_VIEW=ES3 compositeOverPhoto=${initialConfig.compositeOverExternalPhoto}")
    }

    /** Starts the render loop. Idempotent; call from the host's onResume. */
    fun start() {
        if (released.get() || !running.compareAndSet(false, true)) return
        handler.post(frameLoop)
        Log.i(TAG, "ORBV3_RENDER_LOOP=START")
    }

    /** Stops rendering without tearing down the ES3 context (surface is kept). */
    fun stop() {
        if (!running.compareAndSet(true, false)) return
        handler.removeCallbacks(frameLoop)
        Log.i(TAG, "ORBV3_RENDER_LOOP=STOP frames=$frameCount")
    }

    /**
     * Supplies the photo that sits underneath the Orb, used as the glass shell's refraction source.
     * Safe to call before the GL context exists: the bitmap is parked and uploaded on init.
     */
    fun submitPhoto(bitmap: android.graphics.Bitmap) {
        handler.post {
            pendingPhoto = bitmap
            if (initialized) uploadPendingPhoto()
        }
    }

    /**
     * The kernel samples the refraction source with viewport UVs (`gl_FragCoord / viewportSize`),
     * i.e. "whatever is behind this pixel". To refract the recognition photo faithfully the texture
     * must therefore be the photo **cover-fitted to the viewport** and **vertically flipped**,
     * because `GLUtils.texImage2D` uploads bitmap row 0 to `v = 0` (texture bottom) while the
     * photo's row 0 is its top. Uploading the raw bitmap left the Orb refracting an upside-down,
     * mis-scaled image, which is why the sphere read as a flat colour blob.
     */
    private fun buildRefractionSource(
        bitmap: android.graphics.Bitmap,
        viewWidth: Int,
        viewHeight: Int,
    ): android.graphics.Bitmap {
        if (viewWidth <= 0 || viewHeight <= 0) return bitmap
        val out = android.graphics.Bitmap.createBitmap(viewWidth, viewHeight, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val scale = maxOf(viewWidth.toFloat() / bitmap.width, viewHeight.toFloat() / bitmap.height)
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        val dst = android.graphics.RectF(
            (viewWidth - drawWidth) / 2f,
            (viewHeight - drawHeight) / 2f,
            (viewWidth + drawWidth) / 2f,
            (viewHeight + drawHeight) / 2f,
        )
        // Flip about the horizontal axis so the uploaded texture is upright in GL texture space.
        canvas.save()
        canvas.scale(1f, -1f, 0f, viewHeight.toFloat())
        canvas.drawBitmap(bitmap, null, dst, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        return out
    }

    private fun uploadPendingPhoto() {
        val source = pendingPhoto ?: return
        if (photoTextureId == 0) {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            photoTextureId = ids[0]
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, photoTextureId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        // Cover-fit to this viewport and flip once, then upload. Sampling then matches screen UVs.
        val bitmap = buildRefractionSource(source, width, height)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, photoTextureId)
        android.opengl.GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        scene.externalPhotoTextureId = photoTextureId
        pendingPhoto = null
        uploadedSource = source
        Log.i(TAG, "ORBV3_PHOTO_TEXTURE_UPLOADED id=$photoTextureId src=${source.width}x${source.height} " +
            "fitted=${bitmap.width}x${bitmap.height}")
    }

    /** Releases the ES3 context, the window surface and the GL thread. Terminal. */
    fun release() {
        if (!released.compareAndSet(false, true)) return
        running.set(false)
        handler.removeCallbacks(frameLoop)
        handler.post {
            scene.release()
            releaseGl()
            worker.quitSafely()
            Log.i(TAG, "ORBV3_RELEASE=DONE")
        }
    }

    private val frameLoop = object : Runnable {
        override fun run() {
            if (!running.get() || released.get()) return
            drawFrame()
            handler.postDelayed(this, frameIntervalMs.coerceAtLeast(1L))
        }
    }

    private fun drawFrame() {
        val texture = surfaceTexture ?: return
        if (!isAvailable || width <= 0 || height <= 0) return
        val epoch = surfaceEpoch
        if (!initialized) {
            if (!initGl(texture, epoch)) return
        }
        if (width != lastWidth || height != lastHeight) {
            lastWidth = width
            lastHeight = height
            scene.onSurfaceChanged(null, width, height)
            // The refraction source is fitted to the viewport, so a resize invalidates it.
            if (uploadedSource != null) {
                pendingPhoto = uploadedSource
                uploadPendingPhoto()
            }
        }
        scene.onDrawFrame(null)
        volumeTextureId = scene.volumeTextureId
        val swapped = EGL14.eglSwapBuffers(display, eglSurface)
        lastEglError = EGL14.eglGetError()
        if (swapped) {
            drawnFrames += 1L
        } else {
            Log.w(TAG, "ORBV3_SWAP=FAIL eglError=0x${lastEglError.toString(16)}")
        }
    }

    private fun initGl(texture: SurfaceTexture, epoch: Long): Boolean {
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return failInit("DISPLAY")
            if (!EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 0)) return failInit("INITIALIZE")

            val attrs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                // Alpha is mandatory: the kernel writes premultiplied alpha so the photo shows through.
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val num = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, num, 0) || num[0] == 0) {
                return failInit("CONFIG")
            }
            val config = configs[0] ?: return failInit("CONFIG_EMPTY")

            eglContext = EGL14.eglCreateContext(
                display,
                config,
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE),
                0,
            )
            if (eglContext == EGL14.EGL_NO_CONTEXT) return failInit("CONTEXT")

            surface = Surface(texture)
            eglSurface = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return failInit("WINDOW_SURFACE")
            if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) return failInit("MAKE_CURRENT")

            // Capture the real driver strings before any scene work so a failure here is attributable.
            glVendor = GLES30.glGetString(GLES30.GL_VENDOR) ?: "UNKNOWN"
            glRenderer = GLES30.glGetString(GLES30.GL_RENDERER) ?: "UNKNOWN"
            glVersion = GLES30.glGetString(GLES30.GL_VERSION) ?: "UNKNOWN"
            val max3d = IntArray(1)
            GLES30.glGetIntegerv(GLES30.GL_MAX_3D_TEXTURE_SIZE, max3d, 0)
            max3dTextureSize = max3d[0]

            scene.onSurfaceCreated(null, null)
            initialized = true
            uploadPendingPhoto()
            Log.i(
                TAG,
                "ORBV3_GL_INIT=PASS vendor=$glVendor renderer=$glRenderer version=$glVersion " +
                    "max3d=$max3dTextureSize epoch=$epoch",
            )
            return true
        } catch (error: Throwable) {
            Log.e(TAG, "ORBV3_GL_INIT=FAIL", error)
            return failInit(error.javaClass.simpleName)
        }
    }

    private fun failInit(reason: String): Boolean {
        Log.e(TAG, "ORBV3_GL_INIT=FAIL reason=$reason eglError=0x${EGL14.eglGetError().toString(16)}")
        releaseGl()
        return false
    }

    private fun releaseGl() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
            EGL14.eglTerminate(display)
        }
        surface?.release()
        surface = null
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        display = EGL14.EGL_NO_DISPLAY
        initialized = false
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        surfaceEpoch += 1
        Log.i(TAG, "ORBV3_SURFACE_AVAILABLE ${width}x${height} epoch=$surfaceEpoch")
        start()
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        Log.i(TAG, "ORBV3_SURFACE_RESIZED ${width}x${height}")
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        // The GL surface wraps a Surface around this texture; drop it before the framework frees it.
        handler.post {
            running.set(false)
            releaseGl()
        }
        Log.i(TAG, "ORBV3_SURFACE_DESTROYED")
        return true
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

    override fun onDetachedFromWindow() {
        stop()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val TAG = "OrbV3TextureView"
        const val FRAME_INTERVAL_MS = 16L
        /**
         * Simulation seconds fast-forwarded before the first frame. Chosen off-beat (not a whole
         * multiple of the fluid / caustics periods) so the primed Orb does not sit on a repeating
         * phase boundary. The whole point is that the settled silhouette — fluid bowl, meniscus,
         * caustics and the five resident ribbons — exists on frame one.
         */
        const val PRIME_SIM_TIME_SEC = 6.5
        /** `EGL_OPENGL_ES3_BIT_KHR` (0x0040); not exposed by android.opengl.EGL14. */
        const val EGL_OPENGL_ES3_BIT = 0x40
    }
}