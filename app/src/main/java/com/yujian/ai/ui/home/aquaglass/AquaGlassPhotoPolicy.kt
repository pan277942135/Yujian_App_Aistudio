package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlan
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import com.yujian.ai.ui.imagery.PhotoCropRect

/**
 * KF00 Aqua Glass V2.2 photo gate for the hero card.
 *
 * This type does **not** implement a second crop solver. It calls the inherited, already verified
 * `FishPhotoCropPlanner` with the card media aspect and turns its plan into
 *  - the render mode used by the card (`FULL_BLEED` vs `FIT_WITH_FROSTED_BANDS`),
 *  - the numbers Data.md asks to log: card coverage, media coverage, subject retention and the
 *    share of the fish body hidden under the wave panel.
 *
 * Contract notes (Data.md, 80% section):
 *  - `coverage = area(fit ∩ card outline) / area(card outline)`; the panel is *not* removed from
 *    the denominator;
 *  - the panel is an overlay, so its occlusion is evaluated as a separate gate;
 *  - the user override for this round: a full-bleed fill is accepted when at least 80% of the
 *    trusted fish core survives, not when the whole detector box does.
 */
internal enum class AquaGlassPhotoMode { FULL_BLEED, FIT_WITH_FROSTED_BANDS, NO_PHOTO }

internal data class AquaGlassPhotoDecision(
    val mode: AquaGlassPhotoMode,
    /** Data.md metric against the full card outline. */
    val coverageCard: Float,
    /** Same fit share measured against the media viewport (what the eye sees). */
    val coverageMedia: Float,
    /** Share of the trusted fish body that survives the chosen window; null without a bbox. */
    val subjectRetention: Float?,
    /** Share of the fish body hidden under the wave panel; null without a bbox. */
    val panelOcclusion: Float?,
    val plan: FishPhotoCropPlan?,
    val reason: String,
) {
    val fillsCard: Boolean get() = mode == AquaGlassPhotoMode.FULL_BLEED
}

/**
 * @param cardWidthDp hero card width (dp) — used for the media aspect and the panel gate only.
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
            plan = null,
            reason = "NO_GEOMETRY",
        )
    }
    val mediaW = (cardWidthDp - 2f * photoInsetDp).coerceAtLeast(1f)
    val mediaH = (cardHeightDp - 2f * photoInsetDp).coerceAtLeast(1f)
    val mediaAspect = mediaW / mediaH
    val cardArea = cardWidthDp * cardHeightDp

    val mediaFit = FishPhotoCropPlanner.fitCoverage(sourceWidthPx, sourceHeightPx, mediaAspect)
    val coverageCard = (mediaFit * mediaW * mediaH / cardArea).coerceIn(0f, 1f)
    val coverageMedia = mediaFit

    // One planner call decides fill vs keep; identical inputs to the inherited renderer.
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
    )
    val planUrgesFill = plan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL
    val occlusionOk = occlusion == null || occlusion <= panelOcclusionLimit
    val retentionOk = retention != null && retention >= subjectRetentionThreshold

    // coverage >= 0.80 means the untouched photo already covers the card; fill is then preferred
    // and only the subject and panel gates can veto it (Data.md).
    val mode = when {
        planUrgesFill && retentionOk && occlusionOk -> AquaGlassPhotoMode.FULL_BLEED
        coverageCard >= coverageThreshold && !plan.killsSubject(occlusion, panelOcclusionLimit) ->
            AquaGlassPhotoMode.FULL_BLEED
        else -> AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS
    }
    val reason = when {
        mode == AquaGlassPhotoMode.FULL_BLEED && planUrgesFill -> "SUBJECT_SAFE_FILL"
        mode == AquaGlassPhotoMode.FULL_BLEED -> "COVERAGE_FILL_NO_SUBJECT_RISK"
        occlusion != null && !occlusionOk -> "PANEL_OCCLUSION_${plan.fallbackReason.name}"
        retention != null && !retentionOk -> "SUBJECT_RETENTION_BELOW_THRESHOLD"
        else -> plan.fallbackReason.name
    }
    return AquaGlassPhotoDecision(
        mode = mode,
        coverageCard = coverageCard,
        coverageMedia = coverageMedia,
        subjectRetention = retention,
        panelOcclusion = occlusion,
        plan = plan,
        reason = reason,
    )
}

private fun FishPhotoCropPlan.killsSubject(occlusion: Float?, limit: Float): Boolean {
    if (mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL) return false
    if (occlusion == null) return false
    return occlusion > limit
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
): Float? {
    val bbox = plan.orientedBoundingBox ?: return null
    val window = plan.cropRect
    val subjectArea = bbox.width * bbox.height
    if (subjectArea <= 0f) return null
    val (visibleLeft, visibleTop, scale) = if (window != null && window.width > 0f && window.height > 0f) {
        val s = minOf(mediaWidthDp / window.width, mediaHeightDp / window.height)
        val drawnW = window.width * s
        val drawnH = window.height * s
        Triple(
            photoInsetDp + (mediaWidthDp - drawnW) / 2f,
            photoInsetDp + (mediaHeightDp - drawnH) / 2f,
            s,
        )
    } else {
        // Fit: the whole source is shown inside the media viewport.
        val s = minOf(mediaWidthDp / maxOf(bbox.right, 1f), mediaHeightDp / maxOf(bbox.bottom, 1f))
        Triple(photoInsetDp, photoInsetDp, s)
    }
    val subjectLeft = visibleLeft + (bbox.left - (window?.left ?: 0f)) * scale
    val subjectTop = visibleTop + (bbox.top - (window?.top ?: 0f)) * scale
    val subjectW = bbox.width * scale
    val subjectH = bbox.height * scale
    val overlapW = minOf(subjectLeft + subjectW, panelRectCardDp.right) - maxOf(subjectLeft, panelRectCardDp.left)
    val overlapH = minOf(subjectTop + subjectH, panelRectCardDp.bottom) - maxOf(subjectTop, panelRectCardDp.top)
    if (overlapW <= 0f || overlapH <= 0f) return 0f
    val subjectCardArea = subjectW * subjectH
    if (subjectCardArea <= 0f) return null
    return ((overlapW * overlapH) / subjectCardArea).coerceIn(0f, 1f)
}

/**
 * The master's *clear* photo annotation (y 652..1193 inside a 641..1385 card) is the area that is
 * not covered by the wave panel; the photo itself runs underneath the panel. Kept as telemetry so
 * the report can state both readings instead of silently redefining the contract.
 */
internal const val HERO_CLEAR_PHOTO_TOP_PX = 652f
internal const val HERO_CLEAR_PHOTO_BOTTOM_PX = 1193f