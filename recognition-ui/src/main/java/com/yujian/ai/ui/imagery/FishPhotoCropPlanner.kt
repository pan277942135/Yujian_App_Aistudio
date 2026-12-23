package com.yujian.ai.ui.imagery

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.identify.NormalizedSourceRect
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Describes whether detector coordinates already use the displayed bitmap's axes. */
enum class FishBoxCoordinateSpace {
    DISPLAY_ORIENTED,
    RAW_EXIF_SOURCE,
}

/** EXIF orientation values in the standard 1–8 order. */
enum class PhotoExifOrientation(val value: Int) {
    NORMAL(1),
    FLIP_HORIZONTAL(2),
    ROTATE_180(3),
    FLIP_VERTICAL(4),
    TRANSPOSE(5),
    ROTATE_90(6),
    TRANSVERSE(7),
    ROTATE_270(8),
    ;

    companion object {
        fun fromValue(value: Int): PhotoExifOrientation = entries.firstOrNull { it.value == value } ?: NORMAL
    }
}

data class FishPhotoBoundingBox(
    val box: NormalizedFishBox,
    val confidence: Float,
    val coordinateSpace: FishBoxCoordinateSpace = FishBoxCoordinateSpace.DISPLAY_ORIENTED,
    val exifOrientation: PhotoExifOrientation = PhotoExifOrientation.NORMAL,
    val version: String = "detector-bbox-v1",
)

data class PhotoCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val aspectRatio: Float get() = width / height
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f

    /** Converts this pixel-space crop to the normalized source-space contract used by Result geometry. */
    fun toNormalizedSourceRect(sourceWidth: Int, sourceHeight: Int): NormalizedSourceRect? {
        if (sourceWidth <= 0 || sourceHeight <= 0) return null
        val pixelValues = listOf(left, top, right, bottom)
        if (pixelValues.any { !it.isFinite() } || left < 0f || top < 0f || right > sourceWidth || bottom > sourceHeight ||
            left >= right || top >= bottom
        ) return null
        val normalized = NormalizedSourceRect(
            left = left / sourceWidth,
            top = top / sourceHeight,
            right = right / sourceWidth,
            bottom = bottom / sourceHeight,
        )
        return normalized.takeIf {
            listOf(it.left, it.top, it.right, it.bottom).all { value -> value.isFinite() && value in 0f..1f } &&
                it.left < it.right && it.top < it.bottom
        }
    }

    fun contains(other: PhotoCropRect, tolerance: Float = 0.001f): Boolean =
        left <= other.left + tolerance && top <= other.top + tolerance &&
            right >= other.right - tolerance && bottom >= other.bottom - tolerance
}

/**
 * KF00 V2.1 three-way presentation decision.
 *
 * The product rule is no longer "push every photo towards 100% fill". A photo is only filled when
 * its [FishPhotoCropPlan.coverageSafe] clears the 80% contract; otherwise the whole fish wins and
 * the renderer keeps the full frame with a natural same-source fusion band.
 */
enum class FishPhotoDisplayMode {
    /**
     * SubjectRetention >= 0.80: a card-ratio window keeps at least four fifths of the fish body and
     * the clear photo fills the card. A small trim of a glove edge or a fin tip is inside the
     * contract; a sliced fish is not.
     */
    SUBJECT_SAFE_FILL,

    /**
     * SubjectRetention < 0.80: no card-ratio window keeps enough of the fish, so the whole frame is
     * kept and the uncovered band gets the same-source fusion treatment.
     */
    SUBJECT_SAFE_KEEP,

    /** No trusted subject geometry: keep the original photo and never invent a subject box. */
    FALLBACK_SAFE_FUSION,
}

enum class FishPhotoFallbackReason {
    NONE,
    CROPPING_DISABLED,
    MISSING_BBOX,
    LOW_CONFIDENCE,
    AMBIGUOUS_SUBJECT,
    INVALID_BBOX,
    UNREASONABLE_BBOX,
    /** KF00 V2.1: a safe window exists, but the applied threshold asked for more coverage. */
    COVERAGE_BELOW_FILL_THRESHOLD,

    /** KF00 V2.1 legacy name, no longer emitted by V2.2 (a window may now cut up to 20% of the fish). */
    @Deprecated("V2.2 routes on SUBJECT_RETENTION_BELOW_FILL_THRESHOLD")
    ASPECT_CANNOT_CONTAIN_SUBJECT,

