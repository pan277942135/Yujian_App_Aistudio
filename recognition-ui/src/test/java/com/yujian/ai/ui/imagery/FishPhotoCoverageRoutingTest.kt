package com.yujian.ai.ui.imagery

import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KF00 V2.1 / V2.2 routing contract.
 *
 * V2.1 asked "can a card-ratio window contain the detector box plus a 4%-12% safety margin", which
 * is unreachable for hand-held whole-fish shots (the fish already fills the frame). V2.2 keeps the
 * same 0.80 number but applies it to the fish body: the card is filled whenever at least 80% of the
 * fish survives the largest card-ratio window the geometry allows. Below that, the whole frame is
 * kept instead of being force-fitted.
 */
class FishPhotoCoverageRoutingTest {

    private val cardAspect = 247f / 293f

    private fun plan(
        width: Int,
        height: Int,
        box: NormalizedFishBox?,
        confidence: Float = 0.9f,
        ambiguous: Boolean = false,
        threshold: Float = FishPhotoCropPlanner.COVERAGE_FILL_THRESHOLD,
        retentionThreshold: Float = FishPhotoCropPlanner.SUBJECT_RETENTION_FILL_THRESHOLD,
    ) = FishPhotoCropPlanner.plan(
        sourceWidthPx = width,
        sourceHeightPx = height,
        targetAspectRatio = cardAspect,
        boundingBox = box?.let { FishPhotoBoundingBox(it, confidence) },
        primaryAmbiguous = ambiguous,
        coverageFillThreshold = threshold,
        subjectRetentionThreshold = retentionThreshold,
    )

    @Test
    fun defaultThresholdIsTheEightyPercentProductContract() {
        assertEquals(0.80f, FishPhotoCropPlanner.COVERAGE_FILL_THRESHOLD, 1e-6f)
    }

