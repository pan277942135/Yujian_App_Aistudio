package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** R2-06A/B/C software tests: immutable RenderPlan determinism + 0.799/0.800/0.801 boundary. */
class AquaGlassR2RenderPlanTest {
    private val cardW = 237.6f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = cardW * 10f / 555f
    private val panel = AquaGlassBox(
        cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
        cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
        cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) / AquaGlassReference.HERO_W_PX,
        cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) / AquaGlassReference.HERO_H_PX,
    )
    private fun bbox(x1: Float, y1: Float, x2: Float, y2: Float) =
        FishPhotoBoundingBox(NormalizedFishBox(x1, y1, x2, y2), 0.9f)
    private fun decide(w: Int, h: Int, box: FishPhotoBoundingBox?, ambiguous: Boolean = false, threshold: Float = AquaGlassReference.COVERAGE_FILL_THRESHOLD) =
        decideAquaGlassPhoto(cardW, cardH, inset, panel, w, h, box, ambiguous, coverageThreshold = threshold)

    @Test fun planIsDeterministicAndHashIsStable() {
        val a = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f)).renderPlan
        val b = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f)).renderPlan
        assertNotNull(a)
        assertEquals(a!!.planHash, b!!.planHash)
        assertEquals(64, a.planHash.length)
        assertEquals(AquaGlassReference.FROZEN_PACK_SHA256, a.assetVersion)
    }

    @Test fun planHashChangesWithPhotoSizeBoxAndCardGeometry() {
        val base = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f)).renderPlan!!
        val otherSize = decide(3001, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f)).renderPlan!!
        val otherBox = decide(3000, 4000, bbox(0.10f, 0.06f, 0.90f, 0.94f)).renderPlan!!
        val scaledPanel = AquaGlassBox(panel.left * 1.02f, panel.top * 1.02f, panel.right * 1.02f, panel.bottom * 1.02f)
        val otherCard = decideAquaGlassPhoto(cardW * 1.02f, cardH * 1.02f, inset * 1.02f, scaledPanel, 3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f)).renderPlan!!
        assertNotEquals(base.planHash, otherSize.planHash)
        assertNotEquals(base.planHash, otherBox.planHash)
        assertNotEquals(base.planHash, otherCard.planHash)
    }

    @Test fun coverageBoundaryBehavesAt0799_0800_0801() {
        // Find a longitudinal subject whose measured coverage is ~0.80 of the full card.
        val box = bbox(0.06f, 0.20f, 0.94f, 0.80f)
        val c = decide(3000, 4000, box).coverageCard
        assertTrue("measured coverage $c", c > 0.75f && c < 0.95f)
        val below = decide(3000, 4000, box, threshold = 0.799f)
        val at = decide(3000, 4000, box, threshold = 0.800f)
        val above = decide(3000, 4000, box, threshold = 0.801f)
        // mode can only get stricter as threshold rises; monotone and never throws
        val order = mapOf(AquaGlassPhotoMode.FULL_BLEED to 0, AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS to 1, AquaGlassPhotoMode.NO_PHOTO to 2)
        assertTrue(order[below.mode]!! <= order[at.mode]!!)
        assertTrue(order[at.mode]!! <= order[above.mode]!!)
        assertNotNull(below.renderPlan)
        assertNotNull(at.renderPlan)
        assertNotNull(above.renderPlan)
    }

    @Test fun landscapeLongFishEdgeAndMultiFishProducePlans() {
        val cases = listOf(
            decide(4000, 3000, bbox(0.03f, 0.30f, 0.97f, 0.70f)),       // landscape long fish
            decide(3000, 4000, bbox(0.15f, 0.02f, 0.85f, 0.98f)),       // head/tail touching edges
            decide(3000, 4000, bbox(0.05f, 0.2f, 0.95f, 0.9f), true),   // multi-fish ambiguous
            decide(3000, 4000, null),                                    // no subject box
            decide(1080, 1920, bbox(0.1f, 0.85f, 0.9f, 0.99f)),          // subject below safe area
        )
        cases.forEach { d ->
            assertNotNull(d.renderPlan)
            assertTrue(d.renderPlan!!.planHash.isNotEmpty())
            assertEquals(d.mode.name, d.renderPlan!!.fillMode)
        }
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, cases[2].mode) // ambiguous -> conservative
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, cases[3].mode) // no subject -> conservative
    }
}
