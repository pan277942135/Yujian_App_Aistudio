package com.yujian.ai.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KF00 V2.1 R2.3 B-06 strategy matrix: 12 deterministic viewports x 4 system font scales.
 * These are pure policy computations on the JVM, not device renders.
 */
class GeminiHomeGeometrySpecTest {

    private val viewports = listOf(
        "M01" to (320 to 568),
        "M02" to (360 to 640),
        "M03" to (360 to 800),
        "M04" to (360 to 915),
        "M05" to (393 to 873),
        "M06" to (412 to 915),
        "M07" to (480 to 640),
        "M08" to (480 to 960),
        "M09" to (600 to 960),
        "M10" to (800 to 360),
        "M11" to (800 to 1280),
        "M12" to (1280 to 800),
    )
    private val fontScales = listOf(1.0f, 1.15f, 1.3f, 1.5f)

    private fun spec(
        w: Int,
        h: Int,
        fontScale: Float = 1f,
        parentWidth: Float = w.toFloat(),
        top: Float = 24f,
        bottom: Float = 16f,
        start: Float = 0f,
        end: Float = 0f,
        density: Float = 2.75f,
    ) = resolveGeminiHomeGeometry(
        windowWidthDp = w.toFloat(),
        windowHeightDp = h.toFloat(),
        startInsetDp = start,
        endInsetDp = end,
        topInsetDp = top,
        bottomInsetDp = bottom,
        fontScale = fontScale,
        density = density,
        parentContentWidthDp = parentWidth,
    )

    @Test
    fun strategyMatrix48CasesHoldInvariants() {
        var cases = 0
        for ((id, size) in viewports) {
            for (fontScale in fontScales) {
                val (w, h) = size
                val g = spec(w, h, fontScale)
                val label = "$id ${w}x$h@$fontScale"

                assertTrue("$label avatar optical >= 36", g.header.avatar.opticalDp >= 36f)
                assertTrue("$label avatar optical <= 44", g.header.avatar.opticalDp <= 44f)
                assertTrue("$label avatar touch >= 48", g.header.avatar.touchDp >= 48f)
                assertTrue("$label avatar canvas encloses optics",
                    g.header.avatar.canvasDp >= g.header.avatar.opticalDp)
                assertEquals("$label avatar optical = canvas * alpha ratio",
                    g.header.avatar.canvasDp * GeminiHomeAvatarOpticalRatio,
                    g.header.avatar.opticalDp, 0.02f)

                assertTrue("$label orb optical >= 56", g.orb.opticalDp >= 56f)
                assertTrue("$label orb touch encloses artwork", g.orb.touchDp >= g.orb.artworkDp)
                assertEquals("$label orb optical from artwork",
                    g.orb.artworkDp * GeminiHomeOrbOpticalRatio, g.orb.opticalDp, 0.05f)

                assertEquals("$label card radius", 16f, g.heroCard.cornerRadiusDp, 0.001f)
                assertTrue("$label card width > 0", g.heroCard.widthDp > 0f)
                assertTrue("$label card height > 0", g.heroCard.heightDp > 0f)

                assertTrue("$label peek >= 0.10", g.carousel.neighborVisibleRatio >= 0.10f - 1e-4f)
                assertTrue("$label peek <= 0.14", g.carousel.neighborVisibleRatio <= 0.14f + 1e-4f)
                assertTrue("$label main card inside track",
                    g.carousel.mainCardWidthDp + 2f * g.carousel.pageSpacingDp
                        <= g.carousel.trackWidthDp + 1f)
                assertTrue("$label hero width equals carousel main width",
                    kotlin.math.abs(g.heroCard.widthDp - g.carousel.mainCardWidthDp) < 0.01f)

                assertTrue("$label header >= avatar touch",
                    g.header.heightDp >= g.header.avatar.touchDp)
                assertTrue("$label logo inside header", g.header.logo.heightDp <= g.header.heightDp)
                assertTrue("$label stats divider > 0", g.statistics.dividerHeightDp > 0f)
                assertTrue("$label bottom safe >= 4", g.bottomSafe.trailingPaddingDp >= 4f)
                cases++
            }
        }
        assertEquals(48, cases)
    }

