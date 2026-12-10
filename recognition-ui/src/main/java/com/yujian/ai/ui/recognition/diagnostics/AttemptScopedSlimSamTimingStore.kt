package com.yujian.ai.ui.recognition.diagnostics

import com.yujian.ai.ai.subject.SlimSamRuntimeEvent

/** Attempt-owned view of the existing SlimSAM event stream; rejects cross-Attempt rows and retries. */
class AttemptScopedSlimSamTimingStore(
    private val maxEvents: Int = RecognitionSessionEvidenceRecorder.MAX_RETAINED_SLIM_SAM_EVENTS,
) {
    private data class EventKey(
        val sessionId: String,
        val attemptId: String,
        val imageId: String,
        val photoSha256: String,
        val stage: String,
        val event: String,
        val startNs: Long,
        val endNs: Long,
    )

    private val lock = Any()
    private var identity: RecognitionEvidenceIdentity? = null
    private val events = linkedMapOf<EventKey, SlimSamRuntimeEvent>()

    init { require(maxEvents > 0) }

    fun beginAttempt(activeIdentity: RecognitionEvidenceIdentity) = synchronized(lock) {
        identity = activeIdentity
        events.clear()
    }

    fun record(event: SlimSamRuntimeEvent): Boolean = synchronized(lock) {
        val active = identity ?: return@synchronized false
        if (event.eventName.isBlank() || event.recognitionSessionId != active.sessionId ||
            event.recognitionAttemptId != active.attemptId || event.imageId != active.imageId ||
            event.photoSha256 != active.photoSha256
        ) return@synchronized false
        val key = EventKey(
            event.recognitionSessionId, event.recognitionAttemptId, event.imageId, event.photoSha256,
            event.stageName, event.eventName, event.startUptimeNs, event.endUptimeNs,
        )
        if (events.containsKey(key)) return@synchronized false
        events[key] = event
        while (events.size > maxEvents) events.remove(events.entries.first().key)
        true
    }

    fun recordAll(rows: Iterable<SlimSamRuntimeEvent>): Int {
        var accepted = 0
        rows.forEach { if (record(it)) accepted++ }
        return accepted
    }

    fun snapshot(): List<SlimSamRuntimeEvent> = synchronized(lock) { events.values.toList() }
}
