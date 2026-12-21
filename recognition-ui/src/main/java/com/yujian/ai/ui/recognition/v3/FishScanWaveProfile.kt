package com.yujian.ai.ui.recognition.v3

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/**
 * K06 water-retreat optics (spec V1.1 §2–§4), as pure functions of the S-relative clock.
 *
 * The window is fixed at 280ms (S+960 … S+1240). The table below is the authored progression of the
 * normalized propagation coordinate R — it is *not* a screen percentage: R only says how far the
 * front has travelled along the distance field, so a fish close to one edge finishes earlier there
 * than in the middle, exactly as the design lab shows.
 *
 * Nothing here allocates, samples pixels or touches the canvas: the overlay asks for R, the crest
 * gain and the band width once per frame, and the same numbers are logged as receipts.
 */
object FishScanWaveProfile {

    /** S+960 … S+1240. */
    const val WINDOW_START_MS = 960f
    const val WINDOW_END_MS = 1240f
    const val WINDOW_MS = WINDOW_END_MS - WINDOW_START_MS

    /** R node per authored keyframe (window-relative ms, R). */
    private val RAMP = floatArrayOf(
        0f, -0.040f,
        40f, 0.012f,
        100f, 0.058f,
        160f, 0.118f,
        170f, 0.130f,
        200f, 0.190f,
        240f, 0.280f,
        280f, 0.390f,
    )

    /** L is capped well below 0.34 by the compression curve; R=0.39 therefore always finishes. */
    const val L_CAP = 0.34f

    /** Normalized R, clamped to the authored window. */
    fun phaseR(elapsedMs: Float): Float = rampAt(elapsedMs)

    /** 0..1 progress through the 280ms window (for stage progress / receipts only). */
    fun windowProgress(elapsedMs: Float): Float =
        ((elapsedMs - WINDOW_START_MS) / WINDOW_MS).coerceIn(0f, 1f)

    /**
     * Crest brightness envelope (§3.2): it ramps in over 45ms, holds, and is gone by 1220ms so the
     * last 20ms read as clean water instead of a white line being switched off.
     */
    fun crestGain(elapsedMs: Float): Float {
        val rise = smoothstep(960f, 1005f, elapsedMs)
        val fall = 1f - smoothstep(1150f, 1220f, elapsedMs)
        return (rise * fall).coerceIn(0f, 1f)
    }

    /** Half width of the two-layer mix; it widens as R grows but slower than R itself. */
    fun halfWidth(r: Float): Float = 0.031f + 0.015f * smoothstep(0.17f, 0.30f, r)

    /** Reveal weight of the *new* scene at a pixel whose propagation coordinate is [l]. */
    fun revealAt(l: Float, r: Float, bandHalfWidth: Float = halfWidth(r)): Float {
        val q = l - r
        return 1f - smoothstep(-bandHalfWidth, bandHalfWidth, q)
    }

    /** Environment weight of the original photo at the same pixel. */
    fun environmentWeightAt(l: Float, r: Float, edgeAlpha: Float = 1f): Float =
        edgeAlpha * (1f - revealAt(l, r))

    /** R → fraction of the cover radius, so the front can actually leave the viewport. */
    fun radiusFraction(r: Float): Float = (r / L_CAP).coerceIn(-0.2f, 1.35f)

    /** Refraction displacement in viewport pixels, 841px authoring basis (§4). */
    fun refractionPx(viewportWidth: Float, gain: Float): Float =
        viewportWidth * (8f / 841f) * gain.coerceIn(0f, 1f)

    /** Main crest optics in viewport pixels (authoring basis 841px). */
    fun crestWidthPx(viewportWidth: Float): Float = viewportWidth * (5f / 841f)

    /** First trailing wave, 18–29px behind the crest on the 841px basis. */
    fun tailOnePx(viewportWidth: Float): Float = viewportWidth * (22f / 841f)

    /** Second trailing wave, about 41px behind on the 841px basis. */
    fun tailTwoPx(viewportWidth: Float): Float = viewportWidth * (41f / 841f)

    /** Membrane half-width: where the transparent film lifts off the fish. */
    fun membraneHalfWidthPx(viewportWidth: Float): Float = viewportWidth * (15f / 841f)

    /**
     * The published distance-compression curve, kept because it is the only place the overlay and
     * the (future) per-pixel field must agree. d is the raw distance, ds the smoothed distance.
     */
    fun propagation(d: Float, ds: Float, u: Float, v: Float): Float {
        val w = 0.024f * sin7(u, v) + 0.016f * sinMix(u, v) + 0.008f * sinOther(u, v)
        val blended = mix(d, ds, smoothstep(0.005f, 0.090f, d))
        val z = max(0f, blended + w * smoothstep(0f, 0.075f, d) - 0.023f * smoothstep(0.05f, 0.125f, d))
        val l = if (z <= 0.18f) z else 0.18f + 0.16f * (1f - exp(-(z - 0.18f) / 0.30f))
        return min(l, L_CAP)
    }

    /** Gaussian used by the crest and the two tails. */
    fun gaussian(x: Float, sigma: Float): Float = exp(-(x * x) / (sigma * sigma))

    /**
     * Full optical assembly at the front (§4): crest + tail1 + tail2, weighted by incident light
     * so the wave never becomes an even white outline around a still photo.
     */
    fun shine(q: Float, gain: Float, normalDotLight: Float): Float {
        val front = 0.81f * gaussian(q, 0.006f) + 0.19f * gaussian(q - 0.013f, 0.018f)
        val tail1 = 0.52f * gaussian(q + 0.028f, 0.005f)
        val tail2 = 0.12f * gaussian(q + 0.049f, 0.006f)
        val light = 0.55f + 0.45f * max(0f, normalDotLight)
        val value = min(0.80f, gain * (front + tail1 + tail2) * light)
        return if (value.isFinite()) value.coerceAtLeast(0f) else 0f
    }

