package com.yujian.ai.ui.screens

import android.graphics.BitmapFactory
import android.graphics.Rect
import android.os.SystemClock
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.RecognitionAttemptFailureCode
import com.yujian.ai.ai.RecognitionFailureCode
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.ai.RecognitionModelWatchdog
import com.yujian.ai.ai.RecognitionStageFailureException
import com.yujian.ai.ai.subject.FishMaskQualityGate
import com.yujian.ai.ai.subject.FishSubjectQuality
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.magictouch.runtime.MagicTouchProductionSegmenter
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.recognition.RecognitionMaskContourExtractor
import com.yujian.ai.ui.recognition.reveal.RecognitionGeometryTrustState
import com.yujian.ai.ui.recognition.reveal.RecognitionMaskIntegrity
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealPolicy
import com.yujian.ai.ui.recognition.reveal.RecognitionSubjectGeometrySnapshot
import com.yujian.ai.ui.waterlight.mask.WaterLightMaskAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.Dispatchers
import java.io.File

/** Owns one authoritative MagicTouch mask task across Processing and Result composition lifetimes. */
class RecognitionSubjectAttemptRunner(
    private val scope: CoroutineScope,
    private val segmenter: MagicTouchProductionSegmenter,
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
            var result = try {
                val remainingMs = deadline.remainingMs(SystemClock.uptimeMillis())
                if (remainingMs <= 0L) {
                    failed(RecognitionAttemptFailureCode.MAGIC_TOUCH_TIMEOUT)
                } else withTimeout(remainingMs) {
                    RecognitionModelWatchdog.execute(modelName = "MAGIC_TOUCH", identity = modelIdentity) {
                        segmenter.generate(
                            image = selected,
                            detectorBox = box,
                            detectorConfidence = confidence,
                            sessionId = sessionId,
                            attemptId = attemptId,
                            timeoutMs = remainingMs,
                        )
                    }
                }
            } catch (timeout: TimeoutCancellationException) {
                failed(RecognitionAttemptFailureCode.MAGIC_TOUCH_TIMEOUT)
            } catch (cancelled: CancellationException) {
                if (cancelled.message?.contains("TIMEOUT", ignoreCase = true) == true) {
                    failed(RecognitionAttemptFailureCode.MAGIC_TOUCH_TIMEOUT)
                } else {
                    throw cancelled
                }
            } catch (error: Throwable) {
                val code = (error as? RecognitionStageFailureException)?.failureCode?.name
                    ?: error.message?.substringBefore(':')?.takeIf(String::isNotBlank)
                    ?: RecognitionAttemptFailureCode.MODEL_INFERENCE_FAILED
                FishSubjectResult(
                    status = SubjectStatus.FAILED,
                    errorCode = code,
                    errorMessage = error.message,
                    exceptionClass = error::class.java.name,
                    rootCause = error.cause?.message,
                )
            }
            currentCoroutineContext().ensureActive()
            if (deadline.isExpired(SystemClock.uptimeMillis())) {
                result = failed(RecognitionAttemptFailureCode.MAGIC_TOUCH_TIMEOUT)
            }
            val geometry = if (result.status == SubjectStatus.READY && !acceptanceInScreen) {
                val remainingMs = deadline.remainingMs(SystemClock.uptimeMillis())
                if (remainingMs <= 0L) null else try {
                    withTimeout(remainingMs) {
                        withContext(Dispatchers.Default) {
                            trustedGeometry(selected, box, confidence, sessionId, attemptId, result)
                        }
                    }
                } catch (timeout: TimeoutCancellationException) {
                    null
                }
            } else null
            if (result.status == SubjectStatus.READY && geometry == null && !acceptanceInScreen) {
                result = result.copy(status = SubjectStatus.FAILED, errorCode = RecognitionAttemptFailureCode.MASK_UNTRUSTED)
            } else if (result.status == SubjectStatus.FAILED && result.errorCode.isNullOrBlank()) {
                result = result.copy(errorCode = RecognitionAttemptFailureCode.MODEL_INFERENCE_FAILED)
            }
            if (identity == key && !deadline.isExpired(SystemClock.uptimeMillis())) {
                onResolved(result, geometry)
            } else if (identity == key) {
                onResolved(failed(RecognitionAttemptFailureCode.MAGIC_TOUCH_TIMEOUT), null)
            } else {
                android.util.Log.i(
                    "RecognitionSubjectRunner",
                    "MAGICTOUCH_STALE_RESULT session=$sessionId attempt=$attemptId image=${selected.imageId} " +
                        "failure_code=${RecognitionFailureCode.STALE_ATTEMPT}",
                )
            }
            result
        }.also { pending = it }
    }

    private fun trustedGeometry(
        image: SelectedImage,
        box: NormalizedFishBox,
        confidence: Float,
        sessionId: String,
        attemptId: String,
        result: FishSubjectResult,
    ): RecognitionSubjectGeometrySnapshot? {
        if (result.status != SubjectStatus.READY || result.quality != FishSubjectQuality.GOOD ||
            result.maskSize < FishMaskQualityGate.MIN_MASK_PIXELS ||
            result.maskSize > result.expectedMaskSize || result.expectedMaskSize <= 0) return null
        val metadata = result.geometry ?: return null
        if (!metadata.matches(sessionId, attemptId, image.imageId, image.photoSha256,
                image.bitmap.width, image.bitmap.height)) return null
        if (image.photoIdentity != null && metadata.photoIdentity != image.photoIdentity) return null
        val maskFile = File(result.bitmapPath ?: return null)
        val maskBytes = runCatching { maskFile.readBytes() }.getOrNull() ?: return null
        val actualMaskSha256 = RecognitionMaskIntegrity.sha256Bytes(maskBytes) ?: return null
        if (!RecognitionMaskIntegrity.matches(result.maskSha256, metadata.maskSha256, actualMaskSha256)) return null
        val bitmap = BitmapFactory.decodeByteArray(
            maskBytes, 0, maskBytes.size,
            BitmapFactory.Options().apply { inScaled = false },
        ) ?: return null
        try {
            if (bitmap.width != metadata.maskGridWidth || bitmap.height != metadata.maskGridHeight ||
                result.width != bitmap.width || result.height != bitmap.height ||
                result.roiWidth != bitmap.width || result.roiHeight != bitmap.height ||
                result.expectedMaskSize != bitmap.width.toLong().times(bitmap.height).takeIf { it <= Int.MAX_VALUE }?.toInt()) return null
            val extracted = RecognitionMaskContourExtractor.extract(bitmap)
            if (!extracted.traceClosed || extracted.terminationReason.name != result.contourTerminationReason ||
                extracted.rawPointCount < FishMaskQualityGate.MIN_CLOSED_CONTOUR_POINTS ||
                extracted.rawPointCount != result.contourRawPointCount) return null
            val contour = WaterLightMaskAdapter.toPhotoSpace(metadata, extracted.segments)
            if (contour.isEmpty()) return null
            val geometry = RecognitionSubjectGeometrySnapshot(
                imageId = image.imageId,
                recognitionSessionId = sessionId,
                recognitionAttemptId = attemptId,
                photoSha256 = image.photoSha256,
                sourceWidthPx = image.bitmap.width,
                sourceHeightPx = image.bitmap.height,
                detectorBox = box,
                detectorConfidence = confidence,
                subjectBox = NormalizedSourceRect(0f, 0f, 1f, 1f),
                contour = contour,
                contourSourceSpace = "CANONICAL_PHOTO_NORMALIZED",
                quality = result.quality,
                maskSize = result.maskSize,
                expectedMaskSize = result.expectedMaskSize,
                maskVersion = RecognitionMaskIntegrity.versionFromSha256(actualMaskSha256),
                maskSha256 = result.maskSha256,
                photoIdentity = image.photoIdentity,
            )
            return geometry.takeIf {
                RecognitionRevealPolicy.geometryTrust(
                    box, it, image.imageId, image.bitmap.width, image.bitmap.height,
                    confidence, sessionId, attemptId, image.photoSha256,
                ) == RecognitionGeometryTrustState.TRUSTED_MASK
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun failed(code: String) = FishSubjectResult(SubjectStatus.FAILED, errorCode = code)
}
