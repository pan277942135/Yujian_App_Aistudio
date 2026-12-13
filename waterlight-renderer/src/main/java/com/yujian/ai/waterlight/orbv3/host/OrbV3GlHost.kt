package com.yujian.ai.waterlight.orbv3.host

import android.content.Context
import android.opengl.EGL14
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import com.yujian.ai.waterlight.orbv3.config.AIOrbConfig
import com.yujian.ai.waterlight.orbv3.config.OrbSceneMode
import com.yujian.ai.waterlight.orbv3.scene.AIOrbScene
import com.yujian.ai.waterlight.orbv3.scene.AIOrbTelemetry
import org.json.JSONObject
import java.io.File

/**
 * Independent OpenGL ES 3.0 host for the migrated AI-Orb-Demo Tab3 runtime.
 *
 * Deliberately separate from `WaterLightGlSupport` (the production EGL14 + GLES2 host): the V3
 * volume kernel needs `GL_TEXTURE_3D` (ES3-only) and `#version 300 es` shaders, which cannot run in
 * an `EGL_CONTEXT_CLIENT_VERSION = 2` context. The existing ES2 host is left untouched so the
 * in-flight recognition render path and its receipts do not regress.
 */
class OrbV3GlHost @JvmOverloads constructor(
    context: Context,
    mode: OrbSceneMode = OrbSceneMode.ORB_ONLY,
) : GLSurfaceView(context) {

    /** Hardware/context facts, captured once on the GL thread after the ES3 context exists. */
    data class GlEnvironment(
        val glVendor: String = "PENDING",
        val glRenderer: String = "PENDING",
        val glVersion: String = "PENDING",
        val glslVersion: String = "PENDING",
        val eglVersion: String = "PENDING",
        val max3dTextureSize: Int = 0,
        val maxTextureSize: Int = 0,
        val isSoftwareRenderer: Boolean = false,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("glVendor", glVendor)
            .put("glRenderer", glRenderer)
            .put("glVersion", glVersion)
            .put("glslVersion", glslVersion)
            .put("eglVersion", eglVersion)
            .put("max3dTextureSize", max3dTextureSize)
            .put("maxTextureSize", maxTextureSize)
            .put("isSoftwareRenderer", isSoftwareRenderer)
    }

    val scene: AIOrbScene

    @Volatile
    var glEnvironment: GlEnvironment = GlEnvironment()
        private set

    /** Direct GPU-side proof that the uploaded volume is a live `GL_TEXTURE_3D` object. */
    data class Volume3dEvidence(
        val textureId: Int = 0,
        /** Slice count as reported by the upload telemetry (Android's GLES30 binds no
         *  `glGetTexLevelParameteriv`, so storage depth cannot be re-queried from the driver). */
        val slicesFromUpload: Int = 0,
        val gpuMemoryBytes: Long = 0,
        val bindingConfirmed: Boolean = false,
        val isTexture: Boolean = false,
        val glError: Int = -1,
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("target", "GL_TEXTURE_3D")
            .put("textureId", textureId)
            .put("slicesFromUploadTelemetry", slicesFromUpload)
            .put("gpuMemoryBytes", gpuMemoryBytes)
            .put("bindingConfirmed", bindingConfirmed)
            .put("isTexture", isTexture)
            .put("glError", "0x${glError.toString(16)}")
            .put("verified", textureId != 0 && bindingConfirmed && isTexture && glError == GLES30.GL_NO_ERROR)
    }

    @Volatile
    var volume3dEvidence: Volume3dEvidence = Volume3dEvidence()
        private set

    private var volume3dVerified = false

    @Volatile
    var latestTelemetry: AIOrbTelemetry = AIOrbTelemetry()
        private set

    @Volatile
    var frameCount: Long = 0L
        private set

    init {
        // The only ES3 switch in the whole app: a fresh context version, never a mutation of the
        // production ES2 host.
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        scene = AIOrbScene(
            initialConfig = AIOrbConfig.Default.copy(sceneMode = mode),
            assetManager = context.applicationContext.assets,
            onTelemetryUpdated = { telemetry ->
                latestTelemetry = telemetry
                frameCount += 1L
                if (frameCount % 30L == 0L) {
                    Log.i(
                        TAG,
                        "FRAME n=$frameCount fps=${telemetry.fps} " +
                            "vol=${telemetry.volumeLoadState}/${telemetry.volumeDimensions} " +
                            "decodeMs=${telemetry.webpDecodeMs} uploadMs=${telemetry.texture3dUploadMs} " +
                            "gpuVolMiB=${telemetry.gpuVolumeMemoryMiB}",
                    )
                }
            },
        )
        // Persist the kernel's own decode/upload receipts next to the GL receipt so the evidence can be
        // pulled over adb instead of inferred from log lines.
        scene.configureRuntimeEvidence(
            File(context.getExternalFilesDir(null) ?: context.filesDir, "orbv3"),
        )
        setRenderer(
            object : GLSurfaceView.Renderer {
                override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                    scene.onSurfaceCreated(gl, config)
                    // Only legal inside onSurfaceCreated: the ES3 context now exists. Calling any
                    // GLES30 entry point before this point segfaults in the driver.
                    captureEnvironment()
                }

                override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
                    scene.onSurfaceChanged(gl, width, height)
                }

                override fun onDrawFrame(gl: GL10?) {
                    scene.onDrawFrame(gl)
                    if (!volume3dVerified) {
                        val texId = scene.volumeTextureId
                        if (texId != 0) {
                            volume3dVerified = true
                            verifyVolumeTexture3D(texId)
                        }
                    }
                }
            },
        )
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    /**
     * Validates the live texture object instead of trusting telemetry: binds it as `GL_TEXTURE_3D`,
     * confirms the binding, and asks the driver whether the handle is a real texture object.
     * Storage depth is carried over from the upload telemetry because Android's GLES30 binding
     * exposes no `glGetTexLevelParameteriv`.
     */
    private fun verifyVolumeTexture3D(texId: Int) {
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) { /* drain */ }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, texId)
        val binding = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_TEXTURE_BINDING_3D, binding, 0)
        val isTex = GLES30.glIsTexture(texId)
        val err = GLES30.glGetError()
        val tel = latestTelemetry
        val evidence = Volume3dEvidence(
            textureId = texId,
            slicesFromUpload = tel.volumeDimensions.depthOrZero(),
            gpuMemoryBytes = (tel.gpuVolumeMemoryMiB.toDouble() * 1024 * 1024).toLong(),
            bindingConfirmed = binding[0] == texId,
            isTexture = isTex,
            glError = err,
        )
        volume3dEvidence = evidence
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, 0)
        Log.i(
            TAG,
            "GL_TEX3D id=$texId slices=${evidence.slicesFromUpload} dims=${tel.volumeDimensions} " +
                "bound=${evidence.bindingConfirmed} isTexture=$isTex glError=0x${err.toString(16)}",
        )
    }

    private fun String.depthOrZero(): Int =
        split('x').lastOrNull()?.trim()?.toIntOrNull() ?: 0

    private fun captureEnvironment() {
        val max3d = IntArray(1)
        val max2d = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_3D_TEXTURE_SIZE, max3d, 0)
        GLES30.glGetIntegerv(GLES30.GL_MAX_TEXTURE_SIZE, max2d, 0)
        val env = GlEnvironment(
            glVendor = GLES30.glGetString(GLES30.GL_VENDOR) ?: "UNKNOWN",
            glRenderer = GLES30.glGetString(GLES30.GL_RENDERER) ?: "UNKNOWN",
            glVersion = GLES30.glGetString(GLES30.GL_VERSION) ?: "UNKNOWN",
            glslVersion = GLES30.glGetString(GLES30.GL_SHADING_LANGUAGE_VERSION) ?: "UNKNOWN",
            eglVersion = runCatching {
                EGL14.eglQueryString(EGL14.eglGetCurrentDisplay(), EGL14.EGL_VERSION)
            }.getOrNull() ?: "UNKNOWN",
            max3dTextureSize = max3d[0],
            maxTextureSize = max2d[0],
            isSoftwareRenderer = isSoftwareRenderer(
                GLES30.glGetString(GLES30.GL_VENDOR).orEmpty(),
                GLES30.glGetString(GLES30.GL_RENDERER).orEmpty(),
            ),
        )
        glEnvironment = env
        Log.i(
            TAG,
            "GL_ENV vendor=${env.glVendor} renderer=${env.glRenderer} version=${env.glVersion} " +
                "glsl=${env.glslVersion} egl=${env.eglVersion} max3d=${env.max3dTextureSize} " +
                "max2d=${env.maxTextureSize} software=${env.isSoftwareRenderer}",
        )
    }

    private fun isSoftwareRenderer(vendor: String, renderer: String): Boolean {
        val hay = (vendor + " " + renderer).lowercase()
        return listOf("swiftshader", "software", "swangle", "llvmpipe", "mesa offscreen").any { hay.contains(it) }
    }

    /**
     * Dumps the ES3 environment plus the current volume telemetry to [file] so device evidence can be
     * pulled over adb instead of being read off a screenshot.
     */
    fun writeReceipt(file: File) {
        val t = latestTelemetry
        val doc = JSONObject()
            .put("schema", "YUJIAN_ORB_V3_GL_RECEIPT/1.0")
            .put("gl", glEnvironment.toJson())
            .put("volumeTexture3d", volume3dEvidence.toJson())
            .put("framesRendered", frameCount)
            .put("volumeLoadState", t.volumeLoadState.name)
            .put("volumeLoaded", t.volumeLoaded)
            .put("volumeDimensions", t.volumeDimensions)
            .put("webpDecodeMs", t.webpDecodeMs.toDouble())
            .put("texture3dUploadMs", t.texture3dUploadMs.toDouble())
            .put("gpuVolumeMemoryMiB", t.gpuVolumeMemoryMiB.toDouble())
            .put("volumeStatus", t.volumeStatus)
            .put("fps", t.fps)
            .put("frameMsP50", t.frameMsP50.toDouble())
            .put("frameMsP95", t.frameMsP95.toDouble())
            .put("coreAngleDeg", t.coreAngleDeg.toDouble())
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(doc.toString(2))
        }.onFailure { Log.w(TAG, "receipt write failed: ${it.message}") }
    }

    private companion object {
        const val TAG = "OrbV3GlHost"
    }
}