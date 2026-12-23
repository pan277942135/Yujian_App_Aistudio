package com.yujian.ai.ui.imagery

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.identify.NormalizedSourceRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FishPhotoCropPlannerTest {
    @Test fun homeRetentionBoundaryAndFallback() {
        val box = PhotoCropRect(0f, 250f, 1000f, 600f)
        for (w in 799..801) for (mask in listOf(null, IntArray(1000) { 1 })) {
            val (crop, retention) = FishPhotoCropPlanner.homeWindow(1000, 1000, w / 1000f, box, mask)
            assertEquals(maxOf(800, w).toFloat(), crop.width, .001f)
            assertTrue(retention >= .8f)
            assertEquals(w >= 800, crop.width <= w)
        }
    }

    @Test fun portraitCoverAndLongFish() {
        val box = PhotoCropRect(0f, 0f, 900f, 1600f)
        val middle = IntArray(1600) { if (it in 500..900) 100 else 0 }
        val cover = FishPhotoCropPlanner.homeWindow(900, 1600, .8f, box, middle)
        assertEquals(1125f, cover.first.height, .01f)
        assertEquals(1f, cover.second, 0f)
        val long = FishPhotoCropPlanner.homeWindow(900, 1600, .8f, box)
        assertEquals(1280f, long.first.height, .01f)
        assertEquals(.8f, long.second, .00001f)
    }

    private val sample = NormalizedFishBox(0.1f, 0.2f, 0.4f, 0.7f)

    @Test
    fun yellowFishPixelCropConvertsToValidatedNormalizedHeroGeometry() {
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 640,
            sourceHeightPx = 427,
            targetAspectRatio = 322f / 210f,
            boundingBox = FishPhotoBoundingBox(
                NormalizedFishBox(0.067878835f, 0.08322883f, 0.99690515f, 0.9079427f),
                confidence = .96f,
            ),
        )
        val crop = requireNotNull(plan.cropRect)
        val normalized = requireNotNull(crop.toNormalizedSourceRect(640, 427))

        assertEquals(0f, normalized.left, .001f)
        assertEquals(.00684f, normalized.top, .0001f)
        assertEquals(1f, normalized.right, .001f)
        assertEquals(.98433f, normalized.bottom, .0002f)
        assertTrue(normalized.left < normalized.right)
        assertTrue(normalized.top < normalized.bottom)
    }

    @Test
    fun pixelCropConversionRejectsInvalidSourceAndOutOfRangeGeometry() {
        assertNull(PhotoCropRect(0f, 0f, 10f, 10f).toNormalizedSourceRect(0, 100))
        assertNull(PhotoCropRect(-1f, 0f, 10f, 10f).toNormalizedSourceRect(100, 100))
        assertNull(PhotoCropRect(20f, 0f, 10f, 10f).toNormalizedSourceRect(100, 100))
        assertEquals(
            NormalizedSourceRect(0f, 0f, 1f, 1f),
            PhotoCropRect(0f, 0f, 100f, 100f).toNormalizedSourceRect(100, 100),
        )
    }

    @Test
    fun exifOrientationsTwoThroughEightMapBoundingBoxCornersCorrectly() {
        val expected = mapOf(
            2 to NormalizedFishBox(0.6f, 0.2f, 0.9f, 0.7f),
            3 to NormalizedFishBox(0.6f, 0.3f, 0.9f, 0.8f),
            4 to NormalizedFishBox(0.1f, 0.3f, 0.4f, 0.8f),
            5 to NormalizedFishBox(0.2f, 0.1f, 0.7f, 0.4f),
            6 to NormalizedFishBox(0.3f, 0.1f, 0.8f, 0.4f),
            7 to NormalizedFishBox(0.3f, 0.6f, 0.8f, 0.9f),
            8 to NormalizedFishBox(0.2f, 0.6f, 0.7f, 0.9f),
        )

        expected.forEach { (orientation, box) ->
            val actual = FishPhotoCropPlanner.mapBoxToDisplayedCoordinates(
                sample,
                PhotoExifOrientation.fromValue(orientation),
            )
            assertBoxEquals(box, actual)
        }
    }

    @Test
    fun displayOrientedBoxIsNeverTransformedTwice() {
        val plan = FishPhotoCropPlanner.plan(
            1000,
            1500,
            4f / 3f,
            FishPhotoBoundingBox(
                box = sample,
                confidence = 0.91f,
                coordinateSpace = FishBoxCoordinateSpace.DISPLAY_ORIENTED,
                exifOrientation = PhotoExifOrientation.ROTATE_90,
            ),
        )
        val actual = requireNotNull(plan.orientedBoundingBox)
        assertEquals(100f, actual.left, 0.01f)
        assertEquals(300f, actual.top, 0.01f)
        assertEquals(400f, actual.right, 0.01f)
        assertEquals(1050f, actual.bottom, 0.01f)
    }

    @Test
    fun rawExifCoordinatesAreMappedOnceBeforeCropPlanning() {
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 1000,
            sourceHeightPx = 1500,
            targetAspectRatio = 1f,
            boundingBox = FishPhotoBoundingBox(
                box = sample,
                confidence = 0.91f,
                coordinateSpace = FishBoxCoordinateSpace.RAW_EXIF_SOURCE,
                exifOrientation = PhotoExifOrientation.ROTATE_90,
            ),
        )

        val actual = requireNotNull(plan.orientedBoundingBox)
        assertEquals(300f, actual.left, 0.01f)
        assertEquals(150f, actual.top, 0.01f)
        assertEquals(800f, actual.right, 0.01f)
        assertEquals(600f, actual.bottom, 0.01f)
        assertTrue(plan.retainsWholeBoundingBox)
    }

    @Test
    fun safeCropKeepsTheWholeBoxInsideSourceAndPreservesRequestedRatio() {
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 1200,
            sourceHeightPx = 900,
            targetAspectRatio = 1.4f,
            boundingBox = FishPhotoBoundingBox(
                NormalizedFishBox(0.31f, 0.29f, 0.72f, 0.61f),
                confidence = 0.88f,
            ),
        )
        val crop = requireNotNull(plan.cropRect)
        val fish = requireNotNull(plan.orientedBoundingBox)
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, plan.mode)
        assertTrue(crop.contains(fish))
        assertTrue(crop.left >= 0f && crop.top >= 0f)
        assertTrue(crop.right <= 1200f && crop.bottom <= 900f)
        assertEquals(1.4f, crop.aspectRatio, 0.0001f)
    }

    @Test
    fun labelledLandscapeAndPortraitFixturesKeepTheWholeFishAtOneCardRatio() {
        data class Fixture(
            val name: String,
            val width: Int,
            val height: Int,
            val box: NormalizedFishBox,
        )

        val fixtures = listOf(
            Fixture("landscape-fish", 1600, 900, NormalizedFishBox(0.28f, 0.32f, 0.68f, 0.68f)),
            Fixture("portrait-fish", 900, 1600, NormalizedFishBox(0.35f, 0.20f, 0.65f, 0.80f)),
        )
        val targetRatio = 247f / 293f

        fixtures.forEach { fixture ->
            val plan = FishPhotoCropPlanner.plan(
                sourceWidthPx = fixture.width,
                sourceHeightPx = fixture.height,
                targetAspectRatio = targetRatio,
                boundingBox = FishPhotoBoundingBox(fixture.box, confidence = 0.93f, version = fixture.name),
            )
            val crop = requireNotNull(plan.cropRect) { "${fixture.name} unexpectedly used ${plan.fallbackReason}" }
            val fish = requireNotNull(plan.orientedBoundingBox)

            assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, plan.mode)
            assertTrue("${fixture.name} BBox must be fully retained", crop.contains(fish))
            assertTrue(crop.left >= 0f && crop.top >= 0f)
            assertTrue(crop.right <= fixture.width && crop.bottom <= fixture.height)
            assertEquals(targetRatio, crop.aspectRatio, 0.0001f)
        }
    }

    @Test
    fun allFourImageEdgesRemainCropCandidatesAndUseOppositeSpace() {
        val boxes = listOf(
            NormalizedFishBox(0.001f, 0.40f, 0.091f, 0.52f),
            NormalizedFishBox(0.909f, 0.40f, 0.999f, 0.52f),
            NormalizedFishBox(0.40f, 0.001f, 0.52f, 0.091f),
            NormalizedFishBox(0.40f, 0.909f, 0.52f, 0.999f),
        )
        val edge = listOf("left", "right", "top", "bottom")
        boxes.forEachIndexed { index, box ->
            val plan = FishPhotoCropPlanner.plan(
                1000,
                1000,
                1f,
                FishPhotoBoundingBox(box, 0.9f),
            )
            val crop = requireNotNull(plan.cropRect)
            assertTrue("${edge[index]} edge must remain crop eligible", plan.retainsWholeBoundingBox)
            when (index) {
                0 -> { assertEquals(0f, crop.left, 0.01f); assertTrue(crop.right > 100f) }
                1 -> { assertEquals(1000f, crop.right, 0.01f); assertTrue(crop.left < 900f) }
                2 -> { assertEquals(0f, crop.top, 0.01f); assertTrue(crop.bottom > 100f) }
                3 -> { assertEquals(1000f, crop.bottom, 0.01f); assertTrue(crop.top < 900f) }
            }
        }
    }

    @Test
    fun exactBoundaryOverflowMovesToTheOppositeSideInBothAxes() {
        val left = FishPhotoCropPlanner.expandAxisWithOppositeSideTransfer(1f, 91f, 1000f, 9f)
        val right = FishPhotoCropPlanner.expandAxisWithOppositeSideTransfer(900f, 999f, 1000f, 9f)
        val top = FishPhotoCropPlanner.expandAxisWithOppositeSideTransfer(1f, 91f, 1000f, 9f)
        val bottom = FishPhotoCropPlanner.expandAxisWithOppositeSideTransfer(900f, 999f, 1000f, 9f)
        assertEquals(0f, left.first, 0.001f)
        assertEquals(108f, left.second, 0.001f)
        assertEquals(883f, right.first, 0.001f)
        assertEquals(1000f, right.second, 0.001f)
        assertEquals(0f, top.first, 0.001f)
        assertEquals(108f, top.second, 0.001f)
        assertEquals(883f, bottom.first, 0.001f)
        assertEquals(1000f, bottom.second, 0.001f)
    }

    @Test
    fun safetyMarginRetriesInFrozenOrderAndUsesLargestFeasibleLevel() {
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 100,
            sourceHeightPx = 100,
            targetAspectRatio = 2f,
            boundingBox = FishPhotoBoundingBox(
                NormalizedFishBox(0.1f, 0f, 0.55f, 0.45f),
                confidence = 0.9f,
            ),
        )
        assertEquals(listOf(12, 8, 4), plan.attemptedMarginLevels)
        assertEquals(4, plan.marginLevelPercent)
        assertTrue(plan.retainsWholeBoundingBox)
    }

    @Test
    fun impossibleAspectAndMissingOrUntrustedBoxesUseFullSourceFallback() {
        // A 2:1 card cut from a square photo keeps only half the height. A fish occupying 90% of
        // that height would lose 44% of its body, so the frame is kept whole.
        val impossible = FishPhotoCropPlanner.plan(
            100,
            100,
            2f,
            FishPhotoBoundingBox(NormalizedFishBox(0.1f, 0f, 0.55f, 0.9f), 0.9f),
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, impossible.mode)
        assertNull(impossible.cropRect)
        assertEquals(
            FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD,
            impossible.fallbackReason,
        )
        assertEquals(listOf(12, 8, 4, 0), impossible.attemptedMarginLevels)
        assertTrue(impossible.subjectRetention < 0.80f)

        val missing = FishPhotoCropPlanner.plan(1000, 1500, 4f / 3f)
        assertEquals(FishPhotoFallbackReason.MISSING_BBOX, missing.fallbackReason)
        assertNull(missing.cropRect)

        val weak = FishPhotoCropPlanner.plan(
            1000,
            1500,
            4f / 3f,
            FishPhotoBoundingBox(sample, 0.64f),
        )
        assertEquals(FishPhotoFallbackReason.LOW_CONFIDENCE, weak.fallbackReason)
        assertNull(weak.cropRect)
    }

    @Test
    fun overflowingBoxFillsTheCardAsLongAsEightyPercentOfTheFishSurvives() {
        // Same 2:1 card from a square photo, but the fish is short enough (60% of the height).
        val plan = FishPhotoCropPlanner.plan(
            100,
            100,
            2f,
            FishPhotoBoundingBox(NormalizedFishBox(0.1f, 0.2f, 0.55f, 0.8f), 0.9f),
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, plan.mode)
        val crop = requireNotNull(plan.cropRect)
        assertEquals(2f, crop.aspectRatio, 1e-4f)
        assertEquals("the window keeps the full width", 0f, crop.left, 0.001f)
        assertEquals(100f, crop.right, 0.001f)
        assertTrue(plan.subjectRetention >= 0.80f)
    }

    @Test
    fun displaySafetyThresholdCanBeConfiguredWithoutTouchingInferenceGates() {
        val detection = FishPhotoBoundingBox(sample, confidence = 0.6f)
        val configured = FishPhotoCropPlanner.plan(
            sourceWidthPx = 1000,
            sourceHeightPx = 1000,
            targetAspectRatio = 4f / 3f,
            boundingBox = detection,
            displayConfidenceThreshold = 0.55f,
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, configured.mode)
        assertTrue(configured.retainsWholeBoundingBox)
    }

    @Test
    fun qualityErrorCanDisableSubjectCropEvenWhenABoxExists() {
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 1200,
            sourceHeightPx = 900,
            targetAspectRatio = 4f / 3f,
            boundingBox = FishPhotoBoundingBox(sample, confidence = 0.92f),
            allowSubjectCrop = false,
        )

        assertEquals(FishPhotoDisplayMode.FALLBACK_SAFE_FUSION, plan.mode)
        assertEquals(FishPhotoFallbackReason.CROPPING_DISABLED, plan.fallbackReason)
        assertNull(plan.cropRect)
    }

    @Test
    fun invalidAmbiguousAndUnreasonableDetectionsNeverBecomeAggressiveCrops() {
        val invalid = FishPhotoCropPlanner.plan(
            1000,
            1000,
            1f,
            FishPhotoBoundingBox(NormalizedFishBox(-0.1f, 0.1f, 0.5f, 0.5f), 0.9f),
        )
        val ambiguous = FishPhotoCropPlanner.plan(
            1000,
            1000,
            1f,
            FishPhotoBoundingBox(sample, 0.9f),
            primaryAmbiguous = true,
        )
        val tooSmall = FishPhotoCropPlanner.plan(
            100,
            100,
            1f,
            FishPhotoBoundingBox(NormalizedFishBox(0.01f, 0.01f, 0.015f, 0.015f), 0.9f),
        )
        assertEquals(FishPhotoFallbackReason.INVALID_BBOX, invalid.fallbackReason)
        assertEquals(FishPhotoFallbackReason.AMBIGUOUS_SUBJECT, ambiguous.fallbackReason)
        assertEquals(FishPhotoFallbackReason.UNREASONABLE_BBOX, tooSmall.fallbackReason)
        listOf(invalid, ambiguous, tooSmall).forEach {
            assertEquals(FishPhotoDisplayMode.FALLBACK_SAFE_FUSION, it.mode)
            assertNull(it.cropRect)
        }
    }

    @Test
    fun sameContainerRatioDoesNotDependOnPhotoOrientation() {
        val targetAspect = 247f / 293f
        val portrait = FishPhotoCropPlanner.plan(900, 1600, targetAspect)
        val landscape = FishPhotoCropPlanner.plan(1600, 900, targetAspect)
        assertEquals(targetAspect, portrait.cropRect?.aspectRatio ?: targetAspect, 0.0001f)
        assertEquals(targetAspect, landscape.cropRect?.aspectRatio ?: targetAspect, 0.0001f)
        assertFalse(portrait.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL)
        assertFalse(landscape.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL)
        assertNotNull(portrait)
    }

    private fun assertBoxEquals(expected: NormalizedFishBox, actual: NormalizedFishBox) {
        assertEquals(expected.x1, actual.x1, 0.0001f)
        assertEquals(expected.y1, actual.y1, 0.0001f)
        assertEquals(expected.x2, actual.x2, 0.0001f)
        assertEquals(expected.y2, actual.y2, 0.0001f)
    }
}
