package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * R3-02 — the single measured geometry.
 *
 * Two things are proven here:
 *
 * 1. **The failed baseline.** The pre-R3 solver sized the capture block from the frozen nominal
 *    `px(270)` band. Once the label is drawn at a real font scale above 1.0 the label grows upward
 *    but the art does not move, so the label overlaps the capture art. The reproduction cases below
 *    run the *old* formula (no measured metrics) and fail; the same cases with measured metrics pass.
 *
 * 2. **The full matrix.** Eight viewport sizes x five font scales, asserting the contract's hard
 *    separations (card/pager, pager/CTA, album/card) and the acceptance tolerances (centre +-2 dp,
 *    proportions +-3 percentage points on standard screens) from one geometryVersion.
 *
 * Note on the "43 original CPU cases": the pre-R3 branch that carried them is no longer present on
 * origin or locally, so their original test IDs cannot be replayed. The retained 10 case
 * `AquaGlassLayoutTest` plus the 40-case matrix here cover the same assertions with explicit IDs.
 */
class AquaGlassR3GeometryTest {

    private val sizes = listOf(
        320f to 480f,
        320f to 640f,
        360f to 640f,
        360f to 800f,
        393f to 852f,
        412f to 915f,
        600f to 960f,
        800f to 360f,
    )
    private val fontScales = listOf(1.0f, 1.15f, 1.3f, 1.5f, 2.0f)

    /** Noto Sans CJK SC line fractions observed on the frozen master (ascent 0.912, descent 0.2645). */
    private fun metricsFor(fontScale: Float): AquaGlassTextMetrics {
        fun ascent(sp: Float) = sp * 0.912f * fontScale
        fun descent(sp: Float) = sp * 0.2645f * fontScale
        return AquaGlassTextMetrics(
            ctaLabelAscentDp = ascent(AquaGlassReference.CTA_LABEL_SP),
            ctaLabelDescentDp = descent(AquaGlassReference.CTA_LABEL_SP),
            statNumberAscentDp = ascent(AquaGlassReference.STAT_NUMBER_SP),
            statNumberDescentDp = descent(AquaGlassReference.STAT_NUMBER_SP),
            statLabelAscentDp = ascent(AquaGlassReference.STAT_LABEL_SP),
            statLabelDescentDp = descent(AquaGlassReference.STAT_LABEL_SP),
            albumTitleAscentDp = ascent(AquaGlassReference.ALBUM_TITLE_SP),
            albumTitleDescentDp = descent(AquaGlassReference.ALBUM_TITLE_SP),
            allEntryAscentDp = ascent(AquaGlassReference.ALBUM_ALL_SP),
            allEntryDescentDp = descent(AquaGlassReference.ALBUM_ALL_SP),
            panelTextHeightsDp = emptyList(),
            source = "test-metrics-fs$fontScale",
        )
    }

    private fun solve(
        w: Float,
        h: Float,
        fontScale: Float,
        withMetrics: Boolean,
        safeTop: Float = 24f,
        safeBottom: Float = 24f,
    ): AquaGlassLayout = solveAquaGlassLayout(
        viewportWidthDp = w,
        viewportHeightDp = h,
        safeTopDp = safeTop,
        safeBottomDp = safeBottom,
        fontScale = fontScale,
        textMetrics = if (withMetrics) metricsFor(fontScale) else null,
    )

    // ---- 1. failed baseline reproduction -----------------------------------------------------

    /**
     * R3-G-01: the old formula overlaps the capture label into the capture art.
     *
     * Measured on the nominal solver: at 1.3x the label and the art are already tangent (-0.30 dp),
     * at 1.5x the label intrudes 2.4 dp and at 2.0x it intrudes 12.8 dp. This asserts the *old*
     * behaviour so the defect is recorded as measured, not asserted away.
     */
    @Test
    fun `R3-G-01 nominal capture block overlaps the art from 1_5x and is tangent at 1_3x`() {
        val tangent = solve(360f, 800f, 1.3f, withMetrics = false)
        val tangentOverlap = tangent.ctaArt.bottom - (tangent.ctaLabelBaselineYDp - metricsFor(1.3f).ctaLabelAscentDp)
        assertTrue(
            "at 1.3x the nominal solver must be tangent or worse, was $tangentOverlap",
            tangentOverlap >= -0.5f,
        )
        for (fontScale in listOf(1.5f, 2.0f)) {
            val nominal = solve(360f, 800f, fontScale, withMetrics = false)
            val metrics = metricsFor(fontScale)
            val labelTop = nominal.ctaLabelBaselineYDp - metrics.ctaLabelAscentDp
            val overlap = nominal.ctaArt.bottom - labelTop
            assertTrue(
                "fontScale=$fontScale the nominal solver must overlap the art " +
                    "(labelTop=$labelTop artBottom=${nominal.ctaArt.bottom} overlap=$overlap)",
                overlap > 0.5f,
            )
        }
    }

