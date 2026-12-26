package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Arc distance is clockwise from the top-left top tangent, in R1 artwork pixels. */
internal class WaitGlow(width: Double, height: Double, radius: Double) {
    val scale = (2 * (width + height - 4 * radius) + 2 * PI * radius) / LENGTH
    val top = (width - 2 * radius) / scale
    val side = (height - 2 * radius) / scale
    val arc = PI * radius * .5 / scale
    private val marks = positions(top, side, arc)
    // Shorten both incident tangents together on narrow photos. This preserves C1
    // continuity and keeps the Hermite spline monotone even on panoramas.
    private val speed = DoubleArray(times.size) { i ->
        if (i == 0 || i >= 8) 0.0 else {
            fun ratio(j: Int) = (marks[j + 1] - marks[j]) / (ref[j + 1] - ref[j])
            tangents[i] * minOf(ratio(i - 1), ratio(i))
        }
    }

    data class Light(val hot: Int, val cold: Int, val hotAlpha: Int, val coldAlpha: Int, val arcPx: Double)

    fun lightAt(elapsedMs: Long): Light {
        val ms = elapsedMs.coerceIn(0, 6000).toDouble()
        var j = 1
        while (ms > times[j]) j++
        val i = j - 1
        val dt = times[j] - times[i]
        val t = (ms - times[i]) / dt
        val k = smooth(t)
        val distance = (1 - k) * marks[i] + k * marks[j] +
            dt / 1000.0 * t * (1 - t) * (speed[i] * (1 - t) - speed[j] * t)
        val hot = (2 * (distance % LENGTH)).roundToInt()
        val cold = ((hot + NORM * .5 + 64 * sin(2 * PI * ms / 6000)) % NORM).roundToInt()
        val breath = .93 + .055 * cos((ms - 2220) / 6000 * PI * 4)
        val intensity = smooth(ms / 410) * (1 - smooth((ms - 5150) / 750)) * breath
        return Light(hot, cold, (255 * (.09 + .91 * intensity)).roundToInt(),
            (255 * intensity * (.51 + .11 * sin(ms * .003))).roundToInt(), distance)
    }

    companion object {
        const val LENGTH = 2 * (468 + 930 + PI * 58)
        private val NORM = (2 * LENGTH).roundToInt()
        private val times = intArrayOf(0, 620, 1280, 2220, 2760, 3300, 4110, 5100, 5700, 6000)
        private val tangents = intArrayOf(0, 515, 938, 320, 730, 345, 901, 365, 0, 0)
        private val ref = positions(468.0, 930.0, 29 * PI)
        private fun positions(t: Double, v: Double, a: Double): DoubleArray {
            val start = (LENGTH + t) * .5
            return doubleArrayOf(start, start + t / 2 + a / 2, LENGTH - a - v * .52,
                LENGTH - a / 2, LENGTH + t / 2, LENGTH + t + a / 2,
                LENGTH + t + a + v * .53, LENGTH + t + v + 1.5 * a, LENGTH + start, LENGTH + start)
        }

        fun smooth(x: Double): Double {
            val t = x.coerceIn(0.0, 1.0)
            return t * t * (3 - 2 * t)
        }

        /** The upright photo always fits intact. Never infer a crop from aspect ratio. */
        fun card(stage: ScanProjection): Rect {
            val view = stage.viewport
            val area = view.protection
            if (area.isEmpty) return stage.photo
            val top = maxOf(area.top, view.height * 86f / 1536)
            val bottom = minOf(area.bottom, view.height * 1132f / 1536)
            if (top >= bottom) return stage.photo
            val box = stage.photo
            val factor = minOf(area.width * (584f / 694) / box.width, (bottom - top) / box.height)
            // Pin the limiting dimension before centering to avoid subpixel inset leakage.
            val h = minOf(bottom - top, box.height * factor)
            val y = top + (bottom - top - h) / 2
            return Rect(area.center.x - box.width * factor / 2, y,
                area.center.x + box.width * factor / 2, minOf(bottom, y + h))
        }

        fun radius(box: Rect) = minOf(box.width, box.height) * (58f / 584)
        fun restore(sMs: Long?, reduced: Boolean): Float = when {
            sMs == null -> 0f
            reduced -> 1f
            else -> smooth(sMs / 220.0).toFloat()
        }
    }
}
