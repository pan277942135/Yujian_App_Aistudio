package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlan
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * KF00 Aqua Glass V2.2 photo gate for the hero card — restored to the frozen Data.md contract by
 * R1-06.
 *
 * What the previous round got wrong (and is reverted here):
 *  - the 80% number was reinterpreted as *subject retention*; contract says it is the coverage of
 *    the EXIF-corrected, centre-fitted source photo over the **complete rounded card**, with the
 *    wave panel (an authored overlay) still counted in the denominator;
 *  - `PANEL_OCCLUSION_LIMIT` was raised 0.12 → 0.60 without authorisation, which silently legalised
 *    hiding the fish behind the panel;
 *  - a photo with *no trusted subject* could still be forced full-bleed from coverage alone.
 *
 * Contract semantics kept here:
 *  - `coverage = area(Rfit ∩ F) / area(F)`, F = the complete rounded card silhouette, panel not
 *    removed;
 *  - `>= 0.80` → *attempt* a 100% safe fill, gated by subject safety and wave-panel occlusion;
 *  - `< 0.80` → keep the subject-first maximum safe scale, never force a fill;
 *  - no trusted subject / ambiguous multi-fish / version mismatch → conservative fit + band fusion;
 *  - coverage, subject retention and panel occlusion are three **independent** numbers: none of them
 *    may stand in for another.
 */
internal enum class AquaGlassPhotoMode { FULL_BLEED, FIT_WITH_FROSTED_BANDS, NO_PHOTO }

internal data class AquaGlassPhotoDecision(
    val mode: AquaGlassPhotoMode,
    /** Data.md metric against the complete rounded card silhouette. */
    val coverageCard: Float,
    /** Same fit share measured against the media viewport (diagnostic only, never a switch). */
    val coverageMedia: Float,
    /** Share of the trusted fish body that survives the chosen window; null without a bbox. */
    val subjectRetention: Float?,
    /**
     * Share of the **complete trusted subject box** (head, body, fins and tail included) hidden
     * under the wave panel. R3 FINAL FIX2 P0-02 removed the old "inset 20% per side / judge only
     * the central 60%" heuristic: edge body parts are protected too. This is both the telemetry
     * and the 0.12 gate metric. Null without a trusted box.
     */
    val panelOcclusion: Float?,
    /**
     * Post-composition expected occlusion after translate/scale avoidance. Null when no trusted
     * box. The pre-composition [panelOcclusion] remains available as the raw gate input.
     */
    val panelOcclusionAfterAvoidance: Float? = panelOcclusion,
    val plan: FishPhotoCropPlan?,
    val reason: String,
    /** R2-06A immutable production plan; renderer executes this verbatim. */
    val renderPlan: AquaGlassRenderPlan? = null,
) {
    val fillsCard: Boolean get() = mode == AquaGlassPhotoMode.FULL_BLEED

    /**
     * Stable identity of the decision inputs+outputs. The card logs this next to the render flags so
     * evidence can prove the production render used *this* plan and not a second solver.
     */
    val planId: String
        get() = "plan:${mode.name.lowercase()}:cov=%.3f:ret=%s:occ=%s:occAfter=%s:%s".format(
            coverageCard,
            subjectRetention?.let { "%.3f".format(it) } ?: "none",
            panelOcclusion?.let { "%.3f".format(it) } ?: "none",
            panelOcclusionAfterAvoidance?.let { "%.3f".format(it) } ?: "none",
            reason,
        )
}

/**
 * @param cardWidthDp hero card width (dp) — media aspect and panel gate only.
 * @param cardHeightDp hero card height (dp).
 * @param photoInsetDp frozen inner photo inset (the media viewport is the card minus this inset).
 * @param panelRectCardDp wave panel rect in card-local dp.
 */