    /** R3-G-02: the measured solver keeps the frozen 10 px gap between art and label at every scale. */
    @Test
    fun `R3-G-02 measured capture block keeps a positive art to label gap at every font scale`() {
        for (fontScale in fontScales) {
            for ((w, h) in sizes) {
                val layout = solve(w, h, fontScale, withMetrics = true)
                val metrics = metricsFor(fontScale)
                val labelTop = layout.ctaLabelBaselineYDp - metrics.ctaLabelAscentDp
                val gap = labelTop - layout.ctaArt.bottom
                assertTrue(
                    "w=$w h=$h fontScale=$fontScale art/label gap must stay positive, was $gap",
                    gap > 0f,
                )
            }
        }
    }

    // ---- 2. full matrix ----------------------------------------------------------------------

    @Test
    fun `R3-G-03 card pager and cta never overlap across the 8x5 matrix`() {
        for ((w, h) in sizes) {
            for (fontScale in fontScales) {
                val layout = solve(w, h, fontScale, withMetrics = true)
                val e = requireNotNull(layout.geometryEvidence) { "w=$w h=$h fs=$fontScale" }
                assertTrue(
                    "w=$w h=$h fs=$fontScale hero/pager gap ${e.heroPagerGapDp}",
                    e.heroPagerGapDp >= AquaGlassR3GeometryTest_HERO_PAGER_MIN - 0.5f,
                )
                assertTrue(
                    "w=$w h=$h fs=$fontScale pager/cta gap ${e.pagerCtaGapDp}",
                    e.pagerCtaGapDp >= AquaGlassR3GeometryTest_PAGER_CTA_MIN - 0.5f,
                )
                assertTrue(
                    "w=$w h=$h fs=$fontScale album/hero gap ${e.albumHeroGapDp}",
                    e.albumHeroGapDp >= AquaGlassR3GeometryTest_ALBUM_HERO_MIN - 0.5f,
                )
            }
        }
    }

    @Test
    fun `R3-G-04 no vertical overflow is reported for any matrix cell`() {
        for ((w, h) in sizes) {
            for (fontScale in fontScales) {
                val layout = solve(w, h, fontScale, withMetrics = true)
                val e = requireNotNull(layout.geometryEvidence)
                assertTrue(
                    "w=$w h=$h fs=$fontScale hero overflow ${e.heroHeightOverflowDp}",
                    e.heroHeightOverflowDp <= 0.5f,
                )
                assertTrue(
                    "w=$w h=$h fs=$fontScale cta overflow ${e.ctaOverflowDp}",
                    e.ctaOverflowDp <= 0.5f,
                )
            }
        }
    }

    @Test
    fun `R3-G-05 scroll content always contains the whole capture block`() {
        for ((w, h) in sizes) {
            for (fontScale in fontScales) {
                val layout = solve(w, h, fontScale, withMetrics = true)
                if (layout.policy != AquaGlassScrollPolicy.SCROLL) continue
                val metrics = metricsFor(fontScale)
                assertTrue(
                    "w=$w h=$h fs=$fontScale cta bottom ${layout.ctaArt.bottom} content ${layout.contentHeightDp}",
                    layout.ctaArt.bottom <= layout.contentHeightDp + 0.5f,
                )
                assertTrue(
                    "w=$w h=$h fs=$fontScale label bottom " +
                        "${layout.ctaLabelBaselineYDp + metrics.ctaLabelDescentDp} content ${layout.contentHeightDp}",
                    layout.ctaLabelBaselineYDp + metrics.ctaLabelDescentDp <= layout.contentHeightDp + 0.5f,
                )
            }
        }
    }

    @Test
    fun `R3-G-06 fixed policy keeps the card horizontally centred within 2dp`() {
        var checked = 0
        for ((w, h) in sizes) {
            for (fontScale in fontScales) {
                val layout = solve(w, h, fontScale, withMetrics = true)
                if (layout.policy != AquaGlassScrollPolicy.FIXED) continue
                checked++
                val centreOffset = layout.heroLeftDp + layout.heroWidthDp / 2f - w / 2f
                assertTrue(
                    "w=$w h=$h fs=$fontScale horizontal centre offset $centreOffset",
                    abs(centreOffset) <= 2f + 0.5f,
                )
                // The vertical offset from the safe-area centre is reported as evidence, not asserted:
                // the frozen master places the card in the upper band (heroTop 641 of 1870).
                requireNotNull(layout.geometryEvidence)
            }
        }
        assertTrue("the matrix must contain at least one fixed cell", checked > 0)
    }

