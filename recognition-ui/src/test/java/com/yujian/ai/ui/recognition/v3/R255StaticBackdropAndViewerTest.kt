package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class R255StaticBackdropAndViewerTest {

    private fun readRepoFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        val target = candidates.firstOrNull { it.isFile }
            ?: error("Missing file: $path (cwd=${File(".").absolutePath})")
        return target.readText()
    }

    @Test
    fun bgContentSurfaceUsesSingleStaticRaisedBackdropAnchoredToSeam() {
        val bg = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/screens/BgContentSurface.kt")
        assertTrue("BgContentSurface must accept seamYPx", bg.contains("seamYPx: Float? = null"))
        assertTrue("BgContentSurface must anchor r205_raised via AquaWater.drawAnchored", bg.contains("AquaWater.drawAnchored"))
        assertTrue("Static backdrop must keep wavePhase = 0f", bg.contains("wavePhase = 0f"))
        assertTrue("Static backdrop must keep foregroundEnabled = false", bg.contains("foregroundEnabled = false"))
        assertFalse("Static backdrop must never call drawAmbientFlow", bg.contains("drawAmbientFlow"))
    }

    @Test
    fun cameraLakeDoesNotPassFullLakePlateIntoBottomWave() {
        val aqua = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/AquaWater.kt")
        assertFalse("R255-02 regression: never pass Plates(lake, lake, lake)", aqua.contains("Plates(lake,lake,lake)"))
        assertFalse("R255-02 regression: never pass Plates(lake, lake, lake)", aqua.contains("Plates(lake, lake, lake)"))
        assertTrue("cameraLake must fade lake out over shared wave tex", aqua.contains("cameraLake("))
    }

    @Test
    fun shutterPathsUseTransparentR24FineRippleWithoutThickWaterReliefBox() {
        val live = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/LiveCrystal.kt")
        assertFalse("LiveCrystal must not pass WaterRelief.Spec", live.contains("WaterRelief.Spec"))
        assertTrue("LiveCrystal must draw full-size transparent overlay", live.contains("Modifier.fillMaxSize()"))
        assertTrue("LiveCrystal must feed fineRipple via ShutterWaterWaveController", live.contains("ShutterWaterWaveController.fineRippleSample"))

        val reveal = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRevealOverlay.kt")
        assertFalse("FishScanRevealOverlay must not pass WaterRelief.Spec", reveal.contains("WaterRelief.Spec"))
        assertTrue("FishScanRevealOverlay must feed R24FineRipple.sample", reveal.contains("R24FineRipple.sample("))

        val elements = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanV32Elements.kt")
        assertTrue("drawCrystalShutter must render R24 fine ripple", elements.contains("drawR24FineRipple("))
        assertTrue("drawCrystalShutter must record R24_FINE_RIPPLE receipt", elements.contains("R24_FINE_RIPPLE"))
    }

    @Test
    fun raisedSpanPlacesBrightCrestExactlyAtSeamY() {
        val span = WaterTextureAnchor.raisedSpanForSeam(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            seamYPx = 1100f,
        )
        val crestY = span.topPx + WaterTextureAnchor.RAISED_SEAM_ROW * span.heightPx
        assertEquals(1100f, crestY, 0.01f)
    }
}