internal fun decideAquaGlassPhoto(
    cardWidthDp: Float,
    cardHeightDp: Float,
    photoInsetDp: Float,
    panelRectCardDp: AquaGlassBox,
    sourceWidthPx: Int,
    sourceHeightPx: Int,
    boundingBox: FishPhotoBoundingBox?,
    subjectAmbiguous: Boolean = false,
    coverageThreshold: Float = AquaGlassReference.COVERAGE_FILL_THRESHOLD,
    subjectRetentionThreshold: Float = AquaGlassReference.SUBJECT_RETENTION_THRESHOLD,
    panelOcclusionLimit: Float = AquaGlassReference.PANEL_OCCLUSION_LIMIT,
): AquaGlassPhotoDecision {
    if (cardWidthDp <= 0f || cardHeightDp <= 0f || sourceWidthPx <= 0 || sourceHeightPx <= 0) {
        return AquaGlassPhotoDecision(
            mode = AquaGlassPhotoMode.NO_PHOTO,
            coverageCard = 0f,
            coverageMedia = 0f,
            subjectRetention = null,
            panelOcclusion = null,
            panelOcclusionAfterAvoidance = null,
            plan = null,
            reason = "NO_GEOMETRY",
            renderPlan = null,
        )
    }
    val mediaW = (cardWidthDp - 2f * photoInsetDp).coerceAtLeast(1f)
    val mediaH = (cardHeightDp - 2f * photoInsetDp).coerceAtLeast(1f)
    val mediaAspect = mediaW / mediaH
    val mediaFit = FishPhotoCropPlanner.fitCoverage(sourceWidthPx, sourceHeightPx, mediaAspect)
    val sourceAspect = sourceWidthPx.toFloat() / sourceHeightPx.toFloat()
    val (fitPhotoWidth, fitPhotoHeight) = if (sourceAspect >= mediaAspect) {
        mediaW to (mediaW / sourceAspect)
    } else {
        (mediaH * sourceAspect) to mediaH
    }
    val cardCornerRadius = cardWidthDp * AquaGlassReference.HERO_CORNER_RADIUS_PX /
        AquaGlassReference.HERO_W_PX
    val coverageCard = roundedCardCoverage(
        photoWidthDp = fitPhotoWidth,
        photoHeightDp = fitPhotoHeight,
        cardWidthDp = cardWidthDp,
        cardHeightDp = cardHeightDp,
        cornerRadiusDp = cardCornerRadius,
    )

    // Same planner, same inputs as the inherited renderer — never a second crop solver.
    val plan = FishPhotoCropPlanner.plan(
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
        targetAspectRatio = mediaAspect,
        boundingBox = boundingBox,
        primaryAmbiguous = subjectAmbiguous,
        coverageFillThreshold = coverageThreshold,
        subjectRetentionThreshold = subjectRetentionThreshold,
    )
    val retention = plan.subjectRetention.takeIf { plan.orientedBoundingBox != null }
    // R3 FINAL FIX2 P0-02: the gate uses the COMPLETE trusted subject box. The previous
    // "inset 20% per side, judge only the central 60%" marker could miss the head, tail and fin
    // edges that the device screenshots showed being cut/hidden.
    val occlusion = panelOcclusionShare(
        plan = plan,
        mediaWidthDp = mediaW,
        mediaHeightDp = mediaH,
        photoInsetDp = photoInsetDp,
        panelRectCardDp = panelRectCardDp,
        coreFraction = 1f,
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
    )

    val hasTrustedSubject = boundingBox != null && !subjectAmbiguous
    val occlusionOk = occlusion == null || occlusion <= panelOcclusionLimit
    val retentionOk = retention != null && retention >= subjectRetentionThreshold

    val mode = aquaGlassFillGate(
        coverageCard = coverageCard,
        coverageThreshold = coverageThreshold,
        hasTrustedSubject = hasTrustedSubject,
        occlusionOk = occlusionOk,
        retentionOk = retentionOk,
        safeFillPlanned = plan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL,
    )
    val reason = when {
        mode == AquaGlassPhotoMode.FULL_BLEED -> "COVERAGE_${"%.3f".format(coverageCard)}_SAFE_FILL"
        !hasTrustedSubject && subjectAmbiguous -> "SUBJECT_AMBIGUOUS_FIT"
        !hasTrustedSubject -> "NO_TRUSTED_SUBJECT_FIT"
        !occlusionOk -> "PANEL_SUBJECT_OCCLUSION_${"%.3f".format(occlusion ?: 0f)}"
        retention != null && !retentionOk -> "SUBJECT_RETENTION_BELOW_${"%.2f".format(subjectRetentionThreshold)}"
        coverageCard < coverageThreshold -> "COVERAGE_BELOW_${"%.2f".format(coverageThreshold)}"
        else -> plan.fallbackReason.name
    }

    // P0-02: a rejected fill must not inherit the planner's fill crop window (that is how a fish
    // stayed truncated after the veto). On every non-fill path the crop is reset to the complete
    // EXIF-oriented source and the panel-avoidance solver translates first, scales only if needed.
    val fillAccepted = mode == AquaGlassPhotoMode.FULL_BLEED
    val avoidance = if (fillAccepted) {
        AquaGlassContainAvoidance.Identity
    } else {
        aquaGlassContainAvoidance(
            mediaLeftDp = photoInsetDp,
            mediaTopDp = photoInsetDp,
            mediaWidthDp = mediaW,
            mediaHeightDp = mediaH,
            sourceWidthPx = sourceWidthPx,
            sourceHeightPx = sourceHeightPx,
            subjectBoxPx = plan.orientedBoundingBox?.takeIf { hasTrustedSubject },
            panelRectCardDp = panelRectCardDp,
        )
    }

    val fillCrop = if (fillAccepted) plan.cropRect else null
    val cropW = fillCrop?.width?.takeIf { it > 0f } ?: sourceWidthPx.toFloat()
    val cropH = fillCrop?.height?.takeIf { it > 0f } ?: sourceHeightPx.toFloat()
    val baseScaleDpPerPx = if (fillAccepted && fillCrop != null) {
        maxOf(mediaW / cropW, mediaH / cropH)
    } else {
        minOf(mediaW / sourceWidthPx.toFloat(), mediaH / sourceHeightPx.toFloat())
    }
    val renderPlan = AquaGlassRenderPlan(
        sourceKey = "src:${sourceWidthPx}x$sourceHeightPx",
        sourceVersion = "exif-corrected-v1",
        exifRotationDeg = 0,
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
        subjectBox = plan.orientedBoundingBox?.let {
            AquaGlassBox(it.left, it.top, it.right, it.bottom)
        },
        subjectShareOfCard = retention,
        cardWidthDp = cardWidthDp,
        cardHeightDp = cardHeightDp,
        cardCornerRadiusDp = cardWidthDp * AquaGlassReference.HERO_CORNER_RADIUS_PX / AquaGlassReference.HERO_W_PX,
        mediaLeftDp = photoInsetDp,
        mediaTopDp = photoInsetDp,
        mediaWidthDp = mediaW,
        mediaHeightDp = mediaH,
        cropLeftPx = fillCrop?.left ?: 0f,
        cropTopPx = fillCrop?.top ?: 0f,
        cropWidthPx = cropW,
        cropHeightPx = cropH,
        fillMode = mode.name,
        scale = baseScaleDpPerPx,
        offsetXDp = avoidance.offsetXDp,
        offsetYDp = avoidance.offsetYDp,
        fitScaleFactor = avoidance.scaleFactor,
        photoInsetDp = photoInsetDp,
        density = 0f,
        panelLeftDp = panelRectCardDp.left,
        panelTopDp = panelRectCardDp.top,
        panelWidthDp = panelRectCardDp.width,
        panelHeightDp = panelRectCardDp.height,
        assetVersion = AquaGlassReference.FROZEN_PACK_SHA256,
        reason = reason + if (!fillAccepted && avoidance.engaged) {
            "|AVOID:${if (avoidance.scaledToFit) "SCALE" else "TRANSLATE"}"
        } else {
            ""
        },
    )
    return AquaGlassPhotoDecision(
        mode = mode,
        coverageCard = coverageCard,
        coverageMedia = mediaFit,
        subjectRetention = retention,
        panelOcclusion = occlusion,
        panelOcclusionAfterAvoidance = avoidance.occlusionAfter ?: occlusion,
        plan = plan,
        reason = reason,
        renderPlan = renderPlan,
    )
}

