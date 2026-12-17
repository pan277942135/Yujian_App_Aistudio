package com.yujian.ai.visualdiagnostics

import kotlin.math.roundToLong

/**
 * Pure frame-time aggregation. Input is frame intervals in nanoseconds.
 */
data class FrameStats(
    val sampleCount: Int,
    val durationMs: Double,
    val fpsAverage: Double,
    val frameTimeAvgMs: Double,
    val frameTimeP50Ms: Double,
    val frameTimeP95Ms: Double,
    val frameTimeP99Ms: Double,
    val droppedFramesEstimate: Long,
    val jankyFrames: Int,
) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject().apply {
        put("sample_count", sampleCount)
        put("duration_ms", round3(durationMs))
        put("fps_average", round3(fpsAverage))
        put("frame_time_avg_ms", round3(frameTimeAvgMs))
        put("frame_time_p50_ms", round3(frameTimeP50Ms))
        put("frame_time_p95_ms", round3(frameTimeP95Ms))
        put("frame_time_p99_ms", round3(frameTimeP99Ms))
        put("dropped_frames_estimate", droppedFramesEstimate)
        put("janky_frames_over_16_67ms", jankyFrames)
    }

    private fun round3(v: Double): Double = (v * 1000.0).roundToLong() / 1000.0
}

object PerformanceMath {
    fun summarize(intervalsNanos: List<Long>): FrameStats? {
        val valid = intervalsNanos.filter { it > 0 }
        if (valid.isEmpty()) return null
        val ms = valid.map { it / 1_000_000.0 }.sorted()
        val avg = ms.average()
        val totalMs = ms.sum()
        val fps = if (totalMs > 0) valid.size / (totalMs / 1000.0) else 0.0
        val dropped = ms.sumOf { ((it / 16.6666667).toLong() - 1L).coerceAtLeast(0L) }
        return FrameStats(
            sampleCount = ms.size,
            durationMs = totalMs,
            fpsAverage = fps,
            frameTimeAvgMs = avg,
            frameTimeP50Ms = percentile(ms, 0.50),
            frameTimeP95Ms = percentile(ms, 0.95),
            frameTimeP99Ms = percentile(ms, 0.99),
            droppedFramesEstimate = dropped,
            jankyFrames = ms.count { it > 16.67 },
        )
    }

    /** Nearest-rank percentile on an already sorted list. */
    fun percentile(sortedValues: List<Double>, quantile: Double): Double {
        if (sortedValues.isEmpty()) return 0.0
        val rank = kotlin.math.ceil(quantile * sortedValues.size).toInt().coerceIn(1, sortedValues.size)
        return sortedValues[rank - 1]
    }
}
