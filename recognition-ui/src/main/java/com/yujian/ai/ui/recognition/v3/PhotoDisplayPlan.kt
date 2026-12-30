package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.exifinterface.media.ExifInterface
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.PhotoExifOrientation
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

val LocalPhotoDisplayPlan = compositionLocalOf<PhotoDisplayPlan?> { null }

/** Stages that consume the unified full-width photo display solver. */
enum class PhotoDisplayStage {
    SCAN,
    REVEAL_K11,
    RESULT_A,
    RESULT_B,
    DETAIL_A,
    DETAIL_B,
}

enum class PhotoFramingMode {
    /** Hnatural <= Hmax: full upright photo displayed at W x Hnatural with zero cropping. */
    FULL_WIDTH_NATURAL,

    /** Hnatural > Hmax (or ultra-wide below min floor): full-width cover preserving max subject. */
    FULL_WIDTH_SUBJECT_CROP,
}

/**
 * Trusted subject geometry in EXIF-upright normalized `[0..1]` space (or raw EXIF space if flagged).
 * When [weightedRows] (vertical) / [weightedCols] (horizontal) are supplied from a real binary mask,
 * crop window placement maximizes real fish pixel retention before envelope fallback.
 */
data class ProtectedSubjectGeometry(
    val normalizedEnvelope: Rect? = null,
    val source: ProtectedEnvelopeSource = ProtectedEnvelopeSource.NONE,
    val memberBoundsNorm: List<Rect> = emptyList(),
    val anchorsNorm: List<Offset> = emptyList(),
    val weightedRows: IntArray? = null,
    val weightedCols: IntArray? = null,
    val boundsInRawExifSpace: Boolean = false,
) {
    val isTrusted: Boolean
        get() = source == ProtectedEnvelopeSource.REAL_MASK || source == ProtectedEnvelopeSource.TRUSTED_BBOX

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ProtectedSubjectGeometry) return false
        return normalizedEnvelope == other.normalizedEnvelope &&
            source == other.source &&
            memberBoundsNorm == other.memberBoundsNorm &&
            anchorsNorm == other.anchorsNorm &&
            weightedRows.contentEquals(other.weightedRows) &&
            weightedCols.contentEquals(other.weightedCols) &&
            boundsInRawExifSpace == other.boundsInRawExifSpace
    }

    override fun hashCode(): Int {
        var result = normalizedEnvelope?.hashCode() ?: 0
        result = 31 * result + source.hashCode()
        result = 31 * result + memberBoundsNorm.hashCode()
        result = 31 * result + anchorsNorm.hashCode()
        result = 31 * result + (weightedRows?.contentHashCode() ?: 0)
        result = 31 * result + (weightedCols?.contentHashCode() ?: 0)
        result = 31 * result + boundsInRawExifSpace.hashCode()
        return result
    }
}

data class PhotoDisplayRequest(
    val photoIdentity: String = "photo",
    val photoVersion: Long = 0L,
    val uprightWidthPx: Int,
    val uprightHeightPx: Int,
    val exifOrientation: Int = ExifInterface.ORIENTATION_NORMAL,
    val stage: PhotoDisplayStage,
    val availableWidthPx: Float,
    val maxAvailableHeightPx: Float,
    val minHeroHeightPx: Float = 0f,
    val protectedSubject: ProtectedSubjectGeometry = ProtectedSubjectGeometry(),
    val cornerRadiusPx: Float = 0f,
    val resultHeaderPx: Float = 0f,
)

/**
 * Single authoritative display plan shared by Reveal K11, Result A/B, Detail A/B, and Flights.
 * Never alters aspect ratio, never draws blur sidebars or cyan fill, and stabilizes height
 * deterministically from `(uprightWidthPx, uprightHeightPx, availableWidthPx, maxAvailableHeightPx)`.
 */
