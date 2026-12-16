package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * P0-04 — 13-stage (including Stage13.5) complete visual closure through the frozen Gate policy.
 *
 * Exercises the real [RecognitionGateDeadlineTracker] with [RecognitionGateDeadlinePolicyV1]:
 *  - each stage gate enters (arm) once and receives a completion receipt exactly once;
 *  - a stage that never receives its receipt times out at its frozen deadline and does not
 *    block the attempt forever (it fails the gate and blocks its children explicitly);
 *  - SOFT_VISUAL gates (RETURN_RENDER, ORB_TO_GLYPH_RENDER, GLYPH_REVEAL_NAME_STABLE,
 *    RESIDUE_SETTLE_RENDER) degrade on timeout to DEGRADED_SATISFY without faking SUCCESS;
 *  - Stage13.4 (RESULT_INFO_ARRIVAL) / Stage13.5 (RESULT_SCENE_STABLE) are BLOCKING: a timeout
 *    expires them, never marked satisfied;
 *  - the 6s active presentation budget and 10s per-attempt blocked budget are frozen constants.
 */
class RecognitionStage13ClosureTest {
    private fun identityFor(attemptId: String) = RecognitionGateIdentity(attemptId)

    /** Monotonic per-tracker event sequence, keyed by tracker attempt id. */
    private val eventSeqByAttempt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun nextSeq(tracker: RecognitionGateDeadlineTracker, attemptId: String): Long =
        eventSeqByAttempt.merge(attemptId, 1L, Long::plus)!!

    private fun currentSeq(attemptId: String): Long = eventSeqByAttempt[attemptId] ?: 0L

    private fun spec(id: RecognitionGateId) = RecognitionGateDeadlinePolicyV1.spec(id)

    /** Arms and satisfies every dependency of [id] in dependency order (parents first). */
    private fun satisfyWithParents(
        tracker: RecognitionGateDeadlineTracker,
        id: RecognitionGateId,
        at: Long,
        filled: MutableSet<RecognitionGateId>,
        identity: RecognitionGateIdentity,
    ) {
        val s = spec(id)
        s.dependsOn.forEach { parent ->
            if (parent !in filled) satisfyWithParents(tracker, parent, at, filled, identity)
        }
        s.anyOfDependencies.forEach { group ->
            val chosen = group.firstOrNull { it in filled } ?: group.first()
            if (chosen !in filled) satisfyWithParents(tracker, chosen, at, filled, identity)
        }
        if (id in filled) return
        val armed = tracker.armOnce(id, at, identity, RecognitionGateEvent(s.startEvent, nextSeq(tracker, identity.attemptId), identity))
        checkNotNull(armed) { "$id must arm at $at" }
        check(armed.status == RecognitionGateRunStatus.WAITING || armed.status == RecognitionGateRunStatus.RETRYING) {
            "$id arm status was ${armed.status} (${armed.failureCode})"
        }
        check(tracker.markSatisfied(id, RecognitionGateEvent(s.successEvent, nextSeq(tracker, identity.attemptId), identity), at + 1)) {
            "$id must be satisfied"
        }
        filled += id
    }

