package com.yujian.ai.ui.home.aquaglass

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/**
 * KF00 Aqua Glass V2.2 bubble field — the CPU reference equation from `07_MOTION/motion.json`,
 * reproduced verbatim so the device behaves like the frozen motion reference:
 *
 * ```
 * y = lo + mod(y0 - lo - v*density*t, hi - lo)
 * x = x0 + drift*density*0.55*(sin(2*pi*t/period + phase) - sin(phase))
 * fade = max(0, min(1, (y-lo)/max(.7r,12), (hi-y)/max(.7r,12)))
 * ```
 *
 * Bubbles live behind the UI, are drawn only in their own local bounding box, never leave their
 * lane, and fade to zero before recycling (no visible teleport). Seven records, at least three
 * visible at any instant.
 */
internal enum class BubbleDepth(val key: String) { NEAR("near"), MID("mid"), FAR("far") }

internal data class BubbleRecord(
    val id: String,
    val xRefPx: Float,
    val y0RefPx: Float,
    val radiusRefPx: Float,
    val depth: BubbleDepth,
    val speedDpPerSecond: Float,
    val driftDp: Float,
    val bandLoRefPx: Float,
    val bandHiRefPx: Float,
    val periodSeconds: Float,
    val phase: Float,
)

internal data class BubbleFrame(
    val id: String,
    val depth: BubbleDepth,
    val centerXPx: Float,
    val centerYPx: Float,
    val radiusPx: Float,
    val fade: Float,
) {
    /**
     * R1-07: an object existing on screen is not the same as an object being *seen*. The acceptance
     * count uses the frozen visibility gate (alpha > 0.45) instead of "anything above zero", so a
     * barely-there bubble can no longer be counted towards the three required visible targets.
     */
    val visible: Boolean get() = fade > VISIBLE_ALPHA_GATE && radiusPx > 0.5f

    /** Fully transparent tail of the trajectory: still drawn, never counted as visible. */
    val onScreen: Boolean get() = fade > 0.01f && radiusPx > 0.5f
}

internal val AquaGlassBubbles: List<BubbleRecord> = listOf(
    BubbleRecord("B01", 38f, 437f, 18f, BubbleDepth.MID, 20f, 7f, 105f, 620f, 5.2f, 0f * 0.91f),
    BubbleRecord("B02", 805f, 376f, 22f, BubbleDepth.MID, 24f, 6f, 100f, 610f, 6.1f, 1f * 0.91f),
    BubbleRecord("B03", 25f, 565f, 11f, BubbleDepth.FAR, 18f, 5f, 90f, 620f, 4.7f, 2f * 0.91f),
    BubbleRecord("B04", 68f, 1390f, 29f, BubbleDepth.NEAR, 28f, 9f, 1375f, 1810f, 5.6f, 3f * 0.91f),
    BubbleRecord("B05", 125f, 1550f, 17f, BubbleDepth.MID, 22f, 8f, 1395f, 1820f, 6.4f, 4f * 0.91f),
    BubbleRecord("B06", 720f, 1630f, 24f, BubbleDepth.NEAR, 25f, 9f, 1380f, 1825f, 5.1f, 5f * 0.91f),
    BubbleRecord("B07", 796f, 1780f, 13f, BubbleDepth.FAR, 19f, 6f, 1375f, 1825f, 7.1f, 6f * 0.91f),
)

/** Reference px -> screen px scale for the whole scene (841 px reference width). */
internal fun aquaGlassSceneScale(viewportWidthPx: Float): Float =
    (viewportWidthPx / AquaGlassReference.CANVAS_W_PX).coerceIn(0.1f, 4f)

internal fun bubbleFrameAt(
    record: BubbleRecord,
    timeSeconds: Float,
    density: Float,
    sceneScale: Float,
): BubbleFrame {
    val lo = record.bandLoRefPx * sceneScale
    val hi = record.bandHiRefPx * sceneScale
    val radius = record.radiusRefPx * sceneScale
    val speedPxPerSecond = record.speedDpPerSecond * density
    val span = (hi - lo).coerceAtLeast(1f)
    val t = timeSeconds.coerceAtLeast(0f)
    val travelled = (record.y0RefPx * sceneScale - lo - speedPxPerSecond * t)
    var y = lo + ((travelled % span) + span) % span
    if (y < lo) y += span
    if (y > hi) y -= span
    val x0 = record.xRefPx * sceneScale
    val driftPx = record.driftDp * density * 0.55f
    val phase = record.phase
    val x = x0 + driftPx * (sin(2f * PI.toFloat() * t / record.periodSeconds + phase) - sin(phase))
    val fadeIn = (y - lo) / max(0.7f * radius, 12f)
    val fadeOut = (hi - y) / max(0.7f * radius, 12f)
    val fade = minOf(1f, fadeIn, fadeOut).coerceIn(0f, 1f)
    return BubbleFrame(record.id, record.depth, x, y, radius, fade)
}

/** Refraction in dp per depth, from the frozen motion contract. */
internal fun bubbleRefractDp(depth: BubbleDepth): Float = when (depth) {
    BubbleDepth.NEAR -> 2.6f
    BubbleDepth.MID -> 1.7f
    BubbleDepth.FAR -> 0.8f
}

/** Frozen visibility gate: below this alpha the object is not counted as visible (R1-07). */
internal const val VISIBLE_ALPHA_GATE = 0.45f

/** At least this many bubbles are visible at every sampled moment of the reference trajectory. */
internal const val BUBBLE_VISIBLE_MIN = 3