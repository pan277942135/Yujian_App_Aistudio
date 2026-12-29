package com.yujian.ai.ui.recognition.reveal

/** An actual photo-only reveal. No mask hash or synthetic geometry is accepted here. */
data class PhotoRevealReceipt(
    val key: RecognitionRevealKey,
    val image: String,
    val photoSha: String,
    val version: Long,
    val species: String,
    val name: String,
    val terminal: String,
    val photoDraw: Long,
    val inkDraw: Long,
    val finalDraw: Long,
    val formDraw: Long,
) {
    fun valid() = key.recognitionSessionId.isNotBlank() && key.recognitionAttemptId.isNotBlank() &&
        image.isNotBlank() && photoSha.matches(Regex("[a-fA-F0-9]{64}")) &&
        version >= 0 && species.isNotBlank() && name.isNotBlank() && noContour(terminal) &&
        photoDraw > 0 && inkDraw >= photoDraw && finalDraw >= inkDraw && formDraw >= photoDraw

    companion object {
        fun noContour(code: String?) = when (code) {
            "MASK_UNTRUSTED", "MAGICTOUCH_MASK_EMPTY_AFTER_THRESHOLD", "MAGICTOUCH_MASK_CONTOUR_OPEN",
            "MAGICTOUCH_MASK_QUALITY_GATE_FAILED", "MAGICTOUCH_TRUSTED_CONTOUR_INVALID" -> true
            else -> false
        }
    }
}
