package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionControllerFailureStateTest {

    @Test
    fun nativeTimeoutAfterGlyphTimeoutEnablesRecoveryOnlyForCurrentAttempt() {
        val controller = RecognitionSceneAnimationController()
        val identity = RecognitionSceneIdentity("session", "attempt", "photo", "sha", 1L)
        controller.beginNewSession(identity, debugBuild = false, nowMs = 1_000L)
        controller.beginStepPreview(RecognitionSceneStage.SPECIES_NAME_REVEAL, nowMs = 1_100L)
        controller.onGateFailure(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE, "GLYPH_REVEAL_NAME_STABLE_TIMEOUT", 1_200L, RecognitionGateFailureKind.SOFT_TIMEOUT)
        assertFalse(controller.nativeNamePresentationTimedOut())
        controller.onGateFailure(RecognitionGateId.NATIVE_NAME_PRESENTATION, "NATIVE_NAME_PRESENTATION_TIMEOUT", 1_300L, RecognitionGateFailureKind.SOFT_TIMEOUT)
        assertTrue(controller.nativeNamePresentationTimedOut())
        assertFalse(controller.sceneComplete())
        controller.beginNewSession(identity.copy(attemptId = "next"), debugBuild = false, nowMs = 2_000L)
        assertFalse(controller.nativeNamePresentationTimedOut())
    }

    @Test
    fun softRenderTimeoutIsStageLocalAndDoesNotTerminateTheAttempt() {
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
            failureKind = RecognitionGateFailureKind.SOFT_TIMEOUT,
        )
        assertFalse(accepted)
        assertFalse(controller.isFailed())
        assertEquals("RELEASE_RENDER_TIMEOUT", controller.lastGateFailureCode())
        assertEquals(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            controller.stageOutcome(RecognitionSceneStage.ORB_RELEASE),
        )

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
    fun returnRenderTimeoutRetainsRealFailureAndPermitsOnlyThatStageToDegrade() {
        val controller = RecognitionSceneAnimationController()
        val identity = RecognitionSceneIdentity(
            sessionId = "sess-soft",
            attemptId = "att-soft",
            imageId = "img-soft",
            photoSha256 = "sha-soft",
            photoContentVersion = 1L,
        )
        controller.beginNewSession(identity, debugBuild = false, nowMs = 1_000L)
        controller.beginStepPreview(RecognitionSceneStage.ORB_RETURN, nowMs = 1_100L)

        assertFalse(controller.onGateFailure(
            gateId = RecognitionGateId.RETURN_RENDER,
            failureCode = "RETURN_RENDER_TIMEOUT",
            nowMs = 2_000L,
            failureKind = RecognitionGateFailureKind.SOFT_TIMEOUT,
        ))

        assertFalse(controller.isFailed())
        assertFalse(controller.orbReturnComplete())
        assertNull(controller.orbReturnRenderReceiptSnapshot())
        assertEquals(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            controller.stageOutcome(RecognitionSceneStage.ORB_RETURN),
        )
        assertEquals(
            RecognitionSceneStageOutcome.PENDING,
            controller.stageOutcome(RecognitionSceneStage.ORB_TO_NAME),
        )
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
            failureKind = RecognitionGateFailureKind.SOFT_TIMEOUT,
        )

        assertFalse(delivered)
        assertFalse(controller.isFailed())
        assertEquals("RETURN_RENDER_TIMEOUT", controller.lastGateFailureCode())
        assertEquals(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            controller.stageOutcome(RecognitionSceneStage.ORB_RETURN),
        )
        assertFalse(controller.orbReturnComplete())
        assertNull(controller.orbReturnRenderReceiptSnapshot())
    }

    @Test
    fun timeoutWordAloneDoesNotDowngradeAnExplicitHardFailure() {
        val controller = RecognitionSceneAnimationController()
        val identity = RecognitionSceneIdentity("hard", "attempt-hard", "photo-hard", "sha-hard", 1L)
        controller.beginNewSession(identity, debugBuild = false, nowMs = 1_000L)

        assertTrue(controller.onGateFailure(
            gateId = RecognitionGateId.RETURN_RENDER,
            failureCode = "RETURN_RENDER_TIMEOUT",
            nowMs = 1_100L,
            failureKind = RecognitionGateFailureKind.HARD,
        ))
        assertTrue(controller.isFailed())
        assertEquals(RecognitionSceneStageOutcome.FAILED, controller.stageOutcome(RecognitionSceneStage.PHOTO_STABLE))
    }
}
