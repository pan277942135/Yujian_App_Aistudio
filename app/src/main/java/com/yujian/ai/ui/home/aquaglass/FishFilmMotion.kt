package com.yujian.ai.ui.home.aquaglass

import kotlin.math.abs
import kotlin.math.sin

/**
 * Pure Kotlin V2.2 motion math matching `dev/FishFilmReference.kt`, `dev/motion.json`,
 * and `design/Prototype_motion_reference.js`.
 */
object FishFilmMotion {
    const val SWAP_DISTANCE: Float = 0.39f
    const val RISE_START: Float = 0.33f
    const val RISE_END: Float = 0.88f
    const val TAIL_DURATION_MS: Long = 495L
    const val TAIL_FADE_START: Float = 0.18f

    const val SETTLE_SHORT_MS: Int = 280
    const val SETTLE_LONG_MS: Int = 455
    const val SETTLE_LONG_THRESHOLD_PAGES: Float = 0.84f

    const val FLIP_WALL_MS: Int = 890
    const val FLIP_LOCAL_MS: Float = 620f
    const val FLIP_SIDE_SWITCH_LOCAL_T: Float = 281f
    const val FLIP_RESTORE_BEFORE_POP_MS: Int = 320

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val u = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return u * u * (3f - 2f * u)
    }

    fun easeOutCubic(u: Float): Float {
        val x = u.coerceIn(0f, 1f)
        val inv = 1f - x
        return 1f - inv * inv * inv
    }

    data class FishLightState(
        val relativePage: Int,
        val gain: Float,
        val phase: Float,
        val direction: Int,
    )

    /**
     * Home drag lighting (`02_CONTRACT` V2.2 §02):
     * - `0 < u < 0.39`: lights ONLY outgoing card (relativePage = 0), gain `0.82 * sin(πu/0.39)`, dir `-sign(D)`.
     * - `u >= 0.39`: lights ONLY incoming card (relativePage = sign(D)), gain `smoothstep(0.33, 0.88, u)`, dir `sign(D)`.
     * - `D == 0` or non-finite: zero gain.
     */
    fun drag(signedDistancePages: Float): FishLightState {
        if (!signedDistancePages.isFinite() || abs(signedDistancePages) < 1e-4f) {
            return FishLightState(0, 0f, 0f, 0)
        }
        val u = abs(signedDistancePages).coerceAtMost(1f)
        val d = if (signedDistancePages < 0f) -1 else 1
        val outgoing = u < SWAP_DISTANCE
        val gain = if (outgoing) {
            (0.82f * sin(Math.PI * u / SWAP_DISTANCE).toFloat()).coerceAtLeast(0f)
        } else {
            smoothstep(RISE_START, RISE_END, u)
        }
        return FishLightState(
            relativePage = if (outgoing) 0 else d,
            gain = gain.coerceIn(0f, 1f),
            phase = 0.43f * gain,
            direction = if (outgoing) -d else d,
        )
    }

    /**
     * One-shot `495ms` tail after genuinely settling on a new catch ID.
     */
    fun tail(elapsedMs: Float, direction: Int): FishLightState {
        if (!elapsedMs.isFinite() || elapsedMs < 0f || elapsedMs >= TAIL_DURATION_MS) {
            return FishLightState(0, 0f, 1f, direction)
        }
        val t = (elapsedMs / TAIL_DURATION_MS).coerceIn(0f, 1f)
        val x = 1f - 0.82f * t
        return FishLightState(
            relativePage = 0,
            gain = (1f - smoothstep(TAIL_FADE_START, 1f, t)).coerceIn(0f, 1f),
            phase = (0.43f + 0.57f * (1f - x * x * x)).coerceIn(0f, 1f),
            direction = if (direction < 0) -1 else 1,
        )
    }

    /** Subtle glass edge specular highlight `0.86 * sin(πu)` (border only, never covers fish body). */
    fun glassEdgeReflect(u: Float): Float {
        if (!u.isFinite() || u <= 0f || u >= 1f) return 0f
        return (0.86f * sin(Math.PI * u.coerceIn(0f, 1f)).toFloat()).coerceAtLeast(0f)
    }

    /** Pager settle duration: `> 0.84` pages -> `455ms` smoothstep; otherwise `280ms` cubic-out. */
    fun settleDurationMs(remainingPagesAbs: Float): Int =
        if (remainingPagesAbs > SETTLE_LONG_THRESHOLD_PAGES) SETTLE_LONG_MS else SETTLE_SHORT_MS

    data class FlipPose(
        val localT: Float,
        val wingProgress: Float,
        val wingAngleYDeg: Float,
        val wingAngleZDeg: Float,
        val wingScale: Float,
        val wingShiftUnit: Float,
        val seam: Float,
        val oldRoomAlpha: Float,
        val peel: Float,
        val floatProgress: Float,
        val lift: Float,
        val filmLight: Float,
        val filmPhase: Float,
        val metaAlpha: Float,
        val faceButtonAlpha: Float,
        val showBLabel: Boolean,
    )

    /**
     * Detail layered flip「一面记忆，一面鱼境」(`890ms` wall mapped onto local `t in [0, 620]`).
     * Forward: `t = 620 * u`; Reverse: `t = 620 * (1 - u)`.
     */
    fun flipFromLocalT(localT: Float): FlipPose {
        val t = localT.coerceIn(0f, FLIP_LOCAL_MS)
        val p = smoothstep(72f, 490f, t)
        val seam = sin(Math.PI * p).toFloat().coerceAtLeast(0f)
        val angleY = if (p <= 0.5f) -180f * p else 180f * (1f - p)
        val peel = smoothstep(45f, 160f, t)
        val floatP = smoothstep(77f, 497f, t)
        val lift = sin(Math.PI * floatP).toFloat().coerceAtLeast(0f)
        val remix = smoothstep(108f, 247f, t)
        val light = smoothstep(10f, 168f, t) * (1f - smoothstep(448f, 619f, t))
        val phase = smoothstep(40f, 601f, t)
        val metaAlpha = (1f - smoothstep(0f, 90f, t) + smoothstep(467f, 620f, t)).coerceIn(0f, 1f)
        val faceAlpha = (1f - smoothstep(0f, 85f, t) + smoothstep(480f, 620f, t)).coerceIn(0f, 1f)
        return FlipPose(
            localT = t,
            wingProgress = p,
            wingAngleYDeg = angleY,
            wingAngleZDeg = -2.3f * seam,
            wingScale = 1f - 0.12f * seam,
            wingShiftUnit = -13f * sin(2.0 * Math.PI * p).toFloat(),
            seam = seam,
            oldRoomAlpha = (1f - remix).coerceIn(0f, 1f),
            peel = peel,
            floatProgress = floatP,
            lift = lift,
            filmLight = light.coerceIn(0f, 1f),
            filmPhase = phase,
            metaAlpha = metaAlpha,
            faceButtonAlpha = faceAlpha,
            showBLabel = t >= FLIP_SIDE_SWITCH_LOCAL_T,
        )
    }

    fun flip(elapsedMs: Float, reverse: Boolean = false): FlipPose {
        val u = (elapsedMs / FLIP_WALL_MS.toFloat()).coerceIn(0f, 1f)
        return flipFromLocalT(FLIP_LOCAL_MS * if (reverse) 1f - u else u)
    }
}
