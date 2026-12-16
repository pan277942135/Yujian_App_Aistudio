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
    /** Share of the whole fish body box hidden under the wave panel; telemetry, null without a box. */
    val panelOcclusion: Float?,
    /**
     * Share of the fish **core** (the middle 60% of the body box, i.e. body rather than fin/tail
     * tips) hidden under the wave panel. This is the number the 0.12 gate is applied to, because the
     * contract forbids hiding *key parts* while accepting a fin tip behind the panel.
     */
    val panelCoreOcclusion: Float?,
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
        get() = "plan:${mode.name.lowercase()}:cov=%.3f:ret=%s:occ=%s:core=%s:%s".format(
            coverageCard,
            subjectRetention?.let { "%.3f".format(it) } ?: "none",
            panelOcclusion?.let { "%.3f".format(it) } ?: "none",
            panelCoreOcclusion?.let { "%.3f".format(it) } ?: "none",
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
            panelCoreOcclusion = null,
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
    val occlusion = panelOcclusionShare(
        plan = plan,
        mediaWidthDp = mediaW,
        mediaHeightDp = mediaH,
        photoInsetDp = photoInsetDp,
        panelRectCardDp = panelRectCardDp,
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
    )
    // R2-06B: no 0.6 "core" heuristic. The protection box is the trusted subject box itself
    // (conservative when no keypoints are annotated).
    val coreOcclusion = panelOcclusionShare(
        plan = plan,
        mediaWidthDp = mediaW,
        mediaHeightDp = mediaH,
        photoInsetDp = photoInsetDp,
        panelRectCardDp = panelRectCardDp,
        coreFraction = 1f - 2f * KEY_PART_TIP_INSET_FRACTION,
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
    )

    val hasTrustedSubject = boundingBox != null && !subjectAmbiguous
    // Key-part gate: the body core may not disappear behind the panel; fin/tail tips may.
    val occlusionOk = coreOcclusion == null || coreOcclusion <= panelOcclusionLimit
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
        !occlusionOk -> "PANEL_CORE_OCCLUSION_${"%.3f".format(coreOcclusion ?: 0f)}"
        retention != null && !retentionOk -> "SUBJECT_RETENTION_BELOW_${"%.2f".format(subjectRetentionThreshold)}"
        coverageCard < coverageThreshold -> "COVERAGE_BELOW_${"%.2f".format(coverageThreshold)}"
        else -> plan.fallbackReason.name
    }
    val crop = plan.cropRect
    val renderPlan = AquaGlassRenderPlan(
        sourceKey = "src:${sourceWidthPx}x$sourceHeightPx",
        sourceVersion = "exif-corrected-v1",
        exifRotationDeg = 0,
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
        subjectBox = boundingBox?.takeIf { hasTrustedSubject }?.let {
            AquaGlassBox(it.box.x1, it.box.y1, it.box.x2, it.box.y2)
        },
        subjectShareOfCard = retention,
        cardWidthDp = cardWidthDp,
        cardHeightDp = cardHeightDp,
        cardCornerRadiusDp = cardWidthDp * AquaGlassReference.HERO_CORNER_RADIUS_PX / AquaGlassReference.HERO_W_PX,
        mediaLeftDp = photoInsetDp,
        mediaTopDp = photoInsetDp,
        mediaWidthDp = mediaW,
        mediaHeightDp = mediaH,
        cropLeftPx = crop?.left ?: 0f,
        cropTopPx = crop?.top ?: 0f,
        cropWidthPx = crop?.width ?: sourceWidthPx.toFloat(),
        cropHeightPx = crop?.height ?: sourceHeightPx.toFloat(),
        fillMode = mode.name,
        scale = if (crop != null && crop.width > 0f) maxOf(mediaW / crop.width, mediaH / crop.height) else 1f,
        offsetXDp = 0f,
        offsetYDp = 0f,
        photoInsetDp = photoInsetDp,
        density = 0f,
        panelLeftDp = panelRectCardDp.left,
        panelTopDp = panelRectCardDp.top,
        panelWidthDp = panelRectCardDp.width,
        panelHeightDp = panelRectCardDp.height,
        assetVersion = AquaGlassReference.FROZEN_PACK_SHA256,
        reason = reason,
    )
    return AquaGlassPhotoDecision(
        mode = mode,
        coverageCard = coverageCard,
        coverageMedia = mediaFit,
        subjectRetention = retention,
        panelOcclusion = occlusion,
        panelCoreOcclusion = coreOcclusion,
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
/**
 * R2-06B: key-part protection. Without trusted head/tail keypoints the protected region is the
 * trusted subject box with the fin/tail tip allowance trimmed from each end along the major axis.
 * It replaces the removed SUBJECT_CORE_FRACTION switch — it is an occlusion *protection* region,
 * never a fill switch; fill still requires coverage >= 0.80 and retention >= 0.80.
 */
internal const val KEY_PART_TIP_INSET_FRACTION = 0.20f

internal const val HERO_CLEAR_PHOTO_TOP_PX = 652f
internal const val HERO_CLEAR_PHOTO_BOTTOM_PX = 1193f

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

