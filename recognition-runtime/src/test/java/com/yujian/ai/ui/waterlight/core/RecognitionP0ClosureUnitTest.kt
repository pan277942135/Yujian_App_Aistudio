package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER
import com.yujian.ai.ui.recognition.reveal.RecognitionFramePresentedReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphBounds
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphDrawReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphPathDescriptor
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Work P0 V1.1 targeted JVM tests covering T01–T06, T09–T19, T22, T24–T27
 * plus live-bug regressions for ORB_RELEASE stall & gate sequence synchronization.
 */
class RecognitionP0ClosureUnitTest {
    private val photoIdentity1 = PhotoIdentity(
        photoId = "photo-1",
        sourceBytesSha256 = "1".repeat(64),
        canonicalPixelSha256 = "a".repeat(64),
        width = 1080,
        height = 1440,
        sourceOrientation = 1,
        normalizationVersion = PhotoIdentity.NORMALIZATION_VERSION_V1,
        photoContentVersion = 1L,
    )
    private val identity1 = RecognitionSceneIdentity(
        sessionId = "session-1",
        attemptId = "attempt-1",
        imageId = "photo-1",
        photoSha256 = "a".repeat(64),
        photoContentVersion = 1L,
        photoIdentity = photoIdentity1,
    )
    private val identity2 = RecognitionSceneIdentity(
        sessionId = "session-2",
        attemptId = "attempt-2",
        imageId = "photo-2",
        photoSha256 = "b".repeat(64),
        photoContentVersion = 1L,
    )
    private val maskSha1 = "c".repeat(64)
    private val maskSha2 = "d".repeat(64)
    private val viewport1 = "0:0:44870000:44f00000"

    @Test
    fun t01_t02_orbAnchorEarlyMeasurementCachedAndAcceptedAfterGateArmWithoutTimeRace() {
        var liveClock = 500L
        val tracker = RecognitionGateDeadlineTracker(identity1.attemptId)
        val emitted = mutableListOf<RecognitionGateProducerEvent>()
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { liveClock })
        controller.setGateProducerObserver { event ->
            emitted += event
            val receipt = toReceipt(event, seq = tracker.nextExternalSequence())
            tracker.acceptReceipt(receipt, nowUptimeMs = liveClock)
        }
        controller.beginNewSession(identity1, debugBuild = false, nowMs = 500L)

