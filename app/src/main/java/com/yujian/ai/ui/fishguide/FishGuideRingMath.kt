package com.yujian.ai.ui.fishguide

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure-Kotlin geometry, curve, ring window, unfold, inertia, hit-testing, and 5-card fan math
 * strictly aligned with Fish Guide R2 `visual/tokens.json` and `Motion.md`.
 *
 * Frame reference: 390 x 866 logical dp.
 */
object FishGuideR2Tokens {
    const val REF_WIDTH = 390f
    const val REF_HEIGHT = 866f

    // Home ring
    const val RING_CENTER_X = 195f
    const val RING_CENTER_Y = 428f
    const val RING_CAPACITY = 15
    const val RING_STEP_DEG = 24f
    const val RING_RADIUS = 127f
    const val RING_CARD_W = 77f
    const val RING_CARD_H = 101f
    const val RING_CARD_CORNER = 11f
    const val RING_TILT_DEG = 8f
    const val RING_FOCUS_SCALE = 1.079f
    const val RING_BORDER_DEFAULT = 1.8f
    const val RING_BORDER_FOCUS = 2.6f

    // Progress bar & bottom CTA
    const val PROGRESS_W = 204f
    const val PROGRESS_H = 5f
    const val CTA_W = 232f
    const val CTA_H = 54f
    const val CTA_BOTTOM_MARGIN = 70f
    const val CTA_CORNER = 27f

    // Detail carousel & fan
    const val DETAIL_MAIN_LEFT = 44f
    const val DETAIL_MAIN_TOP = 150f
    const val DETAIL_MAIN_W = 302f
    const val DETAIL_MAIN_H = 355f
    const val DETAIL_MAIN_CORNER = 23f
    const val DETAIL_MAIN_BORDER = 1.7f
    const val DETAIL_STRIDE = 300f
    const val DETAIL_DRAG = 270f

    const val DETAIL_FAN_CENTER_X = 195f
    const val DETAIL_FAN_CENTER_Y = 658f
    const val DETAIL_THUMB_W = 60f
    const val DETAIL_THUMB_H = 71f
    const val DETAIL_THUMB_STRIDE = 65f
    const val DETAIL_THUMB_DRAG = 70f
    const val DETAIL_THUMB_TILT_DEG = 7f
    const val DETAIL_CARD_COUNT = 5

    // Timings (ms)
    const val UNFOLD_DURATION_MS = 1080
    const val UNFOLD_STAGGER_MS = 32
    const val FOCUS_DELAY_MS = 770
    const val FOCUS_DURATION_MS = 420
    const val SNAP_DURATION_MS = 380
    const val FLIGHT_DURATION_MS = 490
    const val SECONDARY_DELAY_MS = 175
    const val SECONDARY_DURATION_MS = 370
    const val RETURN_SECONDARY_MS = 230
    const val RETURN_RING_DELAY_MS = 140
    const val RETURN_RING_MS = 340
    const val UNLOCK_MS = 555L
    const val DETAIL_RELEASE_MS = 390
    const val DETAIL_TAP_MS = 420

    // Gesture & projection
    const val DRAG_PROJECTION_MS = 135f
    const val DRAG_FRESH_MS = 100L
    const val DRAG_MAX_COMPENSATION_DEG = 65f
    const val TAP_SLOP_REF = 5f
    const val DETAIL_PAGE_THRESHOLD = 0.14f

    // Frozen cubic-bezier(.22, .8, .22, 1)
    const val EASE_X1 = 0.22f
    const val EASE_Y1 = 0.80f
    const val EASE_X2 = 0.22f
    const val EASE_Y2 = 1.00f
}

/** Non-negative remainder in `[0, modulus)`. */
fun floorMod(value: Int, modulus: Int): Int {
    if (modulus <= 0) return 0
    val r = value % modulus
    return if (r < 0) r + modulus else r
}

/** Non-negative remainder in `[0f, modulus)`. */
fun floorModF(value: Float, modulus: Float): Float {
    if (modulus <= 0f) return 0f
    val r = value % modulus
    return if (r < 0f) r + modulus else r
}