/**
 * Area of a centre-fitted photo inside the card's actual rounded-rectangle silhouette.
 *
 * The rendered fit photo is centred in the symmetric media viewport, so its rectangle is centred
 * in card coordinates as well. Rounded-corner loss is clipped from that photo rectangle and the
 * denominator is the full rounded card area (the wave panel remains part of it).
 */
internal fun roundedCardCoverage(
    photoWidthDp: Float,
    photoHeightDp: Float,
    cardWidthDp: Float,
    cardHeightDp: Float,
    cornerRadiusDp: Float,
): Float {
    if (photoWidthDp <= 0f || photoHeightDp <= 0f || cardWidthDp <= 0f || cardHeightDp <= 0f) return 0f

    val cardWidth = cardWidthDp.toDouble()
    val cardHeight = cardHeightDp.toDouble()
    val radius = cornerRadiusDp.toDouble().coerceIn(0.0, min(cardWidth, cardHeight) / 2.0)
    val roundedCardArea = cardWidth * cardHeight - (4.0 - PI) * radius * radius
    if (roundedCardArea <= 0.0) return 0f

    val photoWidth = min(photoWidthDp.toDouble(), cardWidth)
    val photoHeight = min(photoHeightDp.toDouble(), cardHeight)
    val cornerOverlapX = (photoWidth / 2.0 - (cardWidth / 2.0 - radius)).coerceIn(0.0, radius)
    val cornerOverlapY = (photoHeight / 2.0 - (cardHeight / 2.0 - radius)).coerceIn(0.0, radius)
    val squareCornerArea = cornerOverlapX * cornerOverlapY
    val roundedCornerArea = quarterCircleIntersectionArea(radius, cornerOverlapX, cornerOverlapY)
    val outsideRoundedCorners = (squareCornerArea - roundedCornerArea).coerceAtLeast(0.0)
    val photoInsideCard = photoWidth * photoHeight - 4.0 * outsideRoundedCorners

    return (photoInsideCard / roundedCardArea).toFloat().coerceIn(0f, 1f)
}

