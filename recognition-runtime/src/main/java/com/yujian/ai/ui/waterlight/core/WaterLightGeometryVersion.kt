package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.ui.identify.RecognitionImageTransform
import kotlin.math.roundToInt

/**
 * A geometry fingerprint; content generationId belongs to photo identity instead.
 *
 * Layout pixels are quantized to half a pixel and scale ratios to 1/1024 before hashing. The
 * fingerprint is used as a cross-frame / cross-module identity contract, so sub-pixel measurement
 * jitter must not mint a new identity while a real layout change still must. Quantization is lossless
 * for anything the eye can resolve and keeps ORB_RETURN render receipts addressable.
 */
object WaterLightGeometryVersion {
    private const val PX_QUANTIZATION = 2f
    private const val RATIO_QUANTIZATION = 1024f

    fun of(transform: RecognitionImageTransform): Long {
        val rect = transform.photoContentRect
        val values = intArrayOf(
            transform.viewportWidthPx.toQuantizedPx(),
            transform.viewportHeightPx.toQuantizedPx(),
            transform.scale.toQuantizedRatio(),
            transform.translationX.toQuantizedPx(),
            transform.translationY.toQuantizedPx(),
            transform.drawnWidth.toQuantizedPx(),
            transform.drawnHeight.toQuantizedPx(),
            rect.left.toQuantizedPx(),
            rect.top.toQuantizedPx(),
            rect.right.toQuantizedPx(),
            rect.bottom.toQuantizedPx(),
        )
        var hash = 1125899906842597L
        for (value in values) hash = 31L * hash + value
        hash = 31L * hash + transform.sourceWidthPx
        hash = 31L * hash + transform.sourceHeightPx
        return hash.toPositiveGeometryVersion()
    }

    fun withHostBounds(base: Long, left: Float, top: Float, right: Float, bottom: Float): Long =
        intArrayOf(
            left.toQuantizedPx(),
            top.toQuantizedPx(),
            right.toQuantizedPx(),
            bottom.toQuantizedPx(),
        ).fold(base) { hash, value -> 31L * hash + value }
            .toPositiveGeometryVersion()

    private fun Float.toQuantizedPx(): Int =
        if (isFinite()) (this * PX_QUANTIZATION).roundToInt() else Int.MIN_VALUE

    private fun Float.toQuantizedRatio(): Int =
        if (isFinite()) (this * RATIO_QUANTIZATION).roundToInt() else Int.MIN_VALUE

    private fun Long.toPositiveGeometryVersion(): Long = (this and Long.MAX_VALUE).coerceAtLeast(1L)
}
