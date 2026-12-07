package com.yujian.ai.ai.subject

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlimSamSessionReadinessTest {
    @Test
    fun readyRequiresValidatedVisionAndDecoderSessionsAndRealDecoderSmoke() {
        assertTrue(ready())
        assertFalse(ready(decoderSmokePassed = false))
    }

    @Test
    fun readyRequiresProcessorAssetsAndHealthyCurrentSessionGeneration() {
        assertFalse(ready(processorReady = false))
        assertFalse(ready(sessionGateHealthy = false))
        assertFalse(ready(sessionGenerationValid = false))
    }

    @Test
    fun eitherMissingSessionKeepsRuntimeOutOfReady() {
        assertFalse(ready(visionReady = false))
        assertFalse(ready(decoderReady = false))
    }

    private fun ready(
        visionReady: Boolean = true,
        decoderReady: Boolean = true,
        decoderSmokePassed: Boolean = true,
        processorReady: Boolean = true,
        sessionGateHealthy: Boolean = true,
        sessionGenerationValid: Boolean = true,
    ) = SlimSamSessionReadiness.isReady(
        visionReady = visionReady,
        decoderReady = decoderReady,
        decoderSmokePassed = decoderSmokePassed,
        processorReady = processorReady,
        sessionGateHealthy = sessionGateHealthy,
        sessionGenerationValid = sessionGenerationValid,
    )
}
