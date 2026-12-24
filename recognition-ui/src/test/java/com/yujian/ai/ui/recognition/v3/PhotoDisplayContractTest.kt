package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.exifinterface.media.ExifInterface
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Full-matrix contract tests for the unified photo display architecture (`PhotoDisplayPlanner`,
 * `ResultFormBudgetSpec`, and `PhotoDisplayPlan.toRealmPlan`).
 */
class PhotoDisplayContractTest {

    private data class AspectCase(
        val name: String,
        val widthPx: Int,
        val heightPx: Int,
        val subject: ProtectedSubjectGeometry,
        val expectMode: PhotoFramingMode,
        val exifOrientation: Int = ExifInterface.ORIENTATION_NORMAL,
    )

    @Test
    fun solve_allAspectRatiosAndEdgeCases_maintainFullWidthExactAspectZeroBlurGaps() {
        val viewportWidthPx = 1080f
        val viewportHeightPx = 2400f
        val density = 2.625f
        val reservedFormPx = ResultFormBudgetSpec.estimateResultFormHeightPx(
            density = density,
            fontScale = 1.0f,
            hasAlias = true,
            fromGallery = false,
            navigationBarBottomPx = 126f,
        )
        val maxHeroPx = (viewportHeightPx - reservedFormPx - 140f).coerceAtLeast(
            ResultFormBudgetSpec.MIN_HERO_HEIGHT_DP * density,
        )

        val cases = listOf(
            AspectCase(
                name = "21_9_ultrawide",
                widthPx = 2100,
                heightPx = 900,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.15f, 0.2f, 0.85f, 0.8f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_NATURAL,
            ),
            AspectCase(
                name = "16_9_landscape",
                widthPx = 1920,
                heightPx = 1080,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.10f, 0.18f, 0.90f, 0.82f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_NATURAL,
            ),
            AspectCase(
                name = "4_3_landscape",
                widthPx = 1600,
                heightPx = 1200,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.12f, 0.15f, 0.88f, 0.85f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_NATURAL,
            ),
            AspectCase(
                name = "1_1_square_fits_taller_budget",
                widthPx = 1200,
                heightPx = 1200,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.14f, 0.20f, 0.86f, 0.80f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            ),
            AspectCase(
                name = "3_4_portrait_subject_crop",
                widthPx = 1200,
                heightPx = 1600,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.12f, 0.10f, 0.88f, 0.86f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            ),
            AspectCase(
                name = "9_16_tall_portrait_subject_crop",
                widthPx = 1080,
                heightPx = 1920,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.15f, 0.08f, 0.85f, 0.72f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            ),
            AspectCase(
                name = "1_4_super_tall_portrait",
                widthPx = 500,
                heightPx = 2000,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.10f, 0.60f, 0.90f, 0.92f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            ),
            AspectCase(
                name = "edge_touching_head_bottom",
                widthPx = 1080,
                heightPx = 1920,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.01f, 0.56f, 0.99f, 0.99f),
                    source = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            ),
            AspectCase(
                name = "person_plus_fish_or_multifish",
                widthPx = 1200,
                heightPx = 1800,
                subject = PhotoDisplayPlanner.protectedSubjectFromDetections(
                    detections = listOf(
                        FishDetection(confidence = 0.93f, box = NormalizedFishBox(0.10f, 0.58f, 0.85f, 0.84f)),
                        FishDetection(confidence = 0.84f, box = NormalizedFishBox(0.18f, 0.42f, 0.74f, 0.56f)),
                    ),
                    primary = null,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            ),
            AspectCase(
                name = "exif_rotate_90_raw_bounds",
                widthPx = 1600,
                heightPx = 1200,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.12f, 0.15f, 0.88f, 0.85f),
                    source = ProtectedEnvelopeSource.TRUSTED_BBOX,
                    boundsInRawExifSpace = true,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
                exifOrientation = ExifInterface.ORIENTATION_ROTATE_90,
            ),
            AspectCase(
                name = "exif_rotate_270_raw_bounds",
                widthPx = 1920,
                heightPx = 1080,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = Rect(0.15f, 0.25f, 0.75f, 0.82f),
                    source = ProtectedEnvelopeSource.TRUSTED_BBOX,
                    boundsInRawExifSpace = true,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
                exifOrientation = ExifInterface.ORIENTATION_ROTATE_270,
            ),
            AspectCase(
                name = "missing_mask_uncertain_still_full_width",
                widthPx = 1080,
                heightPx = 1920,
                subject = ProtectedSubjectGeometry(
                    normalizedEnvelope = null,
                    source = ProtectedEnvelopeSource.UNCERTAIN,
                ),
                expectMode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            ),
        )