private fun quarterCircleIntersectionArea(radius: Double, width: Double, height: Double): Double {
    if (radius <= 0.0 || width <= 0.0 || height <= 0.0) return 0.0
    val xEnd = min(width, radius)
    val yLimit = min(height, radius)
    val xFlat = sqrt(max(0.0, radius * radius - yLimit * yLimit))
    val flatArea = min(xEnd, xFlat) * yLimit
    if (xEnd <= xFlat) return flatArea

    fun primitive(x: Double): Double {
        val boundedX = x.coerceIn(0.0, radius)
        val root = sqrt(max(0.0, radius * radius - boundedX * boundedX))
        return 0.5 * (boundedX * root + radius * radius * asin((boundedX / radius).coerceIn(-1.0, 1.0)))
    }

    return flatArea + primitive(xEnd) - primitive(xFlat)
}

/**
 * Share of the trusted fish body that ends up under the wave panel, in card space.
 *
 * Mapping: source px -> media dp is a uniform scale of the chosen window; the window is centred in
 * the media viewport exactly like the inherited renderer does.
 */
internal fun panelOcclusionShare(
    plan: FishPhotoCropPlan,
    mediaWidthDp: Float,
    mediaHeightDp: Float,
    photoInsetDp: Float,
    panelRectCardDp: AquaGlassBox,
    coreFraction: Float = 1f,
    sourceWidthPx: Int = 0,
    sourceHeightPx: Int = 0,
): Float? {
    val full = plan.orientedBoundingBox ?: return null
    if (full.width <= 0f || full.height <= 0f) return null

    // Optional "body core" inset: the middle share of the box is body, the rest is fin/tail tip.
    val f = coreFraction.coerceIn(0.2f, 1f)
    val markerLeft: Float
    val markerTop: Float
    val markerWidth: Float
    val markerHeight: Float
    if (f >= 1f) {
        markerLeft = full.left
        markerTop = full.top
        markerWidth = full.width
        markerHeight = full.height
    } else {
        val cx = (full.left + full.right) / 2f
        val cy = (full.top + full.bottom) / 2f
        markerWidth = full.width * f
        markerHeight = full.height * f
        markerLeft = cx - markerWidth / 2f
        markerTop = cy - markerHeight / 2f
    }

    val window = plan.cropRect
    val visibleLeft: Float
    val visibleTop: Float
    val scale: Float
    if (window != null && window.width > 0f && window.height > 0f) {
        scale = minOf(mediaWidthDp / window.width, mediaHeightDp / window.height)
        val drawnW = window.width * scale
        val drawnH = window.height * scale
        visibleLeft = photoInsetDp + (mediaWidthDp - drawnW) / 2f
        visibleTop = photoInsetDp + (mediaHeightDp - drawnH) / 2f
    } else {
        // Fit: the whole source is shown inside the media viewport.
        val srcW = maxOf(sourceWidthPx.toFloat(), 1f)
        val srcH = maxOf(sourceHeightPx.toFloat(), 1f)
        scale = minOf(mediaWidthDp / srcW, mediaHeightDp / srcH)
        visibleLeft = photoInsetDp + (mediaWidthDp - srcW * scale) / 2f
        visibleTop = photoInsetDp + (mediaHeightDp - srcH * scale) / 2f
    }

    val originX = window?.left ?: 0f
    val originY = window?.top ?: 0f
    val subjectLeft = visibleLeft + (markerLeft - originX) * scale
    val subjectTop = visibleTop + (markerTop - originY) * scale
    val subjectRight = subjectLeft + markerWidth * scale
    val subjectBottom = subjectTop + markerHeight * scale

    val overlapW = minOf(subjectRight, panelRectCardDp.right) - maxOf(subjectLeft, panelRectCardDp.left)
    val overlapH = minOf(subjectBottom, panelRectCardDp.bottom) - maxOf(subjectTop, panelRectCardDp.top)
    if (overlapW <= 0f || overlapH <= 0f) return 0f
    val area = (subjectRight - subjectLeft) * (subjectBottom - subjectTop)
    if (area <= 0f) return null
    return ((overlapW * overlapH) / area).coerceIn(0f, 1f)
}