/** Signed shortest wrapped delta in `[-period/2, +period/2)`. */
fun wrapSigned(value: Float, period: Float): Float =
    floorModF(value + period / 2f, period) - period / 2f

/** Exact floor half-up rounding (never banker's rounding). */
fun roundHalfUp(value: Float): Int = floor(value + 0.5f).toInt()

/** Evaluates CSS `cubic-bezier(x1, y1, x2, y2)` on `[0, 1]`. */
fun cubicBezierEase(
    rawT: Float,
    x1: Float = FishGuideR2Tokens.EASE_X1,
    y1: Float = FishGuideR2Tokens.EASE_Y1,
    x2: Float = FishGuideR2Tokens.EASE_X2,
    y2: Float = FishGuideR2Tokens.EASE_Y2,
): Float {
    val t = rawT.coerceIn(0f, 1f)
    if (t <= 0f || t >= 1f) return t
    fun sampleX(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
    }
    fun sampleY(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * y1 + 3f * inv * u * u * y2 + u * u * u
    }
    var low = 0f
    var high = 1f
    var mid = t
    repeat(18) {
        mid = (low + high) * 0.5f
        val x = sampleX(mid)
        if (x < t) low = mid else high = mid
    }
    return sampleY(mid).coerceIn(0f, 1f)
}

fun easeOutCubic(rawT: Float): Float {
    val inv = 1f - rawT.coerceIn(0f, 1f)
    return 1f - inv * inv * inv
}

fun ringStepDeg(totalCount: Int): Float = when {
    totalCount <= 1 -> 0f
    totalCount == 2 -> 180f
    totalCount <= FishGuideR2Tokens.RING_CAPACITY -> 360f / totalCount
    else -> FishGuideR2Tokens.RING_STEP_DEG
}

fun ringFocusStep(angleDeg: Float, totalCount: Int): Int {
    val step = ringStepDeg(totalCount)
    if (step <= 0f) return 0
    return roundHalfUp(-angleDeg / step)
}

fun ringFocusIndex(angleDeg: Float, totalCount: Int): Int {
    if (totalCount <= 0) return 0
    return floorMod(ringFocusStep(angleDeg, totalCount), totalCount)
}

/** One positioned slot inside the visible 15-slot (or smaller when N<15) ring window. */
data class RingWindowSlot(
    val logicalStep: Int,
    val speciesIndex: Int,
    val orbitBaseDeg: Float,
    val visualSlotIndex: Int,
    val isFocused: Boolean,
    val zIndex: Float,
)

/**
 * Builds the visible ring window from leftmost logical step to rightmost logical step.
 * - `N == 0`: empty
 * - `N in 1..15`: every species occupies one fixed angular slot around 360°
 * - `N > 15`: 15-slot rolling window centered on `k = roundHalfUp(-A / 24)` covering `k-7..k+7`
 *   mapped to `mod(step, N)` without truncating any real species.
 */
fun buildRingWindow(angleDeg: Float, totalCount: Int): List<RingWindowSlot> {
    if (totalCount <= 0) return emptyList()
    val stepDeg = ringStepDeg(totalCount)
    val focusedStep = ringFocusStep(angleDeg, totalCount)
    val focusedIndex = floorMod(focusedStep, totalCount)

    return if (totalCount <= FishGuideR2Tokens.RING_CAPACITY) {
        (0 until totalCount).map { idx ->
            val rel = floorMod(idx - focusedIndex, totalCount)
            val z = when {
                idx == focusedIndex -> 20f
                rel == 1 && totalCount > 1 -> 19f
                else -> rel.toFloat()
            }
            RingWindowSlot(
                logicalStep = idx,
                speciesIndex = idx,
                orbitBaseDeg = idx * stepDeg,
                visualSlotIndex = idx,
                isFocused = idx == focusedIndex,
                zIndex = z,
            )
        }
    } else {
        val half = FishGuideR2Tokens.RING_CAPACITY / 2 // 7
        (-half..half).mapIndexed { visualIdx, delta ->
            val logicalStep = focusedStep + delta
            val speciesIndex = floorMod(logicalStep, totalCount)
            val z = when (delta) {
                0 -> 20f
                1 -> 19f
                else -> floorMod(delta, FishGuideR2Tokens.RING_CAPACITY).toFloat()
            }
            RingWindowSlot(
                logicalStep = logicalStep,
                speciesIndex = speciesIndex,
                orbitBaseDeg = logicalStep * stepDeg,
                visualSlotIndex = visualIdx,
                isFocused = delta == 0,
                zIndex = z,
            )
        }
    }
}

