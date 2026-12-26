package com.yujian.ai.ui.recorddate

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Pure dp / ms math engine matching the frozen RecordCalendar R3 reference
 * (`tools/R3Motion.java` and `Motion.md`). Zero Android / Compose dependencies.
 */
object RecordCalendarR3Math {

    data class CurlFrame(
        val h: Double,
        val frontH: Double,
        val left: Double,
        val right: Double,
        val backTop: Double,
        val skewDeg: Double,
        val scaleX: Double,
        val opacity: Double,
        val radiusL: Double,
        val radiusR: Double,
        val shadowY: Double,
        val blur: Double,
        val shadowAlpha: Double,
    )

    data class PileDrop(
        val u: Double,
        val opacity: Double,
        val dy: Double,
        val scale: Double,
        val deg: Double,
    )

    data class PileTransform(
        val alpha: Double,
        val dyDp: Double,
        val scale: Double,
        val deg: Double,
    )

    data class FanTransform(
        val dyDp: Double,
        val extraDeg: Double,
        val alpha: Double,
    )

    data class RevealTransform(
        val alpha: Double,
        val dyDp: Double,
    )

    data class GalleryTransform(
        val progress: Double,
        val alpha: Double,
    )

    data class Metrics(
        val horizontalMarginDp: Float,
        val paperHeightDp: Float,
        val paperCornerDp: Float,
        val headerHeightDp: Float,
        val headerTitleSp: Float,
        val weekdayHeightDp: Float,
        val statsHeightDp: Float,
        val capsuleGapDp: Float,
        val capsuleHeightDp: Float,
        val capsuleCornerDp: Float,
        val avatarSizeDp: Float,
        val showAvatar: Boolean,
        val isCompactWidth: Boolean,
        val isNarrow344: Boolean,
        val isUltraNarrow335: Boolean,
        val showRingCount: Int = 12,
        val segmentWidthDp: Float = 91f,
        val segmentHeightDp: Float = 32f,
    ) {
        fun photoSizeDp(paperWidthDp: Float, rowCount: Int): Float {
            val availH = (paperHeightDp - 122f).coerceAtLeast(180f)
            return if (rowCount >= 6) {
                minOf(0.0865f * paperWidthDp, availH / 6f - 21f, 34f).coerceAtLeast(22f)
            } else {
                minOf(0.0895f * paperWidthDp, availH / 5f - 24f, 38f).coerceAtLeast(24f)
            }
        }
    }

    private val PILE_TILT_TABLE = intArrayOf(-10, 6, -7, 10, -6, 5, -9, 6, 9, -5)

    fun unit(v: Double): Double = max(0.0, min(v, 1.0))

    fun dragProgress(signedDp: Double): Double = min(0.99, unit(signedDp / 300.0))

    fun shouldCommitCurl(from: Double, elapsedMs: Long, cancel: Boolean): Boolean =
        !cancel && (from > 0.33 || (from > 0.10 && elapsedMs < 280L))

    fun settleDurationMs(from: Double, ok: Boolean): Double =
        max(150.0, 730.0 * abs((if (ok) 1.0 else 0.0) - from))

    fun settleProgress(from: Double, ok: Boolean, elapsedMs: Double): Double {
        val k = unit(elapsedMs / settleDurationMs(from, ok))
        val eased = if (from == 0.0) k * k * (3.0 - 2.0 * k) else 1.0 - (1.0 - k) * (1.0 - k)
        return from + ((if (ok) 1.0 else 0.0) - from) * eased
    }

    fun evaluateCurlFrame(
        t: Double,
        reverse: Boolean,
        oldH: Double,
        newH: Double,
    ): CurlFrame {
        val ct = unit(t)
        val p = if (reverse) 1.0 - ct else ct
        val f = if (reverse) newH else oldH
        val h = oldH + (newH - oldH) * ct
        val q = min(1.0, p / 0.71)
        val b = f * (1.0 - q * q * (2.0 - q))
        val w = sin(PI * q)
        val top = if (p < 0.71) {
            b - 0.45 * f * sin(q * PI * 0.5)
        } else {
            -0.45 * f * ((1.0 - p) / 0.29).pow(1.65)
        }
        return CurlFrame(
            h = h,
            frontH = f,
            left = b - 1.0,
            right = b - 10.0 * w - 1.0,
            backTop = top,
            skewDeg = -10.0 * w / 6.25,
            scaleX = 1.0 + 0.025 * w,
            opacity = min(1.0, min(p * 28.0, (1.0 - p) * 18.0)),
            radiusL = 12.0 + 7.0 * w,
            radiusR = 12.0 + 5.0 * w,
            shadowY = 3.0 + 10.0 * w,
            blur = 4.0 + 14.0 * w,
            shadowAlpha = 0.14 + 0.16 * w,
        )
    }

