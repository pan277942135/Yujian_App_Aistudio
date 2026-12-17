package com.yujian.ai.visualdiagnostics

import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Choreographer-based frame interval sampler. Event-driven: one CSV row per frame only while a
 * finite sampling window is active (default 10s), then the callback removes itself.
 */
class PerformanceCollector(
    private val recorder: EventRecorder,
    private val perfDir: File,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    private val intervals = CopyOnWriteArrayList<Long>()
    private var startNanos = 0L
    private var lastFrameNanos = 0L
    private var csvFile: File? = null

    val isRunning: Boolean get() = running.get()
    val collectedCount: Int get() = intervals.size

    fun start(durationMs: Long = DEFAULT_WINDOW_MS) {
        if (!running.compareAndSet(false, true)) return
        intervals.clear()
        perfDir.mkdirs()
        val csv = File(perfDir, "frame_timing.csv")
        csvFile = csv
        csv.writeText("frame_index,interval_nanos,interval_ms\n", Charsets.UTF_8)
        startNanos = System.nanoTime()
        lastFrameNanos = 0L
        recorder.event(
            DiagnosticChannels.PERFORMANCE, "SAMPLING_STARTED", DiagnosticStatus.RUNNING,
            "window_ms=$durationMs", mapOf("window_ms" to durationMs),
        )
        Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!running.get()) return
                if (lastFrameNanos != 0L) {
                    val delta = frameTimeNanos - lastFrameNanos
                    if (delta > 0) {
                        intervals.add(delta)
                        csv.appendText(
                            "${intervals.size},$delta,${delta / 1_000_000.0}\n",
                            Charsets.UTF_8,
                        )
                    }
                }
                lastFrameNanos = frameTimeNanos
                if (frameTimeNanos - startNanos >= durationMs * 1_000_000L) {
                    stop("window_elapsed")
                } else {
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
        })
        mainHandler.postDelayed({ if (running.get()) stop("timeout_guard") }, durationMs + 2_000L)
    }

    fun stop(reason: String = "export_requested"): FrameStats? {
        if (!running.compareAndSet(true, false)) return currentStats()
        val stats = PerformanceMath.summarize(intervals)
        recorder.event(
            DiagnosticChannels.PERFORMANCE, "SAMPLING_STOPPED",
            if (stats != null) DiagnosticStatus.PASS else DiagnosticStatus.NOT_EXECUTED,
            "reason=$reason samples=${intervals.size}",
            mapOf("reason" to reason, "samples" to intervals.size),
        )
        return stats
    }

    fun currentStats(): FrameStats? = PerformanceMath.summarize(intervals)

    companion object {
        const val DEFAULT_WINDOW_MS = 10_000L
    }
}
