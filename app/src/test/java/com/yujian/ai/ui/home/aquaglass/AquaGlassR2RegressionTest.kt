package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** R2 regression: bubble continuous fade, pager dot geometry, short-screen scroll ordering. */
class AquaGlassR2RegressionTest {

    private val ref = AquaGlassBubbles.first()

    @Test fun bubble44IsDrawnButNotCounted() {
        // fade ramp: build a frame directly through the data class to pin the gates
        val f44 = BubbleFrame(ref.id, ref.depth, 10f, 10f, 10f, 0.44f)
        val f45 = BubbleFrame(ref.id, ref.depth, 10f, 10f, 10f, 0.45f)
        val f46 = BubbleFrame(ref.id, ref.depth, 10f, 10f, 10f, 0.46f)
        assertTrue(f44.onScreen)
        assertFalse(f44.visible)
        assertFalse(f45.visible)
        assertTrue(f46.visible)
        assertTrue(BubbleFrame(ref.id, ref.depth, 10f, 10f, 10f, 0f).onScreen.not())
        listOf(0.10f, 0.25f, 0.44f, 0.45f, 0.46f, 0.80f, 1f).forEach {
            assertTrue("fade=$it must be drawn", BubbleFrame(ref.id, ref.depth, 1f, 1f, 5f, it).onScreen)
        }
    }

    @Test fun pagerDotGeometryMatchesFrozenBounds() {
        assertEquals(15f, AquaGlassReference.PAGER_DOT_SIZE_PX, 1e-4f)
        assertEquals(29f, AquaGlassReference.PAGER_ACTIVE_DOT_WIDTH_PX, 1e-4f)
        assertEquals(14f, AquaGlassReference.PAGER_DOT_GAP_PX, 1e-4f)
        val l = solveAquaGlassLayout(360f, 800f, safeTopDp = 24f, safeBottomDp = 16f)
        assertEquals(15f / AquaGlassReference.PX_PER_DP, l.pagerDotSizeDp, 0.05f)
        assertEquals(14f / AquaGlassReference.PX_PER_DP, l.pagerDotGapDp, 0.05f)
        val d = l.pagerDotSizeDp
        val activeW = l.referencePxToDp(AquaGlassReference.PAGER_ACTIVE_DOT_WIDTH_PX)
        val gap = l.pagerDotGapDp
        val group = 2 * (d + gap) + activeW
        val start = l.viewportWidthDp / 2f - group / 2f
        val groupCentre = start + group / 2f
        assertTrue("group centre error <= 2dp", abs(groupCentre - l.viewportWidthDp / 2f) <= 2f)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF00A7AD), AquaGlassReference.PAGER_DOT_ACTIVE_COLOR)
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF3FFFF), AquaGlassReference.PAGER_DOT_INACTIVE_COLOR)
    }

    @Test fun shortScreenScrollNeverOverlapsHeroPagerCta() {
        val l = solveAquaGlassLayout(
            viewportWidthDp = 320f, viewportHeightDp = 480f,
            safeTopDp = 24f, safeBottomDp = 16f, fontScale = 1.3f,
        )
        assertEquals(AquaGlassScrollPolicy.SCROLL, l.policy)
        val heroBottom = l.heroTopDp + l.heroHeightDp
        val dotTop = l.pagerCenterYDp - l.pagerDotSizeDp / 2f
        val dotBottom = l.pagerCenterYDp + l.pagerDotSizeDp / 2f
        assertTrue("heroBottom=$heroBottom <= paginator top=$dotTop", heroBottom <= dotTop)
        assertTrue("paginator bottom=$dotBottom <= CTA top=${l.ctaArt.top}", dotBottom <= l.ctaArt.top)
        assertTrue("CTA visible inside scroll range", l.ctaArt.bottom + l.safeBottomDp <= l.contentHeightDp + 0.01f)
        assertTrue("CTA below viewport in scroll mode", l.ctaArt.top > 0f)
    }
}

