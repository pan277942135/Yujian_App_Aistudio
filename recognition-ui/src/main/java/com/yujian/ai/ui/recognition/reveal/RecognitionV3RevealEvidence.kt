package com.yujian.ai.ui.recognition.reveal

/**
 * V3 handoff receipt: the only evidence the V3 reveal needs before Result.
 *
 * V3 has no Orb, no FishPath ledger and no Glyph, so the legacy FULL_REVEAL join
 * (which waits for a P* path binding) can never complete. V3 instead proves the
 * reveal with the real artifacts it already used on screen: the MagicTouch mask
 * hash, the trusted contour hash/segment count, the detector box, and the real
 * Classifier top-1. The store turns this receipt into a STATIC_RESULT handoff so
 * Result becomes reachable without any fake path or skipped stage.
 */
data class RecognitionV3RevealEvidence(
    val photoSha256: String,
    val maskSha256: String,
    val contourSha256: String,
    val contourSegments: Int,
    val contourPoints: Int,
    val roiX1: Float,
    val roiY1: Float,
    val roiX2: Float,
    val roiY2: Float,
    val detectorConfidence: Float,
    val maskProcessingMs: Long,
    val speciesKey: String,
    val speciesName: String,
    val classifierConfidence: Float,
    val recordedAtUptimeMs: Long,
    /** Attempt identity (V3.1 03.5). */
    val imageId: String = "",
    val attemptId: String = "",
    val sessionId: String = "",
    /** Real event timestamps, never scheduled ones (V3.1 02.1). */
    val t0AtMs: Long = -1L,
    val sAtMs: Long = -1L,
    val rAtMs: Long = -1L,
    val hAtMs: Long = -1L,
    /** Time spent building the pixel-alpha render assets, off the main thread. */
    val revealPrepareMs: Long = 0L,
) {
    fun isValid(): Boolean = photoSha256.isNotBlank() &&
        maskSha256.isNotBlank() &&
        contourSha256.isNotBlank() &&
        contourSegments >= 3 &&
        contourPoints > 0 &&
        listOf(roiX1, roiY1, roiX2, roiY2).all { it.isFinite() && it in 0f..1f } &&
        roiX2 > roiX1 && roiY2 > roiY1 &&
        detectorConfidence.isFinite() && detectorConfidence in 0f..1f &&
        speciesKey.isNotBlank() && speciesName.isNotBlank() &&
        classifierConfidence.isFinite() && classifierConfidence in 0f..1f
}
