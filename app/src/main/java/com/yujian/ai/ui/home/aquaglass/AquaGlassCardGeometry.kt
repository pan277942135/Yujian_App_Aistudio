package com.yujian.ai.ui.home.aquaglass

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** One rounded silhouette and one content-driven wave, both in local physical pixels. */
internal data class AquaGlassCardGeometryPx(
    val width: Int,
    val height: Int,
    val radius: Float,
    val edge: Float,
    val panelTop: Float,
    val waveAmplitude: Float,
) {
    val panelHeight: Float get() = height - panelTop
    val panelVisible: Boolean get() = panelHeight > 0f

    fun waveY(x: Float): Float {
        val u = (x / width).coerceIn(0f, 1f)
        val phase = 2.0 * PI * u
        val offset = 0.78 * sin(phase - 0.35) + 0.28 * sin(phase * 2.0 + 0.9)
        return panelTop + waveAmplitude * offset.toFloat()
    }

    fun signedDistance(x: Float, y: Float): Float {
        val qx = kotlin.math.abs(x - width / 2f) - (width / 2f - radius)
        val qy = kotlin.math.abs(y - height / 2f) - (height / 2f - radius)
        return kotlin.math.hypot(maxOf(qx, 0f), maxOf(qy, 0f)) + minOf(maxOf(qx, qy), 0f) - radius
    }

    companion object {
        fun solve(
            widthDp: Float,
            heightDp: Float,
            density: Float,
            fontScale: Float,
            firstRowHeightPx: Int,
            metricRowHeightPx: Int?,
        ): AquaGlassCardGeometryPx {
            require(widthDp > 0f && heightDp > 0f && density > 0f && fontScale > 0f)
            val w = (widthDp * density).roundToInt().coerceAtLeast(1)
            val h = (heightDp * density).roundToInt().coerceAtLeast(1)
            val r = (w * AquaGlassReference.HERO_CORNER_RADIUS_PX / AquaGlassReference.HERO_W_PX)
                .coerceAtMost(minOf(w, h) / 2f)
            val cardScale = (widthDp / 237.6f).coerceIn(0.88f, 1.24f)
            val edge = (4.2f * density * cardScale).coerceAtMost(r / 2.2f)
            val wave = 2.8f * density * cardScale
            val hasText = firstRowHeightPx > 0 || metricRowHeightPx != null
            if (!hasText) return AquaGlassCardGeometryPx(w, h, r, edge, h.toFloat(), 0f)
            val topPad = 12f * density * cardScale + wave
            val bottomPad = 13f * density * cardScale
            val rowGapAndRule = if (metricRowHeightPx != null && firstRowHeightPx > 0) 13f * density * cardScale else 0f
            val content = firstRowHeightPx + (metricRowHeightPx ?: 0) + rowGapAndRule
            val panelHeight = (topPad + content + bottomPad).coerceAtMost(h * 0.42f)
            return AquaGlassCardGeometryPx(w, h, r, edge, h - panelHeight, wave)
        }
    }
}
