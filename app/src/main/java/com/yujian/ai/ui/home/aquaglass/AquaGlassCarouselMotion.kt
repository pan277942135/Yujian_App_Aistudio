package com.yujian.ai.ui.home.aquaglass

import kotlin.math.abs

/**
 * Pure math and state rules for KF00 V2 home card carousel gestures & real-mask fish glint.
 *
 * Contract: `docs/design/Yujian_KF00_R33_AIStudio_V2.zip` (`02_CONTRACT.md` §2–§3, `design/motion.json`).
 * Zero Android UI/Canvas allocations here so every rule is exhaustively covered by JVM unit tests.
 */
object AquaGlassCarouselMotion {
    const val PRESS_HOLD_MS: Long = 70L
    const val PRESS_SCALE: Float = 0.992f
    const val SETTLE_DURATION_MS: Int = 240
    const val SETTLE_MIN_MS: Int = 200
    const val SETTLE_MAX_MS: Int = 260
    const val SNAP_DISTANCE_FRACTION: Float = 0.30f
    const val FLING_SPEED_PAGES_PER_SEC: Float = 0.85f
    const val MAX_DIP_DP: Float = 12f

    // Real-mask glint timings & relative luminance gain (§3, motion.json)
    const val GLINT_START_MS: Long = 0L
    const val GLINT_PEAK_MS: Long = 75L
    const val GLINT_END_MS: Long = 220L
    const val GLINT_GAIN_MIN: Float = 0.02f
    const val GLINT_GAIN_MAX: Float = 0.04f
    const val GLINT_SHIFT_FISH_FRACTION: Float = 0.08f
    const val GLINT_BAND_WIDTH_FRACTION: Float = 0.40f
    const val GLINT_REASON_DISABLED: String = "MASK_GLINT_DISABLED_NO_VALID_MASK"

    /** Normalized signed distance `d = (cardCenter - containerCenter) / pageStep`, clamped to [-1, 1]. */
    fun distance(cardCenterPx: Float, containerCenterPx: Float, pageStepPx: Float): Float {
        if (!pageStepPx.isFinite() || pageStepPx <= 0f) return 0f
        return ((cardCenterPx - containerCenterPx) / pageStepPx).coerceIn(-1f, 1f)
    }