/**
 * Unfold transform per card matching Motion.md §A offset keyframes (0, 0.29, 0.83, 1.0)
 * using the frozen cubic-bezier(.22, .8, .22, 1) timeline easing.
 */
data class RingCardUnfoldState(
    val orbitDeg: Float,
    val radiusRef: Float,
    val extraTiltDeg: Float,
    val scale: Float,
    val alpha: Float,
)

fun evaluateRingUnfold(
    visualSlotIndex: Int,
    slotOrbitDeg: Float,
    elapsedMs: Float,
    isFocused: Boolean,
    reduceMotion: Boolean,
): RingCardUnfoldState {
    val targetScale = if (isFocused) FishGuideR2Tokens.RING_FOCUS_SCALE else 1f
    if (reduceMotion) {
        return RingCardUnfoldState(
            orbitDeg = slotOrbitDeg,
            radiusRef = FishGuideR2Tokens.RING_RADIUS,
            extraTiltDeg = FishGuideR2Tokens.RING_TILT_DEG,
            scale = targetScale,
            alpha = 1f,
        )
    }
    val delayMs = visualSlotIndex * FishGuideR2Tokens.UNFOLD_STAGGER_MS.toFloat()
    val rawT = ((elapsedMs - delayMs) / FishGuideR2Tokens.UNFOLD_DURATION_MS.toFloat()).coerceIn(0f, 1f)
    if (rawT >= 1f) {
        return RingCardUnfoldState(
            orbitDeg = slotOrbitDeg,
            radiusRef = FishGuideR2Tokens.RING_RADIUS,
            extraTiltDeg = FishGuideR2Tokens.RING_TILT_DEG,
            scale = targetScale,
            alpha = 1f,
        )
    }
    val p = cubicBezierEase(rawT)
    fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f
    return when {
        p <= 0.29f -> {
            val f = p / 0.29f
            RingCardUnfoldState(
                orbitDeg = lerp(-160f, slotOrbitDeg - 118f, f),
                radiusRef = lerp(5f, 41f, f),
                extraTiltDeg = lerp(0f, 12f, f),
                scale = lerp(0.29f, 0.64f, f),
                alpha = lerp(0f, 1f, f),
            )
        }
        p <= 0.83f -> {
            val f = (p - 0.29f) / (0.83f - 0.29f)
            RingCardUnfoldState(
                orbitDeg = lerp(slotOrbitDeg - 118f, slotOrbitDeg + 3f, f),
                radiusRef = lerp(41f, 130f, f),
                extraTiltDeg = lerp(12f, 8f, f),
                scale = lerp(0.64f, 1f, f),
                alpha = 1f,
            )
        }
        else -> {
            val f = (p - 0.83f) / (1f - 0.83f)
            RingCardUnfoldState(
                orbitDeg = lerp(slotOrbitDeg + 3f, slotOrbitDeg, f),
                radiusRef = lerp(130f, FishGuideR2Tokens.RING_RADIUS, f),
                extraTiltDeg = 8f,
                scale = lerp(1f, targetScale, f),
                alpha = 1f,
            )
        }
    }
}

fun ringUnfoldTotalMs(slotCount: Int): Int {
    if (slotCount <= 0) return 0
    val lastIdx = (slotCount - 1).coerceAtLeast(0)
    return max(
        FishGuideR2Tokens.UNFOLD_DURATION_MS + lastIdx * FishGuideR2Tokens.UNFOLD_STAGGER_MS,
        FishGuideR2Tokens.FOCUS_DELAY_MS + FishGuideR2Tokens.FOCUS_DURATION_MS,
    )
}

