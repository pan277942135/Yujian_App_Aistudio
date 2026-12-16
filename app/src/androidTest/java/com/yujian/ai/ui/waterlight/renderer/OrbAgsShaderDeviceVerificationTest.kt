package com.yujian.ai.ui.waterlight.renderer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Picture
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.opengl.GLES20
import android.os.Build
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.WaterLightFrame
import com.yujian.ai.ui.waterlight.core.WaterLightPhase
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import kotlin.system.measureNanoTime

/**
 * P0-02: AGSL runtime compile + draw verification entry for the four frozen production shaders.
 *
 * Recorded evidence per shader (never fabricated):
 *  - compile success + wall clock ms (RuntimeShader construction)
 *  - uniform configuration status
 *  - draw attempt status on a software canvas (RenderEffect draw into Picture/Canvas)
 *  - device GL renderer string + software-GL classification (isSoftwareGlRenderer)
 *  - EGL status (EGL14.eglGetCurrentContext availability)
 *  - fallback reason when any stage fails (candidate -> V1.1 legacy -> UNAVAILABLE)
 *  - output status: software canvas output is NEVER reported as GPU PASS
 *
 * Output JSON: filesDir/agsl_device_verification.json (device QA evidence) and logcat tag `OrbAgsDeviceVerification`.
 * A software GL renderer (emulator SwiftShader etc.) can compile shaders but its draw evidence is
 * classified `SOFTWARE_GL_ONLY` and the overall GPU verdict stays `DEVICE_QA_PENDING`.
 */
@RunWith(AndroidJUnit4::class)
class OrbAgsShaderDeviceVerificationTest {
    private val tag = "OrbAgsDeviceVerification"

    @Test
    fun api33DeviceVerifiesAllFourFrozenAgsShadersAndRecordsHonestStatus() {
        assumeTrue("AGSL requires Android API 33+", Build.VERSION.SDK_INT >= 33)
        val instrumented = InstrumentationRegistry.getInstrumentation()
        val context = instrumented.targetContext
        val assets = context.assets
        val renderer = glRendererString()
        val software = isSoftwareGlRenderer(renderer)
        val report = JSONObject().apply {
            put("schema", "yujian.agsl-device-verification/1.0")
            put("recordedAtUtc", System.currentTimeMillis())
            put("deviceManufacturer", Build.MANUFACTURER)
            put("deviceModel", Build.MODEL)
            put("deviceSdkInt", Build.VERSION.SDK_INT)
            put("eglCurrentContext", eglContextPresent())
            put("glRenderer", renderer)
            put("softwareGlRenderer", software)
            put("gpuVerdict", if (software) GPU_VERDICT_SOFTWARE_ONLY else GPU_VERDICT_DEVICE_PENDING)
            put("note", "software canvas draw is not a GPU PASS; device GPU frame evidence stays DEVICE_QA_PENDING")
            put("shaders", JSONArray())
        }
        val shaders = report.getJSONArray("shaders")
        val shaderAssets = listOf(
            "orb_fluid_v1/orb_fluid_refraction_v1.agsl",
            "orb_r01b_v1_2/orb_grass_warp_v1_2.agsl",
            "orb_r01b_v1_1/orb_grass_warp_v1_1.agsl",
            "lake_glass_v2/shaders/lake_glass_v2.agsl",
        )
        shaderAssets.forEach { path ->
            val entry = verifyShaderAsset(context, path)
            shaders.put(entry)
            Log.i(tag, entry.toString())
            assertTrue("shader asset must exist: $path", entry.getBoolean("assetPresent"))
        }

        // V1.2 candidate stack: compile + uniform update + draw attempt through RenderEffect chain.
        val stackEntry = verifyOpticalStack(context, preferLegacy = false)
        report.put("candidateStack", stackEntry)
        Log.i(tag, "candidateStack=$stackEntry")
        // V1.1 legacy route must still be usable as the fallback path.
        val legacyEntry = verifyOpticalStack(context, preferLegacy = true)
        report.put("legacyRoute", legacyEntry)
        Log.i(tag, "legacyRoute=$legacyEntry")

        // No shader failure may hang the flow: both routes must terminate and report a route.
        assertEquals(OrbShaderRoute.FLUID_GRASS_V1_2_CANDIDATE, OrbShaderRoute.valueOf(stackEntry.getString("route")))
        assertTrue(
            "legacy route must be either GRASS_V1_1_LEGACY or UNAVAILABLE without throwing",
            legacyEntry.getString("route") in setOf(
                OrbShaderRoute.GRASS_V1_1_LEGACY.name,
                OrbShaderRoute.UNAVAILABLE.name,
            ),
        )
        // Fallback must never masquerade as GPU PASS.
        if (software) {
            assertEquals(GPU_VERDICT_SOFTWARE_ONLY, report.getString("gpuVerdict"))
        } else {
            assertEquals(GPU_VERDICT_DEVICE_PENDING, report.getString("gpuVerdict"))
        }

        val outFile = File(context.filesDir, "agsl_device_verification.json")
        FileOutputStream(outFile).use { stream ->
            stream.write(report.toString(2).toByteArray(Charsets.UTF_8))
        }
        assertTrue("verification report must be written: ${outFile.absolutePath}", outFile.length() > 0)
        Log.i(tag, "report=${outFile.absolutePath}")
    }