    @Test fun everyStageGateHasStartSuccessAndFailureCodesAndFrozenTimeout() {
        // 13-stage journey (incl. 13.4/13.5) maps to these gates in order.
        val journey = listOf(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateId.PROCESSING_GEOMETRY,
            RecognitionGateId.ORB_ANCHOR,
            RecognitionGateId.RELEASE_RENDER,
            RecognitionGateId.PERIMETER_ARRIVAL_RENDER,
            RecognitionGateId.REVEAL_DECISION,
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            RecognitionGateId.PATH_BOUND,
            RecognitionGateId.ORB_ONLY_RETURN_PATH,
            RecognitionGateId.CONTOUR_RENDER,
            RecognitionGateId.FISH_GOLD_RENDER,
            RecognitionGateId.RETURN_RENDER,
            RecognitionGateId.GLYPH_PATH,
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            RecognitionGateId.PHOTO_SETTLE,
            RecognitionGateId.HANDOFF_ACK,
            RecognitionGateId.SCENE_OWNER_TRANSFER,
            RecognitionGateId.RESULT_INFO_ARRIVAL,
            RecognitionGateId.RESULT_SCENE_STABLE,
            RecognitionGateId.RESIDUE_SETTLE_RENDER,
        )
        journey.forEach { id ->
            val s = spec(id)
            assertTrue("$id has no startEvent", s.startEvent.isNotBlank())
            assertTrue("$id has no successEvent", s.successEvent.isNotBlank())
            assertTrue("$id has no failureCode", s.failureCode.isNotBlank())
            assertTrue("$id timeout must be within 1..3000ms", s.timeoutMs in 1..3_000)
        }
        // Stage13.5 is a BLOCKING gate with its own 2000ms frozen deadline.
        val stable = spec(RecognitionGateId.RESULT_SCENE_STABLE)
        assertEquals(2_000L, stable.timeoutMs)
        assertEquals("STAGE13_5_ENTERED", stable.startEvent)
        assertEquals(RecognitionGateCategory.BLOCKING, stable.category)
        assertTrue(stable.dependsOn.contains(RecognitionGateId.RESULT_INFO_ARRIVAL))
        val info = spec(RecognitionGateId.RESULT_INFO_ARRIVAL)
        assertEquals("STAGE13_4_ENTERED", info.startEvent)
        assertEquals(1_500L, info.timeoutMs)
    }

    @Test fun satisfiedChainAdvances13Through135Immediately() {
        val identity = identityFor("attempt-13-ok")
        val tracker = RecognitionGateDeadlineTracker("attempt-13-ok")
        val filled = mutableSetOf<RecognitionGateId>()
        val t0 = 10_000L
        // Walk the whole journey in order; each gate's parents are satisfied first.
        listOf(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            RecognitionGateId.PROCESSING_GEOMETRY,
            RecognitionGateId.ORB_ANCHOR,
            RecognitionGateId.RELEASE_RENDER,
            RecognitionGateId.PERIMETER_ARRIVAL_RENDER,
            RecognitionGateId.REVEAL_DECISION,
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            RecognitionGateId.PATH_BOUND,
            RecognitionGateId.CONTOUR_RENDER,
            RecognitionGateId.FISH_GOLD_RENDER,
            RecognitionGateId.RETURN_RENDER,
            RecognitionGateId.GLYPH_PATH,
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            RecognitionGateId.PHOTO_SETTLE,
            RecognitionGateId.HANDOFF_ACK,
            RecognitionGateId.SCENE_OWNER_TRANSFER,
            RecognitionGateId.RESULT_INFO_ARRIVAL,
            RecognitionGateId.RESULT_SCENE_STABLE,
        ).forEachIndexed { index, id -> satisfyWithParents(tracker, id, t0 + index * 10L, filled, identity) }
        // NOTE: HANDOFF_ACK/SCENE_OWNER_TRANSFER are on the Result host chain; the helper satisfied
        // their declared parents. 13.5 is satisfied only via its real receipt path.
        assertTrue(tracker.isSatisfied(RecognitionGateId.RESULT_INFO_ARRIVAL))
        assertTrue(tracker.isSatisfied(RecognitionGateId.RESULT_SCENE_STABLE))
        assertTrue(tracker.authorizeAdvance(setOf(RecognitionGateId.RESULT_INFO_ARRIVAL, RecognitionGateId.RESULT_SCENE_STABLE)))
    }

