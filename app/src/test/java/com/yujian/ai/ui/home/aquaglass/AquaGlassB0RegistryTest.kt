package com.yujian.ai.ui.home.aquaglass

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * B00 regression: the old registry iterated a CopyOnWriteArrayList and called
 * `iterator.remove()` for dead weak refs, which throws UnsupportedOperationException on the main
 * thread inside onTrimMemory. These tests pin the lock/snapshot/outside-callback contract.
 */
class AquaGlassB0RegistryTest {

    private class FakeTarget(
        private val fail: Boolean = false,
        private val releaseImpl: (() -> Boolean)? = null,
    ) : AquaGlassB0Releasable {
        val releaseCalls = AtomicInteger(0)
        override fun releaseB0(): Boolean {
            releaseCalls.incrementAndGet()
            if (fail) throw IllegalStateException("simulated release failure")
            return releaseImpl?.invoke() ?: true
        }
    }

    @After
    fun tearDown() = AquaGlassB0Registry.clearForTest()

    @Test
    fun deadReferenceBetweenLiveTargets_isPurgedAndBothLiveReleased() {
        val first = FakeTarget()
        val second = FakeTarget()
        AquaGlassB0Registry.register(first)
        AquaGlassB0Registry.registerReferenceForTest(WeakReference(null))
        AquaGlassB0Registry.register(second)

        val result = AquaGlassB0Registry.releaseAll()

        assertEquals(2, result.liveTargets)
        assertEquals(2, result.released)
        assertEquals(0, result.failures)
        assertEquals(1, first.releaseCalls.get())
        assertEquals(1, second.releaseCalls.get())
        // Dead ref was removed under the lock; only the two live identities remain.
        assertEquals(2, AquaGlassB0Registry.liveCount())
    }

    @Test
    fun repeatedTrims_releaseEachLiveGeneration() {
        val target = FakeTarget() // each call simulates a freshly published B0 generation
        AquaGlassB0Registry.register(target)

        repeat(3) { AquaGlassB0Registry.releaseAll() }

        assertEquals(3, target.releaseCalls.get())
    }

    @Test
    fun noOpReleaseForAlreadyDroppedGeneration_isCountedNotTreatedAsFailure() {
        // First trim invalidates published work; second trim finds nothing to release.
        val calls = AtomicInteger(0)
        val target = FakeTarget { calls.incrementAndGet() == 1 }
        AquaGlassB0Registry.register(target)

        val first = AquaGlassB0Registry.releaseAll()
        val second = AquaGlassB0Registry.releaseAll()

        assertEquals(1, first.released)
        assertEquals(0, first.noOp)
        assertEquals(0, second.released)
        assertEquals(1, second.noOp)
        assertEquals(0, second.failures)
    }

    @Test
    fun targetRegisteredDuringReleaseCallback_survivesToNextPass() {
        lateinit var late: FakeTarget
        val registering = FakeTarget {
            AquaGlassB0Registry.register(late)
            true
        }
        late = FakeTarget()
        AquaGlassB0Registry.register(registering)

        val first = AquaGlassB0Registry.releaseAll()
        assertEquals(1, first.liveTargets)
        assertEquals(1, registering.releaseCalls.get())
        assertEquals(0, late.releaseCalls.get())

        // The registering target stays registered (live instances are retained), so the second
        // pass releases both it and the late-registered target.
        val second = AquaGlassB0Registry.releaseAll()
        assertEquals(2, second.liveTargets)
        assertEquals(2, registering.releaseCalls.get())
        assertEquals(1, late.releaseCalls.get())
    }

    @Test
    fun duplicateRegistrationOfSameIdentity_isDeduped() {
        val target = FakeTarget()
        repeat(4) { AquaGlassB0Registry.register(target) }

        AquaGlassB0Registry.releaseAll()

        assertEquals(1, target.releaseCalls.get())
        assertEquals(1, AquaGlassB0Registry.liveCount())
    }

    @Test
    fun failingTarget_doesNotAbortPassOrSkipOthers() {
        val broken = FakeTarget(fail = true)
        val healthy = FakeTarget()
        AquaGlassB0Registry.register(broken)
        AquaGlassB0Registry.register(healthy)

        val result = AquaGlassB0Registry.releaseAll()

        assertEquals(2, result.liveTargets)
        assertEquals(1, result.released)
        assertEquals(1, result.failures)
        assertEquals(1, healthy.releaseCalls.get())
    }

    @Test
    fun concurrentRegistrationAndRelease_neverThrowsAndEndsConsistent() {
        val threads = 8
        val perThread = 200
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        val done = CountDownLatch(threads)
        val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()

        repeat(threads) { t ->
            pool.execute {
                start.await()
                try {
                    repeat(perThread) { i ->
                        val target = FakeTarget()
                        AquaGlassB0Registry.register(target)
                        if ((t + i) % 3 == 0) AquaGlassB0Registry.releaseAll()
                    }
                } catch (e: Throwable) {
                    errors.add(e)
                } finally {
                    done.countDown()
                }
            }
        }
        start.countDown()
        assertTrue(done.await(30, TimeUnit.SECONDS))
        pool.shutdown()

        assertTrue("concurrent registry errors: ${errors.firstOrNull()}", errors.isEmpty())
        // Every remaining registration must still be a live, releasable identity.
        val final = AquaGlassB0Registry.releaseAll()
        assertTrue(final.failures == 0)
        assertEquals(AquaGlassB0Registry.liveCount(), final.liveTargets)
    }
}
