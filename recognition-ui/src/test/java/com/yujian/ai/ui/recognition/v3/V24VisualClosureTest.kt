package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.FishDetectorEngine
import com.yujian.ai.ai.FishInputAssessment
import com.yujian.ai.ai.FishInputStatus
import com.yujian.ai.ai.FishQualityLevel
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.RecognitionPhase
import com.yujian.ai.ai.RecognitionProgress
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for V2.4 visual & lifecycle fixes:
 * - Lazy `maskProducer` cancellation when detections/primary are empty (`resolveRevealRecognitionAndMask`).
 * - Result hero geometry & subject-safe crop (`FishResultFramingPlanner`).
 * - Halo border color despill (`despillMaskBorderPixels`).
 */
class V24VisualClosureTest {

    @Test
    fun resolveRevealRecognitionAndMask_emptyDetections_returnsImmediatelyWithoutHangingLazyJob() = runBlocking {
        val emptyAssessment = FishInputAssessment(
            status = FishInputStatus.NO_FISH,
            primary = null,
            cropBox = null,
            strongDetections = emptyList(),
            weakDetections = emptyList(),
            reason = "no_fish",
            qualityLevel = FishQualityLevel.INVALID,
        )
        val outcome = withTimeout(1_000L) {
            resolveRevealRecognitionAndMask(
                selected = stubSelectedImage(),
                recognize = { _ -> dummyResult(detections = emptyList(), assessment = emptyAssessment) },
                generateSubject = { _, _ -> error("must not run without detections") },
                generateSubjectWithConfidence = null,
                prepareSubject = null,
                t0 = 100L,
                uptimeMs = { 200L },
                logInfo = {},
                logError = { _, _ -> },
            )
        }
        assertNull(outcome.subject)
        assertEquals(-1L, outcome.maskStartedAtMs)
        assertEquals(FishInputStatus.NO_FISH, outcome.result.status)
    }

    @Test
    fun cancellationReleasesReadersAndRejectsLateNativeReturn() = runBlocking {
        val box = NormalizedFishBox(0.15f, 0.25f, 0.85f, 0.72f)
        val det = FishDetection(box = box, confidence = 0.92f)
        val assessment = FishInputAssessment(
            status = FishInputStatus.READY,
            primary = det,
            cropBox = box,
            strongDetections = listOf(det),
            weakDetections = emptyList(),
            reason = "ok",
            qualityLevel = FishQualityLevel.GOOD,
        )
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val input = stubSelectedImage()
        var readers = 0
        var published = false
        withTimeout(2_000L) {
            val job = launch {
                resolveRevealRecognitionAndMask(
                    selected = input,
                    recognize = { progress ->
                        progress(RecognitionProgress(RecognitionPhase.CLASSIFYING, assessment))
                        kotlinx.coroutines.awaitCancellation()
                    },
                    generateSubject = null,
                    generateSubjectWithConfidence = { selected, _, _ ->
                        assertSame(input.bitmap, selected.bitmap)
                        readers++
                        entered.complete(Unit)
                        try { kotlinx.coroutines.awaitCancellation() }
                        catch (_: kotlinx.coroutines.CancellationException) { FishSubjectResult(status = SubjectStatus.READY) }
                        finally { readers-- }
                    },
                    prepareSubject = { selected ->
                        assertSame(input.bitmap, selected.bitmap)
                        readers++
                        try { kotlinx.coroutines.awaitCancellation() } finally { readers-- }
                    },
                    t0 = 0L, uptimeMs = { 1L }, logInfo = {}, logError = { _, _ -> },
                    onMaskProduced = { published = true }
                )
            }
            entered.await()
            assertEquals(2, readers)
            job.cancel()
            job.join()
        }
        assertEquals(0, readers)
        assertFalse(published)
    }

    @Test
    fun resolveRevealRecognitionAndMask_eligibleProgress_startsLazyMaskProducerAndReturnsSubject() = runBlocking {
        val box = NormalizedFishBox(0.15f, 0.25f, 0.85f, 0.72f)
        val det = FishDetection(box = box, confidence = 0.92f)
        val assessment = FishInputAssessment(
            status = FishInputStatus.READY,
            primary = det,
            cropBox = box,
            strongDetections = listOf(det),
            weakDetections = emptyList(),
            reason = "ok",
            qualityLevel = FishQualityLevel.GOOD,
        )
        var maskCalled = 0
        val outcome = withTimeout(1_000L) {
            resolveRevealRecognitionAndMask(
                selected = stubSelectedImage(),
                recognize = { onProgress ->
                    onProgress(RecognitionProgress(RecognitionPhase.CLASSIFYING, assessment))
                    onProgress(RecognitionProgress(RecognitionPhase.CLASSIFYING, assessment))
                    dummyResult(detections = listOf(det), assessment = assessment)
                },
                generateSubject = null,
                generateSubjectWithConfidence = { _, gotBox, gotConf ->
                    maskCalled++
                    assertEquals(box, gotBox)
                    assertEquals(0.92f, gotConf, 1e-4f)
                    FishSubjectResult(status = SubjectStatus.READY)
                },
                prepareSubject = null,
                t0 = 100L,
                uptimeMs = { 250L },
                logInfo = {},
                logError = { _, _ -> },
            )
        }
        assertEquals(1,maskCalled)
        assertNotNull(outcome.subject)
        assertEquals(SubjectStatus.READY, outcome.subject?.status)
    }

