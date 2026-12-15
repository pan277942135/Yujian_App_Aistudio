package com.yujian.ai.ui.home

/**
 * R2.6 unique measured geometry solver for the KF00 home carousel.
 *
 * The GeometrySpec remains the authoritative frozen-contract entry point (viewport,
 * header, footer, avatar/orb optics, gap policy). After the MiddleSection measures
 * the real remaining width and height, this single pure-Kotlin solver produces the
 * only final production geometry consumed by the card, the Pager, the neighbor
 * transform and the clip viewport. No other production path may recompute a second
 * card width, track width, neighbor width or content inset.
 *
 * Joint solve (frozen 247:293 aspect, overridable for the KF00 V2.2 555:744 hero):
 *   A = cardAspect
 *   W = min(Wcap, Hcap·A, Havailable·A, trackConstraintW)
 *   H = W / A
 *
 * Center-scale peek model (neighbor scaled about its center):
 *   neighbor half-width retreat = (W - N) / 2
 *   E = clamp((T - W)/2 - G - (W - N)/2, 0, N)
 *   R = E / N
 *   T = W·[2 - (1 - 2r)·q] + 2G   (r = target peek, q = N/W)
 */
internal data class ResolvedHomeGeometry(
    val cardWidthDp: Float,
    val cardHeightDp: Float,
    val trackWidthDp: Float,
    val pageSpacingDp: Float,
    val contentInsetStartDp: Float,
    val contentInsetEndDp: Float,
    val neighborWidthDp: Float,
    val neighborScaleX: Float,
    val neighborScaleY: Float,
    val neighborTranslationYDp: Float,
    val neighborVisibleWidthDp: Float,
    val neighborVisibleRatio: Float,
    val scrollRequired: Boolean,
    /**
     * Single authoritative scroll decision for the whole home column. Every consumer reads
     * only this value; there is no second `groupHeight > maxHeight` or per-slice OR check.
     */
    val scrollPolicy: GeminiHomeScrollPolicy,
)

/** Frozen neighbor full-width ratio bounds, relative to the active card width. */
private const val Kf00NeighborRatioMin = 0.42f
private const val Kf00NeighborRatioMax = 0.86f
/** Reference neighbor full-width ratio; frozen bounds above are the hard limits. */
private const val Kf00NeighborRatioReference = 0.82f

internal fun resolveResolvedHomeGeometry(
    availableWidthDp: Float,
    availableCardHeightDp: Float,
    maxCardWidthDp: Float,
    maxCardHeightDp: Float,
    minReadableCardHeightDp: Float,
    neighborHeightFraction: Float,
    peekTopOffsetDp: Float,
    hasNeighbors: Boolean,
    headerHeightDp: Float = 0f,
    leadingGapDp: Float = 0f,
    trailingGapDp: Float = 0f,
    pageChromeHeightDp: Float = 0f,
    pageHeightDp: Float = 0f,
    frozenPolicyRequiresScroll: Boolean = false,
    /**
     * KF00 V2.2: the Aqua Glass hero is 555:744 (0.745968). The solver stays single-source: it
     * receives the aspect instead of growing a second implementation. Defaults to the frozen
     * 247:293 card so every existing caller is untouched.
     */
    cardAspect: Float = GeminiHomeCardAspect,
): ResolvedHomeGeometry {
    require(availableWidthDp > 0f && availableCardHeightDp >= 0f)
    require(headerHeightDp >= 0f && leadingGapDp >= 0f && trailingGapDp >= 0f)
    require(pageChromeHeightDp >= 0f && pageHeightDp >= 0f)
    require(cardAspect.isFinite() && cardAspect > 0f)
    val aspect = cardAspect
    val targetPeek = GeminiHomeNeighborVisibleRatioTarget

    val minReadableWidthDp = minReadableCardHeightDp * aspect
    val spacing = (availableWidthDp * 0.025f).coerceIn(8f, 12f)

    // Track-constrained card width for the center-scale peek model:
    // W <= (T - 2G) / [2 - (1 - 2r)·q].
    val denominator = 2f - (1f - 2f * targetPeek) * Kf00NeighborRatioReference
    val trackConstraintW = if (denominator > 0f) {
        (availableWidthDp - 2f * spacing) / denominator
    } else {
        availableWidthDp
    }

    var width = minOf(
        maxCardWidthDp,
        maxCardHeightDp * aspect,
        availableCardHeightDp * aspect,
        trackConstraintW,
    ).coerceAtLeast(1f)

    var scrollRequired = false
    if (width < minReadableWidthDp) {
        // Below the minimum readable size: keep the frozen minimum and let the
        // existing Middle scroll path carry the content; never squash the card.
        width = minReadableWidthDp.coerceAtMost(availableWidthDp)
        scrollRequired = true
    }
    // Never render wider than the measured available width.
    width = width.coerceAtMost(availableWidthDp)
    val height = (width / aspect)

    val neighborWidth = if (hasNeighbors) {
        (Kf00NeighborRatioReference * width)
            .coerceIn(Kf00NeighborRatioMin * width, Kf00NeighborRatioMax * width)
    } else {
        0f
    }
    val scaleX = if (hasNeighbors && width > 0f) neighborWidth / width else 1f
    val scaleY = neighborHeightFraction
    val neighborTranslationY = peekTopOffsetDp - height * ((1f - scaleY) / 2f)

    val trackWidth = if (hasNeighbors) {
        val modelTrack = width * (2f - (1f - 2f * targetPeek) * scaleX) + 2f * spacing
        minOf(availableWidthDp, modelTrack)
    } else {
        width
    }
    val contentInset = ((trackWidth - width) / 2f).coerceAtLeast(0f)

    val visibleWidth = if (hasNeighbors) {
        val retreat = (width - neighborWidth) / 2f
        ((trackWidth - width) / 2f - spacing - retreat)
            .coerceIn(0f, neighborWidth)
    } else {
        0f
    }
    val visibleRatio = if (hasNeighbors && neighborWidth > 0f) visibleWidth / neighborWidth else 0f

    // Complete-column budget: Top/Footer chrome (measured by the parent Column as the space
    // the Middle section did not receive) + this section's own header, gaps and the solved
    // card. One comparison, one result, consumed by every layout branch.
    val columnContentHeight = pageChromeHeightDp + headerHeightDp + leadingGapDp + trailingGapDp + height
    val policy = if (
        frozenPolicyRequiresScroll ||
        scrollRequired ||
        (pageHeightDp > 0f && columnContentHeight > pageHeightDp + 0.5f)
    ) {
        GeminiHomeScrollPolicy.SCROLL
    } else {
        GeminiHomeScrollPolicy.FIXED
    }

    return ResolvedHomeGeometry(
        cardWidthDp = width,
        cardHeightDp = height,
        trackWidthDp = trackWidth,
        pageSpacingDp = spacing,
        contentInsetStartDp = contentInset,
        contentInsetEndDp = contentInset,
        neighborWidthDp = neighborWidth,
        neighborScaleX = scaleX,
        neighborScaleY = scaleY,
        neighborTranslationYDp = neighborTranslationY,
        neighborVisibleWidthDp = visibleWidth,
        neighborVisibleRatio = visibleRatio,
        scrollRequired = scrollRequired,
        scrollPolicy = policy,
    )
}
