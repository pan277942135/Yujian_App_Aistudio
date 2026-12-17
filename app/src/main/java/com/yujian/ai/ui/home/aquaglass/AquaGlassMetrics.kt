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
    private val blurFallbacks = AtomicLong(0)
    private val logs = CopyOnWriteArrayList<String>()
    private val lastFrameClockNanos = AtomicLong(-1)
    private val geometry = java.util.concurrent.atomic.AtomicReference<AquaGlassGeometryEvidence?>(null)

    /** R3-02: the last solved geometry (single source of truth for bounds/overflows/version). */
    fun recordGeometry(evidence: AquaGlassGeometryEvidence) { geometry.set(evidence) }

    fun geometryEvidence(): AquaGlassGeometryEvidence? = geometry.get()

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

    /** F04: a real-blur allocation failed and the honest filtered-photo fallback was used. */
    fun recordBandBlurFallback() { blurFallbacks.incrementAndGet() }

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
        append(",\"blurFallbacks\":").append(blurFallbacks.get())
        append(",\"geometryVersion\":\"").append(geometry.get()?.geometryVersion ?: NOT_MEASURED).append("\"")
        append(",\"geometryPolicy\":\"").append(geometry.get()?.policy ?: NOT_MEASURED).append("\"")
        append("}")
    }

    /** Test-only reset so each assertion starts from a clean, honest baseline. */
    fun resetForTest() {
        firstFrameMs.set(-1); mapsDecodeMs.set(-1)
        cacheHits.set(0); cacheMisses.set(0); bitmapBytesPeak.set(-1); gpuReleased.set(0)
        blurFallbacks.set(0)
        logs.clear(); lastFrameClockNanos.set(-1); geometry.set(null)
    }
}

/**
 * R3-02 evidence sink. Holds the solver's own record of every geometry it produced so an Evidence
 * dump can prove which bounds, baselines and overflows the *production* solve returned — not a
 * re-derived value computed later by the report.
 */
internal object AquaGlassEvidenceLog {
    private val geometries = CopyOnWriteArrayList<String>()

    fun recordGeometry(evidence: AquaGlassGeometryEvidence) {
        val line = geometryJson(evidence)
        geometries.add(line)
        while (geometries.size > MAX_GEOMETRY_RECORDS) geometries.removeAt(0)
        android.util.Log.i("AquaGlassGeometry", line)
    }

    fun geometryRecords(): List<String> = geometries.toList()

    fun clearForTest() { geometries.clear() }

    private const val MAX_GEOMETRY_RECORDS = 32

    /** One flat JSON object per solve; strings kept verbatim so evidence files cite production. */
    fun geometryJson(e: AquaGlassGeometryEvidence): String = buildString {
        append("{\"geometryVersion\":\"").append(e.geometryVersion).append("\"")
        append(",\"policy\":\"").append(e.policy).append("\"")
        append(",\"viewportDp\":\"").append(e.viewportWidthDp).append('x').append(e.viewportHeightDp).append("\"")
        append(",\"safeTopDp\":").append(e.safeTopDp)
        append(",\"safeBottomDp\":").append(e.safeBottomDp)
        append(",\"safeAreaCenterYDp\":").append(e.safeAreaCenterYDp)
        append(",\"heroCenterYDp\":").append(e.heroCenterYDp)
        append(",\"heroCenterOffsetDp\":").append(e.heroCenterOffsetDp)
        append(",\"fontScale\":").append(e.fontScale)
        append(",\"scrollRangeDp\":").append(e.scrollRangeDp)
        append(",\"heroPagerGapDp\":").append(e.heroPagerGapDp)
        append(",\"pagerCtaGapDp\":").append(e.pagerCtaGapDp)
        append(",\"albumHeroGapDp\":").append(e.albumHeroGapDp)
        append(",\"statBrandGapDp\":").append(e.statBrandGapDp)
        append(",\"heroHeightOverflowDp\":").append(e.heroHeightOverflowDp)
        append(",\"ctaOverflowDp\":").append(e.ctaOverflowDp)
        append(",\"panelTextOverflowDp\":").append(e.panelTextOverflowDp)
        append(",\"heroWidthFraction\":").append(e.heroWidthFraction)
        append(",\"heroHeightFraction\":").append(e.heroHeightFraction)
        append(",\"textMetricSource\":\"").append(e.textMetricSource).append("\"")
        append(",\"bounds\":{")
        append(e.bounds.entries.joinToString(",") { "\"${it.key}\":\"${it.value}\"" })
        append("},\"baselines\":{")
        append(e.baselines.entries.joinToString(",") { "\"${it.key}\":${it.value}" })
        append("}}")
    }
}