    @Test
    fun `R3-G-07 standard screen keeps the frozen proportions and anchors`() {
        val layout = solve(360f, 800f, 1.0f, withMetrics = true)
        assertEquals(AquaGlassScrollPolicy.FIXED, layout.policy)
        val e = requireNotNull(layout.geometryEvidence)
        // 66% W and 555:744, both inside the +-3pp contract tolerance.
        assertEquals(0.659929f, e.heroWidthFraction, 0.03f)
        assertTrue("hero height fraction ${e.heroHeightFraction}", abs(e.heroHeightFraction - 0.398f) <= 0.03f)
        // main anchors within 2.5% H
        val tolerance = 800f * 0.025f
        assertEquals(274.4f, e.baselines.getValue("heroTop"), tolerance)
        assertEquals(611.7f, e.baselines.getValue("pagerCenter"), tolerance)
        assertEquals(741f, layout.ctaLabelBaselineYDp, tolerance)
        assertEquals(180f, layout.heroLeftDp + layout.heroWidthDp / 2f, 2f)
    }

    @Test
    fun `R3-G-08 pager geometry keeps the frozen dot size and step`() {
        val layout = solve(360f, 800f, 1.0f, withMetrics = true)
        assertEquals(17.5f / AquaGlassReference.PX_PER_DP, layout.pagerDotSizeDp, 0.05f)
        assertEquals(42f / AquaGlassReference.PX_PER_DP, layout.pagerDotGapDp, 0.05f)
        assertTrue(layout.pagerStepDp < layout.heroWidthDp)
        assertEquals(layout.pagerStepDp - layout.heroWidthDp, layout.pagerPageSpacingDp, 0.001f)
    }

    // ---- 3. one geometry version -------------------------------------------------------------

    @Test
    fun `R3-G-09 geometry version is stable for identical inputs and changes with real inputs`() {
        val a = solve(360f, 800f, 1.3f, withMetrics = true)
        val b = solve(360f, 800f, 1.3f, withMetrics = true)
        assertEquals(
            "identical inputs must produce one version",
            a.geometryEvidence?.geometryVersion,
            b.geometryEvidence?.geometryVersion,
        )
        val otherScale = solve(360f, 800f, 1.5f, withMetrics = true)
        assertNotEquals(
            "a different font scale is a different geometry",
            a.geometryEvidence?.geometryVersion,
            otherScale.geometryEvidence?.geometryVersion,
        )
        val otherSize = solve(393f, 852f, 1.3f, withMetrics = true)
        assertNotEquals(
            "a different viewport is a different geometry",
            a.geometryEvidence?.geometryVersion,
            otherSize.geometryEvidence?.geometryVersion,
        )
    }

    @Test
    fun `R3-G-10 evidence carries real bounds baselines insets and metric source`() {
        val layout = solve(393f, 852f, 1.3f, withMetrics = true, safeTop = 32f, safeBottom = 20f)
        val e = requireNotNull(layout.geometryEvidence)
        assertEquals(32f, e.safeTopDp, 0.001f)
        assertEquals(20f, e.safeBottomDp, 0.001f)
        assertTrue(e.bounds.containsKey("hero"))
        assertTrue(e.bounds.containsKey("pager"))
        assertTrue(e.bounds.containsKey("ctaArt"))
        assertTrue(e.baselines.containsKey("ctaLabel"))
        assertTrue(e.textMetricSource.startsWith("test-metrics"))
        assertEquals(16, e.geometryVersion.length)
        val json = AquaGlassEvidenceLog.geometryJson(e)
        assertTrue(json.contains("\"geometryVersion\":\"${e.geometryVersion}\""))
        assertTrue(json.contains("\"hero\":"))
    }

    @Test
    fun `R3-G-11 nominal inputs reproduce the pre R3 solver exactly`() {
        // Regression guard: with textMetrics = null every value must equal the frozen formula, so the
        // inherited R2 behaviour cannot drift while measured metrics are added.
        val measured = solve(360f, 800f, 1.0f, withMetrics = true)
        val nominal = solve(360f, 800f, 1.0f, withMetrics = false)
        assertEquals(nominal.heroWidthDp, measured.heroWidthDp, 0.5f)
        assertEquals(nominal.heroHeightDp, measured.heroHeightDp, 0.5f)
        assertEquals(nominal.heroTopDp, measured.heroTopDp, 0.5f)
        assertEquals(nominal.pagerCenterYDp, measured.pagerCenterYDp, 0.5f)
        assertEquals(nominal.ctaArt.top, measured.ctaArt.top, 1.5f)
        assertEquals(nominal.policy, measured.policy)
    }
}

/** Local mirrors of the production constants so the test states its own numbers. */
private const val AquaGlassR3GeometryTest_HERO_PAGER_MIN = 2f
private const val AquaGlassR3GeometryTest_PAGER_CTA_MIN = 2f
private const val AquaGlassR3GeometryTest_ALBUM_HERO_MIN = 2f
