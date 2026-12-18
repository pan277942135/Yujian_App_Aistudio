package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R3 S-02: in production wiring (`awaitRealVisualReceipts = true`) the seven visual Gates that
 * used to degrade on timeout must stay WAITING for a genuine producer receipt instead.
 */
class RecognitionGateStrictVisualReceiptTest {

    private fun event(sequence: Long, name: String) = RecognitionGateEvent(name, sequence, RecognitionGateIdentity("a1"))

    private fun receiptFor(gateId: RecognitionGateId, monotonicTimestampMs: Long): RecognitionGateReceipt {
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        return RecognitionGateReceipt(
            receiptId = "rcpt-${gateId.name}",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = gateId,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = "s1",
            attemptId = "a1",
            photoId = "p1",
            photoIdentityHash = "ph1",
            sourceEventId = "src1",
            eventSequence = 999L,
            stageId = "stage1",
            monotonicTimestampMs = monotonicTimestampMs,
            resultStatus = "ACCEPTED",
        )
    }

    private fun armReturnRender(tracker: RecognitionGateDeadlineTracker) {
        tracker.armOnce(RecognitionGateId.REVEAL_DECISION, 0L)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.REVEAL_DECISION,
            event(tracker.nextExternalSequence(), RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.REVEAL_DECISION).successEvent),
            1L,
        ))
        tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 1L)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            event(tracker.nextExternalSequence(), RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.MASK_CONTOUR_PSTAR).successEvent),
            2L,
        ))
        tracker.armOnce(RecognitionGateId.PATH_BOUND, 2L)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.PATH_BOUND,
            event(tracker.nextExternalSequence(), RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.PATH_BOUND).successEvent),
            3L,
        ))
        requireNotNull(tracker.armOnce(RecognitionGateId.RETURN_RENDER, 3_000L))
    }

    @Test
    fun strictVisualGateTimeoutStaysWaitingAndNeverDegrades() {
        val tracker = RecognitionGateDeadlineTracker("a1", awaitRealVisualReceipts = true)
        armReturnRender(tracker)

        tracker.evaluateTimeouts(3_900L)
        val snapshot = tracker.snapshot(3_900L)
        val gate = snapshot.gates.getValue(RecognitionGateId.RETURN_RENDER)
        assertEquals(RecognitionGateRunStatus.WAITING, gate.status)
        assertFalse(gate.degraded)
        assertFalse(gate.renderSucceeded)
        assertFalse(gate.advancePermitted)
        assertTrue(tracker.degradedGates().isEmpty())
        assertFalse(tracker.authorizeAdvance(setOf(RecognitionGateId.RETURN_RENDER)))
        assertEquals("VISUAL_GATE_TIMEOUT_AWAITING_RECEIPT", snapshot.firstFailure?.failureCategory)
        assertEquals(RecognitionGateFailureKind.SOFT_TIMEOUT, snapshot.firstFailure?.failureKind)
        // The deadline was re-armed, not expired.
        assertTrue(gate.deadlineUptimeMs > 3_900L)

        // Re-evaluating must not duplicate the evidence record.
        tracker.evaluateTimeouts(4_100L)
        assertEquals(
            1,
            tracker.failureRecordsSnapshot().count { it.gateId == RecognitionGateId.RETURN_RENDER },
        )
    }

    @Test
    fun lateRealReceiptAfterStrictTimeoutSatisfiesNonDegraded() {
        val tracker = RecognitionGateDeadlineTracker("a1", awaitRealVisualReceipts = true)
        armReturnRender(tracker)
        tracker.evaluateTimeouts(3_900L)
        // Real receipt arrives after the original deadline but before the re-armed one.
        assertTrue(tracker.acceptReceipt(receiptFor(RecognitionGateId.RETURN_RENDER, 4_000L), 4_050L))
        val gate = tracker.snapshot(4_050L).gates.getValue(RecognitionGateId.RETURN_RENDER)
        assertEquals(RecognitionGateRunStatus.SATISFIED, gate.status)
        assertFalse(gate.degraded)
        assertTrue(gate.renderSucceeded)
        assertNull(gate.degradedReason)
        assertTrue(tracker.degradedGates().isEmpty())
        assertTrue(tracker.authorizeAdvanceStrict(setOf(RecognitionGateId.RETURN_RENDER)))
    }

    @Test
    fun defaultLegacyTrackerStillDegradesOnTimeoutForUnchangedTests() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        armReturnRender(tracker)
        tracker.evaluateTimeouts(3_900L)
        val gate = tracker.snapshot(3_900L).gates.getValue(RecognitionGateId.RETURN_RENDER)
        assertEquals(RecognitionGateRunStatus.SATISFIED, gate.status)
        assertTrue(gate.degraded)
        assertTrue(tracker.degradedGates().contains(RecognitionGateId.RETURN_RENDER))
    }
}