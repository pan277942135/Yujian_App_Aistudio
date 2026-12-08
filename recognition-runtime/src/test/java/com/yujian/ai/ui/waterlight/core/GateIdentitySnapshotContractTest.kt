package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression contract for the Gate identity hand-off.
 *
 * The Gate control plane arms a Gate with the identity it read from the committed Result snapshot.
 * Producer receipts must quote that same identity, otherwise every Gate armed after the Result
 * snapshot is committed dies with GATE_IDENTITY_MISMATCH (the 26KF Stage 10 failure).
 *
 * These tests keep both halves honest: the fixed path must pass, and a receipt that drops the
 * snapshot dimension must still be rejected, so no future change can "fix" the failure by weakening
 * the Gate.
 */
class GateIdentitySnapshotContractTest {

    private val glyphSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.GLYPH_PATH)

    private val armedIdentity = RecognitionGateIdentity(
        attemptId = "attempt-1",
        photoIdentityHash = "photo-hash",
        snapshotId = "result-snapshot-1",
        snapshotContentHash = "snapshot-content-1",
        recognitionSessionId = "session-1",
        photoId = "image-1",
    )

    private fun armGlyphGate(): RecognitionGateDeadlineTracker {
        val tracker = RecognitionGateDeadlineTracker("attempt-1")
        val sequence = tracker.nextExternalSequence()
        val armed = tracker.armOnce(
            gateId = RecognitionGateId.GLYPH_PATH,
            nowUptimeMs = 10L,
            identity = armedIdentity,
            startEvent = RecognitionGateEvent(glyphSpec.startEvent, sequence, armedIdentity),
        )
        assertEquals(RecognitionGateRunStatus.WAITING, armed?.status)
        return tracker
    }

    private fun producerReceipt(
        tracker: RecognitionGateDeadlineTracker,
        snapshotId: String?,
        snapshotContentHash: String?,
    ): RecognitionGateReceipt {
        val sequence = tracker.nextExternalSequence()
        return RecognitionGateReceipt(
            receiptId = "attempt-1:GLYPH_PATH:$sequence",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = RecognitionGateId.GLYPH_PATH,
            producerId = glyphSpec.producerId,
            producerVersion = glyphSpec.producerVersion,
            recognitionSessionId = "session-1",
            attemptId = "attempt-1",
            photoId = "image-1",
            photoIdentityHash = "photo-hash",
            snapshotId = snapshotId,
            snapshotContentHash = snapshotContentHash,
            sourceEventId = "attempt-1:GLYPH_PATH:1:GLYPH_PATH_READY:test",
            eventSequence = sequence,
            stageId = "ORB_TO_NAME",
            kfId = "KF15",
            monotonicTimestampMs = 20L,
            resultStatus = "ACCEPTED",
        )
    }

    @Test
    fun producerReceiptQuotingPinnedSnapshotIdentitySatisfiesGate() {
        val tracker = armGlyphGate()
        val accepted = tracker.acceptReceipt(
            producerReceipt(tracker, "result-snapshot-1", "snapshot-content-1"),
            nowUptimeMs = 20L,
        )
        assertTrue(accepted)
        assertEquals(RecognitionGateRunStatus.SATISFIED, tracker.snapshot(20L).gates[RecognitionGateId.GLYPH_PATH]?.status)
        assertEquals(null, tracker.snapshot(20L).firstFailure)
    }

    @Test
    fun producerReceiptWithoutPinnedSnapshotIdentityIsStillRejected() {
        val tracker = armGlyphGate()
        val accepted = tracker.acceptReceipt(
            producerReceipt(tracker, snapshotId = null, snapshotContentHash = null),
            nowUptimeMs = 20L,
        )
        val firstFailure = tracker.snapshot(20L).firstFailure
        assertFalse(accepted)
        assertEquals("GATE_IDENTITY_MISMATCH", firstFailure?.failureCode)
        assertEquals(RecognitionGateId.GLYPH_PATH, firstFailure?.gateId)
    }

    @Test
    fun mismatchedSnapshotContentHashIsRejected() {
        val tracker = armGlyphGate()
        val accepted = tracker.acceptReceipt(
            producerReceipt(tracker, "result-snapshot-1", "different-content"),
            nowUptimeMs = 20L,
        )
        assertFalse(accepted)
        assertEquals("GATE_IDENTITY_MISMATCH", tracker.snapshot(20L).firstFailure?.failureCode)
    }

    @Test
    fun controllerQuotesTheGatePinnedSnapshotOnProducerReceipts() {
        val sceneIdentity = RecognitionSceneIdentity(
            sessionId = "session-1",
            attemptId = "attempt-1",
            imageId = "image-1",
            photoSha256 = "photo-hash",
            photoContentVersion = 1L,
        )
        val captured = mutableListOf<RecognitionGateProducerEvent>()
        val controller = RecognitionSceneAnimationController(
            monotonicClockMs = { 1_000L },
            gateIdentityProvider = { armedIdentity },
        )
        controller.beginNewSession(sceneIdentity, debugBuild = true, nowMs = 1_000L)
        controller.setGateProducerObserver { event ->
            captured += event
            true
        }
        controller.onPhotoTransformAvailable(
            ready = true,
            currentIdentity = sceneIdentity,
            geometryVersion = 9L,
            submittedAtUptimeMs = 1_000L,
        )
        controller.markPhotoFirstFrameCommitted(sceneIdentity, 1_000L)

        assertTrue(captured.isNotEmpty())
        val firstFrame = captured.firstOrNull { it.gateId == RecognitionGateId.PHOTO_FIRST_FRAME }
        assertEquals("result-snapshot-1", firstFrame?.snapshotId)
        assertEquals("snapshot-content-1", firstFrame?.snapshotContentHash)
        assertEquals("image-1", firstFrame?.photoId)
        assertEquals("attempt-1", firstFrame?.attemptId)
    }
}
