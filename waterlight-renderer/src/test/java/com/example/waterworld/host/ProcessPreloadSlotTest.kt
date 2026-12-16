package com.example.waterworld.host

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessPreloadSlotTest {
    @Test
    fun concurrentConsumersShareOneLoadAndReadyValueSurvivesNewCycles() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            val slot = ProcessPreloadSlot<String>("glyph")
            val loads = AtomicInteger()
            val loader = { loads.incrementAndGet(); "ready" }
            val first = slot.request("v1", "attempt-1", executor, loader)
            val concurrent = slot.request("v1", "attempt-2", executor, loader)
            assertSame(first, concurrent)
            assertEquals("ready", first.get())
            assertEquals("ready", slot.request("v1", "attempt-3", executor, loader).get())
            assertEquals(1, loads.get())
            assertTrue(slot.snapshot().ready)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun transientFailureCanRetryOnceAndLaterAttemptCanReenter() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            val slot = ProcessPreloadSlot<String>("orb")
            val loads = AtomicInteger()
            val failing = { loads.incrementAndGet(); throw java.io.IOException("temporary asset read") }
            repeat(2) {
                try {
                    slot.request("v1", "attempt-1", executor, failing).get()
                } catch (_: ExecutionException) {
                    // Expected: the single retry is bounded within this request cycle.
                }
            }
            assertEquals(2, loads.get())
            assertEquals(2, slot.snapshot().attemptsInCycle)
            val recovered = slot.request("v1", "attempt-2", executor) {
                loads.incrementAndGet()
                "recovered"
            }
            assertEquals("recovered", recovered.get())
            assertEquals(3, loads.get())
            assertTrue(slot.snapshot().ready)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun deterministicShaFailureStaysVisibleUntilResourceVersionChanges() {
        val executor = Executors.newSingleThreadExecutor()
        try {
            val slot = ProcessPreloadSlot<String>("glyph")
            val loads = AtomicInteger()
            repeat(2) { cycle ->
                try {
                    slot.request("v1", "attempt-$cycle", executor) {
                        loads.incrementAndGet()
                        throw IllegalStateException("VISUAL_RESOURCE_SHA_MISMATCH:object_dissolve_behavior")
                    }.get()
                } catch (_: ExecutionException) {
                    // Expected deterministic source failure.
                }
            }
            assertEquals(1, loads.get())
            assertTrue(slot.snapshot().deterministicFailure)
            val recovered = slot.request("v2", "attempt-3", executor) { "updated-resource" }.get()
            assertEquals("updated-resource", recovered)
            assertFalse(slot.snapshot().deterministicFailure)
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun resourceVersionChangeDoesNotLetOldCompletionOverwriteNewGeneration() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            val slot = ProcessPreloadSlot<String>("glyph")
            val enteredOld = java.util.concurrent.CountDownLatch(1)
            val releaseOld = java.util.concurrent.CountDownLatch(1)
            val old = slot.request("v1", "attempt-1", executor) {
                enteredOld.countDown()
                releaseOld.await()
                "old"
            }
            assertTrue(enteredOld.await(2, java.util.concurrent.TimeUnit.SECONDS))
            val fresh = slot.request("v2", "attempt-2", executor) { "new" }
            assertEquals("new", fresh.get())
            releaseOld.countDown()
            assertEquals("old", old.get())
            assertEquals("new", slot.request("v2", "attempt-3", executor) { "wrong" }.get())
            assertEquals("v2", slot.snapshot().resourceVersion)
        } finally {
            executor.shutdownNow()
        }
    }
}
