package com.yujian.ai.ui.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionAttemptDeadlineGuardTest {
    @Test
    fun missingImageNeverArmsAttemptDeadlineWatchdog() {
        assertFalse(
            shouldArmRecognitionAttemptDeadline(
                hasImage = false,
                recognitionSessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                recognitionAttemptId = null,
            ),
        )
        assertFalse(
            shouldArmRecognitionAttemptDeadline(
                hasImage = false,
                recognitionSessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                recognitionAttemptId = "attempt-1",
            ),
        )
        assertFalse(
            shouldArmRecognitionAttemptDeadline(
                hasImage = false,
                recognitionSessionId = null,
                recognitionAttemptId = null,
            ),
        )
    }

    @Test
    fun preservedSessionWithoutActiveAttemptDoesNotArmWatchdog() {
        assertFalse(
            shouldArmRecognitionAttemptDeadline(
                hasImage = true,
                recognitionSessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                recognitionAttemptId = null,
            ),
        )
        assertFalse(
            shouldArmRecognitionAttemptDeadline(
                hasImage = true,
                recognitionSessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                recognitionAttemptId = "   ",
            ),
        )
    }

    @Test
    fun activeProductionAttemptAndStandalonePreviewWithImageStillArmWatchdog() {
        assertTrue(
            shouldArmRecognitionAttemptDeadline(
                hasImage = true,
                recognitionSessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                recognitionAttemptId = "attempt-active",
            ),
        )
        assertTrue(
            shouldArmRecognitionAttemptDeadline(
                hasImage = true,
                recognitionSessionId = null,
                recognitionAttemptId = null,
            ),
        )
    }
}