data class PhotoDisplayPlan(
    val photoIdentity: String,
    val photoVersion: Long,
    val stage: PhotoDisplayStage,
    val uprightWidthPx: Int,
    val uprightHeightPx: Int,
    val exifOrientation: Int,
    val protectedSubjectGeometry: ProtectedSubjectGeometry,
    val protectedSubjectEnvelopePx: Rect,
    val subjectRetention: Float,
    val viewportWidthPx: Float,
    val viewportHeightPx: Float,
    val heroRect: Rect,
    val sourceCropRect: Rect,
    val imageDrawRect: Rect,
    val sourceToDisplayScale: Float,
    val sourceToDisplayOffset: Offset,
    val framingMode: PhotoFramingMode,
    val waterSeamY: Float,
    val cornerRadiusPx: Float,
    val framingReason: String,
    val planId: String,
    val immersive: ImmersiveWindow? = null,
) {
    val heroAspect: Float
        get() = heroRect.width / heroRect.height.coerceAtLeast(1f)

    fun mapSourcePxToHero(px: Offset): Offset = px * sourceToDisplayScale + sourceToDisplayOffset

    fun mapSourceNormToHero(norm: Offset): Offset = mapSourcePxToHero(
        Offset(norm.x * uprightWidthPx, norm.y * uprightHeightPx),
    )

    fun mapSourceNormToHero(normRect: Rect): Rect = Rect(
        mapSourceNormToHero(normRect.topLeft),
        mapSourceNormToHero(normRect.bottomRight),
    )

    /**
     * Exact [RealmPlan] mapping [RealmSpec.photo] onto [imageDrawRect] inside Hero `[0..W, 0..H]`.
     * Ensures Face A, DST_OUT punch-out, cutout lift, Result/Detail A->B flip, and WaterFrame seam
     * share a single distortion-free coordinate transform.
     */
    fun toRealmPlan(spec: RealmSpec): RealmPlan {
        val scale = imageDrawRect.width / spec.photo.width.coerceAtLeast(1e-3f)
        val offset = imageDrawRect.topLeft - spec.photo.topLeft * scale
        return RealmPlan(scale = scale, offset = offset)
    }

    /** Stage-independent composition contract: exact normalized crop + hero aspect. */
    fun canonicalComposition(): PhotoCompositionSpec = PhotoCompositionSpec(
        heroAspect = heroAspect, immersive = immersive,
        cropNorm = normalizedCropRectOrNull() ?: Rect(0f, 0f, 1f, 1f),
    )

    /** Normalized `[0..1]` crop rect in EXIF-upright photo coordinates when cropped, else null. */
    fun normalizedCropRectOrNull(): Rect? {
        if (framingMode == PhotoFramingMode.FULL_WIDTH_NATURAL) return null
        val w = uprightWidthPx.toFloat().coerceAtLeast(1f)
        val h = uprightHeightPx.toFloat().coerceAtLeast(1f)
        return Rect(
            (sourceCropRect.left / w).coerceIn(0f, 1f),
            (sourceCropRect.top / h).coerceIn(0f, 1f),
            (sourceCropRect.right / w).coerceIn(0f, 1f),
            (sourceCropRect.bottom / h).coerceIn(0f, 1f),
        )
    }
}

/** Composition authority shared by Result A, K11 and Detail A (R25.2). */
data class PhotoCompositionSpec(
    val heroAspect: Float,
    val cropNorm: Rect,
    val immersive: ImmersiveWindow? = null,
) {
    val isValid: Boolean
        get() = heroAspect.isFinite() && heroAspect > 0.05f && heroAspect < 20f &&
            listOf(cropNorm.left, cropNorm.top, cropNorm.right, cropNorm.bottom).all { it.isFinite() } &&
            cropNorm.left >= 0f && cropNorm.top >= 0f && cropNorm.right <= 1f && cropNorm.bottom <= 1f &&
            cropNorm.width > 0.01f && cropNorm.height > 0.01f
}

object PhotoDisplayPlanner {
    private const val MASK_PADDING_RATIO = 0.025f
    private const val BBOX_PADDING_RATIO = 0.04f
    private const val EPS = 0.5f

