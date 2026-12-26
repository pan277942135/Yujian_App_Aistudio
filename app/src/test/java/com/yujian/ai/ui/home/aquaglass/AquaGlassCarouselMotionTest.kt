package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.catches.BsideStatus
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.recorddetail.FishRecordDetailGeometryResolver
import com.yujian.ai.ui.recorddetail.FishRecordDetailPresentation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AquaGlassCarouselMotionTest {

    @Test
    fun distance_smoothDistance_and_dipDp_follow_contract() {
        assertEquals(0f, AquaGlassCarouselMotion.distance(100f, 100f, 200f), 1e-4f)
        assertEquals(0.5f, AquaGlassCarouselMotion.distance(200f, 100f, 200f), 1e-4f)
        assertEquals(-1f, AquaGlassCarouselMotion.distance(-500f, 100f, 200f), 1e-4f)
        assertEquals(1f, AquaGlassCarouselMotion.distance(900f, 100f, 200f), 1e-4f)
        assertEquals(0f, AquaGlassCarouselMotion.distance(200f, 100f, 0f), 1e-4f)

        assertEquals(0f, AquaGlassCarouselMotion.smoothDistance(0f), 1e-4f)
        assertEquals(0.5f, AquaGlassCarouselMotion.smoothDistance(0.5f), 1e-4f)
        assertEquals(1f, AquaGlassCarouselMotion.smoothDistance(1f), 1e-4f)

        assertEquals(0f, AquaGlassCarouselMotion.dipDp(0f, allowDip = true), 1e-4f)
        assertEquals(3f, AquaGlassCarouselMotion.dipDp(0.5f, allowDip = true), 1e-4f)
        assertEquals(0f, AquaGlassCarouselMotion.dipDp(1f, allowDip = true), 1e-4f)
        assertEquals(0f, AquaGlassCarouselMotion.dipDp(0.5f, allowDip = false), 1e-4f)
    }

    @Test
    fun cardZIndex_orders_closer_to_center_on_top_and_preserves_tie_winner() {
        assertTrue(AquaGlassCarouselMotion.cardZIndex(0.1f) > AquaGlassCarouselMotion.cardZIndex(0.8f))
        assertTrue(
            AquaGlassCarouselMotion.cardZIndex(0.5f, wasOnTopOnTie = true) >
                AquaGlassCarouselMotion.cardZIndex(-0.5f, wasOnTopOnTie = false),
        )
    }

    @Test
    fun targetPageDelta_prioritizes_velocity_and_never_jumps_more_than_one_page() {
        assertEquals(0, AquaGlassCarouselMotion.targetPageDelta(draggedOffsetPages = 0.05f, velocityPagesPerSec = 0.85f))
        assertEquals(1, AquaGlassCarouselMotion.targetPageDelta(0.05f, 0.851f))
        assertEquals(-1, AquaGlassCarouselMotion.targetPageDelta(draggedOffsetPages = 0.45f, velocityPagesPerSec = -0.90f))
        assertEquals(1, AquaGlassCarouselMotion.targetPageDelta(draggedOffsetPages = 0.31f, velocityPagesPerSec = 0.0f))
        assertEquals(-1, AquaGlassCarouselMotion.targetPageDelta(draggedOffsetPages = -0.31f, velocityPagesPerSec = 0.0f))
        assertEquals(0, AquaGlassCarouselMotion.targetPageDelta(draggedOffsetPages = 0.29f, velocityPagesPerSec = 0.50f))
        assertEquals(1, AquaGlassCarouselMotion.targetPageDelta(draggedOffsetPages = 2.4f, velocityPagesPerSec = 5.0f))
    }

    @Test
    fun pressScale_applies_only_to_center_card() {
        assertEquals(1f, AquaGlassCarouselMotion.pressScale(isCenterCard = false, pressProgress = 1f), 1e-4f)
        assertEquals(1f, AquaGlassCarouselMotion.pressScale(isCenterCard = true, pressProgress = 0f), 1e-4f)
        assertEquals(0.992f, AquaGlassCarouselMotion.pressScale(isCenterCard = true, pressProgress = 1f), 1e-4f)
        assertEquals(0.996f, AquaGlassCarouselMotion.pressScale(isCenterCard = true, pressProgress = 0.5f), 1e-4f)
    }

    @Test
    fun resolveTapAction_handles_scroll_side_center_and_dedup() {
        assertEquals(
            AquaGlassCarouselMotion.TapAction.SETTLE_ONLY,
            AquaGlassCarouselMotion.resolveTapAction(
                isSideCard = true,
                isScrollingOrDragging = true,
                isPageSettled = false,
                isTransitionActive = false,
                alreadyNavigating = false,
            ),
        )
        assertEquals(
            AquaGlassCarouselMotion.TapAction.CENTER_SIDE_CARD,
            AquaGlassCarouselMotion.resolveTapAction(
                isSideCard = true,
                isScrollingOrDragging = false,
                isPageSettled = true,
                isTransitionActive = false,
                alreadyNavigating = false,
            ),
        )
        assertEquals(
            AquaGlassCarouselMotion.TapAction.OPEN_DETAIL,
            AquaGlassCarouselMotion.resolveTapAction(
                isSideCard = false,
                isScrollingOrDragging = false,
                isPageSettled = true,
                isTransitionActive = false,
                alreadyNavigating = false,
            ),
        )
        assertEquals(
            AquaGlassCarouselMotion.TapAction.NONE,
            AquaGlassCarouselMotion.resolveTapAction(
                isSideCard = false,
                isScrollingOrDragging = false,
                isPageSettled = true,
                isTransitionActive = true,
                alreadyNavigating = false,
            ),
        )
        assertEquals(
            AquaGlassCarouselMotion.TapAction.NONE,
            AquaGlassCarouselMotion.resolveTapAction(
                isSideCard = false,
                isScrollingOrDragging = false,
                isPageSettled = true,
                isTransitionActive = false,
                alreadyNavigating = true,
            ),
        )
    }

    @Test
    fun glintGain_stays_within_0_to_004_and_peaks_at_75ms() {
        assertEquals(0f, AquaGlassCarouselMotion.glintGain(0L), 1e-5f)
        assertEquals(0.04f, AquaGlassCarouselMotion.glintGain(75L), 1e-5f)
        assertEquals(0f, AquaGlassCarouselMotion.glintGain(220L), 1e-5f)
        assertEquals(0f, AquaGlassCarouselMotion.glintGain(500L), 1e-5f)
        for (ms in 0L..240L step 5L) {
            val g = AquaGlassCarouselMotion.glintGain(ms)
            assertTrue("glintGain out of range at ${ms}ms: $g", g in 0f..0.04f)
        }
        assertEquals(0.5f, AquaGlassCarouselMotion.glintSweepProgress(110L), 1e-4f)
    }

    @Test
    fun maskEligibility_rejects_missing_or_mismatched_masks_honestly() {
        val missing = CatchAlphaMaskEligibility(recordId = "r1", hasPersistedAlphaMask = false)
        assertFalse(missing.isEligible)
        assertEquals(AquaGlassCarouselMotion.GLINT_REASON_DISABLED, missing.disableReason)

        val mismatch = CatchAlphaMaskEligibility(
            recordId = "r2",
            hasPersistedAlphaMask = true,
            maskVersion = "v1",
            sourceDigestSha256 = "aaa",
            expectedSourceDigestSha256 = "bbb",
            exifMatches = true,
            isLoaded = true,
        )
        assertFalse(mismatch.isEligible)
        assertEquals("MASK_GLINT_DISABLED_VERSION_MISMATCH", mismatch.disableReason)

        val ambiguous = mismatch.copy(expectedSourceDigestSha256 = "aaa", multiFishOrOccluded = true)
        assertFalse(ambiguous.isEligible)
        assertEquals("MASK_GLINT_DISABLED_AMBIGUOUS_SUBJECT", ambiguous.disableReason)

        val valid = mismatch.copy(expectedSourceDigestSha256 = "aaa")
        assertTrue(valid.isEligible)
        assertNull(valid.disableReason)
    }

    @Test
    fun singleShotGlintGate_skips_first_display_return_refresh_and_repeats() {
        val eligibleB = CatchAlphaMaskEligibility(
            recordId = "B",
            hasPersistedAlphaMask = true,
            maskVersion = "v1",
            sourceDigestSha256 = "digest",
            expectedSourceDigestSha256 = "digest",
            exifMatches = true,
            isLoaded = true,
        )
        val missingB = CatchAlphaMaskEligibility(recordId = "B", hasPersistedAlphaMask = false)
        val gate = SingleShotGlintGate(initialSettledRecordId = null)

        // First display never fires.
        assertFalse(gate.shouldTriggerOnSettle("A", isReturningFromDetail = false, isSameRecordRefresh = false, eligibility = eligibleB))
        // Returning from Detail never fires.
        assertFalse(gate.shouldTriggerOnSettle("B", isReturningFromDetail = true, isSameRecordRefresh = false, eligibility = eligibleB))
        // Same-record refresh never fires.
        assertFalse(gate.shouldTriggerOnSettle("B", isReturningFromDetail = false, isSameRecordRefresh = true, eligibility = eligibleB))
        // Real switch with valid mask fires once.
        gate.resetTo("A")
        assertTrue(gate.shouldTriggerOnSettle("B", isReturningFromDetail = false, isSameRecordRefresh = false, eligibility = eligibleB))
        // Repeat of same switch A->B does not fire again.
        gate.resetTo("A")
        assertFalse(gate.shouldTriggerOnSettle("B", isReturningFromDetail = false, isSameRecordRefresh = false, eligibility = eligibleB))

        // Real switch with missing mask stays disabled.
        val gateNoMask = SingleShotGlintGate(initialSettledRecordId = "A")
        assertFalse(gateNoMask.shouldTriggerOnSettle("B", isReturningFromDetail = false, isSameRecordRefresh = false, eligibility = missingB))
    }

    @Test
    fun transition_timings_follow_r2_photo_and_preserve_flip_and_recovery() {
        assertEquals(395, CatchDetailTransitionTimings.OPEN_TOTAL_MS)
        assertEquals(300, CatchDetailTransitionTimings.RETURN_TOTAL_MS)
        assertEquals(890, CatchDetailTransitionTimings.FLIP_MS)
        assertEquals(5000L, CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS)
        assertEquals(160, CatchDetailTransitionTimings.FALLBACK_FADE_MS)

        assertEquals(0f, CatchDetailTransitionTimings.chromeExit(0f), 1e-4f)
        assertEquals(1f, CatchDetailTransitionTimings.chromeExit(1f), 1e-4f)
        assertEquals(0f, CatchDetailTransitionTimings.photoMove(0.05f), 1e-4f)
        assertEquals(1f, CatchDetailTransitionTimings.photoMove(0.85f), 1e-4f)
        assertTrue(CatchDetailTransitionTimings.metaReveal(0.6f) in 0f..1f)
        assertTrue(CatchDetailTransitionTimings.noteReveal(0.7f) in 0f..1f)
        assertEquals(0f, CatchDetailTransitionTimings.galleryReveal(0.5f), 1e-4f)
        assertEquals(1f, CatchDetailTransitionTimings.galleryReveal(1f), 1e-4f)
    }

    @Test
    fun detail_opened_from_home_suppresses_auto_bside_flip() {
        assertFalse(
            FishRecordDetailPresentation.shouldAutoRevealBside(
                status = BsideStatus.READY,
                hasAsset = true,
                firstRevealDone = false,
                fromHome = true,
            ),
        )
        assertTrue(
            FishRecordDetailPresentation.shouldAutoRevealBside(
                status = BsideStatus.READY,
                hasAsset = true,
                firstRevealDone = false,
                fromHome = false,
            ),
        )

        val sample = RemoteCatch(
            id = "c1",
            imageUrl = "https://example.test/c1.jpg",
            speciesId = "grass_carp",
            speciesName = "草鱼",
            confidence = 0.9f,
            modelVersion = "m1",
            capturedAt = "2026-12-18T08:28:00Z",
            createdAt = "2026-12-18T08:28:00Z",
            lengthCm = 42.6f,
            weightKg = 1.28f,
            location = "浙江·千岛湖",
            bsideStatus = BsideStatus.READY,
        )
        assertEquals("42.6 cm · 1.28 kg · 浙江 · 千岛湖", FishRecordDetailPresentation.heroMetaLine(sample))
    }

    @Test
    fun detail_hero_height_buckets_follow_image_aspect_contract() {
        val landscape = FishRecordDetailGeometryResolver.resolveHeroHeightDp(heroWidthDp = 353, imageAspectRatio = 16f / 9f)
        assertTrue("landscape $landscape out of 226..250", landscape in 226..250)

        val square = FishRecordDetailGeometryResolver.resolveHeroHeightDp(heroWidthDp = 353, imageAspectRatio = 1.0f)
        assertTrue("square $square out of 260..290", square in 260..290)

        val portrait = FishRecordDetailGeometryResolver.resolveHeroHeightDp(heroWidthDp = 353, imageAspectRatio = 3f / 4f)
        assertTrue("portrait $portrait out of 300..334", portrait in 300..334)

        val tabletLandscape = FishRecordDetailGeometryResolver.resolveHeroHeightDp(heroWidthDp = 512, imageAspectRatio = 1.5f)
        assertTrue("tablet landscape should scale above phone bucket", tabletLandscape > landscape)
    }
}
