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

internal data class AquaGlassSafePlacement(val scale: Float, val offsetX: Float, val offsetY: Float)

/** Returns the most central safe translation at an already selected photo scale. */
internal fun aquaGlassPlacementAtScale(
    sourceW: Int, sourceH: Int,
    mediaLeft: Float, mediaTop: Float, mediaW: Float, mediaH: Float,
    subject: com.yujian.ai.ui.imagery.PhotoCropRect?, panel: AquaGlassBox, scale: Float,
): AquaGlassSafePlacement? {
    if (sourceW <= 0 || sourceH <= 0 || mediaW <= 0f || mediaH <= 0f ||
        panel.width <= 0f || subject == null || scale <= 0f
    ) return null
    if (listOf(mediaLeft, mediaTop, mediaW, mediaH, panel.left, panel.top, panel.right, panel.bottom,
            subject.left, subject.top, subject.right, subject.bottom, scale).any { !it.isFinite() }
    ) return null
    if (subject.width <= 0f || subject.height <= 0f || !scale.isFinite()) return null
    val margin = 2f
    fun wave(x: Float): Float = panel.top + aquaGlassWaveOffsetPx(x - panel.left, panel.width)
    fun minimumWave(left: Float, right: Float): Float {
        val a = left.coerceIn(panel.left, panel.right)
        val b = right.coerceIn(panel.left, panel.right)
        var minY = minOf(wave(a), wave(b))
        val steps = 16
        for (i in 1 until steps) {
            val x = a + (b - a) * (i.toFloat() / steps)
            val y = wave(x)
            if (y < minY) minY = y
        }
        return minY
    }
    val photoW = sourceW * scale
    val photoH = sourceH * scale
    val centeredLeft = mediaLeft + (mediaW - photoW) / 2f
    val centeredTop = mediaTop + (mediaH - photoH) / 2f
    val xMin = mediaLeft + margin - centeredLeft - subject.left * scale
    val xMax = mediaLeft + mediaW - margin - centeredLeft - subject.right * scale
    if (xMin > xMax) return null

    // When centered placement (dx = 0) already keeps the subject inside horizontal card bounds,
    // keep the photo symmetrically centered so portrait photos never get shoved to one wall to
    // dodge a tiny wave trough. Only search horizontal translations when 0f is outside [xMin, xMax].
    val shifts = if (0f in xMin..xMax) {
        sequenceOf(0f)
    } else {
        val candidates = linkedSetOf(0f.coerceIn(xMin, xMax), xMin, xMax)
        for (phase in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val x = panel.left + panel.width * phase
            candidates += (x - centeredLeft - subject.left * scale).coerceIn(xMin, xMax)
            candidates += (x - centeredLeft - subject.right * scale).coerceIn(xMin, xMax)
            candidates += (x - centeredLeft - (subject.left + subject.right) * scale / 2f)
                .coerceIn(xMin, xMax)
        }
        candidates.asSequence()
    }
    val safeTop = mediaTop + margin
    val subjectHeight = subject.height * scale
    val feasible = shifts
        .map { dx ->
            val left = centeredLeft + dx + subject.left * scale
            val right = centeredLeft + dx + subject.right * scale
            val safeBottom = minOf(mediaTop + mediaH - margin, minimumWave(left, right) - margin)
            Triple(dx, safeBottom, safeBottom - safeTop)
        }
        .filter { (_, _, clearHeight) -> clearHeight >= subjectHeight }
        .minByOrNull { (dx, _, _) -> kotlin.math.abs(dx) }
        ?: return null

    val (dx, safeBottom, clearHeight) = feasible
    val centeredSubjectTop = safeTop + (clearHeight - subjectHeight) / 2f
    val dy = centeredSubjectTop - centeredTop - subject.top * scale
    return AquaGlassSafePlacement(scale, dx, dy)
}