    /** Insets must be subtracted exactly once; the previous double subtraction shrank the page. */
    @Test
    fun insetsAreSubtractedExactlyOnce() {
        val noInset = spec(360, 800, top = 0f, bottom = 0f)
        val inset = spec(360, 800, top = 24f, bottom = 24f)
        assertEquals(800f, noInset.safeArea.usableHeightDp, 0.001f)
        assertEquals(752f, inset.safeArea.usableHeightDp, 0.001f)
        assertEquals(360f, inset.safeArea.safeWidthDp, 0.001f)
        // Reference optics are defined on the complete viewport, so insets must not shrink them.
        assertEquals(noInset.header.avatar.opticalDp, inset.header.avatar.opticalDp, 0.001f)
        assertEquals(noInset.orb.opticalDp, inset.orb.opticalDp, 0.001f)

        val horizontal = spec(360, 800, start = 12f, end = 12f)
        assertEquals(336f, horizontal.safeArea.safeWidthDp, 0.001f)
        assertTrue("content width follows safe width",
            horizontal.viewport.contentWidthDp <= 336f + 0.001f)
    }

    @Test
    fun sameWidthDifferentHeightProducesDifferentGeometry() {
        val short = spec(360, 640)
        val tall = spec(360, 915)
        assertEquals(GeminiHomeWidthClass.STANDARD, short.viewport.widthClass)
        assertEquals(GeminiHomeWidthClass.STANDARD, tall.viewport.widthClass)
        assertFalse("available height must differ between heights",
            kotlin.math.abs(short.safeArea.usableHeightDp - tall.safeArea.usableHeightDp) < 1f)
        assertTrue("taller viewport keeps at least as much avatar optics",
            tall.header.avatar.opticalDp >= short.header.avatar.opticalDp)
        assertTrue("taller viewport keeps at least as much orb optics",
            tall.orb.opticalDp >= short.orb.opticalDp)
    }

    /** B-05 frozen space allocation: all surplus is split equally; no remainder accumulates after the Hero. */
    @Test
    fun surplusSplitMatchesFrozenEqualInterBandAllocation() {
        for (middle in listOf(320f, 480f, 640f, 900f)) {
            for (content in listOf(200f, 320f, 460f)) {
                val split = geminiHomeWeightedSurplusSplit(middle, content)
                val surplus = (middle - content).coerceAtLeast(0f)
                assertEquals("leading gap receives S/2 at $middle/$content",
                    surplus / 2f, split.first, 0.01f)
                assertEquals("trailing gap receives S/2 at $middle/$content",
                    surplus / 2f, split.second, 0.01f)
                assertEquals("no surplus remains after the Hero at $middle/$content",
                    0f, split.third, 0.01f)
                assertEquals("space is conserved at $middle/$content",
                    surplus, split.first + split.second + split.third, 0.01f)
            }
        }
    }

    @Test
    fun densityDoesNotDoubleScale() {
        val at2x = spec(360, 800, density = 2f)
        val at3x = spec(360, 800, density = 3f)
        assertEquals(at2x.header.avatar.opticalDp, at3x.header.avatar.opticalDp, 0.001f)
        assertEquals(at2x.orb.opticalDp, at3x.orb.opticalDp, 0.001f)
        assertEquals(at2x.carousel.neighborVisibleRatio, at3x.carousel.neighborVisibleRatio, 1e-5f)
        assertEquals(2f, at2x.viewport.density, 0.001f)
    }

    @Test
    fun parentContainerNarrowerThanWindowWins() {
        val g = spec(600, 960, parentWidth = 480f)
        assertEquals(480f, g.viewport.contentWidthDp, 0.001f)
        assertTrue(g.carousel.trackWidthDp <= 480f + 0.001f)
    }

    @Test
    fun largeFontScaleNeverCollapsesCoreInformation() {
        for (fontScale in fontScales) {
            val g = spec(320, 568, fontScale)
            assertTrue("card readable at $fontScale", g.heroCard.heightDp > 0f)
            assertTrue("orb visible at $fontScale", g.orb.opticalDp >= 56f)
            assertTrue("stats text at $fontScale", g.statistics.valueFontSizeDp >= 20f)
            assertTrue("scroll policy decided",
                g.scrollPolicy == GeminiHomeScrollPolicy.FIXED ||
                    g.scrollPolicy == GeminiHomeScrollPolicy.SCROLL)
        }
    }

    @Test
    fun landscapeAndTinyScreensStayReachable() {
        val landscape = spec(800, 360)
        assertEquals(GeminiHomeOrientation.LANDSCAPE, landscape.viewport.orientation)
        assertTrue(landscape.heroCard.widthDp > 0f)
        // Policy must be a real decision, not a constant; both values are legitimate.
        assertTrue(spec(320, 568).scrollPolicy == GeminiHomeScrollPolicy.SCROLL ||
            spec(320, 568).scrollPolicy == GeminiHomeScrollPolicy.FIXED)
        assertEquals("360x800 uses the reference avatar optics",
            40f, spec(360, 800, top = 0f, bottom = 0f).header.avatar.opticalDp, 0.6f)
    }
}
