package com.example.waterworld.host

import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * P0-03: process-level prewarm lifecycle invariants for [WaterWorldProductionPreloader].
 *
 * Verifies (without decoding Android assets, via the test seam):
 *  - startPreload is idempotent: one Future per stage, reused across repeated calls
 *  - concurrent callers share the exact same in-flight Future (no duplicate initialization)
 *  - a failed attempt clears only its own future and retries at most MAX_ATTEMPTS (=2)
 *  - attempts are bounded: a third caller after exhaustion fails fast, never re-schedules forever
 *  - cancelling one recognition wait does not cancel process-owned asset prewarming
 *  - orb and glyph stages fail independently (one failure never cancels the other's future)
 *  - a second "recognition" (second startPreload) does not re-initialize a successful future
 */
object WaterWorldProductionPreloaderTestCases {
    fun runAll(): List<Pair<String, () -> Unit>> = listOf(
        "startPreloadSchedulesExactlyOneFuturePerStageAndReusesIt" to ::startPreloadSchedulesExactlyOneFuturePerStageAndReusesIt,
        "concurrentStartPreloadCallersShareTheSameFuture" to ::concurrentStartPreloadCallersShareTheSameFuture,
        "successfulFutureIsNeverReinitializedBySecondRecognition" to ::successfulFutureIsNeverReinitializedBySecondRecognition,
        "failedAttemptIsRetriedAtMostMaxAttempts" to ::failedAttemptIsRetriedAtMostMaxAttempts,
        "consumerCancellationDoesNotCancelProcessPreload" to ::consumerCancellationDoesNotCancelProcessPreload,
        "orbFailureDoesNotCancelGlyphFuture" to ::orbFailureDoesNotCancelGlyphFuture,
    )

    private fun reset() = WaterWorldProductionPreloader.resetForTest()

    /** Allocates a type instance without invoking its constructor (types require Android/asset state). */
    @Suppress("UNCHECKED_CAST")
    private fun <T> uninitialized(clazz: Class<T>): T {
        val field = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null) as sun.misc.Unsafe
        return unsafe.allocateInstance(clazz) as T
    }


    private fun startPreloadSchedulesExactlyOneFuturePerStageAndReusesIt() {
        reset()
        val orbCalls = AtomicInteger()
        val glyphCalls = AtomicInteger()
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable { orbCalls.incrementAndGet(); uninitialized(com.example.waterworld.WaterWorldAssetStaging.StagedScene::class.java) },
            glyph = Callable { glyphCalls.incrementAndGet(); uninitialized(WaterWorldGlyphCpuAssets::class.java) },
        )
        try {
            // Context is never touched when a test task is installed (no asset access).
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            val first = WaterWorldProductionPreloader.previewStateForTest()
            check(first.orbAttempts == 1 && first.glyphAttempts == 1) { "first schedule must attempt once: $first" }
            check(first.orbFutureScheduled && first.glyphFutureScheduled) { "both futures must be scheduled: $first" }
            // Repeated calls (e.g. a second recognition) reuse the same Future objects.
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            val second = WaterWorldProductionPreloader.previewStateForTest()
            check(second.orbAttempts == 1 && second.glyphAttempts == 1) { "repeat calls must not re-schedule: $second" }
            check(second.orbFutureIdentity == first.orbFutureIdentity) { "orb Future object must be reused" }
            check(second.glyphFutureIdentity == first.glyphFutureIdentity) { "glyph Future object must be reused" }
        } finally { reset() }
    }

    private fun concurrentStartPreloadCallersShareTheSameFuture() {
        reset()
        val gate = CountDownLatch(1)
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable { gate.await(5, TimeUnit.SECONDS); uninitialized(com.example.waterworld.WaterWorldAssetStaging.StagedScene::class.java) },
            glyph = Callable { gate.await(5, TimeUnit.SECONDS); uninitialized(WaterWorldGlyphCpuAssets::class.java) },
        )
        try {
            val threads = 8
            val ready = CountDownLatch(threads)
            val go = CountDownLatch(1)
            val errors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()
            val workers = (1..threads).map {
                Thread {
                    ready.countDown()
                    go.await(5, TimeUnit.SECONDS)
                    runCatching { WaterWorldProductionPreloader.startPreloadUnchecked(null) }
                        .onFailure { errors.add(it) }
                }
            }
            workers.forEach { it.start() }
            ready.await(5, TimeUnit.SECONDS)
            go.countDown()
            workers.forEach { it.join(5000) }
            check(errors.isEmpty()) { "concurrent start failed: ${errors.first()}" }
            val snapshot = WaterWorldProductionPreloader.previewStateForTest()
            check(snapshot.orbAttempts == 1 && snapshot.glyphAttempts == 1) { "one initialisation only: $snapshot" }
            gate.countDown()
        } finally { reset() }
    }

    private fun successfulFutureIsNeverReinitializedBySecondRecognition() {
        reset()
        val orbCalls = AtomicInteger()
        val glyphCalls = AtomicInteger()
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable { orbCalls.incrementAndGet(); uninitialized(com.example.waterworld.WaterWorldAssetStaging.StagedScene::class.java) },
            glyph = Callable { glyphCalls.incrementAndGet(); uninitialized(WaterWorldGlyphCpuAssets::class.java) },
        )
        try {
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            val first = WaterWorldProductionPreloader.previewStateForTest()
            // wait until both finish (the fake tasks complete immediately)
            WaterWorldProductionPreloader.awaitOrbSceneForTest()
            WaterWorldProductionPreloader.awaitGlyphForTest()
            // Second recognition: calls startPreload again; must not schedule new work.
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            val second = WaterWorldProductionPreloader.previewStateForTest()
            check(second.orbAttempts == first.orbAttempts && second.glyphAttempts == first.glyphAttempts) {
                "successful prewarm must not be re-initialized: $first -> $second"
            }
            check(orbCalls.get() == 1 && glyphCalls.get() == 1) { "tasks ran more than once" }
        } finally { reset() }
    }

    private fun failedAttemptIsRetriedAtMostMaxAttempts() {
        reset()
        val orbCalls = AtomicInteger()
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable {
                orbCalls.incrementAndGet()
                throw IllegalStateException("FAKE_ORB_FAILURE")
            },
            glyph = Callable { uninitialized(WaterWorldGlyphCpuAssets::class.java) },
        )
        try {
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            val firstFailure = runCatching { WaterWorldProductionPreloader.awaitOrbSceneForTest() }.exceptionOrNull()
            check(firstFailure != null) { "first attempt must throw" }
            val retried = WaterWorldProductionPreloader.previewStateForTest()
            check(retried.orbAttempts == 2) { "failure must trigger exactly one controlled retry: $retried" }
            val secondFailure = runCatching { WaterWorldProductionPreloader.awaitOrbSceneForTest() }.exceptionOrNull()
            check(secondFailure != null) { "second attempt must throw" }
            // Attempts exhausted: a further call must not schedule a third attempt.
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            val after = WaterWorldProductionPreloader.previewStateForTest()
            check(after.orbAttempts == 2) { "retry budget must be bounded at MAX_ATTEMPTS: $after" }
            check(orbCalls.get() == 2) { "orb task ran ${orbCalls.get()} times, expected 2" }
        } finally { reset() }
    }

    private fun orbFailureDoesNotCancelGlyphFuture() {
        reset()
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable { throw IllegalStateException("FAKE_ORB_FAILURE") },
            glyph = Callable { uninitialized(WaterWorldGlyphCpuAssets::class.java) },
        )
        try {
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            runCatching { WaterWorldProductionPreloader.awaitOrbSceneForTest() }
            val state = WaterWorldProductionPreloader.previewStateForTest()
            check(state.glyphFutureScheduled) { "glyph future must survive an orb failure: $state" }
            // glyph must still complete successfully
            WaterWorldProductionPreloader.awaitGlyphForTest()
        } finally { reset() }
    }

    private fun consumerCancellationDoesNotCancelProcessPreload() {
        reset()
        val loadStarted = CountDownLatch(1)
        val releaseLoad = CountDownLatch(1)
        val consumerEnteredWait = CountDownLatch(1)
        val loadCalls = AtomicInteger()
        val consumerFailure = java.util.concurrent.atomic.AtomicReference<Throwable?>()
        WaterWorldProductionPreloader.installSchedulersForTest(
            orb = Callable {
                loadCalls.incrementAndGet()
                loadStarted.countDown()
                check(releaseLoad.await(5, TimeUnit.SECONDS)) { "test did not release the process preload" }
                uninitialized(com.example.waterworld.WaterWorldAssetStaging.StagedScene::class.java)
            },
            glyph = Callable { uninitialized(WaterWorldGlyphCpuAssets::class.java) },
        )
        try {
            WaterWorldProductionPreloader.startPreloadUnchecked(null)
            check(loadStarted.await(5, TimeUnit.SECONDS)) { "process preload did not start" }
            val consumer = Thread {
                consumerEnteredWait.countDown()
                try {
                    WaterWorldProductionPreloader.awaitOrbSceneForTest()
                } catch (failure: Throwable) {
                    consumerFailure.set(failure)
                }
            }
            consumer.start()
            check(consumerEnteredWait.await(5, TimeUnit.SECONDS)) { "consumer did not begin waiting" }
            consumer.interrupt()
            consumer.join(5_000)
            check(!consumer.isAlive) { "cancelled consumer should return promptly" }
            check(consumerFailure.get() is InterruptedException) {
                "consumer interruption should be reported without cancelling the shared load: ${consumerFailure.get()}"
            }

            releaseLoad.countDown()
            WaterWorldProductionPreloader.awaitOrbSceneForTest()
            check(loadCalls.get() == 1) { "a cancelled consumer must not duplicate the process load: ${loadCalls.get()}" }
            check(WaterWorldProductionPreloader.previewStateForTest().orbFutureScheduled) {
                "process-owned preload should remain ready after one consumer leaves"
            }
        } finally {
            releaseLoad.countDown()
            reset()
        }
    }
}

/** JUnit wrapper so the Gradle test runner discovers each P0-03 preloader invariant. */
class WaterWorldProductionPreloaderCheckTest {
    @org.junit.Test fun startPreloadSchedulesExactlyOneFuturePerStageAndReusesIt() = runCase(0)
    @org.junit.Test fun concurrentStartPreloadCallersShareTheSameFuture() = runCase(1)
    @org.junit.Test fun successfulFutureIsNeverReinitializedBySecondRecognition() = runCase(2)
    @org.junit.Test fun failedAttemptIsRetriedAtMostMaxAttempts() = runCase(3)
    @org.junit.Test fun consumerCancellationDoesNotCancelProcessPreload() = runCase(4)
    @org.junit.Test fun orbFailureDoesNotCancelGlyphFuture() = runCase(5)
    private fun runCase(index: Int) = WaterWorldProductionPreloaderTestCases.runAll()[index].second.invoke()
}
