package com.yujian.ai.ai.subject.segmentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentationRequestLedgerTest {
    @Test
    fun newerAttemptSupersedesOnlyWithinItsSession() {
        val ledger = SegmentationRequestLedger()
        val old = identity("session-a", "attempt-1", 1, "request-1")
        val otherSession = identity("session-b", "attempt-1", 1, "request-2")
        val current = identity("session-a", "attempt-2", 2, "request-3")

        assertTrue(ledger.begin(old))
        assertTrue(ledger.begin(otherSession))
        assertTrue(ledger.begin(current))
        assertFalse(ledger.canPublish(old))
        assertTrue(ledger.canPublish(otherSession))
        assertTrue(ledger.canPublish(current))
        assertFalse(ledger.claimPublication(old))
        assertTrue(ledger.claimPublication(current))
        assertTrue(ledger.claimPublication(otherSession))
        assertEquals(3, ledger.activeRequestCount())
    }

    @Test
    fun cancellationAndReleaseRejectFuturePublicationAndRequests() {
        val ledger = SegmentationRequestLedger()
        val active = identity("session-c", "attempt-c", 1, "request-c")
        assertTrue(ledger.begin(active))
        assertTrue(ledger.cancel(active.sessionId, active.attemptId))
        assertFalse(ledger.canPublish(active))
        assertFalse(ledger.begin(identity("session-c", "attempt-c", 2, "request-c2")))

        ledger.release()
        assertEquals(0, ledger.activeRequestCount())
        assertFalse(ledger.begin(identity("session-new", "attempt-new", 1, "request-new")))
    }

    private fun identity(session: String, attempt: String, generation: Long, request: String) =
        SegmentationRequestIdentity("photo-$session", session, attempt, generation, request)
}
