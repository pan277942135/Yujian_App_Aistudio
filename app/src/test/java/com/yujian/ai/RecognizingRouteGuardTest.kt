package com.yujian.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognizingRouteGuardTest {
    @Test
    fun outgoingRecognitionCannotReplaceTheRequestedPhotoPicker() {
        data class Entry(val route: String)
        val outgoing = Entry("recognizing")
        assertTrue(canRecoverRecognitionEntry(outgoing, outgoing))
        assertFalse(canRecoverRecognitionEntry(outgoing, Entry("identify?openGallery=true")))
        assertFalse(canRecoverRecognitionEntry(outgoing, outgoing.copy()))
        assertFalse(canRecoverRecognitionEntry(outgoing, null))
        val issue = Entry("recognition_issue")
        assertFalse(canRecoverRecognitionEntry(issue, Entry("identify")))
        assertTrue(canRecoverRecognitionEntry(issue, issue))
    }

    @Test
    fun recognizingRouteRequiresNonBlankSessionAttemptAndImage() {
        assertTrue(
            isRecognizingRouteReady(
                sessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                attemptId = "attempt-123",
                hasImage = true,
            ),
        )
    }

    @Test
    fun preservedSessionWithClearedAttemptOrImageIsNotReadyForRecognizingRoute() {
        assertFalse(
            isRecognizingRouteReady(
                sessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                attemptId = null,
                hasImage = false,
            ),
        )
        assertFalse(
            isRecognizingRouteReady(
                sessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                attemptId = "",
                hasImage = true,
            ),
        )
        assertFalse(
            isRecognizingRouteReady(
                sessionId = "1b5e5e29-153f-47bd-bf0e-fa1907081eca",
                attemptId = "attempt-123",
                hasImage = false,
            ),
        )
        assertFalse(
            isRecognizingRouteReady(
                sessionId = null,
                attemptId = "attempt-123",
                hasImage = true,
            ),
        )
    }
}
