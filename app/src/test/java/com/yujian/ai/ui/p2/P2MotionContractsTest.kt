package com.yujian.ai.ui.p2

import com.yujian.ai.ui.home.R3ShutterPulse
import com.yujian.ai.ui.home.R3ShutterPulse.Owner
import com.yujian.ai.ui.home.aquaglass.SaveMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class P2MotionContractsTest {

    @Test
    fun emptyAndPopulatedHomeShare540msRefractiveNavigationOwner() {
        assertEquals(Owner.NAVIGATION, R3ShutterPulse.resolve(true, true, fromEmpty = true, cameraPress = false, validAnchor = true))
        assertEquals(Owner.NAVIGATION, R3ShutterPulse.resolve(true, true, fromEmpty = false, cameraPress = false, validAnchor = true))
        assertEquals(Owner.CAMERA, R3ShutterPulse.resolve(true, false, fromEmpty = false, cameraPress = true, validAnchor = true))
        assertEquals(Owner.NONE, R3ShutterPulse.resolve(false, true, fromEmpty = true, cameraPress = false, validAnchor = true))
    }

    @Test
    fun refractiveDoubleWavePeaksAndCompletesAt540ms() {
        val peakStart = R3ShutterPulse.sample(187L, camera = false)
        val echoStart = R3ShutterPulse.sample(160L, camera = false)
        val echoPeak = R3ShutterPulse.sample(209L, camera = false)
        val end = R3ShutterPulse.sample(540L, camera = false)

        assertEquals(1f, peakStart.firstGain, 1e-4f)
        assertEquals(0f, echoStart.echoGain, 1e-4f)
        assertTrue(echoPeak.echoGain > 0.7f)
        assertTrue(peakStart.first > echoPeak.echo)
        assertEquals(0f, end.firstGain, 0f)
        assertEquals(0f, end.echoGain, 0f)
    }

    @Test
    fun cameraPulseUsesSame540msDoubleWaveWithAdjustedEchoStart() {
        val atZero = R3ShutterPulse.sample(0L, camera = true)
        val atMid = R3ShutterPulse.sample(230L, camera = true)
        val atEnd = R3ShutterPulse.sample(540L, camera = true)
        assertEquals(0f, atZero.firstGain, 0f)
        assertTrue(atMid.firstGain > 0f && atMid.echoGain > 0f)
        assertEquals(0f, atEnd.firstGain, 0f)
        assertEquals(0f, atEnd.echoGain, 0f)
    }

    @Test
    fun onlyGuestFirstCatchReturningToHomeUses490msFlight() {
        assertEquals(490f, SaveMotion.durationMs(isFirstCatch = true, home = true, owner = "guest:local-1"), 0f)
        assertEquals(320f, SaveMotion.durationMs(isFirstCatch = false, home = true, owner = "guest:local-1"), 0f)
        assertEquals(320f, SaveMotion.durationMs(isFirstCatch = true, home = false, owner = "guest:local-1"), 0f)
        assertEquals(320f, SaveMotion.durationMs(isFirstCatch = true, home = true, owner = "user:42"), 0f)
        assertEquals(320f, SaveMotion.durationMs(isFirstCatch = false, home = false, owner = "user:42"), 0f)
    }

    @Test
    fun saveMotionProgressClampsCleanlyForBoth320msAnd490msClocks() {
        assertEquals(0.5f, SaveMotion.elapsedProgress(160L, SaveMotion.NORMAL_DURATION_MS), 1e-4f)
        assertEquals(1f, SaveMotion.elapsedProgress(320L, SaveMotion.NORMAL_DURATION_MS), 0f)
        assertTrue(SaveMotion.elapsedProgress(320L, SaveMotion.GUEST_FIRST_CATCH_HOME_DURATION_MS) < 1f)
        assertEquals(0.5f, SaveMotion.elapsedProgress(245L, SaveMotion.GUEST_FIRST_CATCH_HOME_DURATION_MS), 1e-4f)
        assertEquals(1f, SaveMotion.elapsedProgress(490L, SaveMotion.GUEST_FIRST_CATCH_HOME_DURATION_MS), 0f)
        assertEquals(1f, SaveMotion.elapsedProgress(600L, SaveMotion.GUEST_FIRST_CATCH_HOME_DURATION_MS), 0f)
    }
}