    /**
     * KF00 V2.2: no card-ratio window can contain the whole fish, and the best window the geometry
     * allows would keep less than [FishPhotoCropPlanner.SUBJECT_RETENTION_FILL_THRESHOLD] of the
     * fish body. Keeping the whole frame is then the honest choice.
     */
    SUBJECT_RETENTION_BELOW_FILL_THRESHOLD,
}

data class FishPhotoCropPlan(
    val mode: FishPhotoDisplayMode,
    val cropRect: PhotoCropRect?,
    /** The requested safety margin level, in percentage points, when cropping succeeds. */
    val marginLevelPercent: Int?,
    val attemptedMarginLevels: List<Int>,
    val fallbackReason: FishPhotoFallbackReason,
    val orientedBoundingBox: PhotoCropRect?,
    /**
     * CoverageSafe: share of the card that the *clear* original photo can occupy while the whole
     * fish stays visible, un-stretched and un-cut. It is 1.0 whenever a subject-safe card-ratio
     * window exists, and otherwise equals the plain fit share of the untouched photo.
     */
    val coverageSafe: Float = 0f,
    /** The product threshold that was actually applied. Defaults to the frozen 0.80 contract. */
    val coverageFillThreshold: Float = FishPhotoCropPlanner.COVERAGE_FILL_THRESHOLD,
    /**
     * KF00 V2.2 SubjectRetention: the share of the trusted fish body that survives the chosen
     * window. 1.0 means the whole fish is kept; a fill is only allowed when this clears
     * [subjectRetentionThreshold]. This is the metric that actually decides fill vs keep.
     */
    val subjectRetention: Float = 0f,
    /** The subject-retention threshold that was applied. Defaults to the V2.2 0.80 contract. */
    val subjectRetentionThreshold: Float = FishPhotoCropPlanner.SUBJECT_RETENTION_FILL_THRESHOLD,
) {
    val retainsWholeBoundingBox: Boolean
        get() = cropRect != null && orientedBoundingBox != null && cropRect.contains(orientedBoundingBox)

    /** True when the plan decided that this photo deserves maximum clear-photo fill. */
    val fillsCard: Boolean get() = mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL

    /** True when the plan deliberately stopped chasing fill to protect the whole fish. */
    val keepsWholeFrame: Boolean get() = mode == FishPhotoDisplayMode.SUBJECT_SAFE_KEEP
}

/**
 * Pure, display-only crop geometry. It never changes the bitmap used by the detector/classifier.
 * The 0.65 threshold belongs only to presentation safety, not to recognition quality gates.
 */
object FishPhotoCropPlanner {
    /** Home only. A cover transform clips exactly one axis. Find the shortest
     * interval containing four fifths of the projected silhouette, then choose
     * the most complete framing at the maximum usable zoom. */
    fun homeWindow(width: Int, height: Int, aspect: Float, box: PhotoCropRect,
                   projection: IntArray? = null): Pair<PhotoCropRect, Float> {
        val horizontal = width > height * aspect
        val n = if (horizontal) width else height
        val cover = (if (horizontal) height * aspect else width / aspect).coerceAtMost(n.toFloat())
        val lo = if (horizontal) box.left else box.top
        val hi = if (horizontal) box.right else box.bottom
        val anchor = ((lo + hi) / 2f + if (horizontal) 0f else -.12f * cover)
        val weights = projection?.takeIf { it.size == n && it.all { v -> v >= 0 } && it.any { v -> v > 0 } }
        val start: Float
        val span: Float
        val retention: Float
        if (weights == null) {
            span = maxOf(cover, (hi - lo) * .8f)
            start = (anchor - span / 2).coerceIn(minOf(lo, hi - span), maxOf(lo, hi - span))
                .coerceIn(0f, n - span)
            retention = minOf(1f, span / (hi - lo))
        } else {
            val sum = LongArray(n + 1)
            for (i in weights.indices) sum[i + 1] = sum[i] + weights[i]
            var left = 0
            var shortest = n
            for (right in 1..n) {
                while ((sum[right] - sum[left]) * 5 >= sum[n] * 4) {
                    shortest = minOf(shortest, right - left++)
                }
            }
            span = maxOf(cover, shortest.toFloat())
            val size = span.toInt()
            var best = 0
            for (i in 1..n - size) {
                val gain = sum[i + size] - sum[i] - (sum[best + size] - sum[best])
                if (gain > 0 || (gain == 0L &&
                    kotlin.math.abs(i + span / 2 - anchor) < kotlin.math.abs(best + span / 2 - anchor))) best = i
            }
            start = best.toFloat().coerceAtMost(n - span)
            retention = (sum[best + size] - sum[best]).toFloat() / sum[n]
        }
        val rect = if (horizontal) PhotoCropRect(start, 0f, start + span, height.toFloat())
            else PhotoCropRect(0f, start, width.toFloat(), start + span)
        return rect to retention
    }