/** Focus ring-hole label reveal: delay 770ms, duration 420ms, scale 0.6 -> 1, alpha 0 -> 1. */
fun evaluateFocusCenterReveal(elapsedMs: Float, reduceMotion: Boolean): Pair<Float, Float> {
    if (reduceMotion) return 1f to 1f
    val rawT = ((elapsedMs - FishGuideR2Tokens.FOCUS_DELAY_MS) / FishGuideR2Tokens.FOCUS_DURATION_MS.toFloat())
        .coerceIn(0f, 1f)
    val p = cubicBezierEase(rawT)
    val scale = 0.6f + 0.4f * p
    return scale to p
}

/** Computes snapped angle goal matching Motion.md §A & `qa/expected.json`. */
fun computeRingSnapGoalDeg(
    angleDeg: Float,
    velocityDegPerMs: Float,
    moveAgeMs: Long,
    totalCount: Int,
    canceled: Boolean = false,
): Float {
    val step = ringStepDeg(totalCount)
    if (step <= 0f) return 0f
    val compensation = if (!canceled && moveAgeMs < FishGuideR2Tokens.DRAG_FRESH_MS) {
        (velocityDegPerMs * FishGuideR2Tokens.DRAG_PROJECTION_MS)
            .coerceIn(-FishGuideR2Tokens.DRAG_MAX_COMPENSATION_DEG, FishGuideR2Tokens.DRAG_MAX_COMPENSATION_DEG)
    } else {
        0f
    }
    return step * roundHalfUp((angleDeg + compensation) / step)
}

/** Computes the shortest angle delta from current ring angle to bring `targetSpeciesIndex` to top (12 o'clock). */
fun computeReturnAngleForSpecies(
    currentAngleDeg: Float,
    targetSpeciesIndex: Int,
    totalCount: Int,
): Float {
    if (totalCount <= 1) return 0f
    val step = ringStepDeg(totalCount)
    val period = totalCount * step
    val desired = -targetSpeciesIndex * step
    val delta = wrapSigned(desired - currentAngleDeg, period)
    return currentAngleDeg + delta
}

/** Placed ring card geometry in container coordinates (used for both drawing and exact rotated hit-testing). */
data class RingCardPlacement(
    val speciesIndex: Int,
    val logicalStep: Int,
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
    val scale: Float,
    val alpha: Float,
    val cornerRadius: Float,
    val zIndex: Float,
    val isFocused: Boolean,
)

/**
 * Exact inverse-rotated rounded-rectangle hit-test matching Motion.md §A.
 * Tests candidates from highest zIndex down so the visible top-most card wins on overlaps.
 */
fun hitTestRingCard(
    touchX: Float,
    touchY: Float,
    cards: List<RingCardPlacement>,
): RingCardPlacement? {
    val sorted = cards.sortedByDescending { it.zIndex }
    for (card in sorted) {
        if (card.alpha < 0.08f) continue
        val hw = card.width * card.scale * 0.5f
        val hh = card.height * card.scale * 0.5f
        val r = (card.cornerRadius * card.scale).coerceIn(0f, min(hw, hh))
        val dx = touchX - card.centerX
        val dy = touchY - card.centerY
        val rad = (-card.rotationDeg * PI / 180.0)
        val cosR = cos(rad).toFloat()
        val sinR = sin(rad).toFloat()
        val lx = dx * cosR - dy * sinR
        val ly = dx * sinR + dy * cosR
        val ax = abs(lx)
        val ay = abs(ly)
        if (ax > hw || ay > hh) continue
        if (ax <= hw - r || ay <= hh - r) return card
        val cx = ax - (hw - r)
        val cy = ay - (hh - r)
        if (cx * cx + cy * cy <= r * r) return card
    }
    return null
}

/** Computes polar position of a card center on the ring (0° = 12 o'clock, clockwise positive). */
fun ringPolarOffset(orbitDeg: Float, radius: Float): Pair<Float, Float> {
    val rad = orbitDeg * PI / 180.0
    val x = (radius * sin(rad)).toFloat()
    val y = (-radius * cos(rad)).toFloat()
    return x to y
}

// ---------------------------------------------------------------------------
// Detail 5-card continuous carousel + fan thumbnail strip (Motion.md §D)
// ---------------------------------------------------------------------------

