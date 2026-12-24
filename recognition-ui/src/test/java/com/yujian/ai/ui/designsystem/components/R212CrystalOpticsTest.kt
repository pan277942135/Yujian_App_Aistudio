package com.yujian.ai.ui.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R212CrystalOpticsTest {

    @Test
    fun artworkContractUsesExactScaleAndVisibleRatio() {
        assertEquals(240f, R212CrystalSpec.ARTWORK_SIZE_PX, 0.0001f)
        assertEquals(238f, R212CrystalSpec.VISIBLE_DIAMETER_PX, 0.0001f)
        assertEquals(1f, R212CrystalSpec.TEXTURE_SCALE, 0.0001f)
        assertEquals(238f / 240f, R212CrystalSpec.VISIBLE_RATIO, 0.0001f)
        assertEquals(YuJianCaptureButtonAssets.GlassTextureScale, 1f, 0.0001f)
        assertEquals(YuJianCaptureButtonAssets.VisibleDiameterRatio, 238f / 240f, 0.0001f)
        assertEquals(48f, R212CrystalSpec.ANNULUS_INNER_R, 0.0001f)
        assertEquals(97f, R212CrystalSpec.ANNULUS_OUTER_R, 0.0001f)
    }

    @Test
    fun highlightSamplesMatchFrozenCrystalCsvVectors() {
        val t0 = R212CrystalSpec.sampleAllHighlights(0f)
        assertEquals(184.0f, t0[0].softX, 1e-3f)
        assertEquals(100.0f, t0[0].softY, 1e-3f)
        assertEquals(37f, t0[0].softRadius, 1e-3f)
        assertEquals(0.93f, t0[0].softGain, 1e-4f)
        assertEquals(188.989397f, t0[0].sparkX, 1e-3f)
        assertEquals(113.449432f, t0[0].sparkY, 1e-3f)

        assertEquals(24.628358f, t0[1].softX, 1e-3f)
        assertEquals(147.421608f, t0[1].softY, 1e-3f)
        assertEquals(23f, t0[1].softRadius, 1e-3f)
        assertEquals(0.828867f, t0[1].softGain, 1e-4f)
        assertEquals(17.516367f, t0[1].sparkX, 1e-3f)
        assertEquals(136.006253f, t0[1].sparkY, 1e-3f)

        assertEquals(138.717639f, t0[2].softX, 1e-3f)
        assertEquals(19.357072f, t0[2].softY, 1e-3f)
        assertEquals(23f, t0[2].softRadius, 1e-3f)
        assertEquals(0.618448f, t0[2].softGain, 1e-4f)
        assertEquals(150.640224f, t0[2].sparkX, 1e-3f)
        assertEquals(25.598604f, t0[2].sparkY, 1e-3f)

        val t100 = R212CrystalSpec.sampleAllHighlights(0.100f)
        assertEquals(184.164664f, t100[0].softX, 1e-3f)
        assertEquals(110.895377f, t100[0].softY, 1e-3f)
        assertEquals(0.925615f, t100[0].softGain, 1e-4f)
        assertEquals(186.52633f, t100[0].sparkX, 1e-3f)
        assertEquals(124.762759f, t100[0].sparkY, 1e-3f)

        for (step in 0..100) {
            val samples = R212CrystalSpec.sampleAllHighlights(step * 0.05f)
            samples.forEach { s ->
                assertTrue(s.orbitRadius >= 78f && s.orbitRadius <= 90f)
                assertTrue(s.softGain in 0f..1f)
                assertTrue(s.sparkGain in 0f..1f)
            }
        }
    }

    @Test
    fun transitionAndPressCurvesMatchFrozenRouteVectors() {
        assertEquals(1.0f, R212CrystalSpec.transitionScale(0f), 1e-5f)
        assertEquals(1.0010127f, R212CrystalSpec.transitionScale(5f), 1e-5f)
        assertEquals(1.1f, R212CrystalSpec.transitionScale(60f), 1e-5f)
        assertEquals(1.20f, R212CrystalSpec.transitionScale(120f), 1e-5f)
        assertEquals(1.20f, R212CrystalSpec.transitionScale(380f), 1e-5f)
        assertEquals(1.0f, R212CrystalSpec.transitionScale(540f), 1e-5f)

        assertEquals(1.0f, R212CrystalSpec.cameraPressScale(0f), 1e-5f)
        assertEquals(1.000535f, R212CrystalSpec.cameraPressScale(5f), 1e-5f)
        assertEquals(1.06f, R212CrystalSpec.cameraPressScale(90f), 1e-5f)
        assertEquals(1.0f, R212CrystalSpec.cameraPressScale(240f), 1e-5f)

        assertEquals(1.0f, R212CrystalSpec.homeContentAlpha(120f), 1e-5f)
        assertEquals(0.5f, R212CrystalSpec.homeContentAlpha(210f), 1e-5f)
        assertEquals(0.0f, R212CrystalSpec.homeContentAlpha(300f), 1e-5f)

        assertEquals(0.0f, R212CrystalSpec.cameraContentAlpha(105f), 1e-5f)
        assertEquals(0.5f, R212CrystalSpec.cameraContentAlpha(202f), 1e-3f)
        assertEquals(1.0f, R212CrystalSpec.cameraContentAlpha(299f), 1e-5f)

        assertEquals(1.0f, R212CrystalSpec.lakePlateAlpha(0f), 1e-5f)
        assertEquals(1.0f, R212CrystalSpec.lakePlateAlpha(334.8f), 1e-4f)
        assertTrue(R212CrystalSpec.lakePlateAlpha(437.4f) in 0.45f..0.55f)
        assertEquals(0.0f, R212CrystalSpec.lakePlateAlpha(540f), 1e-5f)

        assertEquals(0f, R212CrystalSpec.waveAlpha(0f), 1e-5f)
        assertEquals(1f, R212CrystalSpec.waveAlpha(0.50f), 1e-5f)
        assertEquals(0f, R212CrystalSpec.waveAlpha(0.85f), 1e-5f)
        assertEquals(0f, R212CrystalSpec.waveAlpha(1f), 1e-5f)
    }

    @Test
    fun crystalClockIsMonotonicAndExcludesBackgroundDuration() {
        val t0 = 10_000L
        R212CrystalClock.onVisibilityChanged(resumed = true, nowMs = t0)
        val e0 = R212CrystalClock.elapsedMillis(t0)
        val e1 = R212CrystalClock.elapsedMillis(t0 + 250L)
        assertEquals(250L, e1 - e0)

        R212CrystalClock.onVisibilityChanged(resumed = false, nowMs = t0 + 250L)
        val whilePaused = R212CrystalClock.elapsedMillis(t0 + 5_000L)
        assertEquals(e1, whilePaused)

        R212CrystalClock.onVisibilityChanged(resumed = true, nowMs = t0 + 5_000L)
        val afterResume = R212CrystalClock.elapsedMillis(t0 + 5_100L)
        assertEquals(e1 + 100L, afterResume)
    }
}
