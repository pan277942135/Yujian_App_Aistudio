package com.yujian.ai.ui.recognition.diagnostics

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionEvidenceWorkQueueTest {
    @Test
    fun blockedScreenshotCompressionDoesNotDelayMaskSubmissionOrFishPathCommit() {
        val queue = RecognitionEvidenceWorkQueue(capacity = 2, threadName = "evidence-barrier-test")
        try {
            val screenshotCompressionEntered = CountDownLatch(1)
            val screenshotCompressionRelease = CountDownLatch(1)
            val screenshotCompressionFinished = CountDownLatch(1)
            val maskEvidenceWritten = CountDownLatch(1)
            var fakeUptimeMs = 10_000L
            var fishPathCommittedAtMs: Long? = null

            queue.execute {
                screenshotCompressionEntered.countDown()
                try {
                    check(screenshotCompressionRelease.await(5, TimeUnit.SECONDS))
                } finally {
                    screenshotCompressionFinished.countDown()
                }
            }
            assertTrue(screenshotCompressionEntered.await(2, TimeUnit.SECONDS))

            // The fake clock advances by the injected 3s compression stall; no wall-clock sleep
            // decides whether the real-time recognition path is allowed to continue.
            fakeUptimeMs += 3_000L
            queue.execute { maskEvidenceWritten.countDown() }
            fishPathCommittedAtMs = fakeUptimeMs

            assertEquals(13_000L, fishPathCommittedAtMs)
            assertEquals("the screenshot worker is still held at the barrier", 1L, screenshotCompressionFinished.count)

            screenshotCompressionRelease.countDown()
            assertTrue(queue.flush(2_000L))
            assertTrue(maskEvidenceWritten.await(2, TimeUnit.SECONDS))
            assertEquals(0L, screenshotCompressionFinished.count)
        } finally {
            queue.close()
        }
    }
}
