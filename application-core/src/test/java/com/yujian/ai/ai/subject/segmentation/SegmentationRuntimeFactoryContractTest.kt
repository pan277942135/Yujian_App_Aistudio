package com.yujian.ai.ai.subject.segmentation

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class SegmentationRuntimeFactoryContractTest {
    @Test
    fun round02ExposesAnApi24SafeRuntimeFactory() {
        val factory = runCatching {
            Class.forName("com.yujian.ai.ai.subject.segmentation.FishSegmentationRuntimeFactory")
        }.getOrNull()

        assertNotNull(
            "Round 02 requires a shared API24-safe factory with a guarded MagicTouch loader",
            factory,
        )
    }

    @Test
    fun runtimeOwnsAValidatedFloatMaskBuffer() {
        assertNotNull(
            "Mask outputs need a validated, explicitly closeable Float32 buffer",
            runCatching {
                Class.forName("com.yujian.ai.ai.subject.segmentation.SegmentationMaskBuffer")
            }.getOrNull(),
        )
    }

    @Test
    fun slimSamSegmentationEngineWrapsTheExistingProductionRuntime() {
        assertNotNull(
            "The shared engine API must retain a SlimSAM adapter for the unchanged production path",
            runCatching {
                Class.forName("com.yujian.ai.ai.subject.segmentation.SlimSamSegmentationEngine")
            }.getOrNull(),
        )
    }

    @Test
    fun requestsUseSessionAttemptAndGenerationScopedAdmission() {
        assertNotNull(
            "Native results need an identity gate for cancellation and stale generations",
            runCatching {
                Class.forName("com.yujian.ai.ai.subject.segmentation.SegmentationRequestLedger")
            }.getOrNull(),
        )
    }

    @Test
    fun maskBufferRetainsFloat32ValuesAndClosesIdempotently() {
        val source = floatArrayOf(0f, 0.25f, 0.5f, 1f)
        val mask = SegmentationMaskBuffer.validated(2, 2, source)

        source[1] = 0.9f
        assertArrayEquals(floatArrayOf(0f, 0.25f, 0.5f, 1f), mask.copyValues(), 0f)
        assertEquals(3, mask.statistics.nonZeroPixelCount)
        assertEquals(2, mask.statistics.foregroundPixelCountAtPointFive)
        assertEquals(64, mask.statistics.sha256.length)

        mask.close()
        mask.close()
        assertTrue(mask.isClosed)
        assertThrows<IllegalStateException> { mask.copyValues() }
    }

    @Test
    fun maskBufferRejectsEmptyMismatchedNonFiniteAndOutOfRangeData() {
        assertThrows<IllegalArgumentException> { SegmentationMaskBuffer.validated(2, 2, floatArrayOf()) }
        assertThrows<IllegalArgumentException> { SegmentationMaskBuffer.validated(2, 2, floatArrayOf(0f, 1f)) }
        assertThrows<IllegalArgumentException> {
            SegmentationMaskBuffer.validated(1, 1, floatArrayOf(Float.NaN))
        }
        assertThrows<IllegalArgumentException> { SegmentationMaskBuffer.validated(1, 1, floatArrayOf(1.1f)) }
    }

    @Test
    fun maskBufferReportsItsSingleNativeIndependentReleaseToTheOwner() {
        val callbackMethod = SegmentationMaskBuffer.Companion::class.java.methods.firstOrNull {
            it.name == "validated" && it.parameterCount == 4
        }
        assertNotNull("A runtime owner needs an exact-once mask release callback", callbackMethod)
        var releaseCount = 0
        val mask = callbackMethod!!.invoke(
            SegmentationMaskBuffer.Companion,
            1,
            1,
            floatArrayOf(1f),
            { releaseCount++ },
        ) as SegmentationMaskBuffer
        mask.close()
        mask.close()
        assertEquals(1, releaseCount)
    }

    @Test
    fun requestLedgerKeepsSessionsSeparateAndDropsSupersededAttempts() {
        val ledger = SegmentationRequestLedger()
        val old = identity("session-a", "attempt-a1", generation = 1, request = "request-a1")
        val otherSession = identity("session-b", "attempt-b1", generation = 1, request = "request-b1")
        val replacement = identity("session-a", "attempt-a2", generation = 2, request = "request-a2")

        assertTrue(ledger.begin(old))
        assertTrue(ledger.begin(otherSession))
        assertTrue(ledger.begin(replacement))
        assertFalse(ledger.canPublish(old))
        assertTrue(ledger.canPublish(otherSession))
        assertTrue(ledger.canPublish(replacement))
        ledger.finish(old)
        assertFalse(ledger.begin(identity("session-a", "attempt-a0", 0, "request-stale")))
    }

    @Test
    fun requestLedgerCancellationAndReleaseRejectLateResults() {
        val ledger = SegmentationRequestLedger()
        val cancelled = identity("session", "attempt-old", 1, "request-old")
        val next = identity("session", "attempt-next", 2, "request-next")

        assertTrue(ledger.begin(cancelled))
        assertTrue(ledger.cancel(cancelled.sessionId, cancelled.attemptId))
        assertFalse(ledger.canPublish(cancelled))
        assertTrue(ledger.begin(next))
        assertTrue(ledger.canPublish(next))
        ledger.release()
        assertFalse(ledger.begin(identity("session", "attempt-final", 3, "request-final")))
        assertFalse(ledger.canPublish(next))
        assertEquals(0, ledger.activeRequestCount())
    }

    @Test
    fun requestLedgerAtomicallyClaimsPublicationBeforeLateCancellation() {
        val ledger = SegmentationRequestLedger()
        val request = identity("session", "attempt", 1, "request")

        assertTrue(ledger.begin(request))
        assertTrue(ledger.claimPublication(request))
        assertFalse(ledger.claimPublication(request))
        assertFalse("A late cancel cannot revoke an already published result", ledger.cancel(request.sessionId, request.attemptId))
        ledger.finish(request)
        assertEquals(0, ledger.activeRequestCount())
    }

    @Test
    fun productionSelectorReturnsSlimSamAtEveryApiLevel() {
        val slimSam = TestSegmentationEngine
        assertSame(slimSam, FishSegmentationRuntimeFactory(apiLevel = 24).createProductionEngine(slimSam))
        assertSame(slimSam, FishSegmentationRuntimeFactory(apiLevel = 28).createProductionEngine(slimSam))
        val supportMethod = runCatching {
            FishSegmentationRuntimeFactory::class.java.getMethod("isMagicTouchSupported", Int::class.javaPrimitiveType)
        }.getOrNull()
        assertNotNull("Factory exposes the API28 boundary check", supportMethod)
        assertFalse(supportMethod!!.invoke(null, 27) as Boolean)
        assertTrue(supportMethod.invoke(null, 28) as Boolean)
    }

    private fun identity(session: String, attempt: String, generation: Long, request: String) =
        SegmentationRequestIdentity("photo-$request", session, attempt, generation, request)

    private inline fun <reified T : Throwable> assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            if (error is T) return
            throw AssertionError("Expected ${T::class.java.simpleName}, got ${error::class.java.simpleName}", error)
        }
        throw AssertionError("Expected ${T::class.java.simpleName}")
    }

    private object TestSegmentationEngine : FishSegmentationEngine {
        override val state = SegmentationEngineState.NOT_STARTED
        override val capabilities = SegmentationEngineCapabilities(
            kind = SegmentationEngineKind.SLIMSAM,
            minimumApi = 24,
            acceptsInteractivePrompt = false,
            serializesNativeCalls = true,
            supportsNativeCancellation = false,
        )
        override suspend fun initialize() = Unit
        override suspend fun segment(request: SegmentationRequest): SegmentationResult =
            throw UnsupportedOperationException()
        override fun cancel(sessionId: String, attemptId: String) = false
        override suspend fun release() = Unit
    }
}
