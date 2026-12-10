package com.yujian.ai.ai.subject

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SlimSamNativeSessionGateQueueTest {
    @Test
    fun overlappingRequestWaitsAndIsAdmittedAfterCurrentNativeLease() = runBlocking {
        val gate = SlimSamNativeSessionGate { }
        val firstLease = gate.acquireQueued()!!
        val waiterEntered = CompletableDeferred<Unit>()
        val secondRequest = async(Dispatchers.Default) {
            waiterEntered.complete(Unit)
            gate.acquireQueued()
        }

        waiterEntered.await()
        delay(25)
        assertFalse("legal overlapping request must wait for the Native lease", secondRequest.isCompleted)
        assertEquals(1, gate.snapshot().activeRunCount)

        firstLease.close()
        val secondLease = withTimeout(2_000) { secondRequest.await() }
        assertNotNull("waiting request should be admitted instead of surfacing BUSY", secondLease)
        assertEquals(1, gate.snapshot().activeRunCount)
        secondLease!!.close()
        assertEquals(0, gate.snapshot().activeRunCount)
    }

    @Test
    fun cancellingQueuedRequestDoesNotLeakAdmissionOrBlockFollowingRequest() = runBlocking {
        val gate = SlimSamNativeSessionGate { }
        val firstLease = gate.acquireQueued()!!
        val waiterEntered = CompletableDeferred<Unit>()
        val cancelledRequest = async(Dispatchers.Default) {
            waiterEntered.complete(Unit)
            gate.acquireQueued()
        }

        waiterEntered.await()
        delay(25)
        assertFalse(cancelledRequest.isCompleted)
        cancelledRequest.cancelAndJoin()
        firstLease.close()

        val followingLease = withTimeout(2_000) { gate.acquireQueued() }
        assertNotNull("cancelled waiter must release its queue node", followingLease)
        followingLease!!.close()
        assertEquals(0, gate.snapshot().activeRunCount)
    }

    @Test
    fun closeRejectsQueuedRequestsAfterActiveLeaseIsReleased() = runBlocking {
        val closeCalls = AtomicInteger()
        val gate = SlimSamNativeSessionGate { closeCalls.incrementAndGet() }
        val firstLease = gate.acquireQueued()!!
        val waiterEntered = CompletableDeferred<Unit>()
        val queuedRequest = async(Dispatchers.Default) {
            waiterEntered.complete(Unit)
            gate.acquireQueued()
        }

        waiterEntered.await()
        delay(25)
        assertFalse(queuedRequest.isCompleted)
        gate.requestClose()
        firstLease.close()

        assertNull("closing Session must not grant a queued Native lease", withTimeout(2_000) { queuedRequest.await() })
        assertEquals(1, closeCalls.get())
        assertTrue(gate.snapshot().resourcesClosed)
        assertEquals(0, gate.snapshot().activeRunCount)
    }
}
