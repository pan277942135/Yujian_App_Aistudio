package com.yujian.ai.ui.screens

import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionAttemptFailureCode
import com.yujian.ai.ai.RecognitionFailureCode
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.ai.RecognitionStageFailureException
import com.yujian.ai.ai.RecognitionModelWatchdog
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.subject.FastFishSubjectSegmenter
import com.yujian.ai.ai.subject.FishSubjectPreviewEngine
import com.yujian.ai.ai.subject.FishSubjectQuality
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.ai.subject.SlimSamMaskQualityGate
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.recognition.reveal.RecognitionGeometryTrustState
import com.yujian.ai.ui.recognition.reveal.RecognitionMaskIntegrity
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealPolicy
import com.yujian.ai.ui.recognition.reveal.RecognitionSubjectGeometrySnapshot
import com.yujian.ai.ui.waterlight.mask.WaterLightMaskAdapter
import com.yujian.ai.ui.recognition.RecognitionMaskContourExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers

/** Owns one real subject-mask task across Processing and Result composition lifetimes. */
class RecognitionSubjectAttemptRunner(
    private val scope: CoroutineScope,
    private val engine: FishSubjectPreviewEngine,
    /**
     * Optional model path. The model gate is closed until licensed fish weights pass Android and
     * held-out photo validation; an enable flag alone cannot activate an absent model.
     */
    private val fastSegmenter: FastFishSubjectSegmenter? = null,
    private val fastPathEnabled: Boolean = false,
    /** Structured Evidence sink; routes fast-path diagnostics into the JSONL record. */
    private val evidenceSink: ((type: String, payload: Map<String, Any?>) -> Unit)? = null,
) {
    private fun fastEvidence(type: String, vararg pairs: Pair<String, Any?>) {
        val payload = linkedMapOf<String, Any?>("source" to "FISHSEG_FAST")
        payload.putAll(pairs)
        evidenceSink?.invoke(type, payload)
    }

    private var identity: String? = null
    private var pending: Deferred<FishSubjectResult>? = null

    fun cancel() {
        pending?.cancel()
        pending = null
        identity = null
    }

    fun request(
        selected: SelectedImage,
        box: NormalizedFishBox,
        confidence: Float,
        sessionId: String,
        attemptId: String,
        deadline: RecognitionAttemptDeadline,
        // Processing owns the single authoritative PNG/contour acceptance.
        // Result-only retries still validate here when Processing is absent.
        acceptanceInScreen: Boolean = false,
        onResolved: (FishSubjectResult, RecognitionSubjectGeometrySnapshot?) -> Unit,
    ): Deferred<FishSubjectResult> {
        val key = "$sessionId|$attemptId|${selected.imageId}|${selected.photoSha256}|$box|$acceptanceInScreen"
        if (identity == key) pending?.takeIf { it.isActive }?.let { return it }
        cancel()
        identity = key
        return scope.async {
            val modelIdentity = RecognitionModelIdentity(
                sessionId = sessionId,
                attemptId = attemptId,
                imageId = selected.imageId,
                photoSha256 = selected.photoSha256,
                photoIdentity = selected.photoIdentity,
                attemptDeadline = deadline,
            )
            var result: FishSubjectResult
            var geometry: RecognitionSubjectGeometrySnapshot? = null

            val fastPathUsable = fastPathEnabled && fastSegmenter?.modelAvailable == true
            if (!fastPathUsable) {
                // An absent or blocked model is never treated as a Mask-producing preview.
                fastEvidence(
                    "FAST_PATH_DISABLED_NON_MODEL",
                    "sessionId" to sessionId,
                    "attemptId" to attemptId,
                    "reason" to when {
                        fastSegmenter == null -> "SEGMENTER_ABSENT"
                        !fastSegmenter.modelAvailable -> "MODEL_GATE_BLOCKED"
                        else -> "NOT_ENABLED_IN_PRODUCTION"
                    },
                )
            }
            val fastResult = if (fastPathUsable && !deadline.isExpired(SystemClock.uptimeMillis())) {
                fastEvidence("FISHSEG_FAST_STARTED", "sessionId" to sessionId, "attemptId" to attemptId)
                val fastBudgetMs = minOf(FAST_PATH_TIMEOUT_MS, deadline.remainingMs(SystemClock.uptimeMillis()))
                if (fastBudgetMs > 0L) try {
                    val generated = withTimeout(fastBudgetMs) {
                        RecognitionModelWatchdog.execute(modelName = "FISHSEG_FAST", identity = modelIdentity) {
                            fastSegmenter.generate(selected, box, sessionId, attemptId, confidence)
                        }
                    }
                    fastEvidence(
                        "FISHSEG_FAST_COMPLETED",
                        "sessionId" to sessionId, "attemptId" to attemptId,
                        "status" to generated.status.name,
                        "processingMs" to generated.processingMs,
                        "errorCode" to generated.errorCode,
                    )
                    generated
                } catch (timeout: TimeoutCancellationException) {
                    fastEvidence("FISHSEG_FAST_TIMEOUT", "sessionId" to sessionId, "attemptId" to attemptId,
                        "reason" to "EXECUTION_TIMEOUT", "budgetMs" to fastBudgetMs)
                    Log.w("RecognitionSubjectRunner", "FISHSEG_FAST_TIMEOUT session=$sessionId attempt=$attemptId")
                    null
                } catch (error: Throwable) {
                    fastEvidence("FISHSEG_FAST_ERROR", "sessionId" to sessionId, "attemptId" to attemptId,
                        "reason" to ((error as? RecognitionStageFailureException)?.failureCode?.name ?: "MODEL_ERROR"))
                    Log.w("RecognitionSubjectRunner", "FISHSEG_FAST_ERROR session=$sessionId attempt=$attemptId", error)
                    null
                } else {
                    fastEvidence("FISHSEG_FAST_REJECTED", "sessionId" to sessionId, "attemptId" to attemptId,
                        "reason" to "DEADLINE_EXPIRED")
                    null
                }
            } else null

            if (fastResult?.status == SubjectStatus.READY) {
                geometry = if (acceptanceInScreen) {
                    null
                } else {
                    val remainingMs = deadline.remainingMs(SystemClock.uptimeMillis())
                    if (remainingMs > 0L) try {
                        withTimeout(remainingMs) {
                            withContext(Dispatchers.Default) {
                                trustedGeometry(selected, box, confidence, sessionId, attemptId, fastResult)
                            }
                        }
                    } catch (timeout: TimeoutCancellationException) {
                        null
                    } else null
                }
            }
            val fastAccepted = fastResult?.status == SubjectStatus.READY &&
                (acceptanceInScreen || geometry != null) &&
                !deadline.isExpired(SystemClock.uptimeMillis())
            if (fastAccepted) {
                result = fastResult!!
                fastEvidence("FISHSEG_FAST_ACCEPTED", "sessionId" to sessionId, "attemptId" to attemptId,
                    "imageId" to selected.imageId, "processingMs" to result.processingMs)
                Log.i(
                    "RecognitionSubjectRunner",
                    "FISHSEG_FAST_ACCEPTED session=$sessionId attempt=$attemptId image=${selected.imageId} " +
                        "processing_ms=${result.processingMs}",
                )
            } else {
                if (fastResult != null) {
                    val rejectReason = when {
                        deadline.isExpired(SystemClock.uptimeMillis()) -> "DEADLINE_EXPIRED"
                        geometry == null && !acceptanceInScreen -> "GEOMETRY_MISMATCH"
                        fastResult.status != SubjectStatus.READY ->
                            fastResult.errorCode ?: "MASK_UNTRUSTED"
                        else -> "GEOMETRY_MISMATCH"
                    }
                    fastEvidence("FISHSEG_FAST_REJECTED", "sessionId" to sessionId, "attemptId" to attemptId,
                        "imageId" to selected.imageId, "status" to fastResult.status.name, "reason" to rejectReason)
                    fastEvidence("FISHSEG_FAST_FALLBACK", "sessionId" to sessionId, "attemptId" to attemptId,
                        "reason" to rejectReason)
                    Log.w(
                        "RecognitionSubjectRunner",
                        "FISHSEG_FAST_FALLBACK session=$sessionId attempt=$attemptId image=${selected.imageId} " +
                            "status=${fastResult.status} reason=$rejectReason",
                    )
                }
                result = try {
                    val remainingMs = deadline.remainingMs(SystemClock.uptimeMillis())
                    if (remainingMs == 0L) {
                        FishSubjectResult(SubjectStatus.FAILED, errorCode = RecognitionAttemptFailureCode.SLIMSAM_TIMEOUT)
                    } else withTimeout(remainingMs) {
                        RecognitionModelWatchdog.execute(modelName = "SLIMSAM", identity = modelIdentity) {
                            engine.generate(selected, box, sessionId, attemptId, confidence)
                        }
                    }
                } catch (timeout: TimeoutCancellationException) {
                    FishSubjectResult(SubjectStatus.FAILED, errorCode = RecognitionAttemptFailureCode.SLIMSAM_TIMEOUT)
                } catch (cancelled: CancellationException) {
                    Log.i("RecognitionSubjectRunner", "SLIMSAM_CANCEL session=$sessionId attempt=$attemptId " +
                        "image=${selected.imageId} failure_code=${RecognitionFailureCode.CANCELLED}")
                    throw cancelled
                } catch (error: Throwable) {
                    Log.e("RecognitionSubjectRunner", "SLIMSAM_ERROR session=$sessionId attempt=$attemptId image=${selected.imageId}", error)
                    val failureCode = (error as? RecognitionStageFailureException)?.failureCode?.name
                        ?: RecognitionAttemptFailureCode.MODEL_INFERENCE_FAILED
                    FishSubjectResult(SubjectStatus.FAILED, errorCode = failureCode)
                }
                currentCoroutineContext().ensureActive()
                if (deadline.isExpired(SystemClock.uptimeMillis())) {
                    result = FishSubjectResult(SubjectStatus.FAILED, errorCode = RecognitionAttemptFailureCode.SLIMSAM_TIMEOUT)
                }
                geometry = if (result.status == SubjectStatus.READY && !acceptanceInScreen) {
                    val remainingMs = deadline.remainingMs(SystemClock.uptimeMillis())
                    if (remainingMs == 0L) {
                        result = FishSubjectResult(SubjectStatus.FAILED, errorCode = RecognitionAttemptFailureCode.SLIMSAM_TIMEOUT)
                        null
                    } else try {
                        withTimeout(remainingMs) {
                            withContext(Dispatchers.Default) {
                                trustedGeometry(selected, box, confidence, sessionId, attemptId, result)
                            }
                        }
                    } catch (timeout: TimeoutCancellationException) {
                        result = FishSubjectResult(SubjectStatus.FAILED, errorCode = RecognitionAttemptFailureCode.SLIMSAM_TIMEOUT)
                        null
                    }
                } else null
            }
            currentCoroutineContext().ensureActive()
            if (result.status == SubjectStatus.READY && geometry == null && !acceptanceInScreen) {
                result = result.copy(errorCode = RecognitionAttemptFailureCode.MASK_UNTRUSTED)
            } else if (result.status == SubjectStatus.FAILED && result.errorCode.isNullOrBlank()) {
                result = result.copy(errorCode = RecognitionAttemptFailureCode.MODEL_INFERENCE_FAILED)
            }
            if (identity == key && !deadline.isExpired(SystemClock.uptimeMillis())) {
                Log.i("RecognitionSubjectRunner", "MASK_GATE session=$sessionId attempt=$attemptId image=${selected.imageId} " +
                    "sha256=${selected.photoSha256} status=${result.status} quality=${result.quality} " +
                    "trust=${if (geometry == null) "UNTRUSTED" else "TRUSTED_MASK"}")
                onResolved(result, geometry)
            } else if (identity == key) {
                val expired = FishSubjectResult(SubjectStatus.FAILED, errorCode = RecognitionAttemptFailureCode.SLIMSAM_TIMEOUT)
                onResolved(expired, null)
            } else {
                Log.i("RecognitionSubjectRunner", "SLIMSAM_STALE_RESULT session=$sessionId attempt=$attemptId " +
                    "image=${selected.imageId} failure_code=${RecognitionFailureCode.STALE_ATTEMPT}")
            }
            result
        }.also { pending = it }
    }

    private fun trustedGeometry(
        image: SelectedImage, box: NormalizedFishBox, confidence: Float,
        sessionId: String, attemptId: String, result: FishSubjectResult,
    ): RecognitionSubjectGeometrySnapshot? {
        if (result.status != SubjectStatus.READY || result.quality != FishSubjectQuality.GOOD ||
            result.maskSize < SlimSamMaskQualityGate.MIN_MASK_PIXELS ||
            result.maskSize > result.expectedMaskSize || result.expectedMaskSize <= 0) return null
        val metadata = result.geometry ?: return null
        if (!metadata.matches(sessionId, attemptId, image.imageId, image.photoSha256,
                image.bitmap.width, image.bitmap.height)) return null
        if (image.photoIdentity != null && metadata.photoIdentity != image.photoIdentity) return null
        val maskFile = java.io.File(result.bitmapPath ?: return null)
        // P1-06: read the emitted PNG once, then hash and decode those same bytes. The previous
        // path hashed the file and decoded it separately, so the Result-only verification read the
        // Mask twice.
        val maskBytes = runCatching { maskFile.readBytes() }.getOrNull() ?: return null
        val actualMaskSha256 = RecognitionMaskIntegrity.sha256Bytes(maskBytes) ?: return null
        if (!RecognitionMaskIntegrity.matches(result.maskSha256, metadata.maskSha256, actualMaskSha256)) return null
        val bitmap = BitmapFactory.decodeByteArray(
            maskBytes, 0, maskBytes.size,
            android.graphics.BitmapFactory.Options().apply { inScaled = false },
        ) ?: return null
        try {
            if (bitmap.width != result.roiWidth || bitmap.height != result.roiHeight ||
                bitmap.width != metadata.roiPx.width() || bitmap.height != metadata.roiPx.height() ||
                result.expectedMaskSize != bitmap.width * bitmap.height) return null
            val roi = metadata.normalizedRoi()
            val extracted = RecognitionMaskContourExtractor.extract(bitmap)
            if (!extracted.traceClosed || extracted.terminationReason.name != result.contourTerminationReason ||
                extracted.rawPointCount < SlimSamMaskQualityGate.MIN_CLOSED_CONTOUR_POINTS ||
                extracted.rawPointCount != result.contourRawPointCount) return null
            val contour = WaterLightMaskAdapter.toPhotoSpace(metadata, extracted.segments)
            if (contour.isEmpty()) return null
            val geometry = RecognitionSubjectGeometrySnapshot(
                imageId = image.imageId, recognitionSessionId = sessionId, recognitionAttemptId = attemptId,
                photoSha256 = image.photoSha256, sourceWidthPx = image.bitmap.width,
                sourceHeightPx = image.bitmap.height, detectorBox = box, detectorConfidence = confidence,
                subjectBox = NormalizedSourceRect(roi.x1, roi.y1, roi.x2, roi.y2),
                contour = contour, contourSourceSpace = "CANONICAL_PHOTO_NORMALIZED",
                quality = result.quality, maskSize = result.maskSize,
                expectedMaskSize = result.expectedMaskSize,
                maskVersion = RecognitionMaskIntegrity.versionFromSha256(actualMaskSha256),
                maskSha256 = result.maskSha256,
                photoIdentity = image.photoIdentity,
            )
            return geometry.takeIf {
                RecognitionRevealPolicy.geometryTrust(box, it, image.imageId, image.bitmap.width,
                    image.bitmap.height, confidence, sessionId, attemptId,
                    image.photoSha256) == RecognitionGeometryTrustState.TRUSTED_MASK
            }
        } finally {
            bitmap.recycle()
        }
    }

    private companion object {
        const val FAST_PATH_TIMEOUT_MS = 1_500L
    }
}
