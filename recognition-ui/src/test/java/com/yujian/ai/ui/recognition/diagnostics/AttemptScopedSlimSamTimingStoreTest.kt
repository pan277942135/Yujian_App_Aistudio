package com.yujian.ai.ui.recognition.diagnostics

import com.yujian.ai.ai.subject.SlimSamRuntimeEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AttemptScopedSlimSamTimingStoreTest {
    @Test
    fun mergesProducerEventsIdempotentlyAndKeepsOnlyTheActiveAttempt() {
        val store = AttemptScopedSlimSamTimingStore()
        val active = RecognitionEvidenceIdentity("session", "attempt-a", "photo-a", "a".repeat(64))
        val first = event(active, "VISION_ENCODER", "VISION_ENCODER_TOTAL", 1L)
        val duplicate = first.copy()
        val staleAttempt = event(active.copy(attemptId = "attempt-b"), "MASK_DECODER", "MASK_DECODER_TOTAL", 2L)
        val wrongPhoto = event(active.copy(imageId = "photo-b"), "MASK_POSTPROCESS", "MASK_POSTPROCESS_END", 3L)

        store.beginAttempt(active)

        assertTrue(store.record(first))
        assertFalse(store.record(duplicate))
        assertFalse(store.record(staleAttempt))
        assertFalse(store.record(wrongPhoto))
        assertEquals(listOf(first), store.snapshot())

        val next = active.copy(attemptId = "attempt-b", imageId = "photo-b", photoSha256 = "b".repeat(64))
        store.beginAttempt(next)
        assertTrue(store.record(event(next, "MASK_DECODER", "MASK_DECODER_TOTAL", 4L)))
        assertEquals("attempt-b", store.snapshot().single().recognitionAttemptId)
    }

    @Test
    fun retainsSessionInitializationSeparatelyFromAttemptAndReplacesItOnGenerationChange() {
        val store = AttemptScopedSlimSamTimingStore()
        val sessionInit = SlimSamRuntimeEvent(
            stageName = "VISION_SESSION_CREATE",
            eventName = "VISION_SESSION_CREATE_END",
            startUptimeNs = 1L,
            endUptimeNs = 2L,
            durationMs = 0.001,
            threadName = "runtime-init",
            result = "READY",
            sessionGeneration = 3L,
            modelSha256 = "model-sha",
        )
        assertTrue(store.record(sessionInit))

        val active = RecognitionEvidenceIdentity("session", "attempt", "photo", "a".repeat(64))
        store.beginAttempt(active)
        val inference = event(active, "VISION_ENCODER", "VISION_ENCODER_TOTAL", 3L)
        assertTrue(store.record(inference))
        assertEquals(listOf(sessionInit, inference), store.snapshot())

        val staleGeneration = sessionInit.copy(sessionGeneration = 2L, startUptimeNs = 4L)
        assertFalse("older Session generations cannot displace current lifecycle evidence", store.record(staleGeneration))
        val replacement = sessionInit.copy(sessionGeneration = 4L, startUptimeNs = 5L)
        assertTrue(store.record(replacement))
        assertEquals(listOf(inference, replacement), store.snapshot())
    }

    private fun event(
        identity: RecognitionEvidenceIdentity,
        stage: String,
        name: String,
        startNs: Long,
    ) = SlimSamRuntimeEvent(
        recognitionSessionId = identity.sessionId,
        recognitionAttemptId = identity.attemptId,
        imageId = identity.imageId,
        photoSha256 = identity.photoSha256,
        stageName = stage,
        eventName = name,
        startUptimeNs = startNs,
        endUptimeNs = startNs + 1_000_000L,
        durationMs = 1.0,
        threadName = "test",
        result = "PASS",
    )
}
