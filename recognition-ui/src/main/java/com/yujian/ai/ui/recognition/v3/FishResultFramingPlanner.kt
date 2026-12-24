package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ui.imagery.FishBoxCoordinateSpace
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import com.yujian.ai.ui.imagery.PhotoExifOrientation
import com.yujian.ai.ui.recognition.result.RecognitionResultVisualState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Source trust level for the protected subject envelope used in max-safe framing. */
enum class ProtectedEnvelopeSource {
    /** No subject bounds yet; protect the full photo conservatively. */
    NONE,
    /** Real persisted/live segmentation Mask or FishPath bounds (never BBox-as-contour). */
    REAL_MASK,
    /** Trusted detector bounding box (confidence >= 0.65, non-ambiguous). */
    TRUSTED_BBOX,
    /** Missing, low-confidence, ambiguous, or invalid geometry; protect full photo. */
    UNCERTAIN,
}

enum class MaxSafeFramingMode {
    /** Baseline Hero height allows a safe in-bounds cover crop (100% clear width fill). */
    FULL_WIDTH_SAFE_CROP,
    /** Hero height was dynamically adjusted within screen bounds to achieve 100% clear width fill. */
    SAFE_HEIGHT_EXPANDED_FULL_WIDTH,
    /** Even at safe Hero height limits, extreme aspect ratio requires minimal same-source fusion. */
    SAFE_HEIGHT_WITH_FUSION,
}

data class MaxSafeFramingRequest(
    val photoWidthPx: Int,
    val photoHeightPx: Int,
    val viewportWidthPx: Float,
    val viewportHeightPx: Float,
    val safeTopPx: Float = 0f,
    val safeBottomPx: Float = 0f,
    /** Normalized [0..1] protected bounds in displayed upright photo space (or raw EXIF if specified). */
    val protectedBoundsNorm: Rect? = null,
    val protectedSource: ProtectedEnvelopeSource = ProtectedEnvelopeSource.NONE,
    val exifOrientation: PhotoExifOrientation = PhotoExifOrientation.NORMAL,
    val boundsInRawExifSpace: Boolean = false,
    val minVisibleBelowHeroPx: Float? = null,
)

data class MaxSafeFramingResult(
    val mode: MaxSafeFramingMode,
    val heroWidthPx: Float,
    val heroHeightPx: Float,
    val heroAspect: Float,
    /** Non-null when photo safely fills the entire Hero width/height without clipping the subject. */
    val cropRectPx: Rect?,
    /** Destination rect of the full upright photo inside Hero local coordinates [0..W, 0..H]. */
    val imageDrawRectInHeroPx: Rect,
    val clearWidthFraction: Float,
    val fusionPaddingLeftPx: Float,
    val fusionPaddingRightPx: Float,
    val subjectPreserved: Boolean,
    val protectedEnvelopePx: Rect,
    val reason: String,
)

/**
 * Result hero card & title geometry in viewport pixels.
 */
data class FishResultHeroPlacement(
    val heroRectPx: Rect,
    val titleCenterPx: Offset,
    val titleWidthPx: Float,
    val heroAspect: Float,
)

/**
 * Subject-safe framing decision shared across Reveal K11 handoff and Result Face A.
 * When [sharedCropRect] is non-null, K11 and Result Face A both crop strictly to that rect
 * (never a blind center crop). When null, full-frame FIT + same-source backdrop fusion is kept
 * so edge-touching / vertical / full-frame fish never have head or tail sliced off.
 */
data class FishResultFramingDecision(
    val mode: FishPhotoDisplayMode,
    val sharedCropRect: Rect?,
    val heroAspect: Float,
)

object FishResultFramingPlanner {
    private const val REF_WIDTH_DP = 420f
    private const val REF_HEIGHT_DP = 935f
    private const val MIN_HERO_ROWS = 260f
    private const val MAX_HERO_ROWS_DEFAULT = 580f
    private const val MAX_VIEWPORT_HEIGHT_FRACTION = 0.72f
    private const val MIN_VISIBLE_BELOW_HERO_ROWS = 152f
    private const val MASK_PADDING_RATIO = 0.025f
    private const val BBOX_PADDING_RATIO = 0.04f
    private const val PORTRAIT_BREATHING_ROWS = 14f
    private const val EPSILON = 0.5f