/** Finds the largest scale that retains the complete trusted box above the real dynamic wave. */
internal fun aquaGlassMaximumSafePlacement(
    sourceW: Int, sourceH: Int,
    mediaLeft: Float, mediaTop: Float, mediaW: Float, mediaH: Float,
    subject: com.yujian.ai.ui.imagery.PhotoCropRect?, panel: AquaGlassBox,
): AquaGlassSafePlacement? {
    if (sourceW <= 0 || sourceH <= 0 || mediaW <= 0f || mediaH <= 0f ||
        panel.width <= 0f || subject == null
    ) return null
    val cover = maxOf(mediaW / sourceW, mediaH / sourceH)
    aquaGlassPlacementAtScale(sourceW, sourceH, mediaLeft, mediaTop, mediaW, mediaH,
        subject, panel, cover)?.let { return it }
    // Feasibility is monotonic in scale: shrinking a placement about its subject keeps the box in
    // the media window and above the wave. Binary search therefore returns the largest safe image
    // scale instead of stopping at a hand-picked minimum or a coarse scale ladder.
    var low = 0f
    var high = cover
    var best: AquaGlassSafePlacement? = null
    repeat(28) {
        val mid = (low + high) / 2f
        val candidate = aquaGlassPlacementAtScale(
            sourceW, sourceH, mediaLeft, mediaTop, mediaW, mediaH, subject, panel, mid,
        )
        if (candidate != null) {
            low = mid
            best = candidate
        } else {
            high = mid
        }
    }
    return best
}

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
     * Expected occlusion after the maximum-safe transform when one exists. If geometry cannot
     * produce a safe placement, this remains the raw pre-composition [panelOcclusion].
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
    separatePhotoSlot: Boolean = false,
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
    // Dividing two rounded Float aspects can turn an exact 80% into
    // 0.79999995 (800×1250 in 264×330). Compare fitted areas with one
    // rounding at the end, without relaxing the gate for smaller photos.
    val mediaFit = if (separatePhotoSlot) {
        val horizontal = sourceWidthPx * mediaH.toDouble()
        val vertical = sourceHeightPx * mediaW.toDouble()
        (minOf(horizontal, vertical) / maxOf(horizontal, vertical)).toFloat()
    } else FishPhotoCropPlanner.fitCoverage(sourceWidthPx, sourceHeightPx, mediaAspect)
    val sourceAspect = sourceWidthPx.toFloat() / sourceHeightPx.toFloat()
    val (fitPhotoWidth, fitPhotoHeight) = if (sourceAspect >= mediaAspect) {
        mediaW to (mediaW / sourceAspect)
    } else {
        (mediaH * sourceAspect) to mediaH
    }
    val cardCornerRadius = cardWidthDp * AquaGlassReference.HERO_CORNER_RADIUS_PX /
        AquaGlassReference.HERO_W_PX
    val coverageCard = if (separatePhotoSlot) mediaFit else roundedCardCoverage(
        photoWidthDp = fitPhotoWidth,
        photoHeightDp = fitPhotoHeight,
        cardWidthDp = cardWidthDp,
        cardHeightDp = cardHeightDp,
        cornerRadiusDp = cardCornerRadius,
    )

    // Same planner, same inputs as the inherited renderer — never a second crop solver.
    // All separated slots use the same protection as the home hero, including
    // callers that omit the optional legacy retention threshold.
    val requiredRetention = if (separatePhotoSlot) maxOf(.999f, subjectRetentionThreshold)
        else subjectRetentionThreshold
    val plan = FishPhotoCropPlanner.plan(
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
        targetAspectRatio = mediaAspect,
        boundingBox = boundingBox,
        primaryAmbiguous = subjectAmbiguous,
        coverageFillThreshold = coverageThreshold,
        subjectRetentionThreshold = requiredRetention,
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
    val retentionOk = retention != null && retention >= requiredRetention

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
        retention != null && !retentionOk -> "SUBJECT_RETENTION_BELOW_${"%.2f".format(requiredRetention)}"
        coverageCard < coverageThreshold -> "COVERAGE_BELOW_${"%.2f".format(coverageThreshold)}"
        else -> plan.fallbackReason.name
    }

    // A rejected fill must not inherit the planner's fill crop window (that is how a fish stayed
    // truncated after the veto). On every non-fill path the crop resets to the complete
    // EXIF-oriented source, then the maximum-safe solver translates and scales the full image.
    val fillAccepted = mode == AquaGlassPhotoMode.FULL_BLEED
    val allowSafeZoom = !separatePhotoSlot || coverageCard >= coverageThreshold
    // A contour within one percent of the original boundary may already
    // be clipped. Do not trim its remaining context for a marginal zoom.
    val touchesSource = plan.orientedBoundingBox?.let {
        it.left <= sourceWidthPx * .01f || it.right >= sourceWidthPx * .99f ||
            it.top <= sourceHeightPx * .01f || it.bottom >= sourceHeightPx * .99f
    } == true
    val protectEdge = separatePhotoSlot && touchesSource && occlusionOk
    val candidate = if (allowSafeZoom && !protectEdge && !fillAccepted && hasTrustedSubject) {
        aquaGlassMaximumSafePlacement(
            sourceWidthPx, sourceHeightPx, photoInsetDp, photoInsetDp,
            mediaW, mediaH, plan.orientedBoundingBox, panelRectCardDp,
        )?.takeIf {
            // A separated panel cannot justify shrinking an already safe fit
            // solely to create the legacy two-dp margin around a border subject.
            !separatePhotoSlot || !occlusionOk || it.scale > minOf(mediaW / sourceWidthPx, mediaH / sourceHeightPx)
        }
    } else null

    val fillCrop = if (fillAccepted) plan.cropRect else null
    val cropW = fillCrop?.width?.takeIf { it > 0f } ?: sourceWidthPx.toFloat()
    val cropH = fillCrop?.height?.takeIf { it > 0f } ?: sourceHeightPx.toFloat()
    val baseScaleDpPerPx = if (fillAccepted && fillCrop != null) {
        maxOf(mediaW / cropW, mediaH / cropH)
    } else {
        candidate?.scale ?: minOf(mediaW / sourceWidthPx.toFloat(), mediaH / sourceHeightPx.toFloat())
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
        offsetXDp = candidate?.offsetX ?: 0f,
        offsetYDp = candidate?.offsetY ?: 0f,
        fitScaleFactor = 1f,
        photoInsetDp = photoInsetDp,
        density = 0f,
        panelLeftDp = panelRectCardDp.left,
        panelTopDp = panelRectCardDp.top,
        panelWidthDp = panelRectCardDp.width,
        panelHeightDp = panelRectCardDp.height,
        assetVersion = AquaGlassReference.FROZEN_PACK_SHA256,
        reason = reason + when {
            candidate != null -> "|MAX_SAFE_AREA"
            !fillAccepted && hasTrustedSubject -> "|MAX_SAFE_UNAVAILABLE_FIT"
            else -> ""
        },
    )
    return AquaGlassPhotoDecision(
        mode = mode,
        coverageCard = coverageCard,
        coverageMedia = mediaFit,
        subjectRetention = retention,
        panelOcclusion = occlusion,
        panelOcclusionAfterAvoidance = if (candidate != null) 0f else occlusion,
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

