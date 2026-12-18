package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yujian.ai.visualdiagnostics.BackgroundAssetSpec
import com.yujian.ai.visualdiagnostics.BackgroundDiagnosticProbe
import com.yujian.ai.visualdiagnostics.DiagnosticSession
import com.yujian.ai.visualdiagnostics.DiagnosticStatus
import com.yujian.ai.visualdiagnostics.EventRecorder
import com.yujian.ai.visualdiagnostics.EvidenceExporter
import com.yujian.ai.visualdiagnostics.ShaderStageStates
import com.yujian.ai.visualdiagnostics.VisualDiagnostics
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipFile

@RunWith(AndroidJUnit4::class)
class AquaGlassV6DiagnosticsRuntimeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test
    fun transparentAllZeroB0FailsShaderRenderAndColorStages() {
        val activity = compose.activity
        val context = activity.applicationContext
        VisualDiagnostics.init(context, forceEnabled = true)

        val transparentProbe = object : BackgroundDiagnosticProbe {
            override val assetSpecs = listOf(
                BackgroundAssetSpec("field", "v6 field", AquaGlassAssets.fieldV6),
                BackgroundAssetSpec("sun", "v6 sun", AquaGlassAssets.sunV6),
                BackgroundAssetSpec("flow_normal", "normal", AquaGlassAssets.flowNormal),
                BackgroundAssetSpec("flow_residual", "v6 flow", AquaGlassAssets.flowV6),
            )
            override val shaderSource = "half4 main(float2 p){return half4(0.0);}"
            override val shaderSourceSha256 = "abc"
            override val shaderInstanceId = "123"
            override val compileStatus = DiagnosticStatus.RUNNING
            override val inputBindings = mapOf("uField" to "BOUND", "uSun" to "BOUND", "uFlow" to "BOUND", "uNormals" to "BOUND")
            override val uniformSnapshot = mapOf("width" to 128, "height" to 280)
            override val renderPath = ShaderStageStates.PATH_PRODUCTION
            override fun copyMaterializedB0(): Bitmap = Bitmap.createBitmap(128, 280, Bitmap.Config.ARGB_8888)
            override fun renderDiagnosticLayer(stage: Int): Bitmap? = null
        }

        VisualDiagnostics.registerBackgroundProbe(transparentProbe)
        val session = DiagnosticSession.create(context)
        val recorder = EventRecorder(session.logsDir, session.id, session.startElapsedMs)
        val result = EvidenceExporter(context, session, recorder, null).export(activity)
        assertTrue(result is VisualDiagnostics.ExportResult.Success)

        val status = JSONObject(File(session.manifestDir, "collection_status.json").readText())
        val stages = status.getJSONArray("stages")
        val byId = (0 until stages.length()).associate { stages.getJSONObject(it).getString("id") to stages.getJSONObject(it) }
        assertEquals("FAIL", byId["RENDER_LAYERS"]?.getString("status"))
        assertEquals("FAIL", byId["SHADER_AUDIT"]?.getString("status"))
        assertEquals("FAIL", byId["COLOR_PIPELINE"]?.getString("status"))
        assertEquals("PASS", byId["PACKAGING"]?.getString("status"))

        val manifest = JSONObject(File(session.manifestDir, "manifest.json").readText())
        assertTrue(manifest.getBoolean("sha256sums_present"))
    }

    @Test
    fun validV6ExportProducesPackagingPassShaSumsAndColorReport() {
        val activity = compose.activity
        val context = activity.applicationContext
        VisualDiagnostics.init(context, forceEnabled = true)

        val cleanPlate = BitmapFactory.decodeResource(
            context.resources,
            AquaGlassAssets.cleanPlateV6,
            BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 },
        )!!
        val healthyProbe = object : BackgroundDiagnosticProbe {
            override val assetSpecs = AquaBackgroundDiagnosticProbe().assetSpecs
            override val shaderSource = context.assets.open(AquaGlassAssets.SHADER_BACKGROUND_V6_PATH).bufferedReader().readText()
            override val shaderSourceSha256 = sha256(shaderSource.toByteArray())
            override val shaderInstanceId = "v6probe"
            override val compileStatus = DiagnosticStatus.PASS
            override val inputBindings = mapOf("uField" to "BOUND", "uSun" to "BOUND", "uFlow" to "BOUND", "uNormals" to "BOUND")
            override val uniformSnapshot = mapOf("width" to cleanPlate.width, "height" to cleanPlate.height, "density" to 2.75)
            override val renderPath = ShaderStageStates.PATH_PRODUCTION
            override fun copyMaterializedB0(): Bitmap = cleanPlate.copy(Bitmap.Config.ARGB_8888, false)
            override fun renderDiagnosticLayer(stage: Int): Bitmap = cleanPlate.copy(Bitmap.Config.ARGB_8888, false)
        }

        VisualDiagnostics.registerBackgroundProbe(healthyProbe)
        val session = DiagnosticSession.create(context)
        val recorder = EventRecorder(session.logsDir, session.id, session.startElapsedMs)
        val exporter = EvidenceExporter(context, session, recorder, null)

        val recycled = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { recycle() }
        try {
            exporter.savePng(recycled, File(session.layersDir, "bad.png"), "recycled_test")
            fail("Expected IllegalStateException for recycled bitmap")
        } catch (_: IllegalStateException) {
            // expected
        }

        val result = exporter.export(activity)
        assertTrue(result is VisualDiagnostics.ExportResult.Success)
        val success = result as VisualDiagnostics.ExportResult.Success
        assertTrue(success.zipFile.exists() && success.zipFile.length() > 0)

        val status = JSONObject(File(session.manifestDir, "collection_status.json").readText())
        val stages = status.getJSONArray("stages")
        val byId = (0 until stages.length()).associate { stages.getJSONObject(it).getString("id") to stages.getJSONObject(it) }
        assertEquals("PASS", byId["RENDER_LAYERS"]?.getString("status"))
        assertEquals("PASS", byId["SHADER_AUDIT"]?.getString("status"))
        assertEquals("PASS", byId["MASTER_COMPARISON"]?.getString("status"))
        assertEquals("PASS", byId["PACKAGING"]?.getString("status"))

        val manifest = JSONObject(File(session.manifestDir, "manifest.json").readText())
        assertTrue(manifest.getBoolean("sha256sums_present"))

        val colorReport = JSONObject(File(session.compareDir, "REGIONAL_COLOR_REPORT.json").readText())
        assertEquals("B0_OUTPUT", colorReport.getString("device_source"))
        assertTrue(colorReport.getJSONObject("targets").getBoolean("median_le_3"))
        assertTrue(colorReport.getJSONObject("targets").getBoolean("p95_le_6"))
        assertTrue(colorReport.getJSONObject("targets").getBoolean("frosted_texture_preserved"))

        ZipFile(success.zipFile).use { zf ->
            val names = zf.entries().toList().map { it.name }.toSet()
            assertTrue(names.contains("00_MANIFEST/SHA256SUMS.txt"))
            assertTrue(names.contains("00_MANIFEST/manifest.json"))
            assertTrue(names.contains("00_MANIFEST/collection_status.json"))
            assertTrue(names.contains("04_RENDER_LAYERS/B0_OUTPUT.png"))
            assertTrue(names.contains("04_RENDER_LAYERS/L0_FIELD.png"))
            assertTrue(names.contains("04_RENDER_LAYERS/L1_FIELD_SUN.png"))
            assertTrue(names.contains("04_RENDER_LAYERS/L2_FIELD_SUN_FLOW.png"))
            assertTrue(names.contains("07_MASTER_COMPARISON/REGIONAL_COLOR_REPORT.json"))
        }
        cleanPlate.recycle()
    }
}
