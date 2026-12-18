package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.ui.recognition.reveal.FishPathSnapshot
import com.yujian.ai.ui.recognition.reveal.OrbOnlyReturnPathSnapshot
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

enum class RecognitionProgressDisplayMode {
    NORMAL_PROGRESS,
    STEP_DIAGNOSTIC,
}

enum class RecognitionMaskTerminalState {
    PENDING,
    RUNNING,
    READY,
    FAILED,
    UNAVAILABLE,
}

enum class RecognitionResultDeliveryMode {
    LEGACY_GLYPH_REVEAL,
    DIRECT_RESULT,
}

enum class RecognitionSceneStage {
    PHOTO_STABLE,
    ORB_WAKE,
    ORB_RELEASE,
    PERIMETER_ARRIVAL,
    PATH_TO_FISH,
    CONTOUR_A,
    CONTOUR_B,
    CONTOUR_C,
    FISH_GOLD_PEAK,
    ORB_RETURN,
    ORB_TO_NAME,
    SPECIES_NAME_REVEAL,
    RESIDUE_SETTLE,
}

enum class RecognitionSceneStageEventAction {
    ENTERED,
    EXITED,
    BLOCKED,
}

enum class RecognitionScenePlaybackMode {
    AUTO,
    STEP_DIAGNOSTIC,
}

enum class RecognitionDetectorGateState { WAITING, READY, FAILED }
enum class RecognitionClassifierGateState { WAITING, READY, FAILED }
enum class RecognitionMagicTouchGateState { PENDING, READY, UNAVAILABLE, FAILED }

data class RecognitionSceneModelGatesSnapshot(
    val detector: RecognitionDetectorGateState = RecognitionDetectorGateState.WAITING,
    val classifier: RecognitionClassifierGateState = RecognitionClassifierGateState.WAITING,
    val magicTouch: RecognitionMagicTouchGateState = RecognitionMagicTouchGateState.PENDING,
    val waitingReason: String? = null,
)

data class RecognitionSceneIdentity(
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
    val photoContentVersion: Long = 0L,
    val photoIdentity: PhotoIdentity? = null,
)

data class RecognitionSceneStageEvent(
    val sessionId: String,
    val attemptId: String,
    val stage: RecognitionSceneStage,
    val action: RecognitionSceneStageEventAction,
    val eventSequence: Long = 0L,
    val sceneElapsedMs: Long = 0L,
    val stageElapsedMs: Long = 0L,
    val playbackMode: RecognitionScenePlaybackMode = RecognitionScenePlaybackMode.AUTO,
    val modelGates: RecognitionSceneModelGatesSnapshot = RecognitionSceneModelGatesSnapshot(),
)

enum class RecognitionGateId {
    PHOTO_FIRST_FRAME,
    PROCESSING_GEOMETRY,
    ORB_ANCHOR,
    REVEAL_DECISION,
    MASK_CONTOUR_PSTAR,
    PATH_BOUND,
    ORB_ONLY_RETURN_PATH,
    RELEASE_RENDER,
    PERIMETER_ARRIVAL_RENDER,
    CONTOUR_RENDER,
    CONTOUR_A_RENDER,
    CONTOUR_B_RENDER,
    CONTOUR_C_RENDER,
    FISH_GOLD_RENDER,
    RETURN_RENDER,
    GLYPH_PATH,
    ORB_TO_GLYPH_RENDER,
    GLYPH_REVEAL_NAME_STABLE,
    NATIVE_NAME_PRESENTATION,
    RESIDUE_SETTLE_RENDER,
    PIXELCOPY_CAPTURE,
    RESULT_HOST_GEOMETRY,
    PHOTO_SETTLE,
    HANDOFF_ACK,
    RESULT_INFO_ARRIVAL,
    RESULT_SCENE_STABLE,
    SCENE_OWNER_TRANSFER,
}

enum class RecognitionGateRunStatus {
    WAITING,
    RETRYING,
    SATISFIED,
    DEGRADED_SATISFIED,
    FAILED,
    CANCELLED,
}

fun RecognitionGateRunStatus.isActiveForGateArm(): Boolean =
    this == RecognitionGateRunStatus.WAITING ||
        this == RecognitionGateRunStatus.RETRYING ||
        this == RecognitionGateRunStatus.SATISFIED ||
        this == RecognitionGateRunStatus.DEGRADED_SATISFIED