    const val DISPLAY_CROP_CONFIDENCE_THRESHOLD = 0.65f

    /**
     * KF00 V2.1 product threshold.
     *
     * A photo whose CoverageSafe clears this value is filled to the card edge; a photo at or below
     * it keeps the whole frame. 0.80 is a product decision, not a physical constant: it may be
     * revisited later, but this round must run with 0.80 unless a caller overrides it explicitly.
     */
    const val COVERAGE_FILL_THRESHOLD = 0.80f

    /**
     * KF00 V2.2 product threshold, second and deciding gate.
     *
     * V2.1 required a window that contained the detector box *plus* a 4%-12% safety margin, which
     * is unreachable for hand-held whole-fish shots (the fish already fills the frame). V2.2 keeps
     * the same 0.80 number but applies it to the fish body itself: a fill is allowed as long as the
     * card-ratio window still contains at least 80% of the fish. Losing up to a fifth of the body
     * - in practice a glove or a tail-fin tip - is accepted; slicing the fish in half is not.
     */
    const val SUBJECT_RETENTION_FILL_THRESHOLD = 0.80f
    const val ALGORITHM_VERSION = "fish-photo-bbox-safe-crop-v2"
    const val BBOX_COORDINATE_VERSION = "normalized-display-or-exif-v1"

    private const val INITIAL_HORIZONTAL_MARGIN_RATIO = 0.10f
    private const val INITIAL_VERTICAL_MARGIN_RATIO = 0.12f
    private const val MIN_INITIAL_MARGIN_PX = 4f
    private const val MIN_NON_ZERO_MARGIN_PX = 1f
    private const val MIN_BOX_SIDE_PX = 2f
    private const val MIN_BOX_AREA_RATIO = 0.00001f
    private const val MAX_BOX_AREA_RATIO = 0.98f
    private const val MAX_BOX_ASPECT_RATIO = 50f
    private const val RETENTION_EPSILON = 1e-4f
    private val marginLevels = listOf(12, 8, 4, 0)

    fun mapBoxToDisplayedCoordinates(
        box: NormalizedFishBox,
        orientation: PhotoExifOrientation,
    ): NormalizedFishBox {
        if (orientation == PhotoExifOrientation.NORMAL) return box
        val corners = listOf(
            box.x1 to box.y1,
            box.x2 to box.y1,
            box.x1 to box.y2,
            box.x2 to box.y2,
        ).map { (x, y) -> mapPoint(x, y, orientation) }
        return NormalizedFishBox(
            x1 = corners.minOf { it.first },
            y1 = corners.minOf { it.second },
            x2 = corners.maxOf { it.first },
            y2 = corners.maxOf { it.second },
        )
    }