    /**
     * Baseline Hero height in 420-wide logical rows for an EXIF-upright aspect ratio.
     * Adapts smoothly across landscape (260), square (420), and portrait (up to 580) so
     * tall fish are no longer crushed inside a near-square 390..420 window.
     */
    fun photoHeight(heightOverWidth: Float): Int {
        val safeHow = heightOverWidth.takeIf { it.isFinite() && it > 0.05f } ?: 1f
        return (REF_WIDTH_DP * safeHow).coerceIn(MIN_HERO_ROWS, MAX_HERO_ROWS_DEFAULT).roundToInt()
    }

    /**
     * Extracts normalized [0..1] real-mask subject bounds from a persisted/live [RealmSpec].
     * Never uses detector BBox; returns null if geometry is invalid.
     */
    fun normalizedMaskBounds(spec: RealmSpec?): Rect? {
        if (spec == null) return null
        val p = spec.photo
        val b = spec.bounds
        if (!p.isFinite || !b.isFinite || p.width <= 0.5f || p.height <= 0.5f) return null
        val left = ((b.left - p.left) / p.width).coerceIn(0f, 1f)
        val top = ((b.top - p.top) / p.height).coerceIn(0f, 1f)
        val right = ((b.right - p.left) / p.width).coerceIn(0f, 1f)
        val bottom = ((b.bottom - p.top) / p.height).coerceIn(0f, 1f)
        return if (right - left > 0.005f && bottom - top > 0.005f) {
            Rect(left, top, right, bottom)
        } else null
    }

