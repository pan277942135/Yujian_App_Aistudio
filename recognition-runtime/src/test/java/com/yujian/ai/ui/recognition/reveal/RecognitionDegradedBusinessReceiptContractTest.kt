package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionDegradedBusinessReceiptContractTest {
    @Test
    fun recoveryFormRequiresValidatedSnapshotAndNamePresentationTimeout() {
        assertTrue(RecognitionResultHandoffContract.mayExposeRecoveryForm(true, true))
        assertFalse(RecognitionResultHandoffContract.mayExposeRecoveryForm(false, true))
        assertFalse(RecognitionResultHandoffContract.mayExposeRecoveryForm(true, false))
        assertFalse(RecognitionResultHandoffContract.mayExposeRecoveryForm(false, false))
    }
    private val identity = RecognitionSceneIdentity("session", "attempt", "photo", "a".repeat(64), 3L)
    private val geometryVersion = 17L

    @Test
    fun nativeClassifierNameRequiresTheExactPresentedResultIdentityAndGeometry() {
        val frame = RecognitionFramePresentedReceipt(
            identity = identity,
            snapshotId = null,
            snapshotContentHash = null,
            renderer = RecognitionNativeNameRenderReceipt.RENDERER,
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            checkpointId = RecognitionNativeNameRenderReceipt.CHECKPOINT_ID,
            frameSequence = 21L,
            geometryVersion = geometryVersion,
            drawPassSequence = 8L,
            presentFenceSignalTimeNanos = 90_000L,
            observedAtUptimeMs = 4_000L,
        )
        val receipt = RecognitionNativeNameRenderReceipt(
            identity = identity,
            speciesKey = "yellow_catfish",
            speciesName = "黄颡鱼",
            geometryVersion = geometryVersion,
            widthPx = 450,
            heightPx = 90,
            drawPassSequence = 8L,
            framePresentedReceipt = frame,
        )

        assertTrue(receipt.matches(identity, "yellow_catfish", "黄颡鱼", geometryVersion))
        assertFalse(receipt.matches(identity.copy(attemptId = "stale"), "yellow_catfish", "黄颡鱼", geometryVersion))
        assertFalse(receipt.matches(identity, "grass_carp", "黄颡鱼", geometryVersion))
        assertFalse(receipt.matches(identity, "yellow_catfish", "鲫鱼", geometryVersion))
        assertFalse(receipt.matches(identity, "yellow_catfish", "黄颡鱼", geometryVersion + 1L))
        assertFalse(receipt.copy(framePresentedReceipt = frame.copy(renderer = "GLYPH_SWAP_ONLY"))
            .matches(identity, "yellow_catfish", "黄颡鱼", geometryVersion))
    }

    @Test
    fun degradedBusinessStableRequiresRealResultDrawAndInteractiveForm() {
        val prerequisites = setOf(
            ResultHandoffSubstage.NAME_STABLE,
            ResultHandoffSubstage.PHOTO_SETTLE,
            ResultHandoffSubstage.RESULT_SCENE_HANDOFF,
            ResultHandoffSubstage.RESULT_INFO_ARRIVAL,
        )
        val receipt = RecognitionBusinessResultStableReceipt(
            identity = identity,
            resultIdentity = "yellow_catfish",
            geometryVersion = geometryVersion,
            photoProgress = 1f,
            resultInfoProgress = 1f,
            layoutWidthPx = 1_080,
            layoutHeightPx = 2_340,
            contentDrawn = true,
            formInteractive = true,
            drawPassSequence = 32L,
        )

        assertTrue(RecognitionBusinessResultStableContract.isComplete(
            identity, "yellow_catfish", geometryVersion, prerequisites, receipt,
        ))
        assertFalse(RecognitionBusinessResultStableContract.isComplete(
            identity, "yellow_catfish", geometryVersion, prerequisites, receipt.copy(formInteractive = false),
        ))
        assertFalse(RecognitionBusinessResultStableContract.isComplete(
            identity, "yellow_catfish", geometryVersion, prerequisites, receipt.copy(contentDrawn = false),
        ))
        assertFalse(RecognitionBusinessResultStableContract.isComplete(
            identity, "yellow_catfish", geometryVersion, prerequisites, receipt.copy(resultInfoProgress = .9f),
        ))
        assertFalse(RecognitionBusinessResultStableContract.isComplete(
            identity, "yellow_catfish", geometryVersion, prerequisites - ResultHandoffSubstage.RESULT_INFO_ARRIVAL, receipt,
        ))
        assertFalse(RecognitionBusinessResultStableContract.isComplete(
            identity, "other_species", geometryVersion, prerequisites, receipt,
        ))
    }
}