    fun exifToPlannerEnum(orientation: Int): PhotoExifOrientation = when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> PhotoExifOrientation.FLIP_HORIZONTAL
        ExifInterface.ORIENTATION_ROTATE_180 -> PhotoExifOrientation.ROTATE_180
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> PhotoExifOrientation.FLIP_VERTICAL
        ExifInterface.ORIENTATION_TRANSPOSE -> PhotoExifOrientation.TRANSPOSE
        ExifInterface.ORIENTATION_ROTATE_90 -> PhotoExifOrientation.ROTATE_90
        ExifInterface.ORIENTATION_TRANSVERSE -> PhotoExifOrientation.TRANSVERSE
        ExifInterface.ORIENTATION_ROTATE_270 -> PhotoExifOrientation.ROTATE_270
        else -> PhotoExifOrientation.NORMAL
    }

    fun protectedSubjectFromSpec(
        spec: RealmSpec?,
        maskBitmap: Bitmap? = null,
    ): ProtectedSubjectGeometry {
        val env = FishResultFramingPlanner.normalizedMaskBounds(spec) ?: return ProtectedSubjectGeometry()
        val anchors = if (spec != null && spec.bounds.isFinite && spec.photo.isFinite &&
            spec.photo.width > 1f && spec.photo.height > 1f
        ) {
            val cx = ((spec.centroid.x - spec.photo.left) / spec.photo.width).coerceIn(0f, 1f)
            val cy = ((spec.centroid.y - spec.photo.top) / spec.photo.height).coerceIn(0f, 1f)
            listOf(
                Offset(env.left, cy.coerceIn(env.top, env.bottom)),
                Offset(env.right, cy.coerceIn(env.top, env.bottom)),
                Offset(cx, env.top),
                Offset(cx, env.bottom),
                Offset(cx, cy),
            )
        } else emptyList()
        val rowHistogram = maskBitmap?.let { bmp ->
            if (!bmp.isRecycled && bmp.width in 1..4096 && bmp.height in 1..4096 && spec != null) {
                computeCutoutRowHistogram(bmp, spec)
            } else null
        }
        return ProtectedSubjectGeometry(
            normalizedEnvelope = env,
            source = ProtectedEnvelopeSource.REAL_MASK,
            anchorsNorm = anchors,
            weightedRows = rowHistogram,
        )
    }

    fun protectedSubjectFromDetections(
        detections: List<FishDetection>,
        primary: FishDetection?,
    ): ProtectedSubjectGeometry {
        val trusted = detections.filter {
            it.confidence >= 0.45f && isValidNormBox(it.box)
        }
        val main = primary?.takeIf { it.confidence >= 0.45f && isValidNormBox(it.box) }
        val chosen = if (trusted.size > 1) trusted else listOfNotNull(main)
        if (chosen.isEmpty()) return ProtectedSubjectGeometry()
        var minX = 1f
        var minY = 1f
        var maxX = 0f
        var maxY = 0f
        val rects = chosen.map { det ->
            val b = det.box
            minX = min(minX, b.x1)
            minY = min(minY, b.y1)
            maxX = max(maxX, b.x2)
            maxY = max(maxY, b.y2)
            Rect(b.x1, b.y1, b.x2, b.y2)
        }
        return ProtectedSubjectGeometry(
            normalizedEnvelope = Rect(minX, minY, maxX, maxY),
            source = ProtectedEnvelopeSource.TRUSTED_BBOX,
            memberBoundsNorm = rects,
        )
    }

    fun solve(request: PhotoDisplayRequest): PhotoDisplayPlan {
        val exifEnum = exifToPlannerEnum(request.exifOrientation)
        val rawW = request.uprightWidthPx.coerceAtLeast(1)
        val rawH = request.uprightHeightPx.coerceAtLeast(1)
        val swapsRawAxes = request.protectedSubject.boundsInRawExifSpace && (
            exifEnum == PhotoExifOrientation.TRANSPOSE ||
                exifEnum == PhotoExifOrientation.ROTATE_90 ||
                exifEnum == PhotoExifOrientation.TRANSVERSE ||
                exifEnum == PhotoExifOrientation.ROTATE_270
            )
        val pw = (if (swapsRawAxes) rawH else rawW).toFloat()
        val ph = (if (swapsRawAxes) rawW else rawH).toFloat()
        val w = request.availableWidthPx.coerceAtLeast(1f)
        val hMax = request.maxAvailableHeightPx.coerceAtLeast(1f)
        val hMin = request.minHeroHeightPx.coerceIn(0f, hMax)

        val hNatural = w * (ph / pw)
        val envelope = resolveSubjectEnvelopePx(
            photoWidth = pw,
            photoHeight = ph,
            subject = request.protectedSubject,
            exifEnum = exifEnum,
        )
        val heroHeight: Float
        val sourceCrop: Rect
        val drawRect: Rect
        val mode: PhotoFramingMode
        val retention: Float
        val reason: String

        if (hNatural <= hMax + EPS && hNatural >= hMin - EPS) {
            // Exact natural aspect at full display width W -> zero cropping, zero margins, zero distortion.
            heroHeight = hNatural
            sourceCrop = Rect(0f, 0f, pw, ph)
            drawRect = Rect(0f, 0f, w, heroHeight)
            mode = PhotoFramingMode.FULL_WIDTH_NATURAL
            retention = 1f
            reason = "natural_full_width_no_crop"
        } else if (hNatural > hMax + EPS) {
            // Photo taller than budget Hmax -> full-width cover at W x Hmax with subject-maximizing vertical crop.
            heroHeight = max(hMax, hMin)
            val scale = w / pw
            val cropH = (heroHeight / scale).coerceIn(1f, ph)
            val bestTop = solveBestVerticalWindowTop(
                photoWidth = pw,
                photoHeight = ph,
                cropHeight = cropH,
                envelope = envelope,
                subject = request.protectedSubject,
                exifEnum = exifEnum,
            )
            // Shift only inside the interval retaining the entire trusted envelope.
            // Never substitute a guessed eye coordinate or trade away a weighted mask optimum.
            val cropTop = if (request.stage == PhotoDisplayStage.RESULT_A && request.resultHeaderPx > 0f &&
                request.protectedSubject.isTrusted && envelope.height <= cropH
            ) {
                val first = max(0f, envelope.bottom - cropH)
                val last = min(ph - cropH, envelope.top)
                val above = (request.resultHeaderPx / scale).coerceAtMost(cropH * .4f)
                val below = cropH * .18f
                val spare = (cropH - envelope.height).coerceAtLeast(0f)
                val fraction = min(1f, spare / (above + below))
                val low = max(first, envelope.bottom + fraction * below - cropH)
                val high = min(last, envelope.top - fraction * above)
                if (first <= last) bestTop.coerceIn(min(low, high), max(low, high)).coerceIn(first, last)
                else bestTop
            } else bestTop
            sourceCrop = Rect(0f, cropTop, pw, (cropTop + cropH).coerceAtMost(ph))
            drawRect = Rect(0f, -cropTop * scale, w, (ph - cropTop) * scale)
            mode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP
            retention = computeSubjectRetention(sourceCrop, envelope, request.protectedSubject, pw, ph, exifEnum)
            reason = when {
                request.protectedSubject.source == ProtectedEnvelopeSource.REAL_MASK &&
                    request.protectedSubject.weightedRows != null -> "full_width_vertical_cover_mask_weighted"
                request.protectedSubject.isTrusted -> "full_width_vertical_cover_subject_priority"
                else -> "full_width_vertical_cover_centered"
            }
        } else {
            // Ultra-wide strip whose Hnatural < hMin floor -> horizontal full-bleed cover centered on subject.
            heroHeight = hMin
            val scale = heroHeight / ph
            val cropW = (w / scale).coerceIn(1f, pw)
            val cropLeft = solveBestHorizontalWindowLeft(
                photoWidth = pw,
                cropWidth = cropW,
                envelope = envelope,
                subject = request.protectedSubject,
            )
            sourceCrop = Rect(cropLeft, 0f, (cropLeft + cropW).coerceAtMost(pw), ph)
            drawRect = Rect(-cropLeft * scale, 0f, (pw - cropLeft) * scale, heroHeight)
            mode = PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP
            retention = computeSubjectRetention(sourceCrop, envelope, request.protectedSubject, pw, ph, exifEnum)
            reason = "full_width_min_floor_horizontal_cover"
        }

        val scale = drawRect.width / pw
        val heroRect = Rect(0f, 0f, w, heroHeight)
        val planId = buildString {
            append("pdp:")
            append(request.photoIdentity).append(':')
            append(request.photoVersion).append(':')
            // R25.2: stage is presentation-only. The same normalized crop at the same viewport
            // size must produce one stable id across K11 / Result A / Detail A.
            append("${pw.roundToInt()}x${ph.roundToInt()}").append(':')
            append("${w.roundToInt()}x${heroHeight.roundToInt()}").append(':')
            append("${sourceCrop.left.roundToInt()},${sourceCrop.top.roundToInt()},${sourceCrop.right.roundToInt()},${sourceCrop.bottom.roundToInt()}")
        }
        return PhotoDisplayPlan(
            photoIdentity = request.photoIdentity,
            photoVersion = request.photoVersion,
            stage = request.stage,
            uprightWidthPx = pw.roundToInt(),
            uprightHeightPx = ph.roundToInt(),
            exifOrientation = request.exifOrientation,
            protectedSubjectGeometry = request.protectedSubject,
            protectedSubjectEnvelopePx = envelope,
            subjectRetention = retention,
            viewportWidthPx = w,
            viewportHeightPx = heroHeight,
            heroRect = heroRect,
            sourceCropRect = sourceCrop,
            imageDrawRect = drawRect,
            sourceToDisplayScale = scale,
            sourceToDisplayOffset = drawRect.topLeft,
            framingMode = mode,
            waterSeamY = heroRect.bottom,
            cornerRadiusPx = request.cornerRadiusPx,
            framingReason = reason,
            planId = planId,
        )
    }

    /**
     * Rebuilds an accepted Result composition for another stage/viewport without ever choosing
     * a new crop window. Width changes only scale the same normalized crop proportionally.
     */
    fun solveCanonical(
        request: PhotoDisplayRequest,
        canonical: PhotoCompositionSpec,
    ): PhotoDisplayPlan? {
        if (!canonical.isValid) return null
        canonical.immersive?.let { window -> return window.takeIf { it.valid() }?.project(request) }
        val exifEnum = exifToPlannerEnum(request.exifOrientation)
        val rawW = request.uprightWidthPx.coerceAtLeast(1)
        val rawH = request.uprightHeightPx.coerceAtLeast(1)
        val swapsRawAxes = request.protectedSubject.boundsInRawExifSpace && (
            exifEnum == PhotoExifOrientation.TRANSPOSE ||
                exifEnum == PhotoExifOrientation.ROTATE_90 ||
                exifEnum == PhotoExifOrientation.TRANSVERSE ||
                exifEnum == PhotoExifOrientation.ROTATE_270
            )
        val pw = (if (swapsRawAxes) rawH else rawW).toFloat()
        val ph = (if (swapsRawAxes) rawW else rawH).toFloat()
        val w = request.availableWidthPx.coerceAtLeast(1f)
        val heroHeight = (w / canonical.heroAspect).coerceAtLeast(1f)
        val crop = Rect(
            (canonical.cropNorm.left.coerceIn(0f, 1f) * pw).let { it.coerceIn(0f, pw - 1f) },
            (canonical.cropNorm.top.coerceIn(0f, 1f) * ph).let { it.coerceIn(0f, ph - 1f) },
            (canonical.cropNorm.right.coerceIn(0f, 1f) * pw).coerceAtLeast(1f),
            (canonical.cropNorm.bottom.coerceIn(0f, 1f) * ph).coerceAtLeast(1f),
        )
        val scale = w / pw
        val sourceCrop = Rect(crop.left, crop.top, crop.right, crop.bottom)
        val drawRect = Rect(
            left = -sourceCrop.left * scale,
            top = -sourceCrop.top * scale,
            right = (pw - sourceCrop.left) * scale,
            bottom = (ph - sourceCrop.top) * scale,
        )
        val natural = sourceCrop.left <= EPS && sourceCrop.top <= EPS &&
            sourceCrop.right >= pw - EPS && sourceCrop.bottom >= ph - EPS
        val heroRect = Rect(0f, 0f, w, heroHeight)
        val planId = buildString {
            append("pdp:")
            append(request.photoIdentity).append(':')
            append(request.photoVersion).append(':')
            append("${pw.roundToInt()}x${ph.roundToInt()}").append(':')
            append("${w.roundToInt()}x${heroHeight.roundToInt()}").append(':')
            append("${sourceCrop.left.roundToInt()},${sourceCrop.top.roundToInt()},${sourceCrop.right.roundToInt()},${sourceCrop.bottom.roundToInt()}")
        }
        val envelope = resolveSubjectEnvelopePx(pw, ph, request.protectedSubject, exifEnum)
        val retention = if (natural) 1f else computeSubjectRetention(
            sourceCrop, envelope, request.protectedSubject, pw, ph, exifEnum,
        )
        return PhotoDisplayPlan(
            photoIdentity = request.photoIdentity,
            photoVersion = request.photoVersion,
            stage = request.stage,
            uprightWidthPx = pw.roundToInt(),
            uprightHeightPx = ph.roundToInt(),
            exifOrientation = request.exifOrientation,
            protectedSubjectGeometry = request.protectedSubject,
            protectedSubjectEnvelopePx = envelope,
            subjectRetention = retention,
            viewportWidthPx = w,
            viewportHeightPx = heroHeight,
            heroRect = heroRect,
            sourceCropRect = sourceCrop,
            imageDrawRect = drawRect,
            sourceToDisplayScale = scale,
            sourceToDisplayOffset = drawRect.topLeft,
            framingMode = if (natural) PhotoFramingMode.FULL_WIDTH_NATURAL else PhotoFramingMode.FULL_WIDTH_SUBJECT_CROP,
            waterSeamY = heroRect.bottom,
            cornerRadiusPx = request.cornerRadiusPx,
            framingReason = if (natural) "canonical_result_natural" else "canonical_result_crop",
            planId = planId,
        )
    }

    private fun isValidNormBox(box: NormalizedFishBox): Boolean =
        listOf(box.x1, box.y1, box.x2, box.y2).all { it.isFinite() } &&
            box.x1 >= 0f && box.y1 >= 0f && box.x2 <= 1f && box.y2 <= 1f &&
            box.width > 0.005f && box.height > 0.005f

    internal fun orientNormBox(
        norm: Rect,
        exifEnum: PhotoExifOrientation,
        boundsInRawExifSpace: Boolean,
    ): Rect {
        if (!boundsInRawExifSpace || exifEnum == PhotoExifOrientation.NORMAL) return norm
        val mapped = FishPhotoCropPlanner.mapBoxToDisplayedCoordinates(
            NormalizedFishBox(norm.left, norm.top, norm.right, norm.bottom),
            exifEnum,
        )
        return Rect(mapped.x1, mapped.y1, mapped.x2, mapped.y2)
    }

    private fun resolveSubjectEnvelopePx(
        photoWidth: Float,
        photoHeight: Float,
        subject: ProtectedSubjectGeometry,
        exifEnum: PhotoExifOrientation,
    ): Rect {
        val full = Rect(0f, 0f, photoWidth, photoHeight)
        val env = subject.normalizedEnvelope ?: return full
        if (!subject.isTrusted) return full
        if (listOf(env.left, env.top, env.right, env.bottom).any { !it.isFinite() } ||
            env.left < 0f || env.top < 0f || env.right > 1f || env.bottom > 1f ||
            env.width <= 0.005f || env.height <= 0.005f
        ) {
            return full
        }
        val oriented = orientNormBox(env, exifEnum, subject.boundsInRawExifSpace)
        val padRatio = if (subject.source == ProtectedEnvelopeSource.REAL_MASK) MASK_PADDING_RATIO else BBOX_PADDING_RATIO
        val padX = photoWidth * padRatio
        val padY = photoHeight * padRatio
        return Rect(
            left = (oriented.left * photoWidth - padX).coerceIn(0f, photoWidth),
            top = (oriented.top * photoHeight - padY).coerceIn(0f, photoHeight),
            right = (oriented.right * photoWidth + padX).coerceIn(0f, photoWidth),
            bottom = (oriented.bottom * photoHeight + padY).coerceIn(0f, photoHeight),
        ).takeIf { it.width > 1f && it.height > 1f } ?: full
    }

    private fun solveBestVerticalWindowTop(
        photoWidth: Float,
        photoHeight: Float,
        cropHeight: Float,
        envelope: Rect,
        subject: ProtectedSubjectGeometry,
        exifEnum: PhotoExifOrientation,
    ): Float {
        val maxTop = (photoHeight - cropHeight).coerceAtLeast(0f)
        if (maxTop <= 0.01f) return 0f
        if (!subject.isTrusted) return maxTop * 0.5f

        val rawEnv = subject.normalizedEnvelope
        val envCenterY = if (rawEnv != null) {
            val oriented = orientNormBox(rawEnv, exifEnum, subject.boundsInRawExifSpace)
            oriented.center.y * photoHeight
        } else {
            envelope.center.y
        }
        val preferredTop = (envCenterY - cropHeight * 0.5f).coerceIn(0f, maxTop)

        // If full padded envelope already fits inside cropHeight, keep 100% envelope + closest to center.
        if (envelope.height <= cropHeight + 0.5f) {
            val minValid = max(0f, envelope.bottom - cropHeight)
            val maxValid = min(maxTop, envelope.top)
            return if (minValid <= maxValid) {
                preferredTop.coerceIn(minValid, maxValid)
            } else {
                preferredTop
            }
        }

        // If mask row weights exist, maximize captured real fish pixels inside [top, top + cropHeight].
        val rows = subject.weightedRows
        if (rows != null && rows.isNotEmpty()) {
            val rowCount = rows.size
            val prefix = LongArray(rowCount + 1)
            for (i in 0 until rowCount) prefix[i + 1] = prefix[i] + rows[i].coerceAtLeast(0).toLong()
            val totalWeight = prefix[rowCount]
            if (totalWeight > 0L) {
                val windowRows = ((cropHeight / photoHeight) * rowCount).roundToInt().coerceIn(1, rowCount)
                val maxStartRow = (rowCount - windowRows).coerceAtLeast(0)
                val anchorRows = subject.anchorsNorm.map {
                    (it.y.coerceIn(0f, 1f) * rowCount).roundToInt().coerceIn(0, rowCount - 1)
                }
                val preferredRow = ((preferredTop / maxTop) * maxStartRow).roundToInt().coerceIn(0, maxStartRow)
                var bestRow = preferredRow
                var bestScore = Long.MIN_VALUE
                var bestDist = Int.MAX_VALUE
                for (startRow in 0..maxStartRow) {
                    val endRow = startRow + windowRows
                    var score = (prefix[endRow] - prefix[startRow]) * 100L
                    for (anchor in anchorRows) {
                        if (anchor in startRow until endRow) {
                            score += totalWeight / 25L
                        }
                    }
                    val dist = abs(startRow - preferredRow)
                    if (score > bestScore || (score == bestScore && dist < bestDist)) {
                        bestScore = score
                        bestDist = dist
                        bestRow = startRow
                    }
                }
                return ((bestRow.toFloat() / rowCount) * photoHeight).coerceIn(0f, maxTop)
            }
        }

        // Multi-fish or bbox fallback: maximize retained intersection height / member count closest to natural center.
        val members = subject.memberBoundsNorm.map {
            val o = orientNormBox(it, exifEnum, subject.boundsInRawExifSpace)
            Rect(o.left * photoWidth, o.top * photoHeight, o.right * photoWidth, o.bottom * photoHeight)
        }.ifEmpty { listOf(envelope) }

        val steps = 160
        var bestTop = preferredTop
        var bestScore = -1f
        var bestDist = Float.MAX_VALUE
        for (i in 0..steps) {
            val candTop = maxTop * (i.toFloat() / steps)
            val candBottom = candTop + cropHeight
            var overlapScore = 0f
            for (m in members) {
                val ov = (min(candBottom, m.bottom) - max(candTop, m.top)).coerceAtLeast(0f)
                val normOv = ov / m.height.coerceAtLeast(1f)
                overlapScore += ov + if (normOv >= 0.99f) 40f else 0f
            }
            val dist = abs(candTop - preferredTop)
            if (overlapScore > bestScore + 0.25f || (abs(overlapScore - bestScore) <= 0.25f && dist < bestDist)) {
                bestScore = overlapScore
                bestDist = dist
                bestTop = candTop
            }
        }
        return bestTop
    }

    private fun solveBestHorizontalWindowLeft(
        photoWidth: Float,
        cropWidth: Float,
        envelope: Rect,
        subject: ProtectedSubjectGeometry,
    ): Float {
        val maxLeft = (photoWidth - cropWidth).coerceAtLeast(0f)
        if (maxLeft <= 0.01f) return 0f
        if (!subject.isTrusted) return maxLeft * 0.5f
        val preferredLeft = (envelope.center.x - cropWidth * 0.5f).coerceIn(0f, maxLeft)
        if (envelope.width <= cropWidth + 0.5f) {
            val minValid = max(0f, envelope.right - cropWidth)
            val maxValid = min(maxLeft, envelope.left)
            if (minValid <= maxValid) return preferredLeft.coerceIn(minValid, maxValid)
        }
        return preferredLeft
    }

    private fun computeSubjectRetention(
        crop: Rect,
        envelope: Rect,
        subject: ProtectedSubjectGeometry,
        photoWidth: Float,
        photoHeight: Float,
        exifEnum: PhotoExifOrientation,
    ): Float {
        if (!subject.isTrusted) {
            val area = (crop.width * crop.height) / (photoWidth * photoHeight).coerceAtLeast(1f)
            return area.coerceIn(0f, 1f)
        }
        val rows = subject.weightedRows
        if (rows != null && rows.isNotEmpty() && crop.left <= EPS && crop.right >= photoWidth - EPS) {
            val total = rows.sumOf { it.coerceAtLeast(0).toLong() }
            if (total > 0L) {
                val r0 = ((crop.top / photoHeight) * rows.size).roundToInt().coerceIn(0, rows.size)
                val r1 = ((crop.bottom / photoHeight) * rows.size).roundToInt().coerceIn(r0, rows.size)
                var captured = 0L
                for (i in r0 until r1) captured += rows[i].coerceAtLeast(0).toLong()
                return (captured.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            }
        }
        val rawNorm = subject.normalizedEnvelope ?: return 1f
        val oriented = orientNormBox(rawNorm, exifEnum, subject.boundsInRawExifSpace)
        val rawPx = Rect(
            oriented.left * photoWidth,
            oriented.top * photoHeight,
            oriented.right * photoWidth,
            oriented.bottom * photoHeight,
        )
        val target = if (rawPx.width > 1f && rawPx.height > 1f) rawPx else envelope
        val iw = (min(crop.right, target.right) - max(crop.left, target.left)).coerceAtLeast(0f)
        val ih = (min(crop.bottom, target.bottom) - max(crop.top, target.top)).coerceAtLeast(0f)
        val area = (target.width * target.height).coerceAtLeast(1f)
        return ((iw * ih) / area).coerceIn(0f, 1f)
    }

    private fun computeCutoutRowHistogram(bitmap: Bitmap, spec: RealmSpec): IntArray? {
        val w = bitmap.width
        val h = bitmap.height
        val photoRows = spec.uprightHeight.coerceIn(1, 2048)
        val hist = IntArray(photoRows)
        val cutTop = spec.cut.top
        val cutHeight = spec.cut.height.coerceAtLeast(1f)
        val rowBuf = IntArray(w)
        for (y in 0 until h) {
            bitmap.getPixels(rowBuf, 0, w, 0, y, w, 1)
            var count = 0
            for (x in 0 until w) {
                if ((rowBuf[x] ushr 24) >= 32) count++
            }
            if (count > 0) {
                val photoY = cutTop + ((y + 0.5f) / h) * cutHeight
                val targetRow = ((photoY / spec.uprightHeight) * photoRows).toInt().coerceIn(0, photoRows - 1)
                hist[targetRow] += count
            }
        }
        return if (hist.any { it > 0 }) hist else null
    }
}