    fun evaluatePileDrop(
        t: Double,
        reverse: Boolean,
        count: Int,
        i: Int,
    ): PileDrop {
        require(count > 0 && i in 0 until count) { "Invalid pile drop index $i for count $count" }
        val order = if (reverse) i else count - 1 - i
        val u = unit((t - 0.39 - 0.23 * order / max(1, count - 1)) / 0.36)
        val k = 1.0 - u
        val v = 1.0 - 2.4 * k * k * k + 1.4 * k * k
        return PileDrop(
            u = u,
            opacity = min(1.0, u * 2.5),
            dy = -14.0 * k * k,
            scale = 0.29 + 0.71 * v,
            deg = (if (i % 2 == 1) 15.0 else -15.0) * k * k,
        )
    }

    /** Deterministic tilt in degrees for the front photo of a date pile. */
    fun pileTiltDeg(month1: Int, day: Int): Int {
        val raw = (day + (month1 - 1) * 3) % 10
        val idx = if (raw < 0) raw + 10 else raw
        return PILE_TILT_TABLE[idx]
    }

    /** First entry landing animation: delay min(250, 24*i)ms, 350ms, cubic-bezier(.2,.7,.2,1). */
    fun evaluateEntryLanding(index: Int, elapsedMs: Double): PileTransform {
        val delay = min(250.0, 24.0 * index.coerceAtLeast(0))
        val local = elapsedMs - delay
        if (local <= 0.0) {
            return PileTransform(alpha = 0.0, dyDp = -12.0, scale = 0.25, deg = -12.0)
        }
        val raw = unit(local / 350.0)
        val e = cubicBezierY(raw, 0.2, 0.7, 0.2, 1.0)
        val alpha: Double
        val dy: Double
        val scale: Double
        val deg: Double
        if (e <= 0.64) {
            val f = e / 0.64
            alpha = lerp(0.0, 1.0, f)
            dy = lerp(-12.0, 0.0, f)
            scale = lerp(0.25, 1.08, f)
            deg = lerp(-12.0, 0.0, f)
        } else {
            val f = (e - 0.64) / 0.36
            alpha = 1.0
            dy = 0.0
            scale = lerp(1.08, 1.0, f)
            deg = 0.0
        }
        return PileTransform(alpha = alpha.coerceIn(0.0, 1.0), dyDp = dy, scale = scale, deg = deg)
    }

    /** Envelope fan animation after entry or flip commit: delay 50*j ms, 460ms, (.2,.7,.2,1). */
    fun evaluateEnvelopeFan(index: Int, elapsedMs: Double): FanTransform {
        val delay = 50.0 * index.coerceAtLeast(0)
        val local = elapsedMs - delay
        if (local <= 0.0) {
            return FanTransform(dyDp = 64.0, extraDeg = (1 - index) * 17.0, alpha = 0.0)
        }
        val raw = unit(local / 460.0)
        val e = cubicBezierY(raw, 0.2, 0.7, 0.2, 1.0)
        val dy = if (e <= 0.72) {
            lerp(64.0, -3.0, e / 0.72)
        } else {
            lerp(-3.0, 0.0, (e - 0.72) / 0.28)
        }
        return FanTransform(
            dyDp = dy,
            extraDeg = lerp((1 - index) * 17.0, 0.0, e),
            alpha = min(1.0, raw * 6.0),
        )
    }

    /** Top stats / ranking / peak text reveal: delay 12*idx ms, 350ms, alpha .1->1, y +7->0. */
    fun evaluateStatReveal(index: Int, elapsedMs: Double): RevealTransform {
        val delay = 12.0 * index.coerceAtLeast(0)
        val local = elapsedMs - delay
        if (local <= 0.0) {
            return RevealTransform(alpha = 0.1, dyDp = 7.0)
        }
        val raw = unit(local / 350.0)
        val e = cubicBezierY(raw, 0.2, 0.7, 0.2, 1.0)
        return RevealTransform(
            alpha = lerp(0.1, 1.0, e),
            dyDp = lerp(7.0, 0.0, e),
        )
    }

    fun evaluateGalleryOpen(elapsedMs: Double, durationMs: Double = 350.0): GalleryTransform {
        val raw = unit(elapsedMs / durationMs)
        val e = cubicBezierY(raw, 0.18, 0.82, 0.18, 1.0)
        return GalleryTransform(progress = e, alpha = lerp(0.3, 1.0, e))
    }