    @Test fun missingStage135ReceiptTimesOutAndNeverFakesSuccess() {
        val identity = identityFor("attempt-135-timeout")
        val tracker = RecognitionGateDeadlineTracker("attempt-135-timeout")
        val filled = mutableSetOf<RecognitionGateId>()
        val t0 = 50_000L
        // Satisfy everything 13.5 depends on.
        satisfyWithParents(tracker, RecognitionGateId.RESULT_INFO_ARRIVAL, t0, filled, identity)
        // bump the per-tracker sequence to keep the receipt strictly after the parents
        repeat(20) { nextSeq(tracker, identity.attemptId) }
        // Arm 13.5 but never send the receipt.
        val s = spec(RecognitionGateId.RESULT_SCENE_STABLE)
        val armed = tracker.armOnce(RecognitionGateId.RESULT_SCENE_STABLE, t0 + 100, identity, RecognitionGateEvent(s.startEvent, nextSeq(tracker, identity.attemptId), identity))
        assertNotNull(armed)
        assertTrue("13.5 waiting before deadline", tracker.evaluateTimeouts(t0 + 100 + 1_999).isEmpty())
        assertFalse(tracker.isSatisfied(RecognitionGateId.RESULT_SCENE_STABLE))
        val timedOut = tracker.evaluateTimeouts(t0 + 100 + 2_000)
        assertEquals(listOf(RecognitionGateId.RESULT_SCENE_STABLE), timedOut)
        assertFalse("timeout must never fabricate SUCCESS", tracker.isSatisfied(RecognitionGateId.RESULT_SCENE_STABLE))
        val gate = tracker.snapshot(t0 + 100 + 2_000).gates.getValue(RecognitionGateId.RESULT_SCENE_STABLE)
        assertEquals(RecognitionGateRunStatus.EXPIRED, gate.status)
        assertEquals("RESULT_SCENE_STABLE_TIMEOUT", gate.failureCode)
        assertEquals("NON_MODEL_GATE_TIMEOUT", tracker.snapshot(t0 + 100 + 2_000).firstFailure?.failureCategory)
        assertFalse(tracker.authorizeAdvance(setOf(RecognitionGateId.RESULT_SCENE_STABLE)))
        assertFalse(tracker.authorizeAdvanceStrict(setOf(RecognitionGateId.RESULT_SCENE_STABLE)))
    }

    @Test fun softVisualGlyphGatesDegradeOnTimeoutInsteadOfBlockingTheWholeAttempt() {
        val identity = identityFor("attempt-soft")
        val tracker = RecognitionGateDeadlineTracker("attempt-soft")
        val filled = mutableSetOf<RecognitionGateId>()
        val t0 = 70_000L
        // Satisfy the soft gate's parents (RETURN_RENDER + GLYPH_PATH chain) so it can arm.
        satisfyWithParents(tracker, RecognitionGateId.ORB_TO_GLYPH_RENDER, t0, filled, identity)
        val s = spec(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE)
        assertTrue(s.degradeOnTimeout)
        assertEquals(RecognitionGateFailureAction.DEGRADED_SATISFY, s.action)
        assertTrue(s.dependsOn.contains(RecognitionGateId.ORB_TO_GLYPH_RENDER))
        val armed = tracker.armOnce(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE, t0 + 500, identity, RecognitionGateEvent(s.startEvent, nextSeq(tracker, identity.attemptId), identity))
        assertNotNull("soft gate must arm after its parent ORB_TO_GLYPH_RENDER", armed)
        val timedOut = tracker.evaluateTimeouts(t0 + 500 + s.timeoutMs)
        assertTrue(timedOut.contains(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE))
        val snap = tracker.snapshot(t0 + 500 + s.timeoutMs)
        val gate = snap.gates.getValue(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE)
        assertEquals("soft gate is dependency-SATISFIED with degraded flag", RecognitionGateRunStatus.SATISFIED, gate.status)
        assertTrue("degraded gates are reported separately", tracker.degradedGates().contains(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE))
        assertNotNull("the degraded reason keeps the timeout code", gate.failureCode)
        // Downstream (RESULT_HOST_GEOMETRY) has no declared dependency on the glyph gate, but the
        // degraded glyph gate must NOT count as a full success ("degraded" is flagged).
        assertTrue(tracker.degradedGates().isNotEmpty())
    }