    fun plan(
        sourceWidthPx: Int,
        sourceHeightPx: Int,
        targetAspectRatio: Float,
        boundingBox: FishPhotoBoundingBox? = null,
        primaryAmbiguous: Boolean = false,
        allowSubjectCrop: Boolean = true,
        displayConfidenceThreshold: Float = DISPLAY_CROP_CONFIDENCE_THRESHOLD,
        coverageFillThreshold: Float = COVERAGE_FILL_THRESHOLD,
        subjectRetentionThreshold: Float = SUBJECT_RETENTION_FILL_THRESHOLD,
    ): FishPhotoCropPlan {
        require(sourceWidthPx > 0 && sourceHeightPx > 0)
        require(targetAspectRatio.isFinite() && targetAspectRatio > 0f)
        require(displayConfidenceThreshold.isFinite() && displayConfidenceThreshold in 0f..1f)
        require(coverageFillThreshold.isFinite() && coverageFillThreshold in 0f..1f)
        require(subjectRetentionThreshold.isFinite() && subjectRetentionThreshold in 0f..1f)

        val fitCoverage = fitCoverage(sourceWidthPx, sourceHeightPx, targetAspectRatio)
        if (!allowSubjectCrop) {
            return fallback(FishPhotoFallbackReason.CROPPING_DISABLED, null, fitCoverage, coverageFillThreshold, subjectRetentionThreshold)
        }
        if (boundingBox == null) {
            return fallback(FishPhotoFallbackReason.MISSING_BBOX, null, fitCoverage, coverageFillThreshold, subjectRetentionThreshold)
        }
        if (primaryAmbiguous) {
            return fallback(FishPhotoFallbackReason.AMBIGUOUS_SUBJECT, null, fitCoverage, coverageFillThreshold, subjectRetentionThreshold)
        }
        if (!boundingBox.confidence.isFinite() || boundingBox.confidence !in 0f..1f ||
            boundingBox.confidence < displayConfidenceThreshold
        ) {
            return fallback(FishPhotoFallbackReason.LOW_CONFIDENCE, null, fitCoverage, coverageFillThreshold, subjectRetentionThreshold)
        }

        val raw = boundingBox.box
        if (!raw.x1.isFinite() || !raw.y1.isFinite() || !raw.x2.isFinite() || !raw.y2.isFinite() ||
            raw.x1 < 0f || raw.y1 < 0f || raw.x2 > 1f || raw.y2 > 1f || raw.x1 >= raw.x2 || raw.y1 >= raw.y2
        ) return fallback(FishPhotoFallbackReason.INVALID_BBOX, null, fitCoverage, coverageFillThreshold, subjectRetentionThreshold)

        val displayedBox = when (boundingBox.coordinateSpace) {
            FishBoxCoordinateSpace.DISPLAY_ORIENTED -> raw
            FishBoxCoordinateSpace.RAW_EXIF_SOURCE -> mapBoxToDisplayedCoordinates(raw, boundingBox.exifOrientation)
        }
        val bbox = PhotoCropRect(
            left = displayedBox.x1 * sourceWidthPx,
            top = displayedBox.y1 * sourceHeightPx,
            right = displayedBox.x2 * sourceWidthPx,
            bottom = displayedBox.y2 * sourceHeightPx,
        )
        val bboxWidthRatio = bbox.width / sourceWidthPx
        val bboxHeightRatio = bbox.height / sourceHeightPx
        val boxAspect = bbox.width / bbox.height
        val areaRatio = bboxWidthRatio * bboxHeightRatio
        if (bbox.width < MIN_BOX_SIDE_PX || bbox.height < MIN_BOX_SIDE_PX ||
            areaRatio < MIN_BOX_AREA_RATIO || areaRatio > MAX_BOX_AREA_RATIO ||
            boxAspect > MAX_BOX_ASPECT_RATIO || boxAspect < 1f / MAX_BOX_ASPECT_RATIO
        ) return fallback(FishPhotoFallbackReason.UNREASONABLE_BBOX, bbox, fitCoverage, coverageFillThreshold, subjectRetentionThreshold)

        val attempted = mutableListOf<Int>()

        for (level in marginLevels) {
            attempted += level
            val marginX = marginForLevel(bbox.width, INITIAL_HORIZONTAL_MARGIN_RATIO, level)
            val marginY = marginForLevel(bbox.height, INITIAL_VERTICAL_MARGIN_RATIO, level)
            val (safeLeft, safeRight) = expandAxisWithOppositeSideTransfer(
                min = bbox.left,
                max = bbox.right,
                bound = sourceWidthPx.toFloat(),
                margin = marginX,
            )
            val (safeTop, safeBottom) = expandAxisWithOppositeSideTransfer(
                min = bbox.top,
                max = bbox.bottom,
                bound = sourceHeightPx.toFloat(),
                margin = marginY,
            )

            val safeWidth = safeRight - safeLeft
            val safeHeight = safeBottom - safeTop
            val cropWidth = max(safeWidth, targetAspectRatio * safeHeight)
            val cropHeight = cropWidth / targetAspectRatio
            if (cropWidth > sourceWidthPx + 0.001f || cropHeight > sourceHeightPx + 0.001f) continue

            val proposedLeft = (safeLeft + safeRight - cropWidth) / 2f
            val proposedTop = (safeTop + safeBottom - cropHeight) / 2f
            val maxCropLeft = max(0f, sourceWidthPx - cropWidth)
            val maxCropTop = max(0f, sourceHeightPx - cropHeight)
            val cropLeft = proposedLeft.coerceIn(0f, maxCropLeft)
            val cropTop = proposedTop.coerceIn(0f, maxCropTop)
            val crop = PhotoCropRect(cropLeft, cropTop, cropLeft + cropWidth, cropTop + cropHeight)
            val safeRect = PhotoCropRect(safeLeft, safeTop, safeRight, safeBottom)
            if (!crop.contains(bbox) || !crop.contains(safeRect)) continue

            // A subject-safe card-ratio window exists, so the clear photo would cover the whole
            // card. Only hand that window to the renderer when the applied threshold accepts it.
            val coverage = 1f
            if (coverage <= coverageFillThreshold) {
                return FishPhotoCropPlan(
                    mode = FishPhotoDisplayMode.SUBJECT_SAFE_KEEP,
                    cropRect = null,
                    marginLevelPercent = null,
                    attemptedMarginLevels = attempted.toList(),
                    fallbackReason = FishPhotoFallbackReason.COVERAGE_BELOW_FILL_THRESHOLD,
                    orientedBoundingBox = bbox,
                    coverageSafe = coverage,
                    coverageFillThreshold = coverageFillThreshold,
                    subjectRetention = 1f,
                    subjectRetentionThreshold = subjectRetentionThreshold,
                )
            }
            return FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.SUBJECT_SAFE_FILL,
                cropRect = crop,
                marginLevelPercent = level,
                attemptedMarginLevels = attempted.toList(),
                fallbackReason = FishPhotoFallbackReason.NONE,
                orientedBoundingBox = bbox,
                coverageSafe = coverage,
                coverageFillThreshold = coverageFillThreshold,
                subjectRetention = 1f,
                subjectRetentionThreshold = subjectRetentionThreshold,
            )
        }

