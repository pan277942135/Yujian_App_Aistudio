package com.yujian.ai.ui.home.aquaglass

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicLong

/**
 * R2-09F: in-process metrics for the Aqua Glass home. Every field is measured at its real source:
 *  - [firstFrameMs]          wall clock from home enter to the first composed frame (produceState stopwatch)
 *  - [mapsDecodeMs]          wall clock around [AquaGlassFrozenStore.getOrLoad]
 *  - [cacheHits]/[cacheMisses] counted by [recordCardLayerCacheHit] / [recordCardLayerCacheMiss]
 *  - [frameTimesMs]          real per-frame intervals while the home is on screen (taken from
 *                             the [HomeMotionState.sceneTimeNanos] clock, the same clock the
 *                             bubbles and wave shaders consume — no synthetic frame counter)
 *  - [bitmapBytesPeak]       sum of all decoded frozen-map bitmap allocationByteCount at load/release
 *  - [gpuResourcesReleased]  count of [AquaGlassCardLayerCache.clear] / reuse events plus the
 *                             [AquaGlassFrozenStore.releaseForLowMemory] invocations that completed
 *
 * Any value that was never measured stays at [NOT_MEASURED]; nothing is filled with an expected
 * number. The [snapshot] strings are what Evidence dumps store verbatim.
 */
internal object AquaGlassMetrics {
    const val NOT_MEASURED = "NOT_MEASURED"

    private val firstFrameMs = AtomicLong(-1)
    private val mapsDecodeMs = AtomicLong(-1)
    private val cacheHits = AtomicLong(0)
    private val cacheMisses = AtomicLong(0)
    private val bitmapBytesPeak = AtomicLong(-1)
    private val gpuReleased = AtomicLong(0)
    private val logs = CopyOnWriteArrayList<String>()
    private val lastFrameClockNanos = AtomicLong(-1)

    fun recordFirstFrame(elapsedMs: Long) {
        if (elapsedMs >= 0 && firstFrameMs.get() < 0) firstFrameMs.compareAndSet(-1, elapsedMs)
    }

    fun recordMapsDecode(elapsedMs: Long) {
        if (elapsedMs >= 0) mapsDecodeMs.set(elapsedMs)
    }

    fun recordCardLayerCacheHit() { cacheHits.incrementAndGet() }
    fun recordCardLayerCacheMiss() { cacheMisses.incrementAndGet() }

    fun recordBitmapBytes(bytes: Long) {
        if (bytes > bitmapBytesPeak.get()) bitmapBytesPeak.set(bytes)
    }

    fun recordGpuResourceRelease() { gpuReleased.incrementAndGet() }

    /**
     * Frame interval sample taken from the motion clock. Repeated timestamps (same frame) are
     * ignored; negative intervals are rejected.
     */
    fun recordFrameInterval(previousNanos: Long, currentNanos: Long) {
        if (previousNanos < 0 || currentNanos <= previousNanos) return
        logs.add(((currentNanos - previousNanos) / 1_000_000.0).toString())
    }

    /** Sample the motion clock and record the interval since the previous sample (R2-09F). */
    fun recordFrameClockSample(currentNanos: Long) {
        val previous = lastFrameClockNanos.getAndSet(currentNanos)
        if (previous >= 0) recordFrameInterval(previous, currentNanos)
    }

    /** P95 computed from the real recorded intervals; [NOT_MEASURED] with no samples. */
    fun p95FrameMs(): String {
        val samples = logs.mapNotNull { it.toDoubleOrNull() }.sorted()
        if (samples.isEmpty()) return NOT_MEASURED
        val index = ((samples.size - 1) * 0.95).let { it.toInt().coerceIn(0, samples.size - 1) }
        return samples[index].toString()
    }

    fun hitRate(): String {
        val h = cacheHits.get(); val m = cacheMisses.get()
        val total = h + m
        if (total == 0L) return NOT_MEASURED
        return "%.4f".format(java.util.Locale.US, h.toDouble() / total)
    }

    fun snapshot(): String = buildString {
        append("{")
        append("\"firstFrameMs\":").append(if (firstFrameMs.get() < 0) "\"$NOT_MEASURED\"" else firstFrameMs.get().toString())
        append(",\"mapsDecodeMs\":").append(if (mapsDecodeMs.get() < 0) "\"$NOT_MEASURED\"" else mapsDecodeMs.get().toString())
        append(",\"cacheHitRate\":\"").append(hitRate()).append("\"")
        append(",\"cacheHits\":").append(cacheHits.get())
        append(",\"cacheMisses\":").append(cacheMisses.get())
        append(",\"p95FrameMs\":\"").append(p95FrameMs()).append("\"")
        append(",\"frameSampleCount\":").append(logs.size)
        append(",\"bitmapBytesPeak\":").append(if (bitmapBytesPeak.get() < 0) "\"$NOT_MEASURED\"" else bitmapBytesPeak.get().toString())
        append(",\"gpuResourcesReleased\":").append(gpuReleased.get())
        append("}")
    }

    /** Test-only reset so each assertion starts from a clean, honest baseline. */
    fun resetForTest() {
        firstFrameMs.set(-1); mapsDecodeMs.set(-1)
        cacheHits.set(0); cacheMisses.set(0); bitmapBytesPeak.set(-1); gpuReleased.set(0)
        logs.clear(); lastFrameClockNanos.set(-1)
    }
}
