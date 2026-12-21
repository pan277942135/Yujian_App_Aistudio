package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hero card photo gate — frozen Data.md semantics (R1-06).
 *
 * The 80% number is the coverage of the EXIF-corrected, centre-fitted source photo over the
 * **complete rounded card** (panel still counted in the denominator). It is *not* a subject-retention
 * rate: subject retention and wave-panel occlusion are two independent保护 gates.
 */
class AquaGlassPhotoPolicyTest {

    private val cardW = 265.4f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = 0f
    private val panel = AquaGlassBox(
        left = 0f,
        top = cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
        right = cardW,
        bottom = cardH,
    )

    private fun bbox(x1: Float, y1: Float, x2: Float, y2: Float, confidence: Float = 0.9f) =
        FishPhotoBoundingBox(
            box = NormalizedFishBox(x1, y1, x2, y2),
            confidence = confidence,
        )

    private fun decide(
        srcW: Int,
        srcH: Int,
        box: FishPhotoBoundingBox?,
        ambiguous: Boolean = false,
        coverageThreshold: Float = AquaGlassReference.COVERAGE_FILL_THRESHOLD,
    ) = decideAquaGlassPhoto(
        cardWidthDp = cardW,
        cardHeightDp = cardH,
        photoInsetDp = inset,
        panelRectCardDp = panel,
        sourceWidthPx = srcW,
        sourceHeightPx = srcH,
        boundingBox = box,
        subjectAmbiguous = ambiguous,
        coverageThreshold = coverageThreshold,
    )