data class DetailCardTransform(
    val index: Int,
    val relativeD: Float,
    val translationX: Float,
    val rotationDeg: Float,
    val scale: Float,
    val alpha: Float,
    val zIndex: Float,
)

data class DetailThumbTransform(
    val index: Int,
    val relativeD: Float,
    val translationX: Float,
    val translationY: Float,
    val rotationDeg: Float,
    val scale: Float,
    val alpha: Float,
    val zIndex: Float,
    val isActive: Boolean,
)

fun detailActiveIndex(progressX: Float, count: Int = FishGuideR2Tokens.DETAIL_CARD_COUNT): Int =
    floorMod(roundHalfUp(progressX), count)

fun detailRelativeDistance(index: Int, progressX: Float, count: Int = FishGuideR2Tokens.DETAIL_CARD_COUNT): Float =
    wrapSigned(index - progressX, count.toFloat())

fun evaluateDetailCardTransform(
    index: Int,
    progressX: Float,
    scaleFactor: Float,
    count: Int = FishGuideR2Tokens.DETAIL_CARD_COUNT,
): DetailCardTransform {
    val d = detailRelativeDistance(index, progressX, count)
    val k = abs(d)
    return DetailCardTransform(
        index = index,
        relativeD = d,
        translationX = d * FishGuideR2Tokens.DETAIL_STRIDE * scaleFactor,
        rotationDeg = d * 4f,
        scale = (1f - 0.125f * k).coerceAtLeast(0.55f),
        alpha = (1.45f - k).coerceIn(0f, 1f),
        zIndex = (10 - (k * 3f).roundToInt()).toFloat(),
    )
}

fun evaluateDetailThumbTransform(
    index: Int,
    progressX: Float,
    scaleFactor: Float,
    count: Int = FishGuideR2Tokens.DETAIL_CARD_COUNT,
): DetailThumbTransform {
    val d = detailRelativeDistance(index, progressX, count)
    val k = abs(d)
    val active = index == detailActiveIndex(progressX, count)
    return DetailThumbTransform(
        index = index,
        relativeD = d,
        translationX = d * FishGuideR2Tokens.DETAIL_THUMB_STRIDE * scaleFactor,
        translationY = (11f * k - 10f) * scaleFactor,
        rotationDeg = d * FishGuideR2Tokens.DETAIL_THUMB_TILT_DEG,
        scale = 1.07f - 0.15f * min(k, 1f),
        alpha = ((2.5f - k) * 3f).coerceIn(0f, 1f),
        zIndex = (10 - (k * 3f).roundToInt()).toFloat(),
        isActive = active,
    )
}

/** Visual left-to-right order of the fan thumbnails at continuous position `x` (at 0: 3,4,0,1,2). */
fun detailFanOrder(progressX: Float, count: Int = FishGuideR2Tokens.DETAIL_CARD_COUNT): List<Int> =
    (0 until count).sortedBy { detailRelativeDistance(it, progressX, count) }

/** Release snap goal matching Motion.md §D: threshold 0.14 pages, at least 1 step in drag direction. */
fun detailReleaseTarget(startX: Float, currentX: Float, canceled: Boolean = false): Float {
    val nearest = roundHalfUp(currentX)
    if (canceled) return nearest.toFloat()
    val start = roundHalfUp(startX)
    val delta = currentX - startX
    if (abs(delta) <= FishGuideR2Tokens.DETAIL_PAGE_THRESHOLD) return start.toFloat()
    return if (delta > 0) maxOf(start + 1, nearest).toFloat() else minOf(start - 1, nearest).toFloat()
}

internal fun detailTapFromX(x: Float, index: Int): Float =
    roundHalfUp(x + detailRelativeDistance(index, x)).toFloat()

/** Shortest-arc tap target matching Motion.md §D. */
fun detailShortestTapTarget(
    currentPage: Int,
    targetIndex: Int,
    count: Int = FishGuideR2Tokens.DETAIL_CARD_COUNT,
): Float {
    val delta = wrapSigned((targetIndex - currentPage).toFloat(), count.toFloat())
    return currentPage + delta
}

