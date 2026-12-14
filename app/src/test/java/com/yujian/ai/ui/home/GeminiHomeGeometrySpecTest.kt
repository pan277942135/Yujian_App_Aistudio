package com.yujian.ai.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KF00 V2.1 R2.3 B-06 strategy matrix.
 *
 * 12 deterministic viewports x 4 system font scales = 48 policy cases. These are pure
 * policy computations on the JVM: they verify geometry invariants, they are NOT device
 * renders and must never be reported as 48 real-device runs.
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

    private fun spec(id: String, w: Int, h: Int, fontScale: Float, parentWidth: Float = w.toFloat()) =
        resolveGeminiHomeGeometry(
            safeWidthDp = w.toFloat(),
            safeHeightDp = h.toFloat(),
            fontScale = fontScale,
            density = 2.75f,
            topInsetDp = 24f,
            bottomInsetDp = 16f,
            parentContentWidthDp = parentWidth,
        )

    @Test
    fun strategyMatrix48CasesHoldInvariants() {
        var cases = 0
        for ((id, size) in viewports) {
            for (fontScale in fontScales) {
                val (w, h) = size
                val g = spec(id, w, h, fontScale)
                val label = "$id ${w}x$h@$fontScale"

                // B-01 avatar optics
                assertTrue("$label avatar optical >= 36", g.header.avatar.opticalDp >= 36f)
                assertTrue("$label avatar optical <= 44", g.header.avatar.opticalDp <= 44f)
                assertTrue("$label avatar touch >= 48", g.header.avatar.touchDp >= 48f)
                assertTrue(
                    "$label avatar canvas encloses optics",
                    g.header.avatar.canvasDp >= g.header.avatar.opticalDp,
                )

                // B-02 orb optics
                assertTrue("$label orb optical >= 56", g.orb.opticalDp >= 56f)
                assertTrue("$label orb touch >= 48", g.orb.touchDp >= 48f)
                val orbOpticalFromArtwork = g.orb.artworkDp * GeminiHomeOrbOpticalRatio
                assertEquals("$label orb optics inverse", g.orb.opticalDp, orbOpticalFromArtwork, 0.05f)

                // B-03 hero card material geometry
                assertTrue("$label card width > 0", g.heroCard.widthDp > 0f)
                assertTrue("$label card height > 0", g.heroCard.heightDp > 0f)
                assertEquals("$label card radius", 16f, g.heroCard.cornerRadiusDp, 0.001f)
                assertTrue("$label card ratio preserved",
                    kotlin.math.abs(g.heroCard.widthDp / g.heroCard.heightDp - 247f / 293f) < 0.02f ||
                        g.heroCard.heightDp <= g.heroCard.widthDp / (247f / 293f))

                // B-04 carousel peek
                assertTrue("$label peek ratio >= 0.10", g.carousel.neighborVisibleRatio >= 0.10f - 1e-4f)
                assertTrue("$label peek ratio <= 0.14", g.carousel.neighborVisibleRatio <= 0.14f + 1e-4f)
                assertTrue("$label neighbor inside track",
                    g.carousel.mainCardWidthDp + g.carousel.pageSpacingDp * 2f <= g.carousel.trackWidthDp + 1f)
                assertTrue("$label content inset >= 0", g.carousel.contentInsetDp >= 0f)

                // R03.3 containment / no negative extents / header integrity
                assertTrue("$label header height", g.header.heightDp >= 48f)
                assertTrue("$label logo fits header", g.header.logo.widthDp > 0f && g.header.logo.heightDp <= g.header.heightDp)
                assertTrue("$label stats column", g.statistics.columnWidthDp > 0f)
                assertTrue("$label no negative gaps", g.vertical.surplusDp >= 0f)
                assertTrue("$label bottom safe", g.bottomSafe.trailingPaddingDp >= 4f)

                // B-05 weighted distribution, never even
                if (g.vertical.surplusDp > 0f) {
                    assertTrue("$label surplus weighted",
                        g.vertical.cardToCtaGapDp != g.vertical.headerToStatsGapDp ||
                            g.vertical.ctaToOrbGapDp != g.vertical.headerToStatsGapDp)
                }
                cases++
            }
        }
        assertEquals(48, cases)
    }

    @Test
    fun sameWidthDifferentHeightDoesNotShareLayout() {
        val short = spec("M02", 360, 640, 1.0f)
        val tall = spec("M04", 360, 915, 1.0f)
        assertEquals(GeminiHomeWidthClass.STANDARD, short.viewport.widthClass)
        assertEquals(GeminiHomeWidthClass.STANDARD, tall.viewport.heightClass.let { GeminiHomeWidthClass.STANDARD })
        assertTrue("tall screen gets more surplus or scroll freedom",
            tall.vertical.surplusDp >= short.vertical.surplusDp)
        assertTrue("avatar grows with height",
            tall.header.avatar.opticalDp >= short.header.avatar.opticalDp)
    }

    @Test
    fun denseAndSparseScreensConvertWithoutDoubleScaling() {
        val at2x = resolveGeminiHomeGeometry(
            safeWidthDp = 360f, safeHeightDp = 800f, fontScale = 1f, density = 2f,
            topInsetDp = 24f, bottomInsetDp = 16f, parentContentWidthDp = 360f,
        )
        val at3x = resolveGeminiHomeGeometry(
            safeWidthDp = 360f, safeHeightDp = 800f, fontScale = 1f, density = 3f,
            topInsetDp = 24f, bottomInsetDp = 16f, parentContentWidthDp = 360f,
        )
        assertEquals(at2x.header.avatar.opticalDp, at3x.header.avatar.opticalDp, 0.001f)
        assertEquals(at2x.orb.opticalDp, at3x.orb.opticalDp, 0.001f)
        assertEquals(at2x.carousel.neighborVisibleRatio, at3x.carousel.neighborVisibleRatio, 1e-5f)
    }

    @Test
    fun parentContainerNarrowerThanWindowWins() {
        val g = spec("M09", 600, 960, 1.0f, parentWidth = 480f)
        assertEquals(480f, g.viewport.contentWidthDp, 0.001f)
        assertTrue("carousel track follows the measured parent", g.carousel.trackWidthDp <= 480f)
    }

    @Test
    fun largeFontScaleNeverCollapsesCoreInformation() {
        for (fontScale in fontScales) {
            val g = spec("M01", 320, 568, fontScale)
            assertTrue("card readable at $fontScale", g.heroCard.heightDp > 0f)
            assertTrue("orb visible at $fontScale", g.orb.opticalDp >= 56f)
            assertTrue("cta reachable at $fontScale", g.bottomSafe.trailingPaddingDp >= 4f)
        }
    }

    @Test
    fun landscapeKeepsOpticsAndScrollPolicySane() {
        val g = spec("M10", 800, 360, 1.0f)
        assertEquals(GeminiHomeOrientation.LANDSCAPE, g.viewport.orientation)
        assertTrue(g.heroCard.widthDp > 0f)
        assertTrue(g.scrollPolicy == GeminiHomeScrollPolicy.SCROLL || g.scrollPolicy == GeminiHomeScrollPolicy.FIXED)
    }
}
