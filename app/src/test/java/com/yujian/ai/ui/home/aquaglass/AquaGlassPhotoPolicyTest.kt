package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hero card photo gate.
 *
 * The 80% rule is the V2.2 product decision: a card-ratio window may cut background and even a fin
 * tip, but it must keep at least 80% of the trusted fish body — and the fish must not end up under
 * the wave panel.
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
    ) = decideAquaGlassPhoto(
        cardWidthDp = cardW,
        cardHeightDp = cardH,
        photoInsetDp = inset,
        panelRectCardDp = panel,
        sourceWidthPx = srcW,
        sourceHeightPx = srcH,
        boundingBox = box,
        subjectAmbiguous = ambiguous,
    )

    @Test
    fun `3 by 4 hand-held photo fills the V22 card without bands`() {
        // the exact geometry the user photographed: 3:4, fish spanning most of the frame
        val decision = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f))
        assertTrue("coverage ${decision.coverageCard}", decision.coverageCard > 0.80f)
        assertTrue(decision.coverageCard >= 0.88f)
        assertEquals(AquaGlassPhotoMode.FULL_BLEED, decision.mode)
        assertNotNull(decision.subjectRetention)
        assertTrue(decision.subjectRetention!! >= 0.80f)
        // the wave panel is an overlay by design: partial overlap is expected and still fills
        assertTrue("occlusion ${decision.panelOcclusion}", decision.panelOcclusion!! in 0.05f..0.6f)
    }

    @Test
    fun `tall 9 by 16 fish that fills the frame keeps the whole frame`() {
        // a fish touching both ends cannot survive a 0.739 window: 20%+ of the body would be cut
        val decision = decide(1080, 1920, bbox(0.10f, 0.01f, 0.90f, 0.99f))
        assertTrue(decision.coverageCard < 0.80f)
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue(decision.reason.contains("SUBJECT_RETENTION"))
        assertTrue(decision.subjectRetention!! < 0.80f)
    }

    @Test
    fun `tall photo with a compact fish still fills`() {
        val decision = decide(1080, 1920, bbox(0.15f, 0.32f, 0.85f, 0.68f))
        assertEquals(AquaGlassPhotoMode.FULL_BLEED, decision.mode)
        assertTrue(decision.subjectRetention!! >= 0.80f)
    }

    @Test
    fun `fish hidden under the wave panel vetoes the fill`() {
        // fish core sits at the very bottom of the frame -> the card window pushes it behind the panel
        val decision = decide(1080, 1920, bbox(0.2f, 0.90f, 0.8f, 0.99f))
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue("occlusion ${decision.panelOcclusion}", (decision.panelOcclusion ?: 0f) > 0.6f)
    }

    @Test
    fun `no trusted subject keeps the frame and never invents a box`() {
        val decision = decide(1080, 1920, null)
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertEquals(null, decision.subjectRetention)
        assertTrue(decision.plan!!.fallbackReason.name.contains("MISSING_BBOX"))
    }

    @Test
    fun `ambiguous subject is treated as unsafe`() {
        val decision = decide(1080, 1920, bbox(0.1f, 0.2f, 0.9f, 0.8f), ambiguous = true)
        assertEquals(AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS, decision.mode)
        assertTrue(decision.plan!!.fallbackReason.name.contains("AMBIGUOUS"))
    }

    @Test
    fun `coverage denominator is the full card outline not the media viewport`() {
        val decision = decide(3000, 4000, bbox(0.1f, 0.1f, 0.9f, 0.9f))
        // media coverage is slightly higher than card coverage because of the frozen 10 px inset
        assertTrue(decision.coverageMedia > decision.coverageCard)
        assertTrue(decision.coverageCard > 0.85f)
    }

    @Test
    fun `invalid geometry reports no photo instead of guessing`() {
        val decision = decide(0, 0, null)
        assertEquals(AquaGlassPhotoMode.NO_PHOTO, decision.mode)
        assertEquals("NO_GEOMETRY", decision.reason)
    }
}