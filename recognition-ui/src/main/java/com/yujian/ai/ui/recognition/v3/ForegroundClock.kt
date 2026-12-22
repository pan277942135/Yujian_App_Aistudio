package com.yujian.ai.ui.recognition.v3

/** Inference uses uptime directly. Only the visible reveal pauses. */
internal class ForegroundClock {
    private var pausedAt: Long? = null
    private var excluded = 0L
    fun start(now: Long) {
        excluded = 0L
        pausedAt = null
    }
    fun visibility(resumed: Boolean, now: Long) {
        if (!resumed && pausedAt == null) pausedAt = now
        if (resumed) pausedAt?.let {
            excluded += (now - it).coerceAtLeast(0)
            pausedAt = null
        }
    }
    fun time(now: Long) = (pausedAt ?: now) - excluded
}