    private fun sin7(u: Float, v: Float): Float = sinf(7f * u + 5f * v)

    private fun sinMix(u: Float, v: Float): Float = sinf(15f * u - 6f * v)

    private fun sinOther(u: Float, v: Float): Float = sinf(8f * v + 22f * u)

    private fun sinf(x: Float): Float = kotlin.math.sin(x)

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x < edge0) 0f else 1f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun rampAt(ms: Float): Float {
        if (ms <= RAMP[0]) return RAMP[1]
        val last = RAMP.size - 2
        if (ms >= RAMP[last]) return RAMP[last + 1]
        var i = 0
        while (i < last && ms >= RAMP[i + 2]) i += 2
        val t0 = RAMP[i]
        val v0 = RAMP[i + 1]
        val t1 = RAMP[i + 2]
        val v1 = RAMP[i + 3]
        val p = ((ms - t0) / (t1 - t0)).coerceIn(0f, 1f)
        return v0 + (v1 - v0) * p
    }

    // ——— V3.2 R4 (frozen R3.3 visual math: LongScanR33 / R33Track / InkRevealR32 / PhotoReturn) ———

    const val R4_WAVE_START_MS = 2300f
    const val R4_WAVE_END_MS = 3420f
    const val R4_WAVE_MS = R4_WAVE_END_MS - R4_WAVE_START_MS

    /** R33Track.front: nonlinear wave progression p = 0.16*t + 0.84*t^2 over 2300..3420ms. */
    fun r4Front(sMs: Float): Float {
        val p = ((sMs - R4_WAVE_START_MS) / R4_WAVE_MS).coerceIn(0f, 1f)
        return 0.16f * p + 0.84f * p * p
    }

    /** R33Track.safePivot: places wave pivot below fish belly with safe gap from shutter top. */
    fun r4SafePivot(centerY: Float, bottomY: Float, shutterTopY: Float, gapPx: Float): Float =
        if (shutterTopY - bottomY >= 2f * gapPx) bottomY + gapPx else (centerY + bottomY) * 0.5f

    /** Wave gain envelope over normalized wave progress t in [0,1]. */
    fun r4Gain(t: Float): Float = smoothstep(0f, 0.125f, t) * (1f - smoothstep(0.92f, 1f, t))

    /**
     * Exact R4 fish-realm reveal weight: STRICTLY 0 before S+2300ms and 1 at/after S+3420ms.
     * In between follows engine.js: smoothstep(10, 53+min(40, D*0.044), q) * smoothstep(34, 96, D).
     */
    fun r4SceneWeight(sMs: Float, dWave: Float, q: Float): Float {
        if (sMs < R4_WAVE_START_MS) return 0f
        if (sMs >= R4_WAVE_END_MS) return 1f
        return smoothstep(10f, 53f + min(40f, dWave * 0.044f), q) * smoothstep(34f, 96f, dWave)
    }

    /** LongScanR33: horizontal L->R when width>=height, else vertical B->T. */
    fun r4LongScanAxis(left: Float, top: Float, right: Float, bottom: Float): Boolean =
        (right - left) >= (bottom - top)

    /** LongScanR33 sweep center position in display px over 0..720ms. */
    fun r4LongScanCenter(left: Float, top: Float, right: Float, bottom: Float, sMs: Float): Float {
        val horizontal = r4LongScanAxis(left, top, right, bottom)
        val extent = if (horizontal) right - left else bottom - top
        val p = 1.2f * (sMs / 720f).coerceIn(0f, 1f) - 0.1f
        return if (horizontal) left + p * extent else bottom - p * extent
    }

    /** LongScanR33 soft envelope: smooth in over 78ms, smooth out over last 78ms, zero outside. */
    fun r4LongScanEnvelope(sMs: Float): Float {
        if (sMs < 0f || sMs >= 720f) return 0f
        return smoothstep(0f, 78f, sMs) * (1f - smoothstep(642f, 720f, sMs))
    }

    /** InkRevealR32: landing clock in rScaledMs (0..360) for a pixel rank in [0,1]. */
    fun r4InkLandingMs(rank: Float): Float = 114f + 218f * rank.coerceIn(0f, 1f)

    /** InkRevealR32: ink fill coverage for a pixel rank at rScaledMs in [0,360]. */
    fun r4InkCoverage(rank: Float, rScaledMs: Float): Float {
        val landing = r4InkLandingMs(rank)
        return smoothstep(landing, landing + 28f, rScaledMs)
    }

    /**
     * PhotoReturn.agsl: single-pass return alpha = M + (1 - M) * smoothstep(lag(v), 1, photoPhase).
     * Fish interior (M=1) stays strictly 1.0 for every phase.
     */
    fun r4PhotoReturnAlpha(maskAlpha: Float, vNorm: Float, photoPhase: Float): Float {
        val v = vNorm.coerceIn(0f, 1f)
        val lag = when {
            v < 0.42f -> mix(0.22f, 0.08f, v / 0.42f)
            v < 0.68f -> mix(0.08f, 0.0f, (v - 0.42f) / 0.26f)
            else -> mix(0.0f, 0.045f, (v - 0.68f) / 0.32f)
        }
        val m = maskAlpha.coerceIn(0f, 1f)
        val e = smoothstep(lag, 1f, photoPhase.coerceIn(0f, 1f))
        return m + (1f - m) * e
    }

    @Suppress("unused")
    private fun unusedAbs(v: Float): Float = abs(v)
}
