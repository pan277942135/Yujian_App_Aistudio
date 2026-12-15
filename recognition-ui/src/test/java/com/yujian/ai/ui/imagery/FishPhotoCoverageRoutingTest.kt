package com.yujian.ai.ui.imagery

import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KF00 V2.1 CoverageSafe routing contract.
 *
 * The product rule under test: a photo is only pushed to a full-bleed fill when the clear original
 * photo can cover more than 80% of the card *without cutting the fish*. Everything at or below the
 * threshold keeps the whole frame instead of being force-fitted.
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
    ) = FishPhotoCropPlanner.plan(
        sourceWidthPx = width,
        sourceHeightPx = height,
        targetAspectRatio = cardAspect,
        boundingBox = box?.let { FishPhotoBoundingBox(it, confidence) },
        primaryAmbiguous = ambiguous,
        coverageFillThreshold = threshold,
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
        assertEquals(FishPhotoFallbackReason.ASPECT_CANNOT_CONTAIN_SUBJECT, p.fallbackReason)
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
}