package com.yujian.ai.ui.recognition.realm

/**
 * Proportional cover crop (§8.3). Source pixels in, source window out.
 *
 * `s = max(W/w, H/h)`, `cw = W/s`, `ch = H/s`, then the window is centred on the manifest anchor and
 * clamped into the source. The window is expressed in *source pixels* so the same numbers can be
 * persisted with the catch and re-applied by the detail page at a different container size.
 */
data class FishRealmCropRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

object FishRealmCrop {
    /** Version of the crop strategy itself; persisted so a later change never mutates old catches. */
    const val STRATEGY_VERSION = 1

    fun cover(
        sourceWidth: Int,
        sourceHeight: Int,
        targetWidth: Float,
        targetHeight: Float,
        anchorX: Float,
        anchorY: Float,
    ): FishRealmCropRect {
        if (sourceWidth <= 0 || sourceHeight <= 0 || targetWidth <= 0f || targetHeight <= 0f) {
            return FishRealmCropRect(0f, 0f, sourceWidth.coerceAtLeast(1).toFloat(), sourceHeight.coerceAtLeast(1).toFloat())
        }
        val scale = maxOf(targetWidth / sourceWidth, targetHeight / sourceHeight)
        val cropW = (targetWidth / scale).coerceIn(1f, sourceWidth.toFloat())
        val cropH = (targetHeight / scale).coerceIn(1f, sourceHeight.toFloat())
        val left = (anchorX.coerceIn(0f, 1f) * sourceWidth - cropW / 2f)
            .coerceIn(0f, (sourceWidth - cropW).coerceAtLeast(0f))
        val top = (anchorY.coerceIn(0f, 1f) * sourceHeight - cropH / 2f)
            .coerceIn(0f, (sourceHeight - cropH).coerceAtLeast(0f))
        return FishRealmCropRect(left, top, cropW, cropH)
    }

    /**
     * §8.3 second rule: a portrait container must keep the sunlit surface band, so when the anchor
     * would crop it out the window top is pulled back inside the first 8% of the source.
     */
    fun keepSurfaceBand(crop: FishRealmCropRect, sourceHeight: Int, surfaceBandFraction: Float = 0.08f): FishRealmCropRect {
        val bandTop = sourceHeight * surfaceBandFraction.coerceIn(0f, 0.5f)
        if (crop.top <= bandTop) return crop
        // The window starts below the sunlit band: pull it back to the top of the source so the
        // surface line and the light entering the water stay visible.
        return crop.copy(top = 0f)
    }
}