    /**
     * Unified max-safe framing solver shared across Result A, Detail A, Reveal K11, and tests.
     *
     * Priority:
     * 1. Fill 100% clear width with a safe cover crop protecting the entire subject envelope.
     * 2. If baseline Hero height cannot safely fill, dynamically expand/fit Hero height within
     *    viewport safe bounds so the clear photo fills 100% width with zero clipping.
     * 3. Only for extreme aspect ratios (or short screens) where safe height still cannot fill,
     *    keep the maximum safe clear scale and rely on minimal same-source backdrop fusion.
     */
    fun solveMaxSafe(request: MaxSafeFramingRequest): MaxSafeFramingResult {
        val rawW = request.photoWidthPx.coerceAtLeast(1)
        val rawH = request.photoHeightPx.coerceAtLeast(1)
        val swapsAxes = request.boundsInRawExifSpace && (
            request.exifOrientation == PhotoExifOrientation.TRANSPOSE ||
                request.exifOrientation == PhotoExifOrientation.ROTATE_90 ||
                request.exifOrientation == PhotoExifOrientation.TRANSVERSE ||
                request.exifOrientation == PhotoExifOrientation.ROTATE_270
            )
        val pw = (if (swapsAxes) rawH else rawW).toFloat()
        val ph = (if (swapsAxes) rawW else rawH).toFloat()
        val how = ph / pw

        val vw = request.viewportWidthPx.coerceAtLeast(1f)
        val vh = request.viewportHeightPx.coerceAtLeast(1f)
        val u = vw / REF_WIDTH_DP
        val minUnit = min(vw / REF_WIDTH_DP, vh / REF_HEIGHT_DP)
        val reservedBelow = request.minVisibleBelowHeroPx ?: (MIN_VISIBLE_BELOW_HERO_ROWS * minUnit)
        val minHeroH = min(MIN_HERO_ROWS * u, vh * 0.50f).coerceAtLeast(1f)
        val maxHeroH = min(
            vh * MAX_VIEWPORT_HEIGHT_FRACTION,
            (vh - request.safeBottomPx.coerceAtLeast(0f) - reservedBelow).coerceAtLeast(minHeroH),
        ).coerceAtLeast(minHeroH)
        val baseH = (photoHeight(how) * u).coerceIn(minHeroH, maxHeroH)
        val fullHeightAtWidth = vw * how

        val envPx = resolveProtectedEnvelopePx(
            photoWidth = pw,
            photoHeight = ph,
            boundsNorm = request.protectedBoundsNorm,
            source = request.protectedSource,
            exifOrientation = request.exifOrientation,
            boundsInRawExifSpace = request.boundsInRawExifSpace,
        )

        fun tryCoverCrop(heroH: Float): Rect? {
            if (heroH <= 0.5f) return null
            val kCover = max(vw / pw, heroH / ph)
            val cropW = vw / kCover
            val cropH = heroH / kCover
            if (cropW + EPSILON < envPx.width || cropH + EPSILON < envPx.height) return null
            val clampedCropW = cropW.coerceAtMost(pw)
            val clampedCropH = cropH.coerceAtMost(ph)
            val left = (envPx.center.x - clampedCropW * 0.5f).coerceIn(0f, (pw - clampedCropW).coerceAtLeast(0f))
            val top = (envPx.center.y - clampedCropH * 0.5f).coerceIn(0f, (ph - clampedCropH).coerceAtLeast(0f))
            return Rect(left, top, left + clampedCropW, top + clampedCropH)
        }

        fun imageRectForCrop(heroH: Float, crop: Rect): Rect {
            val scale = vw / crop.width.coerceAtLeast(1e-3f)
            return Rect(
                left = -crop.left * scale,
                top = -crop.top * scale,
                right = (pw - crop.left) * scale,
                bottom = (ph - crop.top) * scale,
            )
        }

        fun containsEnvelope(crop: Rect): Boolean =
            crop.left <= envPx.left + EPSILON &&
                crop.top <= envPx.top + EPSILON &&
                crop.right >= envPx.right - EPSILON &&
                crop.bottom >= envPx.bottom - EPSILON

        // Step 1: Try safe full-width cover at baseline Hero height.
        val baseCrop = tryCoverCrop(baseH)
        if (baseCrop != null && containsEnvelope(baseCrop)) {
            return MaxSafeFramingResult(
                mode = MaxSafeFramingMode.FULL_WIDTH_SAFE_CROP,
                heroWidthPx = vw,
                heroHeightPx = baseH,
                heroAspect = vw / baseH,
                cropRectPx = baseCrop,
                imageDrawRectInHeroPx = imageRectForCrop(baseH, baseCrop),
                clearWidthFraction = 1f,
                fusionPaddingLeftPx = 0f,
                fusionPaddingRightPx = 0f,
                subjectPreserved = true,
                protectedEnvelopePx = envPx,
                reason = "base_height_full_width_cover",
            )
        }

        // Step 2: Dynamically expand (portrait) or lower (landscape) Hero height within safe bounds.
        val targetIsPortraitOverflow = envPx.height / pw > baseH / vw
        if (targetIsPortraitOverflow) {
            val minNeededH = (vw * (envPx.height / pw)).coerceAtMost(fullHeightAtWidth)
            if (minNeededH <= maxHeroH + EPSILON) {
                val expandedH = (minNeededH + PORTRAIT_BREATHING_ROWS * u)
                    .coerceAtMost(fullHeightAtWidth)
                    .coerceIn(baseH, maxHeroH)
                val expandedCrop = tryCoverCrop(expandedH)
                if (expandedCrop != null && containsEnvelope(expandedCrop)) {
                    return MaxSafeFramingResult(
                        mode = MaxSafeFramingMode.SAFE_HEIGHT_EXPANDED_FULL_WIDTH,
                        heroWidthPx = vw,
                        heroHeightPx = expandedH,
                        heroAspect = vw / expandedH,
                        cropRectPx = expandedCrop,
                        imageDrawRectInHeroPx = imageRectForCrop(expandedH, expandedCrop),
                        clearWidthFraction = 1f,
                        fusionPaddingLeftPx = 0f,
                        fusionPaddingRightPx = 0f,
                        subjectPreserved = true,
                        protectedEnvelopePx = envPx,
                        reason = "expanded_height_full_width_cover",
                    )
                }
            }
        } else {
            val maxSafeLandscapeH = (vw * (ph / envPx.width.coerceAtLeast(1e-3f)))
                .coerceAtLeast(fullHeightAtWidth)
            if (maxSafeLandscapeH >= minHeroH - EPSILON) {
                val fittedH = maxSafeLandscapeH.coerceIn(minHeroH, maxHeroH)
                val fittedCrop = tryCoverCrop(fittedH)
                if (fittedCrop != null && containsEnvelope(fittedCrop)) {
                    return MaxSafeFramingResult(
                        mode = MaxSafeFramingMode.SAFE_HEIGHT_EXPANDED_FULL_WIDTH,
                        heroWidthPx = vw,
                        heroHeightPx = fittedH,
                        heroAspect = vw / fittedH,
                        cropRectPx = fittedCrop,
                        imageDrawRectInHeroPx = imageRectForCrop(fittedH, fittedCrop),
                        clearWidthFraction = 1f,
                        fusionPaddingLeftPx = 0f,
                        fusionPaddingRightPx = 0f,
                        subjectPreserved = true,
                        protectedEnvelopePx = envPx,
                        reason = "fitted_landscape_height_full_width_cover",
                    )
                }
            }
        }

        // Step 3: Extreme aspect ratio fallback — maximize clear width while keeping subject 100% intact.
        val fallbackH = if (how >= baseH / vw) {
            min(maxHeroH, fullHeightAtWidth).coerceIn(minHeroH, maxHeroH)
        } else {
            max(minHeroH, fullHeightAtWidth).coerceIn(minHeroH, maxHeroH)
        }
        val kCover = max(vw / pw, fallbackH / ph)
        val kSafe = minOf(
            kCover,
            vw / envPx.width.coerceAtLeast(1e-3f),
            fallbackH / envPx.height.coerceAtLeast(1e-3f),
        )
        val drawW = pw * kSafe
        val drawH = ph * kSafe
        val drawLeft = axisOrigin(
            viewportSize = vw,
            drawnSize = drawW,
            envStart = envPx.left * kSafe,
            envEnd = envPx.right * kSafe,
        )
        val drawTop = axisOrigin(
            viewportSize = fallbackH,
            drawnSize = drawH,
            envStart = envPx.top * kSafe,
            envEnd = envPx.bottom * kSafe,
        )
        val drawRect = Rect(drawLeft, drawTop, drawLeft + drawW, drawTop + drawH)
        val visibleLeft = max(0f, drawRect.left)
        val visibleRight = min(vw, drawRect.right)
        val clearFrac = ((visibleRight - visibleLeft) / vw).coerceIn(0f, 1f)
        val padLeft = max(0f, drawRect.left)
        val padRight = max(0f, vw - drawRect.right)
        val envScreenLeft = drawLeft + envPx.left * kSafe
        val envScreenTop = drawTop + envPx.top * kSafe
        val envScreenRight = drawLeft + envPx.right * kSafe
        val envScreenBottom = drawTop + envPx.bottom * kSafe
        val preserved = envScreenLeft >= -EPSILON &&
            envScreenTop >= -EPSILON &&
            envScreenRight <= vw + EPSILON &&
            envScreenBottom <= fallbackH + EPSILON
        return MaxSafeFramingResult(
            mode = MaxSafeFramingMode.SAFE_HEIGHT_WITH_FUSION,
            heroWidthPx = vw,
            heroHeightPx = fallbackH,
            heroAspect = vw / fallbackH,
            cropRectPx = null,
            imageDrawRectInHeroPx = drawRect,
            clearWidthFraction = clearFrac,
            fusionPaddingLeftPx = padLeft,
            fusionPaddingRightPx = padRight,
            subjectPreserved = preserved,
            protectedEnvelopePx = envPx,
            reason = "extreme_aspect_max_safe_with_fusion",
        )
    }

