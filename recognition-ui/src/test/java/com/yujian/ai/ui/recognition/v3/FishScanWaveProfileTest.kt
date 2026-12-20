package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * K06 wave profile (spec V1.1 §2–§4). These numbers are the authored contract: if the ramp, the
 * crest envelope or the reveal monotonicity drifts, the 1130ms acceptance frame is wrong even
 * though the animation still "looks like water".
 */
class FishScanWaveProfileTest {

    @Test
    fun rampHitsEveryAuthoredNode() {
        val nodes = listOf(
            0f to -0.040f,
            40f to 0.012f,
            100f to 0.058f,
            160f to 0.118f,
            170f to 0.130f,
            200f to 0.190f,
            240f to 0.280f,
            280f to 0.390f,
        )
        for ((ms, r) in nodes) {
            assertEquals("node at ${ms}ms", r, FishScanWaveProfile.phaseR(ms), 1e-5f)
        }
    }

    @Test
    fun rampIsMonotonicInsideTheWindowAndClampedOutside() {
        var previous = FishScanWaveProfile.phaseR(-50f)
        var ms = 0f
        while (ms <= 300f) {
            val r = FishScanWaveProfile.phaseR(ms)
            assertTrue("R must not go backwards at ${ms}ms", r >= previous - 1e-6f)
            previous = r
            ms += 5f
        }
        assertEquals(0.390f, FishScanWaveProfile.phaseR(400f), 1e-5f)
        assertEquals(-0.040f, FishScanWaveProfile.phaseR(-100f), 1e-5f)
    }

    @Test
    fun theAcceptanceBeatSitsWhereTheLabPutsIt() {
        // 1130ms is the K06 acceptance still: front still inside the photo,近鱼已露水境.
        assertEquals(0.130f, FishScanWaveProfile.phaseR(170f), 1e-5f)
        assertEquals(170f, FishScanWaveProfile.WINDOW_START_MS.let { 1130f - it }, 1e-6f)
    }

    @Test
    fun crestGainIsZeroAtBothEdgesAndVisibleInTheMiddle() {
        assertEquals(0f, FishScanWaveProfile.crestGain(959f), 1e-4f)
        assertEquals(0f, FishScanWaveProfile.crestGain(960f), 1e-4f)
        assertTrue(FishScanWaveProfile.crestGain(1130f) > 0.5f)
        assertEquals(0f, FishScanWaveProfile.crestGain(1240f), 1e-4f)
        assertEquals(0f, FishScanWaveProfile.crestGain(1300f), 1e-4f)
    }

    @Test
    fun revealIsMonotonicInThePropagationCoordinate() {
        val r = 0.13f
        var previous = 1f
        var l = 0.0f
        while (l <= 0.34f) {
            val reveal = FishScanWaveProfile.revealAt(l, r)
            assertTrue("reveal must fall as L grows, at L=$l", reveal <= previous + 1e-6f)
            previous = reveal
            l += 0.005f
        }
        // Near the fish the new scene is fully shown; far away only the photo remains.
        assertTrue(FishScanWaveProfile.revealAt(0.0f, r) > 0.98f)
        assertTrue(FishScanWaveProfile.revealAt(0.34f, r) < 0.02f)
    }

    @Test
    fun halfWidthWidensMuchSlowerThanR() {
        val early = FishScanWaveProfile.halfWidth(0.10f)
        val late = FishScanWaveProfile.halfWidth(0.30f)
        assertTrue(late > early)
        assertTrue(late - early < 0.30f - 0.10f)
    }

    @Test
    fun coverFractionCanReachBeyondTheViewport() {
        assertTrue(FishScanWaveProfile.radiusFraction(0.390f) > 1f)
        assertTrue("a negative R sits inside the fish", FishScanWaveProfile.radiusFraction(-0.04f) < 0f)
        assertTrue(FishScanWaveProfile.radiusFraction(0.130f) in 0.3f..0.45f)
    }

    @Test
    fun opticsScaleWithViewportWidthNotWithDp() {
        val w = 1080f
        assertEquals(10.27f, FishScanWaveProfile.refractionPx(w, 1f), 0.05f)
        assertEquals(6.42f, FishScanWaveProfile.crestWidthPx(w), 0.05f)
        assertEquals(28.25f, FishScanWaveProfile.tailOnePx(w), 0.05f)
        assertEquals(52.65f, FishScanWaveProfile.tailTwoPx(w), 0.05f)
        assertEquals(19.26f, FishScanWaveProfile.membraneHalfWidthPx(w), 0.05f)
    }

    @Test
    fun propagationCompressesFarFieldAndCapsL() {
        val near = FishScanWaveProfile.propagation(0.02f, 0.03f, 0.4f, 0.5f)
        val far = FishScanWaveProfile.propagation(0.6f, 0.6f, 0.4f, 0.5f)
        assertTrue(near < far)
        assertTrue(far <= FishScanWaveProfile.L_CAP + 1e-5f)
    }

    @Test
    fun shineIsBoundedAndDiscriminatesTheCrest() {
        val crest = FishScanWaveProfile.shine(0f, 1f, 1f)
        val away = FishScanWaveProfile.shine(0.20f, 1f, 1f)
        assertTrue(crest > away)
        assertTrue(crest <= 0.80f + 1e-5f)
        assertEquals(0f, FishScanWaveProfile.shine(0f, 0f, 1f), 1e-6f)
    }
}
