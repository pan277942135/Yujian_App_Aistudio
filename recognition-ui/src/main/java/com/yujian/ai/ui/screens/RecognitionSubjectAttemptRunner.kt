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
    /** P2 primary path. When it is rejected by the existing trust gate, SlimSAM remains authoritative. */
    private val fastSegmenter: FastFishSubjectSegmenter? = null,
) {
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

            val fastResult = if (fastSegmenter != null && !deadline.isExpired(SystemClock.uptimeMillis())) {
                val fastBudgetMs = minOf(FAST_PATH_TIMEOUT_MS, deadline.remainingMs(SystemClock.uptimeMillis()))
                if (fastBudgetMs > 0L) try {
                    withTimeout(fastBudgetMs) {
                        RecognitionModelWatchdog.execute(modelName = "FISHSEG_FAST", identity = modelIdentity) {
                            fastSegmenter.generate(selected, box, sessionId, attemptId, confidence)
                        }
                    }
                } catch (timeout: TimeoutCancellationException) {
                    Log.w("RecognitionSubjectRunner", "FISHSEG_FAST_TIMEOUT session=$sessionId attempt=$attemptId")
                    null
                } catch (error: Throwable) {
                    Log.w("RecognitionSubjectRunner", "FISHSEG_FAST_ERROR session=$sessionId attempt=$attemptId", error)
                    null
                } else null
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
                Log.i(
                    "RecognitionSubjectRunner",
                    "FISHSEG_FAST_ACCEPTED session=$sessionId attempt=$attemptId image=${selected.imageId} " +
                        "processing_ms=${result.processingMs}",
                )
            } else {
                if (fastResult != null) {
                    Log.w(
                        "RecognitionSubjectRunner",
                        "FISHSEG_FAST_FALLBACK session=$sessionId attempt=$attemptId image=${selected.imageId} " +
                            "status=${fastResult.status} reason=${fastResult.errorCode ?: "MASK_UNTRUSTED"}",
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
        val actualMaskSha256 = RecognitionMaskIntegrity.sha256File(maskFile) ?: return null
        if (!RecognitionMaskIntegrity.matches(result.maskSha256, metadata.maskSha256, actualMaskSha256)) return null
        val bitmap = BitmapFactory.decodeFile(
            maskFile.absolutePath,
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