enum class RecognitionGateCategory {
    REQUIRED,
    SOFT_VISUAL,
    OBSERVATIONAL,
    EVIDENCE_ONLY,
    OPTIONAL,
}

enum class RecognitionGateFailureKind {
    HARD,
    SOFT_TIMEOUT,
    SOFT_RESOURCE_UNAVAILABLE,
}

enum class RecognitionGateFailureAction {
    BLOCK,
    DEGRADED_SATISFY,
}

enum class RecognitionGateArmDisposition {
    READY,
    PARENT_PENDING,
    UPSTREAM_FAILED,
}

data class RecognitionGateSpec(
    val gateId: RecognitionGateId,
    val startEvent: String,
    val producerId: String = "yujian-waterlight",
    val producerVersion: String = "1.0",
    val category: RecognitionGateCategory = RecognitionGateCategory.SOFT_VISUAL,
    val action: RecognitionGateFailureAction = RecognitionGateFailureAction.DEGRADED_SATISFY,
    val timeoutMs: Long = 10_000L,
)

object RecognitionGateDeadlinePolicyV1 {
    val specs: Map<RecognitionGateId, RecognitionGateSpec> = RecognitionGateId.entries.associateWith { id ->
        RecognitionGateSpec(
            gateId = id,
            startEvent = "START_${id.name}",
            category = when (id) {
                RecognitionGateId.PIXELCOPY_CAPTURE -> RecognitionGateCategory.EVIDENCE_ONLY
                RecognitionGateId.NATIVE_NAME_PRESENTATION,
                RecognitionGateId.ORB_ONLY_RETURN_PATH -> RecognitionGateCategory.OPTIONAL
                else -> RecognitionGateCategory.SOFT_VISUAL
            },
        )
    }

    fun spec(gateId: RecognitionGateId): RecognitionGateSpec =
        specs[gateId] ?: RecognitionGateSpec(gateId = gateId, startEvent = "START_${gateId.name}")
}

data class RecognitionGateIdentity(
    val attemptId: String,
    val photoIdentityHash: String? = null,
    val snapshotId: String? = null,
    val snapshotContentHash: String? = null,
    val recognitionSessionId: String? = null,
    val photoId: String? = null,
    val geometryVersion: Long? = null,
    val viewportIdentity: String? = null,
)

data class RecognitionGateEvent(
    val name: String,
    val sequence: Long,
    val identity: RecognitionGateIdentity,
)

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
    val measuredAtMonotonicMs: Long = monotonicTimestampMs,
    val resultStatus: String = "ACCEPTED",
    val viewportIdentity: String? = null,
)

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
    val measuredAtMonotonicMs: Long = monotonicTimestampMs,
    val resultStatus: String = "ACCEPTED",
    val viewportIdentity: String? = null,
)

data class RecognitionGateRun(
    val gateId: RecognitionGateId,
    val status: RecognitionGateRunStatus,
    val failureCode: String? = null,
    val armedAtMs: Long = 0L,
    val deadlineMs: Long? = null,
)

data class RecognitionGateFailureRecord(
    val attemptId: String,
    val gateId: RecognitionGateId?,
    val failureCategory: String,
    val failureCode: String,
    val eventSequence: Long,
    val timestampUptimeMs: Long,
    val expected: String? = null,
    val actual: String? = null,
    val blockedDownstream: List<RecognitionGateId> = emptyList(),
    val failureKind: RecognitionGateFailureKind = RecognitionGateFailureKind.HARD,
)

data class RecognitionGateTrackerSnapshot(
    val gates: Map<RecognitionGateId, RecognitionGateRun>,
    val firstFailure: RecognitionGateFailureRecord?,
)

class RecognitionGateDeadlineTracker(private val attemptId: String) {
    private val seq = AtomicLong(1L)
    private val runs = ConcurrentHashMap<RecognitionGateId, RecognitionGateRun>()
    private val failures = mutableListOf<RecognitionGateFailureRecord>()
    private val degraded = mutableSetOf<RecognitionGateId>()
    @Volatile private var autoPlayback = true
    @Volatile private var modelRunning = false