    @Test
    fun resolvePlacementPx_matchesResultHeroAspectAndPlacesTitleBelowHero() {
        val placement = FishResultFramingPlanner.resolvePlacementPx(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2340f,
            density = 3f,
            safeTopPx = 120f,
            safeStartPx = 0f,
            safeEndPx = 0f,
            safeBottomPx = 72f,
        )
        assertEquals(420f / 420f, placement.heroAspect, 0.01f)
        assertEquals(1080f, placement.heroRectPx.width, .01f)
        assertEquals(0f, placement.heroRectPx.top, .01f)
        assertEquals(260, FishResultFramingPlanner.photoHeight(.5f))
        assertEquals(580, FishResultFramingPlanner.photoHeight(1.8f))
        assertTrue(placement.titleCenterPx.y > placement.heroRectPx.bottom)
    }

    @Test
    fun planSubjectSafeCrop_protectsOffCenterHorizontalFishAndPreservesPortraitFishWhole() {
        val offCenterFish = FishDetection(
            box = NormalizedFishBox(0.08f, 0.08f, 0.72f, 0.34f),
            confidence = 0.90f,
        )
        val fillDecision = FishResultFramingPlanner.planSubjectSafeCrop(
            photoWidthPx = 1200,
            photoHeightPx = 1600,
            targetAspect = 322f / 210f,
            primaryDetection = offCenterFish,
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, fillDecision.mode)
        val crop = fillDecision.sharedCropRect
        assertNotNull(crop)
        crop!!
        assertEquals(322f / 210f, crop.width / crop.height, 0.02f)
        // Top of crop must include the fish top (0.08 * 1600 = 128px) instead of blind center slicing (400+ px).
        assertTrue(crop.top <= offCenterFish.box.y1 * 1600f + 1f)
        assertTrue(crop.bottom >= offCenterFish.box.y2 * 1600f - 1f)

        // Vertical edge-touching fish in portrait photo must keep whole photo instead of slicing head/tail.
        val verticalFish = FishDetection(
            box = NormalizedFishBox(0.28f, 0.02f, 0.72f, 0.96f),
            confidence = 0.91f,
        )
        val keepDecision = FishResultFramingPlanner.planSubjectSafeCrop(
            photoWidthPx = 1080,
            photoHeightPx = 1920,
            targetAspect = 322f / 210f,
            primaryDetection = verticalFish,
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, keepDecision.mode)
        assertNull(keepDecision.sharedCropRect)
    }

    @Test
    fun despillMaskBorderPixels_cleansBrightHaloAndPreservesOpaqueCore() {
        // 3x3 pixel grid: center (1,1) is opaque warm fish color; right (2,1) is bright sky halo with a=90;
        // corner (0,0) has faint alpha=4 noise that should be stripped cleanly.
        val fishRgb = 0xFF8C6238.toInt()
        val core = (255 shl 24) or (fishRgb and 0x00FFFFFF)
        val haloBorder = (90 shl 24) or 0x00FFFFFF
        val faintNoise = (4 shl 24) or 0x00FFFFFF
        val clear = 0
        val pixels = intArrayOf(
            faintNoise, clear, clear,
            clear, core, haloBorder,
            clear, clear, clear,
        )

        despillMaskBorderPixels(pixels, width = 3, height = 3)

        // Faint < 8 alpha noise is stripped to 0
        assertEquals(0, pixels[0])
        // Opaque core pixel is bit-identical
        assertEquals(core, pixels[4])
        // Halo border keeps its original alpha (= 90), but its RGB is pulled down toward fishRgb instead of 255 white
        val outHalo = pixels[5]
        assertEquals(90, (outHalo ushr 24) and 0xFF)
        val outRed = (outHalo ushr 16) and 0xFF
        val outBlue = outHalo and 0xFF
        assertTrue("Expected despilled red < 255, got $outRed", outRed < 200)
        assertTrue("Expected despilled blue < 255, got $outBlue", outBlue < 180)
    }

    private fun dummyResult(
        detections: List<FishDetection>,
        assessment: FishInputAssessment,
    ): ProductionRecognitionResult {
        return ProductionRecognitionResult(
            status = assessment.status,
            detectorRun = FishDetectorEngine.DetectorRun(
                modelVersion = "test",
                onnxSha256 = "0".repeat(64),
                inputSize = 640,
                inputScale = 1f,
                inputDrawWidth = 640,
                inputDrawHeight = 640,
                latencyMs = 5L,
                detections = detections,
            ),
            assessment = assessment,
            prediction = null,
            cropPixels = null,
        )
    }

    private fun stubSelectedImage(): SelectedImage {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        val bmp = unsafeClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Bitmap::class.java) as Bitmap
        return SelectedImage(
            filePath = "/tmp/v24_test.jpg",
            bitmap = bmp,
            source = "gallery",
            imageId = "img_v24_test",
        )
    }
}
