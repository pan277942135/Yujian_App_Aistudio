package com.yujian.ai.ui.home

import com.yujian.ai.ui.designsystem.components.R212CrystalSpec
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ShutterWaterWaveControllerTest {

    @Before
    fun setUp() {
        ShutterWaterWaveController.reset()
    }

    @After
    fun tearDown() {
        ShutterWaterWaveController.reset()
    }

    @Test
    fun threeStateProgressionFollowsFrozen540MsEmptyHomeBenchmark() {
        assertEquals(540L, ShutterWaterWaveSpec.TOTAL_DURATION_MS)
        assertEquals(ShutterWaterWaveState.IDLE, ShutterWaterWaveController.state.value)

        val start = 1_000L
        val triggered = ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.EMPTY_HOME, nowMs = start)
        assertEquals(ShutterWaterWaveState.ACTIVATED, triggered.state)
        assertEquals(0L, triggered.elapsedMs)

        val activatedMid = ShutterWaterWaveController.tick(start + 90L)
        assertEquals(ShutterWaterWaveState.ACTIVATED, activatedMid.state)
        assertEquals(90L / 540f, activatedMid.phase, 0.0001f)
        assertEquals(R212CrystalSpec.waveAlpha(activatedMid.phase), activatedMid.waveAlpha, 0.0001f)

        val decayingMid = ShutterWaterWaveController.tick(start + 300L)
        assertEquals(ShutterWaterWaveState.DECAYING, decayingMid.state)
        assertEquals(300L / 540f, decayingMid.phase, 0.0001f)
        assertEquals(R212CrystalSpec.waveAlpha(decayingMid.phase), decayingMid.waveAlpha, 0.0001f)

        // Primary wave gain is strictly stronger than the decaying second wave.
        assertTrue(activatedMid.reliefGain > decayingMid.reliefGain)

        val settled = ShutterWaterWaveController.tick(start + 540L)
        assertEquals(ShutterWaterWaveState.IDLE, settled.state)
        assertEquals(0f, settled.phase, 0.0001f)
        assertEquals(0f, settled.reliefGain, 0.0001f)
    }

    @Test
    fun emptyAndPopulatedHomeShareExactWaveCurveAndIgnoreDuplicateRapidTaps() {
        val t0 = 2_000L
        ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.EMPTY_HOME, nowMs = t0)
        val emptyMid = ShutterWaterWaveController.sample(t0 + 180L)
        ShutterWaterWaveController.reset()

        ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.NORMAL_HOME, nowMs = t0)
        val normalMid = ShutterWaterWaveController.sample(t0 + 180L)

        assertEquals(emptyMid.state, normalMid.state)
        assertEquals(emptyMid.phase, normalMid.phase, 0.0001f)
        assertEquals(emptyMid.waveAlpha, normalMid.waveAlpha, 0.0001f)
        assertEquals(emptyMid.reliefGain, normalMid.reliefGain, 0.0001f)

        // Duplicate tap while active must not reset monotonic elapsed time to 0.
        val dup = ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.NORMAL_HOME, nowMs = t0 + 200L)
        assertEquals(200L, dup.elapsedMs)
        assertEquals(ShutterWaterWaveOrigin.NORMAL_HOME, dup.origin)
    }

    @Test
    fun cameraShutterReactivatesImmediatelyAndSurvivesNavigationFinish() {
        val t0 = 3_000L
        ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.CAMERA_SHUTTER, nowMs = t0)
        val firstMid = ShutterWaterWaveController.tick(t0 + 280L)
        assertEquals(ShutterWaterWaveState.DECAYING, firstMid.state)

        // Pressing shutter again immediately restarts the 540ms wave from 0ms.
        val retriggered = ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.CAMERA_SHUTTER, nowMs = t0 + 300L)
        assertEquals(ShutterWaterWaveState.ACTIVATED, retriggered.state)
        assertEquals(0L, retriggered.elapsedMs)

        // Unmounting/finishing navigation must NOT kill an active camera shutter wave.
        ShutterWaterWaveController.endNavigationWave()
        val afterNavFinish = ShutterWaterWaveController.sample(t0 + 360L)
        assertEquals(ShutterWaterWaveState.ACTIVATED, afterNavFinish.state)
        assertEquals(60L, afterNavFinish.elapsedMs)
    }

    @Test
    fun galleryPickContinuesActiveWaveWithoutDoubleStarting() {
        val t0 = 4_000L
        ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.CAMERA_SHUTTER, nowMs = t0)
        ShutterWaterWaveController.tick(t0 + 160L)

        val continued = ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.GALLERY_PICK, nowMs = t0 + 200L)
        assertEquals(ShutterWaterWaveOrigin.GALLERY_PICK, continued.origin)
        assertEquals(200L, continued.elapsedMs)
        assertEquals(ShutterWaterWaveState.ACTIVATED, continued.state)
    }

    @Test
    fun recognitionWaitSettlesToFaintResidualGainNeverPermanentBrightWhiteRing() {
        val t0 = 5_000L
        ShutterWaterWaveController.trigger(ShutterWaterWaveOrigin.GALLERY_PICK, nowMs = t0)
        ShutterWaterWaveController.setWaiting(true)

        val settled = ShutterWaterWaveController.tick(t0 + 600L)
        assertEquals(ShutterWaterWaveState.IDLE, settled.state)
        assertTrue(settled.waiting)
        assertEquals(ShutterWaterWaveSpec.WAIT_RESIDUAL_GAIN, settled.reliefGain, 0.0001f)
        assertTrue(settled.reliefGain < 0.15f)
        assertFalse(settled.reliefGain >= 0.60f)
    }

    @Test
    fun returnWaveReversesToIdleAndReduceMotionSuppressesActivation() {
        val t0 = 6_000L
        val ret = ShutterWaterWaveController.triggerReturn(fromElapsedMs = 300L, nowMs = t0)
        assertEquals(ShutterWaterWaveState.DECAYING, ret.state)
        assertTrue(ret.reversing)

        val mid = ShutterWaterWaveController.tick(t0 + 150L)
        assertEquals(150L, mid.elapsedMs)
        assertEquals(ShutterWaterWaveState.DECAYING, mid.state)

        val done = ShutterWaterWaveController.tick(t0 + 300L)
        assertEquals(ShutterWaterWaveState.IDLE, done.state)
        assertEquals(0f, done.phase, 0.0001f)

        val reduced = ShutterWaterWaveController.trigger(
            ShutterWaterWaveOrigin.EMPTY_HOME,
            nowMs = t0 + 400L,
            reduceMotion = true,
        )
        assertEquals(ShutterWaterWaveState.IDLE, reduced.state)
        assertEquals(0f, reduced.reliefGain, 0.0001f)
    }
}
