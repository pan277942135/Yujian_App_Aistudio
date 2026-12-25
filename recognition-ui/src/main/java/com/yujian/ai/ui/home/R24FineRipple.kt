package com.yujian.ai.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Verbatim Kotlin port of frozen R24 HTML `v24FineRippleSample` & `v24FineRipplePaint`
 * (SHA-256 `434f3b7c102d56703b9f62b3fc2b0e7ddc2006ef22e7a87f3e892b9fd8f7a524`).
 *
 * Draws thin paired dark/bright organic water slopes and tiny specular glints on a
 * fully transparent layer — zero opaque bounding box, zero thick white oval tube.
 */
object R24FineRipple {

    private const val TAU = (2.0 * PI).toFloat()
    private const val DESIGN_ANCHOR_REF_D = 86f * 935f / 810f
    private const val SEGMENTS = 100

    data class Ring(
        val radius: Float,
        val light: Float,
        val phase: Float,
        val width: Float = 0.90f,
        val active: Boolean = false,
    )

    data class Sample(
        val rings: List<Ring>,
        val tMs: Float,
    )

    private fun clamp01(x: Float): Float = x.coerceIn(0f, 1f)

    private fun sm(x: Float): Float {
        val c = clamp01(x)
        return c * c * (3f - 2f * c)
    }

    /**
     * Samples the exact R24 ripple ring family for a given elapsed time [ms]:
     * - `kind == "issue"` or `sMs >= 3860f`: empty
     * - `kind == "idle"`: calm double ring (82.5 @ 0.43, 109.5 @ 0.31)
     * - `sMs >= 0f`: formal recognition handoff smoothly fading as fish contour takes ownership
     * - `kind == "capture"` (`sMs < 0f`): two launches within 540ms (0..440ms & 160..540ms),
     *   then gentle 3200ms local refraction during long model wait.
     */
    fun sample(
        ms: Float,
        sMs: Float = -1f,
        kind: String = "capture",
    ): Sample {
        val t = if (ms.isFinite() && ms > 0f) ms else 0f
        if (kind == "issue" || sMs >= 3860f) {
            return Sample(emptyList(), t)
        }
        val rings = ArrayList<Ring>(4)
        fun addRing(radius: Float, light: Float, phase: Float, width: Float = 0.90f, active: Boolean = false) {
            if (light > 0.006f) {
                rings.add(Ring(radius, light, phase, width, active))
            }
        }
        if (kind == "idle") {
            addRing(82.5f, 0.43f, t * 0.001f)
            addRing(109.5f, 0.31f, t * 0.001f + 2.3f)
            return Sample(rings, t)
        }
        if (sMs >= 0f) {
            val gain = (1f - 0.53f * sm(sMs / 720f)) * (1f - sm((sMs - 720f) / 2630f))
            val p = t / 1750f
            addRing(82.5f + 2f * sin(p), 0.30f * gain, p, 0.86f)
            if (sMs < 2300f) {
                addRing(
                    109.5f + 2.1f * sin(p + 0.8f),
                    0.18f * gain * (1f - sm((sMs - 1550f) / 750f)),
                    p + 2.2f,
                    0.78f,
                )
            }
            return Sample(rings, t)
        }
        val rest = 1f - 0.18f * sm(t / 95f) * (1f - sm((t - 420f) / 120f))
        addRing(82.5f, 0.43f * rest, t * 0.001f)
        addRing(109.5f, 0.31f * rest, t * 0.001f + 2.3f)
        for (j in 0 until 2) {
            val birth = if (j == 1) 160f else 0f
            val duration = if (j == 1) 380f else 440f
            if (t <= birth || t >= birth + duration) continue
            val p = clamp01((t - birth) / duration)
            val gain = sm(p / 0.14f) * (1f - sm((p - 0.52f) / 0.48f)) * (if (j == 1) 0.75f else 1f)
            val reach = if (j == 1) 81f else 99f
            val radius = 69f + reach * (1f - (1f - p).pow(1.42f))
            addRing(radius, gain, t * 0.004f + j * 1.72f, 1.24f, active = true)
        }
        if (t >= 540f) {
            val fade = sm((t - 540f) / 220f)
            val p = ((t - 540f) % 3200f) / 3200f
            for (j in 0 until 2) {
                val u = (p + j * 0.5f) % 1f
                val env = sin(PI.toFloat() * u).coerceAtLeast(0f).pow(1.6f)
                addRing(72f + 74f * u, 0.17f * fade * env, t * 0.0017f + j * 2.4f, 0.76f)
            }
        }
        return Sample(rings, t)
    }

    /** Applies R24 boundary fade for route transitions while keeping active launch crests unattenuated. */
    fun withRouteFade(sample: Sample, progress: Float): Sample {
        val p = clamp01(progress)
        val enter = sm(p / 0.08f)
        val exit = 1f - sm((p - 0.88f) / 0.12f)
        val baseMul = enter * exit
        return sample.copy(
            rings = sample.rings.map { r ->
                r.copy(light = r.light * if (r.active) 1f else baseMul)
            },
        )
    }
}

/**
 * Draws the exact R24 fine water ripples centered at [center] for a crystal shutter of
 * artwork box diameter [diameterPx]. Uses pure transparent vector paths + radial glints.
 */
