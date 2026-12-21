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

    @Suppress("unused")
    private fun unusedAbs(v: Float): Float = abs(v)
}