/**
 * Synchronous lightweight EXIF-upright dimension reader for local files (`file://` or absolute paths),
 * preventing `1:1` square -> async intrinsic size layout jumps in Detail on cold opens.
 */
object LocalPhotoDimensionsReader {
    data class UprightDimensions(val widthPx: Int, val heightPx: Int, val exifOrientation: Int) {
        val aspect: Float get() = widthPx.toFloat() / heightPx.coerceAtLeast(1)
    }

    fun readFromUriOrPath(pathOrUri: String?): UprightDimensions? {
        if (pathOrUri.isNullOrBlank()) return null
        val path = when {
            pathOrUri.startsWith("file://") -> pathOrUri.removePrefix("file://")
            pathOrUri.startsWith("/") -> pathOrUri
            else -> return null
        }
        val file = File(path)
        if (!file.isFile || !file.canRead()) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            val orientation = runCatching {
                ExifInterface(file.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            val swaps = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                orientation == ExifInterface.ORIENTATION_ROTATE_270 ||
                orientation == ExifInterface.ORIENTATION_TRANSPOSE ||
                orientation == ExifInterface.ORIENTATION_TRANSVERSE
            UprightDimensions(
                widthPx = if (swaps) opts.outHeight else opts.outWidth,
                heightPx = if (swaps) opts.outWidth else opts.outHeight,
                exifOrientation = orientation,
            )
        }.getOrNull()
    }
}

/**
 * Deterministic Detail below-Hero first-screen budget estimator & Result form baseline budget.
 * Used alongside live SubcomposeLayout measurement so Reveal K11, Result, and Detail align pixel-for-pixel.
 */
object ResultFormBudgetSpec {
    /** Minimum legible Hero height floor (dp) before vertical scroll activates on short/large-font screens. */
    const val MIN_HERO_HEIGHT_DP = 176f
    const val MIN_DETAIL_HERO_HEIGHT_DP = 176f

