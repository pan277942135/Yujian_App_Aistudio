package com.yujian.ai.ui.recognition.v3

/**
 * Spatial sampling for the moving tip on coarse displays. Only the illuminated arc changes.
 * The two lap boundaries, colour, fade, glint and scene clock always use actual elapsed time.
 * Never carries a stroke over to another lap or creates a draw on a missed frame.
 */
internal class PerimeterCadence {
    private var lastMs = -1f
    // A burst of short draws does not imply that the next presentation is
    // equally fast. Retain the last four observed intervals within this lap.
    private val gaps = FloatArray(4)
    private var cursor = 0
    private var position = 0f

    fun sample(ms: Float): Float {
        val start = if (ms < 1720f) 720f else 1720f
        val duration = if (ms < 1720f) 1000f else 500f
        val linear = ((ms - start) / duration).coerceIn(0f, 1f)
        if (ms == lastMs) return position
        val previous = if (lastMs >= start) position else 0f
        val gap = if (lastMs < 0f) 0f else ms - lastMs
        val cadence = if (lastMs < start) gap else maxOf(gap, gaps.maxOrNull() ?: 0f)
        // At normal refresh rates keep the original R13 motion exactly. On slower displays
        // anticipate at most one interval as we approach the seam, retaining forward motion.
        val ahead = if (cadence <= 24f) 0f else (cadence / duration).coerceAtMost(1f / 3f)
        // A slow display can skip the entire 45 ms fade. Reach the full one-frame
        // lookahead by the last fully lit interval, without shifting either lap boundary.
        val fullyLit = if (start == 1720f) 1f - 45f / duration else 1f
        val lead = ahead * R13.ease(.46f, fullyLit - ahead, linear)
        val advanced = minOf(linear + lead, .96f + .04f * linear)
        val limit = when {
            previous == 0f -> 1f / 3f
            // A head at .342 is still in the early arc. On a coarse display,
            // keep the following draw in the middle before advancing to the tip.
            previous <= .35f -> 2f / 3f
            else -> 1f
        }
        return advanced.coerceIn(previous, limit)
    }

    fun drawn(ms: Float, head: Float) {
        if (ms <= lastMs || head <= 0f) return
        if (lastMs < 1720f && ms >= 1720f) gaps.fill(0f)
        if (lastMs >= 0f) {
            gaps[cursor] = ms - lastMs
            cursor = (cursor + 1) % gaps.size
        }
        lastMs = ms
        position = head
    }
}
