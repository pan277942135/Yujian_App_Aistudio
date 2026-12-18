package com.yujian.ai.ui.imagery

import com.yujian.ai.ai.NormalizedFishBox
import kotlin.math.max
import kotlin.math.min

enum class FishBoxCoordinateSpace {
    RAW_EXIF_SOURCE,
    DISPLAY_ORIENTED,
}

enum class PhotoExifOrientation(val exifValue: Int) {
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
        fun fromValue(value: Int): PhotoExifOrientation =
            entries.firstOrNull { it.exifValue == value } ?: NORMAL
    }
}

data class FishPhotoBoundingBox(
    val box: NormalizedFishBox,
    val confidence: Float,
    val coordinateSpace: FishBoxCoordinateSpace = FishBoxCoordinateSpace.DISPLAY_ORIENTED,
    val exifOrientation: PhotoExifOrientation = PhotoExifOrientation.NORMAL,
    val version: String = "1",
)

data class PhotoCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

enum class FishPhotoDisplayMode {
    SUBJECT_SAFE_FILL,
    SUBJECT_SAFE_FIT,
    CONSERVATIVE_FIT,
}

enum class FishPhotoFallbackReason {
    NONE,
    NO_TRUSTED_SUBJECT,
    AMBIGUOUS_SUBJECT,
    COVERAGE_TOO_LOW,
    RETENTION_TOO_LOW,
}

data class FishPhotoCropPlan(
    val mode: FishPhotoDisplayMode,
    val cropRect: PhotoCropRect?,
    val orientedBoundingBox: PhotoCropRect?,
    val subjectRetention: Float,
    val coverage: Float,
    val fallbackReason: FishPhotoFallbackReason,
)

object FishPhotoCropPlanner {
    fun fitCoverage(sourceW: Int, sourceH: Int, targetAspect: Float): Float {
        if (sourceW <= 0 || sourceH <= 0 || targetAspect <= 0f) return 0f
        val sourceAspect = sourceW.toFloat() / sourceH.toFloat()
        return if (sourceAspect >= targetAspect) {
            (targetAspect / sourceAspect).coerceIn(0f, 1f)
        } else {
            (sourceAspect / targetAspect).coerceIn(0f, 1f)
        }
    }

    fun plan(
        sourceWidthPx: Int,
        sourceHeightPx: Int,
        targetAspectRatio: Float,
        boundingBox: FishPhotoBoundingBox?,
        primaryAmbiguous: Boolean = false,
        coverageFillThreshold: Float = 0.80f,
        subjectRetentionThreshold: Float = 0.96f,
    ): FishPhotoCropPlan {
        if (sourceWidthPx <= 0 || sourceHeightPx <= 0 || targetAspectRatio <= 0f) {
            return FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.CONSERVATIVE_FIT,
                cropRect = null,
                orientedBoundingBox = null,
                subjectRetention = 0f,
                coverage = 0f,
                fallbackReason = FishPhotoFallbackReason.NO_TRUSTED_SUBJECT,
            )
        }

        val coverage = fitCoverage(sourceWidthPx, sourceHeightPx, targetAspectRatio)
        val orientedBox = boundingBox?.let { toOrientedPixelRect(it, sourceWidthPx, sourceHeightPx) }

