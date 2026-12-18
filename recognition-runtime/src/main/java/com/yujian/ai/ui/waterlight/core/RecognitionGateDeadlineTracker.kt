package com.yujian.ai.ui.waterlight.core

/** Identity shared by Gate requests, callbacks and receipts. Nullable fields are pinned on first use. */
data class RecognitionGateIdentity(
    val attemptId: String,
    val photoIdentityHash: String? = null,
    val snapshotId: String? = null,
    val snapshotContentHash: String? = null,
    val geometryVersion: Long? = null,
    val recognitionSessionId: String? = null,
    val photoId: String? = null,
    val viewportIdentity: String? = null,
)

/** Immutable producer-authored success evidence accepted by the Gate control plane. */
data class RecognitionGateReceipt(
    val receiptId: String,
    val receiptType: String,
    val gateId: RecognitionGateId,
    val producerId: String,
    val producerVersion: String,
    val recognitionSessionId: String,
    val attemptId: String,
    val photoId: String,
    val photoIdentityHash: String,
    val snapshotId: String? = null,
    val snapshotContentHash: String? = null,
    val sourceEventId: String,
    val eventSequence: Long,
    val stageId: String,
    val kfId: String? = null,
    val geometryVersion: Long? = null,
    val contentHash: String? = null,
    val monotonicTimestampMs: Long,
    val resultStatus: String,
    val viewportIdentity: String? = null,
    val measuredAtMonotonicMs: Long? = null,
) {
    fun identity(): RecognitionGateIdentity = RecognitionGateIdentity(
        attemptId = attemptId,
        photoIdentityHash = photoIdentityHash,
        snapshotId = snapshotId,
        snapshotContentHash = snapshotContentHash,
        geometryVersion = geometryVersion,
        recognitionSessionId = recognitionSessionId,
        photoId = photoId,
        viewportIdentity = viewportIdentity,
    )
}

/** Data emitted only after a real production producer has validated its output. */
data class RecognitionGateProducerEvent(
    val gateId: RecognitionGateId,
    val producerId: String,
    val producerVersion: String,
    val recognitionSessionId: String,
    val attemptId: String,
    val photoId: String,
    val photoIdentityHash: String,
    val snapshotId: String? = null,
    val snapshotContentHash: String? = null,
    val sourceEventId: String,
    val stageId: String,
    val kfId: String? = null,
    val geometryVersion: Long? = null,
    val contentHash: String? = null,
    val monotonicTimestampMs: Long,
    val resultStatus: String = "ACCEPTED",
    val viewportIdentity: String? = null,
    val measuredAtMonotonicMs: Long? = null,
)

data class RecognitionGateEvent(
    val name: String,
    val eventSequence: Long,
    val identity: RecognitionGateIdentity,
)

enum class RecognitionGateRunStatus { WAITING, RETRYING, SATISFIED, FAILED, EXPIRED, CANCELLED, BLOCKED }
enum class RecognitionGateArmDisposition { READY, PARENT_PENDING, UPSTREAM_FAILED }

fun RecognitionGateRunStatus.isActiveForGateArm(): Boolean =
    this == RecognitionGateRunStatus.WAITING || this == RecognitionGateRunStatus.RETRYING

enum class RecognitionGateParentState {
    PARENT_NOT_REGISTERED, PARENT_NOT_ARMED, PARENT_WAITING, PARENT_RETRYING,
    PARENT_FAILED, PARENT_EXPIRED, PARENT_CANCELLED, PARENT_SATISFIED, PARENT_BLOCKED,
}

data class RecognitionGateRunSnapshot(
    val gateId: RecognitionGateId,
    val status: RecognitionGateRunStatus,
    val identity: RecognitionGateIdentity,
    val startedAtUptimeMs: Long,
    val deadlineUptimeMs: Long,
    val retriesUsed: Int,
    val lastEventSequence: Long,
    val blocksAutoPlayback: Boolean = true,
    val failureCode: String? = null,
    val blockedBy: Set<RecognitionGateId> = emptySet(),
    val parentStates: Map<RecognitionGateId, RecognitionGateParentState> = emptyMap(),
    /**
     * True only when the Gate reached SATISFIED through the degraded path (late/invalid receipt or
     * timeout with DEGRADED_SATISFY). A Gate that received its real producer receipt keeps this false,
     * so downstream reasoning can always tell "the frame really rendered" from "we stopped waiting".
     */
    val degraded: Boolean = false,
    /** Non-null only for degraded Gates; carries GATE_RECEIPT_INVALID / GATE_TIMEOUT etc. */
    val degradedReason: String? = null,
) {
    /** A degraded visual Gate never claims that the renderer presented a frame. */
    val renderSucceeded: Boolean get() = status == RecognitionGateRunStatus.SATISFIED && !degraded

    /** A degraded soft Gate can release its stage wait while its render result remains failed. */
    val advancePermitted: Boolean get() = status == RecognitionGateRunStatus.SATISFIED
}

data class RecognitionFirstFailureRecord(
    val attemptId: String,
    val gateId: RecognitionGateId?,
    val failureCategory: String,
    val failureCode: String,
    val eventSequence: Long,
    val timestampUptimeMs: Long,
    val expected: String,
    val actual: String,
    val blockedDownstream: Set<RecognitionGateId>,
    val failureKind: RecognitionGateFailureKind = RecognitionGateFailureKind.HARD,
)

data class RecognitionGateDeadlineSnapshot(
    val attemptId: String,
    val gates: Map<RecognitionGateId, RecognitionGateRunSnapshot>,
    val blockedWaitTotalMs: Long,
    val nextDeadlineUptimeMs: Long?,
    val firstFailure: RecognitionFirstFailureRecord?,
    val autoPlayback: Boolean,
    val modelRunning: Boolean,
)

/**
 * Attempt-scoped state machine for the frozen non-model Gate policy. It only reports deadlines and
 * failures and exposes authorization state to the scene owner. It never changes a SceneClock.
 */
