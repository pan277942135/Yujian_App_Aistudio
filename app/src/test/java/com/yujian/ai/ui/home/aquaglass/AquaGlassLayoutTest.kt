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
    fun `reference 360x800 reproduces the frozen master proportions`() {
        val l = layout(360f, 800f)
        assertEquals(AquaGlassScrollPolicy.FIXED, l.policy)
        // hero width 66% of the viewport, height 39.8% of the screen (555/744 ratio)
        assertTrue("hero width ${l.heroWidthDp}", abs(l.heroWidthDp - 237.6f) < 2.4f)
        assertEquals(0.745968f, l.heroWidthDp / l.heroHeightDp, 0.001f)
        assertEquals(180f, l.heroLeftDp + l.heroWidthDp / 2f, 2f)
        assertTrue("hero height ${l.heroHeightDp}", abs(l.heroHeightDp - 318.5f) < 3.2f)
        // frozen corner radius and photo inset keep their ratio to the card
        assertEquals(49f / 555f, l.heroCornerRadiusDp / l.heroWidthDp, 0.002f)
        assertEquals(10f / 555f, l.heroPhotoInsetDp / l.heroWidthDp, 0.002f)
        // CTA optical diameter 86 +-4 dp
        assertTrue("cta optical ${l.ctaOpticalDp}", abs(l.ctaOpticalDp - 86f) <= 4f)
        assertTrue(l.ctaTouchDp >= 48f)
        // anchors within 2.5% of the 800 dp height
        val tolerance = 800f * 0.025f
        assertEquals(176.4f, l.statNumberBaselineYDp, tolerance)
        assertEquals(196.1f, l.statLabelBaselineYDp, tolerance)
        assertEquals(274.4f, l.heroTopDp, tolerance)
        assertEquals(611.7f, l.pagerCenterYDp, tolerance)
        assertEquals(741f, l.ctaLabelBaselineYDp, tolerance)
        // panel is 534x199 at (11,534) of the 555x744 card
        assertEquals(534f / 555f, l.panelWidthDp / l.heroWidthDp, 0.002f)
        assertEquals(199f / 744f, l.panelHeightDp / l.heroHeightDp, 0.002f)
        assertEquals(11f / 555f, l.panelOffsetXDp / l.heroWidthDp, 0.002f)
        assertEquals(534f / 744f, l.panelOffsetYDp / l.heroHeightDp, 0.002f)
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
        // The scroll range must contain the whole button, not a viewport-clamped stub of it.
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
        // the peek is a frozen fraction of the viewport, independent of how many records exist
        assertEquals(0.172414f, l.sideVisibleDp / l.viewportWidthDp, 0.001f)
    }

    @Test
    fun `pager track step is the measured step not the card width`() {
        val l = solveAquaGlassLayout(
            viewportWidthDp = 360f,
            viewportHeightDp = 800f,
            safeTopDp = 24f,
            safeBottomDp = 16f,
        )
        assertTrue(l.pagerPageSpacingDp < 0f)
        assertEquals(l.pagerStepDp - l.heroWidthDp, l.pagerPageSpacingDp, 0.001f)
        // step must expose the frozen peek on both sides
        assertEquals(0.327586f * 360f + 0.42f * l.heroWidthDp, l.pagerStepDp, 0.5f)
    }

    @Test
    fun `side card visible band matches the frozen 17 percent`() {
        val l = layout(360f, 800f)
        // neighbour centre after the pager step, then its scaled half width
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
        // the card keeps its frozen aspect even when the page scrolls
        assertEquals(0.745968f, small.heroWidthDp / small.heroHeightDp, 0.001f)
    }

    @Test
    fun `status bar taller than the master pushes the whole rhythm down`() {
        val base = layout(360f, 800f, top = 0f)
        val tall = layout(360f, 800f, top = 100f)
        val delta = tall.brandWordmark.top - base.brandWordmark.top
        assertTrue(delta > 0f)
        assertEquals(delta, tall.statNumberBaselineYDp - base.statNumberBaselineYDp, 0.01f)
        assertEquals(delta, tall.albumTitleBaselineYDp - base.albumTitleBaselineYDp, 0.01f)
    }

    @Test
    fun `large screens keep proportions instead of pinning reference pixels`() {
        val l = layout(412f, 915f)
        assertEquals(0.659929f, l.heroWidthDp / l.viewportWidthDp, 0.03f)
        assertTrue(l.heroWidthDp > 237.6f)
        assertEquals(AquaGlassScrollPolicy.FIXED, l.policy)
        assertTrue(l.ctaArt.bottom < l.viewportHeightDp - l.safeBottomDp)
        assertTrue(l.ctaLabelBaselineYDp > l.ctaArt.bottom)
    }

    @Test
    fun `bottom anchored chrome never crosses the navigation inset`() {
        for (h in listOf(640f, 700f, 800f, 869f, 915f)) {
            val l = layout(360f, h)
            if (l.policy == AquaGlassScrollPolicy.SCROLL) {
                // R2-08: in SCROLL the CTA sits in content coordinates below the pager and is
                // fully reachable inside contentHeight (never pinned over the hero).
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
    fun `pager step keeps the side card outside the hero card`() {
        val l = layout(360f, 800f)
        assertTrue(l.pagerStepDp < l.heroWidthDp)
        assertTrue(l.pagerStepDp > l.heroWidthDp * 0.85f)
        assertEquals((l.viewportWidthDp - l.heroWidthDp) / 2f, l.pagerContentPaddingDp, 0.01f)
    }
}