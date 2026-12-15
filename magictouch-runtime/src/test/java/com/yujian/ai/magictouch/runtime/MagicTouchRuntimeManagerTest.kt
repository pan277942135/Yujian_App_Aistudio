package com.yujian.ai.magictouch.runtime

import com.yujian.ai.ai.subject.segmentation.FishSegmentationEngine
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineCapabilities
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineDiagnostics
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineKind
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineState
import com.yujian.ai.ai.subject.segmentation.SegmentationRequest
import com.yujian.ai.ai.subject.segmentation.SegmentationResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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

            manager.releaseBestEffort()
            manager.releaseBestEffort()
            assertEquals(1, fakeEngine.releaseCalls)
            assertEquals(SegmentationEngineState.RELEASED, manager.state.value.state)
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

    private class FakeEngine : FishSegmentationEngine {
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

        override suspend fun initialize() {
            initializeCalls++
            state = SegmentationEngineState.READY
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