    private fun resolveProtectedEnvelopePx(
        photoWidth: Float,
        photoHeight: Float,
        boundsNorm: Rect?,
        source: ProtectedEnvelopeSource,
        exifOrientation: PhotoExifOrientation,
        boundsInRawExifSpace: Boolean,
    ): Rect {
        val full = Rect(0f, 0f, photoWidth, photoHeight)
        if (boundsNorm == null || source == ProtectedEnvelopeSource.NONE || source == ProtectedEnvelopeSource.UNCERTAIN) {
            return full
        }
        val raw = listOf(boundsNorm.left, boundsNorm.top, boundsNorm.right, boundsNorm.bottom)
        if (raw.any { !it.isFinite() } ||
            boundsNorm.left < 0f || boundsNorm.top < 0f ||
            boundsNorm.right > 1f || boundsNorm.bottom > 1f ||
            boundsNorm.width <= 0.005f || boundsNorm.height <= 0.005f
        ) {
            return full
        }
        val oriented = if (boundsInRawExifSpace && exifOrientation != PhotoExifOrientation.NORMAL) {
            val mapped = FishPhotoCropPlanner.mapBoxToDisplayedCoordinates(
                com.yujian.ai.ai.NormalizedFishBox(boundsNorm.left, boundsNorm.top, boundsNorm.right, boundsNorm.bottom),
                exifOrientation,
            )
            Rect(mapped.x1, mapped.y1, mapped.x2, mapped.y2)
        } else {
            boundsNorm
        }
        val padRatio = when (source) {
            ProtectedEnvelopeSource.REAL_MASK -> MASK_PADDING_RATIO
            ProtectedEnvelopeSource.TRUSTED_BBOX -> BBOX_PADDING_RATIO
            else -> return full
        }
        val padX = photoWidth * padRatio
        val padY = photoHeight * padRatio
        return Rect(
            left = (oriented.left * photoWidth - padX).coerceIn(0f, photoWidth),
            top = (oriented.top * photoHeight - padY).coerceIn(0f, photoHeight),
            right = (oriented.right * photoWidth + padX).coerceIn(0f, photoWidth),
            bottom = (oriented.bottom * photoHeight + padY).coerceIn(0f, photoHeight),
        ).takeIf { it.width > 1f && it.height > 1f } ?: full
    }

