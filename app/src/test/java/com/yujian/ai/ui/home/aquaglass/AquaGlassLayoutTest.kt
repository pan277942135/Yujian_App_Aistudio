package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Responsive contract replay for the V2.2 layout solver.
 *
 * The frozen tolerances are the acceptance numbers from `Responsive.md`:
 * main anchors +-2.5% H, hero width/height +-3 percentage points, center +-2 dp, CTA optical
 * 86 +-4 dp, side card visible width +-3 percentage points.
 */
class AquaGlassLayoutTest {

    private fun layout(w: Float, h: Float, top: Float = 24f, bottom: Float = 24f, fontScale: Float = 1f) =
        solveAquaGlassLayout(
            viewportWidthDp = w,
            viewportHeightDp = h,
            safeTopDp = top,
            safeBottomDp = bottom,
            fontScale = fontScale,
        )

    @Test
    fun `reference 360x800 reproduces the frozen V3_2 proportions`() {
        val l = layout(360f, 800f)
        assertEquals(AquaGlassScrollPolicy.FIXED, l.policy)
        // hero width 620/841 (73.7%), ratio 620/920 (0.673913)
        val expectedW = 360f * AquaGlassReference.HERO_W_PX / AquaGlassReference.CANVAS_W_PX
        val expectedH = expectedW / AquaGlassReference.HERO_RATIO
        assertTrue("hero width ${l.heroWidthDp} vs $expectedW", abs(l.heroWidthDp - expectedW) < 12f)
        assertEquals(AquaGlassReference.HERO_RATIO, l.heroWidthDp / l.heroHeightDp, 0.001f)
        assertEquals(180f, l.heroLeftDp + l.heroWidthDp / 2f, 2f)
        assertTrue("hero height ${l.heroHeightDp} vs $expectedH", abs(l.heroHeightDp - expectedH) < 18f)
        // frozen corner radius and zero photo inset (full-bleed)
        assertEquals(51f / 620f, l.heroCornerRadiusDp / l.heroWidthDp, 0.002f)
        assertEquals(0f, l.heroPhotoInsetDp, 0.001f)
        // CTA optical diameter 86 +-4 dp
        assertTrue("cta optical ${l.ctaOpticalDp}", abs(l.ctaOpticalDp - 86f) <= 4f)
        assertTrue(l.ctaTouchDp >= 48f)
        // anchors within 2.5% of the 800 dp height (nominal canvas 841x1870)
        val tolerance = 800f * 0.025f
        val pxToDp = 360f / AquaGlassReference.CANVAS_W_PX
        assertEquals(AquaGlassReference.STAT_NUMBER_BASELINE_PX * pxToDp, l.statNumberBaselineYDp, tolerance)
        assertEquals(AquaGlassReference.STAT_LABEL_BASELINE_PX * pxToDp, l.statLabelBaselineYDp, tolerance)
        assertEquals(AquaGlassReference.HERO_TOP_PX * pxToDp, l.heroTopDp, tolerance)
        assertEquals(AquaGlassReference.PAGER_CENTER_Y_PX * pxToDp, l.pagerCenterYDp, tolerance)
        assertEquals(AquaGlassReference.CTA_LABEL_BASELINE_PX * pxToDp, l.ctaLabelBaselineYDp, tolerance)
        // panel is full-width 620x196 at (0,724) of the 620x920 card
        assertEquals(1f, l.panelWidthDp / l.heroWidthDp, 0.002f)
        assertEquals(196f / 920f, l.panelHeightDp / l.heroHeightDp, 0.002f)
        assertEquals(0f, l.panelOffsetXDp, 0.002f)
        assertEquals(724f / 920f, l.panelOffsetYDp / l.heroHeightDp, 0.002f)
    }

    @Test
    fun `scroll content height always reaches below the CTA`() {
        val l = solveAquaGlassLayout(
            viewportWidthDp = 320f,
            viewportHeightDp = 480f,
            safeTopDp = 24f,
            safeBottomDp = 16f,
            fontScale = 1.3f,
        )
        assertEquals(AquaGlassScrollPolicy.SCROLL, l.policy)
        assertTrue("content ${l.contentHeightDp} cta ${l.ctaArt.bottom}", l.contentHeightDp > l.ctaArt.bottom)
        assertTrue(l.contentHeightDp > l.ctaLabelBaselineYDp)
    }

    @Test
    fun `single record keeps the hero centred with no neighbour budget`() {
        val l = solveAquaGlassLayout(
            viewportWidthDp = 360f,
            viewportHeightDp = 800f,
            safeTopDp = 24f,
            safeBottomDp = 16f,
        )
        assertEquals(0f, l.heroLeftDp - (l.viewportWidthDp - l.heroWidthDp) / 2f, 0.01f)
        assertEquals(AquaGlassReference.SIDE_VISIBLE_FRACTION, l.sideVisibleDp / l.viewportWidthDp, 0.001f)
    }

