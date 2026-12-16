package com.yujian.ai.ui.recognition.diagnostics

import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executor
import java.util.concurrent.ThreadFactory
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Bounded single-writer queue for evidence work; rejection is explicit and never blocks callers. */
internal class RecognitionEvidenceWorkQueue(
    capacity: Int = DEFAULT_CAPACITY,
    threadName: String = "yujian-pixelcopy-evidence",
) : Executor, AutoCloseable {
    private val executor = ThreadPoolExecutor(
        1,
        1,
        0L,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(capacity.also { require(it > 0) }),
        ThreadFactory { runnable -> Thread(runnable, threadName).apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy(),
    )

    override fun execute(command: Runnable) = executor.execute(command)

    fun flush(timeoutMs: Long): Boolean = runCatching {
        executor.submit {}.get(timeoutMs.coerceAtLeast(1L), TimeUnit.MILLISECONDS)
        true
    }.getOrDefault(false)

    fun queuedTaskCount(): Int = executor.queue.size

    override fun close() {
        executor.shutdownNow()
    }

    companion object {
        const val DEFAULT_CAPACITY = 16
    }
}