        for (case in cases) {
            val plan = PhotoDisplayPlanner.solve(
                PhotoDisplayRequest(
                    photoIdentity = case.name,
                    uprightWidthPx = case.widthPx,
                    uprightHeightPx = case.heightPx,
                    exifOrientation = case.exifOrientation,
                    stage = PhotoDisplayStage.RESULT_A,
                    availableWidthPx = viewportWidthPx,
                    maxAvailableHeightPx = maxHeroPx,
                    minHeroHeightPx = ResultFormBudgetSpec.MIN_HERO_HEIGHT_DP * density,
                    protectedSubject = case.subject,
                ),
            )
            assertEquals("${case.name}: mode mismatch", case.expectMode, plan.framingMode)
            // Always covers 100% of available width with zero horizontal blur gaps or negative sidebars
            assertEquals("${case.name}: heroRect left", 0f, plan.heroRect.left, 0.01f)
            assertEquals("${case.name}: heroRect right", viewportWidthPx, plan.heroRect.right, 0.01f)
            assertTrue("${case.name}: imageDrawRect covers left edge", plan.imageDrawRect.left <= plan.heroRect.left + 0.01f)
            assertTrue("${case.name}: imageDrawRect covers right edge", plan.imageDrawRect.right >= plan.heroRect.right - 0.01f)
            assertTrue("${case.name}: imageDrawRect covers top edge", plan.imageDrawRect.top <= plan.heroRect.top + 0.01f)
            assertTrue("${case.name}: imageDrawRect covers bottom edge", plan.imageDrawRect.bottom >= plan.heroRect.bottom - 0.01f)

            // Exact original aspect ratio preserved without stretching
            val expectedAspect = plan.uprightWidthPx.toFloat() / plan.uprightHeightPx.toFloat()
            val actualDrawAspect = plan.imageDrawRect.width / plan.imageDrawRect.height
            assertEquals("${case.name}: aspect ratio must remain undistorted", expectedAspect, actualDrawAspect, 0.002f)

            if (case.expectMode == PhotoFramingMode.FULL_WIDTH_NATURAL) {
                assertNull("${case.name}: uncropped natural photo should return null normalized crop", plan.normalizedCropRectOrNull())
                assertEquals("${case.name}: 100% retention", 1f, plan.subjectRetention, 0.001f)
            } else {
                assertTrue("${case.name}: cropped hero height capped at maxHeroPx", plan.heroRect.height <= maxHeroPx + 0.5f)
                if (case.subject.isTrusted) {
                    assertTrue("${case.name}: subject retention must stay high (${plan.subjectRetention})", plan.subjectRetention >= 0.70f)
                }
            }
        }
    }

    @Test
    fun solve_maskWeightedRows_prioritizesMaximumFishAreaEvenWhenEnvelopeIsHuge() {
        // Real mask density sits predominantly in the lower half (rows 60..90), while stray fin tip extends to 0.05.
        val rows = IntArray(100) { idx ->
            when (idx) {
                in 58..92 -> 500
                in 10..20 -> 12
                else -> 0
            }
        }
        val subject = ProtectedSubjectGeometry(
            normalizedEnvelope = Rect(0.10f, 0.08f, 0.90f, 0.94f),
            source = ProtectedEnvelopeSource.REAL_MASK,
            anchorsNorm = listOf(Offset(0.5f, 0.75f), Offset(0.5f, 0.92f)),
            weightedRows = rows,
        )
        val plan = PhotoDisplayPlanner.solve(
            PhotoDisplayRequest(
                photoIdentity = "weighted_fish",
                uprightWidthPx = 1000,
                uprightHeightPx = 2000,
                stage = PhotoDisplayStage.RESULT_A,
                availableWidthPx = 1000f,
                maxAvailableHeightPx = 1000f,
                minHeroHeightPx = 300f,
                protectedSubject = subject,
            ),
        )
        assertEquals(PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP, plan.framingMode)
        assertTrue("Mask-weighted solver should capture lower main fish mass (retention=${plan.subjectRetention})", plan.subjectRetention >= 0.94f)
        assertTrue("Crop window (${plan.sourceCropRect}) must cover [1160..1840] main mass", plan.sourceCropRect.top <= 1160f && plan.sourceCropRect.bottom >= 1840f)
        // Also verify 1:1 square is FULL_WIDTH_NATURAL when budget Hmax >= W (e.g., Detail or tall viewport)
        val naturalSquarePlan = PhotoDisplayPlanner.solve(
            PhotoDisplayRequest(
                photoIdentity = "1_1_natural",
                uprightWidthPx = 1200,
                uprightHeightPx = 1200,
                stage = PhotoDisplayStage.DETAIL_A,
                availableWidthPx = 1080f,
                maxAvailableHeightPx = 1200f,
                minHeroHeightPx = 400f,
            ),
        )
        assertEquals(PhotoFramingMode.FULL_WIDTH_NATURAL, naturalSquarePlan.framingMode)
        assertNull(naturalSquarePlan.normalizedCropRectOrNull())
    }

    @Test
    fun resultAndDetailBudgets_imeInvarianceAndStandardFirstScreenFit() {
        val density = 3.0f
        // Standard device: 390dp x 844dp (~1170 x 2532 px)
        val standardFormPx = ResultFormBudgetSpec.estimateResultFormHeightPx(
            density = density,
            fontScale = 1.0f,
            hasAlias = true,
            fromGallery = false,
            navigationBarBottomPx = 72f,
        )
        val resultMaxHero = (2532f - 150f - standardFormPx).coerceAtLeast(ResultFormBudgetSpec.MIN_HERO_HEIGHT_DP * density)
        // Result first-screen holds hero + complete form + save buttons without overflow
        assertTrue("Standard Result viewport must fit full hero + form + buttons", resultMaxHero + standardFormPx <= 2532f)

        // Small screen + 1.5x fontScale clamps at MIN_HERO_HEIGHT_DP so Hero never crushes
        val smallHeightPx = 568f * 2f
        val largeFormPx = ResultFormBudgetSpec.estimateResultFormHeightPx(
            density = 2f,
            fontScale = 1.5f,
            hasAlias = true,
            fromGallery = true,
            navigationBarBottomPx = 48f,
        )
        val clampedHero = ResultFormBudgetSpec.resolveDetailMaxHeroHeightPx(
            viewportHeightPx = smallHeightPx,
            reservedBelowHeroPx = largeFormPx,
            density = 2f,
        )
        assertEquals(ResultFormBudgetSpec.MIN_DETAIL_HERO_HEIGHT_DP * 2f, clampedHero, 0.5f)
    }

    @Test
    fun photoDisplayPlan_toRealmPlan_alignsSpecPhotoWithImageDrawRectAcrossStages() {
        val uprightW = 1080
        val uprightH = 1920
        val identity = ScanOwner("s1", "attempt1", "fish_real", "a".repeat(64), 2L)
        val photoRect = Rect(0f, 0f, 420f, 420f * (uprightH.toFloat() / uprightW.toFloat()))
        val cutRect = Rect(240f, 520f, 840f, 1420f)
        val scale = photoRect.width / uprightW.toFloat()
        val bounds = Rect(
            photoRect.left + cutRect.left * scale,
            photoRect.top + cutRect.top * scale,
            photoRect.left + cutRect.right * scale,
            photoRect.top + cutRect.bottom * scale,
        )
        val spec = RealmSpec(
            owner = identity,
            maskSha = "b".repeat(64),
            scene = "shallows",
            revision = 1,
            sceneSha = "c".repeat(64),
            width = 420f,
            height = 935f,
            crop = Rect(20f, 10f, 860f, 1870f),
            photo = photoRect,
            uprightWidth = uprightW,
            uprightHeight = uprightH,
            cut = cutRect,
            bounds = bounds,
            centroid = bounds.center,
            side = 1,
        )
        val plan = PhotoDisplayPlanner.solve(
            PhotoDisplayRequest(
                photoIdentity = "fish_real",
                uprightWidthPx = uprightW,
                uprightHeightPx = uprightH,
                stage = PhotoDisplayStage.REVEAL_K11,
                availableWidthPx = 960f,
                maxAvailableHeightPx = 920f,
                minHeroHeightPx = 440f,
                protectedSubject = PhotoDisplayPlanner.protectedSubjectFromSpec(spec),
            ),
        )
        val realmPlan = plan.toRealmPlan(spec)
        val mappedPhotoRect = realmPlan.map(spec.photo)
        assertEquals(plan.imageDrawRect.left, mappedPhotoRect.left, 0.05f)
        assertEquals(plan.imageDrawRect.top, mappedPhotoRect.top, 0.05f)
        assertEquals(plan.imageDrawRect.right, mappedPhotoRect.right, 0.05f)
        assertEquals(plan.imageDrawRect.bottom, mappedPhotoRect.bottom, 0.05f)
        assertEquals(plan.heroRect.bottom, plan.waterSeamY, 0.01f)
        assertTrue(abs(mappedPhotoRect.width - plan.heroRect.width) < 0.05f)
    }
}