        // Arm PHOTO_FIRST_FRAME at t=500, commit at t=600
        val gateId1 = RecognitionGateIdentity(
            attemptId = identity1.attemptId,
            photoIdentityHash = identity1.photoSha256,
            recognitionSessionId = identity1.sessionId,
            photoId = identity1.imageId,
        )
        assertNotNull(tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 500L, gateId1))
        liveClock = 600L
        assertTrue(controller.markPhotoFirstFrameCommitted(identity1, 600L))
        assertTrue(tracker.isSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME))

        // Early measurement BEFORE PROCESSING_GEOMETRY or ORB_ANCHOR gate is armed
        liveClock = 620L
        controller.onPhotoTransformAvailable(
            ready = true,
            currentIdentity = identity1,
            geometryVersion = 7L,
            viewportIdentity = viewport1,
            measuredAtUptimeMs = 615L,
            submittedAtUptimeMs = 620L,
            sourceEventId = "TEST_FIXTURE:PHOTO_TRANSFORM_7",
        )
        controller.onOrbAnchorAvailable(
            ready = true,
            currentIdentity = identity1,
            geometryVersion = 7L,
            centerX = 540f,
            centerY = 1650f,
            radiusPx = 76f,
            viewportIdentity = viewport1,
            measuredAtUptimeMs = 618L,
            submittedAtUptimeMs = 620L,
            sourceEventId = "TEST_FIXTURE:ORB_ANCHOR_7",
        )
        assertFalse(tracker.isSatisfied(RecognitionGateId.PROCESSING_GEOMETRY))
        assertFalse(tracker.isSatisfied(RecognitionGateId.ORB_ANCHOR))

        // Arm PROCESSING_GEOMETRY at t=700 (strictly AFTER early measurement 615ms) and replay
        liveClock = 700L
        val geomIdentity = gateId1.copy(geometryVersion = 7L, viewportIdentity = viewport1)
        assertNotNull(tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, 700L, geomIdentity))
        liveClock = 705L
        assertTrue(controller.resubmitCachedProcessingGeometryIfReady(705L))
        assertTrue(tracker.isSatisfied(RecognitionGateId.PROCESSING_GEOMETRY))

        // Enter ORB_WAKE and arm ORB_ANCHOR at t=800 (strictly AFTER early measurement 618ms), then replay via live clock
        liveClock = 800L
        assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(800L))
        assertNotNull(tracker.armOnce(RecognitionGateId.ORB_ANCHOR, 800L, geomIdentity))
        liveClock = 810L
        assertTrue(controller.resubmitCachedOrbAnchorIfReady(810L))
        assertTrue(tracker.isSatisfied(RecognitionGateId.ORB_ANCHOR))

        val acceptedOrbEvent = emitted.last { it.gateId == RecognitionGateId.ORB_ANCHOR }
        assertEquals(618L, acceptedOrbEvent.measuredAtMonotonicMs)
        assertEquals(810L, acceptedOrbEvent.monotonicTimestampMs)

        // Same receiptId with identical payload is idempotent; reusing receiptId with mutated payload fails closed
        val firstOrbReceipt = toReceipt(acceptedOrbEvent, seq = tracker.nextExternalSequence())
        assertTrue(tracker.acceptReceipt(firstOrbReceipt, nowUptimeMs = 820L))
        assertFalse(
            tracker.acceptReceipt(
                firstOrbReceipt.copy(sourceEventId = "TEST_FIXTURE:FORGED_REUSE", eventSequence = tracker.nextExternalSequence()),
                nowUptimeMs = 825L,
            ),
        )

        // Time regression: measuredAtMonotonicMs > monotonicTimestampMs must fail closed
        val tracker2 = RecognitionGateDeadlineTracker("attempt-time-reg")
        val id2 = RecognitionGateIdentity("attempt-time-reg", "a".repeat(64), recognitionSessionId = "s", photoId = "p")
        tracker2.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 100L, id2)
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.PHOTO_FIRST_FRAME)
        val badReceipt = RecognitionGateReceipt(
            receiptId = "bad-1",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = RecognitionGateId.PHOTO_FIRST_FRAME,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = "s",
            attemptId = "attempt-time-reg",
            photoId = "p",
            photoIdentityHash = "a".repeat(64),
            sourceEventId = "TEST_FIXTURE:BAD_TS",
            eventSequence = tracker2.nextExternalSequence(),
            stageId = RecognitionSceneStage.PHOTO_STABLE.name,
            monotonicTimestampMs = 150L,
            measuredAtMonotonicMs = 200L,
            resultStatus = "ACCEPTED",
        )
        assertFalse(tracker2.acceptReceipt(badReceipt, nowUptimeMs = 160L))
        assertEquals("GATE_RECEIPT_INVALID", tracker2.snapshot(160L).firstFailure?.failureCategory)
    }

    @Test
    fun t02_geometryVersionMismatchOnOrbAnchorRejected() {
        val tracker = RecognitionGateDeadlineTracker(identity1.attemptId)
        val baseId = RecognitionGateIdentity(
            attemptId = identity1.attemptId,
            photoIdentityHash = identity1.photoSha256,
            recognitionSessionId = identity1.sessionId,
            photoId = identity1.imageId,
        )
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 100L, baseId)
        tracker.markSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME, RecognitionGateEvent("PHOTO_FRAME_COMMITTED", tracker.nextExternalSequence(), baseId), 110L)
        val geomV2 = baseId.copy(geometryVersion = 2L, viewportIdentity = viewport1)
        tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, 120L, geomV2)
        tracker.markSatisfied(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateEvent("PROCESSING_GEOMETRY_READY", tracker.nextExternalSequence(), geomV2), 130L)
        tracker.armOnce(RecognitionGateId.ORB_ANCHOR, 140L, geomV2)

        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.ORB_ANCHOR)
        val mismatchedReceipt = RecognitionGateReceipt(
            receiptId = "orb-mismatch",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = RecognitionGateId.ORB_ANCHOR,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = identity1.sessionId,
            attemptId = identity1.attemptId,
            photoId = identity1.imageId,
            photoIdentityHash = identity1.photoSha256!!,
            sourceEventId = "TEST_FIXTURE:OLD_GEOM",
            eventSequence = tracker.nextExternalSequence(),
            stageId = RecognitionSceneStage.ORB_WAKE.name,
            geometryVersion = 1L,
            monotonicTimestampMs = 150L,
            measuredAtMonotonicMs = 120L,
            resultStatus = "ACCEPTED",
            viewportIdentity = viewport1,
        )
        assertFalse(tracker.acceptReceipt(mismatchedReceipt, 155L))
        assertFalse(tracker.isSatisfied(RecognitionGateId.ORB_ANCHOR))
    }

    @Test
    fun t03_staleAttemptReceiptAndOldAnchorRejected() {
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { 1_000L })
        controller.beginNewSession(identity1, debugBuild = false, nowMs = 100L)
        controller.beginNewSession(identity2, debugBuild = false, nowMs = 200L)

        // Old attempt events must be ignored
        assertFalse(controller.markPhotoFirstFrameCommitted(identity1, 250L))
        controller.onOrbAnchorAvailable(
            ready = true,
            currentIdentity = identity1,
            geometryVersion = 1L,
            centerX = 100f,
            centerY = 100f,
            radiusPx = 40f,
            viewportIdentity = viewport1,
            measuredAtUptimeMs = 240L,
            submittedAtUptimeMs = 250L,
        )
        assertEquals(false, controller.gateSnapshot(250L)["orbAnchorReady"])
        assertFalse(
            controller.onMaskTerminal(
                trusted = true,
                contourValid = true,
                contourClosed = true,
                currentIdentity = identity1,
                nowMs = 260L,
            ),
        )
        assertEquals(RecognitionMaskTerminalState.PENDING, controller.maskTerminalState())
    }

    @Test
    fun t04_t05_t06_classifierFirstDoesNotForceMaskTerminalAndMaskCommitsStrictlyOnce() {
        var clock = 1_000L
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { clock })
        controller.beginNewSession(identity1, debugBuild = false, nowMs = 1_000L)
        controller.markPhotoFirstFrameCommitted(identity1, 1_000L)

        // T04: Classifier finishes first while MagicTouch is still running
        controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = false,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = identity1,
        )
        // Pure stage queries must have zero side-effects on Mask terminal state
        clock = 2_500L
        val queriedStage = controller.currentSceneStage(clock)
        assertNotNull(queriedStage)
        assertEquals(RecognitionMaskTerminalState.RUNNING, controller.maskTerminalState())
        assertEquals(SceneMaskState.PENDING, controller.modelGates.magicTouch)

        // T05: MagicTouch READY commits Trusted Mask once (after updateModelJoin supplies SHA/version)
        controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = true,
            contourValid = true,
            contourClosed = true,
            currentIdentity = identity1,
            maskSha256 = maskSha1,
            maskVersion = 4L,
        )
        assertTrue(
            controller.onMaskTerminal(
                trusted = true,
                contourValid = true,
                contourClosed = true,
                currentIdentity = identity1,
                terminalState = RecognitionMaskTerminalState.READY_TRUSTED,
                nowMs = 2_600L,
            ),
        )
        assertEquals(RecognitionMaskTerminalState.READY_TRUSTED, controller.maskTerminalState())
        assertEquals(SceneMaskState.TRUSTED, controller.modelGates.magicTouch)
        // Conflicting second commit must be rejected
        assertFalse(
            controller.onMaskTerminal(
                trusted = false,
                contourValid = false,
                contourClosed = false,
                failedTerminal = true,
                currentIdentity = identity1,
                terminalState = RecognitionMaskTerminalState.FAILED,
                nowMs = 2_700L,
            ),
        )
        assertEquals(RecognitionMaskTerminalState.READY_TRUSTED, controller.maskTerminalState())

        // T06: New Attempt where Mask FAILED commits strictly once
        controller.beginNewSession(identity2, debugBuild = false, nowMs = 3_000L)
        assertTrue(
            controller.onMaskTerminal(
                trusted = false,
                contourValid = false,
                contourClosed = false,
                failedTerminal = true,
                currentIdentity = identity2,
                terminalState = RecognitionMaskTerminalState.FAILED,
                nowMs = 3_100L,
            ),
        )
        assertEquals(RecognitionMaskTerminalState.FAILED, controller.maskTerminalState())
        // Conflicting READY_TRUSTED commit rejected
        assertFalse(
            controller.onMaskTerminal(
                trusted = true,
                contourValid = true,
                contourClosed = true,
                currentIdentity = identity2,
                terminalState = RecognitionMaskTerminalState.READY_TRUSTED,
                nowMs = 3_300L,
            ),
        )
        assertEquals(RecognitionMaskTerminalState.FAILED, controller.maskTerminalState())
    }

    @Test
    fun t09_t10_t11_t12_t15_maskShaPStarAndFishPathVersionValidation() {
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { 500L })
        controller.beginNewSession(identity1, debugBuild = false, nowMs = 0L)
        controller.markPhotoFirstFrameCommitted(identity1, 0L)
        controller.onPhotoTransformAvailable(true, identity1, geometryVersion = 10L, viewportIdentity = viewport1)
        controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = true,
            contourValid = true,
            contourClosed = true,
            currentIdentity = identity1,
            maskSha256 = maskSha1,
            maskVersion = 4L,
        )

        val validPStar = WaterLightPathPoint(.45f, .55f)
        val validPathId = pathId(identity1, 10L, maskSha1, 4L, validPStar)

        // T09: Mismatched Mask SHA rejected
        assertFalse(
            controller.onFishContactPathAvailable(
                pathId = pathId(identity1, 10L, maskSha2, 4L, validPStar),
                maskSha256 = maskSha2,
                maskVersion = 4L,
                geometryVersion = 10L,
                contactPointNormalizedSource = validPStar,
                currentIdentity = identity1,
            ),
        )
        // T11: Non-finite / out-of-range PStar rejected
        assertFalse(
            controller.onFishContactPathAvailable(
                pathId = validPathId,
                maskSha256 = maskSha1,
                maskVersion = 4L,
                geometryVersion = 10L,
                contactPointNormalizedSource = WaterLightPathPoint(Float.NaN, .5f),
                currentIdentity = identity1,
            ),
        )
        // T12: Real path producer accepted
        assertTrue(
            controller.onFishContactPathAvailable(
                pathId = validPathId,
                maskSha256 = maskSha1,
                maskVersion = 4L,
                geometryVersion = 10L,
                contactPointNormalizedSource = validPStar,
                currentIdentity = identity1,
            ),
        )
        // Accept PATH_TO_FISH ABSORB event so fishContactPathId is set before prepareFishPathSnapshot
        val goodSnap = buildFishPathSnapshot(identity1, geometryVersion = 10L, maskSha = maskSha1, maskVersion = 4L, pStar = validPStar)
        acceptAbsorbEventForStage(controller, identity1, RecognitionSceneStage.PATH_TO_FISH, 500L, 10L, goodSnap)

        // T15: FishPath snapshot with mismatched geometryVersion or maskVersion rejected
        assertFalse(controller.prepareFishPathSnapshot(goodSnap.copy(geometryVersion = 11L), identity1))
        assertFalse(controller.prepareFishPathSnapshot(goodSnap.copy(maskVersion = 5L), identity1))
        assertTrue(controller.prepareFishPathSnapshot(goodSnap, identity1))
    }

    @Test
    fun t13_t14_dualEndpointPrepareAbortAndCommitCompensation() {
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { 500L })
        controller.beginNewSession(identity1, debugBuild = false, nowMs = 0L)
        controller.markPhotoFirstFrameCommitted(identity1, 0L)
        controller.onPhotoTransformAvailable(true, identity1, geometryVersion = 10L, viewportIdentity = viewport1)
        controller.updateModelJoin(
            detectorReady = true, classifierReady = true, magicTouchTerminal = true,
            maskTrusted = true, contourValid = true, contourClosed = true,
            currentIdentity = identity1, maskSha256 = maskSha1, maskVersion = 4L,
        )
        val pStar = WaterLightPathPoint(.45f, .55f)
        val snap = buildFishPathSnapshot(identity1, 10L, maskSha1, 4L, pStar)
        assertTrue(controller.onFishContactPathAvailable(snap.fishPathId, maskSha1, 4L, 10L, pStar, identity1))
        acceptAbsorbEventForStage(controller, identity1, RecognitionSceneStage.PATH_TO_FISH, 500L, 10L, snap)

        val coordinator = RecognitionPathBindingCommitCoordinator()
        val bindId = RecognitionPathBindingIdentity(
            recognitionSessionId = identity1.sessionId,
            attemptId = identity1.attemptId,
            photoId = identity1.imageId,
            photoIdentityHash = identity1.photoSha256!!,
            pathSnapshotContentHash = snap.calculateContentSha256(),
            fishPathId = snap.fishPathId,
            maskSha256 = snap.maskSha256,
            maskVersion = snap.maskVersion,
            geometryVersion = snap.geometryVersion,
        )

        // Prepare failure on Store must invoke abortPreparedController and leave Controller unbound
        var preparedAborted = false
        var storeAborted = false
        assertTrue(controller.prepareFishPathSnapshot(snap, identity1))
        val failedPrep = coordinator.commit(
            identity = bindId,
            nowUptimeMs = 500L,
            controllerPrepared = true,
            storePrepared = false,
            commitController = { r -> controller.commitFishPathBinding(r, identity1) },
            commitStore = { true },
            abortPreparedController = {
                preparedAborted = true
                controller.clearPreparedFishPathSnapshot()
            },
            abortStore = { storeAborted = true },
        )
        assertNull(failedPrep)
        assertTrue(preparedAborted)
        assertTrue(storeAborted)
        assertFalse(controller.fishPathSnapshotReady())

        // Store Commit failure must compensate Controller commit cleanly
        var compensated = false
        assertTrue(controller.prepareFishPathSnapshot(snap, identity1))
        val failedCommit = coordinator.commit(
            identity = bindId,
            nowUptimeMs = 520L,
            controllerPrepared = true,
            storePrepared = true,
            commitController = { r -> controller.commitFishPathBinding(r, identity1) },
            commitStore = { false },
            compensateController = { r ->
                compensated = true
                controller.abortFishPathBinding(r)
            },
        )
        assertNull(failedCommit)
        assertTrue(compensated)
        assertFalse(controller.fishPathSnapshotReady())

        // Both endpoints prepare & commit -> single frozen receipt
        assertTrue(controller.prepareFishPathSnapshot(snap, identity1))
        val committed = coordinator.commit(
            identity = bindId,
            nowUptimeMs = 540L,
            controllerPrepared = true,
            storePrepared = true,
            commitController = { r -> controller.commitFishPathBinding(r, identity1) },
            commitStore = { true },
        )
        assertNotNull(committed)
        assertTrue(controller.fishPathSnapshotReady())
    }

    @Test
    fun t16_t17_t18_t19_contourOrderingAndFishGoldPeak1000msStabilityWindowWithDriftReset() {
        var now = 0L
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { now })
        controller.beginNewSession(identity1, debugBuild = false, nowMs = 0L)
        controller.markPhotoFirstFrameCommitted(identity1, 0L)
        controller.onPhotoTransformAvailable(true, identity1, geometryVersion = 10L, viewportIdentity = viewport1)
        controller.onOrbAnchorAvailable(true, identity1, geometryVersion = 10L, centerX = 540f, centerY = 1600f, radiusPx = 72f, viewportIdentity = viewport1)
        controller.updateModelJoin(
            detectorReady = true, classifierReady = true, magicTouchTerminal = true,
            maskTrusted = true, contourValid = true, contourClosed = true,
            currentIdentity = identity1, maskSha256 = maskSha1, maskVersion = 4L,
        )
        val pStar = WaterLightPathPoint(.45f, .55f)
        val snap = buildFishPathSnapshot(identity1, 10L, maskSha1, 4L, pStar)
        assertTrue(controller.onFishContactPathAvailable(snap.fishPathId, maskSha1, 4L, 10L, pStar, identity1))
        acceptAbsorbEventForStage(controller, identity1, RecognitionSceneStage.PATH_TO_FISH, 100L, 10L, snap)
        assertTrue(controller.onFishPathSnapshot(snap, identity1))
        controller.onRevealDecision(RecognitionRevealDecisionState.FISH_FOCUS_READY, 100L, identity1)

        // T16/T17: Strict Contour A -> B -> C receipt binding
        now = 1_000L
        controller.beginStepPreview(RecognitionSceneStage.CONTOUR_A, now)
        // Out-of-order B while on CONTOUR_A rejected
        assertFalse(
            controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    identity = identity1, stage = RecognitionSceneStage.CONTOUR_B,
                    maskSha256 = maskSha1, maskVersion = 4L, geometryVersion = 10L,
                    fishPathId = snap.fishPathId, stageProgress = 1f, renderedContourProgress = 2f / 3f,
                    contourStrokeDrawn = true, drawPassSequence = 1L,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), now),
                identity1,
            ),
        )
        assertTrue(
            controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    identity = identity1, stage = RecognitionSceneStage.CONTOUR_A,
                    maskSha256 = maskSha1, maskVersion = 4L, geometryVersion = 10L,
                    fishPathId = snap.fishPathId, stageProgress = 1f, renderedContourProgress = 1f / 3f,
                    contourStrokeDrawn = true, drawPassSequence = 1L,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), now),
                identity1,
            ),
        )
        now = 1_500L
        controller.beginStepPreview(RecognitionSceneStage.CONTOUR_B, now)
        assertTrue(
            controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    identity = identity1, stage = RecognitionSceneStage.CONTOUR_B,
                    maskSha256 = maskSha1, maskVersion = 4L, geometryVersion = 10L,
                    fishPathId = snap.fishPathId, stageProgress = 1f, renderedContourProgress = 2f / 3f,
                    contourStrokeDrawn = true, drawPassSequence = 2L,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), now),
                identity1,
            ),
        )
        now = 2_000L
        controller.beginStepPreview(RecognitionSceneStage.CONTOUR_C, now)
        assertTrue(
            controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    identity = identity1, stage = RecognitionSceneStage.CONTOUR_C,
                    maskSha256 = maskSha1, maskVersion = 4L, geometryVersion = 10L,
                    fishPathId = snap.fishPathId, stageProgress = 1f, renderedContourProgress = 1f,
                    contourStrokeDrawn = true, drawPassSequence = 3L,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), now),
                identity1,
            ),
        )

        // T18: Enter FISH_GOLD_PEAK in AUTO mode and enforce full 1000ms uninterrupted stability window
        now = 2_500L
        controller.beginStepPreview(RecognitionSceneStage.CONTOUR_C, now)
        controller.playProductionTimeline(now, now)
        // Advance CONTOUR_C -> FISH_GOLD_PEAK after minVisibleMs (450ms)
        now = 3_000L
        assertEquals(RecognitionSceneStage.FISH_GOLD_PEAK, controller.currentSceneStage(now))
        now = 3_050L
        assertTrue(
            controller.onFishGoldRenderComplete(
                RecognitionFishGoldRenderReceipt(
                    identity = identity1, stage = RecognitionSceneStage.FISH_GOLD_PEAK,
                    maskSha256 = maskSha1, maskVersion = 4L, geometryVersion = 10L,
                    fishPathId = snap.fishPathId, renderedProgress = 1f,
                    contourDrawn = true, goldCoreDrawn = true, softGlowDrawn = true,
                    outerHaloDrawn = true, glintDrawn = true, drawPassSequence = 4L,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), now),
                identity1,
            ),
        )
        for (frameIndex in 1L..4L) {
            now = 3_050L + frameIndex * 100L
            assertTrue(controller.onFishGoldRenderComplete(
                RecognitionFishGoldRenderReceipt(
                    identity = identity1, stage = RecognitionSceneStage.FISH_GOLD_PEAK,
                    maskSha256 = maskSha1, maskVersion = 4L, geometryVersion = 10L,
                    fishPathId = snap.fishPathId, renderedProgress = 1f,
                    contourDrawn = true, goldCoreDrawn = true, softGlowDrawn = true,
                    outerHaloDrawn = true, glintDrawn = true, drawPassSequence = 4L + frameIndex,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), now),
                identity1,
            ))
        }
        // At 3_500ms, 500ms into the Gold stage, the scene remains in FISH_GOLD_PEAK.
        now = 3_500L
        assertEquals(RecognitionSceneStage.FISH_GOLD_PEAK, controller.currentSceneStage(now))
        assertFalse(controller.fishStabilitySnapshot().stable)

        // T19: Drift during stability window resets timer and increments resetCount
        now = 3_700L
        assertTrue(controller.notifyFishStabilityDrift(now, identity1))
        val afterDrift = controller.fishStabilitySnapshot()
        assertEquals(1, afterDrift.resetCount)
        assertFalse(afterDrift.stable)
        // Resume proof only with new presented GL frames; stale frames cannot complete stability.
        for (frameIndex in 0L..10L) {
            now = 3_700L + frameIndex * 100L
            assertTrue(controller.onFishGoldRenderComplete(
                RecognitionFishGoldRenderReceipt(
                    identity = identity1, stage = RecognitionSceneStage.FISH_GOLD_PEAK,
                    maskSha256 = maskSha1, maskVersion = 4L, geometryVersion = 10L,
                    fishPathId = snap.fishPathId, renderedProgress = 1f,
                    contourDrawn = true, goldCoreDrawn = true, softGlowDrawn = true,
                    outerHaloDrawn = true, glintDrawn = true, drawPassSequence = 5L + frameIndex,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), now),
                identity1,
            ))
        }
        now = 4_700L
        assertEquals(RecognitionSceneStage.ORB_RETURN, controller.currentSceneStage(now))
        val completedStability = controller.fishStabilitySnapshot()
        assertTrue(completedStability.stable)
        assertNotNull(completedStability.startedAtMs)
        assertNotNull(completedStability.completedAtMs)
        assertTrue(completedStability.completedAtMs!! - completedStability.startedAtMs!! >= 1_000L)
    }

    @Test
    fun t22_t24_t25_t26_t27_orbReturnIdentityResultGeometryReplayRollbackAndAttemptIsolation() {
        var now = 1_000L
        val emitted = mutableListOf<RecognitionGateProducerEvent>()
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { now })
        controller.setGateProducerObserver { event ->
            emitted += event
            true
        }
        controller.beginNewSession(identity1, debugBuild = false, nowMs = now)
        controller.markPhotoFirstFrameCommitted(identity1, now)

        // T24: Early RESULT_HOST_GEOMETRY measured before Result gate is armed can be replayed cleanly
        now = 1_100L
        controller.setResultGeometryState(SceneGeometryState.READY, now, identity1, geometryVersions = setOf(12L))
        assertTrue(emitted.any { it.gateId == RecognitionGateId.RESULT_HOST_GEOMETRY && it.measuredAtMonotonicMs == 1_100L })

        // T24/T25: Handoff event rollback prevents split-brain if Store rejects
        now = 1_200L
        controller.beginStepPreview(RecognitionSceneStage.SPECIES_NAME_REVEAL, now)
        val glyphDesc = RecognitionGlyphPathDescriptor(
            identity = identity1, speciesKey = "grass_carp", speciesName = "草鱼",
            pathId = "TEST_FIXTURE:glyph:grass_carp", geometryVersion = 12L,
            expectedCharacterCount = 2, builtCharacterCount = 2, contourCount = 6,
            totalPathLengthPx = 300f, bounds = RecognitionGlyphBounds(0f, 0f, 180f, 70f),
        )
        val glyphDraw = RecognitionGlyphDrawReceipt(
            identity = identity1, speciesKey = "grass_carp", speciesName = "草鱼",
            pathId = glyphDesc.pathId, geometryVersion = 12L, renderedProgress = 1f,
            fillPathDrawn = true, contourPathDrawn = true, drawPassSequence = 1L,
        )
        val glyphFrame = RecognitionFramePresentedReceipt(
            identity = identity1, snapshotId = null, snapshotContentHash = null,
            renderer = "COMPOSE_TEXT_GLYPH", stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            checkpointId = "KF18", frameSequence = 1L, geometryVersion = 12L,
            drawPassSequence = 1L, presentFenceSignalTimeNanos = 1_200_000_000L, observedAtUptimeMs = 1_200L,
        )
        val readiness = RecognitionGlyphReadiness(
            speciesResultReady = true, glyphPathReady = true, glyphRevealRendered = true,
            nameStable = false, descriptor = glyphDesc, renderReceipt = glyphDraw, framePresentedReceipt = glyphFrame,
        )
        controller.onGlyphPathReady(readiness, identity1)
        assertTrue(controller.onGlyphRevealRendered(readiness, identity1))

        val nameStable = RecognitionResultHandoffEvent(
            identity = identity1,
            maskSha256 = null, maskVersion = null, geometryVersion = 12L,
            pathId = null, pathGeometryVersion = null, pStarNormalizedSource = null,
            pathSegments = emptyList(),
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            substage = ResultHandoffSubstage.NAME_STABLE,
            eventSequence = 1L,
            monotonicTimestampMs = 1_300L,
            eventProducer = RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER,
            source = "SPECIES_NAME_REVEAL",
            target = "RESIDUE_SETTLE",
            feedback = "NAME_STABLE",
            progress = 1f,
            renderStatus = "READY",
            resultIdentity = "grass_carp",
            glyphReadiness = readiness.copy(nameStable = true),
        )
        val firstReceipt = controller.acceptResultHandoffEvent(nameStable)
        assertTrue("NAME_STABLE should accept: ${firstReceipt.rejectionReason}", firstReceipt.accepted)
        // Duplicate rejected idempotently
        assertFalse(controller.acceptResultHandoffEvent(nameStable).accepted)
        // Rollback removes it so retry can succeed once Store is ready
        assertTrue(controller.rollbackResultHandoffEvent(nameStable))
        assertTrue(controller.acceptResultHandoffEvent(nameStable).accepted)

        // T26: Single-gate timeout (3050ms > 3000ms PHOTO_FIRST_FRAME deadline, < 5000ms attempt wait budget)
        val tracker = RecognitionGateDeadlineTracker(identity1.attemptId)
        val gateId = RecognitionGateIdentity(identity1.attemptId, identity1.photoSha256, recognitionSessionId = identity1.sessionId, photoId = identity1.imageId)
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 1_000L, gateId)
        val timedOut = tracker.evaluateTimeouts(4_050L)
        assertEquals(listOf(RecognitionGateId.PHOTO_FIRST_FRAME), timedOut)
        assertEquals("NON_MODEL_GATE_TIMEOUT", tracker.snapshot(4_050L).firstFailure?.failureCategory)

        // T27: Reset for new Attempt isolates completely
        assertTrue(tracker.resetForNewAttempt(identity2.attemptId, 61_500L))
        assertNull(tracker.snapshot(61_500L).firstFailure)
        controller.beginNewSession(identity2, debugBuild = false, nowMs = 61_500L)
        assertEquals(RecognitionMaskTerminalState.PENDING, controller.maskTerminalState())
        assertFalse(controller.fishPathSnapshotReady())
    }

    /**
     * Regression test for Live Bug #1 (stuck on ORB_RELEASE · Gate: [] with no fish contour drawing):
     * 1. Classifier + MagicTouch complete early during ORB_RELEASE, repeatedly invoking onRevealDecision().
     * 2. Observational PIXELCOPY_CAPTURE times out inside RecognitionGateDeadlineTracker.
     * 3. RELEASE EnergyEvent + Stage045 GL onEnergyPathRenderComplete must NOT suffer EVENT_SEQUENCE_MISMATCH
     *    or GATE_EVENT_ORDER_INVALID, and stage must advance cleanly ORB_RELEASE -> PERIMETER_ARRIVAL -> PATH_TO_FISH -> CONTOUR_A.
     */
    @Test
    fun liveBug01_earlyRevealDecisionAndPixelCopyTimeoutDoNotStallOrbReleaseOrBlockFishContour() {
        var now = 1_000L
        val tracker = RecognitionGateDeadlineTracker(identity1.attemptId)
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { now })
        val gateIdentity = RecognitionGateIdentity(
            attemptId = identity1.attemptId,
            photoIdentityHash = identity1.photoSha256,
            recognitionSessionId = identity1.sessionId,
            photoId = identity1.imageId,
        )
        val geomIdentity = gateIdentity.copy(geometryVersion = 10L, viewportIdentity = viewport1)
        controller.setGateProducerObserver { event ->
            val targetId = if (event.gateId in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR)) {
                geomIdentity
            } else gateIdentity
            if (tracker.snapshot(now).gates[event.gateId] == null && event.gateId == RecognitionGateId.REVEAL_DECISION) {
                val spec = RecognitionGateDeadlinePolicyV1.spec(event.gateId)
                tracker.armOnce(event.gateId, now, targetId, RecognitionGateEvent(spec.startEvent, tracker.nextExternalSequence(), targetId))
            }
            val receipt = toReceipt(event, seq = tracker.nextExternalSequence())
            tracker.acceptReceipt(receipt, nowUptimeMs = now)
        }
        controller.setStageAdvanceAuthorizer { stage, _ ->
            val req = RecognitionSceneGateRequirements.forStage(stage, controller.currentRevealDecision()) ?: return@setStageAdvanceAuthorizer false
            tracker.authorizeAdvance(req)
        }

        // Start session & advance PHOTO_STABLE -> ORB_WAKE -> ORB_RELEASE
        controller.beginNewSession(identity1, debugBuild = false, nowMs = now)
        assertNotNull(tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, now, gateIdentity))
        now = 1_050L
        assertTrue(controller.markPhotoFirstFrameCommitted(identity1, now))
        assertNotNull(tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, now, geomIdentity))
        controller.onPhotoTransformAvailable(true, identity1, geometryVersion = 10L, viewportIdentity = viewport1, measuredAtUptimeMs = now, submittedAtUptimeMs = now)
        assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(now))

        assertNotNull(tracker.armOnce(RecognitionGateId.ORB_ANCHOR, now, geomIdentity))
        controller.onOrbAnchorAvailable(true, identity1, geometryVersion = 10L, centerX = 540f, centerY = 1650f, radiusPx = 72f, viewportIdentity = viewport1, measuredAtUptimeMs = now, submittedAtUptimeMs = now)
        // Also arm observational PIXELCOPY_CAPTURE so it times out during ORB_RELEASE
        assertNotNull(tracker.armOnce(RecognitionGateId.PIXELCOPY_CAPTURE, now, gateIdentity, blocksAutoPlayback = false))

        now = 1_450L
        assertEquals(RecognitionSceneStage.ORB_RELEASE, controller.currentSceneStage(now))
        assertNotNull(tracker.armOnce(RecognitionGateId.RELEASE_RENDER, now, gateIdentity))

        // Models finish EARLY during ORB_RELEASE (exact screenshot state: "识别结果已就绪，正在呈现水光揭晓")
        now = 1_800L
        controller.updateModelJoin(
            detectorReady = true, classifierReady = true, magicTouchTerminal = true,
            maskTrusted = true, contourValid = true, contourClosed = true,
            currentIdentity = identity1, maskSha256 = maskSha1, maskVersion = 4L,
        )
        val seqBeforeReveal = controller.currentFrame(identity1, now, 10L).eventSequence
        // Repeated recompositions invoke onRevealDecision before recordEnergyEventWithReason
        repeat(5) {
            controller.onRevealDecision(RecognitionRevealDecisionState.FISH_FOCUS_READY, now, identity1)
        }
        val seqAfterReveal = controller.currentFrame(identity1, now, 10L).eventSequence
        assertEquals("Idempotent REVEAL_DECISION must not churn eventSequence", seqBeforeReveal, seqAfterReveal)

        // Advance past ORB_RELEASE minimum (600ms) AND trigger PIXELCOPY_CAPTURE timeout (>1500ms after 1050ms)
        now = 2_600L
        val timedOut = tracker.evaluateTimeouts(now)
        assertTrue("PIXELCOPY_CAPTURE observational timeout should fire", RecognitionGateId.PIXELCOPY_CAPTURE in timedOut)
        assertNull("Observational timeout must not record blocking firstFailure", tracker.snapshot(now).firstFailure)

        // Produce & record RELEASE EnergyEvent at stageProgress == 1.0
        val releaseFrame = controller.currentFrame(identity1, now, 10L)
        assertTrue(releaseFrame.stageProgress >= .999f)
        val releaseGeom = WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(540f, 1580f), WaterLightPathPoint(540f, 1320f), seed = 1,
        )!!
        val wlRelease = WaterLightFrame(
            sessionId = identity1.sessionId, photoSha256 = identity1.photoSha256,
            elapsedMs = releaseFrame.opticalReferenceElapsedMs,
            opticalReferenceElapsedMs = releaseFrame.opticalReferenceElapsedMs,
            phase = WaterLightPhase.PROCESSING, completion = 1f, reducedMotion = false,
            geometryVersion = 10L, attemptId = identity1.attemptId, imageId = identity1.imageId,
            photoContentVersion = identity1.photoContentVersion, eventSequence = releaseFrame.eventSequence,
            sceneFrameOverride = releaseFrame, photoIdentity = identity1.photoIdentity,
        )
        val releaseEvent = WaterLightEnergy.at(wlRelease, trustedMask = false, pathGeometry = releaseGeom)!!
        assertTrue(controller.recordEnergyEventWithReason(releaseFrame, releaseEvent).accepted)

        // Duplicate RELEASE while waiting for GL swap must return EVENT_DUPLICATE and not churn eventSequence
        val nextFrame = controller.currentFrame(identity1, now + 16L, 10L)
        val dupEvent = WaterLightEnergy.at(wlRelease.copy(eventSequence = nextFrame.eventSequence, sceneFrameOverride = nextFrame), trustedMask = false, pathGeometry = releaseGeom)!!
        assertEquals(EnergyEventRejectionReason.EVENT_DUPLICATE, controller.recordEnergyEventWithReason(nextFrame, dupEvent).rejectionReason)

        // Stage045 GL swap completes RELEASE_RENDER receipt
        now = 2_620L
        val releaseReceipt = RecognitionEnergyPathRenderReceipt(
            identity = identity1, eventId = releaseEvent.eventId, stage = RecognitionSceneStage.ORB_RELEASE,
            feedback = EnergyFeedback.RELEASE, pathId = releaseEvent.pathId!!, geometryVersion = 10L,
            pathGeometry = releaseGeom, pathSegments = emptyList(),
            pathContentSha256 = releaseEvent.calculatePathContentSha256(),
            sourceStageProgress = 1f, renderedProgress = 1f, renderedSegmentCount = 1,
            eglSwapSucceeded = true, frameSequence = 1L, observedAtUptimeMs = now,
        )
        assertTrue("RELEASE_RENDER receipt must commit cleanly", controller.onEnergyPathRenderComplete(releaseEvent, releaseReceipt, identity1))
        assertTrue("RELEASE_RENDER gate must be satisfied without GATE_EVENT_ORDER_INVALID", tracker.isSatisfied(RecognitionGateId.RELEASE_RENDER))

        // Controller must advance from ORB_RELEASE -> PERIMETER_ARRIVAL!
        assertEquals(RecognitionSceneStage.PERIMETER_ARRIVAL, controller.currentSceneStage(now))
    }

    private fun acceptAbsorbEventForStage(
        controller: RecognitionSceneAnimationController,
        id: RecognitionSceneIdentity,
        stage: RecognitionSceneStage,
        nowMs: Long,
        geometryVersion: Long,
        snap: RecognitionFishPathSnapshot,
    ) {
        controller.beginStepPreview(stage, nowMs)
        val base = controller.currentFrame(id, nowMs, geometryVersion)
        val completed = base.copy(stageProgress = 1f)
        val wlFrame = WaterLightFrame(
            sessionId = id.sessionId, photoSha256 = id.photoSha256,
            elapsedMs = completed.opticalReferenceElapsedMs,
            opticalReferenceElapsedMs = completed.opticalReferenceElapsedMs,
            phase = WaterLightPhase.PROCESSING, completion = 1f, reducedMotion = false,
            geometryVersion = geometryVersion, attemptId = id.attemptId, imageId = id.imageId,
            photoContentVersion = id.photoContentVersion, eventSequence = completed.eventSequence,
            sceneFrameOverride = completed, photoIdentity = id.photoIdentity,
        )
        val absorb = WaterLightEnergy.at(
            frame = wlFrame,
            trustedMask = true,
            pathGeometry = snap.fishPathGeometry,
            pathIdOverride = snap.fishPathId,
            pathMaskSha256 = snap.maskSha256,
            pathMaskVersion = snap.maskVersion,
            pathGeometryVersion = snap.geometryVersion,
            pathContactPointNormalizedSource = snap.pStarNormalizedSource,
        )!!
        assertTrue(controller.recordEnergyEventWithReason(completed, absorb).accepted)
    }

    private fun toReceipt(event: RecognitionGateProducerEvent, seq: Long) = RecognitionGateReceipt(
        receiptId = "${event.attemptId}:${event.gateId.name}:$seq",
        receiptType = "PRODUCTION_SUCCESS",
        gateId = event.gateId,
        producerId = event.producerId,
        producerVersion = event.producerVersion,
        recognitionSessionId = event.recognitionSessionId,
        attemptId = event.attemptId,
        photoId = event.photoId,
        photoIdentityHash = event.photoIdentityHash,
        snapshotId = event.snapshotId,
        snapshotContentHash = event.snapshotContentHash,
        sourceEventId = event.sourceEventId,
        eventSequence = seq,
        stageId = event.stageId,
        kfId = event.kfId,
        geometryVersion = event.geometryVersion,
        contentHash = event.contentHash,
        monotonicTimestampMs = event.monotonicTimestampMs,
        measuredAtMonotonicMs = event.measuredAtMonotonicMs,
        resultStatus = event.resultStatus,
        viewportIdentity = event.viewportIdentity,
    )

    private fun pathId(
        id: RecognitionSceneIdentity,
        geometryVersion: Long,
        maskSha: String,
        maskVersion: Long,
        pStar: WaterLightPathPoint,
    ): String = "waterlight:${id.sessionId}:${id.attemptId}:${id.imageId}:${id.photoContentVersion}:$geometryVersion:mask:${maskSha.take(16)}:$maskVersion:${"%.6f".format(java.util.Locale.US, pStar.x)}:${"%.6f".format(java.util.Locale.US, pStar.y)}"

    private fun RecognitionContourRenderReceipt.withVerifiedGlEvidence(
        fishPathHash: String,
        presentedAtUptimeMs: Long,
    ) = copy(
        fishPathHash = fishPathHash,
        renderer = "STAGE045_GLES_RENDERER",
        drawCallId = "${identity.attemptId}:${stage.name}:$drawPassSequence:test-contour",
        frameId = drawPassSequence,
        renderThreadName = "Stage045EnergyGlThread",
        drawStartedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 2L,
        drawCompletedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 1L,
        presentedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L),
        surfaceWidthPx = 1080,
        surfaceHeightPx = 2400,
        glVendor = "test-vendor",
        glRenderer = "test-renderer",
        glVersion = "OpenGL ES 3.2 test",
        gpuSubmitted = true,
        drawCallCount = 5,
    )

    private fun RecognitionFishGoldRenderReceipt.withVerifiedGlEvidence(
        fishPathHash: String,
        presentedAtUptimeMs: Long,
    ) = copy(
        fishPathHash = fishPathHash,
        renderer = "STAGE045_GLES_RENDERER",
        drawCallId = "${identity.attemptId}:${stage.name}:$drawPassSequence:test-gold",
        frameId = drawPassSequence,
        renderThreadName = "Stage045EnergyGlThread",
        drawStartedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 2L,
        drawCompletedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 1L,
        presentedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L),
        surfaceWidthPx = 1080,
        surfaceHeightPx = 2400,
        glVendor = "test-vendor",
        glRenderer = "test-renderer",
        glVersion = "OpenGL ES 3.2 test",
        gpuSubmitted = true,
        drawCallCount = 5,
    )

    private fun buildFishPathSnapshot(
        id: RecognitionSceneIdentity,
        geometryVersion: Long,
        maskSha: String,
        maskVersion: Long,
        pStar: WaterLightPathPoint,
    ): RecognitionFishPathSnapshot {
        val orb = WaterLightPathPoint(540f, 1650f)
        val perim = WaterLightPathPoint(540f, 1200f)
        val branch = WaterLightPathPoint(420f, 1000f)
        val pStarViewport = WaterLightPathPoint(486f, 792f)
        val orbRelease = WaterLightPathGeometryFactory.between(orb, perim, seed = 1)!!
        val perimeterBranch = WaterLightPathGeometryFactory.between(perim, branch, seed = 2)!!
        val fishPath = WaterLightPathGeometryFactory.between(branch, pStarViewport, seed = 3)!!
        val ret1 = WaterLightPathGeometryFactory.between(pStarViewport, branch, seed = 4)!!
        val ret2 = WaterLightPathGeometryFactory.between(branch, perim, seed = 5)!!
        val ret3 = WaterLightPathGeometryFactory.between(perim, orb, seed = 6)!!
        val fId = pathId(id, geometryVersion, maskSha, maskVersion, pStar)
        val base = RecognitionFishPathSnapshot(
            sessionId = id.sessionId,
            attemptId = id.attemptId,
            imageId = id.imageId,
            photoSha256 = id.photoSha256!!,
            photoContentVersion = id.photoContentVersion,
            maskSha256 = maskSha,
            maskVersion = maskVersion,
            geometryVersion = geometryVersion,
            pStarNormalizedSource = pStar,
            fishPathId = fId,
            fishPathGeometry = fishPath,
            perimeterBranch = perimeterBranch,
            orbReleasePath = orbRelease,
            returnPathId = fId,
            returnPathSegments = listOf(ret1, ret2, ret3),
            sourceCoordinateSpace = fishPath.coordinateSpace,
            creationTimestampMonotonicMs = 450L,
            creationEventSequence = 1L,
            pStarViewport = pStarViewport,
            photoIdentity = id.photoIdentity,
        )
        return base.copy(snapshotSha256 = base.calculateContentSha256())
    }
}
