package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2ResultMotionTest {

    @Test
    fun handoffHeaderWindowMatchesP2Spec95To215() {
        assertEquals(95f to 215f, FishScanHandoffTrack.header)
        assertEquals(0f, FishScanHandoffTrack.ease(FishScanHandoffTrack.header, 95f), 1e-4f)
        assertEquals(1f, FishScanHandoffTrack.ease(FishScanHandoffTrack.header, 215f), 1e-4f)
        assertTrue(FishScanHandoffTrack.ease(FishScanHandoffTrack.header, 155f) in 0.49f..0.51f)
    }

    @Test
    fun revealZeroWaitBudgetMatchesFormal6200msClock() {
        val timing = FishScanTimeline()
        assertEquals(3860L, timing.scaleDownEndMs)
        assertEquals(520L, timing.resultTransitionMs)
        assertEquals(6200L, timing.sToOrderBudgetMs)
        assertTrue(timing.sToOrderBudgetMs < 6720L)
        assertTrue(timing.sToOrderBudgetMs < 7800L)
    }

    @Test
    fun resultFaceFlipDurationIs890msAndReversesProportionallyMidFlight() {
        assertEquals(890, ResultFaceState.FLIP_DURATION_MS)
        assertEquals(890, ResultFaceState.reverseDurationMs(0f, back = true))
        assertEquals(890, ResultFaceState.reverseDurationMs(1f, back = false))
        assertEquals(445, ResultFaceState.reverseDurationMs(0.5f, back = false))
        assertEquals(267, ResultFaceState.reverseDurationMs(0.3f, back = false))
        assertEquals(623, ResultFaceState.reverseDurationMs(0.3f, back = true))
        assertEquals(1, ResultFaceState.reverseDurationMs(1f, back = true))
    }

    @Test
    fun resultFaceToggleTargetTracksRestingStateCleanly() {
        val state = ResultFaceState()
        assertFalse(state.busy)
        assertFalse(state.targetBack)
        assertTrue(state.toggleTarget())
    }
}
