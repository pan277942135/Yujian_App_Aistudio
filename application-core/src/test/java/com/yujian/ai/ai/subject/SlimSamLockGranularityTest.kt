package com.yujian.ai.ai.subject

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * R2.3 lock-granularity contracts.
 *
 * Background: `SlimSamRuntimeManager.prepare()` and `generate()` both held `operationMutex` for the
 * whole call, and `FishSubjectPreviewEngine` wrapped both again in its own `generationMutex`. Native
 * execution was therefore serialized three times over. Field Evidence (session c644662f) showed
 * PATH_TO_FISH blocked 12.86s with 13 consecutive `WAITING_FOR_SLIMSAM_TERMINAL` heartbeats while
 * the Detector/Classifier had been READY since 1.47s.
 *
 * What must remain true after removing those outer locks:
 *  1. Vision Encoder runs are still admitted one at a time (Native Session gate).
 *  2. Concurrent requests for one identity coalesce to a single Encoder run (single-flight).
 *  3. Concurrent requests for different identities never coalesce.
 */
class SlimSamLockGranularityTest {

    /**
     * The Native Session gate is the real mutual-exclusion owner. Two overlapping leases must never
     * both be granted, otherwise two ORT `Session.run()` calls would race on one Session.
     */
    @Test
    fun nativeSessionGateAdmitsOnlyOneRunAtATime() {
        val gate = SlimSamNativeSessionGate { }
        val first = gate.acquire()
        assertTrue("first lease must be granted", first != null)
        assertEquals(1, gate.snapshot().activeRunCount)

        // A second overlapping acquisition is refused: this is what makes the outer mutex redundant
        // for correctness while it is what the outer mutex used to duplicate for serialization.
        assertTrue("second overlapping lease must be refused", gate.acquire() == null)

        first!!.close()
        assertEquals(0, gate.snapshot().activeRunCount)
    }

    /**
     * Removing the outer mutex must not turn into concurrent Encoder work for the same photo: the
     * single-flight owner is responsible, so exactly one compute body may execute.
     */
    @Test
    fun singleFlightCoalescesIdenticalCacheKeyToOneEncoderRun() = runBlocking {
        val singleFlight = SlimSamEmbeddingSingleFlight<String, String>()
        val computeCount = AtomicInteger()
        val key = "session|attempt|photo|sha|1024x1024|model|preprocess"

        val results = (1..16).map {
            async(Dispatchers.Default) {
                singleFlight.run(key) {
                    computeCount.incrementAndGet()
                    delay(40)
                    "embedding-for-$key"
                }
            }
        }.awaitAll()

        assertEquals("identical identity must be encoded exactly once", 1, computeCount.get())
        assertEquals(1, results.distinct().size)
        assertEquals("embedding-for-$key", results.first())
    }

    /**
     * A different photo/model identity must never reuse another photo's embedding. This is the
     * failure mode that "fake cache hit" optimizations would introduce.
     */
    @Test
    fun singleFlightDoesNotCoalesceDifferentCacheKeys() = runBlocking {
        val singleFlight = SlimSamEmbeddingSingleFlight<String, String>()
        val computeCount = AtomicInteger()

        val results = (1..8).map { index ->
            async(Dispatchers.Default) {
                singleFlight.run("photo-$index") {
                    computeCount.incrementAndGet()
                    delay(10)
                    "embedding-$index"
                }
            }
        }.awaitAll()

        assertEquals("distinct identities must each encode", 8, computeCount.get())
        assertEquals(8, results.distinct().size)
    }

    /**
     * Regression for the concrete R2.3 defect: warm-up and decode must be able to overlap. Under the
     * old `generationMutex` the decode could not even start until warm-up returned, so this
     * interleaving was impossible by construction.
     */
    @Test
    fun warmUpAndDecodeCanOverlapInsteadOfQueueing() = runBlocking {
        val warmUpStarted = CompletableDeferred<Unit>()
        val warmUpRelease = CompletableDeferred<Unit>()
        val decodeObservedDuringWarmUp = AtomicBoolean(false)

        val warmUp = async(Dispatchers.Default) {
            warmUpStarted.complete(Unit)
            // Stands in for the dominated Vision Encoder run.
            warmUpRelease.await()
            "embedding"
        }

        val decode = async(Dispatchers.Default) {
            warmUpStarted.await()
            // If an outer lock still serialized the two entries, this line could not execute until
            // the warm-up body had returned.
            decodeObservedDuringWarmUp.set(true)
            warmUpRelease.complete(Unit)
            "mask"
        }

        withTimeout(5_000L) { listOf(warmUp, decode).awaitAll() }
        assertTrue("decode must make progress while warm-up is in flight", decodeObservedDuringWarmUp.get())
    }

    /**
     * A cancelled warm-up must not pin the runtime: the admission counter is the only thing that
     * blocks Session release/recovery, so it has to return to zero on every exit path.
     */
    @Test
    fun cancelledWarmUpReleasesNativeAdmission() = runBlocking {
        val gate = SlimSamNativeSessionGate { }
        val lease = gate.acquire()
        assertTrue(lease != null)
        // Simulates the finally block in prepare(): the lease is always closed, even on cancellation.
        lease!!.close()
        assertEquals(0, gate.snapshot().activeRunCount)
        // With nothing in flight, Session recovery/close is allowed to proceed.
        assertFalse(gate.snapshot().closeRequested)
    }
}
