package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotNull
import org.junit.Test

class RecognitionGateDeadlineTrackerTest {
    @Test fun armIsOnceAndRetryKeepsOriginalDeadlineAndRetryCount() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val original = requireNotNull(tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 1_000))
        assertEquals(4_000L, original.deadlineUptimeMs)
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 2_000)
        assertEquals(4_000L, tracker.nextDeadlineUptimeMs())
        assertTrue(tracker.markRetrying(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateRetryReason.TRANSIENT_RENDER_NOT_PRESENTED,
            event(2, "PHOTO_STABLE_FIRST_FRAME_REQUEST:RETRY"), 2_500,
        ))
        assertEquals(4_000L, tracker.nextDeadlineUptimeMs())
        assertEquals(1, tracker.snapshot(2_500).gates.getValue(RecognitionGateId.PHOTO_FIRST_FRAME).retriesUsed)
        assertTrue(tracker.markRetrying(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateRetryReason.TEMPORARY_GEOMETRY_UNAVAILABLE,
            event(3, "PHOTO_STABLE_FIRST_FRAME_REQUEST:RETRY"), 3_000,
        ))
        assertFalse(tracker.markRetrying(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateRetryReason.TRANSIENT_RENDER_NOT_PRESENTED,
            event(4, "PHOTO_STABLE_FIRST_FRAME_REQUEST:RETRY"), 3_500,
        ))
        assertEquals(4_000L, tracker.snapshot(3_500).gates.getValue(RecognitionGateId.PHOTO_FIRST_FRAME).deadlineUptimeMs)
        assertEquals("GATE_RETRY_EXHAUSTED", tracker.snapshot(3_500).firstFailure?.failureCategory)
    }

    @Test fun parallelGatesAccumulateTheUnionOfBlockedIntervalsOnlyOnce() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0)
        tracker.snapshot(1_000)
        tracker.armOnce(RecognitionGateId.RESULT_HOST_GEOMETRY, 1_000)
        assertEquals(2_000L, tracker.snapshot(2_000).blockedWaitTotalMs)
        assertTrue(tracker.markSatisfied(RecognitionGateId.RESULT_HOST_GEOMETRY, event(3, "RESULT_HOST_GEOMETRY_READY"), 2_000))
        assertEquals(2_500L, tracker.snapshot(2_500).blockedWaitTotalMs)
    }

    @Test fun modelWaitAndPixelCopyAreExcludedFromBusinessWaitBudget() {
        val modelWait = RecognitionGateDeadlineTracker("a1")
        modelWait.setRuntimeContext(0, modelRunning = true)
        modelWait.armOnce(RecognitionGateId.RESULT_HOST_GEOMETRY, 0)
        assertEquals(0L, modelWait.snapshot(2_000).blockedWaitTotalMs)
        modelWait.setRuntimeContext(2_000, modelRunning = false)
        assertEquals(500L, modelWait.snapshot(2_500).blockedWaitTotalMs)

        val evidence = RecognitionGateDeadlineTracker("a1")
        evidence.armOnce(RecognitionGateId.PIXELCOPY_CAPTURE, 0)
        assertEquals(0L, evidence.snapshot(1_000).blockedWaitTotalMs)
        assertTrue(evidence.markFailed(
            RecognitionGateId.PIXELCOPY_CAPTURE,
            "PIXELCOPY_ERROR",
            event(2, "PIXELCOPY_ERROR"),
            1_001,
        ))
        assertNull(evidence.snapshot(1_001).firstFailure)
        assertTrue(evidence.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 1_002) != null)
    }

    @Test fun retryMustUseSameGateInstanceAndExactRetryEvent() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0)
        assertFalse(tracker.markRetrying(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateRetryReason.TRANSIENT_RENDER_NOT_PRESENTED,
            event(2, "UNRELATED_RETRY"),
            100,
        ))
        val failed = tracker.snapshot(100)
        assertEquals("GATE_EVENT_ORDER_INVALID", failed.firstFailure?.failureCategory)
        assertEquals(0, failed.gates.getValue(RecognitionGateId.PHOTO_FIRST_FRAME).retriesUsed)
    }

    @Test fun onlyNewAttemptResetsBudgetAndTimeoutCreatesFirstFailureAndBlocksChildren() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0)
        assertEquals(listOf(RecognitionGateId.PHOTO_FIRST_FRAME), tracker.evaluateTimeouts(3_000))
        assertEquals("NON_MODEL_GATE_TIMEOUT", tracker.snapshot(3_000).firstFailure?.failureCategory)
        val child = requireNotNull(tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, 3_001))
        assertEquals(RecognitionGateRunStatus.BLOCKED, child.status)
        assertEquals("BLOCKED_BY_UPSTREAM_FAILURE", child.failureCode)
        assertFalse(tracker.resetForNewAttempt("a1", 3_100))
        assertTrue(tracker.resetForNewAttempt("a2", 3_100))
        assertNull(tracker.snapshot(3_100).firstFailure)
        assertEquals(0L, tracker.snapshot(3_100).blockedWaitTotalMs)
    }

    @Test fun staleAttemptAndOutOfOrderReceiptsFailClosedAndPreserveFirstFailure() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.RESULT_HOST_GEOMETRY, 0, RecognitionGateIdentity("a1", "photo-hash"))
        assertFalse(tracker.markSatisfied(
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            RecognitionGateEvent("RESULT_HOST_GEOMETRY_READY", 2, RecognitionGateIdentity("old-attempt", "photo-hash")),
            100,
        ))
        val first = tracker.snapshot(100).firstFailure
        assertEquals("GATE_IDENTITY_MISMATCH", first?.failureCategory)
        val revealSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.REVEAL_DECISION)
        tracker.armOnce(
            RecognitionGateId.REVEAL_DECISION,
            101,
            startEvent = event(3, revealSpec.startEvent),
        )
        tracker.markFailed(RecognitionGateId.REVEAL_DECISION, "later-error", event(4, "failure"), 102)
        assertEquals(first, tracker.snapshot(101).firstFailure)
        assertEquals(2, tracker.failureRecordsSnapshot().size)
    }

    @Test fun missingParentFailsClosedWithExplicitNotArmedState() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val child = requireNotNull(tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, 10))
        assertEquals(RecognitionGateRunStatus.BLOCKED, child.status)
        assertEquals(
            RecognitionGateParentState.PARENT_NOT_ARMED,
            child.parentStates[RecognitionGateId.PHOTO_FIRST_FRAME],
        )
        assertEquals("GATE_PARENT_NOT_SATISFIED", child.failureCode)
        assertEquals(RecognitionGateId.PROCESSING_GEOMETRY, tracker.snapshot(10).firstFailure?.gateId)
    }

    @Test fun armDispositionDefersWithoutCreatingBlockedChildAndTracksParentLifecycle() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        assertEquals(
            RecognitionGateArmDisposition.PARENT_PENDING,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY),
        )
        assertEquals(
            RecognitionGateParentState.PARENT_NOT_ARMED,
            tracker.parentStatesSnapshot(RecognitionGateId.PROCESSING_GEOMETRY)
                .getValue(RecognitionGateId.PHOTO_FIRST_FRAME),
        )
        assertFalse(tracker.snapshot(0).gates.containsKey(RecognitionGateId.PROCESSING_GEOMETRY))

        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 1)
        assertEquals(
            RecognitionGateArmDisposition.PARENT_PENDING,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY),
        )
        assertEquals(
            RecognitionGateParentState.PARENT_WAITING,
            tracker.parentStatesSnapshot(RecognitionGateId.PROCESSING_GEOMETRY)
                .getValue(RecognitionGateId.PHOTO_FIRST_FRAME),
        )
        assertTrue(tracker.markSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME, event(2, "PHOTO_FRAME_COMMITTED"), 2))
        assertEquals(
            RecognitionGateArmDisposition.READY,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY),
        )
        assertEquals(
            emptyMap<RecognitionGateId, RecognitionGateParentState>(),
            tracker.parentStatesSnapshot(RecognitionGateId.PHOTO_FIRST_FRAME),
        )
    }

    @Test fun orbOnlyRouteCanArmAndAcceptAfterLateRevealDecisionSatisfiesParent() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val revealSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.REVEAL_DECISION)
        val orbPathSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.ORB_ONLY_RETURN_PATH)

        assertEquals(
            RecognitionGateArmDisposition.PARENT_PENDING,
            tracker.armDisposition(RecognitionGateId.ORB_ONLY_RETURN_PATH),
        )
        assertFalse(tracker.snapshot(0).gates.containsKey(RecognitionGateId.ORB_ONLY_RETURN_PATH))

        tracker.armOnce(
            RecognitionGateId.REVEAL_DECISION,
            1,
            startEvent = event(2, revealSpec.startEvent),
        )
        assertTrue(
            tracker.markSatisfied(
                RecognitionGateId.REVEAL_DECISION,
                event(3, "REVEAL_BRANCH_DECIDED"),
                2,
            ),
        )

        assertEquals(
            RecognitionGateArmDisposition.READY,
            tracker.armDisposition(RecognitionGateId.ORB_ONLY_RETURN_PATH),
        )
        assertNotNull(tracker.armOnce(
            RecognitionGateId.ORB_ONLY_RETURN_PATH,
            3,
            startEvent = event(4, orbPathSpec.startEvent),
        ))
        assertTrue(
            tracker.markSatisfied(
                RecognitionGateId.ORB_ONLY_RETURN_PATH,
                event(5, "ORB_ONLY_RETURN_PATH_READY"),
                4,
            ),
        )
        assertEquals(
            RecognitionGateRunStatus.SATISFIED,
            tracker.snapshot(4).gates.getValue(RecognitionGateId.ORB_ONLY_RETURN_PATH).status,
        )
    }

    @Test fun failedParentDispositionIsTerminalWithoutCreatingChildRun() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0)
        assertTrue(tracker.markFailed(RecognitionGateId.PHOTO_FIRST_FRAME, "FRAME_FAILED", event(2, "failed"), 1))
        assertEquals(
            RecognitionGateArmDisposition.UPSTREAM_FAILED,
            tracker.armDisposition(RecognitionGateId.PROCESSING_GEOMETRY),
        )
        assertFalse(tracker.snapshot(1).gates.containsKey(RecognitionGateId.PROCESSING_GEOMETRY))
    }

    @Test fun waitingRetryingFailedExpiredAndCancelledParentsNeverAuthorizeChildren() {
        fun childWithParent(parentState: String): RecognitionGateRunSnapshot {
            val tracker = RecognitionGateDeadlineTracker("a1")
            tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0)
            when (parentState) {
                "WAITING" -> Unit
                "RETRYING" -> assertTrue(tracker.markRetrying(
                    RecognitionGateId.PHOTO_FIRST_FRAME,
                    RecognitionGateRetryReason.TRANSIENT_RENDER_NOT_PRESENTED,
                    event(2, "PHOTO_STABLE_FIRST_FRAME_REQUEST:RETRY"), 10,
                ))
                "FAILED" -> assertTrue(tracker.markFailed(
                    RecognitionGateId.PHOTO_FIRST_FRAME, "PHOTO_FAIL", event(2, "failure"), 10,
                ))
                "EXPIRED" -> tracker.evaluateTimeouts(3_000)
                "CANCELLED" -> assertTrue(tracker.markCancelled(RecognitionGateId.PHOTO_FIRST_FRAME, 10))
            }
            return requireNotNull(tracker.armOnce(
                RecognitionGateId.PROCESSING_GEOMETRY,
                3_001,
                startEvent = event(3, "NORMALIZED_PHOTO_GEOMETRY_REQUEST"),
            ))
        }
        assertEquals(RecognitionGateParentState.PARENT_WAITING, childWithParent("WAITING").parentStates[RecognitionGateId.PHOTO_FIRST_FRAME])
        assertEquals(RecognitionGateParentState.PARENT_RETRYING, childWithParent("RETRYING").parentStates[RecognitionGateId.PHOTO_FIRST_FRAME])
        assertEquals(RecognitionGateParentState.PARENT_FAILED, childWithParent("FAILED").parentStates[RecognitionGateId.PHOTO_FIRST_FRAME])
        assertEquals(RecognitionGateParentState.PARENT_EXPIRED, childWithParent("EXPIRED").parentStates[RecognitionGateId.PHOTO_FIRST_FRAME])
        assertEquals(RecognitionGateParentState.PARENT_CANCELLED, childWithParent("CANCELLED").parentStates[RecognitionGateId.PHOTO_FIRST_FRAME])
        assertTrue(childWithParent("WAITING").status != RecognitionGateRunStatus.WAITING)
    }

    @Test fun satisfiedParentAuthorizesChildAndOptionalBranchUsesOneExplicitAlternative() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0)
        assertTrue(tracker.markSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME, event(2, "PHOTO_FRAME_COMMITTED"), 100))
        assertEquals(
            RecognitionGateRunStatus.WAITING,
            requireNotNull(tracker.armOnce(
                RecognitionGateId.PROCESSING_GEOMETRY, 101,
                startEvent = event(3, "NORMALIZED_PHOTO_GEOMETRY_REQUEST"),
            )).status,
        )

        val branch = RecognitionGateDeadlineTracker("a1")
        branch.armOnce(RecognitionGateId.REVEAL_DECISION, 0)
        assertTrue(branch.markSatisfied(
            RecognitionGateId.REVEAL_DECISION, event(2, "REVEAL_BRANCH_DECIDED"), 10,
        ))
        branch.armOnce(
            RecognitionGateId.ORB_ONLY_RETURN_PATH, 11,
            startEvent = event(3, "ORB_ONLY_BRANCH_CONFIRMED"),
        )
        assertTrue(branch.markSatisfied(
            RecognitionGateId.ORB_ONLY_RETURN_PATH, event(4, "ORB_ONLY_RETURN_PATH_READY"), 20,
        ))
        val returnRender = requireNotNull(branch.armOnce(
            RecognitionGateId.RETURN_RENDER, 21,
            startEvent = event(5, "KF14_ORB_RETURN_ENTERED"),
        ))
        assertEquals(RecognitionGateRunStatus.WAITING, returnRender.status)
        assertEquals(RecognitionGateParentState.PARENT_NOT_ARMED, returnRender.parentStates[RecognitionGateId.PATH_BOUND])
        assertEquals(RecognitionGateParentState.PARENT_SATISFIED, returnRender.parentStates[RecognitionGateId.ORB_ONLY_RETURN_PATH])
    }

    @Test fun failedOptionalRouteDoesNotBlockSatisfiedPathBindingAlternative() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.REVEAL_DECISION, 0)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.REVEAL_DECISION, event(2, "REVEAL_BRANCH_DECIDED"), 1,
        ))
        tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 2)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.MASK_CONTOUR_PSTAR, event(4, "MASK_CONTOUR_PSTAR_READY"), 3,
        ))
        tracker.armOnce(RecognitionGateId.PATH_BOUND, 4)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.PATH_BOUND, event(6, "FISHPATH_BOUND_BY_CONTROLLER_AND_STORE"), 5,
        ))
        tracker.armOnce(RecognitionGateId.ORB_ONLY_RETURN_PATH, 6)
        assertTrue(tracker.markFailed(
            RecognitionGateId.ORB_ONLY_RETURN_PATH,
            "OPTIONAL_ORB_PATH_UNAVAILABLE",
            event(8, "OPTIONAL_ORB_PATH_FAILURE"),
            7,
        ))

        val returnRender = requireNotNull(tracker.armOnce(
            RecognitionGateId.RETURN_RENDER, 8,
            startEvent = event(9, "KF14_ORB_RETURN_ENTERED"),
        ))
        assertEquals(RecognitionGateRunStatus.WAITING, returnRender.status)
        assertFalse(tracker.snapshot(8).firstFailure?.blockedDownstream.orEmpty().contains(RecognitionGateId.RETURN_RENDER))
    }

    @Test fun dependencyCycleAndUnknownGateAreRejected() {
        val source = RecognitionGateDeadlinePolicyV1.specs
        val cycle = source.toMutableMap()
        cycle[RecognitionGateId.PHOTO_FIRST_FRAME] = source.getValue(RecognitionGateId.PHOTO_FIRST_FRAME).copy(
            dependsOn = setOf(RecognitionGateId.PROCESSING_GEOMETRY),
        )
        val error = runCatching { RecognitionGateDeadlinePolicyV1.validateDependencyGraph(cycle) }.exceptionOrNull()
        assertNotNull(error)
        assertEquals(null, RecognitionGateDeadlinePolicyV1.specOrNull("UNKNOWN_GATE"))
    }

    @Test fun firstAcceptedReceiptPinsPreviouslyUnknownViewportAndGeometryIdentity() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val initial = RecognitionGateIdentity("a1", recognitionSessionId = "session-1", photoId = "photo-1")
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0, startEvent = event(1, "PHOTO_STABLE_FIRST_FRAME_REQUEST"))
        assertTrue(tracker.markSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME, event(2, "PHOTO_FRAME_COMMITTED"), 1))
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.PROCESSING_GEOMETRY)
        tracker.armOnce(
            RecognitionGateId.PROCESSING_GEOMETRY,
            nowUptimeMs = 10,
            identity = initial,
            startEvent = RecognitionGateEvent(spec.startEvent, 3, initial),
        )
        val firstIdentity = initial.copy(
            photoIdentityHash = "photo-sha",
            geometryVersion = 7,
            viewportIdentity = "viewport-a",
        )
        assertTrue(tracker.markRetrying(
            RecognitionGateId.PROCESSING_GEOMETRY,
            RecognitionGateRetryReason.TEMPORARY_GEOMETRY_UNAVAILABLE,
            RecognitionGateEvent("${spec.startEvent}:RETRY", 4, firstIdentity),
            11,
        ))
        val acceptedIdentity = tracker.snapshot(11).gates
            .getValue(RecognitionGateId.PROCESSING_GEOMETRY).identity
        assertEquals(7L, acceptedIdentity.geometryVersion)
        assertEquals("viewport-a", acceptedIdentity.viewportIdentity)
        assertFalse(tracker.markRetrying(
            RecognitionGateId.PROCESSING_GEOMETRY,
            RecognitionGateRetryReason.TEMPORARY_GEOMETRY_UNAVAILABLE,
            RecognitionGateEvent(
                "${spec.startEvent}:RETRY",
                5,
                firstIdentity.copy(viewportIdentity = "viewport-b"),
            ),
            12,
        ))
        assertEquals("GATE_IDENTITY_MISMATCH", tracker.snapshot(12).firstFailure?.failureCode)
    }

    @Test fun producerReceiptIsTypedValidatedAndDuplicateDeliveryIsIdempotent() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val identity = RecognitionGateIdentity(
            attemptId = "a1",
            photoIdentityHash = "photo-hash",
            recognitionSessionId = "session-1",
            photoId = "photo-1",
        )
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.RESULT_HOST_GEOMETRY)
        tracker.armOnce(
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            nowUptimeMs = 0L,
            identity = identity,
            startEvent = RecognitionGateEvent(spec.startEvent, 1L, identity),
        )
        val receipt = RecognitionGateReceipt(
            receiptId = "result-host-1",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = RecognitionGateId.RESULT_HOST_GEOMETRY,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = "session-1",
            attemptId = "a1",
            photoId = "photo-1",
            photoIdentityHash = "photo-hash",
            sourceEventId = "layout-ready-1",
            eventSequence = 2L,
            stageId = "ORB_RETURN",
            geometryVersion = 3L,
            contentHash = "geometry-hash",
            monotonicTimestampMs = 1L,
            resultStatus = "ACCEPTED",
        )
        assertTrue(tracker.acceptReceipt(receipt, 1L))
        assertTrue(tracker.acceptReceipt(receipt, 2L))
        assertTrue(tracker.isSatisfied(RecognitionGateId.RESULT_HOST_GEOMETRY))
        assertFalse(tracker.acceptReceipt(receipt.copy(contentHash = "different"), 3L))
        assertEquals("GATE_RECEIPT_ID_REUSED", tracker.snapshot(3L).firstFailure?.failureCode)
    }

    @Test fun deferredMaskContourPStarArmAtPathToFishAvoidsPrematureTimeoutAndUnlocksContourRender() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        // Simulate early stages (PHOTO_STABLE / ORB_WAKE / ORB_RELEASE / PERIMETER_ARRIVAL) taking 3.5s
        // after MagicTouch finishes: MASK_CONTOUR_PSTAR is NOT prematurely armed before PATH_TO_FISH.
        tracker.setRuntimeContext(nowUptimeMs = 0L, autoPlayback = true, modelRunning = false)
        assertNull(tracker.snapshot(3_500L).firstFailure)

        // When PATH_TO_FISH binds P*, MASK_CONTOUR_PSTAR is armed & satisfied cleanly at 3_500ms.
        val pStarSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.MASK_CONTOUR_PSTAR)
        assertNotNull(
            tracker.armOnce(
                RecognitionGateId.MASK_CONTOUR_PSTAR,
                nowUptimeMs = 3_500L,
                startEvent = event(1L, pStarSpec.startEvent),
            ),
        )
        assertTrue(
            tracker.markSatisfied(
                RecognitionGateId.MASK_CONTOUR_PSTAR,
                event(2L, pStarSpec.successEvent),
                nowUptimeMs = 3_520L,
            ),
        )
        // Downstream CONTOUR_RENDER is immediately ready to arm and satisfy.
        assertEquals(
            RecognitionGateArmDisposition.READY,
            tracker.armDisposition(RecognitionGateId.CONTOUR_RENDER),
        )
        val contourSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.CONTOUR_RENDER)
        assertNotNull(
            tracker.armOnce(
                RecognitionGateId.CONTOUR_RENDER,
                nowUptimeMs = 4_000L,
                startEvent = event(3L, contourSpec.startEvent),
            ),
        )
        assertTrue(
            tracker.markSatisfied(
                RecognitionGateId.CONTOUR_RENDER,
                event(4L, contourSpec.successEvent),
                nowUptimeMs = 4_020L,
            ),
        )
        assertNull(tracker.snapshot(4_020L).firstFailure)
        assertTrue(tracker.isSatisfied(RecognitionGateId.MASK_CONTOUR_PSTAR))
        assertTrue(tracker.isSatisfied(RecognitionGateId.CONTOUR_RENDER))
    }

    @Test fun returnRenderTimeoutDegradesToSatisfiedAndKeepsDownstreamArmable() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val revealSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.REVEAL_DECISION)
        val maskSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.MASK_CONTOUR_PSTAR)
        val pathSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.PATH_BOUND)
        val glyphSpec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.GLYPH_PATH)

        tracker.armOnce(RecognitionGateId.REVEAL_DECISION, 0L)
        assertTrue(tracker.markSatisfied(RecognitionGateId.REVEAL_DECISION, event(tracker.nextExternalSequence(), revealSpec.successEvent), 1L))
        tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 1L)
        assertTrue(tracker.markSatisfied(RecognitionGateId.MASK_CONTOUR_PSTAR, event(tracker.nextExternalSequence(), maskSpec.successEvent), 2L))
        tracker.armOnce(RecognitionGateId.PATH_BOUND, 2L)
        assertTrue(tracker.markSatisfied(RecognitionGateId.PATH_BOUND, event(tracker.nextExternalSequence(), pathSpec.successEvent), 3L))

        val returnArmed = requireNotNull(tracker.armOnce(RecognitionGateId.RETURN_RENDER, 3_000L))
        assertEquals(3_800L, returnArmed.deadlineUptimeMs)
        assertEquals(RecognitionGateRunStatus.WAITING, returnArmed.status)

        tracker.armOnce(RecognitionGateId.GLYPH_PATH, 3_001L)
        assertTrue(tracker.markSatisfied(RecognitionGateId.GLYPH_PATH, event(tracker.nextExternalSequence(), glyphSpec.successEvent), 3_002L))
        val blockedWaitBeforeReturnTimeout = tracker.snapshot(3_002L).blockedWaitTotalMs
        assertEquals(
            RecognitionGateArmDisposition.PARENT_PENDING,
            tracker.armDisposition(RecognitionGateId.ORB_TO_GLYPH_RENDER),
        )

        val timedOut = tracker.evaluateTimeouts(3_900L)
        assertTrue(timedOut.contains(RecognitionGateId.RETURN_RENDER))

        val snapshot = tracker.snapshot(3_900L)
        assertEquals(RecognitionGateRunStatus.SATISFIED, snapshot.gates.getValue(RecognitionGateId.RETURN_RENDER).status)
        assertFalse(snapshot.gates.getValue(RecognitionGateId.RETURN_RENDER).renderSucceeded)
        assertTrue(snapshot.gates.getValue(RecognitionGateId.RETURN_RENDER).advancePermitted)
        assertEquals(
            RecognitionGateArmDisposition.READY,
            tracker.armDisposition(RecognitionGateId.ORB_TO_GLYPH_RENDER),
        )
        val downstream = requireNotNull(tracker.armOnce(RecognitionGateId.ORB_TO_GLYPH_RENDER, 3_903L))
        assertEquals(RecognitionGateRunStatus.WAITING, downstream.status)
        assertEquals("SOFT_VISUAL_DEGRADED", snapshot.firstFailure?.failureCategory)
        assertEquals("RETURN_RENDER_TIMEOUT", snapshot.firstFailure?.failureCode)
        assertEquals(
            listOf("SOFT_VISUAL_DEGRADED"),
            tracker.failureRecordsSnapshot().map { it.failureCategory },
        )
        assertEquals(blockedWaitBeforeReturnTimeout, snapshot.blockedWaitTotalMs)
    }

    // ---- P0-05 closeout: degraded success must never be reported as a real render success ----

    @Test fun realReceiptSatisfactionIsNotMarkedDegraded() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.PHOTO_FIRST_FRAME)
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0L)
        assertTrue(tracker.markSatisfied(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            event(tracker.nextExternalSequence(), spec.successEvent),
            10L,
        ))
        val gate = tracker.snapshot(10L).gates.getValue(RecognitionGateId.PHOTO_FIRST_FRAME)
        assertEquals(RecognitionGateRunStatus.SATISFIED, gate.status)
        assertFalse(gate.degraded)
        assertNull(gate.degradedReason)
        assertTrue(tracker.degradedGates().isEmpty())
        assertTrue(tracker.authorizeAdvance(setOf(RecognitionGateId.PHOTO_FIRST_FRAME)))
        assertTrue(tracker.authorizeAdvanceStrict(setOf(RecognitionGateId.PHOTO_FIRST_FRAME)))
    }

    @Test fun lateReceiptCanRestoreRealRenderOnlyWhileTheSameStageIsActive() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.MASK_CONTOUR_PSTAR)
        val armed = requireNotNull(tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 0L))
        // Receipt claims success but its monotonic timestamp is past the original deadline.
        val late = receiptFor(RecognitionGateId.MASK_CONTOUR_PSTAR, armed.deadlineUptimeMs + 5L)
        assertTrue(tracker.acceptReceipt(
            late,
            armed.deadlineUptimeMs + 5L,
            allowLateReceiptForActiveStage = true,
        ))
        val gate = tracker.snapshot(armed.deadlineUptimeMs + 5L)
            .gates.getValue(RecognitionGateId.MASK_CONTOUR_PSTAR)
        assertEquals(RecognitionGateRunStatus.SATISFIED, gate.status)
        assertFalse(gate.degraded)
        assertNull(gate.degradedReason)
        assertTrue(gate.renderSucceeded)
        assertTrue(gate.advancePermitted)
        assertTrue(tracker.degradedGates().isEmpty())
        assertTrue(tracker.authorizeAdvance(setOf(RecognitionGateId.MASK_CONTOUR_PSTAR)))
        // The actual current-stage receipt arrived late, so both regular and strict authorization
        // reflect the real render success. A receipt for an inactive stage is rejected elsewhere.
        assertTrue(tracker.authorizeAdvanceStrict(setOf(RecognitionGateId.MASK_CONTOUR_PSTAR)))
    }

    @Test fun validPresentedReceiptDeliveredAfterSoftTimeoutRestoresRenderSuccess() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val gateId = RecognitionGateId.GLYPH_PATH
        val armed = requireNotNull(tracker.armOnce(gateId, 0L))
        assertTrue(tracker.evaluateTimeouts(armed.deadlineUptimeMs + 1L).contains(gateId))
        val timedOut = tracker.snapshot(armed.deadlineUptimeMs + 1L).gates.getValue(gateId)
        assertTrue(timedOut.degraded)
        assertFalse(timedOut.renderSucceeded)
        assertTrue(timedOut.advancePermitted)

        // Resource readiness happened before the deadline; its identity-bound receipt arrived
        // asynchronously while the same Gate/Attempt was still active.
        val deliveredLate = receiptFor(
            gateId,
            armed.deadlineUptimeMs - 1L,
            receiptId = "glyph-path-ready-before-deadline",
        )
        assertTrue(tracker.acceptReceipt(
            deliveredLate,
            armed.deadlineUptimeMs + 2L,
            allowLateReceiptForActiveStage = true,
        ))
        val recovered = tracker.snapshot(armed.deadlineUptimeMs + 2L).gates.getValue(gateId)
        assertTrue(recovered.renderSucceeded)
        assertTrue(recovered.advancePermitted)
        assertFalse(recovered.degraded)
        assertTrue(tracker.failureRecordsSnapshot().any { it.failureCode == "GLYPH_PATH_TIMEOUT" })
    }

    @Test fun lateReceiptOnNonDegradableGateStillFailsClosed() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val armed = requireNotNull(tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 0L))
        val late = receiptFor(RecognitionGateId.PHOTO_FIRST_FRAME, armed.deadlineUptimeMs + 5L)
        assertFalse(tracker.acceptReceipt(late, armed.deadlineUptimeMs + 5L))
        val snapshot = tracker.snapshot(armed.deadlineUptimeMs + 5L)
        assertEquals(
            RecognitionGateRunStatus.FAILED,
            snapshot.gates.getValue(RecognitionGateId.PHOTO_FIRST_FRAME).status,
        )
        assertEquals("GATE_RECEIPT_LATE", snapshot.firstFailure?.failureCategory)
        assertTrue(tracker.degradedGates().isEmpty())
        assertFalse(tracker.authorizeAdvance(setOf(RecognitionGateId.PHOTO_FIRST_FRAME)))
    }

    @Test fun maskContourPstarTimeoutDegradesAndKeepsContourRenderArmable() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        val armed = requireNotNull(tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 0L))
        assertTrue(tracker.evaluateTimeouts(armed.deadlineUptimeMs).contains(RecognitionGateId.MASK_CONTOUR_PSTAR))

        val snapshot = tracker.snapshot(armed.deadlineUptimeMs)
        val gate = snapshot.gates.getValue(RecognitionGateId.MASK_CONTOUR_PSTAR)
        assertEquals(RecognitionGateRunStatus.SATISFIED, gate.status)
        assertTrue(gate.degraded)
        assertEquals("MASK_CONTOUR_PSTAR_TIMEOUT", gate.degradedReason)
        // Downstream must stay armable; the old behavior stranded PATH_TO_FISH here.
        assertEquals(
            RecognitionGateArmDisposition.READY,
            tracker.armDisposition(RecognitionGateId.CONTOUR_RENDER),
        )
        assertFalse(tracker.authorizeAdvanceStrict(setOf(RecognitionGateId.MASK_CONTOUR_PSTAR)))
    }

    @Test fun repeatedIdenticalReceiptIsIdempotentAndConflictingReuseFails() {
        val tracker = RecognitionGateDeadlineTracker("a1")
        tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 0L)
        val first = receiptFor(RecognitionGateId.MASK_CONTOUR_PSTAR, 5L, receiptId = "rcpt-fixed")
        assertTrue(tracker.acceptReceipt(first, 6L))
        // Same payload delivered twice by a retrying producer: no new failure, still satisfied.
        assertTrue(tracker.acceptReceipt(first, 7L))
        assertTrue(tracker.degradedGates().isEmpty())
        assertNull(tracker.snapshot(7L).firstFailure)
        // Same receipt id with a different payload is a contract violation and fails closed.
        val conflicting = first.copy(monotonicTimestampMs = 6L)
        assertFalse(tracker.acceptReceipt(conflicting, 8L))
        assertEquals("GATE_RECEIPT_ID_REUSED", tracker.snapshot(8L).firstFailure?.failureCategory)
    }

    @Test fun staleAttemptReceiptCannotSatisfyCurrentGate() {
        val tracker = RecognitionGateDeadlineTracker("a2")
        tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 0L)
        val stale = receiptFor(RecognitionGateId.MASK_CONTOUR_PSTAR, 5L, attemptId = "a1")
        assertFalse(tracker.acceptReceipt(stale, 6L))
        val snapshot = tracker.snapshot(6L)
        assertEquals("GATE_IDENTITY_MISMATCH", snapshot.firstFailure?.failureCategory)
        assertTrue(tracker.degradedGates().isEmpty())
        assertFalse(tracker.authorizeAdvance(setOf(RecognitionGateId.MASK_CONTOUR_PSTAR)))
        // A fresh attempt still starts clean and can bind for real.
        assertTrue(tracker.resetForNewAttempt("a3", 10L))
        tracker.armOnce(RecognitionGateId.MASK_CONTOUR_PSTAR, 10L)
        assertTrue(tracker.acceptReceipt(receiptFor(RecognitionGateId.MASK_CONTOUR_PSTAR, 12L, attemptId = "a3"), 13L))
        assertTrue(tracker.authorizeAdvanceStrict(setOf(RecognitionGateId.MASK_CONTOUR_PSTAR)))
    }

    private fun receiptFor(
        gateId: RecognitionGateId,
        monotonicTimestampMs: Long,
        attemptId: String = "a1",
        receiptId: String = "rcpt-${gateId.name}",
    ): RecognitionGateReceipt {
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        return RecognitionGateReceipt(
            receiptId = receiptId,
            receiptType = "PRODUCTION_SUCCESS",
            gateId = gateId,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = "s1",
            attemptId = attemptId,
            photoId = "p1",
            photoIdentityHash = "ph1",
            sourceEventId = "src1",
            eventSequence = 999L,
            stageId = "stage1",
            monotonicTimestampMs = monotonicTimestampMs,
            resultStatus = "ACCEPTED",
        )
    }
}

private fun event(sequence: Long, name: String) = RecognitionGateEvent(
    name,
    sequence,
    RecognitionGateIdentity("a1"),
)
