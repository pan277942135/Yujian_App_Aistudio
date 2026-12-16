package com.yujian.ai.ai

import android.graphics.Bitmap
import kotlin.math.abs
import kotlin.math.max

/**
 * Deterministic RGB8 resize shared by the Android detector and classifier.
 *
 * This mirrors Pillow's 8-bit Image.Resampling.BILINEAR path: separable
 * convolution, widened support for downsampling, 22-bit fixed-point
 * coefficients, and clipping between horizontal and vertical passes.
 */
internal object PillowBilinearImageResizer {
    private data class AxisCoefficients(
        val starts: IntArray,
        val weights: Array<IntArray>,
    )

    private const val PRECISION_BITS = 22
    private const val PRECISION_SCALE = 1 shl PRECISION_BITS
    private const val ROUNDING = 1 shl (PRECISION_BITS - 1)

    fun resize(bitmap: Bitmap, outWidth: Int, outHeight: Int): IntArray {
        require(outWidth > 0 && outHeight > 0)
        val inWidth = bitmap.width
        val inHeight = bitmap.height
        val source = IntArray(inWidth * inHeight)
        bitmap.getPixels(source, 0, inWidth, 0, 0, inWidth, inHeight)
        if (inWidth == outWidth && inHeight == outHeight) {
            return IntArray(source.size) { index -> source[index] or (0xFF shl 24) }
        }

        val horizontalCoefficients = coefficients(inWidth, outWidth)
        val horizontal = IntArray(outWidth * inHeight)
        for (y in 0 until inHeight) {
            val sourceRow = y * inWidth
            val targetRow = y * outWidth
            for (xOut in 0 until outWidth) {
                val start = horizontalCoefficients.starts[xOut]
                val weights = horizontalCoefficients.weights[xOut]
                var red = ROUNDING
                var green = ROUNDING
                var blue = ROUNDING
                for (offset in weights.indices) {
                    val pixel = source[sourceRow + start + offset]
                    val weight = weights[offset]
                    red += (pixel shr 16 and 0xFF) * weight
                    green += (pixel shr 8 and 0xFF) * weight
                    blue += (pixel and 0xFF) * weight
                }
                horizontal[targetRow + xOut] = packRgb(clip(red), clip(green), clip(blue))
            }
        }

        val verticalCoefficients = coefficients(inHeight, outHeight)
        val output = IntArray(outWidth * outHeight)
        for (yOut in 0 until outHeight) {
            val start = verticalCoefficients.starts[yOut]
            val weights = verticalCoefficients.weights[yOut]
            val targetRow = yOut * outWidth
            for (x in 0 until outWidth) {
                var red = ROUNDING
                var green = ROUNDING
                var blue = ROUNDING
                for (offset in weights.indices) {
                    val pixel = horizontal[(start + offset) * outWidth + x]
                    val weight = weights[offset]
                    red += (pixel shr 16 and 0xFF) * weight
                    green += (pixel shr 8 and 0xFF) * weight
                    blue += (pixel and 0xFF) * weight
                }
                output[targetRow + x] = packRgb(clip(red), clip(green), clip(blue))
            }
        }
        return output
    }

    private fun coefficients(inSize: Int, outSize: Int): AxisCoefficients {
        val scale = inSize.toDouble() / outSize.toDouble()
        val filterScale = max(scale, 1.0)
        val support = filterScale
        val starts = IntArray(outSize)
        val weights = Array(outSize) { IntArray(0) }
        for (outIndex in 0 until outSize) {
            val center = (outIndex + 0.5) * scale
            var minSource = (center - support + 0.5).toInt()
            if (minSource < 0) minSource = 0
            var maxSource = (center + support + 0.5).toInt()
            if (maxSource > inSize) maxSource = inSize
            val count = maxSource - minSource
            val raw = DoubleArray(count)
            var total = 0.0
            for (offset in 0 until count) {
                val distance = abs((offset + minSource - center + 0.5) / filterScale)
                val weight = if (distance < 1.0) 1.0 - distance else 0.0
                raw[offset] = weight
                total += weight
            }
            val fixed = IntArray(count)
            if (total != 0.0) {
                for (offset in 0 until count) {
                    val normalized = raw[offset] / total
                    fixed[offset] = if (normalized < 0.0) {
                        (-0.5 + normalized * PRECISION_SCALE).toInt()
                    } else {
                        (0.5 + normalized * PRECISION_SCALE).toInt()
                    }
                }
            }
            starts[outIndex] = minSource
            weights[outIndex] = fixed
        }
        return AxisCoefficients(starts, weights)
    }

    private fun packRgb(red: Int, green: Int, blue: Int): Int =
        (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    private fun clip(accumulator: Int): Int = (accumulator shr PRECISION_BITS).coerceIn(0, 255)
}
