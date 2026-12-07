package com.yujian.ai.ai.subject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SlimSamNativePoisonClosureTest {
    @Test fun healthyGateAcceptsOneRun() {
        val gate = gate()
        assertTrue(gate.snapshot().acceptingRuns)
        assertNotNull(gate.acquire())
    }

    @Test fun activeRunLeaseExcludesAnotherNativeRun() {
        val gate = gate()
        val lease = gate.acquire()!!
        assertNull(gate.acquire())
        lease.close()
    }

    @Test fun closeRequestStopsAdmission() {
        val gate = gate()
        gate.requestClose()
        assertFalse(gate.snapshot().acceptingRuns)
        assertNull(gate.acquire())
    }

    @Test fun closeWaitsForTheActiveRunLease() {
        val closes = AtomicInteger()
        val gate = SlimSamNativeSessionGate { closes.incrementAndGet() }
        val lease = gate.acquire()!!
        gate.requestClose()
        assertEquals(0, closes.get())
        lease.close()
        assertEquals(1, closes.get())
    }

    @Test fun resourcesCloseExactlyOnce() {
        val closes = AtomicInteger()
        val gate = SlimSamNativeSessionGate { closes.incrementAndGet() }
        gate.requestClose()
        gate.requestClose()
        assertEquals(1, closes.get())
    }

    @Test fun poisonBlocksNewNativeRuns() {
        val gate = gate()
        gate.poison("NATIVE_TERMINATION_UNCONFIRMED", "run-1")
        assertFalse(gate.snapshot().acceptingRuns)
        assertNull(gate.acquire())
    }

    @Test fun poisonRetainsItsReasonAndRunIdentity() {
        val state = poisonedGate().snapshot()
        assertEquals("watchdog-expired", state.poisonReason)
        assertEquals("run-7", state.poisonRunId)
    }

    @Test fun duplicatePoisonDoesNotAdvanceGenerationTwice() {
        val gate = gate()
        gate.poison("first", "run-1")
        val generation = gate.snapshot().sessionGeneration
        gate.poison("second", "run-2")
        assertEquals(generation, gate.snapshot().sessionGeneration)
        assertEquals("first", gate.snapshot().poisonReason)
    }

    @Test fun poisonDefersSessionCloseUntilRunLeaseReturns() {
        val closes = AtomicInteger()
        val gate = SlimSamNativeSessionGate { closes.incrementAndGet() }
        val lease = gate.acquire()!!
        gate.poison("watchdog-expired", "run-1")
        assertEquals(0, closes.get())
        lease.close()
        assertEquals(1, closes.get())
    }

    @Test fun runLeaseReleaseIsIdempotent() {
        val gate = gate()
        val lease = gate.acquire()!!
        lease.close()
        lease.close()
        assertEquals(0, gate.snapshot().activeRunCount)
    }

    @Test fun failedResourceCloseIsNotReportedAsConfirmed() {
        val gate = SlimSamNativeSessionGate { error("close failed") }
        gate.requestClose()
        assertFalse(gate.snapshot().resourcesClosed)
        assertNotNull(gate.snapshot().resourceCloseFailure)
    }

    @Test fun poisonStateIsPublishedToRuntimeListener() {
        val gate = gate()
        var published: SlimSamNativeSessionSnapshot? = null
        gate.setStateListener { published = it }
        gate.poison("timeout", "run-1")
        assertTrue(requireNotNull(published).poisoned)
    }

    @Test fun nativeStartIsRecordedWithRunId() {
        val gate = gate()
        gate.observeNativeRunEvent("run-1", "NATIVE_RUN_STARTED")
        assertEquals("run-1", gate.snapshot().nativeRunId)
        assertTrue(gate.snapshot().nativeRunStarted)
    }

    @Test fun nativeReturnConfirmsRequestedTermination() {
        val gate = gate()
        gate.observeNativeRunEvent("run-1", "NATIVE_RUN_STARTED")
        gate.observeNativeRunEvent("run-1", "NATIVE_TERMINATE_REQUESTED")
        gate.observeNativeRunEvent("run-1", "NATIVE_RUN_RETURNED")
        assertTrue(gate.snapshot().terminationConfirmed)
    }

    @Test fun cleanupReceiptIsRecordedSeparatelyFromNativeReturn() {
        val gate = gate()
        gate.observeNativeRunEvent("run-1", "NATIVE_RUN_STARTED")
        gate.observeNativeRunEvent("run-1", "NATIVE_RUN_RETURNED")
        assertFalse(gate.snapshot().cleanupCompleted)
        gate.observeNativeRunEvent("run-1", "RESOURCE_CLEANUP_END")
        assertTrue(gate.snapshot().cleanupCompleted)
    }

    @Test fun recoveryRejectsGateWithoutPoison() {
        val state = gate().snapshot()
        assertFalse(state.canSafelyReinitialize())
    }

    @Test fun recoveryRejectsRunThatHasNotReturned() {
        val state = poisonedGate(activeLease = true).snapshot()
        assertFalse(state.canSafelyReinitialize())
    }

    @Test fun recoveryRejectsOutstandingLease() {
        val gate = poisonedGate(activeLease = true)
        gate.observeNativeRunEvent("run-7", "NATIVE_RUN_RETURNED")
        gate.observeNativeRunEvent("run-7", "RESOURCE_CLEANUP_END")
        assertFalse(gate.snapshot().canSafelyReinitialize())
    }

    @Test fun recoveryRequiresConfirmedSessionClose() {
        val gate = poisonedGate(closeFails = true)
        assertFalse(gate.snapshot().canSafelyReinitialize())
    }

    @Test fun recoveryAllowsOnlyReturnedRunWithReleasedLeaseAndClosedSession() {
        assertTrue(poisonedGate().snapshot().canSafelyReinitialize())
    }

    private fun gate() = SlimSamNativeSessionGate {}

    private fun poisonedGate(
        activeLease: Boolean = false,
        closeFails: Boolean = false,
    ): SlimSamNativeSessionGate {
        val gate = SlimSamNativeSessionGate {
            if (closeFails) error("close failed")
        }
        gate.setSessionGeneration(7L)
        val lease = gate.acquire()
        gate.observeNativeRunEvent("run-7", "NATIVE_RUN_STARTED")
        gate.observeNativeRunEvent("run-7", "NATIVE_TERMINATE_REQUESTED")
        gate.poison("watchdog-expired", "run-7")
        gate.observeNativeRunEvent("run-7", "NATIVE_RUN_RETURNED")
        gate.observeNativeRunEvent("run-7", "RESOURCE_CLEANUP_END")
        if (!activeLease) lease?.close()
        return gate
    }

    private fun SlimSamNativeSessionSnapshot.canSafelyReinitialize() =
        SlimSamSessionRecoveryReadiness.isSafe(
            poisoned = poisoned,
            generationInvalidated = generationInvalidated,
            nativeRunStarted = nativeRunStarted,
            nativeRunReturned = nativeRunReturned,
            activeRunLeaseCount = activeRunCount,
            oldSessionCloseConfirmed = resourcesClosed,
            closeFailure = resourceCloseFailure,
        )
}
