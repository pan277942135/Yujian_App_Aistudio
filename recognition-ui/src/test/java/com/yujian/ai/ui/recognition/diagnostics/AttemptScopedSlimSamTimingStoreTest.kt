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