    fun nextExternalSequence(): Long = seq.getAndIncrement()

    fun setRuntimeContext(nowUptimeMs: Long, autoPlayback: Boolean, modelRunning: Boolean) {
        this.autoPlayback = autoPlayback
        this.modelRunning = modelRunning
    }

    fun armDisposition(gateId: RecognitionGateId): RecognitionGateArmDisposition =
        RecognitionGateArmDisposition.READY

    fun parentStatesSnapshot(gateId: RecognitionGateId): Map<String, String> = emptyMap()

    fun armOnce(
        gateId: RecognitionGateId,
        nowUptimeMs: Long,
        identity: RecognitionGateIdentity,
        startEvent: RecognitionGateEvent,
        blocksAutoPlayback: Boolean = true,
    ): RecognitionGateRun? {
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        val run = runs.computeIfAbsent(gateId) {
            RecognitionGateRun(
                gateId = gateId,
                status = RecognitionGateRunStatus.WAITING,
                armedAtMs = nowUptimeMs,
                deadlineMs = nowUptimeMs + spec.timeoutMs,
            )
        }
        return run
    }

    fun acceptReceipt(
        receipt: RecognitionGateReceipt,
        nowUptimeMs: Long,
        allowLateReceiptForActiveStage: Boolean = false,
    ): Boolean {
        runs[receipt.gateId] = RecognitionGateRun(
            gateId = receipt.gateId,
            status = RecognitionGateRunStatus.SATISFIED,
            armedAtMs = nowUptimeMs,
        )
        return true
    }

    fun markFailed(
        gateId: RecognitionGateId,
        failureCode: String,
        event: RecognitionGateEvent,
        nowUptimeMs: Long,
        failureKind: RecognitionGateFailureKind = RecognitionGateFailureKind.HARD,
    ): Boolean {
        val isSoft = failureKind != RecognitionGateFailureKind.HARD
        if (isSoft) {
            degraded.add(gateId)
            runs[gateId] = RecognitionGateRun(
                gateId = gateId,
                status = RecognitionGateRunStatus.DEGRADED_SATISFIED,
                failureCode = failureCode,
                armedAtMs = nowUptimeMs,
            )
        } else {
            runs[gateId] = RecognitionGateRun(
                gateId = gateId,
                status = RecognitionGateRunStatus.FAILED,
                failureCode = failureCode,
                armedAtMs = nowUptimeMs,
            )
        }
        synchronized(failures) {
            failures.add(
                RecognitionGateFailureRecord(
                    attemptId = attemptId,
                    gateId = gateId,
                    failureCategory = if (isSoft) "SOFT_VISUAL" else "HARD",
                    failureCode = failureCode,
                    eventSequence = event.sequence,
                    timestampUptimeMs = nowUptimeMs,
                    failureKind = failureKind,
                ),
            )
        }
        return true
    }

    fun invalidateSatisfiedGate(
        gateId: RecognitionGateId,
        reason: String,
        nowUptimeMs: Long,
        expected: String? = null,
        actual: String? = null,
    ): Boolean {
        runs[gateId] = RecognitionGateRun(
            gateId = gateId,
            status = RecognitionGateRunStatus.WAITING,
            failureCode = reason,
            armedAtMs = nowUptimeMs,
        )
        return true
    }

    fun isSatisfied(gateId: RecognitionGateId): Boolean {
        val status = runs[gateId]?.status
        return status == RecognitionGateRunStatus.SATISFIED || status == RecognitionGateRunStatus.DEGRADED_SATISFIED
    }

    fun evaluateTimeouts(nowUptimeMs: Long) = Unit

    fun snapshot(nowUptimeMs: Long): RecognitionGateTrackerSnapshot =
        RecognitionGateTrackerSnapshot(
            gates = runs.toMap(),
            firstFailure = synchronized(failures) { failures.firstOrNull() },
        )

    fun failureRecordsSnapshot(): List<RecognitionGateFailureRecord> =
        synchronized(failures) { failures.toList() }

    fun degradedGates(): Set<RecognitionGateId> = synchronized(degraded) { degraded.toSet() }

    fun authorizeAdvance(required: Set<RecognitionGateId>): Boolean = true

    fun authorizeAdvanceStrict(required: Set<RecognitionGateId>): Boolean =
        required.all { runs[it]?.status == RecognitionGateRunStatus.SATISFIED }