    @Test
    fun midasLikePortraitWholeFishIsFilled() {
        // 鳜鱼 type: portrait shot of a whole fish standing in frame.
        val p = plan(1080, 1440, NormalizedFishBox(0.28f, 0.18f, 0.74f, 0.84f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertTrue(p.fillsCard)
        assertEquals(1f, p.coverageSafe, 1e-6f)
        val crop = requireNotNull(p.cropRect)
        assertEquals(cardAspect, crop.aspectRatio, 0.001f)
        assertTrue(crop.contains(requireNotNull(p.orientedBoundingBox)))
        assertTrue("fill must keep the crop inside the source", crop.left >= 0f && crop.top >= 0f)
        assertTrue(crop.right <= 1080f && crop.bottom <= 1440f)
    }

    @Test
    fun carpLikeLandscapeIsFilledAndTrimsBackgroundNotTheFish() {
        // 鲤鱼 type: landscape shot, fish centred with background around it.
        val p = plan(1600, 1200, NormalizedFishBox(0.24f, 0.26f, 0.74f, 0.72f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        val crop = requireNotNull(p.cropRect)
        assertTrue(crop.contains(requireNotNull(p.orientedBoundingBox)))
        assertEquals(cardAspect, crop.aspectRatio, 0.001f)
        // Filling a portrait card from a 4:3 source must crop background: the kept window is
        // narrower than the source, which is exactly the "trim the irrelevant background" step.
        assertTrue("crop should discard horizontal background", crop.width < 1600f * 0.95f)
    }

    @Test
    fun yellowCatfishLikeWideSubjectKeepsTheWholeFrame() {
        // 黄骨鱼 type: a long fish that spans almost the whole 16:9 frame. Any card-ratio window
        // that contains it is taller than the photo, so filling would cut head or tail.
        val p = plan(1920, 1080, NormalizedFishBox(0.02f, 0.40f, 0.98f, 0.58f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, p.mode)
        assertTrue(p.keepsWholeFrame)
        assertNull(p.cropRect)
        assertTrue("coverage must be reported honestly", p.coverageSafe <= 0.80f)
        assertEquals(
            FishPhotoCropPlanner.fitCoverage(1920, 1080, cardAspect),
            p.coverageSafe,
            1e-6f,
        )
        assertEquals(FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD, p.fallbackReason)
        assertTrue("the best window would keep under 80% of the fish", p.subjectRetention < 0.80f)
    }

    @Test
    fun coverageIsTheOnlySwitchBetweenFillAndKeep() {
        val box = NormalizedFishBox(0.05f, 0.42f, 0.95f, 0.60f)
        // 1.33:1 photo with a wide fish: no card-ratio window can contain it.
        val keep = plan(1600, 1200, box)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, keep.mode)

        // Raising the threshold above the achievable coverage must not turn it into a fill.
        val stillKeep = plan(1600, 1200, box, threshold = 0.79f)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, stillKeep.mode)

        // A containable subject always reaches coverage 1.0, so it fills for every sane threshold.
        val fill = plan(1600, 1200, NormalizedFishBox(0.30f, 0.30f, 0.70f, 0.70f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, fill.mode)
        // A threshold nobody would raise still has to behave coherently: the safe window exists
        // (coverage 1.0) but is refused, and a keep decision never ships a crop window.
        val absurd = plan(1600, 1200, NormalizedFishBox(0.30f, 0.30f, 0.70f, 0.70f), threshold = 1f)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, absurd.mode)
        assertEquals(1f, absurd.coverageSafe, 1e-6f)
        assertEquals(FishPhotoFallbackReason.COVERAGE_BELOW_FILL_THRESHOLD, absurd.fallbackReason)
        assertNull("a keep decision never ships a crop window", absurd.cropRect)
    }

    @Test
    fun missingGeometryNeverReachesTheFillBranch() {
        val noBox = plan(1600, 1200, null)
        val ambiguous = plan(1600, 1200, NormalizedFishBox(0.3f, 0.3f, 0.7f, 0.7f), ambiguous = true)
        val weak = plan(1600, 1200, NormalizedFishBox(0.3f, 0.3f, 0.7f, 0.7f), confidence = 0.4f)
        listOf(noBox, ambiguous, weak).forEach {
            assertEquals(FishPhotoDisplayMode.FALLBACK_SAFE_FUSION, it.mode)
            assertNull(it.cropRect)
            assertTrue("fallback must still report a coverage", it.coverageSafe in 0f..1f)
        }
    }

    @Test
    fun fitCoverageMatchesThePlainFitAreaForTypicalAspects() {
        // 16:9 into a 247:293 card: fit by width, so the clear share is cardAspect / photoAspect.
        assertEquals(cardAspect / (16f / 9f), FishPhotoCropPlanner.fitCoverage(1920, 1080, cardAspect), 1e-5f)
        // 1:1 source: fit by height.
        assertEquals(cardAspect / 1f, FishPhotoCropPlanner.fitCoverage(1000, 1000, cardAspect), 1e-5f)
        // A source with the card's own aspect covers everything.
        assertEquals(1f, FishPhotoCropPlanner.fitCoverage(2470, 2930, cardAspect), 1e-5f)
    }

    @Test
    fun retainedPlanFieldsStayBackwardCompatible() {
        val p = plan(1080, 1440, NormalizedFishBox(0.28f, 0.18f, 0.74f, 0.84f))
        assertNotNull(p.orientedBoundingBox)
        assertTrue(p.retainsWholeBoundingBox)
        assertEquals(0.80f, p.coverageFillThreshold, 1e-6f)
        assertEquals(FishPhotoFallbackReason.NONE, p.fallbackReason)
    }
    // ---------------------------------------------------------------------------------------------
    // KF00 V2.2: the 80% contract now applies to the fish body, not to "can a window contain the
    // box plus padding". A hand-held 3:4 shot whose fish touches the top and bottom of the frame is
    // the dominant real-world case and must be filled, sacrificing at most a glove edge.
    // ---------------------------------------------------------------------------------------------

    @Test
    fun defaultSubjectRetentionThresholdIsAlsoEightyPercent() {
        assertEquals(0.80f, FishPhotoCropPlanner.SUBJECT_RETENTION_FILL_THRESHOLD, 1e-6f)
        val p = plan(1080, 1440, NormalizedFishBox(0.28f, 0.02f, 0.74f, 0.98f))
        assertEquals(0.80f, p.subjectRetentionThreshold, 1e-6f)
    }

    @Test
    fun handheldPortraitWholeFishThatOverflowsTheCardIsFilled() {
        // Measured from the user's real device shot: 3:4 portrait, nose at 2% and tail at 98% of
        // the frame height, so no window can contain the box together with any safety margin.
        val p = plan(1080, 1440, NormalizedFishBox(0.28f, 0.02f, 0.74f, 0.98f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertTrue(p.fillsCard)
        assertEquals(FishPhotoFallbackReason.NONE, p.fallbackReason)
        val crop = requireNotNull(p.cropRect)
        assertEquals(cardAspect, crop.aspectRatio, 0.001f)
        assertEquals("the window must span the full photo width", 1080f, crop.width, 0.5f)
        assertTrue("filling cuts the top", crop.top > 1f)
        assertTrue("filling cuts the bottom", crop.bottom < 1439f)
        assertTrue("at least 80% of the fish survives", p.subjectRetention >= 0.80f)
        assertTrue("and in practice almost all of it", p.subjectRetention > 0.90f)
        assertFalse("a best-effort fill cannot contain the whole box", p.retainsWholeBoundingBox)
        assertEquals(1f, p.coverageSafe, 1e-6f)
    }

    @Test
    fun narrowPortraitWholeFishIsStillKeptWhole() {
        // 9:16: the window only keeps 66.7% of the frame height, so a fish spanning the frame would
        // lose a third of its body - far below the 80% retention contract.
        val p = plan(1080, 1920, NormalizedFishBox(0.24f, 0.02f, 0.76f, 0.98f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, p.mode)
        assertTrue(p.keepsWholeFrame)
        assertNull(p.cropRect)
        assertEquals(FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD, p.fallbackReason)
        assertTrue(p.subjectRetention < 0.80f)
        assertEquals(
            FishPhotoCropPlanner.fitCoverage(1080, 1920, cardAspect),
            p.coverageSafe,
            1e-6f,
        )
    }

    @Test
    fun retentionThresholdIsConfigurableAndActuallyBinds() {
        val box = NormalizedFishBox(0.28f, 0.02f, 0.74f, 0.98f)
        val fill = plan(1080, 1440, box)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, fill.mode)

        // Asking for a stricter retention than the geometry can deliver must not ship a crop.
        val strict = plan(1080, 1440, box, retentionThreshold = 0.99f)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, strict.mode)
        assertNull("a keep decision never ships a crop window", strict.cropRect)
        assertEquals(FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD, strict.fallbackReason)

        // A looser contract accepts the same photo too, and never widens the crop beyond the card.
        val loose = plan(1080, 1440, box, retentionThreshold = 0.50f)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, loose.mode)
        assertEquals(cardAspect, requireNotNull(loose.cropRect).aspectRatio, 0.001f)
    }

    @Test
    fun bestEffortWindowSlidesTowardsTheSubjectInsteadOfBlindlyCentering() {
        // A fish low in a 3:4 frame: the window must hug the bottom edge, not split the overflow.
        val p = plan(1080, 1440, NormalizedFishBox(0.18f, 0.58f, 0.82f, 0.99f))
        val crop = requireNotNull(p.cropRect)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertEquals("window must reach the bottom edge", 1440f, crop.bottom, 0.5f)
        assertEquals(1f, p.subjectRetention, 1e-6f)
    }

    @Test
    fun subjectRetentionIsTheOverlapShareOfTheFishBody() {
        val fish = PhotoCropRect(0f, 100f, 100f, 300f) // height 200
        assertEquals(1f, FishPhotoCropPlanner.subjectRetention(PhotoCropRect(0f, 0f, 100f, 400f), fish), 1e-6f)
        // Halving the window height keeps exactly half the body.
        assertEquals(0.5f, FishPhotoCropPlanner.subjectRetention(PhotoCropRect(0f, 0f, 100f, 200f), fish), 1e-6f)
        // A window that misses the fish retains nothing.
        assertEquals(0f, FishPhotoCropPlanner.subjectRetention(PhotoCropRect(0f, 400f, 100f, 500f), fish), 1e-6f)
    }
}
