package com.yujian.ai.ui.home

import com.yujian.ai.ui.designsystem.components.R212CrystalSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class P3ShutterCurveTest {

    @Test
    fun homeAndCameraShutterCurvesMatchP3ReferenceAndExportForCheckCurve() {
        assertEquals(1.00f, R212CrystalSpec.transitionScale(0f), 1e-5f)
        assertEquals(1.20f, R212CrystalSpec.transitionScale(120f), 1e-5f)
        assertEquals(1.20f, R212CrystalSpec.transitionScale(380f), 1e-5f)
        assertEquals(1.00f, R212CrystalSpec.transitionScale(540f), 1e-5f)

        assertEquals(1.00f, R212CrystalSpec.cameraPressScale(0f), 1e-5f)
        assertEquals(1.06f, R212CrystalSpec.cameraPressScale(90f), 1e-5f)
        assertEquals(1.00f, R212CrystalSpec.cameraPressScale(240f), 1e-5f)

        assertEquals(
            R3ShutterPulse.Owner.CAMERA,
            R3ShutterPulse.resolve(
                enabled = true,
                navigationActive = false,
                fromEmpty = false,
                cameraPress = true,
                validAnchor = true,
            ),
        )
        assertEquals(
            R3ShutterPulse.Owner.NAVIGATION,
            R3ShutterPulse.resolve(
                enabled = true,
                navigationActive = true,
                fromEmpty = false,
                cameraPress = true,
                validAnchor = true,
            ),
        )

        val homePeak = R3ShutterPulse.sample(160L, camera = false)
        assertTrue(homePeak.echoGain == 0f)
        val dual230Home = R3ShutterPulse.sample(230L, camera = false)
        val dual230Camera = R3ShutterPulse.sample(230L, camera = true)
        assertTrue(dual230Home.firstGain > 0f && dual230Home.echoGain > 0f)
        assertTrue(dual230Camera.firstGain > 0f && dual230Camera.echoGain > 0f)
        assertEquals(0.94f, dual230Camera.firstGain / dual230Home.firstGain, 1e-4f)

        val exportDirPath = System.getenv("P3_CURVE_EXPORT_DIR")
        if (!exportDirPath.isNullOrBlank()) {
            val outDir = File(exportDirPath).apply { mkdirs() }
            writeShutterCsv(File(outDir, "home_shutter.csv"), camera = false)
            writeShutterCsv(File(outDir, "camera_shutter.csv"), camera = true)
        }
    }

    private fun writeShutterCsv(file: File, camera: Boolean) {
        val mode = if (camera) "camera" else "home"
        file.bufferedWriter().use { w ->
            w.appendLine("ms,mode,scale,r1,gain1,r2,gain2")
            for (ms in 0L..540L step 10L) {
                val scale = if (camera) {
                    R212CrystalSpec.cameraPressScale(ms.toFloat())
                } else {
                    R212CrystalSpec.transitionScale(ms.toFloat())
                }
                val f = R3ShutterPulse.sample(ms, camera = camera)
                w.appendLine(
                    String.format(
                        Locale.US,
                        "%d,%s,%.6f,%.6f,%.6f,%.6f,%.6f",
                        ms,
                        mode,
                        scale,
                        f.first,
                        f.firstGain,
                        f.echo,
                        f.echoGain,
                    ),
                )
            }
        }
    }
}