    private fun axisOrigin(viewportSize: Float, drawnSize: Float, envStart: Float, envEnd: Float): Float {
        if (drawnSize <= viewportSize) return (viewportSize - drawnSize) * 0.5f
        val low = max(viewportSize - drawnSize, -envStart)
        val high = min(0f, viewportSize - envEnd)
        val preferred = viewportSize * 0.5f - (envStart + envEnd) * 0.5f
        return if (low <= high) preferred.coerceIn(low, high) else preferred.coerceIn(viewportSize - drawnSize, 0f)
    }

    /**
     * Resolves Result Hero height in dp identically for `ResultSurface` and `FishRecordDetailScreen`.
     */
    fun resolveHeroHeightDp(
        widthDp: Float,
        maxViewportHeightDp: Float,
        heightOverWidth: Float,
        protectedBoundsNorm: Rect? = null,
        protectedSource: ProtectedEnvelopeSource = ProtectedEnvelopeSource.NONE,
        safeBottomDp: Float = 0f,
    ): Float {
        val safeHow = heightOverWidth.takeIf { it.isFinite() && it > 0.05f } ?: 1f
        val baseW = 1000f
        val baseH = (baseW * safeHow).roundToInt().coerceAtLeast(1)
        return solveMaxSafe(
            MaxSafeFramingRequest(
                photoWidthPx = baseW.toInt(),
                photoHeightPx = baseH,
                viewportWidthPx = widthDp.coerceAtLeast(1f),
                viewportHeightPx = maxViewportHeightDp.coerceAtLeast(1f),
                safeBottomPx = safeBottomDp.coerceAtLeast(0f),
                protectedBoundsNorm = protectedBoundsNorm,
                protectedSource = protectedSource,
            ),
        ).heroHeightPx
    }

    fun resolvePlacementPx(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        density: Float,
        safeTopPx: Float = 0f,
        safeStartPx: Float = 0f,
        safeEndPx: Float = 0f,
        safeBottomPx: Float = 0f,
        state: RecognitionResultVisualState = RecognitionResultVisualState.HIGH,
        heightOverWidth: Float = 1f,
        protectedBoundsNorm: Rect? = null,
        protectedSource: ProtectedEnvelopeSource = ProtectedEnvelopeSource.NONE,
    ): FishResultHeroPlacement {
        val d = viewportWidthPx / REF_WIDTH_DP
        val heroWidth = viewportWidthPx
        val heroHeight = resolveHeroHeightDp(
            widthDp = viewportWidthPx,
            maxViewportHeightDp = viewportHeightPx,
            heightOverWidth = heightOverWidth,
            protectedBoundsNorm = protectedBoundsNorm,
            protectedSource = protectedSource,
            safeBottomDp = safeBottomPx,
        )
        val heroRect = Rect(0f, 0f, heroWidth, heroHeight)
        val titleWidth = 152 * d
        val titleCenter = Offset(106 * d, heroHeight + 30 * d)
        return FishResultHeroPlacement(
            heroRectPx = heroRect,
            titleCenterPx = titleCenter,
            titleWidthPx = titleWidth,
            heroAspect = heroWidth / heroHeight,
        )
    }

    /**
     * Plans Result Face A & K11 crop from the EXIF-upright photo size, target hero aspect,
     * and the Attempt's trusted detector bounding box (no blind center crop).
     */
    fun planSubjectSafeCrop(
        photoWidthPx: Int,
        photoHeightPx: Int,
        targetAspect: Float,
        primaryDetection: FishDetection?,
    ): FishResultFramingDecision {
        val safeW = photoWidthPx.coerceAtLeast(1)
        val safeH = photoHeightPx.coerceAtLeast(1)
        val safeAspect = targetAspect.takeIf { it.isFinite() && it > 0.1f } ?: (322f / 210f)
        val boundingBox = primaryDetection?.let { det ->
            FishPhotoBoundingBox(
                box = det.box,
                confidence = det.confidence.coerceIn(0f, 1f),
                coordinateSpace = FishBoxCoordinateSpace.DISPLAY_ORIENTED,
                version = "v24-result-handoff",
            )
        }
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = safeW,
            sourceHeightPx = safeH,
            targetAspectRatio = safeAspect,
            boundingBox = boundingBox,
        )
        val cropRect = if (plan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL && plan.cropRect != null) {
            val c = plan.cropRect
            Rect(c.left, c.top, c.right, c.bottom)
        } else {
            null
        }
        return FishResultFramingDecision(
            mode = plan.mode,
            sharedCropRect = cropRect,
            heroAspect = safeAspect,
        )
    }
}
