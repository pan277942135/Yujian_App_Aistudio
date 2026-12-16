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

    private val cardW = 237.6f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = cardW * 10f / 555f
    private val panel = AquaGlassBox(
        left = cardW * 11f / 555f,
        top = cardH * 534f / 744f,
        right = cardW * 545f / 555f,
        bottom = cardH * 733f / 744f,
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
        // the exact geometry the user photographed: 3:4, fish spanning most of the frame
        val decision = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f))
        assertTrue("coverage ${decision.coverageCard}", decision.coverageCard >= 0.88f)
        assertEquals(AquaGlassPhotoMode.FULL_BLEED, decision.mode)
        assertNotNull(decision.subjectRetention)
        assertTrue(decision.subjectRetention!! >= AquaGlassReference.SUBJECT_RETENTION_THRESHOLD)
        // whole-body overlap may exist (the panel is an authored overlay) …
        assertTrue("occlusion ${decision.panelOcclusion}", (decision.panelOcclusion ?: 0f) > 0f)
        // … but the body *core* must stay clear of it.
        assertTrue(
            "core ${decision.panelCoreOcclusion}",
            (decision.panelCoreOcclusion ?: 0f) <= AquaGlassReference.PANEL_OCCLUSION_LIMIT,
        )
    }

    @Test
    fun `9 by 16 fish touching both ends is never force-filled`() {
        val decision = decide(1080, 1920, bbox(0.10f, 0.01f, 0.90f, 0.99f))
        // Coverage may well clear 0.80 (the card is tall), but subject protection still refuses the
        // window: "high coverage" alone is never permission to cut the fish.
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue(decision.reason, decision.reason.contains("SUBJECT_RETENTION_BELOW"))
        assertTrue(decision.subjectRetention!! < AquaGlassReference.SUBJECT_RETENTION_THRESHOLD)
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
    fun `fish body core behind the wave panel vetoes the fill`() {
        // fish core sits at the very bottom of the frame -> the card window puts it behind the panel
        val decision = decide(1080, 1920, bbox(0.2f, 0.90f, 0.8f, 0.99f))
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue(
            "core ${decision.panelCoreOcclusion}",
            (decision.panelCoreOcclusion ?: 0f) > AquaGlassReference.PANEL_OCCLUSION_LIMIT,
        )
        assertTrue(decision.reason, decision.reason.startsWith("PANEL_CORE_OCCLUSION"))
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
        // Media coverage is higher because it excludes both the frozen inset and rounded corners.
        assertTrue(decision.coverageMedia > decision.coverageCard)
        assertTrue(decision.coverageCard > 0.85f)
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
        val decision = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f))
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
