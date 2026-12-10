package com.yujian.ai.ai.subject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlimSamRuntimeEventJournalTest {
    @Test
    fun observerReceivesRetainedSnapshotThenLiveProducerEventsUntilClosed() {
        val journal = SlimSamRuntimeEventJournal(maxRetainedEvents = 2)
        val first = event("attempt-1", "PHOTO_PREPROCESS", 1L)
        val second = event("attempt-1", "VISION_ENCODER", 2L)
        val third = event("attempt-2", "MASK_DECODER", 3L)
        journal.record(first)

        val received = mutableListOf<SlimSamRuntimeEvent>()
        val subscription = journal.observe(received::add)
        assertEquals(listOf(first), received)
        journal.record(second)
        assertEquals(listOf(first, second), received)
        subscription.close()
        journal.record(third)

        assertEquals(listOf(first, second), received)
        assertEquals(listOf(second, third), journal.snapshot())
    }

    @Test
    fun listenerFailureDoesNotBreakRuntimeEventRetention() {
        val journal = SlimSamRuntimeEventJournal()
        val row = event("attempt", "VISION_ENCODER", 4L)
        journal.observe { error("recorder detached") }

        journal.record(row)

        assertEquals(listOf(row), journal.snapshot())
        assertFalse(journal.snapshot().isEmpty())
        assertTrue(journal.observe { }.let { it.close(); true })
    }

    private fun event(attempt: String, stage: String, startNs: Long) = SlimSamRuntimeEvent(
        recognitionSessionId = "session",
        recognitionAttemptId = attempt,
        imageId = "photo",
        photoSha256 = "a".repeat(64),
        stageName = stage,
        eventName = "${stage}_TOTAL",
        startUptimeNs = startNs,
        endUptimeNs = startNs + 1_000_000L,
        durationMs = 1.0,
        threadName = "test",
        result = "PASS",
    )
}