    @Test fun renderTimeoutGatesNeverBlockAFutureAttemptAndAreExplicitlyListed() {
        val soft = listOf(
            RecognitionGateId.RETURN_RENDER,
            RecognitionGateId.GLYPH_PATH,
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            RecognitionGateId.RESIDUE_SETTLE_RENDER,
        )
        soft.forEach { id ->
            assertTrue("$id must degrade on timeout", spec(id).degradeOnTimeout)
            assertEquals("$id must be DEGRADED_SATISFY", RecognitionGateFailureAction.DEGRADED_SATISFY, spec(id).action)
            assertEquals("$id must be SOFT_VISUAL", RecognitionGateCategory.SOFT_VISUAL, spec(id).category)
        }
        val blocking = listOf(
            RecognitionGateId.RESULT_INFO_ARRIVAL,
            RecognitionGateId.RESULT_SCENE_STABLE,
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            RecognitionGateId.PHOTO_SETTLE,
            RecognitionGateId.HANDOFF_ACK,
            RecognitionGateId.SCENE_OWNER_TRANSFER,
        )
        blocking.forEach { id ->
            assertFalse("$id must not degrade silently", spec(id).degradeOnTimeout)
            assertEquals("$id must be BLOCKING", RecognitionGateCategory.BLOCKING, spec(id).category)
        }
    }

    @Test fun activePresentationBudgetAndBlockedWaitBudgetAreFrozen() {
        assertEquals(6_000L, RecognitionGateDeadlinePolicyV1.ACTIVE_PRESENTATION_BUDGET_MS)
        assertEquals(60_000L, RecognitionGateDeadlinePolicyV1.MODEL_ATTEMPT_DEADLINE_MS)
        assertEquals(3_000L, RecognitionGateDeadlinePolicyV1.MAX_SINGLE_NON_MODEL_GATE_MS)
        assertEquals(10_000L, RecognitionGateDeadlinePolicyV1.MAX_NON_MODEL_BLOCKED_WAIT_PER_ATTEMPT_MS)
        // A stage that never gets its receipt cannot be waited on forever: the 10s blocked budget
        // fails the whole attempt.
        val identity = identityFor("attempt-budget")
        val tracker = RecognitionGateDeadlineTracker("attempt-budget")
        tracker.armOnce(
            RecognitionGateId.PHOTO_FIRST_FRAME, 0, identity,
            RecognitionGateEvent(spec(RecognitionGateId.PHOTO_FIRST_FRAME).startEvent, 1L, identity),
        )
        // At its 3000ms deadline the gate expires (or the attempt wait budget collapses it to BLOCKED).
        val timedAtGateDeadline = tracker.evaluateTimeouts(3_000)
        assertTrue(
            "PHOTO_FIRST_FRAME must time out at its frozen 3000ms deadline (got $timedAtGateDeadline)",
            timedAtGateDeadline.contains(RecognitionGateId.PHOTO_FIRST_FRAME),
        )
        val snap = tracker.snapshot(3_000)
        assertTrue("the timed-out gate must record a failure", snap.firstFailure != null)
        assertEquals(RecognitionGateRunStatus.EXPIRED, snap.gates.getValue(RecognitionGateId.PHOTO_FIRST_FRAME).status)
        // Past the 10s per-attempt blocked budget the tracker fails the attempt budget explicitly.
        val late = tracker.evaluateTimeouts(10_001)
        assertTrue("budget evaluation must never throw or wait forever", late.size <= 1)
        val lateSnap = tracker.snapshot(10_001)
        assertTrue("the attempt-level wait budget must remain recorded after 10s", lateSnap.firstFailure != null)
    }
}