    fun evaluateGalleryClose(elapsedMs: Double, durationMs: Double = 215.0): GalleryTransform {
        val raw = unit(elapsedMs / durationMs)
        val e = cubicBezierY(raw, 0.42, 0.0, 1.0, 1.0)
        return GalleryTransform(progress = 1.0 - e, alpha = lerp(1.0, 0.3, e))
    }

    fun evaluateGalleryStep(elapsedMs: Double, durationMs: Double = 315.0): GalleryTransform {
        val raw = unit(elapsedMs / durationMs)
        val e = cubicBezierY(raw, 0.16, 0.78, 0.24, 1.0)
        return GalleryTransform(progress = e, alpha = lerp(0.1, 1.0, e))
    }

    /** Exact CSS cubic-bezier(x1,y1,x2,y2) evaluator using Newton-Raphson with bisection fallback. */
    fun cubicBezierY(x: Double, x1: Double, y1: Double, x2: Double, y2: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        var lo = 0.0
        var hi = 1.0
        var u = x
        repeat(8) {
            val bx = bezierCoord(u, x1, x2) - x
            if (abs(bx) < 1e-6) return bezierCoord(u, y1, y2)
            val dx = bezierDeriv(u, x1, x2)
            if (abs(dx) < 1e-6) return@repeat
            val next = u - bx / dx
            if (next in lo..hi) {
                u = next
            } else {
                u = 0.5 * (lo + hi)
            }
            if (bx < 0.0) lo = max(lo, u) else hi = min(hi, u)
        }
        repeat(16) {
            val mid = 0.5 * (lo + hi)
            val bx = bezierCoord(mid, x1, x2)
            if (abs(bx - x) < 1e-6) return bezierCoord(mid, y1, y2)
            if (bx < x) lo = mid else hi = mid
        }
        return bezierCoord(0.5 * (lo + hi), y1, y2)
    }

    private fun bezierCoord(u: Double, p1: Double, p2: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * u * p1 + 3.0 * inv * u * u * p2 + u * u * u
    }

    private fun bezierDeriv(u: Double, p1: Double, p2: Double): Double {
        val inv = 1.0 - u
        return 3.0 * inv * inv * p1 + 6.0 * inv * u * (p2 - p1) + 3.0 * u * u * (1.0 - p2)
    }

    private fun lerp(a: Double, b: Double, f: Double): Double = a + (b - a) * f

    fun resolveMetrics(widthDp: Float, heightDp: Float): Metrics {
        val compactW = widthDp <= 370f
        val narrow344 = widthDp <= 344f
        val ultraNarrow335 = widthDp <= 335f
        val hMargin = if (compactW) 10f else 16f
        val paperH = when {
            heightDp <= 700f -> 355f
            heightDp <= 750f -> (heightDp * 0.485f).coerceIn(355f, 385f)
            else -> (heightDp * 0.495f).coerceIn(370f, 448f)
        }
        val capsuleH = when {
            heightDp <= 700f -> 148f
            heightDp <= 750f -> 154f
            else -> (heightDp * 0.205f).coerceIn(158f, 185f)
        }
        val capsuleGap = when {
            heightDp <= 700f -> 16f
            heightDp <= 750f -> 20f
            heightDp <= 810f -> 22f
            else -> 27f
        }
        val statsH = if (heightDp <= 750f) 72f else 82f
        val headerH = if (compactW) 58f else 62f
        val headerTitleSp = if (compactW) 16f else 20f
        val avatarDp = when {
            ultraNarrow335 -> 0f
            compactW -> 19f
            else -> 24f
        }
        val segW = if (compactW) 80f else 91f
        val segH = if (compactW) 30f else 32f
        return Metrics(
            horizontalMarginDp = hMargin,
            paperHeightDp = paperH,
            paperCornerDp = 21f,
            headerHeightDp = headerH,
            headerTitleSp = headerTitleSp,
            weekdayHeightDp = 29f,
            statsHeightDp = statsH,
            capsuleGapDp = capsuleGap,
            capsuleHeightDp = capsuleH,
            capsuleCornerDp = 25f,
            avatarSizeDp = avatarDp,
            showAvatar = !ultraNarrow335,
            isCompactWidth = compactW,
            isNarrow344 = narrow344,
            isUltraNarrow335 = ultraNarrow335,
            segmentWidthDp = segW,
            segmentHeightDp = segH,
        )
    }
}
