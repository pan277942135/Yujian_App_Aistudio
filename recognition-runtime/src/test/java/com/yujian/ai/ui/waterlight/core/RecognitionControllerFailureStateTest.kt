package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionControllerFailureStateTest {

    @Test
    fun blockingGateFailureSetsFailedAndRecordsFailureCodeUntilReset() {
        val controller = RecognitionSceneAnimationController()
        val identity = RecognitionSceneIdentity(
            sessionId = "sess-1",
            attemptId = "att-1",
            imageId = "img-1",
            photoSha256 = "sha-1",
            photoContentVersion = 1L,
        )
        controller.beginNewSession(identity, debugBuild = false, nowMs = 1_000L)
        assertFalse(controller.isFailed())
        assertNull(controller.lastGateFailureCode())

        val accepted = controller.onGateFailure(
            gateId = RecognitionGateId.RELEASE_RENDER,
            failureCode = "RELEASE_RENDER_TIMEOUT",
            nowMs = 2_500L,
        )
        assertTrue(accepted)
        assertTrue(controller.isFailed())
        assertEquals("RELEASE_RENDER_TIMEOUT", controller.lastGateFailureCode())

        // Observational evidence-only gate failure must not overwrite or fail a fresh session.
        controller.beginNewSession(identity.copy(attemptId = "att-2"), debugBuild = false, nowMs = 3_000L)
        assertFalse(controller.isFailed())
        assertNull(controller.lastGateFailureCode())

        val observational = controller.onGateFailure(
            gateId = RecognitionGateId.PIXELCOPY_CAPTURE,
            failureCode = "PIXELCOPY_TIMEOUT",
            nowMs = 3_200L,
        )
        assertFalse(observational)
        assertFalse(controller.isFailed())
        assertNull(controller.lastGateFailureCode())
    }

    @Test
    fun returnRenderTimeoutOutsideOrbReturnCannotTerminateTheAttempt() {
        val controller = RecognitionSceneAnimationController()
        val identity = RecognitionSceneIdentity(
            sessionId = "sess-render",
            attemptId = "att-render",
            imageId = "img-render",
            photoSha256 = "sha-render",
            photoContentVersion = 1L,
        )
        controller.beginNewSession(identity, debugBuild = false, nowMs = 1_000L)

        val delivered = controller.onGateFailure(
            gateId = RecognitionGateId.RETURN_RENDER,
            failureCode = "RETURN_RENDER_TIMEOUT",
            nowMs = 2_000L,
        )

        assertFalse(delivered)
        assertFalse(controller.isFailed())
        assertNull(controller.lastGateFailureCode())
        assertFalse(controller.orbReturnComplete())
        assertNull(controller.orbReturnRenderReceiptSnapshot())
    }
}