/**
 * The master's *clear* photo annotation (y 652..1193 inside a 641..1385 card) is the area that is
 * not covered by the wave panel; the photo itself runs underneath the panel. Kept as telemetry so
 * the report can state both readings instead of silently redefining the contract.
 */
internal const val HERO_CLEAR_PHOTO_TOP_PX = 652f
internal const val HERO_CLEAR_PHOTO_BOTTOM_PX = 1193f

/**
 * R3 FINAL FIX2 P0-02: minimum breathing gap (card dp) between the protected full subject box and
 * the wave panel / media top edge after avoidance.
 */
internal const val PANEL_SUBJECT_GAP_DP = 6f

/** Avoidance may not shrink a photo to a stamp just to satisfy an extreme annotation. */
internal const val AVOIDANCE_MIN_SCALE_FACTOR = 0.45f

/**
 * Result of the FIT-path composition solver. The executor centres the (full-source, contained)
 * photo and then applies [offsetXDp]/[offsetYDp] and [scaleFactor]; no second crop is inferred.
 */
internal data class AquaGlassContainAvoidance(
    val scaleFactor: Float,
    val offsetXDp: Float,
    val offsetYDp: Float,
    val scaledToFit: Boolean,
    val engaged: Boolean,
    /** Residual share of the full subject box under the panel after the transform; null = no box. */
    val occlusionAfter: Float?,
) {
    companion object {
        val Identity = AquaGlassContainAvoidance(
            scaleFactor = 1f,
            offsetXDp = 0f,
            offsetYDp = 0f,
            scaledToFit = false,
            engaged = false,
            occlusionAfter = null,
        )
    }
}

