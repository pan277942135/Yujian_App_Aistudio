package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FishLeapR1Test {

    @Test
    fun formalMilestonesMatchRevealHtmlMinus520ms() {
        assertEquals(4610f - 520f, FishLeapR1.CHARGE_START_MS, 0f)
        assertEquals(4860f - 520f, FishLeapR1.CHARGE_REBOUND_MS, 0f)
        assertEquals(4960f - 520f, FishLeapR1.CHARGE_PEAK_MS, 0f)
        assertEquals(4930f - 520f, FishLeapR1.SHATTER_START_MS, 0f)
        assertEquals(4980f - 520f, FishLeapR1.CYAN_FISH_START_MS, 0f)
        assertEquals(5010f - 520f, FishLeapR1.GOLD_FISH_START_MS, 0f)
        assertEquals(5370f - 520f, FishLeapR1.INK_FORM_START_MS, 0f)
        assertEquals(5950f - 520f, FishLeapR1.INK_SETTLED_MS, 0f)
        assertEquals(6200f - 520f, FishLeapR1.HANDOFF_START_MS, 0f)
        assertEquals(6720f - 520f, FishLeapR1.FORMAL_END_MS, 0f)
    }

    @Test
    fun activeWindowCoversExactlyChargeThroughHandoffStart() {
        assertFalse(FishLeapR1.isActive(4089f))
        assertTrue(FishLeapR1.isActive(4090f))
        assertTrue(FishLeapR1.isActive(4460f))
        assertTrue(FishLeapR1.isActive(4490f))
        assertTrue(FishLeapR1.isActive(5430f))
        assertTrue(FishLeapR1.isActive(5680f))
        assertFalse(FishLeapR1.isActive(5681f))
    }

    @Test
    fun shutterChargeCompressesThenReboundsMatchingRevealHtmlFormula() {
        assertEquals(1.0f, FishLeapR1.shutterChargeScale(4090f), 1e-4f)
        assertEquals(0.877f, FishLeapR1.shutterChargeScale(4340f), 1e-3f)
        assertEquals(1.112f, FishLeapR1.shutterChargeScale(4440f), 1e-3f)
    }

    @Test
    fun dualFishBezierCurvesStartAtOriginAndConvergeOnBothEndsOfTitle() {
        val origin = Offset(347f, 768f)
        val leftEnd = Offset(200f, 1180f)
        val rightEnd = Offset(494f, 1180f)

        val l0 = FishLeapR1.fishBezierPoint(origin, leftEnd, -1f, 0f, 1f)
        val lMid = FishLeapR1.fishBezierPoint(origin, leftEnd, -1f, 0.5f, 1f)
        val l1 = FishLeapR1.fishBezierPoint(origin, leftEnd, -1f, 1f, 1f)
        assertEquals(origin.x, l0.x, 1e-3f)
        assertTrue("cyan fish arcs left", lMid.x < origin.x - 100f)
        assertEquals(leftEnd.x, l1.x, 1e-3f)
        assertEquals(leftEnd.y, l1.y, 1e-3f)

        val r0 = FishLeapR1.fishBezierPoint(origin, rightEnd, 1f, 0f, 1f)
        val rMid = FishLeapR1.fishBezierPoint(origin, rightEnd, 1f, 0.5f, 1f)
        val r1 = FishLeapR1.fishBezierPoint(origin, rightEnd, 1f, 1f, 1f)
        assertEquals(origin.x, r0.x, 1e-3f)
        assertTrue("gold fish arcs right", rMid.x > origin.x + 100f)
        assertEquals(rightEnd.x, r1.x, 1e-3f)
        assertEquals(rightEnd.y, r1.y, 1e-3f)

        // Launch stagger is 30ms (cyan leads gold), matching reveal.html (4980 vs 5010).
        assertEquals(30f, abs(FishLeapR1.GOLD_FISH_START_MS - FishLeapR1.CYAN_FISH_START_MS), 0f)
    }
}
