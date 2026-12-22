package com.yujian.ai.ui.recognition.realm

import androidx.compose.ui.geometry.Rect

/**
 * How complete the extracted fish actually is (V3.2 R2 §10).
 *
 * The capital mistake this prevents: showing a cut-out fish with a missing head, a chewed tail or a
 * human hand welded to the belly as if it were a complete fish. The classification only decides what
 * may be *drawn independently* on B; the classification result, the numbers and A face never change.
 */
enum class FishBodyIntegrityStatus {
    /** Whole body inside the frame, trustworthy silhouette. */
    FULL,

    /** Real visible body with a genuine occlusion notch (hand over belly, missing fin tip). */
    PARTIAL,

    /** Detection box cut through the body: the original photo still has more fish than the mask. */
    CLIPPED,

    /** Not a usable subject — no independent fish may be shown. */
    UNUSABLE,
}

data class FishBodyIntegrity(
    val status: FishBodyIntegrityStatus,
    val reason: String,
) {
    /** Only a trustworthy body may be presented stranded in the water world on B. */
    val allowsStandaloneBFace: Boolean get() = status == FishBodyIntegrityStatus.FULL || status == FishBodyIntegrityStatus.PARTIAL
}

object FishBodyIntegrityClassifier {

    /** Edge band (photo-normalized) within which a mask bounds counts as touching the frame. */
    private const val EDGE_BAND = 0.012f
    /** Below this foreground coverage the mask is a fragment, not a fish. */
    private const val MIN_COVERAGE = 0.03f
    /** Below this coverage the silhouette is thin enough to be a partial body. */
    private const val PARTIAL_COVERAGE = 0.26f

    fun classify(
        bounds: Rect,
        coverage: Float,
        photoAspect: Float = 1f,
        edgeCut: Boolean? = null,
    ): FishBodyIntegrity {
        if (bounds.width <= 0f || bounds.height <= 0f) {
            return FishBodyIntegrity(FishBodyIntegrityStatus.UNUSABLE, "EMPTY_BOUNDS")
        }
        if (coverage.isFinite() && coverage in 0f..MIN_COVERAGE) {
            return FishBodyIntegrity(FishBodyIntegrityStatus.UNUSABLE, "COVERAGE_TOO_LOW(${coverage})")
        }
        val touches = buildList {
            if (bounds.left <= EDGE_BAND) add("LEFT")
            if (bounds.top <= EDGE_BAND) add("TOP")
            if (bounds.right >= 1f - EDGE_BAND) add("RIGHT")
            if (bounds.bottom >= 1f - EDGE_BAND) add("BOTTOM")
        }
        // A wide fish touching left/right is normal in a horizontal photo; a cut through the head or
        // the tail (top/bottom on a landscape frame) is what the detection box truncation looks like.
        val headTailCut = edgeCut ?: touches.any { it == "TOP" || it == "BOTTOM" }
        if (headTailCut) {
            return FishBodyIntegrity(FishBodyIntegrityStatus.CLIPPED, "FRAME_TOUCH_${touches.joinToString("+")}")
        }
        if (coverage.isFinite() && coverage < PARTIAL_COVERAGE) {
            return FishBodyIntegrity(FishBodyIntegrityStatus.PARTIAL, "THIN_BODY(${coverage})")
        }
        if (touches.isNotEmpty()) {
            return FishBodyIntegrity(FishBodyIntegrityStatus.PARTIAL, "EDGE_TOUCH_${touches.joinToString("+")}")
        }
        return FishBodyIntegrity(FishBodyIntegrityStatus.FULL, "COVERAGE_OK($coverage, aspect=$photoAspect)")
    }
}

/**
 * Reserved seam for a future completion/enhancement model (§10).
 *
 * It is intentionally *not* wired into the six-second path: the identify flow keeps the real
 * original photo and the real mask, and a future model may only add a withdrawable, clearly-marked
 * B-face derivative. Nothing here can overwrite the source pixels.
 */
data class FishBodyEnhancementRequest(
    val originalPhotoRef: String,
    val maskRef: String,
    val roi: Rect,
    val integrity: FishBodyIntegrity,
    val holeMaskRef: String? = null,
    val modelVersion: String = "unassigned",
)

sealed class FishBodyEnhancementResult {
    data class Enhanced(
        val cutoutRef: String,
        val holeMaskRef: String?,
        val confidence: Float,
        val modelVersion: String,
        val markedAsAiCompletion: Boolean = true,
    ) : FishBodyEnhancementResult()

    data class Rejected(val reason: String) : FishBodyEnhancementResult()
}

interface FishBodyEnhancer {
    suspend fun enhance(request: FishBodyEnhancementRequest): FishBodyEnhancementResult
}

/** Default seam: no model is loaded, so every request is refused instead of faking a fin. */
object UnavailableFishBodyEnhancer : FishBodyEnhancer {
    override suspend fun enhance(request: FishBodyEnhancementRequest): FishBodyEnhancementResult =
        FishBodyEnhancementResult.Rejected("NO_MODEL_WIRED")
}
