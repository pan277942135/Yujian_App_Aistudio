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
}
