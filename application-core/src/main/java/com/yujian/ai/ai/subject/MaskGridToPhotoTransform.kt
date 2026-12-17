package com.yujian.ai.ai.subject

/** A photo-space point in canonical, EXIF-normalized bitmap pixels. */
data class MaskPhotoPoint(val x: Float, val y: Float)

/**
 * Pure affine transform from mask-grid pixels to canonical photo pixels.
 *
 * Keeping the inference geometry independent of Android's Matrix makes the
 * same production transform available to JVM tests and to rendering code.
 */
data class MaskGridToPhotoTransform(
    val scaleX: Float,
    val skewX: Float,
    val translateX: Float,
    val skewY: Float,
    val scaleY: Float,
    val translateY: Float,
) {
    fun mapGridPoint(x: Float, y: Float): MaskPhotoPoint {
        require(x.isFinite() && y.isFinite()) { "MASK_GRID_POINT_INVALID" }
        require(listOf(scaleX, skewX, translateX, skewY, scaleY, translateY).all { it.isFinite() }) {
            "MASK_GRID_TO_PHOTO_TRANSFORM_INVALID"
        }
        return MaskPhotoPoint(
            x = scaleX * x + skewX * y + translateX,
            y = skewY * x + scaleY * y + translateY,
        )
    }

    companion object {
        /** Maps the full decoder grid onto its actual source-photo ROI. */
        fun forRoi(roi: PixelBox, maskGridWidth: Int, maskGridHeight: Int): MaskGridToPhotoTransform {
            require(roi.x1 >= 0 && roi.y1 >= 0 && roi.width > 0 && roi.height > 0) {
                "MASK_PHOTO_ROI_INVALID"
            }
            require(maskGridWidth > 0 && maskGridHeight > 0) { "MASK_GRID_DIMENSIONS_INVALID" }
            return MaskGridToPhotoTransform(
                scaleX = roi.width.toFloat() / maskGridWidth,
                skewX = 0f,
                translateX = roi.x1.toFloat(),
                skewY = 0f,
                scaleY = roi.height.toFloat() / maskGridHeight,
                translateY = roi.y1.toFloat(),
            )
        }
    }
}
