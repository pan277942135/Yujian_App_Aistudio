package com.yujian.ai.ui.imagery

import com.yujian.ai.ui.imagery.FishBoxCoordinateSpace
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlan
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import com.yujian.ai.ui.imagery.FishPhotoFallbackReason
import com.yujian.ai.ui.imagery.PhotoExifOrientation
import com.yujian.ai.ui.imagery.PhotoCropRect
import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * KF00 V2.0 photo composition contract (P01–P12).
 *
 * The frozen card ratio is 247:293. Every case below is evaluated with the real production
 * planner, so a regression to "always Fit + blur" or "always naive centre crop" fails here.
 */
class FishPhotoCompositionScenarioTest {

    private val cardAspect = 247f / 293f

    private fun box(x1: Float, y1: Float, x2: Float, y2: Float, confidence: Float = 0.9f) =
        FishPhotoBoundingBox(
            box = NormalizedFishBox(x1 = x1, y1 = y1, x2 = x2, y2 = y2),
            confidence = confidence,
        )

    private fun plan(
        width: Int,
        height: Int,
        boundingBox: FishPhotoBoundingBox?,
        ambiguous: Boolean = false,
        aspect: Float = cardAspect,
    ): FishPhotoCropPlan = FishPhotoCropPlanner.plan(
        sourceWidthPx = width,
        sourceHeightPx = height,
        targetAspectRatio = aspect,
        boundingBox = boundingBox,
        primaryAmbiguous = ambiguous,
    )

    private fun assertFillsCardWithoutDistortion(crop: PhotoCropRect) {
        assertEquals("crop aspect must equal the frozen card aspect", cardAspect, crop.aspectRatio, 0.01f)
    }

    private fun assertContains(plan: FishPhotoCropPlan, width: Int, height: Int) {
        val crop = requireNotNull(plan.cropRect) { "expected a subject crop, got ${plan.fallbackReason}" }
        val bbox = requireNotNull(plan.orientedBoundingBox)
        assertTrue("crop must fully contain the trusted fish box", crop.contains(bbox, tolerance = 0.5f))
        assertTrue("crop must stay inside the source", crop.left >= 0f && crop.top >= 0f)
        assertTrue(crop.right <= width + 0.5f && crop.bottom <= height + 0.5f)
        assertTrue(plan.retainsWholeBoundingBox)
    }

