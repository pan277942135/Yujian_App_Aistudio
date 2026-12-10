package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.recognition.domain.ClassifierResult
import com.yujian.ai.recognition.domain.ContourOutcome
import com.yujian.ai.recognition.domain.DetectorResult
import com.yujian.ai.recognition.domain.FishPathSnapshotRef
import com.yujian.ai.recognition.domain.MaskOutcome
import com.yujian.ai.recognition.domain.ModelBundleIdentity
import com.yujian.ai.recognition.domain.ModelIdentity
import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.recognition.domain.PStarGeometry
import com.yujian.ai.recognition.domain.RecognitionOutcome
import com.yujian.ai.recognition.domain.RecognitionResultSnapshot as FrozenSnapshot
import com.yujian.ai.recognition.domain.SpeciesResult
import com.yujian.ai.recognition.domain.DetectorDetection
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionDirectResultDeliveryContractTest {
    @Test
    fun directFormOpensForTheAttachedValidAttemptWithoutLegacyHandoffOrPresentFence() {
        val payload = committedSnapshot()
        val ready = ready(payload)

        assertTrue(ready)
        // Direct readiness relies on a committed classifier/photo identity and accepted route
        // attachment. It has no dependency on legacy Glyph receipts or a Present Fence.
        assertTrue(
            RecognitionDirectResultDeliveryContract.formInteractionsEnabled(
                directResultReady = ready,
                legacyHandoffMotionActive = true,
                legacyResultSceneStable = false,
            ),
        )
    }

    @Test
    fun directReadinessRejectsStaleIdentitySpeciesAndUnattachedRoute() {
        val payload = committedSnapshot()

        assertFalse(ready(payload, attempt = "old-attempt"))
        assertFalse(ready(payload, photoSha256 = "c".repeat(64)))
        assertFalse(ready(payload, speciesKey = "fixed-fish-name"))
        assertFalse(ready(payload, status = RecognitionHandoffTransactionStatus.NAVIGATION_REQUESTED))
        assertFalse(ready(payload, status = RecognitionHandoffTransactionStatus.NAVIGATION_FAILED))
    }

    @Test
    fun directTerminalReceiptRequiresTheSameSnapshotAndAnActuallyInteractiveDraw() {
        val payload = committedSnapshot()
        val receipt = RecognitionDirectResultFormDrawReceipt(
            identity = sceneIdentity(),
            snapshotId = payload.snapshotId,
            snapshotContentHash = payload.contentHash,
            resultIdentity = "grass_carp",
            layoutWidthPx = 1080,
            layoutHeightPx = 720,
            contentDrawn = true,
            formVisible = true,
            formInteractive = true,
            drawPassSequence = 1L,
            completedAtUptimeMs = 10L,
        )
        assertTrue(
            RecognitionDirectResultDeliveryContract.isFormDrawComplete(
                receipt, payload, sceneIdentity(), "session-1", "attempt-1", "photo-1",
                "b".repeat(64), "grass_carp",
            ),
        )
        assertFalse(
            RecognitionDirectResultDeliveryContract.isFormDrawComplete(
                receipt.copy(formInteractive = false), payload, sceneIdentity(), "session-1", "attempt-1",
                "photo-1", "b".repeat(64), "grass_carp",
            ),
        )
        assertFalse(
            RecognitionDirectResultDeliveryContract.isFormDrawComplete(
                receipt.copy(snapshotId = "stale-snapshot"), payload, sceneIdentity(), "session-1", "attempt-1",
                "photo-1", "b".repeat(64), "grass_carp",
            ),
        )
    }

    private fun ready(
        payload: FrozenSnapshot,
        session: String = "session-1",
        attempt: String = "attempt-1",
        image: String = "photo-1",
        photoSha256: String = "b".repeat(64),
        speciesKey: String = "grass_carp",
        status: RecognitionHandoffTransactionStatus = RecognitionHandoffTransactionStatus.RESULT_ATTACHED,
    ) = RecognitionDirectResultDeliveryContract.isSnapshotReady(
        committed = payload,
        dataReady = true,
        sessionId = session,
        attemptId = attempt,
        imageId = image,
        photoSha256 = photoSha256,
        photoIdentity = photoIdentity(),
        speciesKey = speciesKey,
        speciesName = "草鱼",
        navigationStatus = status,
    )

    private fun sceneIdentity() = RecognitionSceneIdentity(
        sessionId = "session-1", attemptId = "attempt-1", imageId = "photo-1",
        photoSha256 = "b".repeat(64), photoContentVersion = 1L, photoIdentity = photoIdentity(),
    )

    private fun photoIdentity() = PhotoIdentity(
        "photo-1", "a".repeat(64), "b".repeat(64), 100, 80, 1,
        PhotoIdentity.NORMALIZATION_VERSION_V1, 1L,
    )

    private fun committedSnapshot(): FrozenSnapshot {
        val photo = photoIdentity()
        return FrozenSnapshot.create(
            snapshotId = "snapshot-1",
            recognitionSessionId = "session-1",
            attemptId = "attempt-1",
            photoIdentity = photo,
            modelBundleIdentity = ModelBundleIdentity(
                ModelIdentity("detector", "v1", "d".repeat(64)),
                ModelIdentity("classifier", "v1", "e".repeat(64)),
                ModelIdentity("vision", "v1", "f".repeat(64)),
                ModelIdentity("decoder", "v1", "0".repeat(64)),
            ),
            detectorResult = DetectorResult("READY", listOf(DetectorDetection(.1f, .2f, .8f, .9f, .95f))),
            classifierResult = ClassifierResult(
                terminalStatus = "READY", modelRunId = "classifier-run-1",
                species = SpeciesResult("grass_carp", "草鱼", .95f),
                candidates = listOf(SpeciesResult("grass_carp", "草鱼", .95f)),
            ),
            maskOutcome = MaskOutcome("TRUSTED", true, "1".repeat(64), null),
            contourOutcome = ContourOutcome("CLOSED", true, "2".repeat(64)),
            pStarGeometry = PStarGeometry(.5f, .5f, 240f, 320f, 7L),
            fishPathSnapshotRef = FishPathSnapshotRef("fish-path-1", "c".repeat(64), 7L, photo),
            recognitionOutcome = RecognitionOutcome.FULL_REVEAL,
            committedAtMonotonicNanos = 1L,
        )
    }
}
