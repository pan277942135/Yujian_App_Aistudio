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
    private var runtimeSessionGeneration = 0L
    private val runtimeSessionEvents = linkedMapOf<EventKey, SlimSamRuntimeEvent>()

    init { require(maxEvents > 0) }

    fun beginAttempt(activeIdentity: RecognitionEvidenceIdentity) = synchronized(lock) {
        identity = activeIdentity
        events.clear()
    }

    fun record(event: SlimSamRuntimeEvent): Boolean = synchronized(lock) {
        if (isUnscopedRuntimeSessionEvent(event)) {
            val generation = event.sessionGeneration ?: return@synchronized false
            if (generation <= 0L || generation < runtimeSessionGeneration) return@synchronized false
            if (generation > runtimeSessionGeneration) {
                runtimeSessionGeneration = generation
                runtimeSessionEvents.clear()
            }
            val key = event.toEventKey()
            if (runtimeSessionEvents.containsKey(key)) return@synchronized false
            runtimeSessionEvents[key] = event
            while (runtimeSessionEvents.size > MAX_RUNTIME_SESSION_EVENTS) {
                runtimeSessionEvents.remove(runtimeSessionEvents.entries.first().key)
            }
            return@synchronized true
        }
        val active = identity ?: return@synchronized false
        if (event.eventName.isBlank() || event.recognitionSessionId != active.sessionId ||
            event.recognitionAttemptId != active.attemptId || event.imageId != active.imageId ||
            event.photoSha256 != active.photoSha256
        ) return@synchronized false
        val key = event.toEventKey()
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

    fun snapshot(): List<SlimSamRuntimeEvent> = synchronized(lock) {
        (runtimeSessionEvents.values + events.values).sortedBy { it.startUptimeNs }
    }

    private fun SlimSamRuntimeEvent.toEventKey() = EventKey(
        recognitionSessionId, recognitionAttemptId, imageId, photoSha256,
        stageName, eventName, startUptimeNs, endUptimeNs,
    )

    private fun isUnscopedRuntimeSessionEvent(event: SlimSamRuntimeEvent): Boolean =
        event.eventName.isNotBlank() &&
            event.recognitionSessionId.isBlank() && event.recognitionAttemptId.isBlank() &&
            event.imageId.isBlank() && event.photoSha256.isBlank() &&
            event.stageName in RUNTIME_SESSION_STAGE_NAMES

    private companion object {
        const val MAX_RUNTIME_SESSION_EVENTS = 64
        val RUNTIME_SESSION_STAGE_NAMES = setOf(
            "ORT_INITIALIZATION",
            "VISION_SESSION_CREATE",
            "DECODER_SESSION_CREATE",
            "DECODER_REAL_SMOKE_CHECK",
        )
    }
}
