package com.example.waterworld.host

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.foundation.layout.Box
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.waterworld.WaterWorldAssetStaging
import com.example.waterworld.WaterWorldMotionEvaluator
import com.example.waterworld.WaterWorldStaticRenderer
import com.example.waterworld.WaterWorldRenderGraph
import com.yujian.ai.ui.identify.RecognitionImageTransform
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

private const val TAG = "Tab3WaterWorld"
private const val RENDERER_VERSION = "water-world-v2.1-production-host-r01"
private const val UPSTREAM_SOURCE_COMMIT = "da0e3ce155172a981507ede1b6a073b550ba3a44"

/** Production carrier for the four-fish Water World renderer on the recognition photo. */
@Composable
fun WaterWorldProductionOrb(
    bitmap: Bitmap,
    photoTransform: RecognitionImageTransform,
    orbCenterPx: Offset,
    orbCoreDiameterPx: Float,
    renderingActive: Boolean,
    sessionId: String,
    attemptId: String,
    photoSha256: String,
    modifier: Modifier = Modifier,
    onLegacyFallbackRequired: (Map<String, Any?>) -> Unit,
    onFirstFramePresented: (Map<String, Any?>) -> Unit,
    onDiagnostic: (String, Map<String, Any?>) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val sceneSidePx = WaterWorldCompositeAlpha.sceneSideForOrbCoreDiameter(orbCoreDiameterPx)
    val sceneSize = with(density) { sceneSidePx.toDp() }
    val sceneLeft = with(density) {
        WaterWorldCompositeAlpha.sceneOriginXForOrbCenter(orbCenterPx.x, sceneSidePx).toDp()
    }
    val sceneTop = with(density) {
        WaterWorldCompositeAlpha.sceneOriginYForOrbCenter(orbCenterPx.y, sceneSidePx).toDp()
    }
    val photoCrop = remember(bitmap, photoTransform, sceneSidePx, orbCenterPx) {
        cropUnderlay(bitmap, photoTransform, orbCenterPx.x, orbCenterPx.y, sceneSidePx)
    }
    val latestFirstFrame = rememberUpdatedState(onFirstFramePresented)
    val latestDiagnostic = rememberUpdatedState(onDiagnostic)
    val latestLegacyFallback = rememberUpdatedState(onLegacyFallbackRequired)
    val identityKey = "$sessionId|$attemptId|$photoSha256"
    val view = remember(context, identityKey) {
        WaterWorldProductionTextureView(
            context = context,
            sessionId = sessionId,
            attemptId = attemptId,
            photoSha256 = photoSha256,
            onLegacyFallbackRequired = { payload -> latestLegacyFallback.value(payload) },
            onFirstFramePresented = { payload -> latestFirstFrame.value(payload) },
            onDiagnostic = { event, payload -> latestDiagnostic.value(event, payload) },
        )
    }
    Box(modifier) {
        AndroidView(
            factory = { view },
            modifier = Modifier.offset(x = sceneLeft, y = sceneTop).size(sceneSize),
            update = {
                it.submitPhoto(bitmap, photoCrop)
                it.setRenderingActive(renderingActive)
            },
        )
    }

    DisposableEffect(view, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> view.setHostResumed(true)
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> view.setHostResumed(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        view.setHostResumed(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            view.release()
        }
    }
}

private fun cropUnderlay(
    bitmap: Bitmap,
    transform: RecognitionImageTransform,
    centerX: Float,
    centerY: Float,
    sidePx: Float,
): Rect {
    val validScale = transform.scale.takeIf { it.isFinite() && it > 0f } ?: 1f
    val requestedSide = (sidePx / validScale).roundToInt().coerceAtLeast(1)
    val side = requestedSide.coerceAtMost(minOf(bitmap.width, bitmap.height))
    val sourceCenterX = ((centerX - transform.translationX) / validScale).roundToInt()
    val sourceCenterY = ((centerY - transform.translationY) / validScale).roundToInt()
    val left = (sourceCenterX - side / 2).coerceIn(0, bitmap.width - side)
    val top = (sourceCenterY - side / 2).coerceIn(0, bitmap.height - side)
    return Rect(left, top, left + side, top + side)
}

private class WaterWorldProductionTextureView(
    context: Context,
    private val sessionId: String,
    private val attemptId: String,
    private val photoSha256: String,
    private val onLegacyFallbackRequired: (Map<String, Any?>) -> Unit,
    private val onFirstFramePresented: (Map<String, Any?>) -> Unit,
    private val onDiagnostic: (String, Map<String, Any?>) -> Unit,
) : TextureView(context), TextureView.SurfaceTextureListener {
    private val glThread = HandlerThread("Tab3WaterWorldGL").apply { start() }
    private val glHandler = Handler(glThread.looper)
    private val stagingExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Tab3WaterWorldAssets").apply { isDaemon = true }
    }
    private val released = AtomicBoolean(false)
    private val firstFrameReported = AtomicBoolean(false)

    @Volatile private var hostResumed = false
    @Volatile private var renderingActive = true
    @Volatile private var assetsReady = false
    @Volatile private var terminalRenderFailure = false
    @Volatile private var photoBitmap: Bitmap? = null
    @Volatile private var photoCropRect: Rect? = null
    private var stagedScene: WaterWorldAssetStaging.StagedScene? = null
    @Volatile private var surfaceTextureRef: SurfaceTexture? = null
    private var surface: Surface? = null
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var renderer: WaterWorldStaticRenderer? = null
    private var photoTextureId = 0
    private var compositeProgram = 0
    private var surfaceWidth = 0
    private var surfaceHeight = 0
    private var frameSequence = 0L
    private var renderLoopQueued = false
    private var sceneReady = false
    private var coreReady = false
    private var sceneStartedNs = 0L
    private var glVendor = "PENDING"
    private var glRenderer = "PENDING"
    private var glVersion = "PENDING"
    private var fishCount = 0
    private var residentCount = 0
    private var renderPassCount = 0
    private var lastFrameDurationMs = 0.0
    private var lastFailureCode: String? = null
    private var lastFailureAtNs = 0L

    init {
        isOpaque = false
        surfaceTextureListener = this
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
        isClickable = false
        emit("TAB3_WATERWORLD_HOST_INIT", mapOf(
            "assetRoot" to WaterWorldAssetStaging.DEFAULT_ASSET_ROOT_PATH,
            "stagingState" to "STARTED",
        ))
        notifyLegacyFallbackRequired("HOST_INITIALIZING")
        stagingExecutor.execute {
            try {
                val staged = WaterWorldAssetStaging.stageAndLoad(context, isCancelled = { released.get() })
                if (released.get()) return@execute
                val assetTreeSha = validateAssetProvenance(staged.rootDir)
                stagedScene = staged
                assetsReady = true
                emit("TAB3_SCENE_BINDINGS_READY", mapOf(
                    "stagingState" to "ASSETS_STAGED",
                    "stagingElapsedMs" to staged.stagingElapsedMs,
                    "bindingCount" to staged.scene.bindings.size,
                    "assetTreeSha256" to assetTreeSha,
                ))
                glHandler.post(::tryInitializeScene)
            } catch (failure: Throwable) {
                if (!released.get()) failTerminal("ASSET_STAGE_${failure.javaClass.simpleName}")
            }
        }
    }

    fun submitPhoto(bitmap: Bitmap, crop: Rect) {
        if (photoBitmap === bitmap && photoCropRect == crop) return
        photoBitmap = bitmap
        photoCropRect = Rect(crop)
        glHandler.post {
            try {
                if (eglContext != EGL14.EGL_NO_CONTEXT && uploadPhotoTexture()) {
                    renderer?.setExternalPhotoTexture(photoTextureId)
                    emitPhotoTextureBound()
                }
                scheduleFrame()
            } catch (failure: Throwable) {
                failTerminal("PHOTO_TEXTURE_UPLOAD_${failure.javaClass.simpleName}")
            }
        }
    }

    fun setHostResumed(resumed: Boolean) {
        hostResumed = resumed
        glHandler.post {
            if (resumed) scheduleFrame()
            else {
                glHandler.removeCallbacks(frameLoop)
                renderLoopQueued = false
            }
        }
    }

    fun setRenderingActive(active: Boolean) {
        renderingActive = active
        glHandler.post {
            if (active) scheduleFrame()
            else {
                glHandler.removeCallbacks(frameLoop)
                renderLoopQueued = false
            }
        }
    }

    override fun onSurfaceTextureAvailable(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        if (released.get()) return
        surfaceTextureRef = surfaceTexture
        surfaceWidth = width
        surfaceHeight = height
        glHandler.post {
            try {
                if (assetsReady) terminalRenderFailure = false
                createEgl(surfaceTexture)
                tryInitializeScene()
                scheduleFrame()
            } catch (failure: Throwable) {
                failTerminal("GL_CONTEXT_${failure.javaClass.simpleName}")
                releaseEgl()
            }
        }
    }

    override fun onSurfaceTextureSizeChanged(surfaceTexture: SurfaceTexture, width: Int, height: Int) {
        surfaceWidth = width
        surfaceHeight = height
        glHandler.post {
            if (eglContext != EGL14.EGL_NO_CONTEXT) GLES30.glViewport(0, 0, width, height)
            scheduleFrame()
        }
    }

    override fun onSurfaceTextureDestroyed(surfaceTexture: SurfaceTexture): Boolean {
        hostResumed = false
        if (released.get()) {
            if (surfaceTextureRef === surfaceTexture) surfaceTextureRef = null
            // The host is already releasing; let TextureView release this SurfaceTexture.
            return true
        }
        notifyLegacyFallbackRequired("SURFACE_DESTROYED")
        glHandler.removeCallbacks(frameLoop)
        renderLoopQueued = false
        val cleanupPosted = glHandler.post {
            releaseEgl()
            runCatching { surfaceTexture.release() }
            if (surfaceTextureRef === surfaceTexture) surfaceTextureRef = null
        }
        if (!cleanupPosted) {
            runCatching { surfaceTexture.release() }
            if (surfaceTextureRef === surfaceTexture) surfaceTextureRef = null
        }
        // TextureView callbacks run on the UI thread. Release asynchronously and retain ownership
        // here so a slow GL teardown cannot block photo/recognition state transitions.
        return false
    }

    override fun onSurfaceTextureUpdated(surfaceTexture: SurfaceTexture) = Unit

    fun release() {
        if (!released.compareAndSet(false, true)) return
        hostResumed = false
        stagingExecutor.shutdownNow()
        glHandler.removeCallbacks(frameLoop)
        val cleanupPosted = glHandler.post {
            glHandler.removeCallbacks(frameLoop)
            releaseEgl()
            val texture = surfaceTextureRef
            surfaceTextureRef = null
            runCatching { texture?.release() }
            emit("TAB3_HOST_RELEASED", mapOf("frameSequence" to frameSequence))
            glThread.quitSafely()
        }
        if (!cleanupPosted) {
            val texture = surfaceTextureRef
            surfaceTextureRef = null
            runCatching { texture?.release() }
            glThread.quitSafely()
        }
    }

    private fun createEgl(texture: SurfaceTexture) {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) return
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "EGL_DISPLAY_UNAVAILABLE" }
        val major = IntArray(1)
        val minor = IntArray(1)
        check(EGL14.eglInitialize(eglDisplay, major, 0, minor, 0)) { "EGL_INITIALIZE_FAILED" }
        val configAttrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(eglDisplay, configAttrs, 0, configs, 0, 1, count, 0) && count[0] > 0) {
            "EGL_RGBA8888_ES3_CONFIG_UNAVAILABLE"
        }
        val eglConfig = checkNotNull(configs[0])
        val alphaBits = IntArray(1)
        check(EGL14.eglGetConfigAttrib(eglDisplay, eglConfig, EGL14.EGL_ALPHA_SIZE, alphaBits, 0) && alphaBits[0] >= 8) {
            "EGL_ALPHA_CHANNEL_UNAVAILABLE:${alphaBits[0]}"
        }
        eglContext = EGL14.eglCreateContext(
            eglDisplay, eglConfig, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
        )
        check(eglContext != EGL14.EGL_NO_CONTEXT) { "EGL_ES3_CONTEXT_CREATE_FAILED" }
        surface = Surface(texture)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, eglConfig, surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "EGL_WINDOW_SURFACE_CREATE_FAILED" }
        check(EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) { "EGL_MAKE_CURRENT_FAILED" }
        glVendor = GLES30.glGetString(GLES30.GL_VENDOR).orEmpty()
        glRenderer = GLES30.glGetString(GLES30.GL_RENDERER).orEmpty()
        glVersion = GLES30.glGetString(GLES30.GL_VERSION).orEmpty()
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        compositeProgram = linkProgram(COMPOSITE_VERTEX_SHADER, COMPOSITE_FRAGMENT_SHADER)
        emit("TAB3_GL_CONTEXT_READY", mapOf(
            "eglMajor" to major[0], "eglMinor" to minor[0],
            "alphaBits" to alphaBits[0], "surfaceWidth" to surfaceWidth, "surfaceHeight" to surfaceHeight,
        ))
        clearTransparentSurface()
        check(EGL14.eglSwapBuffers(eglDisplay, eglSurface)) { "EGL_INITIAL_TRANSPARENT_SWAP_FAILED" }
        emit("TAB3_TRANSPARENT_SURFACE_READY", mapOf("outsideOrbAlpha" to 0, "transparentFrameSequence" to frameSequence))
        if (uploadPhotoTexture()) emitPhotoTextureBound()
    }

    private fun tryInitializeScene() {
        if (!assetsReady || eglContext == EGL14.EGL_NO_CONTEXT || sceneReady || released.get() || terminalRenderFailure) return
        try {
            val staged = checkNotNull(stagedScene)
            val candidate = WaterWorldStaticRenderer(
                root = staged.rootDir,
                assetManager = context.assets,
                backdropMode = WaterWorldStaticRenderer.BackdropMode.TRANSPARENT_COMPOSITE,
                stagedMotionProfile = staged.profile,
                transitionRuntimeEnabled = false,
            )
            renderer = candidate
            candidate.initialize(staged.scene)
            if (photoTextureId > 0) candidate.setExternalPhotoTexture(photoTextureId)
            val readiness = checkNotNull(renderer).productionSceneReadiness()
            fishCount = readiness.fishObjectCount
            residentCount = readiness.residentGroupCount
            renderPassCount = readiness.renderPassCount
            check(readiness.fishObjectCount == 4 && readiness.fishMeshCount == 4 &&
                readiness.fishMeshTopologies.all { it.vertexCount == 119 && it.indexCount == 576 }
            ) {
                "FOUR_FISH_MESH_CONTRACT:${readiness.fishObjectCount}/${readiness.fishMeshCount}"
            }
            check(readiness.residentGroupCount == 5) { "FIVE_RESIDENT_GROUP_CONTRACT:${readiness.residentGroupCount}" }
            check(readiness.renderPassCount == 11) { "WATER_WORLD_RENDER_GRAPH_CONTRACT:${readiness.renderPassCount}" }
            sceneReady = true
            sceneStartedNs = System.nanoTime()
            emit("TAB3_FISH_MESH_READY", mapOf(
                "fishObjectCount" to readiness.fishObjectCount,
                "fishMeshCount" to readiness.fishMeshCount,
                "fishMeshTopologies" to readiness.fishMeshTopologies.map {
                    mapOf("objectId" to it.objectId, "vertexCount" to it.vertexCount, "indexCount" to it.indexCount)
                },
            ))
            emit("TAB3_RESIDENT_READY", mapOf("residentGroupCount" to readiness.residentGroupCount, "residentDrawCount" to readiness.residentDrawCount))
            emit("TAB3_RENDER_GRAPH_READY", mapOf("renderPassCount" to readiness.renderPassCount))
            emit("TAB3_COMPOSITE_ALPHA_READY", mapOf(
                "eglAlphaBits" to 8,
                "premultipliedAlpha" to true,
                "outsideOrbAlpha" to 0,
                "backdropMode" to "TRANSPARENT_COMPOSITE",
                "glyphRuntimeEnabled" to false,
            ))
            scheduleFrame()
        } catch (failure: Throwable) {
            failTerminal("SCENE_INIT_${failure.javaClass.simpleName}")
            renderer?.release()
            renderer = null
            sceneReady = false
        }
    }

    private val frameLoop = object : Runnable {
        override fun run() {
            renderLoopQueued = false
            if (!hostResumed || released.get() || terminalRenderFailure || eglContext == EGL14.EGL_NO_CONTEXT) return
            if (!renderingActive && firstFrameReported.get()) return
            try {
                tryInitializeScene()
                val activeRenderer = renderer ?: return scheduleFrame(100L)
                if (photoTextureId == 0) {
                    if (uploadPhotoTexture()) {
                        activeRenderer.setExternalPhotoTexture(photoTextureId)
                        emitPhotoTextureBound()
                    } else return scheduleFrame(100L)
                }
                val startNs = System.nanoTime()
                activeRenderer.pollCoreVolumeUpload()
                coreReady = activeRenderer.isCoreVolumeReady
                if (!coreReady) {
                    if (activeRenderer.coreVolumeLifecycleState == com.example.orb.v3.CoreVolumeLifecycleState.CORE_VOLUME_ERROR) {
                        failTerminal("CORE_VOLUME_${activeRenderer.coreVolumeStatusMessage.take(96)}")
                        return
                    }
                    clearTransparentSurface()
                    check(EGL14.eglSwapBuffers(eglDisplay, eglSurface)) { "EGL_SWAP_BUFFERS_FAILED" }
                    scheduleFrame(100L)
                    return
                }
                val nowSeconds = (System.nanoTime() - sceneStartedNs) / 1_000_000_000.0
                val snapshot = WaterWorldMotionEvaluator.evaluate(
                    profile = checkNotNull(stagedScene).profile,
                    timeSeconds = nowSeconds,
                    frameId = frameSequence,
                    randomSeed = checkNotNull(stagedScene).profile.deterministicSeed,
                )
                val receipt = activeRenderer.renderDynamic(
                    snapshot = snapshot,
                    mode = WaterWorldRenderGraph.DiagnosticMode.FINAL_SCENE,
                    includeTransitionOverlay = false,
                )
                check(receipt.optInt("passCount", 0) == 11) { "RENDER_GRAPH_FRAME_PASS_COUNT_MISMATCH" }
                compositeScene(activeRenderer.finalTargetTextureId, activeRenderer.activeOpticalConfig?.sphereCenterPx
                    ?: error("OPTICAL_CONFIG_NOT_READY"), activeRenderer.activeOpticalConfig?.sphereOuterRadiusPx
                    ?: error("ORB_RADIUS_NOT_READY"))
                val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                check(swapped) { "EGL_SWAP_BUFFERS_FAILED" }
                frameSequence += 1L
                val durationMs = (System.nanoTime() - startNs) / 1_000_000.0
                lastFrameDurationMs = durationMs
                val reportedPasses = receipt.optInt("passCount", 0)
                if (frameSequence == 1L || frameSequence % 30L == 0L) {
                    emit("TAB3_FRAME_PRESENTED", mapOf(
                        "frameSequence" to frameSequence,
                        "frameDurationMs" to durationMs,
                        "renderPassCount" to reportedPasses,
                        "coreVolumeReady" to coreReady,
                    ))
                }
                if (hostResumed && !released.get() && coreReady && firstFrameReported.compareAndSet(false, true)) {
                    val suppressionPayload = diagnosticPayload(mapOf(
                        "trigger" to "RGBA_FRAME_SWAPPED_AFTER_FOUR_FISH_AND_FIVE_RESIDENTS_READY",
                    ))
                    val presentedSurface = surfaceTextureRef
                    Handler(context.mainLooper).post {
                        if (!released.get() && firstFrameReported.get() && presentedSurface != null && surfaceTextureRef === presentedSurface) {
                            onFirstFramePresented(suppressionPayload)
                        }
                    }
                }
                scheduleFrame(FRAME_INTERVAL_MS)
            } catch (failure: Throwable) {
                failTerminal("FRAME_${failure.javaClass.simpleName}")
            }
        }
    }

    private fun scheduleFrame(delayMs: Long = 0L) {
        if (!hostResumed || released.get() || terminalRenderFailure || renderLoopQueued || (!renderingActive && firstFrameReported.get())) return
        renderLoopQueued = true
        glHandler.postDelayed(frameLoop, delayMs)
    }

    private fun uploadPhotoTexture(): Boolean {
        val bitmap = photoBitmap ?: return false
        if (bitmap.isRecycled) {
            failTerminal("PHOTO_BITMAP_RECYCLED")
            return false
        }
        val crop = photoCropRect ?: return false
        val validCrop = Rect(crop).apply {
            left = left.coerceIn(0, bitmap.width - 1)
            top = top.coerceIn(0, bitmap.height - 1)
            right = right.coerceIn(left + 1, bitmap.width)
            bottom = bottom.coerceIn(top + 1, bitmap.height)
        }
        val cropBitmap = if (validCrop.left == 0 && validCrop.top == 0 &&
            validCrop.right == bitmap.width && validCrop.bottom == bitmap.height
        ) bitmap else Bitmap.createBitmap(bitmap, validCrop.left, validCrop.top, validCrop.width(), validCrop.height())
        try {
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
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, cropBitmap, 0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            val glError = GLES30.glGetError()
            if (glError != GLES30.GL_NO_ERROR) {
                failTerminal("PHOTO_TEXTURE_GL_ERROR_0x${glError.toString(16)}")
                return false
            }
            return true
        } catch (failure: Throwable) {
            failTerminal("PHOTO_TEXTURE_UPLOAD_${failure.javaClass.simpleName}")
            return false
        } finally {
            if (cropBitmap !== bitmap) cropBitmap.recycle()
        }
    }

    private fun emitPhotoTextureBound() {
        val bitmap = photoBitmap ?: return
        val crop = photoCropRect ?: return
        emit("TAB3_PHOTO_TEXTURE_BOUND", mapOf(
            "textureId" to photoTextureId,
            "sourceWidth" to bitmap.width,
            "sourceHeight" to bitmap.height,
            "cropWidth" to crop.width(),
            "cropHeight" to crop.height(),
            "photoBytesLogged" to false,
        ))
    }

    private fun compositeScene(textureId: Int, center: FloatArray, radius: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(compositeProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(compositeProgram, "uScene"), 0)
        GLES30.glUniform2f(GLES30.glGetUniformLocation(compositeProgram, "uCenter"), center[0], center[1])
        GLES30.glUniform1f(GLES30.glGetUniformLocation(compositeProgram, "uSphereRadius"), radius)
        GLES30.glUniform1f(
            GLES30.glGetUniformLocation(compositeProgram, "uCanvasSize"),
            WaterWorldCompositeAlpha.SCENE_CANVAS_SIZE_PX,
        )
        GLES30.glBindVertexArray(0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "COMPOSITE_ALPHA_GL_ERROR" }
    }

    private fun clearTransparentSurface() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        check(GLES30.glGetError() == GLES30.GL_NO_ERROR) { "TRANSPARENT_SURFACE_CLEAR_FAILED" }
    }

    private fun releaseEgl() {
        runCatching { renderer?.release() }
        renderer = null
        sceneReady = false
        coreReady = false
        if (photoTextureId > 0 && eglDisplay != EGL14.EGL_NO_DISPLAY) {
            GLES30.glDeleteTextures(1, intArrayOf(photoTextureId), 0)
        }
        photoTextureId = 0
        if (compositeProgram > 0 && eglDisplay != EGL14.EGL_NO_DISPLAY) GLES30.glDeleteProgram(compositeProgram)
        compositeProgram = 0
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(eglDisplay, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(eglDisplay, eglContext)
            EGL14.eglTerminate(eglDisplay)
        }
        eglSurface = EGL14.EGL_NO_SURFACE
        eglContext = EGL14.EGL_NO_CONTEXT
        eglDisplay = EGL14.EGL_NO_DISPLAY
        runCatching { surface?.release() }
        surface = null
    }

    private fun emitFailure(errorCode: String) {
        val now = System.nanoTime()
        if (errorCode != lastFailureCode || now - lastFailureAtNs >= 5_000_000_000L) {
            lastFailureCode = errorCode
            lastFailureAtNs = now
            emit("TAB3_RENDER_FAILURE", mapOf("errorCode" to errorCode))
        }
    }

    private fun failTerminal(errorCode: String) {
        terminalRenderFailure = true
        val wasPresented = firstFrameReported.get()
        emitFailure(errorCode)
        if (wasPresented) notifyLegacyFallbackRequired("RENDER_FAILURE:$errorCode")
    }

    private fun notifyLegacyFallbackRequired(reason: String) {
        if (released.get()) return
        firstFrameReported.set(false)
        val event = "TAB3_ORB_LEGACY_RESTORED"
        val payload = diagnosticPayload(mapOf("reason" to reason, "fallbackRequired" to true))
        Log.i(TAG, "$event $payload")
        onDiagnostic(event, payload)
        Handler(context.mainLooper).post {
            if (!released.get()) onLegacyFallbackRequired(payload)
        }
    }

    private fun emit(event: String, extra: Map<String, Any?> = emptyMap()) {
        val payload = diagnosticPayload(extra)
        Log.i(TAG, "$event $payload")
        onDiagnostic(event, payload)
    }

    private fun diagnosticPayload(extra: Map<String, Any?> = emptyMap()): Map<String, Any?> = mapOf(
            "sessionId" to sessionId,
            "attemptId" to attemptId,
            "photoSha256" to photoSha256,
            "rendererVersion" to RENDERER_VERSION,
            "sourceCommit" to com.yujian.ai.waterlight.BuildConfig.SOURCE_REVISION,
            "upstreamSourceCommit" to UPSTREAM_SOURCE_COMMIT,
            "glVendor" to glVendor,
            "glRenderer" to glRenderer,
            "glVersion" to glVersion,
            "surfaceWidth" to surfaceWidth,
            "surfaceHeight" to surfaceHeight,
            "fishCount" to fishCount,
            "residentCount" to residentCount,
            "renderPassCount" to renderPassCount,
            "frameSequence" to frameSequence,
            "frameDurationMs" to lastFrameDurationMs,
            "coreVolumeLifecycleState" to renderer?.coreVolumeLifecycleState?.name,
            "coreVolumeStatus" to renderer?.coreVolumeStatusMessage,
            "errorCode" to "NONE",
        ) + extra

    private fun validateAssetProvenance(root: java.io.File): String {
        val manifestFile = java.io.File(root, "source_provenance.json")
        val manifest = org.json.JSONObject(manifestFile.readText())
        check(manifest.getString("sourceRepository") == "pan277942135/AI-Orb-Demo") {
            "WATER_WORLD_ASSET_SOURCE_REPOSITORY_MISMATCH"
        }
        check(manifest.getString("sourceCommit") == UPSTREAM_SOURCE_COMMIT) {
            "WATER_WORLD_ASSET_SOURCE_COMMIT_MISMATCH"
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val files = manifest.getJSONArray("files")
        check(files.length() == manifest.getInt("assetFileCount")) { "WATER_WORLD_ASSET_FILE_COUNT_MISMATCH" }
        val entries = (0 until files.length()).map { files.getJSONObject(it) }
            .sortedBy { it.getString("path") }
        for (entry in entries) {
            val relativePath = entry.getString("path")
            val file = java.io.File(root, relativePath).canonicalFile
            check(file.path.startsWith(root.canonicalPath + java.io.File.separator) && file.isFile) {
                "WATER_WORLD_ASSET_PATH_INVALID:$relativePath"
            }
            val bytes = file.readBytes()
            val shaBytes = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            val shaHex = shaBytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
            check(shaHex == entry.getString("sha256") && bytes.size == entry.getInt("bytes")) {
                "WATER_WORLD_ASSET_FILE_IDENTITY_MISMATCH:$relativePath"
            }
            digest.update(relativePath.toByteArray(Charsets.UTF_8))
            digest.update(0.toByte())
            digest.update(shaBytes)
        }
        val computed = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        check(computed == manifest.getString("treeSha256")) { "WATER_WORLD_ASSET_TREE_SHA256_MISMATCH" }
        return computed
    }

    private fun linkProgram(vertex: String, fragment: String): Int {
        fun compile(type: Int, source: String): Int {
            val shader = GLES30.glCreateShader(type)
            GLES30.glShaderSource(shader, source)
            GLES30.glCompileShader(shader)
            val status = IntArray(1)
            GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
            check(status[0] == GLES30.GL_TRUE) {
                val log = GLES30.glGetShaderInfoLog(shader)
                GLES30.glDeleteShader(shader)
                "COMPOSITE_SHADER_COMPILE_FAILED:$log"
            }
            return shader
        }
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertex)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragment)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        check(status[0] == GLES30.GL_TRUE) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            "COMPOSITE_PROGRAM_LINK_FAILED:$log"
        }
        return program
    }

    private companion object {
        const val EGL_OPENGL_ES3_BIT = 0x0040
        const val FRAME_INTERVAL_MS = 33L
        const val COMPOSITE_VERTEX_SHADER = """
            #version 300 es
            precision highp float;
            out vec2 vUv;
            void main() {
                vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
                vUv = p * 0.5;
                gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
            }
        """
        const val COMPOSITE_FRAGMENT_SHADER = """
            #version 300 es
            precision highp float;
            in vec2 vUv;
            uniform sampler2D uScene;
            uniform vec2 uCenter;
            uniform float uSphereRadius;
            uniform float uCanvasSize;
            out vec4 fragColor;
            void main() {
                vec3 scene = texture(uScene, vUv).rgb;
                vec2 topLeftPx = vec2(vUv.x, 1.0 - vUv.y) * uCanvasSize;
                float radial = length(topLeftPx - uCenter);
                float sphere = 1.0 - smoothstep(uSphereRadius - ${WaterWorldCompositeAlpha.SPHERE_ALPHA_EDGE_PX}, uSphereRadius + ${WaterWorldCompositeAlpha.SPHERE_ALPHA_EDGE_PX}, radial);
                float luminance = dot(scene, vec3(0.2126, 0.7152, 0.0722));
                float residentAndParticle = smoothstep(${WaterWorldCompositeAlpha.RESIDENT_LUMA_START}, ${WaterWorldCompositeAlpha.RESIDENT_LUMA_FULL}, luminance) *
                    (1.0 - smoothstep(uSphereRadius + ${WaterWorldCompositeAlpha.RESIDENT_OUTER_START_PX}, ${WaterWorldCompositeAlpha.MAX_RADIUS_PX}, radial));
                float alpha = max(sphere, residentAndParticle);
                fragColor = vec4(scene * alpha, alpha);
            }
        """
    }
}