    /** `u = smoothstep(0, 1, abs(d))`. */
    fun smoothDistance(d: Float): Float {
        val x = abs(d).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /** Optional arc dip `12 * u * (1 - u)` dp; returns 0 when safe-area budget disallows sinking. */
    fun dipDp(d: Float, allowDip: Boolean = true): Float {
        if (!allowDip) return 0f
        val u = smoothDistance(d)
        return (MAX_DIP_DP * u * (1f - u)).coerceIn(0f, MAX_DIP_DP * 0.25f)
    }

    /** Depth-ordering comparator: card closer to center renders on top; ties keep previous frame's winner. */
    fun cardZIndex(d: Float, wasOnTopOnTie: Boolean = false): Float {
        val dist = abs(d)
        val base = (1f - dist.coerceIn(0f, 1f)) * 10f
        return if (dist in 0.495f..0.505f && wasOnTopOnTie) base + 0.01f else base
    }

    /**
     * Press scale for the center card only: 70ms ease down to 0.992, released continuously on move/cancel.
     */
    fun pressScale(isCenterCard: Boolean, pressProgress: Float): Float {
        if (!isCenterCard) return 1f
        val p = pressProgress.coerceIn(0f, 1f)
        return 1f + (PRESS_SCALE - 1f) * p
    }

    /**
     * Decides the target page delta (-1, 0, +1) when a horizontal drag ends.
     * Speed (`>= 0.85 pages/s`) takes priority over distance (`> 30%` of page step).
     * Never advances more than 1 page per gesture.
     */
    fun targetPageDelta(
        draggedOffsetPages: Float,
        velocityPagesPerSec: Float,
    ): Int {
        if (velocityPagesPerSec >= FLING_SPEED_PAGES_PER_SEC) return 1
        if (velocityPagesPerSec <= -FLING_SPEED_PAGES_PER_SEC) return -1
        if (draggedOffsetPages > SNAP_DISTANCE_FRACTION) return 1
        if (draggedOffsetPages < -SNAP_DISTANCE_FRACTION) return -1
        return 0
    }

    /**
     * Tap arbitration (§2):
     * - While scrolling/dragging: tap only settles (no navigation, no side-card jump).
     * - Tapping a side card: centers that card only.
     * - Tapping the settled center card when idle and no transition is active: opens detail.
     */
    enum class TapAction {
        NONE,
        SETTLE_ONLY,
        CENTER_SIDE_CARD,
        OPEN_DETAIL,
    }

    fun resolveTapAction(
        isSideCard: Boolean,
        isScrollingOrDragging: Boolean,
        isPageSettled: Boolean,
        isTransitionActive: Boolean,
        alreadyNavigating: Boolean,
    ): TapAction = when {
        isTransitionActive || alreadyNavigating -> TapAction.NONE
        isScrollingOrDragging -> TapAction.SETTLE_ONLY
        isSideCard -> TapAction.CENTER_SIDE_CARD
        isPageSettled -> TapAction.OPEN_DETAIL
        else -> TapAction.SETTLE_ONLY
    }

    /**
     * Real-mask glint curve (§3): 0 -> peak(1.0) at 75ms -> 0 at 220ms.
     * Returned luminance multiplier stays strictly within [0, 0.04].
     */
    fun glintGain(elapsedMs: Long): Float {
        if (elapsedMs <= GLINT_START_MS || elapsedMs >= GLINT_END_MS) return 0f
        val norm = if (elapsedMs <= GLINT_PEAK_MS) {
            val t = elapsedMs.toFloat() / GLINT_PEAK_MS.toFloat()
            t * t * (3f - 2f * t)
        } else {
            val t = (elapsedMs - GLINT_PEAK_MS).toFloat() / (GLINT_END_MS - GLINT_PEAK_MS).toFloat()
            1f - (t * t * (3f - 2f * t))
        }
        return (norm * GLINT_GAIN_MAX).coerceIn(0f, GLINT_GAIN_MAX)
    }

    /** Normalized glint sweep position along the fish's long axis (0..1 over 0..220ms). */
    fun glintSweepProgress(elapsedMs: Long): Float =
        (elapsedMs.toFloat() / GLINT_END_MS.toFloat()).coerceIn(0f, 1f)
}

/**
 * Metadata receipt proving whether a catch record owns a real, trusted, persisted alpha mask
 * aligned with the source photo. Composited B-face images and bounding boxes are NEVER accepted.
 */
data class CatchAlphaMaskEligibility(
    val recordId: String,
    val hasPersistedAlphaMask: Boolean,
    val maskVersion: String? = null,
    val sourceDigestSha256: String? = null,
    val expectedSourceDigestSha256: String? = null,
    val exifMatches: Boolean = false,
    val multiFishOrOccluded: Boolean = false,
    val isLoaded: Boolean = false,
) {
    val isEligible: Boolean
        get() = hasPersistedAlphaMask &&
            !maskVersion.isNullOrBlank() &&
            !sourceDigestSha256.isNullOrBlank() &&
            sourceDigestSha256 == expectedSourceDigestSha256 &&
            exifMatches &&
            !multiFishOrOccluded &&
            isLoaded

    val disableReason: String?
        get() = when {
            isEligible -> null
            !hasPersistedAlphaMask -> AquaGlassCarouselMotion.GLINT_REASON_DISABLED
            multiFishOrOccluded -> "MASK_GLINT_DISABLED_AMBIGUOUS_SUBJECT"
            sourceDigestSha256 != expectedSourceDigestSha256 -> "MASK_GLINT_DISABLED_VERSION_MISMATCH"
            !exifMatches -> "MASK_GLINT_DISABLED_EXIF_MISMATCH"
            !isLoaded -> "MASK_GLINT_DISABLED_NOT_LOADED"
            else -> AquaGlassCarouselMotion.GLINT_REASON_DISABLED
        }
}

/**
 * Tracks single-shot glint deduplication: never fires on first display, fast scrub-through,
 * cancel/return, or same-ID refresh. Only fires once after settling on a *different* record ID.
 */
class SingleShotGlintGate(initialSettledRecordId: String? = null) {
    private var lastSettledId: String? = initialSettledRecordId
    private val firedForSwitch = mutableSetOf<String>()

    fun shouldTriggerOnSettle(
        settledRecordId: String?,
        isReturningFromDetail: Boolean,
        isSameRecordRefresh: Boolean,
        eligibility: CatchAlphaMaskEligibility?,
    ): Boolean {
        if (settledRecordId.isNullOrBlank()) return false
        if (isReturningFromDetail || isSameRecordRefresh) {
            lastSettledId = settledRecordId
            return false
        }
        val previous = lastSettledId
        lastSettledId = settledRecordId
        // Never fire on very first display or on same ID.
        if (previous == null || previous == settledRecordId) return false
        val pairKey = "$previous->$settledRecordId"
        if (!firedForSwitch.add(pairKey)) return false
        return eligibility?.isEligible == true
    }

    fun resetTo(recordId: String?) {
        lastSettledId = recordId
    }
}
