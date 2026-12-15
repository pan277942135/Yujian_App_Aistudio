package com.yujian.ai.ai.subject.segmentation

/**
 * Serializes publication identity independently of engine implementation. New attempts and
 * generations supersede older work within the same session; separate sessions remain independent.
 */
class SegmentationRequestLedger {
    private data class SessionSlot(
        val generation: Long,
        val attemptId: String,
        val requestId: String,
    )

    private data class AttemptKey(val sessionId: String, val attemptId: String)

    private val sessions = mutableMapOf<String, SessionSlot>()
    private val requests = mutableMapOf<String, SegmentationRequestIdentity>()
    private val publishedRequestIds = mutableSetOf<String>()
    private val cancelledAttempts = mutableSetOf<AttemptKey>()
    private var released = false

    @Synchronized
    fun begin(identity: SegmentationRequestIdentity): Boolean {
        if (released || AttemptKey(identity.sessionId, identity.attemptId) in cancelledAttempts) return false
        if (identity.requestId in requests) return false
        val previous = sessions[identity.sessionId]
        if (previous != null && identity.generation < previous.generation) return false
        sessions[identity.sessionId] = SessionSlot(identity.generation, identity.attemptId, identity.requestId)
        requests[identity.requestId] = identity
        return true
    }

    @Synchronized
    fun canPublish(identity: SegmentationRequestIdentity): Boolean {
        if (released || AttemptKey(identity.sessionId, identity.attemptId) in cancelledAttempts) return false
        return sessions[identity.sessionId] == SessionSlot(identity.generation, identity.attemptId, identity.requestId) &&
            requests[identity.requestId] == identity
    }

    /** Atomically commits the caller-visible result against cancellation and newer generations. */
    @Synchronized
    fun claimPublication(identity: SegmentationRequestIdentity): Boolean {
        if (!canPublish(identity) || identity.requestId in publishedRequestIds) return false
        publishedRequestIds += identity.requestId
        return true
    }

    @Synchronized
    fun finish(identity: SegmentationRequestIdentity) {
        if (requests[identity.requestId] == identity) {
            requests.remove(identity.requestId)
            publishedRequestIds.remove(identity.requestId)
        }
    }

    @Synchronized
    fun cancel(sessionId: String, attemptId: String): Boolean {
        if (sessionId.isBlank() || attemptId.isBlank()) return false
        val key = AttemptKey(sessionId, attemptId)
        val activeForAttempt = requests.values.filter { it.sessionId == sessionId && it.attemptId == attemptId }
        if (activeForAttempt.isNotEmpty() && activeForAttempt.all { it.requestId in publishedRequestIds }) return false
        val firstCancel = cancelledAttempts.add(key)
        return firstCancel || activeForAttempt.isNotEmpty()
    }

    @Synchronized
    fun release() {
        released = true
        requests.clear()
        publishedRequestIds.clear()
        sessions.clear()
        cancelledAttempts.clear()
    }

    @Synchronized
    fun activeRequestCount(): Int = requests.size
}