class RecognitionGateDeadlineTracker(
    attemptId: String,
    private val policy: RecognitionGateDeadlinePolicyV1 = RecognitionGateDeadlinePolicyV1,
    /**
     * Strict visual receipts (R3 production wiring): a SOFT_VISUAL Gate that would normally degrade
     * on timeout never degrades. Its deadline is re-armed and the timeout is recorded as evidence
     * only, so the Stage waits for the real render receipt instead of faking completion.
     */
    val awaitRealVisualReceipts: Boolean = false,
) {
    private fun awaitsRealReceipt(spec: RecognitionGateDeadlineSpec): Boolean =
        awaitRealVisualReceipts && spec.id in AWAIT_REAL_RECEIPT_GATES

    private data class GateRun(
        val spec: RecognitionGateDeadlineSpec,
        var identity: RecognitionGateIdentity,
        val startedAt: Long,
        var deadline: Long,
        var status: RecognitionGateRunStatus = RecognitionGateRunStatus.WAITING,
        var retries: Int = 0,
        var lastSequence: Long = 0,
        val blocksAutoPlayback: Boolean = true,
        var failureCode: String? = null,
        var blockedBy: Set<RecognitionGateId> = emptySet(),
        var parentStates: Map<RecognitionGateId, RecognitionGateParentState> = emptyMap(),
        var degraded: Boolean = false,
        var degradedReason: String? = null,
    )

    private val runs = linkedMapOf<RecognitionGateId, GateRun>()
    private val acceptedReceipts = linkedMapOf<String, RecognitionGateReceipt>()
    private var activeAttemptId = attemptId.also { require(it.isNotBlank()) }
    private var autoPlayback = true
    private var modelRunning = false
    private var latestSequence = 0L
    private var blockedWaitTotalMs = 0L
    private var blockedUnionStartedAt: Long? = null
    private var visualSequenceUnlocked = false
    private var firstFailure: RecognitionFirstFailureRecord? = null
    private val failureRecords = mutableListOf<RecognitionFirstFailureRecord>()

    /** Read-only admission check so production callers can defer ARM without poisoning a child. */
    @Synchronized
    fun armDisposition(gateId: RecognitionGateId): RecognitionGateArmDisposition {
        val spec = policy.spec(gateId)
        val required = spec.dependsOn.map(::parentState)
        if (required.any { it != RecognitionGateParentState.PARENT_SATISFIED }) {
            return if (required.any(::isTerminalParentFailure)) {
                RecognitionGateArmDisposition.UPSTREAM_FAILED
            } else {
                RecognitionGateArmDisposition.PARENT_PENDING
            }
        }
        val alternativesReady = spec.anyOfDependencies.all { group ->
            group.any { parentState(it) == RecognitionGateParentState.PARENT_SATISFIED }
        }
        if (!alternativesReady) {
            val allAlternativesFailed = spec.anyOfDependencies.any { group ->
                group.all { isTerminalParentFailure(parentState(it)) }
            }
            return if (allAlternativesFailed) RecognitionGateArmDisposition.UPSTREAM_FAILED
            else RecognitionGateArmDisposition.PARENT_PENDING
        }
        return RecognitionGateArmDisposition.READY
    }

    @Synchronized
    fun parentStatesSnapshot(gateId: RecognitionGateId): Map<RecognitionGateId, RecognitionGateParentState> {
        val spec = policy.spec(gateId)
        return (spec.dependsOn + spec.anyOfDependencies.flatten()).toSet().associateWith(::parentState)
    }

    /** All root failures remain available; FIRST_FAILURE remains the immutable first entry. */
    @Synchronized
    fun failureRecordsSnapshot(): List<RecognitionFirstFailureRecord> = failureRecords.toList()

    @Synchronized
    fun armOnce(
        gateId: RecognitionGateId,
        nowUptimeMs: Long,
        identity: RecognitionGateIdentity = RecognitionGateIdentity(activeAttemptId),
        startEvent: RecognitionGateEvent = nextEvent(policy.spec(gateId).startEvent, identity),
        blocksAutoPlayback: Boolean = true,
    ): RecognitionGateRunSnapshot? {
        accountBlockedUnion(nowUptimeMs)
        if (!acceptIdentity(identity, gateId, startEvent.eventSequence, nowUptimeMs)) return null
        val existing = runs[gateId]
        if (existing != null) {
            if (existing.identity != identity || startEvent.name != existing.spec.startEvent) {
                failGlobal(gateId, "GATE_IDENTITY_MISMATCH", "GATE_IDENTITY_MISMATCH", startEvent.eventSequence, nowUptimeMs,
                    "same Attempt and original Gate start", "identity or start event changed")
                return snapshotOf(gateId, existing)
            }
            // Recomposition, duplicate delivery or a retry callback must never move the deadline.
            return snapshotOf(gateId, existing)
        }
        val spec = policy.spec(gateId)
        if (startEvent.name != spec.startEvent) {
            failGlobal(gateId, "GATE_EVENT_ORDER_INVALID", "GATE_EVENT_ORDER_INVALID", startEvent.eventSequence, nowUptimeMs,
                spec.startEvent, startEvent.name)
            return null
        }
        val allParents = (spec.dependsOn + spec.anyOfDependencies.flatten()).toSet()
        val parentStates = allParents.associateWith(::parentState)
        val requiredParents = spec.dependsOn
        val requiredUnsatisfied = requiredParents.filterTo(linkedSetOf()) {
            parentStates[it] != RecognitionGateParentState.PARENT_SATISFIED
        }
        val alternativesSatisfied = spec.anyOfDependencies.all { alternatives ->
            alternatives.any { parentStates[it] == RecognitionGateParentState.PARENT_SATISFIED }
        }
        if ((requiredUnsatisfied.isNotEmpty() || !alternativesSatisfied) &&
            spec.category != RecognitionGateCategory.SOFT_VISUAL
        ) {
            val terminalParents = allParents.filterTo(linkedSetOf()) {
                parentStates[it] in setOf(
                    RecognitionGateParentState.PARENT_FAILED,
                    RecognitionGateParentState.PARENT_EXPIRED,
                    RecognitionGateParentState.PARENT_CANCELLED,
                    RecognitionGateParentState.PARENT_BLOCKED,
                )
            }
            val unsatisfied = if (requiredUnsatisfied.isNotEmpty()) requiredUnsatisfied else allParents.filterTo(linkedSetOf()) {
                parentStates[it] != RecognitionGateParentState.PARENT_SATISFIED
            }
            val code = if (terminalParents.isNotEmpty()) "BLOCKED_BY_UPSTREAM_FAILURE" else "GATE_PARENT_NOT_SATISFIED"
            val run = GateRun(
                spec = spec,
                identity = identity,
                startedAt = nowUptimeMs,
                deadline = nowUptimeMs,
                status = RecognitionGateRunStatus.BLOCKED,
                lastSequence = startEvent.eventSequence,
                failureCode = code,
                blockedBy = if (terminalParents.isNotEmpty()) terminalParents else unsatisfied,
                parentStates = parentStates,
            )
            runs[gateId] = run
            latestSequence = maxOf(latestSequence, startEvent.eventSequence)
            recordFailure(RecognitionFirstFailureRecord(
                activeAttemptId,
                gateId,
                if (terminalParents.isNotEmpty()) "BLOCKED_BY_UPSTREAM_FAILURE" else "GATE_PARENT_NOT_SATISFIED",
                code,
                startEvent.eventSequence,
                nowUptimeMs,
                "required parent receipts satisfied",
                "parent states=$parentStates",
                downstreamOf(gateId),
            ))
            blockDescendants(gateId)
            return snapshotOf(gateId, run)
        }
        val run = GateRun(
            spec, identity, nowUptimeMs, safeDeadline(nowUptimeMs, spec.timeoutMs),
            lastSequence = startEvent.eventSequence,
            blocksAutoPlayback = blocksAutoPlayback && spec.countsTowardAttemptBudget,
            parentStates = parentStates,
        )
        runs[gateId] = run
        latestSequence = maxOf(latestSequence, startEvent.eventSequence)
        accountBlockedUnion(nowUptimeMs)
        return snapshotOf(gateId, run)
    }

    @Synchronized
    fun markSatisfied(gateId: RecognitionGateId, event: RecognitionGateEvent, nowUptimeMs: Long): Boolean {
        accountBlockedUnion(nowUptimeMs)
        val run = runs[gateId] ?: return orderFailure(gateId, event, nowUptimeMs, "armed Gate", "satisfaction before arm")
        if (!validateReceipt(run, event, run.spec.successEvent, nowUptimeMs)) return false
        if (run.status == RecognitionGateRunStatus.SATISFIED) {
            if (!run.degraded) return true
            // A real, still-valid receipt may arrive after the soft timeout while this exact
            // Attempt and stage remain active. Keep the timeout failure record, but let the real
            // receipt restore renderSucceeded without changing the already-issued advance permit.
            run.degraded = false
            run.degradedReason = null
            run.failureCode = null
            run.lastSequence = event.eventSequence
            latestSequence = maxOf(latestSequence, event.eventSequence)
            accountBlockedUnion(nowUptimeMs)
            return true
        }
        if (run.status !in ACTIVE_STATUSES) return false
        run.status = RecognitionGateRunStatus.SATISFIED
        run.degraded = false
        run.degradedReason = null
        run.lastSequence = event.eventSequence
        latestSequence = maxOf(latestSequence, event.eventSequence)
        if (gateId == RecognitionGateId.PATH_BOUND) {
            visualSequenceUnlocked = true
            blockedUnionStartedAt = null
        }
        accountBlockedUnion(nowUptimeMs)
        return true
    }

    /**
     * Stage-local advance permission for a soft render Gate. The Gate remains dependency-satisfied
     * so later stages can start, while the snapshot keeps renderSucceeded=false and the failure
     * remains visible to evidence and strict acceptance checks.
     */
    @Synchronized
    fun markDegradedSatisfied(
        gateId: RecognitionGateId,
        sequence: Long,
        nowUptimeMs: Long,
        timeoutCode: String,
        failureKind: RecognitionGateFailureKind = RecognitionGateFailureKind.SOFT_TIMEOUT,
    ): Boolean {
        accountBlockedUnion(nowUptimeMs)
        val run = runs[gateId] ?: return false
        if (run.status !in ACTIVE_STATUSES) return false
        run.status = RecognitionGateRunStatus.SATISFIED
        run.degraded = true
        run.degradedReason = timeoutCode
        run.failureCode = timeoutCode
        run.lastSequence = sequence
        latestSequence = maxOf(latestSequence, sequence)
        recordFailure(RecognitionFirstFailureRecord(
            activeAttemptId, gateId, "SOFT_VISUAL_DEGRADED", timeoutCode, sequence, nowUptimeMs,
            "degraded success allowed", "render receipt timed out", downstreamOf(gateId),
            failureKind,
        ))
        accountBlockedUnion(nowUptimeMs)
        return true
    }

    /**
     * Strict visual receipts: keep the Gate WAITING, extend its deadline and record the timeout as
     * non-terminal evidence. Never reports render success without a producer receipt.
     */
    private fun awaitReceiptInsteadOfDegrade(run: GateRun, sequence: Long, nowUptimeMs: Long): Boolean {
        val alreadyRecorded = failureRecords.any {
            it.gateId == run.spec.id && it.failureCategory == "VISUAL_GATE_TIMEOUT_AWAITING_RECEIPT"
        }
        if (!alreadyRecorded) {
            run.failureCode = run.spec.failureCode
            recordFailure(RecognitionFirstFailureRecord(
                activeAttemptId, run.spec.id, "VISUAL_GATE_TIMEOUT_AWAITING_RECEIPT", run.spec.failureCode,
                sequence, nowUptimeMs, "deadline=${run.deadline}", "waiting for real render receipt",
                downstreamOf(run.spec.id), RecognitionGateFailureKind.SOFT_TIMEOUT,
            ))
        }
        run.deadline = safeAdd(nowUptimeMs, run.spec.timeoutMs)
        run.lastSequence = sequence
        latestSequence = maxOf(latestSequence, sequence)
        accountBlockedUnion(nowUptimeMs)
        return true
    }

    @Synchronized
    fun acceptReceipt(
        receipt: RecognitionGateReceipt,
        nowUptimeMs: Long,
        allowLateReceiptForActiveStage: Boolean = false,
    ): Boolean {
        val priorReceipt = acceptedReceipts[receipt.receiptId]
        if (priorReceipt != null) {
            if (priorReceipt == receipt) return runs[receipt.gateId]?.status == RecognitionGateRunStatus.SATISFIED
            failGlobal(
                receipt.gateId,
                "GATE_RECEIPT_ID_REUSED",
                "GATE_RECEIPT_ID_REUSED",
                receipt.eventSequence,
                nowUptimeMs,
                "same immutable receipt payload",
                "receipt ID reused with different payload",
            )
            return false
        }
        val run = runs[receipt.gateId] ?: return orderFailure(
            receipt.gateId,
            RecognitionGateEvent(receipt.receiptType, receipt.eventSequence, receipt.identity()),
            nowUptimeMs,
            "armed Gate",
            "receipt before arm",
        )
        val spec = run.spec
        if (receipt.attemptId != activeAttemptId || !samePinnedIdentity(run.identity, receipt.identity())) {
            failRun(
                receipt.gateId,
                run,
                "GATE_IDENTITY_MISMATCH",
                "GATE_IDENTITY_MISMATCH",
                receipt.eventSequence,
                nowUptimeMs,
                run.identity.toString(),
                receipt.identity().toString(),
            )
            return false
        }
        val event = RecognitionGateEvent(spec.successEvent, receipt.eventSequence, receipt.identity())
        if (receipt.receiptId.isBlank() || receipt.receiptType != "PRODUCTION_SUCCESS" ||
            receipt.producerId != spec.producerId || receipt.producerVersion != spec.producerVersion ||
            receipt.recognitionSessionId.isBlank() || receipt.photoId.isBlank() ||
            receipt.sourceEventId.isBlank() || receipt.stageId.isBlank() ||
            receipt.resultStatus !in spec.acceptedReceiptStatuses ||
            (receipt.measuredAtMonotonicMs != null &&
                (receipt.measuredAtMonotonicMs < 0L || receipt.measuredAtMonotonicMs > receipt.monotonicTimestampMs))
        ) {
            failRun(receipt.gateId, run, "GATE_RECEIPT_INVALID", "GATE_RECEIPT_INVALID",
                receipt.eventSequence, nowUptimeMs, "current producer receipt before original deadline", receipt.toString())
            return false
        }
        if (receipt.monotonicTimestampMs < run.startedAt || receipt.monotonicTimestampMs > nowUptimeMs) {
            failRun(receipt.gateId, run, "GATE_RECEIPT_TIMESTAMP_INVALID", "GATE_RECEIPT_TIMESTAMP_INVALID",
                receipt.eventSequence, nowUptimeMs, "startedAt <= receipt <= now", receipt.monotonicTimestampMs.toString())
            return false
        }
        if (receipt.monotonicTimestampMs > run.deadline) {
            if (awaitsRealReceipt(spec)) {
                // Strict mode: a late real receipt still completes the Gate as a genuine render success.
            } else if (spec.category == RecognitionGateCategory.SOFT_VISUAL &&
                spec.action == RecognitionGateFailureAction.DEGRADED_SATISFY
            ) {
                if (run.status in ACTIVE_STATUSES && !allowLateReceiptForActiveStage) {
                    markDegradedSatisfied(
                        receipt.gateId,
                        receipt.eventSequence,
                        nowUptimeMs,
                        spec.failureCode,
                        RecognitionGateFailureKind.SOFT_TIMEOUT,
                    )
                }
                if (!allowLateReceiptForActiveStage) return false
            } else {
                failRun(receipt.gateId, run, "GATE_RECEIPT_LATE", "GATE_RECEIPT_LATE",
                    receipt.eventSequence, nowUptimeMs, "receipt before deadline=${run.deadline}", receipt.monotonicTimestampMs.toString())
                return false
            }
        }
        if (run.status == RecognitionGateRunStatus.SATISFIED && run.degraded && !allowLateReceiptForActiveStage) return false
        val accepted = markSatisfied(receipt.gateId, event, nowUptimeMs)
        if (accepted) acceptedReceipts[receipt.receiptId] = receipt
        return accepted
    }

    /** Retry preserves the first request's deadline and the Attempt's accumulated wait budget. */
    @Synchronized
    fun markRetrying(
        gateId: RecognitionGateId,
        reason: RecognitionGateRetryReason,
        event: RecognitionGateEvent,
        nowUptimeMs: Long,
    ): Boolean {
        accountBlockedUnion(nowUptimeMs)
        val run = runs[gateId] ?: return orderFailure(gateId, event, nowUptimeMs, "armed Gate", "retry before arm")
        val retryEvent = "${run.spec.startEvent}:RETRY"
        if (!validateReceipt(run, event, retryEvent, nowUptimeMs)) return false
        if (run.status !in ACTIVE_STATUSES) return false
        if (!policy.mayRetry(reason)) {
            val (category, code) = when (reason) {
                RecognitionGateRetryReason.INVALID_IDENTITY,
                RecognitionGateRetryReason.INVALID_PHOTO_IDENTITY,
                RecognitionGateRetryReason.INVALID_SNAPSHOT_HASH,
                RecognitionGateRetryReason.INVALID_GEOMETRY_VERSION -> "GATE_IDENTITY_MISMATCH" to "GATE_IDENTITY_MISMATCH"
                RecognitionGateRetryReason.EVENT_SEQUENCE_OUT_OF_ORDER -> "GATE_EVENT_ORDER_INVALID" to "GATE_EVENT_ORDER_INVALID"
                RecognitionGateRetryReason.INVALID_FISH_PATH -> "NON_MODEL_GATE_FAILURE" to "FISHPATH_GEOMETRY_INVALID"
                RecognitionGateRetryReason.UNTRUSTED_MASK -> "NON_MODEL_GATE_FAILURE" to "MASK_UNTRUSTED"
                RecognitionGateRetryReason.UPSTREAM_GATE_FAILED -> "BLOCKED_BY_UPSTREAM_FAILURE" to "BLOCKED_BY_UPSTREAM_FAILURE"
                RecognitionGateRetryReason.TRANSIENT_RENDER_NOT_PRESENTED,
                RecognitionGateRetryReason.TEMPORARY_GEOMETRY_UNAVAILABLE -> error("retryable reason handled above")
            }
            failRun(gateId, run, category, code, event.eventSequence, nowUptimeMs,
                "retryable transient render or geometry issue", reason.name)
            return false
        }
        if (run.retries >= run.spec.maxRetries) {
            failRun(gateId, run, "GATE_RETRY_EXHAUSTED", run.spec.failureCode, event.eventSequence, nowUptimeMs,
                "maxRetries=${run.spec.maxRetries}", "retry ${run.retries + 1}")
            return false
        }
        run.retries += 1
        run.status = RecognitionGateRunStatus.RETRYING
        run.lastSequence = event.eventSequence
        latestSequence = maxOf(latestSequence, event.eventSequence)
        accountBlockedUnion(nowUptimeMs)
        return true
    }

    @Synchronized
    fun markFailed(
        gateId: RecognitionGateId,
        failureCode: String,
        event: RecognitionGateEvent,
        nowUptimeMs: Long,
        failureCategory: String = "NON_MODEL_GATE_FAILURE",
        failureKind: RecognitionGateFailureKind = RecognitionGateFailureKind.HARD,
    ): Boolean {
        accountBlockedUnion(nowUptimeMs)
        val run = runs[gateId] ?: return orderFailure(gateId, event, nowUptimeMs, "armed Gate", "failure before arm")
        if (!validateReceipt(run, event, "failure event", nowUptimeMs, allowEventName = true)) return false
        if (run.status !in ACTIVE_STATUSES) return false
        if (run.spec.category == RecognitionGateCategory.SOFT_VISUAL &&
            run.spec.action == RecognitionGateFailureAction.DEGRADED_SATISFY &&
            failureKind in setOf(RecognitionGateFailureKind.SOFT_TIMEOUT, RecognitionGateFailureKind.SOFT_RESOURCE_UNAVAILABLE)
        ) {
            if (awaitsRealReceipt(run.spec)) {
                return awaitReceiptInsteadOfDegrade(run, event.eventSequence, nowUptimeMs)
            }
            return markDegradedSatisfied(gateId, event.eventSequence, nowUptimeMs, failureCode, failureKind)
        }
        failRun(gateId, run, failureCategory, failureCode, event.eventSequence, nowUptimeMs,
            run.spec.successEvent, event.name)
        accountBlockedUnion(nowUptimeMs)
        return true
    }

    /** Cancelling a started Gate is terminal and blocks required downstream work. */
    @Synchronized
    fun markCancelled(gateId: RecognitionGateId, nowUptimeMs: Long, failureCode: String = "GATE_CANCELLED"): Boolean {
        accountBlockedUnion(nowUptimeMs)
        val run = runs[gateId] ?: return false
        if (run.status !in ACTIVE_STATUSES) return false
        run.status = RecognitionGateRunStatus.CANCELLED
        run.failureCode = failureCode
        val sequence = nextSequence()
        run.lastSequence = sequence
        latestSequence = sequence
        recordFailure(RecognitionFirstFailureRecord(
            activeAttemptId, gateId, "GATE_CANCELLED", failureCode, sequence, nowUptimeMs,
            "active Gate", "cancelled", downstreamOf(gateId),
        ))
        blockDescendants(gateId)
        accountBlockedUnion(nowUptimeMs)
        return true
    }

    @Synchronized
    fun evaluateTimeouts(nowUptimeMs: Long): List<RecognitionGateId> {
        accountBlockedUnion(nowUptimeMs)
        if (!visualSequenceUnlocked && !budgetExceeded &&
            blockedWaitTotalMs >= RecognitionGateDeadlinePolicyV1.MAX_NON_MODEL_BLOCKED_WAIT_PER_ATTEMPT_MS
        ) {
            budgetExceeded = true
            failGlobal(null, "NON_MODEL_GATE_WAIT_BUDGET_EXCEEDED", "NON_MODEL_GATE_WAIT_BUDGET_EXCEEDED",
                nextSequence(), nowUptimeMs, "<${RecognitionGateDeadlinePolicyV1.MAX_NON_MODEL_BLOCKED_WAIT_PER_ATTEMPT_MS}ms",
                "${blockedWaitTotalMs}ms")
            runs.values.filter { it.status in ACTIVE_STATUSES }.forEach { run ->
                run.status = RecognitionGateRunStatus.BLOCKED
                run.failureCode = "BLOCKED_BY_UPSTREAM_FAILURE"
                run.blockedBy = runs.values.filter { it.status == RecognitionGateRunStatus.FAILED }.map { it.spec.id }.toSet()
            }
        }
        val timedOut = runs.values.filter { it.status in ACTIVE_STATUSES && nowUptimeMs >= it.deadline }
            .sortedBy { it.deadline }
        timedOut.forEach { run ->
            val sequence = nextSequence()
            if (run.spec.degradeOnTimeout) {
                if (awaitsRealReceipt(run.spec)) {
                    awaitReceiptInsteadOfDegrade(run, sequence, nowUptimeMs)
                } else {
                    markDegradedSatisfied(
                        run.spec.id,
                        sequence,
                        nowUptimeMs,
                        run.spec.failureCode,
                        RecognitionGateFailureKind.SOFT_TIMEOUT,
                    )
                }
            } else {
                failRun(run.spec.id, run, "NON_MODEL_GATE_TIMEOUT", run.spec.failureCode,
                    sequence, nowUptimeMs, "deadline=${run.deadline}", "now=$nowUptimeMs",
                    terminalStatus = RecognitionGateRunStatus.EXPIRED)
            }
        }
        accountBlockedUnion(nowUptimeMs)
        return timedOut.map { it.spec.id }
    }

    @Synchronized
    fun nextDeadlineUptimeMs(): Long? {
        val nearestGate = runs.values.asSequence()
            .filter { it.status in ACTIVE_STATUSES }
            .minOfOrNull { it.deadline }
        val budgetDeadline = blockedUnionStartedAt?.takeUnless { budgetExceeded || visualSequenceUnlocked }?.let { started ->
            safeAdd(
                started,
                (RecognitionGateDeadlinePolicyV1.MAX_NON_MODEL_BLOCKED_WAIT_PER_ATTEMPT_MS - blockedWaitTotalMs)
                    .coerceAtLeast(0L),
            )
        }
        return listOfNotNull(nearestGate, budgetDeadline).minOrNull()
    }

    @Synchronized
    fun remainingTimeMs(gateId: RecognitionGateId, nowUptimeMs: Long): Long? = runs[gateId]
        ?.takeIf { it.status in ACTIVE_STATUSES }
        ?.let { (it.deadline - nowUptimeMs).coerceAtLeast(0L) }

    @Synchronized
    fun isSatisfied(gateId: RecognitionGateId): Boolean =
        runs[gateId]?.status == RecognitionGateRunStatus.SATISFIED

    /** A measured identity change invalidates the prior receipt; it never re-arms that Gate. */
    @Synchronized
    fun invalidateSatisfiedGate(
        gateId: RecognitionGateId,
        failureCode: String,
        nowUptimeMs: Long,
        expected: String,
        actual: String,
    ): Boolean {
        accountBlockedUnion(nowUptimeMs)
        val run = runs[gateId] ?: return false
        if (run.status != RecognitionGateRunStatus.SATISFIED || failureCode.isBlank()) return false
        val sequence = nextSequence()
        run.status = RecognitionGateRunStatus.FAILED
        run.failureCode = failureCode
        run.lastSequence = sequence
        latestSequence = sequence
        recordFailure(
            RecognitionFirstFailureRecord(
                activeAttemptId,
                gateId,
                "GATE_IDENTITY_MISMATCH",
                failureCode,
                sequence,
                nowUptimeMs,
                expected,
                actual,
                downstreamOf(gateId),
            ),
        )
        blockDescendants(gateId)
        accountBlockedUnion(nowUptimeMs)
        return true
    }

    @Synchronized
    fun authorizeAdvance(requiredGates: Set<RecognitionGateId>): Boolean =
        requiredGates.all { runs[it]?.status == RecognitionGateRunStatus.SATISFIED }

    /**
     * Gates that reached SATISFIED without a real producer receipt. This is the only sanctioned way
     * to tell "rendering truly completed" from "we stopped waiting for the frame". Release evidence
     * must record this set; it must never be reported as a genuine render success.
     */
    @Synchronized
    fun degradedGates(): Set<RecognitionGateId> =
        runs.filterValues { it.status == RecognitionGateRunStatus.SATISFIED && it.degraded }.keys.toSet()

    /** True when every required Gate satisfied on a real producer receipt (no degradation involved). */
    @Synchronized
    fun authorizeAdvanceStrict(requiredGates: Set<RecognitionGateId>): Boolean =
        requiredGates.all {
            val run = runs[it]
            run != null && run.status == RecognitionGateRunStatus.SATISFIED && !run.degraded
        }

    /** AUTO and model terminal state are independent inputs; toggling them never changes Gate deadlines. */
    @Synchronized
    fun setRuntimeContext(nowUptimeMs: Long, autoPlayback: Boolean = this.autoPlayback, modelRunning: Boolean = this.modelRunning) {
        accountBlockedUnion(nowUptimeMs)
        this.autoPlayback = autoPlayback
        this.modelRunning = modelRunning
        accountBlockedUnion(nowUptimeMs)
    }

    @Synchronized
    fun snapshot(nowUptimeMs: Long): RecognitionGateDeadlineSnapshot {
        accountBlockedUnion(nowUptimeMs)
        return RecognitionGateDeadlineSnapshot(
            activeAttemptId,
            runs.mapValues { (_, run) -> snapshotOf(run.spec.id, run) }.toMap(),
            blockedWaitTotalMs,
            nextDeadlineUptimeMs(),
            firstFailure,
            autoPlayback,
            modelRunning,
        )
    }

    /** Only a different Attempt may reset deadlines, retries, failure and cumulative budget. */
    @Synchronized
    fun resetForNewAttempt(newAttemptId: String, nowUptimeMs: Long): Boolean {
        require(newAttemptId.isNotBlank())
        if (newAttemptId == activeAttemptId) return false
        accountBlockedUnion(nowUptimeMs)
        activeAttemptId = newAttemptId
        runs.clear()
        acceptedReceipts.clear()
        latestSequence = 0L
        externalSequenceFloor = 0L
        blockedWaitTotalMs = 0L
        blockedUnionStartedAt = null
        visualSequenceUnlocked = false
        firstFailure = null
        failureRecords.clear()
        budgetExceeded = false
        return true
    }

    private var budgetExceeded = false
    private var externalSequenceFloor = 0L

    /** Allocates a strictly increasing sequence number ahead of internal timeout/invalidation events. */
    @Synchronized
    fun nextExternalSequence(): Long {
        val next = maxOf(latestSequence + 1L, externalSequenceFloor + 1L, 1L)
        externalSequenceFloor = next
        return next
    }

    private fun acceptIdentity(identity: RecognitionGateIdentity, gateId: RecognitionGateId, sequence: Long, now: Long): Boolean {
        if (identity.attemptId != activeAttemptId) {
            failGlobal(gateId, "GATE_IDENTITY_MISMATCH", "GATE_IDENTITY_MISMATCH", sequence, now,
                activeAttemptId, identity.attemptId)
            return false
        }
        if (sequence <= 0L || sequence < latestSequence) {
            failGlobal(gateId, "GATE_EVENT_ORDER_INVALID", "GATE_EVENT_ORDER_INVALID", sequence, now,
                "eventSequence >= $latestSequence", sequence.toString())
            return false
        }
        return true
    }

    private fun parentState(parent: RecognitionGateId): RecognitionGateParentState {
        if (policy.specs[parent] == null) return RecognitionGateParentState.PARENT_NOT_REGISTERED
        val run = runs[parent] ?: return RecognitionGateParentState.PARENT_NOT_ARMED
        return when (run.status) {
            RecognitionGateRunStatus.WAITING -> RecognitionGateParentState.PARENT_WAITING
            RecognitionGateRunStatus.RETRYING -> RecognitionGateParentState.PARENT_RETRYING
            RecognitionGateRunStatus.SATISFIED -> RecognitionGateParentState.PARENT_SATISFIED
            RecognitionGateRunStatus.FAILED -> RecognitionGateParentState.PARENT_FAILED
            RecognitionGateRunStatus.EXPIRED -> RecognitionGateParentState.PARENT_EXPIRED
            RecognitionGateRunStatus.CANCELLED -> RecognitionGateParentState.PARENT_CANCELLED
            RecognitionGateRunStatus.BLOCKED -> RecognitionGateParentState.PARENT_BLOCKED
        }
    }

    private fun isTerminalParentFailure(state: RecognitionGateParentState): Boolean = state in setOf(
        RecognitionGateParentState.PARENT_FAILED,
        RecognitionGateParentState.PARENT_EXPIRED,
        RecognitionGateParentState.PARENT_CANCELLED,
        RecognitionGateParentState.PARENT_BLOCKED,
    )

    private fun recordFailure(record: RecognitionFirstFailureRecord) {
        if (failureRecords.none {
                it.attemptId == record.attemptId && it.gateId == record.gateId &&
                    it.eventSequence == record.eventSequence && it.failureCode == record.failureCode
            }
        ) failureRecords += record
        if (firstFailure == null) firstFailure = record
    }

    private fun validateReceipt(
        run: GateRun,
        event: RecognitionGateEvent,
        expectedName: String,
        now: Long,
        allowEventName: Boolean = false,
    ): Boolean {
        if (event.identity.attemptId != activeAttemptId || !samePinnedIdentity(run.identity, event.identity)) {
            failRun(run.spec.id, run, "GATE_IDENTITY_MISMATCH", "GATE_IDENTITY_MISMATCH", event.eventSequence,
                now, run.identity.toString(), event.identity.toString())
            return false
        }
        if (event.eventSequence <= run.lastSequence || event.eventSequence < latestSequence) {
            failRun(run.spec.id, run, "GATE_EVENT_ORDER_INVALID", "GATE_EVENT_ORDER_INVALID", event.eventSequence,
                now, "> ${maxOf(run.lastSequence, latestSequence)}", event.eventSequence.toString())
            return false
        }
        if (!allowEventName && event.name != expectedName) {
            failRun(run.spec.id, run, "GATE_EVENT_ORDER_INVALID", "GATE_EVENT_ORDER_INVALID", event.eventSequence,
                now, expectedName, event.name)
            return false
        }
        run.identity = pinIdentity(run.identity, event.identity)
        return true
    }

    private fun samePinnedIdentity(expected: RecognitionGateIdentity, actual: RecognitionGateIdentity): Boolean =
        expected.attemptId == actual.attemptId &&
            (expected.photoIdentityHash == null || expected.photoIdentityHash == actual.photoIdentityHash) &&
            (expected.snapshotId == null || expected.snapshotId == actual.snapshotId) &&
            (expected.snapshotContentHash == null || expected.snapshotContentHash == actual.snapshotContentHash) &&
            (expected.geometryVersion == null || expected.geometryVersion == actual.geometryVersion) &&
            (expected.recognitionSessionId == null || expected.recognitionSessionId == actual.recognitionSessionId) &&
            (expected.photoId == null || expected.photoId == actual.photoId) &&
            (expected.viewportIdentity == null || expected.viewportIdentity == actual.viewportIdentity)

    private fun pinIdentity(
        expected: RecognitionGateIdentity,
        actual: RecognitionGateIdentity,
    ): RecognitionGateIdentity = expected.copy(
        photoIdentityHash = expected.photoIdentityHash ?: actual.photoIdentityHash,
        snapshotId = expected.snapshotId ?: actual.snapshotId,
        snapshotContentHash = expected.snapshotContentHash ?: actual.snapshotContentHash,
        geometryVersion = expected.geometryVersion ?: actual.geometryVersion,
        recognitionSessionId = expected.recognitionSessionId ?: actual.recognitionSessionId,
        photoId = expected.photoId ?: actual.photoId,
        viewportIdentity = expected.viewportIdentity ?: actual.viewportIdentity,
    )

    private fun orderFailure(gateId: RecognitionGateId, event: RecognitionGateEvent, now: Long, expected: String, actual: String): Boolean {
        failGlobal(gateId, "GATE_EVENT_ORDER_INVALID", "GATE_EVENT_ORDER_INVALID", event.eventSequence, now, expected, actual)
        return false
    }

    private fun failRun(
        gateId: RecognitionGateId,
        run: GateRun,
        category: String,
        code: String,
        sequence: Long,
        now: Long,
        expected: String,
        actual: String,
        terminalStatus: RecognitionGateRunStatus = RecognitionGateRunStatus.FAILED,
    ) {
        if (run.status !in ACTIVE_STATUSES) return
        run.status = terminalStatus
        run.failureCode = code
        run.lastSequence = sequence
        latestSequence = maxOf(latestSequence, sequence)
        val descendants = downstreamOf(gateId)
        if (run.spec.action != RecognitionGateFailureAction.EVIDENCE_ONLY) {
            recordFailure(RecognitionFirstFailureRecord(
                activeAttemptId, gateId, category, code, sequence, now, expected, actual, descendants,
            ))
            blockDescendants(gateId)
        }
    }

    private fun failGlobal(
        gateId: RecognitionGateId?,
        category: String,
        code: String,
        sequence: Long,
        now: Long,
        expected: String,
        actual: String,
    ) {
        latestSequence = maxOf(latestSequence, sequence)
        recordFailure(RecognitionFirstFailureRecord(
            activeAttemptId, gateId, category, code, sequence, now, expected, actual,
            gateId?.let(::downstreamOf) ?: emptySet(),
        ))
        if (gateId != null) runs[gateId]?.let { run ->
            run.status = RecognitionGateRunStatus.FAILED
            run.failureCode = code
            blockDescendants(gateId)
        }
    }

    private fun blockDescendants(failedId: RecognitionGateId) {
        // A child with an any-of parent group is blocked only after every alternative has
        // reached a terminal failure. Keep earlier failures in the closure so the second
        // failing alternative can close the branch.
        val failedParents = runs.values
            .filter { it.status in TERMINAL_FAILURE_STATUSES }
            .mapTo(mutableSetOf()) { it.spec.id }
            .apply { add(failedId) }
        var changed: Boolean
        do {
            changed = false
            runs.values.forEach { candidate ->
                val requiredFailed = candidate.spec.dependsOn.any { it in failedParents }
                val alternativesAllFailed = candidate.spec.anyOfDependencies.any { alternatives ->
                    alternatives.all { it in failedParents }
                }
                if (candidate.status in ACTIVE_STATUSES && (requiredFailed || alternativesAllFailed)) {
                    candidate.status = RecognitionGateRunStatus.BLOCKED
                    candidate.failureCode = "BLOCKED_BY_UPSTREAM_FAILURE"
                    candidate.blockedBy = (candidate.spec.dependsOn.intersect(failedParents) +
                        candidate.spec.anyOfDependencies.filter { group -> group.all { it in failedParents } }.flatten())
                    if (failedParents.add(candidate.spec.id)) changed = true
                }
            }
        } while (changed)
    }

    private fun downstreamOf(gateId: RecognitionGateId): Set<RecognitionGateId> {
        val failedParents = runs.values
            .filter { it.status in TERMINAL_FAILURE_STATUSES }
            .mapTo(mutableSetOf()) { it.spec.id }
            .apply { add(gateId) }
        val result = linkedSetOf<RecognitionGateId>()
        var changed: Boolean
        do {
            changed = false
            policy.specs.values.forEach { spec ->
                if (spec.id in failedParents || runs[spec.id]?.status == RecognitionGateRunStatus.SATISFIED) return@forEach
                val requiredFailed = spec.dependsOn.any { it in failedParents }
                val alternativesAllFailed = spec.anyOfDependencies.any { group -> group.all { it in failedParents } }
                if (requiredFailed || alternativesAllFailed) {
                    result += spec.id
                    if (failedParents.add(spec.id)) changed = true
                }
            }
        } while (changed)
        return result
    }

    private fun accountBlockedUnion(now: Long) {
        if (now < 0L) return
        val shouldCount = !visualSequenceUnlocked && autoPlayback && !modelRunning && runs.values.any {
            it.spec.countsTowardAttemptBudget && it.blocksAutoPlayback && it.status in ACTIVE_STATUSES
        }
        val started = blockedUnionStartedAt
        if (started != null) {
            if (now >= started) blockedWaitTotalMs = safeAdd(blockedWaitTotalMs, now - started)
            blockedUnionStartedAt = null
        }
        if (shouldCount) blockedUnionStartedAt = now
    }

    private fun snapshotOf(id: RecognitionGateId, run: GateRun) = RecognitionGateRunSnapshot(
        id, run.status, run.identity, run.startedAt, run.deadline, run.retries,
        run.lastSequence, run.blocksAutoPlayback, run.failureCode, run.blockedBy.toSet(), run.parentStates.toMap(),
        run.degraded, if (run.degraded) run.degradedReason else null,
    )

    private fun nextEvent(name: String, identity: RecognitionGateIdentity) = RecognitionGateEvent(name, nextSequence(), identity)
    private fun nextSequence(): Long = maxOf(latestSequence + 1L, 1L)
    private fun safeDeadline(start: Long, duration: Long): Long = safeAdd(start, duration)
    private fun safeAdd(left: Long, right: Long): Long =
        if (right > 0L && left > Long.MAX_VALUE - right) Long.MAX_VALUE else left + right

    private companion object {
        val AWAIT_REAL_RECEIPT_GATES = setOf(
            RecognitionGateId.GLYPH_PATH,
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            RecognitionGateId.NATIVE_NAME_PRESENTATION,
            RecognitionGateId.RETURN_RENDER,
            RecognitionGateId.FISH_GOLD_RENDER,
            RecognitionGateId.RESIDUE_SETTLE_RENDER,
        )
        val ACTIVE_STATUSES = setOf(RecognitionGateRunStatus.WAITING, RecognitionGateRunStatus.RETRYING)
        val TERMINAL_FAILURE_STATUSES = setOf(
            RecognitionGateRunStatus.FAILED,
            RecognitionGateRunStatus.EXPIRED,
            RecognitionGateRunStatus.CANCELLED,
            RecognitionGateRunStatus.BLOCKED,
        )
    }
}
