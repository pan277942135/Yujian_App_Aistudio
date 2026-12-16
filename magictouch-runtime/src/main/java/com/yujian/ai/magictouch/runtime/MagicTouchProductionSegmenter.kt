package com.yujian.ai.magictouch.runtime

import android.graphics.Bitmap
import android.os.SystemClock
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.ai.subject.segmentation.AndroidBitmapSegmentationInput
import com.yujian.ai.ai.subject.segmentation.MagicTouchPromptMapper
import com.yujian.ai.ai.subject.segmentation.SegmentationInputMetadata
import com.yujian.ai.ai.subject.segmentation.SegmentationRequest
import com.yujian.ai.ai.subject.segmentation.SegmentationRequestIdentity
import com.yujian.ai.model.SelectedImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/** Production detector-to-mask route. A failure is terminal and never dispatches another engine. */
class MagicTouchProductionSegmenter(
    private val context: android.content.Context,
    private val runtime: MagicTouchRuntimeManager,
    private val evidenceSink: ((String, Map<String, Any?>) -> Unit)? = null,
) {
    suspend fun generate(
        image: SelectedImage,
        detectorBox: NormalizedFishBox,
        detectorConfidence: Float,
        sessionId: String,
        attemptId: String,
        timeoutMs: Long,
    ): FishSubjectResult {
        val totalStartedNs = SystemClock.elapsedRealtimeNanos()
        val requestId = UUID.randomUUID().toString()
        var inputBitmap: Bitmap? = null
        var failureStage = "REQUEST_VALIDATE"
        var activeRuntimeGeneration: Long? = null
        try {
            require(!image.bitmap.isRecycled && image.bitmap.width > 0 && image.bitmap.height > 0) {
                "MAGICTOUCH_SOURCE_BITMAP_INVALID"
            }
            require(sessionId.isNotBlank() && attemptId.isNotBlank() && image.imageId.isNotBlank()) {
                "MAGICTOUCH_REQUEST_IDENTITY_INVALID"
            }
            require(image.photoSha256.matches(Regex("[0-9a-fA-F]{64}"))) { "MAGICTOUCH_PHOTO_SHA_INVALID" }
            failureStage = "PROMPT_MAP"
            val prompt = MagicTouchPromptMapper.map(
                detectorBox = detectorBox,
                detectorConfidence = detectorConfidence,
                photoWidth = image.bitmap.width,
                photoHeight = image.bitmap.height,
            )
            failureStage = "INPUT_NORMALIZE"
            val normalizeStartedNs = SystemClock.elapsedRealtimeNanos()
            val maxEdge = maxOf(image.bitmap.width, image.bitmap.height)
            val scale = minOf(1f, MAX_INPUT_EDGE.toFloat() / maxEdge)
            val inputWidth = (image.bitmap.width * scale).roundToInt().coerceAtLeast(1)
            val inputHeight = (image.bitmap.height * scale).roundToInt().coerceAtLeast(1)
            inputBitmap = if (inputWidth == image.bitmap.width && inputHeight == image.bitmap.height) {
                image.bitmap
            } else Bitmap.createScaledBitmap(image.bitmap, inputWidth, inputHeight, true)
            val normalizeMs = elapsedMs(normalizeStartedNs)
            val metadata = SegmentationInputMetadata(
                originalWidth = image.bitmap.width,
                originalHeight = image.bitmap.height,
                exifOrientation = image.sourceExifOrientation,
                inputWidth = inputWidth,
                inputHeight = inputHeight,
                scaleX = inputWidth.toFloat() / image.bitmap.width,
                scaleY = inputHeight.toFloat() / image.bitmap.height,
                pixelFormat = inputBitmap?.config?.name ?: "UNKNOWN",
                normalizationMs = normalizeMs,
            )
            failureStage = "RUNTIME_INITIALIZE"
            val native = runtime.engine()
            val runtimeGeneration = runtime.state.value.runtimeGeneration
            activeRuntimeGeneration = runtimeGeneration
            runtime.markWarming(runtimeGeneration)
            val runGeneration = generation.incrementAndGet()
            val identity = SegmentationRequestIdentity(
                photoId = image.imageId,
                sessionId = sessionId,
                attemptId = attemptId,
                generation = runGeneration,
                requestId = requestId,
                runtimeGeneration = runtimeGeneration,
            )
            failureStage = "SEGMENT"
            val segmentation = native.segment(
                SegmentationRequest(
                    identity = identity,
                    input = AndroidBitmapSegmentationInput(requireNotNull(inputBitmap), metadata),
                    photoSha256 = image.photoSha256,
                    promptStrokes = prompt.strokes,
                    detectorBbox = detectorBox,
                    timeoutMs = timeoutMs,
                ),
            )
            check(runtime.state.value.runtimeGeneration == runtimeGeneration &&
                runtime.state.value.state == com.yujian.ai.ai.subject.segmentation.SegmentationEngineState.READY
            ) { "MAGICTOUCH_RUNTIME_GENERATION_CHANGED_DURING_ATTEMPT" }
            runtime.markWarmReady(runtimeGeneration, segmentation.timings.totalMs)
            val engineDiagnostics = native.diagnosticsSnapshot()
            val timings = segmentation.timings.copy(
                runtimeInitializeMs = engineDiagnostics.runtimeInitializeMs,
                modelLoadMs = engineDiagnostics.modelLoadMs,
                inputNormalizeMs = segmentation.timings.inputNormalizeMs + normalizeMs,
                totalMs = elapsedMs(totalStartedNs),
            )
            val outputFile = File(
                context.applicationContext.filesDir,
                "recognition/magictouch/${safeSegment(sessionId)}/${safeSegment(attemptId)}/$requestId.png",
            )
            failureStage = "MASK_POSTPROCESS"
            val subject = try {
                withContext(Dispatchers.Default) {
                    MagicTouchMaskAdapter.adapt(
                        mask = segmentation.mask,
                        image = image,
                        detectorBox = detectorBox,
                        detectorConfidence = detectorConfidence,
                        sessionId = sessionId,
                        attemptId = attemptId,
                        promptSource = prompt.source,
                        promptPoints = prompt.points,
                        inputWidth = inputWidth,
                        inputHeight = inputHeight,
                        modelSha256 = segmentation.modelSha256 ?: MagicTouchModelSpec.MODEL_SHA256,
                        timings = timings,
                        destination = outputFile,
                        runtimeGeneration = runtimeGeneration,
                    )
                }
            } finally {
                segmentation.close()
            }
            val finalSubject = subject.copy(
                processingMs = elapsedMs(totalStartedNs),
                runtimeGeneration = runtimeGeneration,
                productionEvidence = subject.productionEvidence?.copy(
                    runtimeInstancesCreated = engineDiagnostics.resources.runtimeInstancesCreated,
                    runtimeInstancesReleased = engineDiagnostics.resources.runtimeInstancesReleased,
                    internalBitmapsCreated = engineDiagnostics.resources.internalBitmapsCreated,
                    internalBitmapsReleased = engineDiagnostics.resources.internalBitmapsReleased,
                    inputMpImagesCreated = engineDiagnostics.resources.inputMpImagesCreated,
                    inputMpImagesReleased = engineDiagnostics.resources.inputMpImagesReleased,
                    maskMpImagesCreated = engineDiagnostics.resources.maskMpImagesCreated,
                    maskMpImagesReleased = engineDiagnostics.resources.maskMpImagesReleased,
                    maskBuffersCreated = engineDiagnostics.resources.maskBuffersCreated,
                    maskBuffersReleased = engineDiagnostics.resources.maskBuffersReleased,
                    activeNativeCalls = engineDiagnostics.resources.activeNativeCalls,
                ),
            )
            evidenceSink?.invoke(
                "MAGICTOUCH_SEGMENTATION_TERMINAL",
                mapOf(
                    "selectedEngine" to "MAGIC_TOUCH_V2",
                    "productionInference" to if (finalSubject.status == SubjectStatus.READY) {
                        "MASK_READY_FISHPATH_PENDING"
                    } else "FAILED",
                    "productionInferenceAccepted" to false,
                    "detectorModel" to com.yujian.ai.ai.FishDetectorEngine.MODEL_VERSION,
                    "fallback" to "NONE",
                    "fallbackEngine" to "NONE",
                    "sessionId" to sessionId,
                    "attemptId" to attemptId,
                    "imageId" to image.imageId,
                    "photoSha256" to image.photoSha256,
                    "detectorBbox" to listOf(detectorBox.x1, detectorBox.y1, detectorBox.x2, detectorBox.y2),
                    "detectorConfidence" to detectorConfidence,
                    "coordinateSpace" to prompt.coordinateSpace,
                    "promptCoordinateSpace" to prompt.coordinateSpace,
                    "promptSource" to prompt.source,
                    "promptPoints" to prompt.points.map { listOf(it.x, it.y) },
                    "modelSha256" to finalSubject.productionEvidence?.modelSha256,
                    "maskWidth" to finalSubject.productionEvidence?.maskGridWidth,
                    "maskHeight" to finalSubject.productionEvidence?.maskGridHeight,
                    "floatMaskSha256" to finalSubject.productionEvidence?.floatMaskSha256,
                    "canonicalMaskContentSha256" to finalSubject.productionEvidence?.canonicalMaskContentSha256,
                    "maskPngSha256" to finalSubject.maskSha256,
                    "maskQuality" to finalSubject.quality?.name,
                    "maskCoverage" to finalSubject.productionEvidence?.maskCoverage,
                    "maskMajorSpan" to finalSubject.productionEvidence?.maskMajorSpan,
                    "contourClosed" to (finalSubject.contourTerminationReason == "RETURNED_TO_START"),
                    "contourRawPointCount" to finalSubject.contourRawPointCount,
                    "contourContentSha256" to finalSubject.trustedContourGeometry?.contourContentSha256,
                    "fishPathStatus" to "PENDING_UI_ACCEPTANCE",
                    "failureStage" to if (finalSubject.status == SubjectStatus.READY) "NONE" else "MASK_POSTPROCESS",
                    "errorCode" to finalSubject.errorCode,
                    "runtimeInitializeMs" to timings.runtimeInitializeMs,
                    "modelLoadMs" to timings.modelLoadMs,
                    "inputNormalizeMs" to timings.inputNormalizeMs,
                    "setImageMs" to timings.setImageMs,
                    "segmentMs" to timings.segmentMs,
                    "postProcessMs" to finalSubject.productionEvidence?.postProcessingMs,
                    "qualityGateMs" to finalSubject.productionEvidence?.qualityGateMs,
                    "totalMs" to finalSubject.processingMs,
                    "runtimeInstancesCreated" to engineDiagnostics.resources.runtimeInstancesCreated,
                    "runtimeInstancesReleased" to engineDiagnostics.resources.runtimeInstancesReleased,
                    "internalBitmapsCreated" to engineDiagnostics.resources.internalBitmapsCreated,
                    "internalBitmapsReleased" to engineDiagnostics.resources.internalBitmapsReleased,
                    "inputMpImagesCreated" to engineDiagnostics.resources.inputMpImagesCreated,
                    "inputMpImagesReleased" to engineDiagnostics.resources.inputMpImagesReleased,
                    "maskMpImagesCreated" to engineDiagnostics.resources.maskMpImagesCreated,
                    "maskMpImagesReleased" to engineDiagnostics.resources.maskMpImagesReleased,
                    "maskBuffersCreated" to engineDiagnostics.resources.maskBuffersCreated,
                    "maskBuffersReleased" to engineDiagnostics.resources.maskBuffersReleased,
                    "activeNativeCalls" to engineDiagnostics.resources.activeNativeCalls,
                ),
            )
            return finalSubject
        } catch (cancelled: CancellationException) {
            activeRuntimeGeneration?.let { runtime.markWarmupFailed(it, "MAGICTOUCH_PRODUCTION_INFERENCE_CANCELLED") }
            runtime.cancel(sessionId, attemptId)
            throw cancelled
        } catch (error: Throwable) {
            val code = error.message?.substringBefore(':')?.takeIf(String::isNotBlank)
                ?: "MAGICTOUCH_INFERENCE_FAILED"
            activeRuntimeGeneration?.let { runtime.markWarmupFailed(it, code) }
            evidenceSink?.invoke(
                "MAGICTOUCH_SEGMENTATION_TERMINAL",
                mapOf(
                    "selectedEngine" to "MAGIC_TOUCH_V2",
                    "productionInference" to "FAILED",
                    "productionInferenceAccepted" to false,
                    "detectorModel" to com.yujian.ai.ai.FishDetectorEngine.MODEL_VERSION,
                    "fallback" to "NONE",
                    "fallbackEngine" to "NONE",
                    "sessionId" to sessionId,
                    "attemptId" to attemptId,
                    "imageId" to image.imageId,
                    "photoSha256" to image.photoSha256,
                    "failureStage" to failureStage,
                    "errorCode" to code,
                    "errorMessage" to error.message,
                    "totalMs" to elapsedMs(totalStartedNs),
                    "runtimeInstancesCreated" to runtime.state.value.runtimeInstancesCreated,
                    "runtimeInstancesReleased" to runtime.state.value.runtimeInstancesReleased,
                ),
            )
            return FishSubjectResult(
                status = SubjectStatus.FAILED,
                errorCode = code,
                errorMessage = error.message,
                exceptionClass = error::class.java.name,
                rootCause = error.cause?.message,
                processingMs = elapsedMs(totalStartedNs),
            )
        } finally {
            inputBitmap?.let { if (it !== image.bitmap && !it.isRecycled) it.recycle() }
        }
    }

    private fun elapsedMs(startNs: Long) = ((SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L).coerceAtLeast(0L)

    private fun safeSegment(value: String) = value.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(96).ifBlank { "unknown" }

    private companion object {
        const val MAX_INPUT_EDGE = 768
        val generation = AtomicLong(0L)
    }
}