    @Test
    fun p01_portraitNineSixteenKeepsHeadAndTail() {
        // Whole fish head-to-tail inside a 9:16 portrait shot.
        val p = plan(1080, 1920, box(0.24f, 0.22f, 0.76f, 0.80f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertFillsCardWithoutDistortion(requireNotNull(p.cropRect))
        assertContains(p, 1080, 1920)
    }

    @Test
    fun p01b_portraitShotWhoseFishJustOverflowsTheCardIsFilledWithAFewPixelsOfTailTrimmed() {
        // KF00 V2.2: this fish is 5% taller than the largest card-ratio window. Slicing the whole
        // frame in half would be wrong, but so is refusing to fill: the window keeps ~98% of the
        // body and only shaves the very tip of the tail fin.
        val p = plan(1080, 1920, box(0.22f, 0.18f, 0.78f, 0.86f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        val crop = requireNotNull(p.cropRect)
        val fish = requireNotNull(p.orientedBoundingBox)
        assertFillsCardWithoutDistortion(crop)
        assertTrue("at least 80% of the fish must survive", p.subjectRetention >= 0.80f)
        assertTrue("and here almost all of it does", p.subjectRetention > 0.95f)
        assertTrue("the window must span the full width", crop.width >= 1079f)
        assertEquals("only a few pixels of the tail are lost", 12f, fish.bottom - crop.bottom, 4f)
    }

    @Test
    fun p01c_portraitShotWithAFishTallerThanTheRetentionBudgetKeepsTheWholeFrame() {
        // 9:16 and nose-to-tail: the window would keep only ~70% of the fish, so keep the frame.
        val p = plan(1080, 1920, box(0.24f, 0.02f, 0.76f, 0.98f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, p.mode)
        assertNull(p.cropRect)
        assertEquals(FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD, p.fallbackReason)
        assertTrue(p.subjectRetention < 0.80f)
    }

    @Test
    fun p02_landscapeSixteenNineIsNotBrutallyCropped() {
        // A fish spanning almost the whole 16:9 frame cannot be shown inside a 247:293 window
        // without either cutting it or distorting it, so the planner must fall back honestly.
        val p = plan(1920, 1080, box(0.03f, 0.38f, 0.97f, 0.62f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, p.mode)
        assertEquals(FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD, p.fallbackReason)
    }

    @Test
    fun p03_landscapeFourThreeFindsASafeCrop() {
        val p = plan(1600, 1200, box(0.30f, 0.24f, 0.70f, 0.72f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertFillsCardWithoutDistortion(requireNotNull(p.cropRect))
        assertContains(p, 1600, 1200)
    }

    @Test
    fun p04_portraitThreeFourFillsNaturally() {
        val p = plan(1200, 1600, box(0.24f, 0.20f, 0.76f, 0.80f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertFillsCardWithoutDistortion(requireNotNull(p.cropRect))
        assertContains(p, 1200, 1600)
    }

    @Test
    fun p05_squareSourceStaysUndistorted() {
        val p = plan(1080, 1080, box(0.25f, 0.30f, 0.75f, 0.70f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertFillsCardWithoutDistortion(requireNotNull(p.cropRect))
        assertContains(p, 1080, 1080)
    }

    @Test
    fun p06_fishNearLeftEdgeIsNotCentredBlindly() {
        val p = plan(1600, 1200, box(0.02f, 0.30f, 0.42f, 0.74f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertContains(p, 1600, 1200)
        val crop = requireNotNull(p.cropRect)
        assertTrue("crop must be pulled to the left edge", crop.left <= 1f)
    }

    @Test
    fun p07_fishNearRightEdgeShiftsTheCropWindow() {
        val p = plan(1600, 1200, box(0.58f, 0.30f, 0.98f, 0.74f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertContains(p, 1600, 1200)
        val crop = requireNotNull(p.cropRect)
        assertTrue("crop must be pulled to the right edge", crop.right >= 1599f)
    }

    @Test
    fun p08_peopleAndFishStillProtectsTheFishFirst() {
        // The fish sits in the lower half of a people-and-fish shot; the crop must contain it.
        val p = plan(1080, 1440, box(0.18f, 0.46f, 0.86f, 0.92f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, p.mode)
        assertContains(p, 1080, 1440)
    }

    @Test
    fun p09_ultraWideFishFallsBackInsteadOfCuttingIt() {
        val p = plan(2400, 900, box(0.01f, 0.42f, 0.99f, 0.58f))
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, p.mode)
        assertNull(p.cropRect)
        assertEquals(FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD, p.fallbackReason)
    }

    @Test
    fun p10_ambiguousSubjectNeverGuesses() {
        val p = plan(1080, 1440, box(0.2f, 0.2f, 0.5f, 0.6f), ambiguous = true)
        assertEquals(FishPhotoDisplayMode.FALLBACK_SAFE_FUSION, p.mode)
        assertEquals(FishPhotoFallbackReason.AMBIGUOUS_SUBJECT, p.fallbackReason)
    }

    @Test
    fun p11_missingOrWeakBboxFallsBackSafely() {
        assertEquals(FishPhotoFallbackReason.MISSING_BBOX, plan(1080, 1440, null).fallbackReason)
        assertEquals(
            FishPhotoFallbackReason.LOW_CONFIDENCE,
            plan(1080, 1440, box(0.3f, 0.3f, 0.7f, 0.7f, confidence = 0.64f)).fallbackReason,
        )
        // The 0.65 presentation floor is a frozen contract and must not be relaxed.
        assertEquals(0.65f, FishPhotoCropPlanner.DISPLAY_CROP_CONFIDENCE_THRESHOLD, 1e-6f)
        assertEquals(
            FishPhotoDisplayMode.SUBJECT_SAFE_FILL,
            plan(1080, 1440, box(0.3f, 0.3f, 0.7f, 0.7f, confidence = 0.65f)).mode,
        )
    }

    @Test
    fun p12_exifRawBoxIsMappedIntoTheDisplayedPhoto() {
        val raw = NormalizedFishBox(0.30f, 0.42f, 0.72f, 0.58f)
        val cases = listOf(
            1 to NormalizedFishBox(0.30f, 0.42f, 0.72f, 0.58f),
            2 to NormalizedFishBox(0.28f, 0.42f, 0.70f, 0.58f),
            3 to NormalizedFishBox(0.28f, 0.42f, 0.70f, 0.58f),
            4 to NormalizedFishBox(0.30f, 0.42f, 0.72f, 0.58f),
            5 to NormalizedFishBox(0.42f, 0.30f, 0.58f, 0.72f),
            6 to NormalizedFishBox(0.42f, 0.28f, 0.58f, 0.70f),
            7 to NormalizedFishBox(0.42f, 0.28f, 0.58f, 0.70f),
            8 to NormalizedFishBox(0.42f, 0.30f, 0.58f, 0.72f),
        )
        // The exact mirrored numbers are asserted per orientation below; this loop only proves
        // that every 1..8 value maps into a valid, non-empty box.
        cases.forEach { (orientation, _) ->
            val mapped = FishPhotoCropPlanner.mapBoxToDisplayedCoordinates(
                raw,
                PhotoExifOrientation.fromValue(orientation),
            )
            assertTrue("orientation $orientation produced an invalid box", mapped.isValidNormalized())
            assertTrue(mapped.x1 < mapped.x2 && mapped.y1 < mapped.y2)
        }

        // Precise corner mapping for a non-square box (x1=0.10,y1=0.20,x2=0.40,y2=0.50).
        val probe = NormalizedFishBox(0.10f, 0.20f, 0.40f, 0.50f)
        fun mapped(o: Int) = FishPhotoCropPlanner.mapBoxToDisplayedCoordinates(probe, PhotoExifOrientation.fromValue(o))
        fun assertBox(o: Int, x1: Float, y1: Float, x2: Float, y2: Float) {
            val m = mapped(o)
            assertEquals("orientation $o x1", x1, m.x1, 1e-4f)
            assertEquals("orientation $o y1", y1, m.y1, 1e-4f)
            assertEquals("orientation $o x2", x2, m.x2, 1e-4f)
            assertEquals("orientation $o y2", y2, m.y2, 1e-4f)
        }
        assertBox(1, 0.10f, 0.20f, 0.40f, 0.50f)
        assertBox(2, 0.60f, 0.20f, 0.90f, 0.50f)
        assertBox(3, 0.60f, 0.50f, 0.90f, 0.80f)
        assertBox(4, 0.10f, 0.50f, 0.40f, 0.80f)
        assertBox(5, 0.20f, 0.10f, 0.50f, 0.40f)
        assertBox(6, 0.50f, 0.10f, 0.80f, 0.40f)
        assertBox(7, 0.50f, 0.60f, 0.80f, 0.90f)
        assertBox(8, 0.20f, 0.60f, 0.50f, 0.90f)
    }

    @Test
    fun exifRawBoxActuallyDrivesTheCropDecision() {
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 1440,
            sourceHeightPx = 1080,
            targetAspectRatio = cardAspect,
            boundingBox = FishPhotoBoundingBox(
                box = NormalizedFishBox(0.30f, 0.42f, 0.72f, 0.58f),
                confidence = 0.9f,
                coordinateSpace = FishBoxCoordinateSpace.RAW_EXIF_SOURCE,
                exifOrientation = PhotoExifOrientation.ROTATE_90,
            ),
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, plan.mode)
        val oriented = requireNotNull(plan.orientedBoundingBox)
        // 90° rotation transposes the raw box into the displayed photo.
        assertEquals(0.42f * 1440f, oriented.left, 0.5f)
        assertEquals(0.30f * 1080f, oriented.top, 0.5f)
        assertEquals(0.58f * 1440f, oriented.right, 0.5f)
        assertEquals(0.72f * 1080f, oriented.bottom, 0.5f)
        assertContains(plan, 1440, 1080)
    }

    @Test
    fun cropNeverDistortsBecauseHeightIsDerivedFromTheFrozenRatio() {
        listOf(1080 to 1920, 1920 to 1080, 1080 to 1080, 1440 to 1080, 1080 to 1440).forEach { (w, h) ->
            val p = plan(w, h, box(0.3f, 0.3f, 0.7f, 0.7f))
            p.cropRect?.let { assertFillsCardWithoutDistortion(it) }
        }
    }
}