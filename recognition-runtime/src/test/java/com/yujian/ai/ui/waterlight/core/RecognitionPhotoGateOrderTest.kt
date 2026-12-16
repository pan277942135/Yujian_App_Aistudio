package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionPhotoGateOrderTest {
    @Test fun G01_geometryMeasuredBeforeFrameIsCachedThenAcceptedInParentOrderAndUnlocksOrbWake() {
        val harness = GateHarness()
        val emitted = mutableListOf<RecognitionGateProducerEvent>()
        val controller = controller(harness)
        controller.setGateProducerObserver { event ->
            emitted += event
            harness.accept(event)
        }

        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        controller.onPhotoTransformAvailable(
            ready = true,
            currentIdentity = IDENTITY,
            geometryVersion = GEOMETRY_VERSION,
            measuredAtUptimeMs = 50L,
            submittedAtUptimeMs = 90L,
            viewportIdentity = VIEWPORT,
            sourceEventId = "geometry-measured-before-frame",
        )
        assertTrue(emitted.isEmpty())
        assertFalse(harness.tracker.snapshot(90L).gates.containsKey(RecognitionGateId.PROCESSING_GEOMETRY))
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, controller.currentSceneStage(90L))

        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 100L))
        assertTrue(controller.photoFirstFrameReceiptAccepted())
        assertEquals(listOf(RecognitionGateId.PHOTO_FIRST_FRAME), emitted.map { it.gateId })
        harness.arm(RecognitionGateId.PROCESSING_GEOMETRY, 100L)

        // The measurement predates the child Gate; the accepted receipt timestamp is the actual
        // post-parent submission time and remains within the child's original deadline.
        controller.onPhotoTransformAvailable(
            ready = true,
            currentIdentity = IDENTITY,
            geometryVersion = GEOMETRY_VERSION,
            measuredAtUptimeMs = 50L,
            submittedAtUptimeMs = 101L,
            viewportIdentity = VIEWPORT,
            sourceEventId = "geometry-measured-before-frame",
        )
        assertEquals(RecognitionGateRunStatus.SATISFIED,
            harness.tracker.snapshot(101L).gates.getValue(RecognitionGateId.PROCESSING_GEOMETRY).status)
        assertTrue(emitted.last().sourceEventId.contains("MEASURED_AT:50"))
        assertEquals(101L, emitted.last().monotonicTimestampMs)

        // A real layout measurement can be cached before ORB_WAKE. It is submitted only after the
        // Stage enters and the App arms ORB_ANCHOR.
        assertFalse(controller.onOrbAnchorAvailable(
            ready = true,
            currentIdentity = IDENTITY,
            geometryVersion = GEOMETRY_VERSION,
            centerX = 320f,
            centerY = 440f,
            radiusPx = 42f,
            viewportIdentity = VIEWPORT,
            measuredAtUptimeMs = 102L,
            submittedAtUptimeMs = 102L,
            sourceEventId = "anchor-measured-before-orb-wake",
        ))
        assertEquals(listOf(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateId.PROCESSING_GEOMETRY,
        ), emitted.map { it.gateId })

        assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(102L))
        assertEquals(RecognitionGateRunStatus.SATISFIED,
            harness.tracker.snapshot(102L).gates.getValue(RecognitionGateId.ORB_ANCHOR).status)
        assertEquals(RecognitionGateId.ORB_ANCHOR, emitted.last().gateId)
        assertEquals(VIEWPORT, emitted.last().viewportIdentity)
        assertEquals(RecognitionSceneStage.ORB_RELEASE, controller.currentSceneStage(103L))
    }

    @Test fun G14_rejectedAnchorReceiptDoesNotSetReadyOrAdvanceOrbWake() {
        val harness = GateHarness(rejectGate = RecognitionGateId.ORB_ANCHOR)
        val controller = controller(harness)
        controller.setGateProducerObserver(harness::accept)
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        controller.onPhotoTransformAvailable(
            true, IDENTITY, GEOMETRY_VERSION, 50L, 90L, VIEWPORT, "geometry-before-frame",
        )
        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 100L))
        harness.arm(RecognitionGateId.PROCESSING_GEOMETRY, 100L)
        controller.onPhotoTransformAvailable(
            true, IDENTITY, GEOMETRY_VERSION, 50L, 101L, VIEWPORT, "geometry-before-frame",
        )
        controller.onOrbAnchorAvailable(
            true, IDENTITY, GEOMETRY_VERSION, 320f, 440f, 42f, VIEWPORT, 102L, 102L, "anchor-1",
        )

        assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(102L))
        assertEquals(RecognitionGateRunStatus.WAITING,
            harness.tracker.snapshot(102L).gates.getValue(RecognitionGateId.ORB_ANCHOR).status)
        assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(103L))
        assertTrue((controller.gateSnapshot(103L)["unmetConditions"] as List<*>).contains("orbAnchorReady"))
    }

    private fun controller(harness: GateHarness): RecognitionSceneAnimationController {
        val controller = RecognitionSceneAnimationController(
            mapOf(RecognitionSceneStage.PHOTO_STABLE to 0L, RecognitionSceneStage.ORB_WAKE to 0L),
        )
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        controller.setStageAdvanceAuthorizer { stage, _ ->
            val required = RecognitionSceneGateRequirements.forStage(
                stage,
                RecognitionRevealDecisionState.WAITING_BOTH,
            ).orEmpty()
            harness.tracker.authorizeAdvance(required)
        }
        controller.setStageEventObserver { event ->
            if (event.action == RecognitionSceneStageEventAction.ENTERED &&
                event.stage == RecognitionSceneStage.ORB_WAKE
            ) {
                harness.arm(RecognitionGateId.ORB_ANCHOR, harness.orbWakeGateStartUptimeMs)
            }
        }
        return controller
    }

    private class GateHarness(private val rejectGate: RecognitionGateId? = null) {
        val tracker = RecognitionGateDeadlineTracker(IDENTITY.attemptId)
        val orbWakeGateStartUptimeMs = 102L
        private var sequence = 0L

        fun arm(gateId: RecognitionGateId, nowMs: Long) {
            val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
            val identity = gateIdentity(gateId)
            val run = tracker.armOnce(
                gateId = gateId,
                nowUptimeMs = nowMs,
                identity = identity,
                startEvent = RecognitionGateEvent(spec.startEvent, ++sequence, identity),
            )
            check(run?.status == RecognitionGateRunStatus.WAITING) { "$gateId ARM returned ${run?.status}" }
        }

        fun accept(event: RecognitionGateProducerEvent): Boolean {
            if (event.gateId == rejectGate) return false
            val receipt = RecognitionGateReceipt(
                receiptId = "test:${event.gateId}:${++sequence}",
                receiptType = "PRODUCTION_SUCCESS",
                gateId = event.gateId,
                producerId = event.producerId,
                producerVersion = event.producerVersion,
                recognitionSessionId = event.recognitionSessionId,
                attemptId = event.attemptId,
                photoId = event.photoId,
                photoIdentityHash = event.photoIdentityHash,
                sourceEventId = event.sourceEventId,
                eventSequence = sequence,
                stageId = event.stageId,
                kfId = event.kfId,
                geometryVersion = event.geometryVersion,
                contentHash = event.contentHash,
                monotonicTimestampMs = event.monotonicTimestampMs,
                resultStatus = event.resultStatus,
                viewportIdentity = event.viewportIdentity,
            )
            return tracker.acceptReceipt(receipt, event.monotonicTimestampMs)
        }

        private fun gateIdentity(gateId: RecognitionGateId) = RecognitionGateIdentity(
            attemptId = IDENTITY.attemptId,
            photoIdentityHash = IDENTITY.photoSha256,
            recognitionSessionId = IDENTITY.sessionId,
            photoId = IDENTITY.imageId,
            geometryVersion = GEOMETRY_VERSION.takeIf {
                gateId == RecognitionGateId.PROCESSING_GEOMETRY || gateId == RecognitionGateId.ORB_ANCHOR
            },
            viewportIdentity = VIEWPORT.takeIf {
                gateId == RecognitionGateId.PROCESSING_GEOMETRY || gateId == RecognitionGateId.ORB_ANCHOR
            },
        )
    }

    private companion object {
        const val GEOMETRY_VERSION = 17L
        const val VIEWPORT = "viewport-320x640@0,0"
        const val PHOTO_SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val IDENTITY = RecognitionSceneIdentity("session-1", "attempt-1", "photo-1", PHOTO_SHA, 1L)
    }

    @Test fun controllerAndAppUseTheSamePhotoAndOrbGateRequirements() {
        assertEquals(
            setOf(RecognitionGateId.PHOTO_FIRST_FRAME, RecognitionGateId.PROCESSING_GEOMETRY),
            RecognitionSceneGateRequirements.forStage(
                RecognitionSceneStage.PHOTO_STABLE,
                RecognitionRevealDecisionState.WAITING_BOTH,
            ),
        )
        assertEquals(
            setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR),
            RecognitionSceneGateRequirements.forStage(
                RecognitionSceneStage.ORB_WAKE,
                RecognitionRevealDecisionState.WAITING_BOTH,
            ),
        )
        assertEquals(
            setOf(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE),
            RecognitionSceneGateRequirements.forStage(
                RecognitionSceneStage.SPECIES_NAME_REVEAL,
                RecognitionRevealDecisionState.FISH_FOCUS_READY,
            ),
        )
        assertEquals(
            setOf(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE, RecognitionGateId.NATIVE_NAME_PRESENTATION),
            RecognitionSceneGateRequirements.forStage(
                RecognitionSceneStage.SPECIES_NAME_REVEAL,
                RecognitionRevealDecisionState.FISH_FOCUS_READY,
                nativeNameFallbackRequired = true,
            ),
        )
    }

    @Test fun G02_processingGeometryIsNotCreatedBeforeItsParentIsArmed() {
        val tracker = RecognitionGateDeadlineTracker(IDENTITY.attemptId)
        assertEquals(RecognitionGateArmDisposition.PARENT_PENDING,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY))
        assertFalse(tracker.snapshot(0L).gates.containsKey(RecognitionGateId.PROCESSING_GEOMETRY))
    }

    @Test fun G03_processingGeometryRemainsDeferredWhileFirstFrameParentWaits() {
        val harness = GateHarness()
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        assertEquals(RecognitionGateArmDisposition.PARENT_PENDING,
            harness.tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY))
        assertEquals(RecognitionGateParentState.PARENT_WAITING,
            harness.tracker.parentStatesSnapshot(RecognitionGateId.PROCESSING_GEOMETRY)
                .getValue(RecognitionGateId.PHOTO_FIRST_FRAME))
        assertFalse(harness.tracker.snapshot(10L).gates.containsKey(RecognitionGateId.PROCESSING_GEOMETRY))
    }

    @Test fun G04_realFirstFrameCommitProducesAnAcceptedParentReceipt() {
        val harness = GateHarness()
        val controller = controller(harness)
        controller.setGateProducerObserver(harness::accept)
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 100L))
        assertTrue(controller.photoFirstFrameReceiptAccepted())
        assertTrue(harness.tracker.isSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME))
    }

    @Test fun G05_processingGeometryCanArmOnlyAfterFirstFrameReceiptAcceptance() {
        val harness = GateHarness()
        val controller = controller(harness)
        controller.setGateProducerObserver(harness::accept)
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        assertEquals(RecognitionGateArmDisposition.PARENT_PENDING,
            harness.tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY))
        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 100L))
        harness.arm(RecognitionGateId.PROCESSING_GEOMETRY, 101L)
        assertEquals(RecognitionGateRunStatus.WAITING,
            harness.tracker.snapshot(101L).gates.getValue(RecognitionGateId.PROCESSING_GEOMETRY).status)
    }

    @Test fun G06_cachedGeometryUsesPostArmReceiptTimeAndPreservesMeasurementTime() {
        val harness = GateHarness()
        val controller = controller(harness)
        val emitted = mutableListOf<RecognitionGateProducerEvent>()
        controller.setGateProducerObserver { emitted += it; harness.accept(it) }
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION, 50L, 90L, VIEWPORT, "early-geometry")
        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 100L))
        harness.arm(RecognitionGateId.PROCESSING_GEOMETRY, 100L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION, 50L, 101L, VIEWPORT, "early-geometry")
        assertEquals(101L, emitted.last().monotonicTimestampMs)
        assertTrue(emitted.last().sourceEventId.contains("MEASURED_AT:50"))
        assertTrue(harness.tracker.isSatisfied(RecognitionGateId.PROCESSING_GEOMETRY))
    }

    @Test fun G07_stalePhotoIdentityTransformCannotEmitGeometryReceipt() {
        val controller = RecognitionSceneAnimationController()
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        var emitted = 0
        controller.setGateProducerObserver { emitted++; true }
        controller.onPhotoTransformAvailable(true, IDENTITY.copy(attemptId = "old-attempt"), 17L, 10L, 11L, VIEWPORT)
        assertEquals(0, emitted)
    }

    @Test fun G08_geometryVersionMismatchCannotSatisfyThePinnedChildGate() {
        val harness = GateHarness()
        val controller = controller(harness)
        controller.setGateProducerObserver(harness::accept)
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 100L))
        harness.arm(RecognitionGateId.PROCESSING_GEOMETRY, 100L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION + 1L, 101L, 102L, VIEWPORT)
        assertFalse(harness.tracker.isSatisfied(RecognitionGateId.PROCESSING_GEOMETRY))
        assertEquals("GATE_IDENTITY_MISMATCH", harness.tracker.snapshot(102L).firstFailure?.failureCode)
    }

    @Test fun G09_duplicateFirstFrameCallbackDoesNotCreateAnotherReceipt() {
        val harness = GateHarness()
        val controller = controller(harness)
        val emitted = mutableListOf<RecognitionGateProducerEvent>()
        controller.setGateProducerObserver { emitted += it; harness.accept(it) }
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 100L))
        assertFalse(controller.markPhotoFirstFrameCommitted(IDENTITY, 101L))
        assertEquals(1, emitted.count { it.gateId == RecognitionGateId.PHOTO_FIRST_FRAME })
    }

    @Test fun G10_missingGeometryKeepsPhotoStableFromExiting() {
        val controller = RecognitionSceneAnimationController(mapOf(RecognitionSceneStage.PHOTO_STABLE to 0L))
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        assertTrue(controller.markPhotoFirstFrameCommitted(IDENTITY, 1L))
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, controller.currentSceneStage(10_000L))
        assertTrue((controller.gateSnapshot(10_000L)["unmetConditions"] as List<*>).contains("photoTransformReady"))
    }

    @Test fun G11_geometryReceiptMissingBlocksPhotoStableEvenWhenLocalGeometryExists() {
        val controller = RecognitionSceneAnimationController(mapOf(RecognitionSceneStage.PHOTO_STABLE to 0L))
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        controller.setStageAdvanceAuthorizer { _, _ -> false }
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION)
        controller.markPhotoFirstFrameCommitted(IDENTITY, 1L)
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, controller.currentSceneStage(10_000L))
    }

    @Test fun G12_orbAnchorArmsOnOrbWakeEntryAfterGeometryIsAccepted() {
        val harness = GateHarness()
        val controller = controller(harness)
        controller.setGateProducerObserver(harness::accept)
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION, 50L, 90L, VIEWPORT)
        controller.markPhotoFirstFrameCommitted(IDENTITY, 100L)
        harness.arm(RecognitionGateId.PROCESSING_GEOMETRY, 100L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION, 50L, 101L, VIEWPORT)
        controller.onOrbAnchorAvailable(true, IDENTITY, GEOMETRY_VERSION, 320f, 440f, 42f, VIEWPORT, 102L, 102L)
        assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(102L))
        assertEquals(RecognitionGateRunStatus.SATISFIED,
            harness.tracker.snapshot(102L).gates.getValue(RecognitionGateId.ORB_ANCHOR).status)
    }

    @Test fun G13_invalidOrbCenterOrRadiusCannotCreateAnchorReceipt() {
        val controller = RecognitionSceneAnimationController()
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        controller.setGateProducerObserver { true }
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION, 10L, 11L, VIEWPORT)
        assertFalse(controller.onOrbAnchorAvailable(
            true, IDENTITY, GEOMETRY_VERSION, Float.NaN, 440f, 42f, VIEWPORT, 12L, 13L,
        ))
        assertFalse(controller.onOrbAnchorAvailable(
            true, IDENTITY, GEOMETRY_VERSION, 320f, 440f, 0f, VIEWPORT, 12L, 13L,
        ))
    }

    @Test fun G15_acceptedAnchorReceiptAllowsOrbWakeToExit() {
        val harness = GateHarness()
        val controller = controller(harness)
        controller.setGateProducerObserver(harness::accept)
        harness.arm(RecognitionGateId.PHOTO_FIRST_FRAME, 10L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION, 50L, 90L, VIEWPORT)
        controller.markPhotoFirstFrameCommitted(IDENTITY, 100L)
        harness.arm(RecognitionGateId.PROCESSING_GEOMETRY, 100L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION, 50L, 101L, VIEWPORT)
        controller.onOrbAnchorAvailable(true, IDENTITY, GEOMETRY_VERSION, 320f, 440f, 42f, VIEWPORT, 102L, 102L)
        controller.currentSceneStage(102L)
        assertEquals(RecognitionSceneStage.ORB_RELEASE, controller.currentSceneStage(103L))
    }

    @Test fun G16_missingParentDefersChildWithoutCreatingPoisonedBlockedRun() {
        val tracker = RecognitionGateDeadlineTracker(IDENTITY.attemptId)
        assertEquals(RecognitionGateArmDisposition.PARENT_PENDING,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY))
        assertFalse(tracker.snapshot(1L).gates.containsKey(RecognitionGateId.PROCESSING_GEOMETRY))
    }

    @Test fun G17_failedFirstFrameParentBlocksProcessingGeometry() {
        val tracker = RecognitionGateDeadlineTracker(IDENTITY.attemptId)
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0L)
        assertTrue(tracker.markFailed(
            RecognitionGateId.PHOTO_FIRST_FRAME, "FRAME_FAILED",
            RecognitionGateEvent("FRAME_FAILED", 2L, RecognitionGateIdentity(IDENTITY.attemptId)), 1L,
        ))
        assertEquals(RecognitionGateArmDisposition.UPSTREAM_FAILED,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY))
    }

    @Test fun G18_oldAttemptPhotoCallbackCannotUnlockCurrentScene() {
        val controller = RecognitionSceneAnimationController()
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        var emitted = 0
        controller.setGateProducerObserver { emitted++; true }
        assertFalse(controller.markPhotoFirstFrameCommitted(IDENTITY.copy(attemptId = "stale"), 1L))
        controller.onPhotoTransformAvailable(true, IDENTITY.copy(attemptId = "stale"), GEOMETRY_VERSION)
        assertEquals(0, emitted)
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, controller.currentStage)
    }

    @Test fun G19_blockedGateRunIsNeverClassifiedAsAnActiveArm() {
        val tracker = RecognitionGateDeadlineTracker(IDENTITY.attemptId)
        val blocked = requireNotNull(tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, 1L))
        assertEquals(RecognitionGateRunStatus.BLOCKED, blocked.status)
        assertFalse(blocked.status.isActiveForGateArm())
    }

    @Test fun G20_viewportIdentityChangeInvalidatesPreviouslyPinnedGeometry() {
        val tracker = pinnedGeometryTracker()
        val event = RecognitionGateEvent(
            "PROCESSING_GEOMETRY_READY",
            5L,
            RecognitionGateIdentity(
                IDENTITY.attemptId, "photo-sha", geometryVersion = GEOMETRY_VERSION,
                recognitionSessionId = IDENTITY.sessionId, photoId = IDENTITY.imageId, viewportIdentity = "other-viewport",
            ),
        )
        assertFalse(tracker.markSatisfied(RecognitionGateId.PROCESSING_GEOMETRY, event, 12L))
        assertEquals("GATE_IDENTITY_MISMATCH", tracker.snapshot(12L).firstFailure?.failureCode)
    }

    @Test fun G21_earlyAnchorFailureRemainsPendingWhilePhotoStableDoesNotRequireIt() {
        assertFalse(RecognitionSceneGateRequirements.failureAffectsStage(
            RecognitionGateId.ORB_ANCHOR,
            RecognitionSceneStage.PHOTO_STABLE,
            RecognitionRevealDecisionState.WAITING_BOTH,
        ))
    }

    @Test fun G22_stageChangeMakesThePreviouslyPendingAnchorFailureAffectOrbWake() {
        assertTrue(RecognitionSceneGateRequirements.failureAffectsStage(
            RecognitionGateId.ORB_ANCHOR,
            RecognitionSceneStage.ORB_WAKE,
            RecognitionRevealDecisionState.WAITING_BOTH,
        ))
    }

    @Test fun G23_unselectedOptionalOrbOnlyFailureDoesNotBlockFishFocusBranch() {
        assertFalse(RecognitionSceneGateRequirements.failureAffectsStage(
            RecognitionGateId.ORB_ONLY_RETURN_PATH,
            RecognitionSceneStage.PATH_TO_FISH,
            RecognitionRevealDecisionState.FISH_FOCUS_READY,
        ))
    }

    @Test fun G24_blockedStageReportsTheSpecificGateWaitReason() {
        val controller = RecognitionSceneAnimationController(mapOf(RecognitionSceneStage.PHOTO_STABLE to 0L))
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION)
        controller.markPhotoFirstFrameCommitted(IDENTITY, 1L)
        val events = mutableListOf<RecognitionSceneStageEvent>()
        controller.setStageEventObserver(events::add)
        controller.setStageAdvanceAuthorizer { _, _ -> false }
        controller.setStageAdvanceBlockReasonProvider { _, _ ->
            "WAITING_FOR_GATES:PROCESSING_GEOMETRY=NOT_ARMED"
        }
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, controller.currentSceneStage(10_000L))
        assertEquals(
            "WAITING_FOR_GATES:PROCESSING_GEOMETRY=NOT_ARMED",
            events.last { it.action == RecognitionSceneStageEventAction.BLOCKED }.waitingReason,
        )
    }

    @Test fun G25_gateDenialCannotEmitPhotoStableExited() {
        val controller = RecognitionSceneAnimationController(mapOf(RecognitionSceneStage.PHOTO_STABLE to 0L))
        controller.beginNewSession(IDENTITY, debugBuild = false, nowMs = 0L)
        controller.onPhotoTransformAvailable(true, IDENTITY, GEOMETRY_VERSION)
        controller.markPhotoFirstFrameCommitted(IDENTITY, 1L)
        val events = mutableListOf<RecognitionSceneStageEvent>()
        controller.setStageEventObserver(events::add)
        controller.setStageAdvanceAuthorizer { _, _ -> false }
        controller.currentSceneStage(10_000L)
        assertFalse(events.any {
            it.stage == RecognitionSceneStage.PHOTO_STABLE && it.action == RecognitionSceneStageEventAction.EXITED
        })
    }

    @Test fun G26_gateDeadlineExpiresAndPreventsDownstreamAuthorization() {
        val tracker = RecognitionGateDeadlineTracker(IDENTITY.attemptId)
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0L)
        assertEquals(listOf(RecognitionGateId.PHOTO_FIRST_FRAME), tracker.evaluateTimeouts(3_000L))
        assertEquals(RecognitionGateRunStatus.EXPIRED,
            tracker.snapshot(3_000L).gates.getValue(RecognitionGateId.PHOTO_FIRST_FRAME).status)
        assertEquals(RecognitionGateArmDisposition.UPSTREAM_FAILED,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY))
        assertFalse(tracker.authorizeAdvance(setOf(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateId.PROCESSING_GEOMETRY,
        )))
    }

    private fun pinnedGeometryTracker(): RecognitionGateDeadlineTracker {
        val tracker = RecognitionGateDeadlineTracker(IDENTITY.attemptId)
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0L)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateEvent("PHOTO_FRAME_COMMITTED", 2L, RecognitionGateIdentity(IDENTITY.attemptId)),
            1L,
        ))
        val initial = RecognitionGateIdentity(
            IDENTITY.attemptId,
            "photo-sha",
            geometryVersion = GEOMETRY_VERSION,
            recognitionSessionId = IDENTITY.sessionId,
            photoId = IDENTITY.imageId,
            viewportIdentity = VIEWPORT,
        )
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.PROCESSING_GEOMETRY)
        tracker.armOnce(
            RecognitionGateId.PROCESSING_GEOMETRY,
            10L,
            initial,
            RecognitionGateEvent(spec.startEvent, 3L, initial),
        )
        assertTrue(tracker.markRetrying(
            RecognitionGateId.PROCESSING_GEOMETRY,
            RecognitionGateRetryReason.TEMPORARY_GEOMETRY_UNAVAILABLE,
            RecognitionGateEvent("${spec.startEvent}:RETRY", 4L, initial),
            11L,
        ))
        return tracker
    }
}
