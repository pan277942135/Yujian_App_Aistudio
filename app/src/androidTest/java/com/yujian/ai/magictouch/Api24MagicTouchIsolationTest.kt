package com.yujian.ai.magictouch

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.YujianApplication
import com.yujian.ai.ai.subject.SlimSamRuntimeState
import com.yujian.ai.ai.subject.segmentation.FishSegmentationEngine
import com.yujian.ai.ai.subject.segmentation.FishSegmentationRuntimeFactory
import com.yujian.ai.ai.subject.segmentation.MagicTouchApiUnsupportedException
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineCapabilities
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineDiagnostics
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineKind
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineState
import com.yujian.ai.ai.subject.segmentation.SegmentationRequest
import com.yujian.ai.ai.subject.segmentation.SegmentationResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

@RunWith(AndroidJUnit4::class)
class Api24MagicTouchIsolationTest {
    @Test
    fun api24To27RejectsMagicTouchBeforeInvokingTheRuntimeLoader() {
        assertTrue("This test must run on API24–27", Build.VERSION.SDK_INT in 24..27)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val application = context.applicationContext as YujianApplication
        runBlocking { withTimeout(90_000L) { application.slimSamRuntimeManager.awaitReady() } }
        assertEquals(SlimSamRuntimeState.READY, application.slimSamRuntimeManager.state.value.state)
        var runtimeLoaderCalled = false
        val factory = FishSegmentationRuntimeFactory(
            apiLevel = Build.VERSION.SDK_INT,
            magicTouchLoader = {
                runtimeLoaderCalled = true
                throw AssertionError("API24 must not resolve the API28 implementation")
            },
        )

        val error = runCatching { factory.createMagicTouchValidationEngine(context) }.exceptionOrNull()
        assertTrue(error is MagicTouchApiUnsupportedException)
        assertFalse(runtimeLoaderCalled)
        assertNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
    }

    @Test
    fun sharedEngineBoundaryContainsNoMediaPipeTypesAndProductionSelectorKeepsSlimSam() {
        assertTrue("This test must run on API24–27", Build.VERSION.SDK_INT in 24..27)
        val factory = FishSegmentationRuntimeFactory(apiLevel = Build.VERSION.SDK_INT)
        val productionEngine = TestSlimSamEngine

        assertSame(productionEngine, factory.createProductionEngine(productionEngine))
        val apiSignatures = FishSegmentationEngine::class.java.methods.flatMap { method ->
            method.parameterTypes.toList() + method.returnType
        }
        assertFalse(apiSignatures.any { it.name.startsWith("com.google.mediapipe.") })
    }

    private object TestSlimSamEngine : FishSegmentationEngine {
        override val state = SegmentationEngineState.NOT_STARTED
        override val capabilities = SegmentationEngineCapabilities(
            kind = SegmentationEngineKind.SLIMSAM,
            minimumApi = 24,
            acceptsInteractivePrompt = false,
            serializesNativeCalls = true,
            supportsNativeCancellation = false,
        )

        override fun diagnosticsSnapshot() = SegmentationEngineDiagnostics(state = state)
        override suspend fun initialize() = Unit
        override suspend fun segment(request: SegmentationRequest): SegmentationResult =
            throw UnsupportedOperationException()
        override fun cancel(sessionId: String, attemptId: String) = false
        override suspend fun release() = Unit
    }
}