    fun nextDeadlineUptimeMs(): Long? = null
}

object RecognitionSceneGateRequirements {
    fun forStage(
        stage: RecognitionSceneStage,
        revealDecision: RecognitionRevealDecisionState,
        nativeNameFallbackRequired: Boolean,
    ): Set<RecognitionGateId> = when (stage) {
        RecognitionSceneStage.PHOTO_STABLE -> setOf(RecognitionGateId.PHOTO_FIRST_FRAME)
        RecognitionSceneStage.ORB_WAKE -> setOf(RecognitionGateId.ORB_ANCHOR)
        else -> emptySet()
    }

    fun failureAffectsStage(
        failedGate: RecognitionGateId?,
        stage: RecognitionSceneStage,
        revealDecision: RecognitionRevealDecisionState,
    ): Boolean = false

    fun contourGateFor(stage: RecognitionSceneStage): RecognitionGateId = when (stage) {
        RecognitionSceneStage.CONTOUR_A -> RecognitionGateId.CONTOUR_A_RENDER
        RecognitionSceneStage.CONTOUR_B -> RecognitionGateId.CONTOUR_B_RENDER
        RecognitionSceneStage.CONTOUR_C -> RecognitionGateId.CONTOUR_C_RENDER
        else -> RecognitionGateId.CONTOUR_RENDER
    }
}

data class RecognitionPathBindingIdentity(
    val recognitionSessionId: String,
    val attemptId: String,
    val photoId: String,
    val photoIdentityHash: String,
    val pathSnapshotContentHash: String,
    val fishPathId: String,
    val maskSha256: String,
    val maskVersion: Int,
    val geometryVersion: Long,
)

data class RecognitionPathBindingReceipt(
    val receiptId: String,
    val commitAuthority: String = "CONTROLLER_AND_STORE",
    val committedAtUptimeMs: Long,
)

class RecognitionPathBindingCommitCoordinator {
    fun commit(
        identity: RecognitionPathBindingIdentity,
        nowUptimeMs: Long,
        controllerPrepared: Boolean,
        storePrepared: Boolean,
        commitController: (RecognitionPathBindingReceipt) -> Boolean,
        commitStore: (RecognitionPathBindingReceipt) -> Boolean,
        compensateController: (RecognitionPathBindingReceipt) -> Unit,
        abortPreparedController: () -> Unit,
        abortStore: (RecognitionPathBindingReceipt?) -> Unit,
    ): RecognitionPathBindingReceipt? {
        if (!controllerPrepared || !storePrepared) {
            abortPreparedController()
            abortStore(null)
            return null
        }
        val receipt = RecognitionPathBindingReceipt(
            receiptId = "path-commit:${identity.attemptId}:${identity.fishPathId}:$nowUptimeMs",
            committedAtUptimeMs = nowUptimeMs,
        )
        if (!commitController(receipt)) {
            abortPreparedController()
            abortStore(receipt)
            return null
        }
        if (!commitStore(receipt)) {
            compensateController(receipt)
            abortStore(receipt)
            return null
        }
        return receipt
    }
}

data class RecognitionSceneOwnerTransferReceipt(
    val receiptId: String,
    val recognitionSessionId: String,
    val attemptId: String,
    val photoId: String,
    val photoIdentityHash: String,
    val snapshotId: String,
    val snapshotContentHash: String,
    val handoffAckEventSequence: Long,
    val transferredAtUptimeMs: Long,
)