// ---------------------------------------------------------------------------
// Responsive layout sizing (320 / 360 / 390 / 412 / 430 / tablets / landscape)
// ---------------------------------------------------------------------------

data class FishGuideRingLayout(
    val scale: Float,
    val contentMaxWidthDp: Float,
    val ringRadiusDp: Float,
    val cardWidthDp: Float,
    val cardHeightDp: Float,
    val cardCornerDp: Float,
    val progressWidthDp: Float,
    val progressHeightDp: Float,
    val ctaWidthDp: Float,
    val ctaHeightDp: Float,
    val ringDiameterDp: Float,
    val innerHoleDiameterDp: Float,
    val needsVerticalScroll: Boolean,
)

fun resolveFishGuideRingLayout(
    availableWidthDp: Float,
    availableHeightDp: Float,
    fontScale: Float = 1f,
): FishGuideRingLayout {
    val safeW = availableWidthDp.coerceAtLeast(240f)
    val safeH = availableHeightDp.coerceAtLeast(320f)
    val cappedW = min(safeW, 560f)
    val widthScale = (cappedW / FishGuideR2Tokens.REF_WIDTH).coerceIn(0.72f, 1.24f)

    // Reserve minimal chrome: top bar (~56), progress header (~94), hint (~28), CTA (~64), padding (~24)
    val chromeNeeded = 250f + (fontScale - 1f).coerceAtLeast(0f) * 72f
    val ringNaturalHeight = (FishGuideR2Tokens.RING_RADIUS * 2f + FishGuideR2Tokens.RING_CARD_H * 1.15f) * widthScale
    val availableForRing = (safeH - chromeNeeded).coerceAtLeast(210f)
    val heightFit = (availableForRing / ringNaturalHeight).coerceIn(0.66f, 1f)
    val s = widthScale * heightFit

    val radius = FishGuideR2Tokens.RING_RADIUS * s
    val cardW = FishGuideR2Tokens.RING_CARD_W * s
    val cardH = FishGuideR2Tokens.RING_CARD_H * s
    val outerDiameter = radius * 2f + max(cardW, cardH) * 1.22f
    // Ensure ring outer bounds + shadow never clip horizontally inside viewport
    val horizontalFit = if (outerDiameter > safeW - 12f) (safeW - 12f) / outerDiameter else 1f
    val finalS = s * horizontalFit

    val finalRadius = FishGuideR2Tokens.RING_RADIUS * finalS
    val finalCardW = FishGuideR2Tokens.RING_CARD_W * finalS
    val finalCardH = FishGuideR2Tokens.RING_CARD_H * finalS
    val finalDiameter = finalRadius * 2f + max(finalCardW, finalCardH) * 1.22f
    val innerHole = ((finalRadius - finalCardH * 0.5f) * 2f).coerceAtLeast(84f)
    val needsScroll = safeH < (chromeNeeded + finalDiameter) || fontScale >= 1.3f

    return FishGuideRingLayout(
        scale = finalS,
        contentMaxWidthDp = cappedW,
        ringRadiusDp = finalRadius,
        cardWidthDp = finalCardW,
        cardHeightDp = finalCardH,
        cardCornerDp = FishGuideR2Tokens.RING_CARD_CORNER * finalS,
        progressWidthDp = (FishGuideR2Tokens.PROGRESS_W * widthScale).coerceIn(140f, cappedW - 64f),
        progressHeightDp = FishGuideR2Tokens.PROGRESS_H,
        ctaWidthDp = (FishGuideR2Tokens.CTA_W * widthScale).coerceIn(200f, cappedW - 48f),
        ctaHeightDp = FishGuideR2Tokens.CTA_H.coerceAtLeast(48f),
        ringDiameterDp = finalDiameter,
        innerHoleDiameterDp = innerHole,
        needsVerticalScroll = needsScroll,
    )
}

data class FishGuideDetailLayout(
    val scale: Float,
    val contentMaxWidthDp: Float,
    val mainWidthDp: Float,
    val mainHeightDp: Float,
    val mainCornerDp: Float,
    val thumbWidthDp: Float,
    val thumbHeightDp: Float,
    val ctaWidthDp: Float,
    val ctaHeightDp: Float,
    val needsVerticalScroll: Boolean,
)

