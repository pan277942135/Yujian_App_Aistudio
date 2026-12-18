package com.yujian.ai.ai.startup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineStartupRegistryTest {

    private var clock = 1_000L
    private val registry = EngineStartupRegistry { clock }

    private fun advance(ms: Long) {
        clock += ms
    }

    @Test
    fun freshRegistryIsNotReadyAndAllRequiredGatesBlock() {
        assertFalse(registry.isEngineReady())
        assertEquals(EngineGate.REQUIRED.size, registry.blockingGates().size)
        assertEquals(StartupGatePhase.NOT_REQUESTED, registry.receipt(EngineGate.DETECTOR_READY).phase)
    }

    @Test
    fun readyRequiresObservedStartAndProof() {
        // No begin: succeed must be rejected even with a version.
        assertFalse(registry.succeed(EngineGate.DETECTOR_READY, resourceVersion = "v1"))
        assertEquals(StartupGatePhase.NOT_REQUESTED, registry.receipt(EngineGate.DETECTOR_READY).phase)
        assertEquals(1, registry.protocolViolations().size)

        registry.begin(EngineGate.DETECTOR_READY, resourceVersion = "detector-v1")
        advance(355)
        assertTrue(
            registry.succeed(
                EngineGate.DETECTOR_READY,
                proof = mapOf("warmupMs" to "355", "runtime" to "ort"),
            ),
        )
        val receipt = registry.receipt(EngineGate.DETECTOR_READY)
        assertEquals(StartupGatePhase.READY, receipt.phase)
        assertEquals("detector-v1", receipt.resourceVersion)
        assertEquals(355L, receipt.elapsedMs)
        assertEquals("355", receipt.proof["warmupMs"])
    }

    @Test
    fun readyWithoutVersionOrProofIsRejectedAfterBegin() {
        registry.begin(EngineGate.CLASSIFIER_READY)
        assertFalse(registry.succeed(EngineGate.CLASSIFIER_READY))
        assertEquals(StartupGatePhase.LOADING, registry.receipt(EngineGate.CLASSIFIER_READY).phase)
    }

    @Test
    fun queuedGateCanBeginAndSucceedWithRealProof() {
        registry.queue(EngineGate.ORB_GPU_READY, "waiting-for-gl")
        assertNull(registry.receipt(EngineGate.ORB_GPU_READY).startedAtMs)

        advance(25)
        assertTrue(registry.begin(EngineGate.ORB_GPU_READY, "gl-gen-1"))
        assertEquals(StartupGatePhase.LOADING, registry.receipt(EngineGate.ORB_GPU_READY).phase)
        assertEquals(1_025L, registry.receipt(EngineGate.ORB_GPU_READY).startedAtMs)

        advance(40)
        assertTrue(
            registry.succeed(
                EngineGate.ORB_GPU_READY,
                proof = mapOf(
                    "gpuContextGeneration" to "1",
                    "frameSequence" to "1",
                    "presentationProof" to "EGL_SWAP_BUFFERS_AFTER_11_PASS_GRAPH",
                ),
            ),
        )
        val receipt = registry.receipt(EngineGate.ORB_GPU_READY)
        assertEquals(StartupGatePhase.READY, receipt.phase)
        assertEquals(40L, receipt.elapsedMs)
        assertEquals("1", receipt.proof["gpuContextGeneration"])
    }

    @Test
    fun duplicateBeginDoesNotResetStartOrRestartSingleFlight() {
        registry.begin(EngineGate.MAGICTOUCH_READY, "sha-a")
        advance(100)
        assertFalse(registry.begin(EngineGate.MAGICTOUCH_READY, "sha-b"))
        assertEquals("sha-a", registry.receipt(EngineGate.MAGICTOUCH_READY).resourceVersion)
        advance(50)
        registry.succeed(EngineGate.MAGICTOUCH_READY, proof = mapOf("warmUpMs" to "150"))
        assertEquals(150L, registry.receipt(EngineGate.MAGICTOUCH_READY).elapsedMs)
        // READY is terminal for begin.
        assertFalse(registry.begin(EngineGate.MAGICTOUCH_READY))
    }

    @Test
    fun failedGateBlocksAggregateAndReadyIsTerminal() {
        // A READY gate rejects a late failure overwrite.
        registry.begin(EngineGate.ORB_GPU_READY, "gl-1")
        registry.succeed(EngineGate.ORB_GPU_READY, proof = mapOf("uploaded" to "true"))
        assertFalse(registry.fail(EngineGate.ORB_GPU_READY, "context lost"))
        assertTrue(registry.receipt(EngineGate.ORB_GPU_READY).isReady)

        // A genuinely failed, non-terminal gate blocks the aggregate.
        val failing = EngineStartupRegistry { clock }
        failing.begin(EngineGate.GLYPH_GPU_READY)
        failing.fail(EngineGate.GLYPH_GPU_READY, "shader link error")
        assertFalse(failing.isEngineReady())
        assertTrue(EngineGate.GLYPH_GPU_READY in failing.blockingGates())
        assertEquals("shader link error", failing.receipt(EngineGate.GLYPH_GPU_READY).error)
    }

    @Test
    fun degradedGateBlocksAggregateUntilRetriedAndReady() {
        registry.begin(EngineGate.WATERLIGHT_GPU_READY)
        registry.degrade(EngineGate.WATERLIGHT_GPU_READY, "GPU_CONTEXT_UNAVAILABLE")
        assertFalse(registry.isEngineReady())
        assertEquals(StartupGatePhase.DEGRADED, registry.receipt(EngineGate.WATERLIGHT_GPU_READY).phase)

        // Retry from degraded records a fresh attempt and can succeed.
        advance(500)
        assertTrue(registry.begin(EngineGate.WATERLIGHT_GPU_READY, "gl-gen-2"))
        registry.succeed(EngineGate.WATERLIGHT_GPU_READY, proof = mapOf("glContextGeneration" to "2"))
        assertEquals(StartupGatePhase.READY, registry.receipt(EngineGate.WATERLIGHT_GPU_READY).phase)
    }

    @Test
    fun readyGpuGateCanBeInvalidatedByContextLossAndReProvedOnNewGeneration() {
        registry.begin(EngineGate.ORB_GPU_READY, "gl-gen-1")
        assertTrue(
            registry.succeed(
                EngineGate.ORB_GPU_READY,
                proof = mapOf("gpuContextGeneration" to "1", "frameSequence" to "42"),
            ),
        )

        // degrade() intentionally cannot leave READY; context loss uses invalidate().
        assertFalse(registry.degrade(EngineGate.ORB_GPU_READY, "lost"))
        assertTrue(registry.invalidate(EngineGate.ORB_GPU_READY, "EGL_CONTEXT_LOST"))
        val lost = registry.receipt(EngineGate.ORB_GPU_READY)
        assertEquals(StartupGatePhase.DEGRADED, lost.phase)
        assertEquals("EGL_CONTEXT_LOST", lost.error)
        assertFalse(registry.isEngineReady())

        // New EGL generation: fresh begin + frame proof returns to READY.
        advance(800)
        assertTrue(registry.begin(EngineGate.ORB_GPU_READY, "gl-gen-2"))
        assertTrue(
            registry.succeed(
                EngineGate.ORB_GPU_READY,
                proof = mapOf("gpuContextGeneration" to "2", "frameSequence" to "1"),
            ),
        )
        val recovered = registry.receipt(EngineGate.ORB_GPU_READY)
        assertEquals(StartupGatePhase.READY, recovered.phase)
        assertEquals("gl-gen-2", recovered.resourceVersion)
        assertEquals("2", recovered.proof["gpuContextGeneration"])
    }

    @Test
    fun optionalGatesAreNotRequiredForAggregate() {
        assertEquals(11, EngineGate.REQUIRED.size)
        assertTrue(EngineGate.RESULT_RESOURCES_READY !in EngineGate.REQUIRED)
        assertTrue(EngineGate.EVIDENCE_WRITER_READY !in EngineGate.REQUIRED)
        assertNull(registry.receipt(EngineGate.EVIDENCE_WRITER_READY).completedAtMs)
    }

    @Test
    fun logLinesContainEveryContractGateAndAggregate() {
        val lines = registry.toLogLines()
        val text = lines.joinToString("\n")
        EngineGate.REQUIRED.forEach { gate ->
            assertTrue("missing ${gate.contractName}", text.contains(gate.contractName))
        }
        assertTrue(text.contains("YUJIAN_ENGINE_READY=false"))
    }

    // ---- P0-01 attempt-generation contract (DB R1 FINAL) ----

    @Test
    fun queuedGateCannotSucceedDirectly() {
        assertTrue(registry.queue(EngineGate.DETECTOR_READY, "detector-v1"))
        assertEquals(StartupGatePhase.QUEUED, registry.receipt(EngineGate.DETECTOR_READY).phase)
        assertFalse(registry.succeed(EngineGate.DETECTOR_READY, proof = mapOf("warmupMs" to "1")))
        assertEquals(StartupGatePhase.QUEUED, registry.receipt(EngineGate.DETECTOR_READY).phase)
        assertTrue(registry.protocolViolations().any { it.contains("READY_REJECTED") })
    }

    @Test
    fun failedRetryClearsPreviousTimingAndAllocatesNewAttempt() {
        assertTrue(registry.queue(EngineGate.DETECTOR_READY, "detector-v1"))
        val firstAttempt = registry.attemptGeneration(EngineGate.DETECTOR_READY)
        assertTrue(registry.begin(EngineGate.DETECTOR_READY, "detector-v1"))
        advance(400)
        assertTrue(registry.fail(EngineGate.DETECTOR_READY, "ORT_SESSION_FAILED"))
        val failed = registry.receipt(EngineGate.DETECTOR_READY)
        assertEquals(400L, failed.elapsedMs)
        assertEquals(firstAttempt, registry.attemptGeneration(EngineGate.DETECTOR_READY))

        // Retry: QUEUED must clear the old start/completion/duration/proof.
        advance(1_000)
        assertTrue(registry.queue(EngineGate.DETECTOR_READY, "detector-v2"))
        val queued = registry.receipt(EngineGate.DETECTOR_READY)
        assertEquals(StartupGatePhase.QUEUED, queued.phase)
        assertTrue(queued.attemptGeneration > firstAttempt)
        assertNull(queued.startedAtMs)
        assertNull(queued.completedAtMs)
        assertNull(queued.elapsedMs)
        assertTrue(queued.proof.isEmpty())
        assertNull(queued.error)

        assertTrue(registry.begin(EngineGate.DETECTOR_READY, "detector-v2"))
        assertEquals(queued.attemptGeneration, registry.attemptGeneration(EngineGate.DETECTOR_READY))
        advance(75)
        assertTrue(registry.succeed(EngineGate.DETECTOR_READY, proof = mapOf("warmupMs" to "75")))
        assertEquals(75L, registry.receipt(EngineGate.DETECTOR_READY).elapsedMs)
    }

    @Test
    fun degradedRetryDoesNotInheritOldDurationOrProof() {
        assertTrue(registry.begin(EngineGate.WATERLIGHT_GPU_READY, "gl-gen-1"))
        advance(900)
        assertTrue(registry.succeed(EngineGate.WATERLIGHT_GPU_READY, proof = mapOf("frame" to "1")))
        assertEquals(900L, registry.receipt(EngineGate.WATERLIGHT_GPU_READY).elapsedMs)

        advance(100)
        assertTrue(registry.release(EngineGate.WATERLIGHT_GPU_READY, "EGL_CONTEXT_LOST"))
        val released = registry.receipt(EngineGate.WATERLIGHT_GPU_READY)
        assertEquals(StartupGatePhase.DEGRADED, released.phase)
        assertNull(released.startedAtMs)
        assertTrue(released.proof.isEmpty())

        advance(50)
        assertTrue(registry.begin(EngineGate.WATERLIGHT_GPU_READY, "gl-gen-2"))
        assertTrue(registry.receipt(EngineGate.WATERLIGHT_GPU_READY).attemptGeneration > released.attemptGeneration)
        advance(20)
        assertTrue(registry.succeed(EngineGate.WATERLIGHT_GPU_READY, proof = mapOf("frame" to "9")))
        assertEquals(20L, registry.receipt(EngineGate.WATERLIGHT_GPU_READY).elapsedMs)
    }

    @Test
    fun staleAttemptReceiptFromOldGenerationIsRejected() {
        assertTrue(registry.queue(EngineGate.CLASSIFIER_READY, "classifier-v1"))
        val staleGeneration = registry.attemptGeneration(EngineGate.CLASSIFIER_READY)
        assertTrue(registry.begin(EngineGate.CLASSIFIER_READY, "classifier-v1"))
        assertTrue(registry.fail(EngineGate.CLASSIFIER_READY, "DETECTOR_DEPENDENCY_FAILED"))

        assertTrue(registry.queue(EngineGate.CLASSIFIER_READY, "classifier-v2"))
        val currentGeneration = registry.attemptGeneration(EngineGate.CLASSIFIER_READY)
        assertTrue(currentGeneration > staleGeneration)
        assertTrue(registry.begin(EngineGate.CLASSIFIER_READY, "classifier-v2", attemptGeneration = currentGeneration))

        // A late succeed/fail carrying the old attempt generation must not mutate the new attempt.
        assertFalse(
            registry.succeed(
                EngineGate.CLASSIFIER_READY,
                proof = mapOf("warmupMs" to "1"),
                attemptGeneration = staleGeneration,
            ),
        )
        assertFalse(registry.fail(EngineGate.CLASSIFIER_READY, "late", attemptGeneration = staleGeneration))
        assertEquals(StartupGatePhase.LOADING, registry.receipt(EngineGate.CLASSIFIER_READY).phase)
        assertFalse(registry.begin(EngineGate.CLASSIFIER_READY, attemptGeneration = staleGeneration))

        advance(33)
        assertTrue(
            registry.succeed(
                EngineGate.CLASSIFIER_READY,
                proof = mapOf("warmupMs" to "33"),
                attemptGeneration = currentGeneration,
            ),
        )
        assertEquals(StartupGatePhase.READY, registry.receipt(EngineGate.CLASSIFIER_READY).phase)
        assertEquals(33L, registry.receipt(EngineGate.CLASSIFIER_READY).elapsedMs)
    }

    @Test
    fun notRequestedGateCannotSucceedWithoutQueueOrBegin() {
        assertFalse(registry.succeed(EngineGate.ORB_CPU_READY, proof = mapOf("x" to "1")))
        assertEquals(StartupGatePhase.NOT_REQUESTED, registry.receipt(EngineGate.ORB_CPU_READY).phase)
        // First begin from NOT_REQUESTED allocates attempt generation 1.
        assertTrue(registry.begin(EngineGate.ORB_CPU_READY, "orb-cpu"))
        assertEquals(1L, registry.attemptGeneration(EngineGate.ORB_CPU_READY))
    }

    @Test
    fun releaseAllowsReadyGateToDegradeThenRebuildWithNewAttempt() {
        assertTrue(registry.queue(EngineGate.GLYPH_GPU_READY, "gl-gen-1"))
        assertTrue(registry.begin(EngineGate.GLYPH_GPU_READY, "gl-gen-1"))
        assertTrue(registry.succeed(EngineGate.GLYPH_GPU_READY, proof = mapOf("atlas" to "true")))
        assertEquals(1L, registry.attemptGeneration(EngineGate.GLYPH_GPU_READY))

        advance(500)
        assertTrue(registry.release(EngineGate.GLYPH_GPU_READY, "EGL_CONTEXT_LOST"))
        assertEquals(StartupGatePhase.DEGRADED, registry.receipt(EngineGate.GLYPH_GPU_READY).phase)

        advance(10)
        assertTrue(registry.queue(EngineGate.GLYPH_GPU_READY, "gl-gen-2"))
        assertTrue(registry.begin(EngineGate.GLYPH_GPU_READY, "gl-gen-2"))
        assertTrue(registry.succeed(EngineGate.GLYPH_GPU_READY, proof = mapOf("atlas" to "true")))
        val final = registry.receipt(EngineGate.GLYPH_GPU_READY)
        assertEquals(StartupGatePhase.READY, final.phase)
        assertEquals(2L, final.attemptGeneration)
        assertEquals(0L, final.elapsedMs)
    }
}