fun DrawScope.drawR24FineRipple(
    center: Offset,
    diameterPx: Float,
    sample: R24FineRipple.Sample,
) {
    if (sample.rings.isEmpty() || diameterPx <= 0f) return
    val k = diameterPx / (86f * 935f / 810f)
    if (!k.isFinite() || k <= 0f) return

    withTransform({
        translate(left = center.x, top = center.y + 11.5f * k)
        scale(scaleX = k, scaleY = k, pivot = Offset.Zero)
    }) {
        val path = Path()
        fun buildRing(rx: Float, ry: Float, phase: Float, dy: Float) {
            path.rewind()
            for (i in 0..100) {
                val a = i * (2.0 * PI).toFloat() / 100f
                val wobble = 1f + 0.010f * sin(a * 3f + phase * 0.8f) + 0.005f * sin(a * 7f - phase * 0.4f)
                val x = rx * wobble * cos(a)
                val y = ry * wobble * sin(a) - 2f * cos(a) + dy
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }

        fun drawGlint(x: Float, y: Float, r: Float, alpha: Float) {
            val a = alpha.coerceIn(0f, 1f)
            if (a <= 0.004f || r <= 0.1f) return
            withTransform({
                translate(left = x, top = y)
                scale(scaleX = 1f, scaleY = 0.23f, pivot = Offset.Zero)
            }) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0f to Color(255, 255, 244, (255 * a).toInt().coerceIn(0, 255)),
                            0.30f to Color(255, 247, 201, (255 * a * 0.42f).toInt().coerceIn(0, 255)),
                            1f to Color(255, 255, 234, 0),
                        ),
                        center = Offset.Zero,
                        radius = r,
                    ),
                    radius = r,
                    center = Offset.Zero,
                )
            }
        }

        sample.rings.forEachIndexed { i, r ->
            val rx = r.radius
            val ry = rx * if (r.active) 0.257f else if (i % 2 == 1) 0.246f else 0.241f
            val a = r.light.coerceIn(0f, 1f)
            val ph = r.phase
            val hot = r.active

            // Paired trough slope on the water plane (never a thick opaque white ring).
            val darkBrush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color(17, 109, 119, 0),
                    0.26f to Color(26, 119, 126, (255 * a * if (hot) 0.61f else 0.33f).toInt().coerceIn(0, 255)),
                    0.62f to Color(12, 99, 110, (255 * a * if (hot) 0.73f else 0.39f).toInt().coerceIn(0, 255)),
                    1f to Color(17, 109, 119, 0),
                ),
                start = Offset(-rx, -ry),
                end = Offset(rx, ry),
            )
            buildRing(rx, ry, ph, if (hot) 1.85f else 1.45f)
            drawPath(path, darkBrush, style = Stroke(width = if (hot) 1.05f else 0.69f))

            if (hot) {
                val shoulder = Brush.linearGradient(
                    colorStops = arrayOf(
                        0f to Color(213, 255, 251, (255 * a * 0.13f).toInt().coerceIn(0, 255)),
                        0.35f to Color(213, 255, 251, 0),
                        0.67f to Color(255, 255, 238, (255 * a * 0.16f).toInt().coerceIn(0, 255)),
                        1f to Color(213, 255, 251, 0),
                    ),
                    start = Offset(-rx, -ry),
                    end = Offset(rx, ry),
                )
                buildRing(rx, ry, ph, -0.15f)
                drawPath(path, shoulder, style = Stroke(width = 3.0f))
            }

            val stops = if (hot) floatArrayOf(0.79f, 0.28f, 1f, 0.34f, 0.73f)
            else floatArrayOf(0.62f, 0.16f, 0.88f, 0.19f, 0.53f)
            val lightBrush = Brush.linearGradient(
                colorStops = Array(stops.size) { j ->
                    (j / 4f) to Color(253, 255, 244, (255 * (stops[j] * a).coerceIn(0f, 1f)).toInt())
                },
                start = Offset(-rx, -ry),
                end = Offset(rx, ry),
            )
            buildRing(rx, ry, ph, 0f)
            drawPath(path, lightBrush, style = Stroke(width = r.width))

            if (hot) {
                val backBrush = Brush.linearGradient(
                    colorStops = arrayOf(
                        0f to Color(239, 255, 255, (255 * a * 0.19f).toInt().coerceIn(0, 255)),
                        0.5f to Color(239, 255, 255, 0),
                        1f to Color(239, 255, 255, (255 * a * 0.18f).toInt().coerceIn(0, 255)),
                    ),
                    start = Offset(-rx, ry),
                    end = Offset(rx, -ry),
                )
                buildRing(rx, ry, ph, -1.25f)
                drawPath(path, backBrush, style = Stroke(width = 0.58f))
            }

            val theta = ph + 0.86f * i
            drawGlint(
                rx * cos(theta),
                ry * sin(theta) - 2f * cos(theta),
                if (hot) 19f + 5f * a else 8f + 8f * a,
                a * if (hot) 0.94f else 0.68f,
            )
            val theta2 = theta + PI.toFloat() * 0.83f
            drawGlint(
                rx * cos(theta2),
                ry * sin(theta2) - 2f * cos(theta2),
                if (hot) 13f else 7f,
                a * if (hot) 0.55f else 0.25f,
            )
        }
    }
}
