package com.yujian.ai.magictouch.runtime

import com.yujian.ai.ai.subject.segmentation.FishSegmentationEngine
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineCapabilities
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineDiagnostics
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineKind
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineState
import com.yujian.ai.ai.subject.segmentation.SegmentationRequest
import com.yujian.ai.ai.subject.segmentation.SegmentationResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MagicTouchRuntimeManagerTest {
    @Test
    fun processManagerPreloadsOneRuntimeAndReleasesItOnce() = runBlocking {
        val fakeEngine = FakeEngine()
        var factoryCalls = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val manager = MagicTouchRuntimeManager(
                apiLevelProvider = { 28 },
                scope = scope,
                engineFactory = { factoryCalls++; fakeEngine },
            )

            manager.startPreload()
            val first = manager.engine()
            val second = manager.initialize()
            assertSame(first, second)
            assertSame(fakeEngine, first)
            assertEquals(1, factoryCalls)
            assertEquals(1, fakeEngine.initializeCalls)
            assertEquals(SegmentationEngineState.READY, manager.state.value.state)
            assertEquals(MagicTouchModelSpec.MODEL_SHA256, manager.state.value.modelSha256)
            assertEquals(1, fakeEngine.warmUpCalls)
            assertEquals(MagicTouchModelReadiness.WARM_READY, manager.state.value.readiness)

            manager.releaseBestEffort()
            manager.releaseBestEffort()
            assertEquals(1, fakeEngine.releaseCalls)
            assertEquals(SegmentationEngineState.RELEASED, manager.state.value.state)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun releasedRuntimeCanBeRecreatedWithANewGeneration() = runBlocking {
        val first = FakeEngine()
        val second = FakeEngine()
        val engines = ArrayDeque(listOf(first, second))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val manager = MagicTouchRuntimeManager(
                apiLevelProvider = { 28 },
                scope = scope,
                engineFactory = { engines.removeFirst() },
            )
            manager.startPreload()
            val firstGeneration = manager.state.value.runtimeGeneration
            assertEquals(MagicTouchModelReadiness.WARM_READY, manager.state.value.readiness)

            manager.releaseBestEffort()
            assertEquals(MagicTouchModelReadiness.RELEASED, manager.state.value.readiness)
            val recreated = manager.initialize()
            assertSame(second, recreated)
            assertTrue(manager.state.value.runtimeGeneration > firstGeneration)
            assertEquals(MagicTouchModelReadiness.MODEL_LOADED, manager.state.value.readiness)

            manager.startPreload()
            assertEquals(1, second.warmUpCalls)
            assertEquals(MagicTouchModelReadiness.WARM_READY, manager.state.value.readiness)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun recognitionPreemptsWarmInferenceAndReusesLoadedRuntime() = runBlocking {
        val warmupStarted = CompletableDeferred<Unit>()
        val fake = FakeEngine {
            warmupStarted.complete(Unit)
            awaitCancellation()
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val manager = MagicTouchRuntimeManager(
                apiLevelProvider = { 28 },
                scope = scope,
                engineFactory = { fake },
            )
            manager.startPreload()
            withTimeout(5_000L) { warmupStarted.await() }
            assertEquals(MagicTouchModelReadiness.WARMING, manager.state.value.readiness)

            assertSame(fake, withTimeout(5_000L) { manager.engine() })
            assertEquals(1, fake.initializeCalls)
            assertEquals(1, fake.warmUpCalls)
            assertEquals(MagicTouchModelReadiness.MODEL_LOADED, manager.state.value.readiness)
            assertTrue(manager.markWarmReady(manager.state.value.runtimeGeneration))
            assertEquals(MagicTouchModelReadiness.WARM_READY, manager.state.value.readiness)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun api24FailsClosedBeforeLoadingMediapipeRuntime() = runBlocking {
        var factoryCalls = 0
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val manager = MagicTouchRuntimeManager(
                apiLevelProvider = { 24 },
                scope = scope,
                engineFactory = { factoryCalls++; FakeEngine() },
            )

            val failure = runCatching { manager.initialize() }.exceptionOrNull()
            assertTrue(failure?.message.orEmpty().contains("MAGICTOUCH_UNSUPPORTED_API_LEVEL:24"))
            assertEquals(0, factoryCalls)
            assertEquals(SegmentationEngineState.FAILED, manager.state.value.state)
            assertTrue(manager.state.value.error.orEmpty().contains("requires=28"))
        } finally {
            scope.cancel()
        }
    }

    private class FakeEngine(private val warmUpBlock: suspend () -> Long = { 12L }) : FishSegmentationEngine {
        override var state = SegmentationEngineState.NOT_STARTED
            private set
        override val capabilities = SegmentationEngineCapabilities(
            kind = SegmentationEngineKind.MAGIC_TOUCH,
            minimumApi = 28,
            acceptsInteractivePrompt = true,
            serializesNativeCalls = true,
            supportsNativeCancellation = false,
        )
        var initializeCalls = 0
        var releaseCalls = 0
        var warmUpCalls = 0

        override suspend fun initialize() {
            initializeCalls++
            state = SegmentationEngineState.READY
        }

        override suspend fun warmUp(runtimeGeneration: Long): Long {
            warmUpCalls++
            return warmUpBlock()
        }

        override suspend fun segment(request: SegmentationRequest): SegmentationResult =
            error("Segmentation is not part of this lifecycle test")

        override fun cancel(sessionId: String, attemptId: String) = false

        override suspend fun release() {
            releaseCalls++
            state = SegmentationEngineState.RELEASED
        }

        override fun diagnosticsSnapshot() = SegmentationEngineDiagnostics(
            state = state,
            resources = com.yujian.ai.ai.subject.segmentation.SegmentationRuntimeResourceSnapshot(
                runtimeInstancesCreated = if (initializeCalls > 0) 1 else 0,
                runtimeInstancesReleased = if (releaseCalls > 0) 1 else 0,
            ),
        )
    }
}
