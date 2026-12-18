package com.yujian.ai.diagnostics

import android.os.Debug
import android.util.Log

/**
 * DB R1 FINAL P1-02: low-overhead cold-start memory diagnostics.
 *
 * Records a single logcat line at explicit stage boundaries only (Application start,
 * before/after each model prewarm, before/after WaterWorld CPU staging, before/after a
 * low-memory release). No periodic polling is introduced, no user photo or private data
 * is ever read, and all stages share one monotonic time base (elapsed since class load).
 *
 * Fields: PSS (total Pss kB including native/graphics), Java heap used, native heap
 * allocated, the resource name and its attempt/generation counter.
 */
object StartupMemoryDiagnostics {
    private const val TAG = "YujianEngineStartup"
    private val originNs = System.nanoTime()

    fun record(stage: String, resource: String, generation: Long = 0L) {
        runCatching {
            val info = Debug.MemoryInfo()
            Debug.getMemoryInfo(info)
            val runtime = Runtime.getRuntime()
            val javaHeapKb = (runtime.totalMemory() - runtime.freeMemory()) / 1024L
            val nativeAllocatedKb = Debug.getNativeHeapAllocatedSize() / 1024L
            val elapsedMs = (System.nanoTime() - originNs) / 1_000_000L
            Log.i(
                TAG,
                "ENGINE_STARTUP_MEMORY stage=$stage resource=$resource generation=$generation " +
                    "elapsed_ms=$elapsedMs pss_kb=${info.totalPss} java_heap_kb=$javaHeapKb " +
                    "native_heap_allocated_kb=$nativeAllocatedKb",
            )
        }
    }
}
