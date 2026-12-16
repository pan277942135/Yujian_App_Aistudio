package com.yujian.ai.ui.home

import kotlin.math.abs

/**
 * KF00 V2.0: the single continuous motion contract for the Home catch carousel.
 *
 * Every moving property is a pure function of one signed distance, so scale, vertical drop,
 * card alpha and overlay alpha can never desynchronise or flip on a `currentPage` change.
 * Distance is computed once by the Pager (real `currentPageOffsetFraction`), never by a timer.
 */
internal data class GeminiHomeCardMotion(
    /** 0 = centred/active, 1 = fully a side card. */
    val distance: Float,
    /** 1 = centred/active, 0 = fully a side card. */
    val focus: Float,
    val scaleX: Float,
    val scaleY: Float,
    /** Multiplier for the solved neighbour drop; 0 when centred. */
    val translationYFactor: Float,
    val cardAlpha: Float,
    val overlayAlpha: Float,
)

/**
 * @param signedDistance `(currentPage - page) + currentPageOffsetFraction`; sign encodes which
 *   side the page sits on, magnitude is always clamped to 0..1.
 */
internal fun geminiHomeCardMotion(
    signedDistance: Float,
    sideScaleX: Float,
    sideScaleY: Float,
    sideMinAlpha: Float = GeminiHomeSideCardMinAlpha,
): GeminiHomeCardMotion {
    val safe = if (signedDistance.isFinite()) signedDistance else 0f
    val distance = abs(safe).coerceIn(0f, 1f)
    val focus = 1f - distance
    return GeminiHomeCardMotion(
        distance = distance,
        focus = focus,
        scaleX = 1f - distance * (1f - sideScaleX),
        scaleY = 1f - distance * (1f - sideScaleY),
        translationYFactor = distance,
        cardAlpha = sideMinAlpha + (1f - sideMinAlpha) * focus,
        overlayAlpha = focus,
    )
}