    @Test
    fun `pager track step preserves the V3_2 623 to 620 spacing`() {
        val l = solveAquaGlassLayout(
            viewportWidthDp = 360f,
            viewportHeightDp = 800f,
            safeTopDp = 24f,
            safeBottomDp = 16f,
        )
        assertTrue("V3.2 step 623 > 620 gives positive spacing", l.pagerPageSpacingDp > 0f)
        assertEquals(l.pagerStepDp - l.heroWidthDp, l.pagerPageSpacingDp, 0.001f)
        assertEquals(l.heroWidthDp * (623f / 620f), l.pagerStepDp, 0.5f)
    }

    @Test
    fun `side card visible band matches the frozen V3_2 peek`() {
        val l = layout(360f, 800f)
        val neighbourCenter = l.viewportWidthDp / 2f - l.pagerStepDp
        val visibleBand = neighbourCenter + AquaGlassReference.SIDE_SCALE_X * l.heroWidthDp / 2f
        assertEquals(
            AquaGlassReference.SIDE_VISIBLE_FRACTION * l.viewportWidthDp,
            visibleBand,
            l.viewportWidthDp * 0.03f,
        )
    }

    @Test
    fun `short screen with large font prefers one scroll policy over shrinking fonts`() {
        val small = layout(320f, 480f, top = 24f, bottom = 24f)
        assertEquals(AquaGlassScrollPolicy.SCROLL, small.policy)
        val largeFont = layout(360f, 800f, fontScale = 1.8f)
        assertEquals(AquaGlassScrollPolicy.SCROLL, largeFont.policy)
        assertEquals(AquaGlassReference.HERO_RATIO, small.heroWidthDp / small.heroHeightDp, 0.001f)
    }

    @Test
    fun `status bar taller than the master shifts header down without pushing bottom CTA offscreen`() {
        val base = layout(360f, 800f, top = 0f)
        val tall = layout(360f, 800f, top = 100f)
        val delta = tall.brandWordmark.top - base.brandWordmark.top
        assertTrue(delta > 0f)
        assertEquals(delta, tall.statNumberBaselineYDp - base.statNumberBaselineYDp, 0.01f)
        assertEquals(delta, tall.albumTitleBaselineYDp - base.albumTitleBaselineYDp, 0.01f)
        // V3.2 bottom-anchored CTA must not drift down with header safeTop.
        assertTrue(tall.ctaLabelBaselineYDp <= base.ctaLabelBaselineYDp + 0.5f)
    }

    @Test
    fun `large screens keep proportions instead of pinning reference pixels`() {
        val l = layout(412f, 915f)
        assertEquals(AquaGlassReference.HERO_WIDTH_FRACTION, l.heroWidthDp / l.viewportWidthDp, 0.03f)
        assertTrue(l.heroWidthDp > 265f)
        assertEquals(AquaGlassScrollPolicy.FIXED, l.policy)
        assertTrue(l.ctaArt.bottom < l.viewportHeightDp - l.safeBottomDp)
        assertTrue(l.ctaLabelBaselineYDp > l.ctaArt.bottom)
    }

    @Test
    fun `bottom anchored chrome never crosses the navigation inset`() {
        for (h in listOf(640f, 700f, 800f, 869f, 915f)) {
            val l = layout(360f, h)
            if (l.policy == AquaGlassScrollPolicy.SCROLL) {
                assertTrue("h=$h cta bottom ${l.ctaArt.bottom}", l.ctaArt.bottom <= l.contentHeightDp + 0.5f)
                assertTrue("h=$h label ${l.ctaLabelBaselineYDp}", l.ctaLabelBaselineYDp <= l.contentHeightDp + 0.5f)
                assertTrue("h=$h hero<=pager", l.heroTopDp + l.heroHeightDp <= l.pagerCenterYDp)
            } else {
                assertTrue("h=$h cta bottom ${l.ctaArt.bottom}", l.ctaArt.bottom <= h - l.safeBottomDp + 0.5f)
                assertTrue("h=$h label ${l.ctaLabelBaselineYDp}", l.ctaLabelBaselineYDp <= h - l.safeBottomDp + 0.5f)
            }
        }
    }

    @Test
    fun `pager step keeps the side card cleanly separated from the hero card`() {
        val l = layout(360f, 800f)
        val gapBetweenEdges = l.pagerStepDp - l.heroWidthDp / 2f - (l.heroWidthDp * AquaGlassReference.SIDE_SCALE_X) / 2f
        assertTrue("gapBetweenEdges=$gapBetweenEdges must be positive", gapBetweenEdges > 0f)
        assertEquals((l.viewportWidthDp - l.heroWidthDp) / 2f, l.pagerContentPaddingDp, 0.01f)
    }
}