/**
 * Translate-first / scale-second panel avoidance for a contained (non-filled) photo.
 *
 * Coordinates are unified: [subjectBoxPx] is the EXIF-oriented, planner-space subject rect in
 * source pixels (the same space as the crop and [panelOcclusionShare]); media and panel rects are
 * card-local dp. The base transform is the ordinary uniform contain fit, exactly matching the
 * executor. Only when an upward translation cannot clear the panel without pushing the subject's
 * head out of the media viewport is an extra uniform scale applied. Blur extension remains the
 * backdrop treatment in the executor; this solver never crops.
 */
internal fun aquaGlassContainAvoidance(
    mediaLeftDp: Float,
    mediaTopDp: Float,
    mediaWidthDp: Float,
    mediaHeightDp: Float,
    sourceWidthPx: Int,
    sourceHeightPx: Int,
    subjectBoxPx: com.yujian.ai.ui.imagery.PhotoCropRect?,
    panelRectCardDp: AquaGlassBox,
    gapDp: Float = PANEL_SUBJECT_GAP_DP,
): AquaGlassContainAvoidance {
    if (mediaWidthDp <= 0f || mediaHeightDp <= 0f || sourceWidthPx <= 0 || sourceHeightPx <= 0) {
        return AquaGlassContainAvoidance.Identity
    }
    val s0 = minOf(
        mediaWidthDp / sourceWidthPx.toFloat(),
        mediaHeightDp / sourceHeightPx.toFloat(),
    )
    val basePhotoW = sourceWidthPx * s0
    val basePhotoH = sourceHeightPx * s0
    val baseLeft = mediaLeftDp + (mediaWidthDp - basePhotoW) / 2f
    val baseTop = mediaTopDp + (mediaHeightDp - basePhotoH) / 2f

    if (subjectBoxPx == null || subjectBoxPx.width <= 0f || subjectBoxPx.height <= 0f) {
        return AquaGlassContainAvoidance.Identity
    }
    val subjLeft0 = baseLeft + subjectBoxPx.left * s0
    val subjTop0 = baseTop + subjectBoxPx.top * s0
    val subjRight0 = baseLeft + subjectBoxPx.right * s0
    val subjBottom0 = baseTop + subjectBoxPx.bottom * s0

    // The bottom wave panel only matters where it horizontally overlaps the subject.
    val horizontalOverlap = minOf(subjRight0, panelRectCardDp.right) -
        maxOf(subjLeft0, panelRectCardDp.left)
    if (horizontalOverlap <= 0f || subjBottom0 <= panelRectCardDp.top - gapDp) {
        return AquaGlassContainAvoidance(
            scaleFactor = 1f,
            offsetXDp = 0f,
            offsetYDp = 0f,
            scaledToFit = false,
            engaged = false,
            occlusionAfter = 0f,
        )
    }

    val topLimit = mediaTopDp + gapDp
    val panelLimitBottom = panelRectCardDp.top - gapDp
    val overlapDp = subjBottom0 - panelLimitBottom

    // Step 1 — translate up as far as the subject top remaining inside the media viewport allows.
    val maxUpTranslation = (subjTop0 - topLimit).coerceAtLeast(0f)
    val translation = minOf(overlapDp, maxUpTranslation)
    val residualOverlap = overlapDp - translation

    // Step 2 — only if translation cannot solve it, shrink uniformly so the whole subject fits the
    // clear band between the media top and the wave panel.
    var factor = 1f
    var scaled = false
    if (residualOverlap > 0.5f) {
        val clearHeight = (panelLimitBottom - topLimit).coerceAtLeast(1f)
        val clearWidth = (mediaWidthDp - 2f * gapDp).coerceAtLeast(1f)
        val heightFactor = clearHeight / (subjectBoxPx.height * s0)
        val widthFactor = clearWidth / (subjectBoxPx.width * s0)
        factor = minOf(1f, heightFactor, widthFactor)
            .coerceAtLeast(AVOIDANCE_MIN_SCALE_FACTOR)
        scaled = factor < 0.999f
    }

    val scaledPhotoH = basePhotoH * factor
    val centeredTopAtFactor = mediaTopDp + (mediaHeightDp - scaledPhotoH) / 2f
    val desiredPhotoTop = if (scaled) {
        // Prefer resting the subject just above the panel; clamp so its head stays in view.
        val subjectBottomFromPhotoTop = subjectBoxPx.bottom * s0 * factor
        val subjectTopFromPhotoTop = subjectBoxPx.top * s0 * factor
        val bottomAligned = panelLimitBottom - subjectBottomFromPhotoTop
        val topClamped = topLimit - subjectTopFromPhotoTop
        maxOf(bottomAligned, topClamped)
    } else {
        baseTop - translation
    }
    val offsetYDp = desiredPhotoTop - centeredTopAtFactor

    // Residual occlusion under the final transform (uniform scale keeps source-relative geometry).
    val finalPhotoLeft = mediaLeftDp + (mediaWidthDp - basePhotoW * factor) / 2f
    val finalSubjLeft = finalPhotoLeft + subjectBoxPx.left * s0 * factor
    val finalSubjTop = desiredPhotoTop + subjectBoxPx.top * s0 * factor
    val finalSubjRight = finalPhotoLeft + subjectBoxPx.right * s0 * factor
    val finalSubjBottom = desiredPhotoTop + subjectBoxPx.bottom * s0 * factor
    val overlapW = minOf(finalSubjRight, panelRectCardDp.right) -
        maxOf(finalSubjLeft, panelRectCardDp.left)
    val overlapH = minOf(finalSubjBottom, panelRectCardDp.bottom) -
        maxOf(finalSubjTop, panelRectCardDp.top)
    val subjectArea = (finalSubjRight - finalSubjLeft) * (finalSubjBottom - finalSubjTop)
    val occlusionAfter = if (overlapW <= 0f || overlapH <= 0f || subjectArea <= 0f) {
        0f
    } else {
        ((overlapW * overlapH) / subjectArea).coerceIn(0f, 1f)
    }

    return AquaGlassContainAvoidance(
        scaleFactor = factor,
        offsetXDp = 0f,
        offsetYDp = offsetYDp,
        scaledToFit = scaled,
        engaged = scaled || kotlin.math.abs(offsetYDp) > 0.5f,
        occlusionAfter = occlusionAfter,
    )
}

/**
 * R3-03: the single fill decision, extracted so the exact boundary can be tested at 0.799 / 0.800 /
 * 0.801 with the *production* predicate instead of a re-implementation.
 *
 * `coverage >= threshold` is the frozen comparison: 0.800 clears the gate, 0.799 does not. Coverage
 * alone is never permission to fill — a trusted subject, an acceptable key-part occlusion and a
 * surviving subject are all required.
 */
internal fun aquaGlassFillGate(
    coverageCard: Float,
    coverageThreshold: Float,
    hasTrustedSubject: Boolean,
    occlusionOk: Boolean,
    retentionOk: Boolean,
    safeFillPlanned: Boolean,
): AquaGlassPhotoMode = when {
    // No trusted subject: the contract forbids forcing a fill we cannot prove safe.
    !hasTrustedSubject -> AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS
    // Trusted subject pushed mostly behind the wave panel is never an accepted fill.
    !occlusionOk -> AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS
    // Coverage >= 80% of the complete rounded card: attempt a 100% safe fill.
    coverageCard >= coverageThreshold && safeFillPlanned && retentionOk -> AquaGlassPhotoMode.FULL_BLEED
    // Coverage < 80%: keep the subject-first maximum safe scale instead of forcing a fill.
    else -> AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS
}