fun resolveFishGuideDetailLayout(
    availableWidthDp: Float,
    availableHeightDp: Float,
    fontScale: Float = 1f,
): FishGuideDetailLayout {
    val safeW = availableWidthDp.coerceAtLeast(240f)
    val safeH = availableHeightDp.coerceAtLeast(360f)
    val cappedW = min(safeW, 560f)
    val widthScale = (cappedW / FishGuideR2Tokens.REF_WIDTH).coerceIn(0.72f, 1.20f)

    // Chrome: top bar + subtitle (~96) + caption/counter (~58) + fan (~96) + CTA (~68) + spacing (~24)
    val chromeNeeded = 328f + (fontScale - 1f).coerceAtLeast(0f) * 58f
    val mainNaturalH = FishGuideR2Tokens.DETAIL_MAIN_H * widthScale
    val availableForMain = (safeH - chromeNeeded).coerceAtLeast(220f)
    val heightFit = (availableForMain / mainNaturalH).coerceIn(0.62f, 1f)
    val s = widthScale * heightFit

    val mainW = FishGuideR2Tokens.DETAIL_MAIN_W * s
    val mainH = FishGuideR2Tokens.DETAIL_MAIN_H * s
    val needsScroll = safeH < (chromeNeeded + mainH) || fontScale >= 1.3f

    return FishGuideDetailLayout(
        scale = s,
        contentMaxWidthDp = cappedW,
        mainWidthDp = mainW,
        mainHeightDp = mainH,
        mainCornerDp = FishGuideR2Tokens.DETAIL_MAIN_CORNER * s,
        thumbWidthDp = (FishGuideR2Tokens.DETAIL_THUMB_W * s).coerceAtLeast(48f),
        thumbHeightDp = (FishGuideR2Tokens.DETAIL_THUMB_H * s).coerceAtLeast(56f),
        ctaWidthDp = (FishGuideR2Tokens.CTA_W * widthScale).coerceIn(200f, cappedW - 48f),
        ctaHeightDp = FishGuideR2Tokens.CTA_H.coerceAtLeast(48f),
        needsVerticalScroll = needsScroll,
    )
}

data class FlightTracks(val card: Float, val ring: Float, val secondary: Float, val done: Boolean)

internal fun flightTracks(elapsedMs: Float, returning: Boolean, reduce: Boolean = false): FlightTracks {
    val ms = if (reduce) FishGuideR2Tokens.UNLOCK_MS.toFloat() else elapsedMs
    fun track(start: Int, duration: Int) = cubicBezierEase(((ms - start) / duration).coerceIn(0f, 1f))
    val card = track(0, FishGuideR2Tokens.FLIGHT_DURATION_MS)
    val done = ms >= FishGuideR2Tokens.UNLOCK_MS
    return if (returning) FlightTracks(
        1f - card, track(FishGuideR2Tokens.RETURN_RING_DELAY_MS, FishGuideR2Tokens.RETURN_RING_MS),
        1f - track(0, FishGuideR2Tokens.RETURN_SECONDARY_MS), done,
    ) else FlightTracks(
        card, 1f - track(0, 340),
        track(FishGuideR2Tokens.SECONDARY_DELAY_MS, FishGuideR2Tokens.SECONDARY_DURATION_MS), done,
    )
}

internal enum class PosterStage { Loading, MetadataError, Missing, Ready, Failed }

internal fun posterStage(
    available: Boolean, loading: Boolean, metadataError: Boolean, decoded: Boolean, failed: Boolean,
): PosterStage = when {
    available && decoded -> PosterStage.Ready
    available && failed -> PosterStage.Failed
    available || loading -> PosterStage.Loading
    metadataError -> PosterStage.MetadataError
    else -> PosterStage.Missing
}

internal class DetailIntent {
    private var generation = 0L
    fun begin() = ++generation
    fun canSettle(token: Long, stage: PosterStage) = token == generation && stage != PosterStage.Loading
}
