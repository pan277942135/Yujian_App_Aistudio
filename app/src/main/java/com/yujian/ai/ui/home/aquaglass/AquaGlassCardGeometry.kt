package com.yujian.ai.ui.home.aquaglass

import kotlin.math.roundToInt

/**
 * Evaluates the frozen V3.2 cubic Bezier wave crest offset (relative to panel top y) at local
 * horizontal coordinate [x] inside a card of width [width].
 *
 * Control points in 620-unit design coordinates: P0(-10,0), P1(135,-24), P2(335,35), P3(630,-8).
 * Matches HTML Lab `bezierCurveTo` and the AGSL fragment shader to < 0.1 px.
 */
internal fun aquaGlassWaveOffsetPx(x: Float, width: Float): Float {
    if (width <= 0f || !x.isFinite() || !width.isFinite()) return 0f
    val s = width / AquaGlassReference.HERO_W_PX
    val targetX = x.coerceIn(0f, width)
    val p0x = AquaGlassReference.WAVE_P0_X * s
    val p1x = AquaGlassReference.WAVE_P1_X * s
    val p2x = AquaGlassReference.WAVE_P2_X * s
    val p3x = AquaGlassReference.WAVE_P3_X * s
    var lo = 0f
    var hi = 1f
    repeat(12) {
        val mid = (lo + hi) * 0.5f
        val inv = 1f - mid
        val bx = inv * inv * inv * p0x +
            3f * inv * inv * mid * p1x +
            3f * inv * mid * mid * p2x +
            mid * mid * mid * p3x
        if (bx < targetX) lo = mid else hi = mid
    }
    val t = (lo + hi) * 0.5f
    val inv = 1f - t
    val by = inv * inv * inv * (AquaGlassReference.WAVE_P0_Y * s) +
        3f * inv * inv * t * (AquaGlassReference.WAVE_P1_Y * s) +
        3f * inv * t * t * (AquaGlassReference.WAVE_P2_Y * s) +
        t * t * t * (AquaGlassReference.WAVE_P3_Y * s)
    return by
}

/** One rounded silhouette and one content-driven V3.2 cubic-Bezier wave, in local physical pixels. */
internal data class AquaGlassCardGeometryPx(
    val width: Int,
    val height: Int,
    val radius: Float,
    val edge: Float,
    val panelTop: Float,
    val waveAmplitude: Float,
    val compactPanel: Boolean = false,
    val contentExpanded: Boolean = false,
) {
    val panelHeight: Float get() = height - panelTop
    val panelVisible: Boolean get() = panelHeight > 0f

    fun waveY(x: Float): Float = panelTop + aquaGlassWaveOffsetPx(x, width.toFloat())

    fun signedDistance(x: Float, y: Float): Float {
        val qx = kotlin.math.abs(x - width / 2f) - (width / 2f - radius)
        val qy = kotlin.math.abs(y - height / 2f) - (height / 2f - radius)
        return kotlin.math.hypot(maxOf(qx, 0f), maxOf(qy, 0f)) + minOf(maxOf(qx, qy), 0f) - radius
    }

    /** Highest crest point (minimum y) across the given horizontal interval inside the card. */
    fun minWaveY(left: Float = 0f, right: Float = width.toFloat()): Float {
        val a = left.coerceIn(0f, width.toFloat())
        val b = right.coerceIn(0f, width.toFloat())
        var minY = minOf(waveY(a), waveY(b))
        val steps = 24
        for (i in 1 until steps) {
            val x = a + (b - a) * (i.toFloat() / steps)
            val y = waveY(x)
            if (y < minY) minY = y
        }
        return minY
    }

    /** Maximum upward peak offset above panelTop in pixels (positive value). */
    val peakUpPx: Float get() = (panelTop - minWaveY(0f, width.toFloat())).coerceAtLeast(0f)

    companion object {
        fun solve(
            widthDp: Float,
            heightDp: Float,
            density: Float,
            fontScale: Float,
            firstRowHeightPx: Int,
            metricRowHeightPx: Int?,
            extraWrapHeightPx: Int = 0,
        ): AquaGlassCardGeometryPx {
            require(widthDp > 0f && heightDp > 0f && density > 0f && fontScale > 0f)
            val w = (widthDp * density).roundToInt().coerceAtLeast(1)
            val h = (heightDp * density).roundToInt().coerceAtLeast(1)
            val s = w / AquaGlassReference.HERO_W_PX
            val r = (AquaGlassReference.HERO_CORNER_RADIUS_PX * s)
                .coerceAtMost(minOf(w, h) / 2f)
            val edge = (AquaGlassReference.HERO_FRAME_OUTSET_PX * s).coerceAtMost(r / 2.2f)
            // Peak upward excursion of the cubic Bezier crest (~9.7 design px) for top-edge clearance.
            val peakUp = 10f * s
            val hasText = firstRowHeightPx > 0 || metricRowHeightPx != null
            if (!hasText) return AquaGlassCardGeometryPx(w, h, r, edge, h.toFloat(), 0f)
            val isCompact = metricRowHeightPx == null
            val designMinH = (if (isCompact) AquaGlassReference.PANEL_COMPACT_H_PX else AquaGlassReference.PANEL_H_PX) * s
            val topPad = peakUp + (if (isCompact) 22f else 20f) * s
            val bottomPad = (if (isCompact) 18f else 22f) * s
            val rowGapAndRule = if (!isCompact && firstRowHeightPx > 0) 26f * s else 0f
            val content = firstRowHeightPx + (metricRowHeightPx ?: 0) + rowGapAndRule + extraWrapHeightPx
            val rawPanelH = maxOf(designMinH, topPad + content + bottomPad)
            // Allow panel to expand past 0.42H only when accessibility font scaling genuinely needs it.
            val softCap = h * 0.48f
            val panelHeight = rawPanelH.coerceAtMost(maxOf(softCap, h * 0.62f))
            return AquaGlassCardGeometryPx(
                width = w,
                height = h,
                radius = r,
                edge = edge,
                panelTop = h - panelHeight,
                waveAmplitude = peakUp,
                compactPanel = isCompact,
                contentExpanded = rawPanelH > designMinH + 1f,
            )
        }
    }
}
