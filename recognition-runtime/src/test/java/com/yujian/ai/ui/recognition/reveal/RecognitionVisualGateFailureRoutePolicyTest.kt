package com.yujian.ai.ui.recognition.reveal

import org.junit.Assert.assertEquals
import org.junit.Test

class RecognitionVisualGateFailureRoutePolicyTest {
    @Test
    fun matchingFailureFallsBackBeforeResultNavigation() {
        assertEquals(
            RecognitionVisualGateFailureDisposition.STATIC_FALLBACK_BEFORE_RESULT,
            RecognitionVisualGateFailureRoutePolicy.resolve(
                currentRoute = "recognizing",
                activeAttemptId = "attempt-7",
                failedAttemptId = "attempt-7",
            ),
        )
    }

    @Test
    fun matchingFailureReleasesAlreadyMountedResultWithoutRenavigation() {
        assertEquals(
            RecognitionVisualGateFailureDisposition.RELEASE_MOUNTED_RESULT,
            RecognitionVisualGateFailureRoutePolicy.resolve(
                currentRoute = "result",
                activeAttemptId = "attempt-7",
                failedAttemptId = "attempt-7",
            ),
        )
    }

    @Test
    fun staleAttemptAndUnrelatedRouteAreIgnored() {
        assertEquals(
            RecognitionVisualGateFailureDisposition.IGNORE,
            RecognitionVisualGateFailureRoutePolicy.resolve(
                currentRoute = "result",
                activeAttemptId = "attempt-8",
                failedAttemptId = "attempt-7",
            ),
        )
        assertEquals(
            RecognitionVisualGateFailureDisposition.IGNORE,
            RecognitionVisualGateFailureRoutePolicy.resolve(
                currentRoute = "home",
                activeAttemptId = "attempt-7",
                failedAttemptId = "attempt-7",
            ),
        )
        assertEquals(
            RecognitionVisualGateFailureDisposition.IGNORE,
            RecognitionVisualGateFailureRoutePolicy.resolve(
                currentRoute = "result",
                activeAttemptId = "attempt-7",
                failedAttemptId = null,
            ),
        )
    }
}