    @Test
    fun `3 by 4 hand-held photo fills the V22 card without bands`() {
        // Fish sits in the clear area above the bottom wave panel (P0-02 full-box gate).
        val decision = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.58f))
        assertTrue("coverage ${decision.coverageCard}", decision.coverageCard >= 0.88f)
        assertEquals(AquaGlassPhotoMode.FULL_BLEED, decision.mode)
        assertNotNull(decision.subjectRetention)
        assertTrue(decision.subjectRetention!! >= AquaGlassReference.SUBJECT_RETENTION_THRESHOLD)
        // The COMPLETE subject box must stay clear of the panel for an accepted fill.
        assertTrue(
            "full-box occlusion ${decision.panelOcclusion}",
            (decision.panelOcclusion ?: 0f) <= AquaGlassReference.PANEL_OCCLUSION_LIMIT,
        )
        assertEquals(1f, decision.renderPlan!!.fitScaleFactor, 0f)
        assertEquals(0f, decision.renderPlan!!.offsetYDp, 0f)
    }

    @Test
    fun `9 by 16 fish touching both ends is never force-filled`() {
        // V3.2 card (620x920) is taller, so a fish touching both ends truly spans 0..0.99.
        val decision = decide(1080, 1920, bbox(0.10f, 0.00f, 0.90f, 0.99f))
        // Coverage clears 0.80 (the card is tall), but subject safety / panel protection still
        // refuses the window: "high coverage" alone is never permission to cut or hide the fish.
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue(
            decision.reason,
            decision.reason.contains("SUBJECT_RETENTION_BELOW") ||
                decision.reason.contains("COVERAGE_BELOW") ||
                decision.reason.contains("PANEL_SUBJECT_OCCLUSION"),
        )
        assertTrue(decision.subjectRetention != null)
        // A rejected fill recomposes from the full source, not the rejected fill crop.
        assertEquals(1080f, decision.renderPlan!!.cropWidthPx, 0f)
        assertEquals(1920f, decision.renderPlan!!.cropHeightPx, 0f)
    }

    @Test
    fun `landscape photo keeps the bands instead of cropping the fish`() {
        val decision = decide(4000, 3000, bbox(0.05f, 0.2f, 0.95f, 0.8f))
        assertTrue(decision.coverageCard < 0.80f)
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
    }

    @Test
    fun `coverage boundary is the frozen 0_80 switch`() {
        val base = decide(3000, 4000, bbox(0.1f, 0.15f, 0.9f, 0.55f))
        val c = base.coverageCard
        assertTrue("coverage $c", c > 0.5f && c < 0.999f)
        // 0.1 pp below the measured coverage: fill allowed; 0.1 pp above: no forced fill.
        assertEquals(AquaGlassPhotoMode.FULL_BLEED, decide(3000, 4000, bbox(0.1f, 0.15f, 0.9f, 0.55f), coverageThreshold = (c - 0.001f)).mode)
        assertEquals(
            AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS,
            decide(3000, 4000, bbox(0.1f, 0.15f, 0.9f, 0.55f), coverageThreshold = (c + 0.001f)).mode,
        )
    }

    @Test
    fun `full fish box behind the wave panel vetoes the fill and avoidance engages`() {
        // P0-02: a bottom-edge fish (tail/fins included) is judged with its COMPLETE box, so the
        // old center-only inset can no longer hide the overlap.
        val decision = decide(1080, 1920, bbox(0.2f, 0.86f, 0.8f, 0.99f))
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue(
            "full-box occlusion ${decision.panelOcclusion}",
            (decision.panelOcclusion ?: 0f) > AquaGlassReference.PANEL_OCCLUSION_LIMIT,
        )
        assertTrue(decision.reason, decision.reason.startsWith("PANEL_SUBJECT_OCCLUSION"))
        val plan = decision.renderPlan!!
        // Rejected fill must not keep a fill crop: FIT uses the whole oriented source ...
        assertEquals(0f, plan.cropLeftPx, 0f)
        assertEquals(0f, plan.cropTopPx, 0f)
        assertEquals(1080f, plan.cropWidthPx, 0f)
        assertEquals(1920f, plan.cropHeightPx, 0f)
        // ... and must translate up and/or scale down to escape the panel.
        assertTrue(
            "offsetY=${plan.offsetYDp} factor=${plan.fitScaleFactor}",
            plan.offsetYDp < -0.5f || plan.fitScaleFactor < 0.999f,
        )
        assertTrue((decision.panelOcclusionAfterAvoidance ?: 1f) <= decision.panelOcclusion!!)
    }

    @Test
    fun `no trusted subject keeps the frame even at full coverage`() {
        // a 3:4 source covers ~92% of the card, but without a trusted box no fill may be forced
        val decision = decide(3000, 4000, null)
        assertTrue(decision.coverageCard > 0.80f)
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertNull(decision.subjectRetention)
        assertTrue(decision.reason, decision.reason.contains("NO_TRUSTED_SUBJECT"))
    }

    @Test
    fun `ambiguous subject is treated as unsafe`() {
        val decision = decide(3000, 4000, bbox(0.1f, 0.2f, 0.9f, 0.8f), ambiguous = true)
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue(decision.reason, decision.reason.contains("AMBIGUOUS"))
    }

    @Test
    fun `coverage uses the complete rounded card instead of the media viewport`() {
        val decision = decide(3000, 4000, bbox(0.1f, 0.1f, 0.9f, 0.9f))
        // V3.2 has zero photo inset: roundedCardCoverage divides by the rounded card area
        // (excluding the 4 corner cut-offs), so a width-fit 3:4 photo measures slightly higher
        // against the rounded card than against the full rectangular viewport.
        assertTrue(
            "coverageCard=${decision.coverageCard} vs coverageMedia=${decision.coverageMedia}",
            decision.coverageCard > decision.coverageMedia,
        )
        assertTrue(decision.coverageCard > 0.88f)
    }

    @Test
    fun `coverage clips fit photo pixels outside rounded card corners`() {
        val rectangleCoverage = 90f * 90f / (100f * 100f - (4f - Math.PI.toFloat()) * 20f * 20f)
        val actualCoverage = roundedCardCoverage(
            photoWidthDp = 90f,
            photoHeightDp = 90f,
            cardWidthDp = 100f,
            cardHeightDp = 100f,
            cornerRadiusDp = 20f,
        )

        assertTrue("corner-clipped $actualCoverage, rectangle $rectangleCoverage", actualCoverage < rectangleCoverage)
        assertTrue(actualCoverage > 0.83f)
        assertEquals(
            1f,
            roundedCardCoverage(100f, 100f, 100f, 100f, 20f),
            1e-6f,
        )
    }

    @Test
    fun `plan identity is recorded for the production render`() {
        // Subject box kept above the wave panel so the fill gate accepts under P0-02.
        val decision = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.58f))
        assertEquals(decision.reason, AquaGlassPhotoMode.FULL_BLEED, decision.mode)
        assertTrue(decision.planId, decision.planId.startsWith("plan:full_bleed"))
        assertTrue(decision.planId, decision.planId.contains("cov="))
    }

    @Test
    fun `invalid geometry reports no photo instead of guessing`() {
        val decision = decide(0, 0, null)
        assertEquals(AquaGlassPhotoMode.NO_PHOTO, decision.mode)
        assertEquals("NO_GEOMETRY", decision.reason)
    }
}