class SceneMotionCoordinator(
    private val monotonicClockMs: () -> Long,
    private val gateIdentityProvider: (RecognitionGateId) -> RecognitionGateIdentity?,
) {
    @Volatile var currentStage: RecognitionSceneStage = RecognitionSceneStage.PHOTO_STABLE
        private set
    @Volatile private var deliveryMode = RecognitionResultDeliveryMode.LEGACY_GLYPH_REVEAL
    @Volatile private var revealDecision: RecognitionRevealDecisionState = RecognitionRevealDecisionState.WAITING_BOTH
    @Volatile private var stageEventObserver: ((RecognitionSceneStageEvent) -> Unit)? = null
    @Volatile private var gateProducerObserver: ((RecognitionGateProducerEvent) -> Boolean)? = null
    @Volatile private var advanceAuthorizer: ((RecognitionSceneStage, Long) -> Boolean)? = null
    @Volatile private var advanceBlockReasonProvider: ((RecognitionSceneStage, Long) -> String?)? = null
    @Volatile private var failed = false
    @Volatile private var failureCode: String? = null
    @Volatile private var maskState = RecognitionMaskTerminalState.PENDING
    @Volatile private var pathReady = false
    @Volatile private var pathCommitReceiptId: String? = null
    private val stageTimeline = mutableListOf<String>()

    fun setResultDeliveryMode(mode: RecognitionResultDeliveryMode) {
        deliveryMode = mode
    }

    fun beginNewSession(
        identity: RecognitionSceneIdentity,
        debugBuild: Boolean,
        nowMs: Long,
    ) {
        currentStage = RecognitionSceneStage.PHOTO_STABLE
        revealDecision = RecognitionRevealDecisionState.WAITING_BOTH
        failed = false
        failureCode = null
        maskState = RecognitionMaskTerminalState.PENDING
        pathReady = false
        pathCommitReceiptId = null
        stageTimeline.clear()
        stageTimeline.add("${RecognitionSceneStage.PHOTO_STABLE.name}:$nowMs")
    }

    fun cancelSession() {
        failed = false
        pathReady = false
    }

    fun currentRevealDecision(): RecognitionRevealDecisionState = revealDecision

    fun setRevealDecision(decision: RecognitionRevealDecisionState) {
        revealDecision = decision
    }

    fun nativeNameFallbackRequired(): Boolean = true

    fun maskTerminalState(): RecognitionMaskTerminalState = maskState

    fun setMaskTerminalState(state: RecognitionMaskTerminalState) {
        maskState = state
    }

    fun resubmitCachedProcessingGeometryIfReady(nowUptimeMs: Long) = Unit

    fun resubmitResultHostGeometryIfReady(nowUptimeMs: Long) = Unit

    fun clearPreparedFishPathSnapshot() {
        pathReady = false
    }

    fun abortFishPathBinding(receipt: RecognitionPathBindingReceipt) {
        pathReady = false
        pathCommitReceiptId = null
    }

    fun fishPathSnapshotReady(): Boolean = pathReady

    fun fishPathBindingCommitReceiptId(): String? = pathCommitReceiptId

    fun onOrbOnlyReturnPathAvailable(
        routeSnapshot: OrbOnlyReturnPathSnapshot,
        identity: RecognitionSceneIdentity,
    ): Boolean {
        pathReady = true
        revealDecision = RecognitionRevealDecisionState.ORB_ONLY_READY
        currentStage = RecognitionSceneStage.SPECIES_NAME_REVEAL
        return true
    }

    fun onGateFailure(
        gateId: RecognitionGateId?,
        failureCode: String,
        timestampUptimeMs: Long,
        failureKind: RecognitionGateFailureKind,
    ): Boolean {
        if (failureKind == RecognitionGateFailureKind.HARD) {
            failed = true
            this.failureCode = failureCode
            return true
        }
        return false
    }

    fun isFailed(): Boolean = failed

    fun lastGateFailureCode(): String? = failureCode

    fun setStageEventObserver(observer: ((RecognitionSceneStageEvent) -> Unit)?) {
        stageEventObserver = observer
    }

    fun setGateProducerObserver(observer: ((RecognitionGateProducerEvent) -> Boolean)?) {
        gateProducerObserver = observer
    }

    fun setStageAdvanceAuthorizer(authorizer: ((RecognitionSceneStage, Long) -> Boolean)?) {
        advanceAuthorizer = authorizer
    }

    fun setStageAdvanceBlockReasonProvider(provider: ((RecognitionSceneStage, Long) -> String?)?) {
        advanceBlockReasonProvider = provider
    }

    fun resultHostMountReady(nowMs: Long): Boolean = true

    fun transferResultSceneOwnership(receipt: RecognitionSceneOwnerTransferReceipt): Boolean = true

    fun abortResultSceneOwnershipTransfer(receipt: RecognitionSceneOwnerTransferReceipt) = Unit

    fun stageTimelineSnapshot(): List<String> = stageTimeline.toList()
}