        if (orientedBox == null || boundingBox.confidence <= 0f) {
            return FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.CONSERVATIVE_FIT,
                cropRect = null,
                orientedBoundingBox = null,
                subjectRetention = 0f,
                coverage = coverage,
                fallbackReason = FishPhotoFallbackReason.NO_TRUSTED_SUBJECT,
            )
        }

        if (primaryAmbiguous) {
            return FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.CONSERVATIVE_FIT,
                cropRect = null,
                orientedBoundingBox = orientedBox,
                subjectRetention = 1f,
                coverage = coverage,
                fallbackReason = FishPhotoFallbackReason.AMBIGUOUS_SUBJECT,
            )
        }

        val srcW = sourceWidthPx.toFloat()
        val srcH = sourceHeightPx.toFloat()
        val srcAspect = srcW / srcH

        val cropW: Float
        val cropH: Float
        if (srcAspect >= targetAspectRatio) {
            cropH = srcH
            cropW = (cropH * targetAspectRatio).coerceAtMost(srcW)
        } else {
            cropW = srcW
            cropH = (cropW / targetAspectRatio).coerceAtMost(srcH)
        }

        val boxCx = (orientedBox.left + orientedBox.right) / 2f
        val boxCy = (orientedBox.top + orientedBox.bottom) / 2f
        val cropLeft = (boxCx - cropW / 2f).coerceIn(0f, (srcW - cropW).coerceAtLeast(0f))
        val cropTop = (boxCy - cropH / 2f).coerceIn(0f, (srcH - cropH).coerceAtLeast(0f))
        val cropRect = PhotoCropRect(cropLeft, cropTop, cropLeft + cropW, cropTop + cropH)

        val interW = (min(orientedBox.right, cropRect.right) - max(orientedBox.left, cropRect.left)).coerceAtLeast(0f)
        val interH = (min(orientedBox.bottom, cropRect.bottom) - max(orientedBox.top, cropRect.top)).coerceAtLeast(0f)
        val boxArea = (orientedBox.width * orientedBox.height).coerceAtLeast(1e-3f)
        val retention = ((interW * interH) / boxArea).coerceIn(0f, 1f)

        return when {
            retention < subjectRetentionThreshold -> FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.SUBJECT_SAFE_FIT,
                cropRect = null,
                orientedBoundingBox = orientedBox,
                subjectRetention = retention,
                coverage = coverage,
                fallbackReason = FishPhotoFallbackReason.RETENTION_TOO_LOW,
            )
            coverage < coverageFillThreshold -> FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.SUBJECT_SAFE_FIT,
                cropRect = null,
                orientedBoundingBox = orientedBox,
                subjectRetention = retention,
                coverage = coverage,
                fallbackReason = FishPhotoFallbackReason.COVERAGE_TOO_LOW,
            )
            else -> FishPhotoCropPlan(
                mode = FishPhotoDisplayMode.SUBJECT_SAFE_FILL,
                cropRect = cropRect,
                orientedBoundingBox = orientedBox,
                subjectRetention = retention,
                coverage = coverage,
                fallbackReason = FishPhotoFallbackReason.NONE,
            )
        }
    }

    private fun toOrientedPixelRect(
        bbox: FishPhotoBoundingBox,
        widthPx: Int,
        heightPx: Int,
    ): PhotoCropRect? {
        val b = bbox.box
        val nLeft = min(b.x1, b.x2).coerceIn(0f, 1f)
        val nTop = min(b.y1, b.y2).coerceIn(0f, 1f)
        val nRight = max(b.x1, b.x2).coerceIn(0f, 1f)
        val nBottom = max(b.y1, b.y2).coerceIn(0f, 1f)
        if (nRight - nLeft <= 0.001f || nBottom - nTop <= 0.001f) return null

        if (bbox.coordinateSpace == FishBoxCoordinateSpace.DISPLAY_ORIENTED) {
            return PhotoCropRect(
                left = nLeft * widthPx,
                top = nTop * heightPx,
                right = nRight * widthPx,
                bottom = nBottom * heightPx,
            )
        }

        val corners = listOf(nLeft to nTop, nRight to nTop, nLeft to nBottom, nRight to nBottom)
        val mapped = corners.map { (x, y) ->
            when (bbox.exifOrientation) {
                PhotoExifOrientation.NORMAL -> x to y
                PhotoExifOrientation.FLIP_HORIZONTAL -> (1f - x) to y
                PhotoExifOrientation.ROTATE_180 -> (1f - x) to (1f - y)
                PhotoExifOrientation.FLIP_VERTICAL -> x to (1f - y)
                PhotoExifOrientation.TRANSPOSE -> y to x
                PhotoExifOrientation.ROTATE_90 -> (1f - y) to x
                PhotoExifOrientation.TRANSVERSE -> (1f - y) to (1f - x)
                PhotoExifOrientation.ROTATE_270 -> y to (1f - x)
            }
        }
        val minX = mapped.minOf { it.first }.coerceIn(0f, 1f) * widthPx
        val minY = mapped.minOf { it.second }.coerceIn(0f, 1f) * heightPx
        val maxX = mapped.maxOf { it.first }.coerceIn(0f, 1f) * widthPx
        val maxY = mapped.maxOf { it.second }.coerceIn(0f, 1f) * heightPx
        return PhotoCropRect(minX, minY, maxX, maxY)
    }
}