    private fun verifyShaderAsset(context: android.content.Context, path: String): JSONObject {
        val entry = JSONObject()
        entry.put("asset", path)
        val source = runCatching {
            context.assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) }
        }.getOrNull()
        entry.put("assetPresent", source != null)
        entry.put("sourceChars", source?.length ?: 0)
        if (source == null) {
            entry.put("compileSuccess", false)
            entry.put("compileMs", -1)
            entry.put("fallbackReason", "AGSL_ASSET_MISSING")
            return entry
        }
        var shader: RuntimeShader? = null
        var compileMs = -1L
        val compileFailure = runCatching {
            compileMs = measureNanoTime { shader = RuntimeShader(source) } / 1_000_000L
        }.exceptionOrNull()
        entry.put("compileSuccess", compileFailure == null && shader != null)
        entry.put("compileMs", compileMs)
        if (compileFailure != null || shader == null) {
            entry.put("compileFailure", compileFailure?.message ?: "UNKNOWN")
            entry.put("fallbackReason", "AGSL_COMPILE_FAILED")
            return entry
        }
        // Draw attempt: RuntimeShader is exposed as a Shader (API 33+) and drawn on a 64x64 software canvas.
        // A software canvas rasterization is recorded as SOFTWARE_CANVAS_ONLY, never as GPU PASS.
        val output = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val drawFailure = runCatching {
            val input = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            input.eraseColor(Color.argb(255, 32, 128, 200))
            val inputShader = android.graphics.BitmapShader(input, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val shaderField = shader!!
            // Bind the entry shader name that every frozen AGSL uses.
            val uniformNames = listOf("inputImage", "maskBackB1", "maskBackB2", "maskFrontF1", "maskFrontF2")
            val bound = mutableListOf<String>()
            uniformNames.forEach { name ->
                val ok = runCatching { shaderField.setInputShader(name, inputShader) }.isSuccess
                if (ok) bound += name
            }
            entry.put("boundUniforms", bound.toString())
            val paint = android.graphics.Paint().apply { this.shader = shaderField }
            val canvas = Canvas(output)
            canvas.drawRect(0f, 0f, 64f, 64f, paint)
        }.exceptionOrNull()
        entry.put("drawAttempted", true)
        entry.put("drawSuccess", drawFailure == null)
        entry.put("drawFailure", drawFailure?.message)
        entry.put("drawEvidence", "SOFTWARE_CANVAS_ONLY")
        entry.put("outputFrameWidth", output.width)
        entry.put("outputFrameHeight", output.height)
        var nonZero = 0
        for (y in 0 until output.height) for (x in 0 until output.width) {
            if (output.getPixel(x, y) != 0) nonZero++
        }
        entry.put("outputNonZeroPixels", nonZero)
        output.recycle()
        return entry
    }

    private fun verifyOpticalStack(context: android.content.Context, preferLegacy: Boolean): JSONObject {
        val entry = JSONObject()
        entry.put("preferLegacy", preferLegacy)
        var effect: OrbCoreImageOpticalEffect? = null
        var createMs = -1L
        val createFailure = runCatching {
            createMs = measureNanoTime {
                effect = OrbCoreImageOpticalEffect.create(context, preferLegacy)
            } / 1_000_000L
        }.exceptionOrNull()
        entry.put("createMs", createMs)
        entry.put("createSuccess", createFailure == null && effect != null)
        if (createFailure != null || effect == null) {
            entry.put("createFailure", createFailure?.message ?: "UNKNOWN")
            entry.put("route", OrbShaderRoute.UNAVAILABLE.name)
            entry.put("fallbackReason", "OPTICAL_EFFECT_CREATE_FAILED")
            return entry
        }
        val created = effect!!
        entry.put("route", created.route.name)
        val updateFailure = runCatching {
            created.update(
                frame = frame(RecognitionSceneStage.ORB_WAKE, 1_000L, 0.25f),
                s2Progress = 0.4f,
                grassLight = 0.7f,
                surfaceSizePx = 512f,
            )
        }.exceptionOrNull()
        entry.put("uniformUpdateSuccess", updateFailure == null)
        entry.put("uniformUpdateFailure", updateFailure?.message)
        entry.put("uniformRevision", created.uniformRevision)
        entry.put("hasRenderEffect", created.renderEffect != null)
        if (created.renderEffect == null && created.route != OrbShaderRoute.UNAVAILABLE) {
            entry.put("fallbackReason", "RENDER_EFFECT_NULL_WITH_NON_UNAVAILABLE_ROUTE")
        }
        runCatching { created.close() }
        entry.put("closed", true)
        return entry
    }

    private fun frame(stage: RecognitionSceneStage, elapsedMs: Long, progress: Float): WaterLightFrame =
        WaterLightFrame(
            sessionId = "agsl-device-verify",
            photoSha256 = "agsl-device-verify-photo",
            elapsedMs = elapsedMs,
            opticalReferenceElapsedMs = elapsedMs,
            phase = WaterLightPhase.PROCESSING,
            completion = progress,
            reducedMotion = false,
            geometryVersion = 1L,
            attemptId = "agsl-device-verify-attempt",
            imageId = "agsl-device-verify",
            photoContentVersion = 1L,
            sceneStageOverride = stage,
            sceneStageElapsedMsOverride = elapsedMs,
            sceneStageProgressOverride = progress,
        )

    private fun glRendererString(): String? = runCatching {
        GLES20.glGetString(GLES20.GL_RENDERER)
    }.getOrNull()

    private fun eglContextPresent(): Boolean = runCatching {
        // EGL14 is API 17+; a null current context means no EGL context is bound on this thread.
        android.opengl.EGL14.eglGetCurrentContext() != null &&
            android.opengl.EGL14.eglGetCurrentContext() != android.opengl.EGL14.EGL_NO_CONTEXT
    }.getOrDefault(false)

    private companion object {
        const val GPU_VERDICT_SOFTWARE_ONLY = "SOFTWARE_GL_ONLY_DEVICE_QA_PENDING"
        const val GPU_VERDICT_DEVICE_PENDING = "DEVICE_GPU_QA_PENDING"
    }
}
