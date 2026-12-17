package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R3 FINAL FIX — regression guards for the two pure rules introduced by F02 and F05b.
 *
 * F02: the plan crop lives in source pixels while the executor draws a sampled bitmap, so the crop
 * must be *mapped* with one uniform scale (aspect preserved, never per-axis), and the mapping must be
 * exact when the two spaces agree.
 *
 * F05b: text fitting walks down from 1.0 by real measurement and stops at the frozen 0.85 floor —
 * never at the 0.5 the estimate-based path allowed.
 *
 * Both rules are pure, so these tests need no device, no bitmap and no font.
 */
class AquaGlassR3FinalFixTest {

    private val cardW = 237.6f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = cardW * 10f / 555f
    private val panel = AquaGlassBox(
        cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
        cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
        cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) / AquaGlassReference.HERO_W_PX,
        cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) / AquaGlassReference.HERO_H_PX,
    )

    /** A real plan from the single planner (never a hand-built one). */
    private fun planFor(
        w: Int,
        h: Int,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
    ): AquaGlassRenderPlan {
        val bbox = FishPhotoBoundingBox(NormalizedFishBox(x1, y1, x2, y2), 0.9f)
        return decideAquaGlassPhoto(cardW, cardH, inset, panel, w, h, bbox, false).renderPlan!!
    }

    // ---------- F02: source -> bitmap mapping ----------

    @Test fun mappingIsExactWhenPlanAndBitmapAgree() {
        val m = aquaGlassSourceMapping(1152, 1536, 1152, 1536)!!
        assertEquals(1f, m.scale, 0f)
        assertEquals(1f, m.scaleX, 0f)
        assertEquals(1f, m.scaleY, 0f)
        assertEquals(0f, m.anisotropy, 0f)
        assertTrue(m.exact)
    }

    @Test fun mappingUsesOneUniformScaleAndNeverStretches() {
        // media viewport sized bitmap (830x1107) decoded from a 1152x1536 source
        val m = aquaGlassSourceMapping(1152, 1536, 830, 1107)!!
        assertEquals(830f / 1152f, m.scale, 1e-6f)
        assertEquals(830f / 1152f, m.scaleX, 1e-6f)
        assertEquals(1107f / 1536f, m.scaleY, 1e-6f)
        // the applied scale is the smaller axis, i.e. the whole crop always fits inside the bitmap
        assertTrue(m.scale <= m.scaleX + 1e-6f)
        assertTrue(m.scale <= m.scaleY + 1e-6f)
    }

    @Test fun mappingReportsAnisotropyInsteadOfHidingIt() {
        val m = aquaGlassSourceMapping(1000, 1000, 1000, 900)!!
        assertEquals(0.1f, m.anisotropy, 1e-6f)
        assertTrue(!m.exact)
    }

    @Test fun degenerateSizesMapToNull() {
        assertNull(aquaGlassSourceMapping(0, 100, 100, 100))
        assertNull(aquaGlassSourceMapping(100, 100, 0, 0))
    }

    @Test fun fullBleedCropStaysInsideTheSampledBitmap() {
        val plan = planFor(3000, 4000, 0.08f, 0.06f, 0.92f, 0.94f)
        // the executor decodes a media-sized bitmap, i.e. the plan source scaled by ~0.28
        val bmpW = (plan.sourceWidthPx * 0.28f).toInt()
        val bmpH = (plan.sourceHeightPx * 0.28f).toInt()
        val mapped = aquaGlassMapCrop(plan, bmpW, bmpH)!!
        val scale = bmpW.toFloat() / plan.sourceWidthPx.toFloat()
        // proportionally mapped, never clamped into a different visible region
        assertEquals(plan.cropLeftPx * scale, mapped.left, 0.5f)
        assertEquals(plan.cropWidthPx * scale, mapped.width, 1f)
        assertTrue(mapped.left >= 0f)
        assertTrue(mapped.left + mapped.width <= bmpW + 0.5f)
        assertTrue(mapped.top + mapped.height <= bmpH + 0.5f)
    }

    @Test fun mappedCropNeverLeavesTheBitmapEvenForAnOversizedCrop() {
        val plan = planFor(4000, 3000, 0f, 0f, 1f, 1f)
        val mapped = aquaGlassMapCrop(plan, 400, 300)!!
        assertEquals(400f, mapped.width, 0.5f)
        assertEquals(300f, mapped.height, 0.5f)
        assertEquals(0f, mapped.left, 0.5f)
        assertEquals(0f, mapped.top, 0.5f)
    }

    // ---------- F05b: measurement-driven fit with the frozen floor ----------

    @Test fun fitStaysAtOneWhenTheStringFits() {
        val fit = AquaGlassTextFit.solveFit(200f) { f -> 120f * f }
        assertEquals(1f, fit, 0f)
    }

    @Test fun fitShrinksOnlyAsFarAsNeeded() {
        // at 1.0 the string is 210px wide in a 200px slot -> 0.92 of safety room is 194px
        val fit = AquaGlassTextFit.solveFit(200f) { f -> 210f * f }
        assertTrue(fit < 1f)
        assertTrue(210f * fit <= 200f * AquaGlassTextFit.SAFETY + 1e-3f)
        // and it is the largest step that satisfies the rule
        assertTrue(210f * (fit + AquaGlassTextFit.STEP) > 200f * AquaGlassTextFit.SAFETY)
    }

    @Test fun fitNeverGoesBelowTheFrozenFloor() {
        // a 26-character stress address: even 3x the slot only reaches the floor, never 0.5
        val fit = AquaGlassTextFit.solveFit(200f) { f -> 600f * f }
        assertEquals(AquaGlassTextFit.FLOOR, fit, 0f)
        assertTrue(AquaGlassTextFit.atFloor(fit))
        assertTrue(fit >= 0.85f)
    }

    @Test fun degenerateSlotFallsBackToTheFloor() {
        assertEquals(AquaGlassTextFit.FLOOR, AquaGlassTextFit.solveFit(0f) { 0f }, 0f)
        assertEquals(AquaGlassTextFit.FLOOR, AquaGlassTextFit.solveFit(-10f) { 0f }, 0f)
    }

    @Test fun atFloorIsFalseForAnyFitAboveTheFloor() {
        assertTrue(!AquaGlassTextFit.atFloor(1f))
        assertTrue(!AquaGlassTextFit.atFloor(0.87f))
    }
}