        // KF00 V2.2: no margin level can contain the whole fish together with its safety padding.
        // Rather than giving up, take the largest card-ratio window the geometry allows, slid
        // towards the fish, and let the retention contract decide: as long as the window keeps at
        // least SUBJECT_RETENTION_FILL_THRESHOLD of the fish body, the card is filled. This is what
        // turns a hand-held 3:4 shot - nose to tail already touching the frame edges - into a full
        // bleed photo while sacrificing only a glove edge or a fin tip.
        val window = largestCardRatioWindow(sourceWidthPx, sourceHeightPx, targetAspectRatio, bbox)
        val retention = subjectRetention(window, bbox)
        if (retention + RETENTION_EPSILON >= subjectRetentionThreshold) {
            return FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.SUBJECT_SAFE_FILL,
                cropRect = window,
                marginLevelPercent = null,
                attemptedMarginLevels = attempted.toList(),
                fallbackReason = FishPhotoFallbackReason.NONE,
                orientedBoundingBox = bbox,
                coverageSafe = 1f,
                coverageFillThreshold = coverageFillThreshold,
                subjectRetention = retention,
                subjectRetentionThreshold = subjectRetentionThreshold,
            )
        }
        // Even the best window would swallow more than a fifth of the fish, so the whole frame
        // stays and the uncovered band keeps the same-source fusion treatment.
        return FishPhotoCropPlan(
            mode = FishPhotoDisplayMode.SUBJECT_SAFE_KEEP,
            cropRect = null,
            marginLevelPercent = null,
            attemptedMarginLevels = attempted.toList(),
            fallbackReason = FishPhotoFallbackReason.SUBJECT_RETENTION_BELOW_FILL_THRESHOLD,
            orientedBoundingBox = bbox,
            coverageSafe = fitCoverage,
            coverageFillThreshold = coverageFillThreshold,
            subjectRetention = retention,
            subjectRetentionThreshold = subjectRetentionThreshold,
        )
    }

    /**
     * The largest card-ratio window that fits inside the source, positioned to keep as much of the
     * subject as possible. It never stretches and never mirrors: it only chooses where to cut.
     */
    internal fun largestCardRatioWindow(
        sourceWidthPx: Int,
        sourceHeightPx: Int,
        targetAspectRatio: Float,
        bbox: PhotoCropRect,
    ): PhotoCropRect {
        val width = sourceWidthPx.toFloat()
        val height = sourceHeightPx.toFloat()
        return if (width / height >= targetAspectRatio) {
            val windowWidth = targetAspectRatio * height
            val left = (bbox.centerX - windowWidth / 2f).coerceIn(0f, max(0f, width - windowWidth))
            PhotoCropRect(left, 0f, left + windowWidth, height)
        } else {
            val windowHeight = width / targetAspectRatio
            val top = (bbox.centerY - windowHeight / 2f).coerceIn(0f, max(0f, height - windowHeight))
            PhotoCropRect(0f, top, width, top + windowHeight)
        }
    }

    /** Share of the trusted fish body that survives [window]. 0 means the window misses the fish. */
    fun subjectRetention(window: PhotoCropRect, bbox: PhotoCropRect): Float {
        val area = bbox.width * bbox.height
        if (area <= 0f) return 0f
        val overlapWidth = min(window.right, bbox.right) - max(window.left, bbox.left)
        val overlapHeight = min(window.bottom, bbox.bottom) - max(window.top, bbox.top)
        if (overlapWidth <= 0f || overlapHeight <= 0f) return 0f
        return ((overlapWidth * overlapHeight) / area).coerceIn(0f, 1f)
    }

    fun pixelsFor(box: NormalizedFishBox, width: Int, height: Int): IntArray {
        require(width > 0 && height > 0)
        val left = floor(box.x1 * width).toInt().coerceIn(0, width - 1)
        val top = floor(box.y1 * height).toInt().coerceIn(0, height - 1)
        val right = ceil(box.x2 * width).toInt().coerceIn(left + 1, width)
        val bottom = ceil(box.y2 * height).toInt().coerceIn(top + 1, height)
        return intArrayOf(left, top, right, bottom)
    }

    internal fun expandAxisWithOppositeSideTransfer(
        min: Float,
        max: Float,
        bound: Float,
        margin: Float,
    ): Pair<Float, Float> {
        var low = min - margin
        var high = max + margin
        if (low < 0f) {
            high += -low
            low = 0f
        }
        if (high > bound) {
            low -= high - bound
            high = bound
        }
        low = low.coerceAtLeast(0f)
        high = high.coerceAtMost(bound)
        return low to high
    }

    private fun marginForLevel(bboxSidePx: Float, initialRatio: Float, level: Int): Float = when (level) {
        0 -> 0f
        12 -> max(MIN_INITIAL_MARGIN_PX, bboxSidePx * initialRatio)
        else -> max(MIN_NON_ZERO_MARGIN_PX, bboxSidePx * level / 100f)
    }

    private fun mapPoint(x: Float, y: Float, orientation: PhotoExifOrientation): Pair<Float, Float> = when (orientation) {
        PhotoExifOrientation.NORMAL -> x to y
        PhotoExifOrientation.FLIP_HORIZONTAL -> (1f - x) to y
        PhotoExifOrientation.ROTATE_180 -> (1f - x) to (1f - y)
        PhotoExifOrientation.FLIP_VERTICAL -> x to (1f - y)
        PhotoExifOrientation.TRANSPOSE -> y to x
        PhotoExifOrientation.ROTATE_90 -> (1f - y) to x
        PhotoExifOrientation.TRANSVERSE -> (1f - y) to (1f - x)
        PhotoExifOrientation.ROTATE_270 -> y to (1f - x)
    }

    /**
     * Clear-photo share of the card for an untouched, un-cropped photo of the given aspect.
     * Independent of the subject box: it is the "cover by fitting, not by cutting" baseline.
     */
    fun fitCoverage(sourceWidthPx: Int, sourceHeightPx: Int, targetAspectRatio: Float): Float {
        if (sourceWidthPx <= 0 || sourceHeightPx <= 0) return 0f
        if (!targetAspectRatio.isFinite() || targetAspectRatio <= 0f) return 0f
        val photoAspect = sourceWidthPx.toFloat() / sourceHeightPx
        val ratio = photoAspect / targetAspectRatio
        return minOf(ratio, 1f / ratio).coerceIn(0f, 1f)
    }

    private fun fallback(
        reason: FishPhotoFallbackReason,
        bbox: PhotoCropRect? = null,
        coverageSafe: Float = 0f,
        coverageFillThreshold: Float = COVERAGE_FILL_THRESHOLD,
        subjectRetentionThreshold: Float = SUBJECT_RETENTION_FILL_THRESHOLD,
    ) = FishPhotoCropPlan(
        mode = FishPhotoDisplayMode.FALLBACK_SAFE_FUSION,
        cropRect = null,
        marginLevelPercent = null,
        attemptedMarginLevels = emptyList(),
        fallbackReason = reason,
        orientedBoundingBox = bbox,
        coverageSafe = coverageSafe,
        coverageFillThreshold = coverageFillThreshold,
        subjectRetentionThreshold = subjectRetentionThreshold,
    )
}
