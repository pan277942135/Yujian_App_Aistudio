package com.yujian.ai.ai.subject

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionAttemptFailureCode
import com.yujian.ai.model.SelectedImage

/**
 * Guard for the optional fast path. No licensed, validated fish foreground model is currently
 * shipped, so this class deliberately cannot emit a Mask. A model implementation must replace this
 * gate only after the source/license, Android inference, and held-out photo gates pass.
 */
class FastFishSubjectSegmenter {
    val modelAvailable: Boolean = false

    @Suppress("UNUSED_PARAMETER")
    suspend fun generate(
        selected: SelectedImage,
        detectorBbox: NormalizedFishBox,
        sessionId: String,
        attemptId: String,
        detectorConfidence: Float? = null,
    ): FishSubjectResult = fishSegmentationModelUnavailableResult()
}

/** A fail-closed result shared by production routing and deterministic unit tests. */
internal fun fishSegmentationModelUnavailableResult(): FishSubjectResult = FishSubjectResult(
    status = SubjectStatus.FAILED,
    errorCode = RecognitionAttemptFailureCode.FAST_MODEL_UNAVAILABLE,
    quality = FishSubjectQuality.INVALID,
)