    /**
     * Deterministic fallback estimate in px matching `ResultSurface`'s form column
     * before the first SubcomposeLayout pass settles (during Scan -> K11).
     */
    fun estimateResultFormHeightPx(
        density: Float,
        fontScale: Float,
        hasAlias: Boolean,
        fromGallery: Boolean,
        navigationBarBottomPx: Float,
    ): Float {
        val textScale = fontScale.coerceIn(0.85f, 1.8f)
        val topSpacer = 6f * density
        val speciesRow = max(52f * density, 48f * density * textScale)
        val aliasRow = if (hasAlias) (20f * textScale + 8f) * density else 4f * density
        val metricsRow = max(72f * density, 68f * density * textScale)
        val divider = 1f * density
        val locationTimeRow = max(56f * density, 52f * density * textScale)
        val noteHeader = 6f * density + max(48f * density, 38f * density * textScale)
        val noteBox = 84f * density
        val bottomSpacer = 16f * density
        val saveButtons = max(54f * density, 48f * density * textScale) + 20f * density
        return topSpacer + speciesRow + aliasRow + metricsRow + divider +
            locationTimeRow + divider + noteHeader + noteBox +
            bottomSpacer + saveButtons + navigationBarBottomPx.coerceAtLeast(0f)
    }

    /**
     * Computes `Hmax` for Detail so Hero + Info +「关于这次鱼获」+「鱼获记忆」(title & entry controls)
     * fit within the first screen on standard viewports without cutting off「鱼获记忆」.
     */
    fun resolveDetailMaxHeroHeightPx(
        viewportHeightPx: Float,
        reservedBelowHeroPx: Float,
        density: Float,
    ): Float {
        val minFloor = MIN_DETAIL_HERO_HEIGHT_DP * density
        val remaining = viewportHeightPx - reservedBelowHeroPx
        return remaining.coerceAtLeast(minFloor)
    }
}
