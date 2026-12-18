package com.yujian.ai.ui.recognition.reveal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultOwnershipPolicyTest {

    private fun snapshot(
        dataReady: Boolean = true,
        status: RecognitionHandoffTransactionStatus? =
            RecognitionHandoffTransactionStatus.RESULT_ATTACHED,
        sceneOwnerTransferred: Boolean = false,
        opticalResidueComplete: Boolean = false,
        resultSceneStable: Boolean = false,
        degradedTeardownComplete: Boolean = false,
        nativeNameRecoveryReady: Boolean = false,
    ) = ResultOwnershipSnapshot(
        dataReady = dataReady,
        navigationStatus = status,
        sceneOwnerTransferred = sceneOwnerTransferred,
        opticalResidueComplete = opticalResidueComplete,
        resultSceneStable = resultSceneStable,
        degradedTeardownComplete = degradedTeardownComplete,
        nativeNameRecoveryReady = nativeNameRecoveryReady,
    )

    @Test
    fun attachedPayloadWithoutOwnershipRemainsPreMountedHidden() {
        // Huawei CMS-AL20 6855 ms DIRECT_RESULT_NAVIGATION_ACCEPTED while ORB_RETURN:
        // RESULT_ATTACHED + data identity valid, but no owner transfer/residue/stable.
        val ownership = ResultOwnershipPolicy.evaluate(snapshot())

        assertEquals(ResultSurfaceOwnership.PREMOUNTED_HIDDEN, ownership)
        assertFalse(ResultOwnershipPolicy.isVisible(ownership))
        assertFalse(ResultOwnershipPolicy.canInteract(ownership))
    }

    @Test
    fun dataNotReadyIsHiddenEvenWhenTransactionCompleted() {
        val ownership = ResultOwnershipPolicy.evaluate(
            snapshot(
                dataReady = false,
                status = RecognitionHandoffTransactionStatus.HANDOFF_COMPLETED,
            ),
        )
        assertEquals(ResultSurfaceOwnership.PREMOUNTED_HIDDEN, ownership)
    }

    @Test
    fun preAttachmentNavigationStatesNeverExposeSurface() {
        listOf(
            RecognitionHandoffTransactionStatus.CREATED,
            RecognitionHandoffTransactionStatus.PROCESSING_COMPLETE,
            RecognitionHandoffTransactionStatus.HANDOFF_READY,
            RecognitionHandoffTransactionStatus.NAVIGATION_REQUESTED,
            RecognitionHandoffTransactionStatus.HANDOFF_REJECTED,
            RecognitionHandoffTransactionStatus.NAVIGATION_FAILED,
            RecognitionHandoffTransactionStatus.INTERRUPTED,
        ).forEach { status ->
            val ownership = ResultOwnershipPolicy.evaluate(
                snapshot(
                    status = status,
                    sceneOwnerTransferred = true,
                    opticalResidueComplete = true,
                    resultSceneStable = true,
                ),
            )
            assertEquals("$status must not expose Result", ResultSurfaceOwnership.PREMOUNTED_HIDDEN, ownership)
        }
    }

    @Test
    fun fullCleanTransferGrantsInteractiveClean() {
        val ownership = ResultOwnershipPolicy.evaluate(
            snapshot(
                sceneOwnerTransferred = true,
                opticalResidueComplete = true,
                resultSceneStable = true,
            ),
        )
        assertEquals(ResultSurfaceOwnership.INTERACTIVE_CLEAN, ownership)
        assertTrue(ResultOwnershipPolicy.isVisible(ownership))
        assertTrue(ResultOwnershipPolicy.canInteract(ownership))
    }

    @Test
    fun handoffCompletedIsTerminalCleanWithoutExtraBooleans() {
        val ownership = ResultOwnershipPolicy.evaluate(
            snapshot(status = RecognitionHandoffTransactionStatus.HANDOFF_COMPLETED),
        )
        assertEquals(ResultSurfaceOwnership.INTERACTIVE_CLEAN, ownership)
    }

    @Test
    fun ownerTransferAloneIsNotEnoughUntilResidueAndStable() {
        assertEquals(
            ResultSurfaceOwnership.PREMOUNTED_HIDDEN,
            ResultOwnershipPolicy.evaluate(
                snapshot(sceneOwnerTransferred = true),
            ),
        )
        assertEquals(
            ResultSurfaceOwnership.PREMOUNTED_HIDDEN,
            ResultOwnershipPolicy.evaluate(
                snapshot(sceneOwnerTransferred = true, opticalResidueComplete = true),
            ),
        )
        assertEquals(
            ResultSurfaceOwnership.PREMOUNTED_HIDDEN,
            ResultOwnershipPolicy.evaluate(
                snapshot(
                    sceneOwnerTransferred = true,
                    opticalResidueComplete = true,
                    resultSceneStable = false,
                ),
            ),
        )
    }

    @Test
    fun explicitDegradedTeardownGrantsDegradedInteraction() {
        val ownership = ResultOwnershipPolicy.evaluate(
            snapshot(degradedTeardownComplete = true),
        )
        assertEquals(ResultSurfaceOwnership.INTERACTIVE_DEGRADED, ownership)
        assertTrue(ResultOwnershipPolicy.canInteract(ownership))
    }

    @Test
    fun nativeNameRecoveryIsAnExplicitDegradedTerminal() {
        val ownership = ResultOwnershipPolicy.evaluate(
            snapshot(nativeNameRecoveryReady = true),
        )
        assertEquals(ResultSurfaceOwnership.INTERACTIVE_DEGRADED, ownership)
    }

    @Test
    fun cleanTransferTakesPrecedenceClassification() {
        val ownership = ResultOwnershipPolicy.evaluate(
            snapshot(
                sceneOwnerTransferred = true,
                opticalResidueComplete = true,
                resultSceneStable = true,
                degradedTeardownComplete = true,
            ),
        )
        assertEquals(ResultSurfaceOwnership.INTERACTIVE_CLEAN, ownership)
    }

    @Test
    fun nonAnimatedReadyIsAttachedButStillRequiresOwnershipTerminal() {
        val attachedOnly = ResultOwnershipPolicy.evaluate(
            snapshot(status = RecognitionHandoffTransactionStatus.NON_ANIMATED_RESULT_READY),
        )
        assertEquals(ResultSurfaceOwnership.PREMOUNTED_HIDDEN, attachedOnly)

        val degraded = ResultOwnershipPolicy.evaluate(
            snapshot(
                status = RecognitionHandoffTransactionStatus.NON_ANIMATED_RESULT_READY,
                degradedTeardownComplete = true,
            ),
        )
        assertEquals(ResultSurfaceOwnership.INTERACTIVE_DEGRADED, degraded)
    }
}
