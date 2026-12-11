package com.yujian.ai.ai.subject

import kotlin.math.roundToInt

/** Continuous pixel-edge coordinates; each raster pixel center is at (x + 0.5, y + 0.5). */
data class FishSegmentationPoint(val x: Float, val y: Float)

/**
 * Coordinate contract for a future RGB ROI model input. The source ROI is scaled uniformly into a
 * square input and letterboxed; output points in the padded area are rejected before mapping back
 * to the canonical, EXIF-normalized photo.
 *
 * This geometry is independent of inference and does not produce a segmentation mask.
 */
class FishSegmentationInputGeometry private constructor(
    val photoWidth: Int,
    val photoHeight: Int,
    val roi: SlimSamMaskQualityGate.PixelRect,
    val inputSize: Int,
    val resizedWidth: Int,
    val resizedHeight: Int,
    val padLeft: Int,
    val padTop: Int,
    val padRight: Int,
    val padBottom: Int,
) {
    val contentRect: SlimSamMaskQualityGate.PixelRect = SlimSamMaskQualityGate.PixelRect(
        padLeft,
        padTop,
        padLeft + resizedWidth,
        padTop + resizedHeight,
    )

    /** Maps an output-grid pixel-edge point to the original photo, or null when it lands in padding. */
    fun outputEdgeToPhoto(
        x: Float,
        y: Float,
        outputWidth: Int = inputSize,
        outputHeight: Int = inputSize,
    ): FishSegmentationPoint? {
        if (!x.isFinite() || !y.isFinite() || outputWidth <= 0 || outputHeight <= 0 ||
            x !in 0f..outputWidth.toFloat() || y !in 0f..outputHeight.toFloat()) return null

        val inputX = x * inputSize / outputWidth
        val inputY = y * inputSize / outputHeight
        if (inputX !in padLeft.toFloat()..(padLeft + resizedWidth).toFloat() ||
            inputY !in padTop.toFloat()..(padTop + resizedHeight).toFloat()) return null

        return FishSegmentationPoint(
            x = roi.left + (inputX - padLeft) * roi.width / resizedWidth,
            y = roi.top + (inputY - padTop) * roi.height / resizedHeight,
        )
    }

    /** Maps a canonical-photo pixel-edge point into an output grid, or null outside the source ROI. */
    fun photoEdgeToOutput(
        x: Float,
        y: Float,
        outputWidth: Int = inputSize,
        outputHeight: Int = inputSize,
    ): FishSegmentationPoint? {
        if (!x.isFinite() || !y.isFinite() || outputWidth <= 0 || outputHeight <= 0 ||
            x !in roi.left.toFloat()..roi.rightExclusive.toFloat() ||
            y !in roi.top.toFloat()..roi.bottomExclusive.toFloat()) return null

        val inputX = padLeft + (x - roi.left) * resizedWidth / roi.width
        val inputY = padTop + (y - roi.top) * resizedHeight / roi.height
        return FishSegmentationPoint(
            x = inputX * outputWidth / inputSize,
            y = inputY * outputHeight / inputSize,
        )
    }

    /** Excludes padding-only output pixels using their centers, so pad logits cannot become fish. */
    fun isOutputPixelInsidePhotoRoi(x: Int, y: Int, outputWidth: Int = inputSize, outputHeight: Int = inputSize): Boolean =
        x in 0 until outputWidth && y in 0 until outputHeight &&
            outputEdgeToPhoto(x + 0.5f, y + 0.5f, outputWidth, outputHeight) != null

    companion object {
        const val DEFAULT_INPUT_SIZE = 256

        fun create(
            photoWidth: Int,
            photoHeight: Int,
            roi: SlimSamMaskQualityGate.PixelRect,
            inputSize: Int = DEFAULT_INPUT_SIZE,
        ): FishSegmentationInputGeometry? {
            if (photoWidth <= 0 || photoHeight <= 0 || inputSize <= 0 ||
                !roi.isValidWithin(photoWidth, photoHeight)) return null

            val scale = minOf(inputSize.toDouble() / roi.width, inputSize.toDouble() / roi.height)
            val resizedWidth = (roi.width * scale).roundToInt().coerceIn(1, inputSize)
            val resizedHeight = (roi.height * scale).roundToInt().coerceIn(1, inputSize)
            val horizontalPadding = inputSize - resizedWidth
            val verticalPadding = inputSize - resizedHeight
            val padLeft = horizontalPadding / 2
            val padTop = verticalPadding / 2

            return FishSegmentationInputGeometry(
                photoWidth = photoWidth,
                photoHeight = photoHeight,
                roi = roi,
                inputSize = inputSize,
                resizedWidth = resizedWidth,
                resizedHeight = resizedHeight,
                padLeft = padLeft,
                padTop = padTop,
                padRight = horizontalPadding - padLeft,
                padBottom = verticalPadding - padTop,
            )
        }
    }
}
