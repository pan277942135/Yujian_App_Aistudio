package com.yujian.ai.recognition.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies Work P0 V1.1 / T23 + Medium/Low confidence STATIC_RESULT contract:
 * STATIC_RESULT must commit immutably without fabricating FishPath/PStar, regardless
 * of whether SlimSAM finished (IDLE / TRUSTED / FAILED), while preserving ORB_ONLY strictness.
 */
class RecognitionStaticResultSnapshotTest {
    @Test
    fun t23_staticResultValidWithIdleTrustedOrFailedMaskAndCommitsImmutably() {
        val committer = RecognitionSnapshotCommitter().apply { activateAttempt("attempt-static") }

        val idleStatic = buildSnapshot("snap-static-idle", RecognitionOutcome.STATIC_RESULT, maskStatus = "IDLE", maskTrusted = false)
        val trustedStatic = buildSnapshot("snap-static-trusted", RecognitionOutcome.STATIC_RESULT, maskStatus = "TRUSTED", maskTrusted = true)
        val failedStatic = buildSnapshot("snap-static-failed", RecognitionOutcome.STATIC_RESULT, maskStatus = "FAILED", maskTrusted = false)

        assertTrue(idleStatic.isValid())
        assertTrue(trustedStatic.isValid())
        assertTrue(failedStatic.isValid())

        val commit = committer.commitOnce("attempt-static", idleStatic)
        assertEquals(SnapshotCommitStatus.COMMITTED, commit.status)
        assertEquals(idleStatic.contentHash, commit.snapshot?.contentHash)
        assertEquals(RecognitionOutcome.STATIC_RESULT, commit.snapshot?.recognitionOutcome)
    }

    @Test
    fun t23_staticResultRejectsFabricatedFishPathOrFailedClassifierAndPreservesOrbOnlyStrictness() {
        val photo = photoIdentity()
        val invalidWithPath = buildSnapshot(
            snapshotId = "snap-static-bad-path",
            outcome = RecognitionOutcome.STATIC_RESULT,
            maskStatus = "TRUSTED",
            maskTrusted = true,
            fishPath = FishPathSnapshotRef("path-1", "c".repeat(64), 3L, photo),
        )
        assertFalse(invalidWithPath.isValid())

        val invalidWithFailedClassifier = buildSnapshot(
            snapshotId = "snap-static-bad-cls",
            outcome = RecognitionOutcome.STATIC_RESULT,
            maskStatus = "IDLE",
            maskTrusted = false,
            classifierReady = false,
        )
        assertFalse(invalidWithFailedClassifier.isValid())

        val invalidOrbOnlyTrusted = buildSnapshot(
            snapshotId = "snap-orb-only-bad-trusted",
            outcome = RecognitionOutcome.ORB_ONLY,
            maskStatus = "TRUSTED",
            maskTrusted = true,
        )
        assertFalse(invalidOrbOnlyTrusted.isValid())
    }

    private fun photoIdentity() = PhotoIdentity(
        photoId = "photo-static-1",
        sourceBytesSha256 = "a".repeat(64),
        canonicalPixelSha256 = "b".repeat(64),
        width = 1080,
        height = 1440,
        sourceOrientation = 1,
        normalizationVersion = PhotoIdentity.NORMALIZATION_VERSION_V1,
        photoContentVersion = 1L,
    )

    private fun buildSnapshot(
        snapshotId: String,
        outcome: RecognitionOutcome,
        maskStatus: String,
        maskTrusted: Boolean,
        classifierReady: Boolean = true,
        fishPath: FishPathSnapshotRef? = null,
    ): RecognitionResultSnapshot {
        val photo = photoIdentity()
        return RecognitionResultSnapshot.create(
            snapshotId = snapshotId,
            recognitionSessionId = "session-static",
            attemptId = "attempt-static",
            photoIdentity = photo,
            modelBundleIdentity = ModelBundleIdentity(
                detector = ModelIdentity("DET_FISH", "v1", "d".repeat(64)),
                classifier = ModelIdentity("fish_classifier.tflite", "v1", "e".repeat(64)),
                visionEncoder = ModelIdentity("slimsam_vision_encoder_qint8.onnx", "v1", "f".repeat(64)),
                maskDecoder = ModelIdentity("slimsam_mask_decoder_qint8.onnx", "v1", "0".repeat(64)),
            ),
            detectorResult = DetectorResult("READY", listOf(DetectorDetection(.15f, .2f, .82f, .85f, .91f))),
            classifierResult = ClassifierResult(
                terminalStatus = if (classifierReady) "READY" else "FAILED",
                modelRunId = "classifier:attempt-static",
                species = if (classifierReady) SpeciesResult("crucian_carp", "鲫鱼", .68f) else null,
                candidates = if (classifierReady) listOf(SpeciesResult("crucian_carp", "鲫鱼", .68f)) else emptyList(),
            ),
            maskOutcome = MaskOutcome(
                terminalStatus = maskStatus,
                trusted = maskTrusted,
                maskSha256 = if (maskTrusted) "1".repeat(64) else null,
                failureCode = if (maskTrusted) null else "MASK_NOT_TRUSTED",
            ),
            contourOutcome = ContourOutcome(
                terminalStatus = if (maskTrusted) "CLOSED" else "UNAVAILABLE",
                closed = maskTrusted,
                geometrySha256 = if (maskTrusted) "2".repeat(64) else null,
            ),
            pStarGeometry = null,
            fishPathSnapshotRef = fishPath,
            recognitionOutcome = outcome,
            committedAtMonotonicNanos = 12_345L,
        )
    }
}
