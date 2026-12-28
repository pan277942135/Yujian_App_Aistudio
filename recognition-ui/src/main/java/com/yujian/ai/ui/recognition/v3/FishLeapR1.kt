package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Native Compose port of the frozen 「鱼跃成字 R1」 choreography from `Yujian_P2_Kit_02..04`
 * (`reveal.html` lines 740–970), mapped by `-520ms` onto the formal zero-wait 0..6200ms clock:
 *
 *  - Demo 4610ms -> Formal 4090ms: shutter compression & dual rotating charge arcs
 *  - Demo 4850ms -> Formal 4330ms: fracture gleam
 *  - Demo 4930ms -> Formal 4410ms: crystal disassembly & warm flash
 *  - Demo 4980ms -> Formal 4460ms: cyan fish leaps left (`side = -1`)
 *  - Demo 5010ms -> Formal 4490ms: gold fish leaps right (`side = +1`)
 *  - Demo 5370ms -> Formal 4850ms: ink coalesces stroke-by-stroke toward deep teal (#043F46)
 *  - Demo 5950ms -> Formal 5430ms: ink settled with final gold-rim glint
 *  - Demo 6200ms -> Formal 5680ms: handoff starts (5680..6200ms = 520ms)
 */
object FishLeapR1 {
    const val DEMO_TO_FORMAL_SHIFT_MS: Float = 520f

    const val CHARGE_START_MS: Float = 4090f      // 4610 - 520
    const val CHARGE_REBOUND_MS: Float = 4340f    // 4860 - 520
    const val CHARGE_PEAK_MS: Float = 4440f       // 4960 - 520
    const val FRACTURE_START_MS: Float = 4330f    // 4850 - 520
    const val FRACTURE_END_MS: Float = 4570f      // 5090 - 520
    const val FLASH_START_MS: Float = 4360f       // 4880 - 520
    const val FLASH_END_MS: Float = 4610f         // 5130 - 520
    const val SHATTER_START_MS: Float = 4410f     // 4930 - 520
    const val CYAN_FISH_START_MS: Float = 4460f   // 4980 - 520
    const val CYAN_FISH_END_MS: Float = 5090f     // 5610 - 520
    const val GOLD_FISH_START_MS: Float = 4490f   // 5010 - 520
    const val GOLD_FISH_END_MS: Float = 5260f     // 5780 - 520
    const val INK_FORM_START_MS: Float = 4850f    // 5370 - 520
    const val INK_SETTLED_MS: Float = 5430f       // 5950 - 520
    const val GLINT_START_MS: Float = 5190f       // 5710 - 520
    const val GLINT_END_MS: Float = 5510f         // 6030 - 520
    const val HANDOFF_START_MS: Float = 5680f     // 6200 - 520
    const val FORMAL_END_MS: Float = 6200f        // 6720 - 520

    private const val REF_WIDTH = 694f
    private const val TAU = (2.0 * PI).toFloat()

    private val ColorGold = Color(0xFFFFD178)
    private val ColorGoldTrail = Color(0xBAFFB33F)
    private val ColorGoldSoft = Color(0x46EE9723)
    private val ColorGoldRim = Color(0xDAFFDF86)
    private val ColorAqua = Color(0xFF8CFFFF)
    private val ColorAquaTrail = Color(0xBE69FCEC)
    private val ColorAquaSoft = Color(0x3E4EE7E9)
    private val ColorAquaRim = Color(0xDF92FFF0)
    private val ColorCream = Color(0xFFFFFDDC)
    private val ColorInkEye = Color(0xFF144F50)

    internal data class SparkSeed(
        val id: Int,
        val phase: Float,
        val m: Float,
        val f: Float,
        val z: Float,
        val w: Float,
        val b: Float,
        val sg: Float,
    )

    // Deterministic seeded PRNG matching reveal.html spark distribution (266 particles).
    internal val sparks: List<SparkSeed> by lazy {
        var state = 611L
        fun next(): Float {
            state = state * 16807L % 2147483647L
            return (state / 2147483647.0).toFloat()
        }
        List(266) { i ->
            SparkSeed(
                id = i,
                phase = next(),
                m = next(),
                f = next(),
                z = next(),
                w = next(),
                b = next(),
                sg = if (i % 2 == 1) 1f else -1f,
            )
        }
    }

    fun isActive(formalMs: Float): Boolean =
        formalMs in CHARGE_START_MS..HANDOFF_START_MS

    fun smooth(a: Float, b: Float, x: Float): Float {
        if (b <= a) return if (x >= b) 1f else 0f
        val u = ((x - a) / (b - a)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    fun range(a: Float, b: Float, x: Float): Float =
        if (b <= a) 0f else ((x - a) / (b - a)).coerceIn(0f, 1f)

    fun bell(a: Float, b: Float, c: Float, d: Float, x: Float): Float =
        smooth(a, b, x) * (1f - smooth(c, d, x))

    /** Exact shutter press-and-rebound curve from reveal.html (`1 - 0.123*load + 0.235*charge`). */
    fun shutterChargeScale(formalMs: Float): Float {
        val load = smooth(CHARGE_START_MS, CHARGE_REBOUND_MS, formalMs)
        val charge = smooth(CHARGE_REBOUND_MS, CHARGE_PEAK_MS, formalMs)
        return 1f - 0.123f * load + 0.235f * charge
    }

    /** Normalized Bezier point for cyan (`side = -1`) or gold (`side = +1`) leaping fish. */
    fun fishBezierPoint(
        origin: Offset,
        target: Offset,
        side: Float,
        u: Float,
        scale: Float,
    ): Offset {
        val v = u.coerceIn(0f, 1f)
        val b = 1f - v
        val hot = side > 0f
        val c1x = origin.x + side * 340f * scale
        val c2x = origin.x + side * 348f * scale
        val c1y = origin.y + (if (hot) 35f else 14f) * scale
        val c2y = origin.y + (if (hot) -596f else -486f) * scale
        val startY = origin.y + 9f * scale
        val x = b * b * b * origin.x + 3f * v * b * b * c1x + 3f * v * v * b * c2x + v * v * v * target.x
        val y = b * b * b * startY + 3f * v * b * b * c1y + 3f * v * v * b * c2y + v * v * v * target.y
        return Offset(x, y)
    }

    /** Render the complete 「鱼跃成字 R1」 overlay anchored to `opticalCenter` and `inkCenter`. */
    fun draw(
        scope: DrawScope,
        formalMs: Float,
        opticalCenter: Offset,
        shutterRadiusPx: Float,
        inkCenter: Offset,
        inkWidthPx: Float,
        inkHeightPx: Float,
        targets: List<Triple<Float,Float,Float>>,
    ) {
        if (!isActive(formalMs) || shutterRadiusPx <= 1f) return
        val s = (scope.size.width / REF_WIDTH).coerceIn(0.6f, 2.2f)
        if (targets.isEmpty()) return
        fun point(p: Triple<Float,Float,Float>) = inkCenter + Offset(p.first * inkWidthPx, p.second * inkHeightPx)
        val press = shutterChargeScale(formalMs)

        // 1. Expanding elliptical water rings under opticalCenter (Demo 4930..5801 -> Formal 4410..5281).
        for (i in 0..1) {
            val start = SHATTER_START_MS + i * 116f
            val end = 5130f + i * 151f
            val z = range(start, end, formalMs)
            val amp = bell(0f, 0.23f, 0.6f, 1f, z)
            if (amp > 0.005f) {
                val r = (35f + 370f * (1f - (1f - z) * (1f - z))) * s
                val ry = r * (0.25f - i * 0.034f)
                val topLeft = Offset(opticalCenter.x - r, opticalCenter.y + 9f * s - ry)
                val ovalSize = Size(r * 2f, ry * 2f)
                scope.drawOval(
                    color = Color(0x421F9893).copy(alpha = 0.26f * amp),
                    topLeft = topLeft,
                    size = ovalSize,
                    style = Stroke(width = 7f * s),
                )
                scope.drawOval(
                    color = Color(0x9098FFEB).copy(alpha = 0.48f * amp),
                    topLeft = topLeft,
                    size = ovalSize,
                    style = Stroke(width = 2.6f * s),
                )
            }
        }

        // 2. Shutter charge halo & dual rotating arcs (Formal 4090..4540ms).
        val power = bell(4110f, 4410f, 4480f, 4620f, formalMs)
        if (power > 0.01f) {
            val haloR = 203f * s
            scope.drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x58FFE684), Color(0x5558FFE6), Color.Transparent),
                    center = opticalCenter,
                    radius = haloR,
                ),
                radius = haloR,
                center = opticalCenter,
                alpha = 0.72f * power,
                blendMode = BlendMode.Screen,
            )
        }
        val strong = bell(4140f, 4350f, 4455f, 4540f, formalMs)
        if (strong > 0.01f) {
            val orbitR = shutterRadiusPx * press * 1.02f
            for (d in 0..1) {
                val baseAngle = (formalMs - 4160f) * 0.011f + PI.toFloat() * d
                val col = if (d == 0) ColorGold else ColorAqua
                val p = Path()
                for (step in 0..24) {
                    val u = -1f + step / 24f
                    val a = baseAngle + u * 2.5f
                    val pt = Offset(opticalCenter.x + cos(a) * orbitR, opticalCenter.y + sin(a) * orbitR)
                    if (step == 0) p.moveTo(pt.x, pt.y) else p.lineTo(pt.x, pt.y)
                }
                scope.drawPath(
                    path = p,
                    color = Color(0x67FFE684),
                    alpha = strong * 0.7f,
                    style = Stroke(width = 10f * s, cap = StrokeCap.Round),
                )
                scope.drawPath(
                    path = p,
                    color = col,
                    alpha = strong,
                    style = Stroke(width = 3.8f * s, cap = StrokeCap.Round),
                )
                scope.drawPath(
                    path = p,
                    color = Color.White,
                    alpha = strong,
                    style = Stroke(width = 1.8f * s, cap = StrokeCap.Round),
                )
                val head = Offset(
                    opticalCenter.x + cos(baseAngle) * orbitR,
                    opticalCenter.y + sin(baseAngle) * orbitR,
                )
                drawStarFlare(scope, head, (22f - 5f * d) * s, d == 0, baseAngle, strong)
            }
        }

        // 3. Fracture gleam ring right before shatter (Formal 4330..4570ms).
        val fracture = bell(FRACTURE_START_MS, 4430f, 4470f, FRACTURE_END_MS, formalMs)
        if (fracture > 0.01f) {
            scope.drawCircle(
                color = ColorGold.copy(alpha = 0.65f * fracture),
                radius = shutterRadiusPx * press,
                center = opticalCenter,
                style = Stroke(width = (3f + 4f * fracture) * s),
            )
        }

        // 4. Warm gold shatter flash (Formal 4360..4610ms).
        val flash = bell(FLASH_START_MS, 4440f, 4460f, FLASH_END_MS, formalMs)
        if (flash > 0.01f) {
            scope.drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFF3BA), Color(0xCCFFBD50), Color.Transparent),
                    center = opticalCenter,
                    radius = 155f * s,
                ),
                radius = 155f * s,
                center = opticalCenter,
                alpha = 0.85f * flash,
                blendMode = BlendMode.Plus,
            )
            scope.withTransform({
                translate(opticalCenter.x, opticalCenter.y)
                rotate(-3.7f, Offset.Zero)
                scale(1f, 0.057f, Offset.Zero)
            }) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xE8FFE89C), Color.Transparent),
                        center = Offset.Zero,
                        radius = 332f * s,
                    ),
                    radius = 332f * s,
                    center = Offset.Zero,
                    alpha = 0.85f * flash,
                    blendMode = BlendMode.Plus,
                )
            }
            drawStarFlare(scope, opticalCenter, 52f * flash * s, true, -0.11f, flash)
        }

        // 5. Converging droplet spray from shutter into the ink name box (Formal 4410..5355ms).
        val halfInkW = max(inkWidthPx * 0.48f, 60f * s)
        val halfInkH = max(inkHeightPx * 0.42f, 20f * s)
        if (formalMs in SHATTER_START_MS..5355f) {
            for (j in sparks) {
                val start = SHATTER_START_MS + 132f * j.m
                val target = targets[(((j.id + .5) * .6180339 % 1) * targets.size).toInt()]
                val end = target.third
                val v = range(start, end, formalMs)
                if (v <= 0f || v >= 1f) continue
                val hot = j.id % 3 != 0
                val show = bell(0f, 0.13f, 0.89f, 1f, v)
                val sx = opticalCenter.x + cos(j.phase * TAU) * 46f * s
                val sy = opticalCenter.y + sin(j.phase * TAU) * 47f * s
                val ex = point(target).x
                val ey = point(target).y
                val h = sin(PI.toFloat() * v)
                val vx = (1f - v) * (1f - v) * v * 5.94f
                val sidePush = j.sg * (24f + j.b.pow(0.6f) * 237f) * s
                val x = mix(sx, ex, smooth(0.17f, 0.99f, v)) + sidePush * vx + 16f * s * h * cos(2f * j.phase + v * TAU)
                val y = mix(sy, ey, smooth(0.16f, 1f, v)) - (j.w.pow(0.83f) * 378f - 109f) * s * h * (0.85f + 0.38f * (1f - v))
                val r = (0.76f + 2.8f * j.z * j.z + (if (j.id % 22 == 1) 4f else 0f)) * s * show
                val shine = 0.7f + 0.3f * cos(21f * v + j.f * 15f)
                val alpha = (show * shine).coerceIn(0f, 1f)
                if (j.id % 24 == 1) {
                    drawStarFlare(scope, Offset(x, y), 3.1f * r, hot, j.phase + v * 4f, alpha)
                } else {
                    scope.drawCircle(
                        color = if (hot) Color(0xFFFFE69C) else Color(0xFFEAFFFF),
                        radius = r,
                        center = Offset(x, y),
                        alpha = alpha,
                    )
                }
            }
        }

        // 6. Dual articulated fish leap (Cyan left at 4460..5090ms, Gold right at 4490..5260ms).
        val leftTarget = point(targets.first())
        val rightTarget = point(targets.last())
        drawLeapingFish(scope, formalMs, opticalCenter, leftTarget, -1f, CYAN_FISH_START_MS, CYAN_FISH_END_MS, s)
        drawLeapingFish(scope, formalMs, opticalCenter, rightTarget, 1f, GOLD_FISH_START_MS, GOLD_FISH_END_MS, s)

        // 7. Final gold-rim glint and elliptical ring as ink settles (Formal 5190..5540ms).
        val glint = bell(GLINT_START_MS, 5285f, 5310f, GLINT_END_MS, formalMs)
        if (glint > 0.01f) {
            val gp = Offset(inkCenter.x + halfInkW * 0.92f, inkCenter.y + halfInkH * 0.12f)
            scope.drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xBBFFC447), Color.Transparent),
                    center = gp,
                    radius = 57f * s,
                ),
                radius = 57f * s,
                center = gp,
                alpha = 0.73f * glint,
                blendMode = BlendMode.Screen,
            )
            drawStarFlare(scope, gp, glint * 23f * s, true, 0.12f, glint)
            val rx = smooth(5230f, 5540f, formalMs) * 138f * s
            if (rx > 1f) {
                scope.drawOval(
                    color = Color(0xCCFFFEE3).copy(alpha = glint),
                    topLeft = Offset(gp.x - rx, gp.y + 5f * s - rx * 0.21f),
                    size = Size(rx * 2f, rx * 0.42f),
                    style = Stroke(width = 1.3f * s),
                )
            }
        }
    }

    private fun drawLeapingFish(
        scope: DrawScope,
        formalMs: Float,
        origin: Offset,
        target: Offset,
        side: Float,
        fromMs: Float,
        toMs: Float,
        s: Float,
    ) {
        val hot = side > 0f
        val p = range(fromMs, toMs, formalMs)
        if (p <= 0f || formalMs > toMs + 120f) return
        val opacity = bell(fromMs, fromMs + 85f, toMs - 52f, toMs + 119f, formalMs)
        if (opacity <= 0.005f) return

        val lo = max(0f, p - 0.56f + range(toMs - 75f, toMs + 120f, formalMs) * 0.56f)
        val at = fishBezierPoint(origin, target, side, p, s)
        val pre = fishBezierPoint(origin, target, side, (p - 0.008f).coerceAtLeast(0f), s)
        val angleRad = atan2(at.y - pre.y, at.x - pre.x)
        val len = bell(0.01f, 0.27f, 0.62f, 1f, p) * (if (hot) 102f else 89f) * s

        // Multi-layer luminous wake trail.
        val outerPath = buildTrailPath(origin, target, side, lo, p, s, 0f)
        scope.drawPath(
            path = outerPath,
            color = if (hot) ColorGoldSoft else ColorAquaSoft,
            alpha = opacity,
            style = Stroke(width = 24f * s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        scope.drawPath(
            path = outerPath,
            color = if (hot) ColorGoldTrail else ColorAquaTrail,
            alpha = opacity,
            style = Stroke(width = 8.5f * s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        scope.drawPath(
            path = outerPath,
            color = ColorCream,
            alpha = opacity,
            style = Stroke(width = 2.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        val rimPath = buildTrailPath(origin, target, side, lo, p, s, 16f * s)
        scope.drawPath(
            path = rimPath,
            color = if (hot) ColorGoldRim else ColorAquaRim,
            alpha = opacity * 0.85f,
            style = Stroke(width = 1.3f * s, cap = StrokeCap.Round),
        )

        // Trailing shimmer dots along the wake (79 deterministic sparks per fish).
        for (i in 0 until min(79, sparks.size)) {
            val j = sparks[i]
            val u = mix(lo, p, j.w)
            val pt = fishBezierPoint(origin, target, side, u, s)
            val spread = (1f - j.w) * (j.b - 0.5f) * 76f * s
            val sx = pt.x + spread * sin(j.m * 19f + formalMs * 0.003f)
            val sy = pt.y + spread * cos(j.m * 19f + formalMs * 0.003f)
            val r = (sin(PI.toFloat() * j.w).coerceAtLeast(0f).pow(0.65f)) * (0.6f + j.f * j.f * j.f * 2.2f) * s
            if (i % 17 == 2) {
                drawStarFlare(scope, Offset(sx, sy), r * 4.5f, hot, formalMs * 0.002f + i, opacity)
            } else {
                scope.drawCircle(
                    color = if (hot) Color(0xFFFFF2B9) else Color(0xFFD7FFF6),
                    radius = r,
                    center = Offset(sx, sy),
                    alpha = opacity,
                )
            }
        }

        // Glow behind leaping fish body.
        scope.drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(if (hot) Color(0xCCFA9F15) else Color(0xCC24DBCD), Color.Transparent),
                center = at,
                radius = 58f * s,
            ),
            radius = 58f * s,
            center = at,
            alpha = 0.82f * opacity,
            blendMode = BlendMode.Screen,
        )

        // Slender articulated fish body (`dart` from reveal.html lines 784–801).
        val bodyScale = len / 100f
        if (bodyScale > 0.02f) {
            val whip = sin(formalMs * 0.029f + side) * 8f
            val tail = whip + sin(formalMs * 0.038f) * 4f
            scope.withTransform({
                translate(at.x, at.y)
                rotate(angleRad * 180f / PI.toFloat(), Offset.Zero)
                scale(bodyScale, if (hot) bodyScale else -bodyScale, Offset.Zero)
            }) {
                val finColor = (if (hot) Color(0xBBFFDC7C) else Color(0xC7A3FCF6)).copy(alpha = opacity)
                val bodyBrush = Brush.linearGradient(
                    colors = if (hot) {
                        listOf(Color(0xFFFFFDD6), Color(0xFFFBE4A0), Color(0xFFDA8B1F), Color(0xFFFBD36A), Color(0xFFFFFFF5))
                    } else {
                        listOf(Color(0xFFFCFFFD), Color(0xFF9BFDF3), Color(0xFF058E9A), Color(0xFF4BEFE2), Color(0xFFFFFDE6))
                    },
                    start = Offset(-18f, -12f),
                    end = Offset(-17f, 12f),
                )

                val tailPath = Path().apply {
                    moveTo(-38f, whip)
                    quadraticTo(-50f, tail - 4f, -63f, tail - 15f)
                    quadraticTo(-61f, tail - 4f, -53f, tail)
                    quadraticTo(-60f, tail + 5f, -66f, tail + 16f)
                    quadraticTo(-49f, tail + 6f, -38f, whip + 3f)
                    close()
                }
                drawPath(tailPath, finColor)
                drawPath(tailPath, Color(0xFFFFF9D4), alpha = opacity, style = Stroke(width = 0.9f))

                val dorsalPath = Path().apply {
                    moveTo(7f, -8f)
                    quadraticTo(-2f, -19f, -23f, -18f)
                    quadraticTo(-14f, -13f, -23f, -7f)
                    close()
                    moveTo(-13f, 8f)
                    quadraticTo(-20f, 17f, -28f, 14f)
                    lineTo(-21f, 8f)
                    close()
                }
                drawPath(dorsalPath, finColor)

                val bodyPath = Path().apply {
                    moveTo(36f, 0f)
                    cubicTo(26f, -11f, 6f, -17f, -12f, -9f)
                    quadraticTo(-34f, whip - 1f, -43f, whip - 1f)
                    lineTo(-43f, whip + 2f)
                    cubicTo(-21f, whip - 1f, -11f, 15f, 12f, 10f)
                    quadraticTo(28f, 8f, 36f, 0f)
                    close()
                }
                drawPath(bodyPath, brush = bodyBrush, alpha = opacity)
                drawPath(bodyPath, color = Color(0xFFFFFDD6), alpha = opacity, style = Stroke(width = 1.2f))

                // Eye + specular glint.
                drawCircle(ColorInkEye, radius = 2.0f, center = Offset(22f, -2f), alpha = opacity)
                drawCircle(Color.White, radius = 0.8f, center = Offset(22.7f, -2.4f), alpha = opacity)
                for (i in 0..6) {
                    drawCircle(
                        color = Color.White,
                        radius = 0.85f,
                        center = Offset(-17f + i * 4f, -3f + 2f * sin(i.toFloat())),
                        alpha = 0.78f * opacity,
                    )
                }
            }
        }
        drawStarFlare(
            scope = scope,
            center = Offset(at.x + cos(angleRad) * len * 0.23f, at.y + sin(angleRad) * len * 0.23f),
            radius = (6f + 8f * (0.5f + 0.5f * sin(formalMs * 0.027f))) * s,
            hot = hot,
            angleRad = angleRad,
            alpha = opacity,
        )
    }

    private fun buildTrailPath(
        origin: Offset,
        target: Offset,
        side: Float,
        lo: Float,
        hi: Float,
        s: Float,
        lateralOffset: Float,
    ): Path {
        val path = Path()
        val steps = 28
        for (i in 0..steps) {
            val v = i.toFloat() / steps
            val u = mix(lo, hi, v)
            val pt = fishBezierPoint(origin, target, side, u, s)
            if (lateralOffset == 0f) {
                if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
            } else {
                val pt2 = fishBezierPoint(origin, target, side, (u + 0.004f).coerceAtMost(1f), s)
                val dx = pt2.x - pt.x
                val dy = pt2.y - pt.y
                val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                val off = lateralOffset * sin(PI.toFloat() * v)
                val px = pt.x + (-dy / d) * off
                val py = pt.y + (dx / d) * off
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
        }
        return path
    }

    private fun drawStarFlare(
        scope: DrawScope,
        center: Offset,
        radius: Float,
        hot: Boolean,
        angleRad: Float,
        alpha: Float,
    ) {
        if (radius <= 0.5f || alpha <= 0.01f) return
        val col = if (hot) Color(0xFFFFE493) else Color(0xFFA8FFF8)
        scope.rotate(angleRad * 180f / PI.toFloat(), center) {
            val star = Path().apply {
                moveTo(center.x, center.y - radius)
                quadraticTo(center.x, center.y, center.x + radius, center.y)
                quadraticTo(center.x, center.y, center.x, center.y + radius)
                quadraticTo(center.x, center.y, center.x - radius, center.y)
                quadraticTo(center.x, center.y, center.x, center.y - radius)
                close()
            }
            drawPath(star, color = col, alpha = alpha * 0.85f, blendMode = BlendMode.Plus)
            drawCircle(Color.White, radius = radius * 0.2f, center = center, alpha = alpha)
        }
    }

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
