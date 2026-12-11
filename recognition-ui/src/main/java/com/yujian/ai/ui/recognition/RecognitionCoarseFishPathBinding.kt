package com.yujian.ai.ui.recognition

/** Attempt-scoped path; it cannot be reused for another photo, mask, or recognition attempt. */
internal data class RecognitionCoarseFishPathBinding(
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
    val maskSha256: String,
    val extraction: RecognitionCoarseFishContourExtractor.Extraction,
    val generatedAtUptimeMs: Long,
) {
    fun isCurrent(
        currentSessionId: String,
        currentAttemptId: String,
        currentImageId: String,
        currentPhotoSha256: String,
        currentMaskSha256: String,
        trustedMask: Boolean,
        attemptActive: Boolean,
    ): Boolean = trustedMask && attemptActive && extraction.validClosedPath &&
        sessionId.isNotBlank() && sessionId == currentSessionId &&
        attemptId.isNotBlank() && attemptId == currentAttemptId &&
        imageId.isNotBlank() && imageId == currentImageId &&
        photoSha256.isNotBlank() && photoSha256 == currentPhotoSha256 &&
        maskSha256.isNotBlank() && maskSha256 == currentMaskSha256
}
