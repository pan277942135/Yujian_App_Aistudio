package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.ai.RecognitionPhase
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadinessContract
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphSurfaceProofReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionNamePresentationMode
import com.yujian.ai.ui.recognition.reveal.RecognitionNativeNameRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionBusinessResultStableContract
import com.yujian.ai.ui.recognition.reveal.RecognitionResultDeliveryOutcome
import com.yujian.ai.ui.recognition.reveal.RecognitionOrbCoreDissolveContract
import com.yujian.ai.ui.recognition.reveal.RecognitionOrbCoreDissolveReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffContract
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultInfoRenderContract
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderContract
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_CONSUMER
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionGate
import java.security.MessageDigest

enum class EnergyEventRejectionReason {
    EVENT_CONTRACT_INVALID,
    EVENT_STAGE_MISMATCH,
    EVENT_SEQUENCE_MISMATCH,
    EVENT_TIMESTAMP_MISMATCH,
    EVENT_GEOMETRY_MISMATCH,
    EVENT_PATH_PENDING,
    EVENT_PATH_INVALID,
    EVENT_MASK_IDENTITY_MISMATCH,
    EVENT_PSTAR_BIND_MISMATCH,
    EVENT_DUPLICATE,
    EVENT_NOT_AT_STAGE_COMPLETION,
    EVENT_IDENTITY_MISMATCH,
    EVENT_INVALID,
    EVENT_RETURN_RENDER_RECEIPT_MISSING,
    EVENT_RETURN_RENDER_RECEIPT_PENDING,
    EVENT_RETURN_RENDER_RECEIPT_QUEUE_FULL,
    EVENT_RETURN_RENDER_RECEIPT_MISMATCH,
    EVENT_ATTEMPT_TERMINAL,
}

enum class RecognitionSceneStageOutcome {
    PENDING,
    RUNNING,
    COMPLETED,
    DEGRADED_TIMEOUT,
    DEGRADED_RESOURCE_UNAVAILABLE,
    FAILED,
    CANCELLED_BY_USER,
}

data class EnergyEventAcceptanceResult(
    val accepted: Boolean,
    val rejectionReason: EnergyEventRejectionReason? = null,
)

data class EnergyEventRejectionDiagnostic(
    val event: EnergyEvent,
    val reason: EnergyEventRejectionReason,
    val stageProgress: Float,
    val modelGates: RecognitionSceneModelGates,
)

enum class RecognitionMaskTerminalState {
    PENDING,
    RUNNING,
    READY_TRUSTED,
    READY_UNTRUSTED,
    FAILED,
    TIMED_OUT,
    CANCELLED,
}

data class RecognitionFishStabilitySnapshot(
    val startedAtMs: Long?,
    val completedAtMs: Long?,
    val resetCount: Int,
    val signature: String?,
    val requiredDurationMs: Long,
) {
    val stable: Boolean get() = startedAtMs != null && completedAtMs != null
}

/**
 * The single owner of scene stage, stage-local time, playback controls and model/geometry gates.
 * Screens and renderers only sample frames from this controller; none of them infer a production
 * stage from an absolute elapsed timestamp.
 */
class RecognitionSceneAnimationController(
    private val minVisibleMs: Map<RecognitionSceneStage, Long> = DEFAULT_MIN_VISIBLE_MS,
    private val monotonicClockMs: (() -> Long)? = null,
    /**
     * Same identity source the Gate control plane pins when it arms a Gate. Producer receipts quote
     * these fields verbatim, so a Gate armed with a committed Result snapshot identity can still be
     * satisfied by this controller. Null keeps the previous behavior (no snapshot dimension).
     */
    private val gateIdentityProvider: ((RecognitionGateId) -> RecognitionGateIdentity?)? = null,
) {
    var mode: ScenePlaybackMode = ScenePlaybackMode.AUTO
        private set
    var paused: Boolean = false
        private set
    var currentStage: RecognitionSceneStage = RecognitionSceneStage.PHOTO_STABLE
        private set
    var previewCompleted: Boolean = false
        private set

    /**
     * DIRECT_RESULT_MODE_V1 holds the scene at ORB_RETURN so the Result handoff (already keyed off
     * ORB_RETURN by both the production controller and resultVisualReady) fires without entering
     * the orb-disassembly / particle-glyph reveal stages. Defaults to LEGACY to preserve the
     * historical 13-stage contract and AI-Orb-Demo integration.
     */
    var resultDeliveryMode: RecognitionResultDeliveryMode = RecognitionResultDeliveryMode.LEGACY_GLYPH_REVEAL
        private set

    fun setResultDeliveryMode(mode: RecognitionResultDeliveryMode) {
        resultDeliveryMode = mode
    }

    private var identity: RecognitionSceneIdentity? = null
    private var photoFirstFrameCommitted = false
    private var photoFirstFrameReceiptAccepted = false
    private var firstFrameCommittedTimestampMs: Long? = null
    private var sceneStartedAtMs = UNSET
    private var sceneElapsedBeforePauseMs = 0L
    private var sceneClockStartedAtMs: Long? = null
    private var stageStartedAtMs = UNSET
    private var stageElapsedBeforePauseMs = 0L
    private var previewStartedAtMs: Long? = null
    private var previewElapsedBeforePauseMs = 0L
    private var diagnosticAuto = false
    private var autoElapsedBeforePauseMs = 0L
    private var autoStartedAtMs: Long? = null
    private var resultGeometryVersions: Set<Long> = emptySet()
    private var eventSequence = 0L
    private var lastAcceptedEventSequence = 0L
    private var lastAcceptedEventTimestampMs = 0L
    private val acceptedEnergyEvents = mutableSetOf<String>()
    private val acceptedEnergyEventTrace = mutableListOf<EnergyEvent>()
    private val pendingEnergyPathRenderReceipts = linkedMapOf<String, Pair<EnergyEvent, RecognitionEnergyPathRenderReceipt>>()
    private val pendingReturnEnergyEvents = linkedMapOf<String, Pair<RecognitionSceneFrame, EnergyEvent>>()
    private val completedEnergyPathRenderEventIds = mutableSetOf<String>()
    private val acceptedResultHandoffEvents = mutableListOf<RecognitionResultHandoffEvent>()
    private val completedResultHandoffSubstages = mutableSetOf<ResultHandoffSubstage>()
    private var acceptedNamePresentationMode: RecognitionNamePresentationMode? = null
    private var acceptedNativeNameRenderReceipt: RecognitionNativeNameRenderReceipt? = null
    private var resultDeliveryOutcome = RecognitionResultDeliveryOutcome.IN_PROGRESS
    private var lastResultHandoffEventSequence = 0L
    private var lastResultHandoffTimestampMs = 0L
    private val stageTimeline = mutableListOf<RecognitionSceneStageTraceEntry>()
    private var stageGateWaitStartedAtMs: Long? = null
    private var stageGateWaitReason: String? = null
    private val stageOutcomes = RecognitionSceneStage.entries.associateWithTo(mutableMapOf()) {
        RecognitionSceneStageOutcome.PENDING
    }
    private var stageEventObserver: ((RecognitionSceneStageEvent) -> Unit)? = null
    private var gateProducerObserver: ((RecognitionGateProducerEvent) -> Boolean)? = null
    private var stageAdvanceAuthorizer: ((RecognitionSceneStage, Long) -> Boolean)? = null
    private var stageAdvanceBlockReasonProvider: ((RecognitionSceneStage, Long) -> String?)? = null
    private var lastObservedGeometryVersion = 0L
    var resultSceneStable: Boolean = false
        private set
    private var resultSceneOwnerTransferReceiptId: String? = null

    /** Immutable readout for integration evidence; only controller-accepted events are exposed. */
    fun acceptedEnergyEventsSnapshot(): List<EnergyEvent> = acceptedEnergyEventTrace.toList()
    fun acceptedResultHandoffEventsSnapshot(): List<RecognitionResultHandoffEvent> = acceptedResultHandoffEvents.toList()
    fun completedResultHandoffSubstagesSnapshot(): Set<ResultHandoffSubstage> = completedResultHandoffSubstages.toSet()
    fun stageTimelineSnapshot(): List<RecognitionSceneStageTraceEntry> = stageTimeline.toList()
    fun setStageEventObserver(observer: ((RecognitionSceneStageEvent) -> Unit)?) {
        stageEventObserver = observer
    }
    fun setGateProducerObserver(observer: ((RecognitionGateProducerEvent) -> Boolean)?) {
        gateProducerObserver = observer
    }
    fun setStageAdvanceAuthorizer(authorizer: ((RecognitionSceneStage, Long) -> Boolean)?) {
        stageAdvanceAuthorizer = authorizer
    }
    fun setStageAdvanceBlockReasonProvider(provider: ((RecognitionSceneStage, Long) -> String?)?) {
        stageAdvanceBlockReasonProvider = provider
    }

    private var lastGateFailureCode: String? = null
    private var nativeNamePresentationTimedOut = false

    fun isFailed(): Boolean = failed
    fun lastGateFailureCode(): String? = lastGateFailureCode
    fun nativeNamePresentationTimedOut(): Boolean = nativeNamePresentationTimedOut && !failed
    fun stageOutcome(stage: RecognitionSceneStage): RecognitionSceneStageOutcome =
        stageOutcomes[stage] ?: RecognitionSceneStageOutcome.PENDING

    /** Hard data/identity failures terminate the attempt; soft visual failures only release their stage. */
    fun onGateFailure(
        gateId: RecognitionGateId?,
        failureCode: String,
        nowMs: Long,
        failureKind: RecognitionGateFailureKind = RecognitionGateFailureKind.HARD,
    ): Boolean {
        if (failureCode.isBlank() || failed) return false
        val spec = gateId?.let(RecognitionGateDeadlinePolicyV1.specs::get)
        if (spec?.action == RecognitionGateFailureAction.EVIDENCE_ONLY ||
            failureKind == RecognitionGateFailureKind.EVIDENCE_ONLY
        ) return false
        val stageLocalFailure = spec?.category == RecognitionGateCategory.SOFT_VISUAL &&
            spec.action == RecognitionGateFailureAction.DEGRADED_SATISFY &&
            failureKind in setOf(
                RecognitionGateFailureKind.SOFT_TIMEOUT,
                RecognitionGateFailureKind.SOFT_RESOURCE_UNAVAILABLE,
            )
        if (stageLocalFailure && gateId == RecognitionGateId.NATIVE_NAME_PRESENTATION &&
            failureCode == "NATIVE_NAME_PRESENTATION_TIMEOUT" && currentStage == RecognitionSceneStage.SPECIES_NAME_REVEAL
        ) nativeNamePresentationTimedOut = true
        val targetStage = stageForGate(gateId)
        if (stageLocalFailure && targetStage != null) {
            if (stageOutcome(targetStage) in setOf(
                    RecognitionSceneStageOutcome.COMPLETED,
                    RecognitionSceneStageOutcome.FAILED,
                    RecognitionSceneStageOutcome.CANCELLED_BY_USER,
                    RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
                    RecognitionSceneStageOutcome.DEGRADED_RESOURCE_UNAVAILABLE,
                )
            ) return false
            val outcome = if (failureKind == RecognitionGateFailureKind.SOFT_RESOURCE_UNAVAILABLE) {
                RecognitionSceneStageOutcome.DEGRADED_RESOURCE_UNAVAILABLE
            } else {
                RecognitionSceneStageOutcome.DEGRADED_TIMEOUT
            }
            stageOutcomes[targetStage] = outcome
            lastGateFailureCode = failureCode
            if (targetStage == currentStage) emitStageEvent(
                action = RecognitionSceneStageEventAction.BLOCKED,
                stage = targetStage,
                nowMs = nowMs,
                progress = stageProgress(nowMs),
                waitingReason = "${outcome.name}_$failureCode",
            )
            return false
        }
        failed = true
        resultDeliveryOutcome = RecognitionResultDeliveryOutcome.FAILED
        lastGateFailureCode = failureCode
        stageOutcomes[currentStage] = RecognitionSceneStageOutcome.FAILED
        emitStageEvent(
            action = RecognitionSceneStageEventAction.BLOCKED,
            stage = currentStage,
            nowMs = nowMs,
            progress = stageProgress(nowMs),
            waitingReason = failureCode,
        )
        return true
    }
    fun firstFrameCommittedTimestampMs(): Long? = firstFrameCommittedTimestampMs
    fun resultGeometryVersionsSnapshot(): Set<Long> = resultGeometryVersions.toSet()
    fun resultGeometryIsReady(): Boolean = resultGeometryState == SceneGeometryState.READY
    fun sceneComplete(): Boolean = RecognitionSceneCompletionContract.isComplete(
        opticalResidueComplete = residueSettleComplete,
        completedResultHandoffEvents = completedResultHandoffSubstages,
        resultSceneStable = resultSceneStable,
    )
    fun resultDeliveryOutcome(): RecognitionResultDeliveryOutcome = resultDeliveryOutcome
    fun nativeNameFallbackRequired(): Boolean = currentStage.ordinal >= RecognitionSceneStage.SPECIES_NAME_REVEAL.ordinal &&
        (stageOutcome(RecognitionSceneStage.ORB_TO_NAME) in DEGRADED_STAGE_OUTCOMES ||
            stageOutcome(RecognitionSceneStage.SPECIES_NAME_REVEAL) in DEGRADED_STAGE_OUTCOMES)

    private var detectorReady = false
    private var classifierReady = false
    private var magicTouchTerminal = false
    private var magicTouchFailed = false
    private var maskTerminalState: RecognitionMaskTerminalState = RecognitionMaskTerminalState.PENDING
    private var maskTerminalCommitted = false
    private var maskTrusted = false
    private var contourValid = false
    private var contourClosed = false
    private var orbAnchorReady = false
    private var releasePathReady = false
    private var perimeterArrivalPresented = false
    private var perimeterArrivalPathReady = false
    private var perimeterArrivalPathId: String? = null
    private var perimeterArrivalGeometryVersion: Long? = null
    private var perimeterArrivalPathGeometry: WaterLightPathGeometry? = null
    private var photoTransformReady = false
    private var activePhotoGeometryVersion: Long? = null
    private var activePhotoViewportIdentity: String? = null
    private var cachedPhotoGeometry: CachedPhotoGeometry? = null
    private var cachedOrbAnchor: CachedOrbAnchor? = null
    private var acceptedPhotoGeometryContentHash: String? = null
    private var acceptedOrbAnchorContentHash: String? = null
    private var acceptedResultHostGeometryContentHash: String? = null
    private var cachedResultHostGeometryMeasuredAtMs: Long? = null
    private var activeMaskSha256: String? = null
    private var activeMaskVersion: Long? = null
    private var activeMaskGeometryVersion: Long? = null
    private var activeMaskContactPointNormalizedSource: WaterLightPathPoint? = null
    private var activeFishContactPathId: String? = null
    private var fishContactPathId: String? = null
    private var fishPathSnapshot: RecognitionSnapshot? = null
    private var fishPathBindingCommitReceiptId: String? = null
    private var preparedFishPathSnapshot: RecognitionSnapshot? = null
    private var orbOnlyReturnPathSnapshot: RecognitionOrbOnlyReturnPathSnapshot? = null
    private var revealDecisionState = RecognitionRevealDecisionState.WAITING_BOTH
    private var fishContactPathReady = false
    private var fishPathBindingStatus = RecognitionFishPathBindingStatus.WAITING_FOR_PHOTO_GEOMETRY
    private val contourRenderReceipts = mutableMapOf<RecognitionSceneStage, RecognitionContourRenderReceipt>()
    private var lastContourDrawPassSequence = 0L
    private var lastAcceptedFishGoldReceipt: RecognitionFishGoldRenderReceipt? = null
    private var fishGoldComplete = false
    private var fishStabilityStartedAtMs: Long? = null
    private var fishStabilityCompletedAtMs: Long? = null
    private var fishStabilityResetCount: Int = 0
    private var fishStabilitySignature: String? = null
    private var fishGoldLastFrameSequence: Long = 0L
    private var fishGoldLastPresentedAtMs: Long? = null
    private var orbReturnComplete = false
    private var orbReturnEventAccepted = false
    private var orbReturnRenderReceipt: RecognitionOrbReturnRenderReceipt? = null
    private var orbToGlyphComplete = false
    private var orbCoreDissolveReceipt: RecognitionOrbCoreDissolveReceipt? = null
    private var glyphRevealComplete = false
    private var glyphReadiness = RecognitionGlyphReadiness()
    private var residueSettleComplete = false
    private var resultGeometryState = SceneGeometryState.PENDING
    private var residueRenderReceipt: RecognitionResidueRenderReceipt? = null
    private var failed = false
    private var gateProducerReceiptSequence = 0L
    /** Gate-pinned snapshot identity; first use wins so the Gate arm and its receipts stay comparable. */
    private val pinnedGateIdentities = mutableMapOf<RecognitionGateId, RecognitionGateIdentity>()
    private val completedEnergyRenderGates = mutableSetOf<RecognitionGateId>()
    private var acceptedRevealDecisionGate: RecognitionRevealDecisionState? = null
    private var acceptedMaskContactPathReceiptId: String? = null
    private var acceptedGlyphPathReceiptKey: String? = null

    fun maskTerminalState(): RecognitionMaskTerminalState = maskTerminalState

    fun fishStabilitySnapshot(): RecognitionFishStabilitySnapshot = RecognitionFishStabilitySnapshot(
        startedAtMs = fishStabilityStartedAtMs,
        completedAtMs = fishStabilityCompletedAtMs,
        resetCount = fishStabilityResetCount,
        signature = fishStabilitySignature,
        requiredDurationMs = minimum(RecognitionSceneStage.FISH_GOLD_PEAK),
    )

    fun fishPathBindingCommitReceiptId(): String? = fishPathBindingCommitReceiptId
    fun fishPathSnapshotContentHash(): String? = fishPathSnapshot?.calculateContentSha256()

    fun onMaskRunning(currentIdentity: RecognitionSceneIdentity? = null): Boolean {
        if (!isCurrent(currentIdentity) || maskTerminalCommitted) return false
        if (maskTerminalState == RecognitionMaskTerminalState.PENDING) {
            maskTerminalState = RecognitionMaskTerminalState.RUNNING
        }
        return true
    }

    private data class CachedPhotoGeometry(
        val identity: RecognitionSceneIdentity,
        val geometryVersion: Long,
        val measuredAtUptimeMs: Long,
        val sourceEventId: String,
        val viewportIdentity: String,
    )

    private data class CachedOrbAnchor(
        val identity: RecognitionSceneIdentity,
        val geometryVersion: Long,
        val centerX: Float,
        val centerY: Float,
        val radiusPx: Float,
        val viewportIdentity: String,
        val measuredAtUptimeMs: Long,
        val sourceEventId: String,
        val contentHash: String,
    )

    var lastRejectedEnergyEvent: EnergyEventRejectionDiagnostic? = null
        private set

    val modelGates: RecognitionSceneModelGates
        get() = RecognitionSceneModelGates(
            detector = when {
                detectorReady -> SceneResourceState.READY
                failed -> SceneResourceState.FAILED
                else -> SceneResourceState.WAITING
            },
            classifier = if (classifierReady) SceneResourceState.READY else if (failed) SceneResourceState.FAILED else SceneResourceState.WAITING,
            magicTouch = when {
                maskTrusted -> SceneMaskState.TRUSTED
                magicTouchFailed -> SceneMaskState.FAILED
                magicTouchTerminal -> SceneMaskState.UNTRUSTED
                else -> SceneMaskState.PENDING
            },
            mask = when {
                maskTrusted -> SceneMaskState.TRUSTED
                magicTouchFailed -> SceneMaskState.FAILED
                magicTouchTerminal -> SceneMaskState.UNTRUSTED
                detectorReady -> SceneMaskState.PENDING
                else -> SceneMaskState.NONE
            },
            geometry = resultGeometryState,
            runState = when {
                failed -> SceneRunState.FAILED
                sceneComplete() -> SceneRunState.COMPLETE
                paused -> SceneRunState.PAUSED
                !photoFirstFrameCommitted -> SceneRunState.WAITING
                mode == ScenePlaybackMode.AUTO && waitingReason() != null -> SceneRunState.WAITING
                else -> SceneRunState.RUNNING
            },
            waitingReason = waitingReason(),
        )

    /** Begin a fresh PhotoSession timeline. Normal application sessions always use event-gated AUTO. */
    fun beginNewSession(
        identity: RecognitionSceneIdentity,
        @Suppress("UNUSED_PARAMETER") debugBuild: Boolean,
        nowMs: Long,
    ) {
        this.identity = identity
        resetClockState(nowMs)
        clearPinnedGateIdentities()
        photoFirstFrameCommitted = false
        photoFirstFrameReceiptAccepted = false
        firstFrameCommittedTimestampMs = null
        sceneStartedAtMs = UNSET
        sceneElapsedBeforePauseMs = 0L
        sceneClockStartedAtMs = null
        stageStartedAtMs = UNSET
        mode = ScenePlaybackMode.AUTO
        currentStage = RecognitionSceneStage.PHOTO_STABLE
        paused = false
        previewCompleted = false
        diagnosticAuto = false
    }

    /** Compatibility reset for deterministic unit fixtures; production uses beginNewSession. */
    fun reset(nowMs: Long) {
        identity = null
        resetClockState(nowMs)
        clearPinnedGateIdentities()
        photoFirstFrameCommitted = true
        photoFirstFrameReceiptAccepted = false
        firstFrameCommittedTimestampMs = nowMs
        sceneStartedAtMs = nowMs
        sceneClockStartedAtMs = nowMs.takeIf { !paused }
        stageStartedAtMs = nowMs
        mode = ScenePlaybackMode.AUTO
    }

    fun cancelSession() {
        if (resultDeliveryOutcome == RecognitionResultDeliveryOutcome.IN_PROGRESS) {
            resultDeliveryOutcome = RecognitionResultDeliveryOutcome.CANCELLED
        }
        RecognitionSceneStage.entries.forEach { stageOutcomes[it] = RecognitionSceneStageOutcome.CANCELLED_BY_USER }
        identity = null
        resetClockState(0L)
        clearPinnedGateIdentities()
        photoFirstFrameCommitted = false
        photoFirstFrameReceiptAccepted = false
        firstFrameCommittedTimestampMs = null
        sceneStartedAtMs = UNSET
        stageStartedAtMs = UNSET
        mode = ScenePlaybackMode.AUTO
    }

    /** Starts the scene clock after Android commits the current source-photo frame to its surface. */
    fun markPhotoFirstFrameCommitted(
        currentIdentity: RecognitionSceneIdentity,
        nowMs: Long,
    ): Boolean {
        if (!isCurrent(currentIdentity) || photoFirstFrameCommitted) return false
        recordClockObservation(nowMs)
        stageOutcomes[RecognitionSceneStage.PHOTO_STABLE] = RecognitionSceneStageOutcome.RUNNING
        photoFirstFrameCommitted = true
        firstFrameCommittedTimestampMs = nowMs
        sceneStartedAtMs = nowMs
        stageStartedAtMs = nowMs
        stageGateWaitStartedAtMs = null
        stageGateWaitReason = null
        previewStartedAtMs = nowMs.takeIf { mode == ScenePlaybackMode.MANUAL && !paused }
        if (!paused) sceneClockStartedAtMs = nowMs
        bumpEventSequence()
        emitStageEvent(
            action = RecognitionSceneStageEventAction.ENTERED,
            stage = RecognitionSceneStage.PHOTO_STABLE,
            nowMs = nowMs,
            progress = 0f,
            waitingReason = null,
        )
        photoFirstFrameReceiptAccepted = emitGateProducerReceipt(
            RecognitionGateId.PHOTO_FIRST_FRAME,
            sourceEvent = "PHOTO_FRAME_COMMITTED",
            stage = RecognitionSceneStage.PHOTO_STABLE,
            kfId = "KF02",
            contentHash = currentIdentity.photoSha256,
            nowMs = currentReceiptTimestampMs(nowMs),
            measuredAtMonotonicMs = nowMs.coerceAtLeast(0L),
        )
        return true
    }

    /** True only after the production Gate tracker accepts the real frame-commit receipt. */
    fun photoFirstFrameReceiptAccepted(): Boolean = photoFirstFrameReceiptAccepted

    /** Compatibility alias for older deterministic fixtures; production calls the commit API. */
    @Deprecated("Use markPhotoFirstFrameCommitted; draw submission is not physical presentation")
    fun markPhotoFirstFramePresented(
        currentIdentity: RecognitionSceneIdentity,
        nowMs: Long,
    ): Boolean = markPhotoFirstFrameCommitted(currentIdentity, nowMs)

    /** Prepare 01/13 without starting its local 3s until the real photo frame arrives. */
    fun prepareInitialStepPreview() {
        mode = ScenePlaybackMode.MANUAL
        currentStage = RecognitionSceneStage.PHOTO_STABLE
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        diagnosticAuto = false
        autoStartedAtMs = null
        autoElapsedBeforePauseMs = 0L
        resultGeometryVersions = emptySet()
        sceneClockStartedAtMs = null
        bumpEventSequence()
    }

    fun startPreparedStepPreview(nowMs: Long) {
        if (mode != ScenePlaybackMode.MANUAL || paused || previewCompleted || previewStartedAtMs != null) return
        if (!photoFirstFrameCommitted) return
        previewStartedAtMs = nowMs
        if (sceneStartedAtMs == UNSET) sceneStartedAtMs = nowMs
        if (stageStartedAtMs == UNSET) stageStartedAtMs = nowMs
    }

    fun onPipelinePhase(
        phase: RecognitionPhase,
        nowMs: Long,
        hasRealFishFocus: Boolean = false,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        recordClockObservation(nowMs)
        when (phase) {
            RecognitionPhase.DETECTING -> detectorReady = detectorReady || hasRealFishFocus
            RecognitionPhase.OUTLINE,
            RecognitionPhase.CLASSIFYING -> detectorReady = detectorReady || hasRealFishFocus
            RecognitionPhase.RESULT -> {
                classifierReady = true
                detectorReady = detectorReady || hasRealFishFocus
            }
            RecognitionPhase.FAILURE -> failed = true
            RecognitionPhase.CAPTURED -> Unit
        }
        if (stageStartedAtMs == UNSET && photoFirstFrameCommitted) stageStartedAtMs = nowMs
    }

    fun onDetectorTargetAvailable(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) detectorReady = ready
    }

    fun onPhotoTransformAvailable(
        ready: Boolean,
        currentIdentity: RecognitionSceneIdentity? = null,
        geometryVersion: Long? = null,
        measuredAtUptimeMs: Long = lastNowMs,
        submittedAtUptimeMs: Long = lastNowMs,
        viewportIdentity: String? = null,
        sourceEventId: String? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        // Geometry versions use the positive fingerprint namespace; zero is unmeasured.
        val acceptedVersion = geometryVersion?.takeIf { it > 0L }
        val nextReady = ready && (geometryVersion == null || acceptedVersion != null)
        if (!nextReady) {
            photoTransformReady = false
            cachedPhotoGeometry = null
            cachedOrbAnchor = null
            acceptedPhotoGeometryContentHash = null
            acceptedOrbAnchorContentHash = null
            activePhotoViewportIdentity = null
            orbOnlyReturnPathSnapshot = null
            perimeterArrivalPathReady = false
            perimeterArrivalPathId = null
            perimeterArrivalPathGeometry = null
            perimeterArrivalGeometryVersion = null
            perimeterArrivalPresented = false
            if (activePhotoGeometryVersion != null) {
                activePhotoGeometryVersion = null
                invalidateMaskContactPath("photo_geometry_not_ready")
            }
            return
        }
        val normalizedViewportIdentity = viewportIdentity?.takeIf(String::isNotBlank)
            ?: activePhotoViewportIdentity?.takeIf { acceptedVersion != null && acceptedVersion == activePhotoGeometryVersion }
        val geometryChanged = activePhotoGeometryVersion != acceptedVersion ||
            activePhotoViewportIdentity != normalizedViewportIdentity
        if (geometryChanged) {
            val priorAnchor = cachedOrbAnchor
            activePhotoGeometryVersion = acceptedVersion
            activePhotoViewportIdentity = normalizedViewportIdentity
            acceptedPhotoGeometryContentHash = null
            acceptedOrbAnchorContentHash = null
            cachedOrbAnchor = priorAnchor?.takeIf {
                it.geometryVersion == acceptedVersion &&
                    (normalizedViewportIdentity == null || it.viewportIdentity == normalizedViewportIdentity)
            }
            orbAnchorReady = false
            orbOnlyReturnPathSnapshot = null
            perimeterArrivalPathReady = false
            perimeterArrivalPathId = null
            perimeterArrivalPathGeometry = null
            perimeterArrivalGeometryVersion = null
            perimeterArrivalPresented = false
            invalidateMaskContactPath("photo_geometry_changed newVer=$acceptedVersion prevVer=$activePhotoGeometryVersion")
            resetFishStabilityWindow(currentReceiptTimestampMs(submittedAtUptimeMs))
        }
        photoTransformReady = true
        recordClockObservation(submittedAtUptimeMs)
        val active = identity ?: return
        val geometryMeasurement = CachedPhotoGeometry(
            identity = active,
            geometryVersion = acceptedVersion ?: 0L,
            measuredAtUptimeMs = measuredAtUptimeMs.coerceAtLeast(0L),
            sourceEventId = sourceEventId?.takeIf(String::isNotBlank)
                ?: "PHOTO_TRANSFORM_MEASURED:${acceptedVersion ?: 0L}",
            viewportIdentity = normalizedViewportIdentity.orEmpty(),
        )
        cachedPhotoGeometry = geometryMeasurement
        // Layout may arrive before Android commits the first photo frame. Keep the measurement,
        // but never ARM or submit its receipt until PHOTO_FIRST_FRAME has been accepted.
        submitCachedProcessingGeometryReceipt(submittedAtUptimeMs)
        submitCachedOrbAnchorReceipt(submittedAtUptimeMs)
    }

    /** Re-validate and submit cached Processing geometry after PROCESSING_GEOMETRY is armed. */
    fun resubmitCachedProcessingGeometryIfReady(nowUptimeMs: Long = currentReceiptTimestampMs()): Boolean {
        recordClockObservation(nowUptimeMs)
        return submitCachedProcessingGeometryReceipt(nowUptimeMs)
    }

    /** Re-validate and submit cached Orb anchor after ORB_WAKE arms ORB_ANCHOR. */
    fun resubmitCachedOrbAnchorIfReady(nowUptimeMs: Long = currentReceiptTimestampMs()): Boolean {
        recordClockObservation(nowUptimeMs)
        return submitCachedOrbAnchorReceipt(nowUptimeMs)
    }

    private fun submitCachedProcessingGeometryReceipt(nowUptimeMs: Long): Boolean {
        if (!photoFirstFrameReceiptAccepted || !photoTransformReady) return false
        val active = identity ?: return false
        val geometryMeasurement = cachedPhotoGeometry ?: return false
        val acceptedVersion = geometryMeasurement.geometryVersion.takeIf { it > 0L } ?: return false
        val normalizedViewportIdentity = geometryMeasurement.viewportIdentity.takeIf(String::isNotBlank) ?: return false
        if (geometryMeasurement.identity != active ||
            acceptedVersion != activePhotoGeometryVersion ||
            normalizedViewportIdentity != activePhotoViewportIdentity
        ) return false
        val geometryHash = sha256(
            "${active.sessionId}|${active.attemptId}|${active.imageId}|${active.photoSha256.orEmpty()}|" +
                "$acceptedVersion|$normalizedViewportIdentity",
        )
        if (acceptedPhotoGeometryContentHash == geometryHash) return true
        val accepted = emitGateProducerReceipt(
            RecognitionGateId.PROCESSING_GEOMETRY,
            sourceEvent = "${geometryMeasurement.sourceEventId}:MEASURED_AT:${geometryMeasurement.measuredAtUptimeMs}",
            stage = currentStage,
            kfId = "KF02",
            geometryVersion = acceptedVersion,
            contentHash = geometryHash,
            viewportIdentity = normalizedViewportIdentity,
            nowMs = currentReceiptTimestampMs(nowUptimeMs),
            measuredAtMonotonicMs = geometryMeasurement.measuredAtUptimeMs,
        )
        if (accepted) acceptedPhotoGeometryContentHash = geometryHash
        return accepted
    }

    fun onOrbAnchorAvailable(
        ready: Boolean,
        currentIdentity: RecognitionSceneIdentity? = null,
        geometryVersion: Long? = activePhotoGeometryVersion,
        centerX: Float = Float.NaN,
        centerY: Float = Float.NaN,
        radiusPx: Float = Float.NaN,
        viewportIdentity: String? = null,
        measuredAtUptimeMs: Long = lastNowMs,
        submittedAtUptimeMs: Long = lastNowMs,
        sourceEventId: String? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity)) return false
        if (!ready) {
            cachedOrbAnchor = null
            orbAnchorReady = false
            return false
        }
        // Legacy deterministic fixtures have no production Gate observer. The real App always
        // installs one and therefore must provide a complete, geometry-bound measurement.
        if (gateProducerObserver == null) {
            orbAnchorReady = true
            return true
        }
        val active = identity ?: return false
        val normalizedViewport = viewportIdentity?.takeIf(String::isNotBlank) ?: return false
        if (geometryVersion == null || geometryVersion <= 0L ||
            (activePhotoGeometryVersion != null && geometryVersion != activePhotoGeometryVersion) ||
            (activePhotoViewportIdentity != null && activePhotoViewportIdentity != normalizedViewport) ||
            !centerX.isFinite() || !centerY.isFinite() || !radiusPx.isFinite() || radiusPx <= 0f
        ) {
            cachedOrbAnchor = null
            orbAnchorReady = false
            return false
        }
        val measuredAt = measuredAtUptimeMs.coerceAtLeast(0L)
        val origin = sourceEventId?.takeIf(String::isNotBlank)
            ?: "ORB_ANCHOR_LAYOUT_MEASURED:${active.attemptId}:$geometryVersion:$measuredAt"
        val contentHash = sha256(
            "${active.sessionId}|${active.attemptId}|${active.imageId}|${active.photoSha256.orEmpty()}|" +
                "$geometryVersion|${centerX.toRawBits()}|${centerY.toRawBits()}|${radiusPx.toRawBits()}|" +
                normalizedViewport,
        )
        cachedOrbAnchor = CachedOrbAnchor(
            identity = active,
            geometryVersion = geometryVersion,
            centerX = centerX,
            centerY = centerY,
            radiusPx = radiusPx,
            viewportIdentity = normalizedViewport,
            measuredAtUptimeMs = measuredAt,
            sourceEventId = origin,
            contentHash = contentHash,
        )
        return submitCachedOrbAnchorReceipt(submittedAtUptimeMs)
    }

    private fun submitCachedOrbAnchorReceipt(nowUptimeMs: Long): Boolean {
        if (currentStage != RecognitionSceneStage.ORB_WAKE || !photoTransformReady) return false
        if (gateProducerObserver == null) return orbAnchorReady
        val active = identity ?: return false
        val geometry = cachedPhotoGeometry ?: return false
        val anchor = cachedOrbAnchor ?: return false
        if (geometry.identity != active || anchor.identity != active ||
            geometry.geometryVersion <= 0L || geometry.geometryVersion != activePhotoGeometryVersion ||
            anchor.geometryVersion != geometry.geometryVersion ||
            geometry.viewportIdentity.isBlank() || anchor.viewportIdentity != geometry.viewportIdentity ||
            geometry.viewportIdentity != activePhotoViewportIdentity ||
            !anchor.centerX.isFinite() || !anchor.centerY.isFinite() ||
            !anchor.radiusPx.isFinite() || anchor.radiusPx <= 0f
        ) {
            orbAnchorReady = false
            return false
        }
        if (acceptedOrbAnchorContentHash == anchor.contentHash) {
            orbAnchorReady = true
            return true
        }
        val accepted = emitGateProducerReceipt(
            RecognitionGateId.ORB_ANCHOR,
            sourceEvent = "${anchor.sourceEventId}:MEASURED_AT:${anchor.measuredAtUptimeMs}",
            stage = RecognitionSceneStage.ORB_WAKE,
            kfId = "KF03",
            geometryVersion = anchor.geometryVersion,
            contentHash = anchor.contentHash,
            viewportIdentity = anchor.viewportIdentity,
            nowMs = currentReceiptTimestampMs(nowUptimeMs),
            measuredAtMonotonicMs = anchor.measuredAtUptimeMs,
        )
        if (accepted) acceptedOrbAnchorContentHash = anchor.contentHash
        orbAnchorReady = accepted
        return accepted
    }

    fun onReleasePathAvailable(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) {
            releasePathReady = ready
        }
    }

    fun onPerimeterArrivalPresented(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) {
            perimeterArrivalPresented = ready
        }
    }

    private fun matchesEnergyPathRoute(expected: EnergyEvent, actual: EnergyEvent): Boolean =
        expected.sessionId == actual.sessionId &&
            expected.attemptId == actual.attemptId &&
            expected.imageId == actual.imageId &&
            expected.photoSha256 == actual.photoSha256 &&
            expected.photoContentVersion == actual.photoContentVersion &&
            expected.stage == actual.stage &&
            expected.feedback == actual.feedback &&
            expected.pathId == actual.pathId &&
            expected.geometryVersion == actual.geometryVersion &&
            expected.pathGeometry == actual.pathGeometry &&
            expected.pathSegments == actual.pathSegments

    /** Accept only a full-path frame that passed the GLES draw and EGL swap for this Attempt. */
    fun onEnergyPathRenderComplete(
        event: EnergyEvent,
        receipt: RecognitionEnergyPathRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity)) return false
        val active = identity ?: return false
        if (currentStage != event.stage ||
            !RecognitionEnergyPathRenderContract.isComplete(active, event, receipt)
        ) return false
        val gateId = when (event.feedback) {
            EnergyFeedback.RELEASE -> RecognitionGateId.RELEASE_RENDER
            EnergyFeedback.ARRIVE -> RecognitionGateId.PERIMETER_ARRIVAL_RENDER
            else -> return false
        }
        if (gateId in completedEnergyRenderGates || event.eventId in completedEnergyPathRenderEventIds) return true
        if (event.eventId in acceptedEnergyEvents ||
            acceptedEnergyEventTrace.any { matchesEnergyPathRoute(it, event) }
        ) return commitEnergyPathRenderReceipt(event, receipt)
        if (event.eventSequence != eventSequence) return false
        val previous = pendingEnergyPathRenderReceipts[event.eventId]
        if (previous != null && receipt.frameSequence <= previous.second.frameSequence) return false
        pendingEnergyPathRenderReceipts[event.eventId] = event to receipt
        return true
    }

    private fun commitEnergyPathRenderReceipt(
        event: EnergyEvent,
        receipt: RecognitionEnergyPathRenderReceipt,
    ): Boolean {
        val gateId = when (event.feedback) {
            EnergyFeedback.RELEASE -> RecognitionGateId.RELEASE_RENDER
            EnergyFeedback.ARRIVE -> RecognitionGateId.PERIMETER_ARRIVAL_RENDER
            else -> return false
        }
        if (gateId in completedEnergyRenderGates || event.eventId in completedEnergyPathRenderEventIds) return true
        if (acceptedEnergyEventTrace.none { matchesEnergyPathRoute(it, event) } ||
            !RecognitionEnergyPathRenderContract.isComplete(identity ?: return false, event, receipt)
        ) return false
        val accepted = emitGateProducerReceipt(
            gateId,
            sourceEvent = "${event.eventId}:EGL_SWAP:${receipt.frameSequence}",
            stage = event.stage,
            kfId = if (gateId == RecognitionGateId.RELEASE_RENDER) "KF04" else "KF09",
            geometryVersion = receipt.geometryVersion,
            contentHash = receipt.pathContentSha256,
            nowMs = currentReceiptTimestampMs(receipt.observedAtUptimeMs),
            measuredAtMonotonicMs = receipt.observedAtUptimeMs,
        )
        if (accepted) {
            completedEnergyPathRenderEventIds += event.eventId
            completedEnergyRenderGates += gateId
        }
        return accepted
    }

    fun onPerimeterArrivalPathAvailable(
        pathId: String?,
        pathGeometry: WaterLightPathGeometry?,
        geometryVersion: Long,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || !photoTransformReady || geometryVersion <= 0L ||
            geometryVersion != activePhotoGeometryVersion || pathId.isNullOrBlank() ||
            pathGeometry?.isValid() != true
        ) return false
        val existing = perimeterArrivalPathId
        if (existing != null && (existing != pathId || perimeterArrivalGeometryVersion != geometryVersion ||
                perimeterArrivalPathGeometry != pathGeometry)
        ) return false
        perimeterArrivalPathReady = true
        perimeterArrivalPathId = pathId
        perimeterArrivalGeometryVersion = geometryVersion
        perimeterArrivalPathGeometry = pathGeometry
        return true
    }

    fun onMaskTerminal(
        trusted: Boolean,
        contourValid: Boolean,
        contourClosed: Boolean,
        failedTerminal: Boolean = false,
        currentIdentity: RecognitionSceneIdentity? = null,
        terminalState: RecognitionMaskTerminalState? = null,
        nowMs: Long? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity)) return false
        val hasValidMaskIdentity = trusted && !failedTerminal && activeMaskSha256 != null && activeMaskVersion != null
        val targetState = terminalState ?: when {
            failedTerminal -> RecognitionMaskTerminalState.FAILED
            hasValidMaskIdentity -> RecognitionMaskTerminalState.READY_TRUSTED
            else -> RecognitionMaskTerminalState.READY_UNTRUSTED
        }
        if (targetState in setOf(RecognitionMaskTerminalState.PENDING, RecognitionMaskTerminalState.RUNNING)) {
            return false
        }
        if (maskTerminalCommitted) {
            return maskTerminalState == targetState
        }
        maskTerminalCommitted = true
        maskTerminalState = targetState
        magicTouchTerminal = true
        magicTouchFailed = targetState in setOf(
            RecognitionMaskTerminalState.FAILED,
            RecognitionMaskTerminalState.TIMED_OUT,
            RecognitionMaskTerminalState.CANCELLED,
        )
        if (targetState != RecognitionMaskTerminalState.READY_TRUSTED) {
            activeMaskSha256 = null
            activeMaskVersion = null
            invalidateMaskContactPath("mask_cleared")
        }
        // A terminal callback cannot promote an anonymous bitmap to a trusted Mask.
        // updateModelJoin supplies the exact SHA/version pair before trust is granted.
        maskTrusted = targetState == RecognitionMaskTerminalState.READY_TRUSTED &&
            activeMaskSha256 != null && activeMaskVersion != null
        this.contourValid = maskTrusted && contourValid
        this.contourClosed = maskTrusted && contourClosed
        if (!maskTrusted || magicTouchFailed) emitGateProducerReceipt(
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            sourceEvent = when (targetState) {
                RecognitionMaskTerminalState.FAILED -> "MASK_FAILED_TERMINAL"
                RecognitionMaskTerminalState.TIMED_OUT -> "MASK_TIMED_OUT_TERMINAL"
                RecognitionMaskTerminalState.CANCELLED -> "MASK_CANCELLED_TERMINAL"
                else -> "MASK_UNTRUSTED_TERMINAL"
            },
            stage = currentStage,
            kfId = "KF10",
            contentHash = activeMaskSha256,
            nowMs = currentReceiptTimestampMs(nowMs),
            resultStatus = "DEGRADED_ACCEPTED",
        )
        return true
    }

    fun onRevealDecisionReady(currentIdentity: RecognitionSceneIdentity? = null) {
        if (!isCurrent(currentIdentity)) return
        // Compatibility for deterministic controller fixtures. Production supplies the
        // explicit decision through onRevealDecision after validating the real P* path.
        revealDecisionState = if (maskTrusted && contourValid && contourClosed) {
            RecognitionRevealDecisionState.FISH_FOCUS_READY
        } else {
            RecognitionRevealDecisionState.ORB_ONLY_READY
        }
        revealDecisionReady = true
    }

    fun currentRevealDecision(): RecognitionRevealDecisionState = revealDecisionState

    fun onRevealDecision(
        decision: RecognitionRevealDecisionState,
        nowMs: Long = currentReceiptTimestampMs(),
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        recordClockObservation(nowMs)
        revealDecisionState = decision
        revealDecisionReady = RecognitionRevealDecisionGate.isReady(decision)
        if (revealDecisionReady && acceptedRevealDecisionGate != decision) {
            val accepted = emitGateProducerReceipt(
                RecognitionGateId.REVEAL_DECISION,
                sourceEvent = "REVEAL_BRANCH_${decision.name}",
                stage = currentStage,
                kfId = "KF09",
                contentHash = identity?.photoSha256,
                nowMs = currentReceiptTimestampMs(nowMs),
            )
            if (accepted) acceptedRevealDecisionGate = decision
        }
        if (decision == RecognitionRevealDecisionState.ORB_ONLY_READY &&
            currentStage in setOf(
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
                RecognitionSceneStage.FISH_GOLD_PEAK,
            )
        ) {
            // Terminate an invalidated contour route visibly without recording false stage exits.
            emitStageEvent(
                action = RecognitionSceneStageEventAction.BLOCKED,
                stage = currentStage,
                nowMs = nowMs,
                progress = stageProgress(nowMs),
                waitingReason = "FULL_REVEAL_PATH_INVALIDATED_OR_DOWNGRADED",
            )
            currentStage = RecognitionSceneStage.ORB_RETURN
            stageStartedAtMs = nowMs
            stageElapsedBeforePauseMs = 0L
            stageGateWaitStartedAtMs = null
            stageGateWaitReason = null
            bumpEventSequence()
            emitStageEvent(
                action = RecognitionSceneStageEventAction.ENTERED,
                stage = RecognitionSceneStage.ORB_RETURN,
                nowMs = nowMs,
                progress = 0f,
                waitingReason = null,
            )
        }
    }

    fun onFishPathBindingStatus(
        status: RecognitionFishPathBindingStatus,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (isCurrent(currentIdentity)) fishPathBindingStatus = status
    }

    private var revealDecisionReady = false

    fun onFishGoldRenderComplete(
        receipt: RecognitionFishGoldRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.FISH_GOLD_PEAK) return false
        if (lastAcceptedFishGoldReceipt == receipt) return true
        val activeIdentity = identity ?: return false
        val maskSha256 = activeMaskSha256 ?: return false
        val maskVersion = activeMaskVersion ?: return false
        val geometryVersion = activeMaskGeometryVersion ?: return false
        val pathId = activeFishContactPathId ?: return false
        if (!RecognitionFishGoldRenderContract.isComplete(
                identity = activeIdentity,
                maskSha256 = maskSha256,
                maskVersion = maskVersion,
                geometryVersion = geometryVersion,
                fishPathId = pathId,
                receipt = receipt,
            )
        ) return false
        val pathSnapshot = fishPathSnapshot ?: run {
            goldDebug("reject:no_path_snapshot seq=${receipt.drawPassSequence}")
            return false
        }
        val pathHash = pathSnapshot.calculateContentSha256()
        if (receipt.fishPathHash != pathHash || receipt.drawPassSequence <= fishGoldLastFrameSequence) {
            goldDebug(
                "reject:path_or_seq seq=${receipt.drawPassSequence} last=${fishGoldLastFrameSequence} " +
                    "hashMatch=${receipt.fishPathHash == pathHash}",
            )
            return false
        }
        val presentedAt = receipt.presentedAtUptimeMs
        val currentSignature = computeFishStabilitySignature()
        if (currentSignature == null) {
            goldDebug("reject:sig_null seq=${receipt.drawPassSequence}")
            return false
        }
        val wasComplete = fishGoldComplete
        val priorPresentedAt = fishGoldLastPresentedAtMs
        priorPresentedAt?.let { prior ->
            val delta = presentedAt - prior
            if (delta in 100L..60_000L) {
                val previous = observedFrameIntervalMs
                observedFrameIntervalMs = if (previous == null) delta else (previous * 3 + delta) / 4
            }
        }
        val hadGap = priorPresentedAt != null && presentedAt - priorPresentedAt > effectiveGoldMaxFrameGapMs()
        val signatureChanged = fishStabilitySignature != currentSignature
        if (priorPresentedAt == null || hadGap || signatureChanged) {
            val stageStart = stageStartedAtMs.takeIf { it != UNSET }
            val frameIsAtStageStart = stageStart != null && presentedAt >= stageStart &&
                presentedAt - stageStart <= FISH_GOLD_FIRST_FRAME_GRACE_MS
            fishStabilityStartedAtMs = if (frameIsAtStageStart) stageStart else presentedAt
            fishStabilityCompletedAtMs = null
            fishStabilitySignature = currentSignature
            fishStabilityResetCount += if (priorPresentedAt != null) 1 else 0
            fishGoldComplete = false
            goldDebug(
                "window_restart seq=${receipt.drawPassSequence} prior=$priorPresentedAt gap=$hadGap " +
                    "sigChanged=$signatureChanged start=$fishStabilityStartedAtMs stageStart=$stageStart",
            )
        }
        fishGoldLastFrameSequence = receipt.drawPassSequence
        lastAcceptedFishGoldReceipt = receipt
        fishGoldLastPresentedAtMs = presentedAt
        val stableStartedAt = fishStabilityStartedAtMs ?: presentedAt
        val elapsed = presentedAt - stableStartedAt
        if (receipt.renderedProgress >= .999f && elapsed >= minimum(RecognitionSceneStage.FISH_GOLD_PEAK)) {
            if (fishStabilityCompletedAtMs == null) fishStabilityCompletedAtMs = presentedAt
            fishGoldComplete = true
            if (!wasComplete) goldDebug("complete seq=${receipt.drawPassSequence} elapsed=$elapsed")
        } else {
            goldDebug(
                "accepted_pending seq=${receipt.drawPassSequence} progress=${receipt.renderedProgress} " +
                    "elapsed=$elapsed min=${minimum(RecognitionSceneStage.FISH_GOLD_PEAK)}",
            )
        }
        if (!fishGoldComplete) return true
        if (wasComplete) return true
        stageOutcomes[RecognitionSceneStage.FISH_GOLD_PEAK] = RecognitionSceneStageOutcome.COMPLETED
        emitGateProducerReceipt(
            RecognitionGateId.FISH_GOLD_RENDER,
            sourceEvent = "FISH_GOLD_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = "KF13",
            geometryVersion = receipt.geometryVersion,
            contentHash = receipt.maskSha256,
            nowMs = currentReceiptTimestampMs(),
        )
        return true
    }

    /**
     * Gate for the Stage-09 (FISH_GOLD_PEAK) trace. This trace is what proved the clock-domain
     * regression that kept the stage from ever completing; it stays off in normal builds and is
     * flipped on only when a device investigation needs `[GOLDDBG#n]` rows from logcat.
     */
    private var goldDebugSeq = 0

    private fun goldDebug(message: String) {
        if (!GOLD_TRACE_ENABLED) return
        goldDebugSeq += 1
        if (goldDebugSeq <= 40 || goldDebugSeq % 10 == 0) {
            println("[GOLDDBG#$goldDebugSeq] $message")
        }
    }

    fun fishGoldReceiptDiagnostics(receipt: RecognitionFishGoldRenderReceipt): Map<String, Any?> {
        val active = identity
        val path = fishPathSnapshot
        val checks = linkedMapOf(
            "sessionId" to (active?.sessionId == receipt.identity.sessionId),
            "attemptId" to (active?.attemptId == receipt.identity.attemptId),
            "photoSha256" to (active?.photoSha256 == receipt.identity.photoSha256),
            "maskSha256" to (activeMaskSha256 == receipt.maskSha256),
            "maskVersion" to (activeMaskVersion == receipt.maskVersion),
            "geometryVersion" to (activeMaskGeometryVersion == receipt.geometryVersion),
            "fishPathId" to (activeFishContactPathId == receipt.fishPathId),
            "fishPathHash" to (path?.calculateContentSha256() == receipt.fishPathHash),
            "stage" to (currentStage == receipt.stage),
            "frameSequence" to (receipt.drawPassSequence > fishGoldLastFrameSequence),
            "presentTimestamp" to (receipt.presentedAtUptimeMs >= receipt.drawCompletedAtUptimeMs &&
                (stageStartedAtMs == UNSET || receipt.presentedAtUptimeMs >= stageStartedAtMs)),
            "renderCompletionContract" to (active != null && activeMaskSha256 != null &&
                activeMaskVersion != null && activeMaskGeometryVersion != null && activeFishContactPathId != null &&
                RecognitionFishGoldRenderContract.isComplete(
                    active, activeMaskSha256!!, activeMaskVersion!!, activeMaskGeometryVersion!!,
                    activeFishContactPathId!!, receipt,
                )),
            "fishPathBindingReceipt" to !fishPathBindingCommitReceiptId.isNullOrBlank(),
        )
        return receiptDiagnosticPayload(
            expected = mapOf(
                "sessionId" to active?.sessionId, "attemptId" to active?.attemptId,
                "photoSha256" to active?.photoSha256, "maskSha256" to activeMaskSha256,
                "maskVersion" to activeMaskVersion, "geometryVersion" to activeMaskGeometryVersion,
                "fishPathId" to activeFishContactPathId, "fishPathHash" to path?.calculateContentSha256(),
                "stage" to currentStage.name, "frameSequence" to "> $fishGoldLastFrameSequence",
                "presentTimestamp" to "presentedAt >= drawCompletedAt and stageStart",
            ),
            actual = mapOf(
                "sessionId" to receipt.identity.sessionId, "attemptId" to receipt.identity.attemptId,
                "photoSha256" to receipt.identity.photoSha256, "maskSha256" to receipt.maskSha256,
                "maskVersion" to receipt.maskVersion, "geometryVersion" to receipt.geometryVersion,
                "fishPathId" to receipt.fishPathId, "fishPathHash" to receipt.fishPathHash,
                "stage" to receipt.stage.name, "frameSequence" to receipt.drawPassSequence,
                "presentTimestamp" to receipt.presentedAtUptimeMs,
            ),
            checks = checks,
        )
    }

    fun onContourRenderComplete(
        receipt: RecognitionContourRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (contourRenderReceipts[receipt.stage] == receipt) return true
        if (!isCurrent(currentIdentity) || currentStage != receipt.stage ||
            receipt.identity != identity || !RecognitionContourRenderContract.isComplete(receipt)
        ) return false
        val activeMaskSha = activeMaskSha256 ?: return false
        val activeMaskVersion = activeMaskVersion ?: return false
        val activeGeometryVersion = activeMaskGeometryVersion ?: return false
        val activePathId = activeFishContactPathId ?: return false
        if (!maskTrusted || !contourValid || !contourClosed || receipt.maskSha256 != activeMaskSha ||
            receipt.maskVersion != activeMaskVersion || receipt.geometryVersion != activeGeometryVersion ||
            receipt.fishPathId != activePathId || receipt.drawPassSequence <= lastContourDrawPassSequence ||
            receipt.fishPathHash != fishPathSnapshot?.calculateContentSha256() ||
            fishPathBindingCommitReceiptId.isNullOrBlank()
        ) return false
        contourRenderReceipts[receipt.stage] = receipt
        lastContourDrawPassSequence = receipt.drawPassSequence
        stageOutcomes[receipt.stage] = RecognitionSceneStageOutcome.COMPLETED
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionSceneGateRequirements.contourGateFor(receipt.stage),
            sourceEvent = "CONTOUR_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = when (receipt.stage) {
                RecognitionSceneStage.CONTOUR_A -> "KF10"
                RecognitionSceneStage.CONTOUR_B -> "KF11"
                RecognitionSceneStage.CONTOUR_C -> "KF12"
                else -> null
            },
            geometryVersion = receipt.geometryVersion,
            contentHash = receipt.maskSha256,
            nowMs = currentReceiptTimestampMs(),
        )
        return true
    }

    fun contourReceiptDiagnostics(receipt: RecognitionContourRenderReceipt): Map<String, Any?> {
        val active = identity
        val path = fishPathSnapshot
        val checks = linkedMapOf(
            "sessionId" to (active?.sessionId == receipt.identity.sessionId),
            "attemptId" to (active?.attemptId == receipt.identity.attemptId),
            "photoSha256" to (active?.photoSha256 == receipt.identity.photoSha256),
            "maskSha256" to (activeMaskSha256 == receipt.maskSha256),
            "maskVersion" to (activeMaskVersion == receipt.maskVersion),
            "geometryVersion" to (activeMaskGeometryVersion == receipt.geometryVersion),
            "fishPathId" to (activeFishContactPathId == receipt.fishPathId),
            "fishPathHash" to (path?.calculateContentSha256() == receipt.fishPathHash),
            "stage" to (currentStage == receipt.stage),
            "frameSequence" to (receipt.drawPassSequence > lastContourDrawPassSequence),
            "presentTimestamp" to (receipt.presentedAtUptimeMs >= receipt.drawCompletedAtUptimeMs &&
                (stageStartedAtMs == UNSET || receipt.presentedAtUptimeMs >= stageStartedAtMs)),
            "renderCompletionContract" to RecognitionContourRenderContract.isComplete(receipt),
            "fishPathBindingReceipt" to !fishPathBindingCommitReceiptId.isNullOrBlank(),
            "maskTrusted" to maskTrusted,
            "contourClosed" to (contourValid && contourClosed),
        )
        return receiptDiagnosticPayload(
            expected = mapOf(
                "sessionId" to active?.sessionId, "attemptId" to active?.attemptId,
                "photoSha256" to active?.photoSha256, "maskSha256" to activeMaskSha256,
                "maskVersion" to activeMaskVersion, "geometryVersion" to activeMaskGeometryVersion,
                "fishPathId" to activeFishContactPathId, "fishPathHash" to path?.calculateContentSha256(),
                "stage" to currentStage.name, "frameSequence" to "> $lastContourDrawPassSequence",
                "presentTimestamp" to "presentedAt >= drawCompletedAt and stageStart",
                "fishPathBindingReceipt" to "nonblank", "maskTrusted" to true, "contourClosed" to true,
            ),
            actual = mapOf(
                "sessionId" to receipt.identity.sessionId, "attemptId" to receipt.identity.attemptId,
                "photoSha256" to receipt.identity.photoSha256, "maskSha256" to receipt.maskSha256,
                "maskVersion" to receipt.maskVersion, "geometryVersion" to receipt.geometryVersion,
                "fishPathId" to receipt.fishPathId, "fishPathHash" to receipt.fishPathHash,
                "stage" to receipt.stage.name, "frameSequence" to receipt.drawPassSequence,
                "presentTimestamp" to receipt.presentedAtUptimeMs,
                "fishPathBindingReceipt" to fishPathBindingCommitReceiptId,
                "maskTrusted" to maskTrusted, "contourClosed" to (contourValid && contourClosed),
            ),
            checks = checks,
        )
    }

    fun onGlyphAvailable(ready: Boolean, currentIdentity: RecognitionSceneIdentity? = null) {
        if (isCurrent(currentIdentity)) {
            glyphReadiness = if (ready) glyphReadiness.copy(speciesResultReady = true) else RecognitionGlyphReadiness()
            val active = identity
            glyphAvailable = active != null && RecognitionGlyphReadinessContract.isPathReady(
                active, glyphReadiness.descriptor?.speciesKey.orEmpty(),
                glyphReadiness.descriptor?.speciesName.orEmpty(), glyphReadiness,
            )
        }
    }

    fun onGlyphPathReady(readiness: RecognitionGlyphReadiness, currentIdentity: RecognitionSceneIdentity? = null) {
        if (!isCurrent(currentIdentity)) return
        val descriptor = readiness.descriptor
        val valid = descriptor != null &&
            RecognitionGlyphReadinessContract.isPathReady(descriptor.identity, descriptor.speciesKey, descriptor.speciesName, readiness) &&
            descriptor.identity == identity
        val glyphKey = descriptor?.let { "${it.speciesKey}:${it.speciesName}" }
        if (valid && glyphAvailable && glyphReadiness.descriptor == descriptor && acceptedGlyphPathReceiptKey == glyphKey) {
            return
        }
        glyphReadiness = if (valid) readiness.copy(
            glyphRevealRendered = false,
            nameStable = false,
            renderReceipt = null,
            framePresentedReceipt = null,
            surfaceProofReceipt = null,
        ) else RecognitionGlyphReadiness(speciesResultReady = readiness.speciesResultReady)
        glyphAvailable = valid
        glyphRevealComplete = false
        if (valid) {
            val accepted = emitGateProducerReceipt(
                RecognitionGateId.GLYPH_PATH,
                sourceEvent = "GLYPH_PATH_READY:${descriptor?.speciesKey.orEmpty()}",
                stage = currentStage,
                kfId = "KF15",
                contentHash = descriptor?.speciesKey,
                nowMs = currentReceiptTimestampMs(),
            )
            if (accepted) acceptedGlyphPathReceiptKey = glyphKey
        }
    }

    fun onGlyphRevealRendered(readiness: RecognitionGlyphReadiness, currentIdentity: RecognitionSceneIdentity? = null): Boolean {
        if (!isCurrent(currentIdentity)) return false
        if (currentStage != RecognitionSceneStage.SPECIES_NAME_REVEAL) return false
        val descriptor = glyphReadiness.descriptor ?: return false
        if (readiness.descriptor != descriptor ||
            !RecognitionGlyphReadinessContract.isRendered(
                descriptor.identity, descriptor.speciesKey, descriptor.speciesName, readiness,
            )
        ) return false
        glyphReadiness = readiness.copy(nameStable = false)
        glyphAvailable = true
        glyphRevealComplete = true
        bumpEventSequence()
        return true
    }

    /** Accepts Glyph name stability only from a decoded, nonblank Android PixelCopy proof. */
    fun onGlyphVisualStable(
        receipt: RecognitionGlyphSurfaceProofReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        val active = identity ?: return false
        if (!isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.SPECIES_NAME_REVEAL) return false
        val descriptor = glyphReadiness.descriptor ?: return false
        if (!glyphRevealComplete || !receipt.matches(
                expectedIdentity = active,
                expectedSpeciesKey = descriptor.speciesKey,
                expectedSpeciesName = descriptor.speciesName,
                expectedPathId = descriptor.pathId,
                expectedGeometryVersion = descriptor.geometryVersion,
            )
        ) return false
        val stableReadiness = glyphReadiness.copy(nameStable = true, surfaceProofReceipt = receipt)
        if (!RecognitionGlyphReadinessContract.isNameStableClaim(
                active, descriptor.speciesKey, descriptor.speciesName, stableReadiness,
            )
        ) return false
        glyphReadiness = stableReadiness
        stageOutcomes[RecognitionSceneStage.SPECIES_NAME_REVEAL] = RecognitionSceneStageOutcome.COMPLETED
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            sourceEvent = "GLYPH_NAME_STABLE_PIXELCOPY:${receipt.frameSequence}",
            stage = currentStage,
            kfId = RecognitionGlyphSurfaceProofReceipt.CHECKPOINT_ID,
            geometryVersion = receipt.geometryVersion,
            contentHash = receipt.pixelCopyPngSha256,
            nowMs = receipt.observedAtUptimeMs,
        )
        return true
    }

    private var glyphAvailable = false

    fun onOrbCoreDissolveRendered(receipt: RecognitionOrbCoreDissolveReceipt): Boolean {
        val active = identity ?: return false
        if (!isCurrent(receipt.identity) || currentStage != RecognitionSceneStage.ORB_TO_NAME ||
            !RecognitionOrbCoreDissolveContract.isComplete(active, receipt)
        ) return false
        orbCoreDissolveReceipt = receipt
        orbToGlyphComplete = true
        stageOutcomes[RecognitionSceneStage.ORB_TO_NAME] = RecognitionSceneStageOutcome.COMPLETED
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            sourceEvent = "ORB_CORE_DISSOLVE_RENDERED:${receipt.drawPassSequence}",
            stage = currentStage,
            kfId = "KF15",
            geometryVersion = lastObservedGeometryVersion.takeIf { it > 0L },
            contentHash = receipt.identity.photoSha256,
            nowMs = currentReceiptTimestampMs(),
        )
        return true
    }

    fun orbCoreDissolveReceiptSnapshot(): RecognitionOrbCoreDissolveReceipt? = orbCoreDissolveReceipt

    fun onSceneTransitionComplete(
        stage: RecognitionSceneStage,
        currentIdentity: RecognitionSceneIdentity? = null,
    ) {
        if (!isCurrent(currentIdentity)) return
        when (stage) {
            RecognitionSceneStage.ORB_TO_NAME -> Unit
            RecognitionSceneStage.SPECIES_NAME_REVEAL -> Unit
            RecognitionSceneStage.RESIDUE_SETTLE -> Unit
            else -> Unit
        }
    }

    fun onResidueRenderComplete(
        receipt: RecognitionResidueRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.RESIDUE_SETTLE ||
            receipt.identity != identity || !RecognitionResidueRenderContract.isComplete(receipt)
        ) return false
        val existing = residueRenderReceipt
        if (existing != null && receipt.drawPassSequence <= existing.drawPassSequence) return false
        residueRenderReceipt = receipt
        residueSettleComplete = true
        stageOutcomes[RecognitionSceneStage.RESIDUE_SETTLE] = RecognitionSceneStageOutcome.COMPLETED
        bumpEventSequence()
        emitGateProducerReceipt(
            RecognitionGateId.RESIDUE_SETTLE_RENDER,
            sourceEvent = "RESIDUE_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = "KF24",
            contentHash = receipt.identity.photoSha256,
            nowMs = currentReceiptTimestampMs(),
        )
        return true
    }

    /** Non-mutating preflight used by the Attempt-level SessionStore/Controller transaction. */
    fun canAcceptResultHandoffEvent(event: RecognitionResultHandoffEvent): String? {
        val active = identity ?: return "SCENE_IDENTITY_MISSING"
        if (event.identity != active) return "STALE_OR_MISMATCHED_ATTEMPT"
        if (!RecognitionResultHandoffContract.isNextEventSequence(event.eventSequence, lastResultHandoffEventSequence)) {
            return "EVENT_SEQUENCE_NOT_CONTIGUOUS"
        }
        if (!RecognitionResultHandoffContract.hasStrictlyLaterTimestamp(event.monotonicTimestampMs, lastResultHandoffTimestampMs) ||
            event.geometryVersion <= 0L ||
            event.geometryVersion !in resultGeometryVersions || resultGeometryState != SceneGeometryState.READY
        ) return "RESULT_GEOMETRY_NOT_CURRENT"
        if (event.stage != currentStage || event.renderStatus != "READY" || event.progress < .999f ||
            !event.progress.isFinite() || event.eventProducer.isBlank() ||
            event.eventConsumer != RECOGNITION_RESULT_HANDOFF_EVENT_CONSUMER ||
            event.source.isBlank() || event.target.isBlank() || event.feedback.isBlank() || event.resultIdentity.isBlank()
        ) return "EVENT_NOT_COMPLETE_OR_STAGE_MISMATCH"
        if (event.identity.photoSha256.isNullOrBlank() || event.identity.photoContentVersion < 0L) {
            return "PHOTO_IDENTITY_INVALID"
        }
        val originalPath = fishPathSnapshot
        if (originalPath != null && (event.pathId != originalPath.returnPathId ||
                event.maskSha256 != originalPath.maskSha256 || event.maskVersion != originalPath.maskVersion ||
                event.pathGeometryVersion != originalPath.geometryVersion ||
                event.pStarNormalizedSource != originalPath.pStarNormalizedSource ||
                event.pathSegments != originalPath.returnPathSegments)
        ) return "PROCESSING_PATH_IDENTITY_MISMATCH"
        if (originalPath == null && (event.pathId != null || event.maskSha256 != null || event.maskVersion != null ||
                event.pathGeometryVersion != null || event.pStarNormalizedSource != null || event.pathSegments.isNotEmpty())
        ) {
            return "UNTRUSTED_PATH_MUST_NOT_BE_PROMOTED"
        }
        if (!RecognitionResultHandoffContract.isNext(event.substage, completedResultHandoffSubstages)) {
            return "RESULT_SUBSTAGE_OUT_OF_ORDER"
        }
        val expectedReadiness = glyphReadiness.copy(
            nameStable = event.substage == ResultHandoffSubstage.NAME_STABLE || glyphReadiness.nameStable,
        )
        val native = event.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT
        val nativeReceipt = event.nativeNameRenderReceipt ?: acceptedNativeNameRenderReceipt
        if (event.substage == ResultHandoffSubstage.NAME_STABLE) {
            if (native) {
                val fallbackAuthorized = stageOutcome(RecognitionSceneStage.ORB_TO_NAME) in DEGRADED_STAGE_OUTCOMES ||
                    stageOutcome(RecognitionSceneStage.SPECIES_NAME_REVEAL) in DEGRADED_STAGE_OUTCOMES
                if (!fallbackAuthorized || event.degradationReason.isNullOrBlank() ||
                    event.degradationReason != lastGateFailureCode || event.glyphReadiness != null || nativeReceipt == null ||
                    nativeReceipt.speciesKey != event.resultIdentity ||
                    !nativeReceipt.matches(active, event.resultIdentity, nativeReceipt.speciesName, event.geometryVersion)
                ) return "NATIVE_NAME_RENDER_RECEIPT_INVALID_OR_UNAUTHORIZED"
            } else {
                val descriptor = glyphReadiness.descriptor ?: return "GLYPH_PATH_NOT_READY"
                if (event.glyphReadiness != expectedReadiness || event.resultIdentity != descriptor.speciesKey ||
                    !RecognitionGlyphReadinessContract.isRendered(
                        active, descriptor.speciesKey, descriptor.speciesName, expectedReadiness,
                    ) || !RecognitionGlyphReadinessContract.isNameStableClaim(
                        active, descriptor.speciesKey, descriptor.speciesName, expectedReadiness,
                    )
                ) return "GLYPH_PATH_OR_RENDER_IDENTITY_MISMATCH"
            }
        } else {
            if (event.namePresentationMode != acceptedNamePresentationMode) return "NAME_PRESENTATION_MODE_CHANGED"
            if (native) {
                if (event.glyphReadiness != null || nativeReceipt == null ||
                    nativeReceipt != acceptedNativeNameRenderReceipt || nativeReceipt.speciesKey != event.resultIdentity ||
                    !nativeReceipt.matches(active, event.resultIdentity, nativeReceipt.speciesName, event.geometryVersion)
                ) return "NATIVE_NAME_RECEIPT_IDENTITY_CHANGED"
            } else {
                val descriptor = glyphReadiness.descriptor ?: return "GLYPH_PATH_NOT_READY"
                if (event.glyphReadiness != expectedReadiness || event.resultIdentity != descriptor.speciesKey ||
                    !RecognitionGlyphReadinessContract.isRendered(
                        active, descriptor.speciesKey, descriptor.speciesName, expectedReadiness,
                    ) || !glyphReadiness.nameStable
                ) return "GLYPH_PATH_OR_RENDER_IDENTITY_MISMATCH"
            }
        }
        val prerequisites = when (event.substage) {
            ResultHandoffSubstage.NAME_STABLE -> currentStage == RecognitionSceneStage.SPECIES_NAME_REVEAL &&
                event.stage == RecognitionSceneStage.SPECIES_NAME_REVEAL && event.progress >= .999f &&
                if (native) nativeReceipt != null else glyphAvailable && glyphRevealComplete
            ResultHandoffSubstage.PHOTO_SETTLE -> currentStage == RecognitionSceneStage.RESIDUE_SETTLE &&
                event.stage == RecognitionSceneStage.RESIDUE_SETTLE && event.progress >= .999f
            ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> photoFirstFrameCommitted &&
                currentStage == RecognitionSceneStage.RESIDUE_SETTLE && event.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                ResultHandoffSubstage.PHOTO_SETTLE in completedResultHandoffSubstages
            ResultHandoffSubstage.RESULT_INFO_ARRIVAL ->
                currentStage == RecognitionSceneStage.RESIDUE_SETTLE && event.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                    ResultHandoffSubstage.RESULT_SCENE_HANDOFF in completedResultHandoffSubstages &&
                    RecognitionResultInfoRenderContract.isComplete(
                        active, event.resultIdentity, event.geometryVersion, event.resultInfoRenderReceipt,
                    )
            ResultHandoffSubstage.RESULT_SCENE_STABLE -> {
                val settleAccepted = acceptedEnergyEventTrace.any {
                    it.feedback == EnergyFeedback.SETTLE && it.stage == RecognitionSceneStage.RESIDUE_SETTLE
                }
                val priorSubstages = ResultHandoffSubstage.entries.dropLast(1).toSet()
                if (native) {
                    currentStage == RecognitionSceneStage.RESIDUE_SETTLE && event.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                        event.progress >= .999f && completedResultHandoffSubstages.containsAll(priorSubstages) &&
                        RecognitionBusinessResultStableContract.isComplete(
                            active, event.resultIdentity, event.geometryVersion,
                            completedResultHandoffSubstages, event.businessStableRenderReceipt,
                        )
                } else {
                    currentStage == RecognitionSceneStage.RESIDUE_SETTLE && event.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                        event.progress >= .999f && residueSettleComplete && settleAccepted &&
                        RecognitionResultStableRenderContract.isComplete(
                            active, event.resultIdentity, event.geometryVersion, event.resultStableRenderReceipt,
                        ) && completedResultHandoffSubstages.containsAll(priorSubstages)
                }
            }
        }
        if (!prerequisites) return "SUBSTAGE_PREREQUISITES_MISSING"
        return null
    }

    /** Commit Result ownership only after this Controller accepted the exact handoff ACK event. */
    fun transferResultSceneOwnership(receipt: RecognitionSceneOwnerTransferReceipt): Boolean {
        if (!receipt.isValid()) return false
        val active = identity ?: return false
        if (receipt.recognitionSessionId != active.sessionId || receipt.attemptId != active.attemptId ||
            receipt.photoId != active.imageId || receipt.photoIdentityHash != active.photoSha256 ||
            acceptedResultHandoffEvents.none {
                it.substage == ResultHandoffSubstage.RESULT_SCENE_HANDOFF &&
                    it.eventSequence == receipt.handoffAckEventSequence && it.identity == active
            }
        ) return false
        val existing = resultSceneOwnerTransferReceiptId
        if (existing != null) return existing == receipt.receiptId
        resultSceneOwnerTransferReceiptId = receipt.receiptId
        bumpEventSequence()
        return true
    }

    fun abortResultSceneOwnershipTransfer(receipt: RecognitionSceneOwnerTransferReceipt): Boolean {
        if (resultSceneOwnerTransferReceiptId != receipt.receiptId) return false
        resultSceneOwnerTransferReceiptId = null
        return true
    }

    fun resultSceneOwnerTransferReceiptId(): String? = resultSceneOwnerTransferReceiptId

    /** Result milestones are accepted only against this Attempt's measured geometry and path. */
    fun acceptResultHandoffEvent(event: RecognitionResultHandoffEvent): RecognitionResultHandoffReceipt {
        val rejection = canAcceptResultHandoffEvent(event)
        if (rejection != null) return RecognitionResultHandoffReceipt(false, rejection, resultSceneStable)
        val expectedReadiness = glyphReadiness.copy(
            nameStable = event.substage == ResultHandoffSubstage.NAME_STABLE || glyphReadiness.nameStable,
        )
        completedResultHandoffSubstages += event.substage
        if (event.substage == ResultHandoffSubstage.NAME_STABLE) {
            acceptedNamePresentationMode = event.namePresentationMode
            if (event.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT) {
                acceptedNativeNameRenderReceipt = event.nativeNameRenderReceipt
            } else {
                glyphReadiness = expectedReadiness
            }
        }
        acceptedResultHandoffEvents += event
        lastResultHandoffEventSequence = event.eventSequence
        lastResultHandoffTimestampMs = event.monotonicTimestampMs
        if (event.substage == ResultHandoffSubstage.RESULT_SCENE_STABLE) {
            resultSceneStable = event.namePresentationMode == RecognitionNamePresentationMode.GLYPH
            resultDeliveryOutcome = if (resultSceneStable) RecognitionResultDeliveryOutcome.FULL_REVEAL_PASS
                else RecognitionResultDeliveryOutcome.DEGRADED_COMPLETED
            bumpEventSequence()
            closeCurrentStage(event.monotonicTimestampMs, eventSequence)
        }
        val gateId = when (event.substage) {
            ResultHandoffSubstage.NAME_STABLE -> if (event.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT) {
                RecognitionGateId.NATIVE_NAME_PRESENTATION
            } else RecognitionGateId.GLYPH_REVEAL_NAME_STABLE
            ResultHandoffSubstage.PHOTO_SETTLE -> RecognitionGateId.PHOTO_SETTLE
            ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> RecognitionGateId.HANDOFF_ACK
            ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> RecognitionGateId.RESULT_INFO_ARRIVAL
            ResultHandoffSubstage.RESULT_SCENE_STABLE -> RecognitionGateId.RESULT_SCENE_STABLE
        }
        emitGateProducerReceipt(
            gateId,
            sourceEvent = if (event.substage == ResultHandoffSubstage.NAME_STABLE &&
                event.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT
            ) "NATIVE_NAME_PRESENTED:${event.eventSequence}" else "RESULT_HANDOFF:${event.substage.name}:${event.eventSequence}",
            stage = event.stage,
            kfId = when (event.substage) {
                ResultHandoffSubstage.NAME_STABLE -> if (event.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT) "KF18_NATIVE" else "KF18"
                ResultHandoffSubstage.PHOTO_SETTLE -> "KF21"
                ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> "KF22"
                ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> "KF23"
                ResultHandoffSubstage.RESULT_SCENE_STABLE -> "KF24"
            },
            geometryVersion = event.geometryVersion,
            contentHash = event.resultIdentity,
            snapshotId = null,
            nowMs = currentReceiptTimestampMs(event.monotonicTimestampMs),
            measuredAtMonotonicMs = event.monotonicTimestampMs.coerceAtLeast(0L),
        )
        return RecognitionResultHandoffReceipt(true, resultSceneStable = resultSceneStable)
    }

    /** Compensation hook used when SessionStore rejects an event after Controller accepted it. */
    fun rollbackResultHandoffEvent(event: RecognitionResultHandoffEvent): Boolean {
        val last = acceptedResultHandoffEvents.lastOrNull() ?: return false
        if (last != event) return false
        acceptedResultHandoffEvents.removeAt(acceptedResultHandoffEvents.lastIndex)
        completedResultHandoffSubstages.remove(event.substage)
        if (event.substage == ResultHandoffSubstage.NAME_STABLE) {
            if (event.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT) {
                acceptedNamePresentationMode = null
                acceptedNativeNameRenderReceipt = null
            } else {
                glyphReadiness = glyphReadiness.copy(nameStable = false)
            }
        }
        if (event.substage == ResultHandoffSubstage.RESULT_SCENE_STABLE) {
            resultSceneStable = false
            resultDeliveryOutcome = RecognitionResultDeliveryOutcome.IN_PROGRESS
            if (stageTimeline.lastOrNull()?.stage == RecognitionSceneStage.RESIDUE_SETTLE) {
                stageTimeline.removeAt(stageTimeline.lastIndex)
            }
        }
        val previous = acceptedResultHandoffEvents.lastOrNull()
        lastResultHandoffEventSequence = previous?.eventSequence ?: 0L
        lastResultHandoffTimestampMs = previous?.monotonicTimestampMs ?: 0L
        return true
    }

    /** Update asynchronous Result geometry without changing recognition playback or its SceneClock. */
    fun setResultGeometryState(
        state: SceneGeometryState,
        nowMs: Long,
        currentIdentity: RecognitionSceneIdentity? = null,
        geometryVersions: Set<Long> = emptySet(),
    ) {
        if (!isCurrent(currentIdentity)) return
        recordClockObservation(nowMs)
        val acceptedVersions = geometryVersions.takeIf { state == SceneGeometryState.READY }.orEmpty()
        val versionChanged = state == SceneGeometryState.READY && resultGeometryVersions != acceptedVersions
        if (state == resultGeometryState && !versionChanged) return
        // Result geometry is asynchronous presentation data. It cannot freeze or extend the
        // recognition SceneClock, nor invalidate a Processing-path RETURN receipt.
        resultGeometryVersions = acceptedVersions
        resultGeometryState = state
        if (state != SceneGeometryState.READY || acceptedVersions.isEmpty()) {
            acceptedResultHostGeometryContentHash = null
            cachedResultHostGeometryMeasuredAtMs = null
            return
        }
        cachedResultHostGeometryMeasuredAtMs = nowMs.coerceAtLeast(0L)
        submitCachedResultHostGeometryReceipt(nowMs)
    }

    /** Replay already-measured Result host geometry once RESULT_HOST_GEOMETRY Gate is armed. */
    fun resubmitResultHostGeometryIfReady(nowMs: Long = currentReceiptTimestampMs()): Boolean {
        recordClockObservation(nowMs)
        return submitCachedResultHostGeometryReceipt(nowMs)
    }

    private fun submitCachedResultHostGeometryReceipt(nowMs: Long): Boolean {
        if (resultGeometryState != SceneGeometryState.READY || resultGeometryVersions.isEmpty()) return false
        val contentHash = resultGeometryVersions.sorted().joinToString(",")
        if (acceptedResultHostGeometryContentHash == contentHash) return true
        val measuredAt = cachedResultHostGeometryMeasuredAtMs ?: nowMs.coerceAtLeast(0L)
        val accepted = emitGateProducerReceipt(
            RecognitionGateId.RESULT_HOST_GEOMETRY,
            sourceEvent = "RESULT_HOST_GEOMETRY_READY:$contentHash",
            stage = currentStage,
            kfId = "KF18",
            geometryVersion = resultGeometryVersions.maxOrNull(),
            contentHash = contentHash,
            nowMs = currentReceiptTimestampMs(nowMs),
            measuredAtMonotonicMs = measuredAt,
        )
        if (accepted) acceptedResultHostGeometryContentHash = contentHash
        return accepted
    }

    /** Accept one current, non-duplicate event and use it to unlock the next semantic state. */
    fun recordEnergyEvent(
        frame: RecognitionSceneFrame,
        event: EnergyEvent,
    ): Boolean = recordEnergyEventWithReason(frame, event).accepted

    fun recordEnergyEventWithReason(
        frame: RecognitionSceneFrame,
        event: EnergyEvent,
    ): EnergyEventAcceptanceResult {
        fun reject(reason: EnergyEventRejectionReason): EnergyEventAcceptanceResult {
            pendingEnergyPathRenderReceipts.remove(event.eventId)
            lastRejectedEnergyEvent = EnergyEventRejectionDiagnostic(event, reason, frame.stageProgress, modelGates)
            return EnergyEventAcceptanceResult(false, reason)
        }
        val active = identity
        if (!frame.isIdentityValid || (active != null && frame.identity != active)) {
            return reject(EnergyEventRejectionReason.EVENT_IDENTITY_MISMATCH)
        }
        if (failed && event.feedback == EnergyFeedback.RETURN) {
            return reject(EnergyEventRejectionReason.EVENT_ATTEMPT_TERMINAL)
        }
        if (!event.hasValidContract()) return reject(EnergyEventRejectionReason.EVENT_CONTRACT_INVALID)
        val eventKey = event.eventId
        if (eventKey in acceptedEnergyEvents) return reject(EnergyEventRejectionReason.EVENT_DUPLICATE)
        if (event.feedback == EnergyFeedback.RELEASE && event.stage == RecognitionSceneStage.ORB_RELEASE && releasePathReady) {
            return reject(EnergyEventRejectionReason.EVENT_DUPLICATE)
        }
        if (event.feedback == EnergyFeedback.ARRIVE && event.stage == RecognitionSceneStage.PERIMETER_ARRIVAL && perimeterArrivalPresented) {
            return reject(EnergyEventRejectionReason.EVENT_DUPLICATE)
        }
        if (event.stage != frame.stage || currentStage != frame.stage) {
            return reject(EnergyEventRejectionReason.EVENT_STAGE_MISMATCH)
        }
        if (frame.stageProgress < .999f) return reject(EnergyEventRejectionReason.EVENT_NOT_AT_STAGE_COMPLETION)
        if (event.eventSequence != frame.eventSequence || event.eventSequence != eventSequence ||
            event.eventSequence <= lastAcceptedEventSequence
        ) return reject(EnergyEventRejectionReason.EVENT_SEQUENCE_MISMATCH)
        if (event.sessionId != frame.identity.sessionId || event.attemptId != frame.identity.attemptId ||
            event.imageId != frame.identity.imageId || event.photoSha256 != frame.identity.photoSha256 ||
            event.photoContentVersion != frame.identity.photoContentVersion
        ) return reject(EnergyEventRejectionReason.EVENT_IDENTITY_MISMATCH)
        if (event.monotonicTimestampMs < 0L || event.monotonicTimestampMs > frame.monotonicTimestampMs ||
            event.monotonicTimestampMs != frame.monotonicTimestampMs ||
            event.referenceMs != frame.opticalReferenceElapsedMs ||
            event.monotonicTimestampMs < lastAcceptedEventTimestampMs
        ) return reject(EnergyEventRejectionReason.EVENT_TIMESTAMP_MISMATCH)
        if (event.geometryVersion != frame.geometryVersion) {
            return reject(EnergyEventRejectionReason.EVENT_GEOMETRY_MISMATCH)
        }
        if (event.pathId.isNullOrBlank() || event.renderStatus in setOf("PENDING", "PATH_PENDING")) {
            return reject(EnergyEventRejectionReason.EVENT_PATH_PENDING)
        }
        if (event.sourceHost != event.source.name || event.targetHost != event.target.name ||
            event.renderStatus != "READY" || !event.hasRenderablePath()
        ) return reject(EnergyEventRejectionReason.EVENT_PATH_INVALID)
        if (!event.level.isFinite() || event.level <= 0f || event.level > 1f) {
            return reject(EnergyEventRejectionReason.EVENT_INVALID)
        }
        if (event.feedback == EnergyFeedback.ARRIVE && event.stage == RecognitionSceneStage.PERIMETER_ARRIVAL) {
            if (!perimeterArrivalPathReady || perimeterArrivalPathId == null) {
                return reject(EnergyEventRejectionReason.EVENT_PATH_PENDING)
            }
            if (event.pathId != perimeterArrivalPathId ||
                event.geometryVersion != perimeterArrivalGeometryVersion ||
                event.pathGeometry != perimeterArrivalPathGeometry
            ) return reject(EnergyEventRejectionReason.EVENT_PATH_INVALID)
        }
        if (event.feedback == EnergyFeedback.ABSORB && event.stage in setOf(
                RecognitionSceneStage.PATH_TO_FISH,
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
            )
        ) {
            if (revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
                !maskTrusted || event.pathId != activeFishContactPathId ||
                activeMaskGeometryVersion != frame.geometryVersion
            ) return reject(EnergyEventRejectionReason.EVENT_MASK_IDENTITY_MISMATCH)
            if (activeMaskContactPointNormalizedSource == null ||
                (event.pathMaskSha256 != null && event.pathMaskSha256 != activeMaskSha256) ||
                (event.pathMaskVersion != null && event.pathMaskVersion != activeMaskVersion) ||
                (event.pathContactPointNormalizedSource != null &&
                    event.pathContactPointNormalizedSource != activeMaskContactPointNormalizedSource)
            ) return reject(EnergyEventRejectionReason.EVENT_PSTAR_BIND_MISMATCH)
            val acceptedPathId = fishContactPathId
            if (acceptedPathId != null && acceptedPathId != event.pathId) {
                return reject(EnergyEventRejectionReason.EVENT_MASK_IDENTITY_MISMATCH)
            }
        }
        if (event.feedback == EnergyFeedback.RETURN && event.source == EnergyAnchor.FISH_CONTOUR) {
            val snapshot = fishPathSnapshot
                ?: return reject(EnergyEventRejectionReason.EVENT_PSTAR_BIND_MISMATCH)
            if (event.pathId != fishContactPathId || event.pathId != snapshot.returnPathId ||
                event.pathSegments != snapshot.returnPathSegments ||
                event.pathMaskSha256 != snapshot.maskSha256 ||
                event.pathMaskVersion != snapshot.maskVersion ||
                event.pathGeometryVersion != snapshot.geometryVersion ||
                event.pathContactPointNormalizedSource != snapshot.pStarNormalizedSource
            ) return reject(EnergyEventRejectionReason.EVENT_PSTAR_BIND_MISMATCH)
        }
        if (event.feedback == EnergyFeedback.RETURN && event.source == EnergyAnchor.PHOTO_PERIMETER &&
            revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY
        ) {
            val route = orbOnlyReturnPathSnapshot
                ?: return reject(EnergyEventRejectionReason.EVENT_PATH_PENDING)
            if (event.pathId != route.pathId || event.pathGeometryVersion != route.geometryVersion ||
                event.pathMaskSha256 != null || event.pathMaskVersion != null ||
                event.pathContactPointNormalizedSource != null || event.pathSegments.isNotEmpty() ||
                event.pathGeometry?.isValid() != true
            ) return reject(EnergyEventRejectionReason.EVENT_PATH_INVALID)
        }
        if (event.feedback == EnergyFeedback.RETURN) {
            val receipt = orbReturnRenderReceipt
            if (receipt == null) {
                val pending = pendingReturnEnergyEvents[event.eventId]
                if (pending != null && pending.second != event) {
                    return reject(EnergyEventRejectionReason.EVENT_DUPLICATE)
                }
                if (pending == null && pendingReturnEnergyEvents.size >= MAX_PENDING_RETURN_ENERGY_EVENTS) {
                    return reject(EnergyEventRejectionReason.EVENT_RETURN_RENDER_RECEIPT_QUEUE_FULL)
                }
                pendingReturnEnergyEvents[event.eventId] = frame to event
                return EnergyEventAcceptanceResult(false, EnergyEventRejectionReason.EVENT_RETURN_RENDER_RECEIPT_PENDING)
            }
            if (receipt.identity != frame.identity || receipt.stage != event.stage ||
                receipt.pathId != event.pathId || receipt.resultGeometryVersion != event.geometryVersion ||
                receipt.pathGeometry != event.pathGeometry || receipt.pathSegments != event.pathSegments ||
                receipt.maskSha256 != event.pathMaskSha256 || receipt.maskVersion != event.pathMaskVersion ||
                receipt.pathGeometryVersion != event.pathGeometryVersion || receipt.renderedProgress < .999f ||
                receipt.renderedSegmentCount != (if (
                    revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
                    fishPathSnapshot != null
                ) 3 else 1)
            ) return reject(EnergyEventRejectionReason.EVENT_RETURN_RENDER_RECEIPT_MISMATCH)
        }
        if (!acceptedEnergyEvents.add(eventKey)) return reject(EnergyEventRejectionReason.EVENT_DUPLICATE)
        if (event.feedback == EnergyFeedback.ABSORB && event.stage in setOf(
                RecognitionSceneStage.PATH_TO_FISH,
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
            )
        ) {
            fishContactPathId = event.pathId
            fishContactPathReady = true
        }
        acceptedEnergyEventTrace += event
        lastAcceptedEventSequence = event.eventSequence
        lastAcceptedEventTimestampMs = event.monotonicTimestampMs
        when (event.feedback) {
            EnergyFeedback.RELEASE -> {
                releasePathReady = event.stage == RecognitionSceneStage.ORB_RELEASE &&
                    event.source == EnergyAnchor.ORB_RIBBON && event.target == EnergyAnchor.PHOTO_PERIMETER
            }
            EnergyFeedback.ARRIVE -> perimeterArrivalPresented = event.stage == RecognitionSceneStage.PERIMETER_ARRIVAL &&
                event.source == EnergyAnchor.PHOTO_PERIMETER && event.target == EnergyAnchor.PHOTO_PATH
            EnergyFeedback.ABSORB -> if (maskTrusted && event.source == EnergyAnchor.PHOTO_PATH &&
                event.target == EnergyAnchor.FISH_CONTOUR
            ) contourValid = true
            EnergyFeedback.RETURN -> {
                orbReturnEventAccepted = event.stage == RecognitionSceneStage.ORB_RETURN &&
                    event.target == EnergyAnchor.ORB_CORE &&
                    event.source in setOf(EnergyAnchor.FISH_CONTOUR, EnergyAnchor.PHOTO_PERIMETER)
                orbReturnComplete = orbReturnEventAccepted && orbReturnRenderReceipt != null
                if (orbReturnComplete) {
                    stageOutcomes[RecognitionSceneStage.ORB_RETURN] = RecognitionSceneStageOutcome.COMPLETED
                }
            }
            EnergyFeedback.TRANSLATE -> Unit
            EnergyFeedback.REVEAL -> Unit
            EnergyFeedback.SETTLE -> Unit // Optical completion requires a Canvas render receipt.
        }
        bumpEventSequence()
        val pendingRender = pendingEnergyPathRenderReceipts.remove(event.eventId)
            ?: pendingEnergyPathRenderReceipts.entries.firstOrNull { matchesEnergyPathRoute(it.value.first, event) }?.let { entry ->
                pendingEnergyPathRenderReceipts.remove(entry.key)
            }
        if (pendingRender != null && matchesEnergyPathRoute(pendingRender.first, event)) {
            commitEnergyPathRenderReceipt(pendingRender.first, pendingRender.second)
        }
        return EnergyEventAcceptanceResult(true)
    }

    fun updateModelJoin(
        detectorReady: Boolean,
        classifierReady: Boolean,
        magicTouchTerminal: Boolean,
        maskTrusted: Boolean,
        contourValid: Boolean,
        contourClosed: Boolean,
        magicTouchFailed: Boolean = false,
        currentIdentity: RecognitionSceneIdentity? = null,
        maskSha256: String = "",
        maskVersion: Long = -1L,
    ) {
        if (!isCurrent(currentIdentity)) return
        this.detectorReady = detectorReady
        this.classifierReady = classifierReady
        if (detectorReady && !maskTerminalCommitted && maskTerminalState == RecognitionMaskTerminalState.PENDING) {
            maskTerminalState = RecognitionMaskTerminalState.RUNNING
        }
        val suppliedMaskSha = maskSha256.trim()
        val nextMaskSha = suppliedMaskSha.takeIf {
            maskTrusted && magicTouchTerminal && maskVersion >= 0L &&
                it.matches(Regex("(?i)^[a-f0-9]{64}$"))
        }?.lowercase()
        val nextMaskVersion = nextMaskSha?.let { maskVersion }
        val proposedMaskState = when {
            !magicTouchTerminal -> if (detectorReady) RecognitionMaskTerminalState.RUNNING else RecognitionMaskTerminalState.PENDING
            magicTouchFailed -> RecognitionMaskTerminalState.FAILED
            maskTrusted && nextMaskSha != null && nextMaskVersion != null -> RecognitionMaskTerminalState.READY_TRUSTED
            else -> RecognitionMaskTerminalState.READY_UNTRUSTED
        }
        if (maskTerminalCommitted && proposedMaskState != maskTerminalState) {
            // Once an authoritative Mask terminal commit has occurred for this Attempt, a
            // conflicting asynchronous join update cannot overwrite the committed terminal state.
            return
        }
        this.magicTouchTerminal = magicTouchTerminal
        this.magicTouchFailed = magicTouchFailed && magicTouchTerminal
        if (!maskTerminalCommitted) {
            maskTerminalState = proposedMaskState
        }
        // Only a *known* replacement identity invalidates the bound FishPath. A transient null
        // (join update that arrives before the Mask SHA/version pair is published, or a late
        // production-inference frame that carries no mask identity yet) must not erase a path that
        // was already validated, because the P* binding is emitted once per stage and the gate is
        // not re-armable after satisfaction.
        val hasReplacementIdentity = nextMaskSha != null && nextMaskVersion != null
        if (hasReplacementIdentity &&
            (nextMaskSha != activeMaskSha256 || nextMaskVersion != activeMaskVersion)
        ) {
            activeMaskSha256 = nextMaskSha
            activeMaskVersion = nextMaskVersion
            invalidateMaskContactPath("model_join_new_identity sha=${nextMaskSha.take(8)} ver=$nextMaskVersion")
            resetFishStabilityWindow(currentReceiptTimestampMs())
        }
        this.maskTrusted = maskTrusted && magicTouchTerminal && nextMaskSha != null && nextMaskVersion != null
        this.contourValid = this.maskTrusted && contourValid
        this.contourClosed = this.maskTrusted && contourClosed
    }

    /**
     * Bind the rendered Stage-05 P* route to the exact trusted Mask and current photo-transform
     * fingerprint. The path ID must be the deterministic ID emitted by WaterLightPathLedger.
     */
    fun onFishContactPathAvailable(
        pathId: String?,
        maskSha256: String,
        maskVersion: Long,
        geometryVersion: Long,
        contactPointNormalizedSource: WaterLightPathPoint,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity)) return false
        if (revealDecisionState in setOf(
                RecognitionRevealDecisionState.ORB_ONLY_READY,
                RecognitionRevealDecisionState.STATIC_RESULT,
                RecognitionRevealDecisionState.RECOGNITION_FAILED,
                RecognitionRevealDecisionState.CANCELLED,
            )
        ) return false
        val activeIdentity = identity ?: return false
        val suppliedMaskSha = maskSha256.trim()
        val normalizedMaskSha = suppliedMaskSha.takeIf {
            it.matches(Regex("(?i)^[a-f0-9]{64}$"))
        }?.lowercase() ?: return false
        if (!maskTrusted || activeMaskSha256 != normalizedMaskSha || activeMaskVersion != maskVersion ||
            maskVersion < 0L || geometryVersion <= 0L || !photoTransformReady ||
            activePhotoGeometryVersion != geometryVersion ||
            !contactPointNormalizedSource.isValid() ||
            contactPointNormalizedSource.x !in 0f..1f ||
            contactPointNormalizedSource.y !in 0f..1f
        ) return false
        val expectedPathId = "waterlight:${activeIdentity.sessionId}:${activeIdentity.attemptId}:${activeIdentity.imageId}:" +
            "${activeIdentity.photoContentVersion}:$geometryVersion:mask:${suppliedMaskSha.take(16)}:$maskVersion:" +
            "${String.format(java.util.Locale.US, "%.6f", contactPointNormalizedSource.x)}:" +
            String.format(java.util.Locale.US, "%.6f", contactPointNormalizedSource.y)
        if (pathId.isNullOrBlank() || pathId != expectedPathId) return false
        val existingPathId = activeFishContactPathId
        val existingPoint = activeMaskContactPointNormalizedSource
        if ((existingPathId != null && existingPathId != pathId) ||
            (existingPoint != null && existingPoint != contactPointNormalizedSource)
        ) return false
        activeMaskGeometryVersion = geometryVersion
        activeMaskContactPointNormalizedSource = contactPointNormalizedSource
        activeFishContactPathId = pathId
        if (acceptedMaskContactPathReceiptId != pathId) {
            val accepted = emitGateProducerReceipt(
                RecognitionGateId.MASK_CONTOUR_PSTAR,
                sourceEvent = "PSTAR_PATH_VALIDATED:$pathId",
                stage = currentStage,
                kfId = "KF10",
                geometryVersion = geometryVersion,
                contentHash = normalizedMaskSha,
                nowMs = currentReceiptTimestampMs(),
            )
            if (accepted) acceptedMaskContactPathReceiptId = pathId
        }
        return true
    }

    /** Validate the Controller endpoint without publishing a downstream-visible binding. */
    fun prepareFishPathSnapshot(
        snapshot: RecognitionSnapshot,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || !snapshot.isValid()) return false
        val active = identity ?: return false
        if (snapshot.sessionId != active.sessionId ||
            snapshot.attemptId != active.attemptId || snapshot.imageId != active.imageId ||
            snapshot.photoSha256 != active.photoSha256 || snapshot.photoContentVersion != active.photoContentVersion ||
            !maskTrusted || snapshot.maskSha256 != activeMaskSha256 || snapshot.maskVersion != activeMaskVersion ||
            snapshot.geometryVersion != activeMaskGeometryVersion ||
            snapshot.pStarNormalizedSource != activeMaskContactPointNormalizedSource ||
            snapshot.fishPathId != activeFishContactPathId || snapshot.fishPathId != fishContactPathId ||
            snapshot.returnPathId != fishContactPathId
        ) return false
        val current = fishPathSnapshot
        if (current != null && current != snapshot) return false
        val prepared = preparedFishPathSnapshot
        if (prepared != null && prepared != snapshot) return false
        preparedFishPathSnapshot = snapshot
        return true
    }

    /** Controller commits only the exact immutable snapshot named by the shared coordinator receipt. */
    fun commitFishPathBinding(
        receipt: RecognitionPathBindingCommitReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!receipt.isValid() || !isCurrent(currentIdentity)) return false
        val active = identity ?: return false
        val candidate = preparedFishPathSnapshot ?: fishPathSnapshot ?: return false
        val expectedHash = candidate.calculateContentSha256()
        val pathIdentity = receipt.identity
        if (pathIdentity.recognitionSessionId != active.sessionId || pathIdentity.attemptId != active.attemptId ||
            pathIdentity.photoId != active.imageId || pathIdentity.photoIdentityHash != active.photoSha256 ||
            pathIdentity.pathSnapshotContentHash != expectedHash || pathIdentity.fishPathId != candidate.fishPathId ||
            pathIdentity.maskSha256 != candidate.maskSha256 || pathIdentity.maskVersion != candidate.maskVersion ||
            pathIdentity.geometryVersion != candidate.geometryVersion
        ) return false
        if (fishPathSnapshot != null && fishPathSnapshot != candidate) return false
        fishPathSnapshot = candidate
        fishPathBindingCommitReceiptId = receipt.receiptId
        preparedFishPathSnapshot = null
        bumpEventSequence()
        return true
    }

    /** Compensation is valid only before the caller publishes the shared commit receipt. */
    fun abortFishPathBinding(receipt: RecognitionPathBindingCommitReceipt): Boolean {
        val current = identity ?: return false
        if (receipt.identity.attemptId != current.attemptId ||
            receipt.identity.recognitionSessionId != current.sessionId
        ) return false
        val candidate = preparedFishPathSnapshot ?: fishPathSnapshot ?: return false
        if (candidate.calculateContentSha256() != receipt.identity.pathSnapshotContentHash) return false
        preparedFishPathSnapshot = null
        if (fishPathSnapshot == candidate) {
            fishPathSnapshot = null
            fishPathBindingCommitReceiptId = null
        }
        return true
    }

    /** Clears only provisional prepared state when coordinator prepare fails before commit. */
    fun clearPreparedFishPathSnapshot() {
        preparedFishPathSnapshot = null
    }

    /** Compatibility path for controller-only fixtures; production uses the shared coordinator. */
    fun onFishPathSnapshot(
        snapshot: RecognitionSnapshot,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!prepareFishPathSnapshot(snapshot, currentIdentity)) return false
        val active = identity ?: return false
        val receipt = RecognitionPathBindingCommitReceipt(
            receiptId = "controller-fixture:${active.attemptId}:${snapshot.calculateContentSha256()}",
            identity = RecognitionPathBindingIdentity(
                recognitionSessionId = snapshot.sessionId,
                attemptId = snapshot.attemptId,
                photoId = snapshot.imageId,
                photoIdentityHash = snapshot.photoSha256,
                pathSnapshotContentHash = snapshot.calculateContentSha256(),
                fishPathId = snapshot.fishPathId,
                maskSha256 = snapshot.maskSha256,
                maskVersion = snapshot.maskVersion,
                geometryVersion = snapshot.geometryVersion,
            ),
            committedAtUptimeMs = snapshot.creationTimestampMonotonicMs,
        )
        return commitFishPathBinding(receipt, currentIdentity)
    }

    /** Stores only the real Processing ledger route used by the ORB_ONLY_READY branch. */
    fun onOrbOnlyReturnPathAvailable(
        snapshot: RecognitionOrbOnlyReturnPathSnapshot,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (!isCurrent(currentIdentity) || !snapshot.isValid()) return false
        val active = identity ?: return false
        if (snapshot.sessionId != active.sessionId || snapshot.attemptId != active.attemptId ||
            snapshot.imageId != active.imageId || snapshot.photoSha256 != active.photoSha256 ||
            snapshot.photoContentVersion != active.photoContentVersion
        ) return false
        val current = orbOnlyReturnPathSnapshot
        if (current != null && current != snapshot) return false
        orbOnlyReturnPathSnapshot = snapshot
        return true
    }

    /** Accepts only a Canvas receipt for the current Result-host RETURN route. */
    fun onOrbReturnRenderComplete(
        receipt: RecognitionOrbReturnRenderReceipt,
        currentIdentity: RecognitionSceneIdentity? = null,
    ): Boolean {
        if (orbReturnRenderReceipt == receipt) return true
        if (failed || !isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.ORB_RETURN) return false
        val active = identity ?: return false
        if (!RecognitionOrbReturnRenderContract.isComplete(
                identity = active,
                snapshot = fishPathSnapshot.takeIf {
                    revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY
                },
                resultGeometryVersion = receipt.resultGeometryVersion,
                receipt = receipt,
                orbOnlySnapshot = orbOnlyReturnPathSnapshot.takeIf {
                    revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY
                },
            )
        ) return false
        val previous = orbReturnRenderReceipt
        if (previous != null && receipt.drawPassSequence <= previous.drawPassSequence) return false
        orbReturnRenderReceipt = receipt
        // The EnergyEvent and Canvas callback can arrive in either order. Re-run the normal
        // receipt contract for a queued event from this exact Attempt/stage; that contract will
        // accept an exact route or record a concrete mismatch, while stale identities remain
        // isolated in their original Attempt and are cleared at reset.
        val pendingReturns = pendingReturnEnergyEvents.values.filter { (frame, event) ->
            frame.identity == receipt.identity && event.stage == receipt.stage
        }
        pendingReturns.forEach { pendingReturn ->
            pendingReturnEnergyEvents.remove(pendingReturn.second.eventId)
            recordEnergyEventWithReason(pendingReturn.first, pendingReturn.second)
        }
        bumpEventSequence()
        orbReturnComplete = orbReturnEventAccepted
        if (orbReturnComplete) {
            stageOutcomes[RecognitionSceneStage.ORB_RETURN] = RecognitionSceneStageOutcome.COMPLETED
        }
        emitGateProducerReceipt(
            RecognitionGateId.RETURN_RENDER,
            sourceEvent = "ORB_RETURN_RENDER_RECEIPT:${receipt.drawPassSequence}",
            stage = receipt.stage,
            kfId = "KF14",
            geometryVersion = receipt.resultGeometryVersion,
            contentHash = receipt.pathId,
            snapshotId = fishPathSnapshot?.fishPathId,
            snapshotContentHash = fishPathSnapshot?.calculateContentSha256(),
            nowMs = currentReceiptTimestampMs(),
        )
        return true
    }

    fun orbReturnReceiptDiagnostics(receipt: RecognitionOrbReturnRenderReceipt): Map<String, Any?> {
        val active = identity
        val fishPath = fishPathSnapshot.takeIf { revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY }
        val orbOnlyPath = orbOnlyReturnPathSnapshot.takeIf { revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY }
        val expectedPathId = fishPath?.returnPathId ?: orbOnlyPath?.pathId
        val expectedMaskSha = fishPath?.maskSha256
        val expectedMaskVersion = fishPath?.maskVersion
        val expectedPathGeometryVersion = fishPath?.geometryVersion ?: orbOnlyPath?.geometryVersion
        val expectedSegmentCount = if (fishPath != null) 3 else 1
        val checks = linkedMapOf(
            "sessionId" to (active?.sessionId == receipt.identity.sessionId),
            "attemptId" to (active?.attemptId == receipt.identity.attemptId),
            "photoSha256" to (active?.photoSha256 == receipt.identity.photoSha256),
            "pathId" to (expectedPathId == receipt.pathId),
            "maskSha256" to (expectedMaskSha == receipt.maskSha256),
            "maskVersion" to (expectedMaskVersion == receipt.maskVersion),
            "geometryVersion" to (expectedPathGeometryVersion == receipt.pathGeometryVersion),
            "stage" to (currentStage == receipt.stage),
            "frameSequence" to (orbReturnRenderReceipt == null || receipt.drawPassSequence >
                (orbReturnRenderReceipt?.drawPassSequence ?: 0L)),
            "renderCompletionContract" to (active != null && RecognitionOrbReturnRenderContract.isComplete(
                identity = active, snapshot = fishPath,
                resultGeometryVersion = receipt.resultGeometryVersion, receipt = receipt,
                orbOnlySnapshot = orbOnlyPath,
            )),
            "canvasSubmitted" to receipt.pathCanvasSubmitted,
            "renderedSegments" to (receipt.renderedSegmentCount == expectedSegmentCount),
            "renderedProgress" to (receipt.renderedProgress.isFinite() && receipt.renderedProgress >= .999f),
        )
        return receiptDiagnosticPayload(
            expected = mapOf(
                "sessionId" to active?.sessionId, "attemptId" to active?.attemptId,
                "photoSha256" to active?.photoSha256, "pathId" to expectedPathId,
                "maskSha256" to expectedMaskSha, "maskVersion" to expectedMaskVersion,
                "geometryVersion" to expectedPathGeometryVersion, "stage" to currentStage.name,
                "frameSequence" to "> ${orbReturnRenderReceipt?.drawPassSequence ?: 0L}",
                "renderedSegments" to expectedSegmentCount, "renderedProgress" to ">= 0.999",
                "canvasSubmitted" to true,
            ),
            actual = mapOf(
                "sessionId" to receipt.identity.sessionId, "attemptId" to receipt.identity.attemptId,
                "photoSha256" to receipt.identity.photoSha256, "pathId" to receipt.pathId,
                "maskSha256" to receipt.maskSha256, "maskVersion" to receipt.maskVersion,
                "geometryVersion" to receipt.pathGeometryVersion, "stage" to receipt.stage.name,
                "frameSequence" to receipt.drawPassSequence,
                "resultGeometryVersion" to receipt.resultGeometryVersion,
                "renderedSegments" to receipt.renderedSegmentCount,
                "renderedProgress" to receipt.renderedProgress, "canvasSubmitted" to receipt.pathCanvasSubmitted,
            ),
            checks = checks,
        )
    }

    fun orbReturnRenderReceiptReady(): Boolean = orbReturnRenderReceipt != null

    fun orbReturnRenderReceiptSnapshot(): RecognitionOrbReturnRenderReceipt? = orbReturnRenderReceipt

    fun orbReturnComplete(): Boolean = orbReturnComplete

    /** Samples and advances at most one event-gated stage. MANUAL never advances here. */
    fun currentSceneStage(
        nowMs: Long,
        @Suppress("UNUSED_PARAMETER") trustedMask: Boolean = false,
        @Suppress("UNUSED_PARAMETER") subjectTerminal: Boolean = false,
        successfulRevealAllowed: Boolean = true,
    ): RecognitionSceneStage {
        recordClockObservation(nowMs)
        if (mode == ScenePlaybackMode.MANUAL) {
            updatePreviewCompletion(nowMs)
            return currentStage
        }
        if (!photoFirstFrameCommitted || paused || failed) return currentStage
        if (currentStage == RecognitionSceneStage.FISH_GOLD_PEAK) {
            updateFishStabilityWindow(nowMs)
        }
        val elapsed = stageElapsedMs(nowMs)
        val progress = stageProgress(nowMs)
        val required = if (diagnosticAuto) maxOf(DIAGNOSTIC_STEP_DURATION_MS, minimum(currentStage)) else minimum(currentStage)
        if (elapsed < required) return currentStage
        if (!canAdvance(currentStage, successfulRevealAllowed)) {
            val nextWaitReason = waitingReason() ?: modelGates.waitingReason ?: "WAITING_FOR_STAGE_EVENT_OR_MODEL_GATE"
            if (stageGateWaitStartedAtMs == null || stageGateWaitReason != nextWaitReason) {
                stageGateWaitStartedAtMs = nowMs
                stageGateWaitReason = nextWaitReason
                emitStageEvent(
                    action = RecognitionSceneStageEventAction.BLOCKED,
                    stage = currentStage,
                    nowMs = nowMs,
                    progress = progress,
                    waitingReason = nextWaitReason,
                )
            }
            return currentStage
        }
        if (!isStageAdvanceAuthorized(currentStage, nowMs)) {
            val nextWaitReason = stageAdvanceBlockReasonProvider?.invoke(currentStage, nowMs)
                ?.takeIf(String::isNotBlank)
                ?: "WAITING_FOR_STAGE_ADVANCE_AUTHORIZATION"
            if (stageGateWaitStartedAtMs == null || stageGateWaitReason != nextWaitReason) {
                stageGateWaitStartedAtMs = nowMs
                stageGateWaitReason = nextWaitReason
                emitStageEvent(
                    action = RecognitionSceneStageEventAction.BLOCKED,
                    stage = currentStage,
                    nowMs = nowMs,
                    progress = progress,
                    waitingReason = nextWaitReason,
                )
            }
            return currentStage
        }
        val next = next(currentStage, successfulRevealAllowed)
        if (next == currentStage) return currentStage
        val previousStage = currentStage
        if (stageOutcome(previousStage) == RecognitionSceneStageOutcome.RUNNING) {
            stageOutcomes[previousStage] = RecognitionSceneStageOutcome.COMPLETED
        }
        bumpEventSequence()
        closeStage(
            stage = previousStage,
            endedAtMs = nowMs,
            sequence = eventSequence,
        )
        currentStage = next
        if (previousStage == RecognitionSceneStage.ORB_RETURN && next != RecognitionSceneStage.ORB_RETURN) {
            pendingReturnEnergyEvents.clear()
        }
        if (stageOutcome(next) == RecognitionSceneStageOutcome.PENDING) {
            stageOutcomes[next] = RecognitionSceneStageOutcome.RUNNING
        }
        stageStartedAtMs = nowMs
        stageGateWaitStartedAtMs = null
        stageGateWaitReason = null
        lastObservedGeometryVersion = 0L
        stageElapsedBeforePauseMs = 0L
        autoElapsedBeforePauseMs = 0L
        autoStartedAtMs = nowMs.takeIf { diagnosticAuto }
        previewCompleted = false
        if (next == RecognitionSceneStage.FISH_GOLD_PEAK) {
            fishStabilityStartedAtMs = null
            fishStabilityCompletedAtMs = null
            fishStabilitySignature = computeFishStabilitySignature()
            fishGoldLastFrameSequence = 0L
            lastAcceptedFishGoldReceipt = null
            fishGoldLastPresentedAtMs = null
            fishGoldComplete = minimum(RecognitionSceneStage.FISH_GOLD_PEAK) <= 0L
        }
        emitStageEvent(
            action = RecognitionSceneStageEventAction.ENTERED,
            stage = next,
            nowMs = nowMs,
            progress = 0f,
            waitingReason = null,
        )
        if (next == RecognitionSceneStage.ORB_WAKE) submitCachedOrbAnchorReceipt(nowMs)
        return currentStage
    }

    fun presentedStage(): RecognitionSceneStage = currentStage

    fun presentedPhase(): RecognitionPhase = if (failed) RecognitionPhase.FAILURE else currentStage.toRecognitionPhase()

    fun phaseElapsedMs(nowMs: Long): Long = stageElapsedMs(nowMs)

    fun stageElapsedMs(nowMs: Long): Long {
        if (mode == ScenePlaybackMode.MANUAL) return previewElapsedMsWithoutUpdate(nowMs)
        if (diagnosticAuto) return autoStageElapsedMs(nowMs)
        if (paused) return stageElapsedBeforePauseMs
        return if (stageStartedAtMs == UNSET) 0L else (nowMs - stageStartedAtMs).coerceAtLeast(0L)
    }

    fun stageProgress(nowMs: Long): Float {
        val duration = if (mode == ScenePlaybackMode.MANUAL || diagnosticAuto) DIAGNOSTIC_STEP_DURATION_MS else minimum(currentStage)
        if (duration <= 0L) return if (currentStage == RecognitionSceneStage.PHOTO_STABLE) 1f else 0f
        return (stageElapsedMs(nowMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    }

    fun opticalReferenceElapsedMs(
        nowMs: Long,
        @Suppress("UNUSED_PARAMETER") trustedMask: Boolean = false,
        @Suppress("UNUSED_PARAMETER") subjectTerminal: Boolean = false,
    ): Long = sceneElapsedMs(nowMs)

    fun currentFrame(
        currentIdentity: RecognitionSceneIdentity,
        nowMs: Long,
        geometryVersion: Long,
        reducedMotion: Boolean = false,
        energyEvent: EnergyEvent? = null,
    ): RecognitionSceneFrame {
        recordClockObservation(nowMs)
        val elapsed = stageElapsedMs(nowMs)
        val progress = stageProgress(nowMs)
        val reference = opticalReferenceElapsedMs(nowMs)
        val sceneElapsed = sceneElapsedMs(nowMs)
        val gates = modelGates
        lastObservedGeometryVersion = geometryVersion
        val resultSubstage = acceptedResultHandoffEvents.lastOrNull()?.substage
        return RecognitionSceneCoordinator.frameForStage(
            identity = currentIdentity,
            sceneElapsedMs = sceneElapsed,
            opticalReferenceElapsedMs = reference,
            geometryVersion = geometryVersion,
            stage = currentStage,
            stageElapsedMs = elapsed,
            stageProgress = progress,
            playbackMode = mode,
            paused = paused,
            reducedMotion = reducedMotion,
            modelGates = gates,
            eventSequence = eventSequence,
            monotonicTimestampMs = nowMs.coerceAtLeast(0L),
            energyEvent = energyEvent,
            stageEventComplete = stageEventComplete(currentStage, nowMs),
            resultHandoffSubstage = resultSubstage,
            resultInfoArrivalProgress = if (ResultHandoffSubstage.RESULT_INFO_ARRIVAL in completedResultHandoffSubstages || resultSceneStable) 1f else 0f,
            resultSceneStable = resultSceneStable,
            taskEnergyMerged = orbReturnComplete,
            orbToGlyphAccepted = orbToGlyphComplete,
        )
    }

    /** Compatibility accessor projects the selected reveal stage into its stage-local time domain. */
    fun revealElapsedMs(nowMs: Long): Long = if (currentStage.ordinal >= RecognitionSceneStage.ORB_RETURN.ordinal) {
        (minimum(currentStage) * stageProgress(nowMs)).toLong()
    } else 0L

    fun fishPathSnapshotReady(): Boolean = fishPathSnapshot != null

    /** Result host may mount at Stage 10 to draw RETURN; mount readiness is not RETURN completion. */
    fun resultHostMountReady(nowMs: Long): Boolean = !failed && photoFirstFrameCommitted &&
        currentStage == RecognitionSceneStage.ORB_RETURN && classifierReady && magicTouchTerminal &&
        revealDecisionReady && orbAnchorReady &&
        (!maskTrusted || revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
            (contourValid && fishPathSnapshot != null)) &&
        stageElapsedMs(nowMs) >= 0L

    /** True only after the active Attempt's production Glyph is rendered and name-stable. */
    fun resultVisualReady(nowMs: Long): Boolean {
        val commonReady = !failed && photoFirstFrameCommitted && classifierReady && magicTouchTerminal &&
            revealDecisionReady && orbAnchorReady &&
            (!maskTrusted || revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
                (contourValid && fishPathSnapshot != null))
        if (!commonReady) return false
        if (resultDeliveryMode == RecognitionResultDeliveryMode.DIRECT_RESULT_MODE_V1) {
            return resultHostMountReady(nowMs)
        }
        if (currentStage != RecognitionSceneStage.SPECIES_NAME_REVEAL ||
            stageElapsedMs(nowMs) < minimum(currentStage)
        ) return false
        val active = identity ?: return false
        val descriptor = glyphReadiness.descriptor ?: return false
        return RecognitionGlyphReadinessContract.isNameStableClaim(
            active,
            descriptor.speciesKey,
            descriptor.speciesName,
            glyphReadiness,
        )
    }

    /** Read-only AUTO gate evidence. Conditions mirror canAdvance; no receipt or state is synthesized. */
    fun gateSnapshot(nowMs: Long, successfulRevealAllowed: Boolean = true): Map<String, Any?> {
        val missing = mutableListOf<String>()
        fun requireGate(name: String, ready: Boolean) { if (!ready) missing += name }
        when (currentStage) {
            RecognitionSceneStage.PHOTO_STABLE -> {
                requireGate("photoFirstFrameCommitted", photoFirstFrameCommitted)
                requireGate("photoTransformReady", photoTransformReady)
            }
            RecognitionSceneStage.ORB_WAKE -> {
                requireGate("photoTransformReady", photoTransformReady)
                requireGate("orbAnchorReady", orbAnchorReady)
            }
            RecognitionSceneStage.ORB_RELEASE -> {
                requireGate("releasePathReady", releasePathReady); requireGate("orbAnchorReady", orbAnchorReady)
                requireGate("photoTransformReady", photoTransformReady)
            }
            RecognitionSceneStage.PERIMETER_ARRIVAL -> {
                requireGate("detectorReady", detectorReady); requireGate("photoTransformReady", photoTransformReady)
                requireGate("perimeterArrivalPathReady", perimeterArrivalPathReady)
                requireGate("perimeterArrivalPresented", perimeterArrivalPresented)
            }
            RecognitionSceneStage.PATH_TO_FISH -> {
                requireGate("detectorReady", detectorReady); requireGate("photoTransformReady", photoTransformReady)
                requireGate("classifierReady", classifierReady); requireGate("magicTouchTerminal", magicTouchTerminal)
                requireGate("revealDecisionReady", revealDecisionReady)
                requireGate("revealDecisionState", revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
                    revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY)
                if (revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY) {
                    requireGate("maskTrusted", maskTrusted); requireGate("fishContactPathReady", fishContactPathReady)
                }
            }
            RecognitionSceneStage.CONTOUR_A, RecognitionSceneStage.CONTOUR_B, RecognitionSceneStage.CONTOUR_C -> {
                requireGate("fishFocusDecision", revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY)
                requireGate("maskTrusted", maskTrusted); requireGate("fishContactPathReady", fishContactPathReady)
                requireGate("contourValid", contourValid); requireGate("contourClosed", contourClosed)
            }
            RecognitionSceneStage.FISH_GOLD_PEAK -> {
                requireGate("fishFocusDecision", revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY)
                requireGate("maskTrusted", maskTrusted); requireGate("fishContactPathReady", fishContactPathReady)
                requireGate("contourValid", contourValid); requireGate("contourClosed", contourClosed)
                requireGate("fishGoldComplete", fishGoldComplete); requireGate("classifierReady", classifierReady)
                requireGate("revealDecisionReady", revealDecisionReady)
            }
            RecognitionSceneStage.ORB_RETURN, RecognitionSceneStage.ORB_TO_NAME,
            RecognitionSceneStage.SPECIES_NAME_REVEAL, RecognitionSceneStage.RESIDUE_SETTLE -> {
                requireGate("successfulRevealAllowed", successfulRevealAllowed)
                requireGate("revealDecisionState", revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY ||
                    revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY)
                when (currentStage) {
                    RecognitionSceneStage.ORB_RETURN -> {
                        requireGate("fishPathSnapshotReady", !maskTrusted ||
                            revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY || fishPathSnapshot != null)
                        requireGate("orbReturnRenderReceiptReady", orbReturnRenderReceipt != null)
                        requireGate("orbReturnComplete", orbReturnComplete); requireGate("orbAnchorReady", orbAnchorReady)
                    }
                    RecognitionSceneStage.ORB_TO_NAME -> {
                        requireGate("orbToGlyphComplete", orbToGlyphComplete); requireGate("glyphAvailable", glyphAvailable)
                    }
                    RecognitionSceneStage.SPECIES_NAME_REVEAL -> {
                        requireGate("glyphRevealComplete", glyphRevealComplete); requireGate("glyphAvailable", glyphAvailable)
                        requireGate("nameStable", ResultHandoffSubstage.NAME_STABLE in completedResultHandoffSubstages)
                    }
                    else -> requireGate("residueSettleComplete", residueSettleComplete)
                }
            }
        }
        return linkedMapOf(
            "stage" to currentStage.name, "stageElapsedMs" to stageElapsedMs(nowMs),
            "sceneElapsedMs" to sceneElapsedMs(nowMs), "minVisibleMs" to minimum(currentStage),
            "modelTerminal" to (classifierReady && magicTouchTerminal), "classifierReady" to classifierReady,
            "magicTouchTerminal" to magicTouchTerminal, "revealDecisionReady" to revealDecisionReady,
            "revealDecisionState" to revealDecisionState.name, "maskTrusted" to maskTrusted,
            "contourValid" to contourValid, "contourClosed" to contourClosed,
            "photoGeometryVersion" to activePhotoGeometryVersion, "maskGeometryVersion" to activeMaskGeometryVersion,
            "maskSha256" to activeMaskSha256, "maskVersion" to activeMaskVersion,
            "fishContactPathReady" to fishContactPathReady, "fishPathSnapshotReady" to (fishPathSnapshot != null),
            "fishPathId" to activeFishContactPathId, "fishGoldComplete" to fishGoldComplete,
            "fishStabilityStartedAtMs" to fishStabilityStartedAtMs,
            "fishStabilityCompletedAtMs" to fishStabilityCompletedAtMs,
            "fishStabilityResetCount" to fishStabilityResetCount,
            "fishStabilityStable" to (fishStabilityCompletedAtMs != null),
            "maskTerminalState" to maskTerminalState.name,
            "orbReturnComplete" to orbReturnComplete, "orbAnchorReady" to orbAnchorReady,
            "glyphAvailable" to glyphAvailable, "orbToGlyphComplete" to orbToGlyphComplete,
            "glyphRevealComplete" to glyphRevealComplete, "residueSettleComplete" to residueSettleComplete,
            "resultGeometryState" to resultGeometryState.name, "eventSequence" to eventSequence,
            "lastAcceptedEventSequence" to lastAcceptedEventSequence,
            "lastRejectedEvent" to lastRejectedEnergyEvent?.reason?.name,
            "stageAdvanceBlockReason" to stageAdvanceBlockReasonProvider?.invoke(currentStage, nowMs),
            "failed" to failed,
            "unmetConditions" to missing.toList(),
        )
    }

    fun sample(authoritativeReferenceMs: Long, nowMs: Long): Long {
        @Suppress("UNUSED_VARIABLE") val compatibilityReference = authoritativeReferenceMs.coerceAtLeast(0L)
        if (mode == ScenePlaybackMode.MANUAL) {
            updatePreviewCompletion(nowMs)
            return sceneElapsedMs(nowMs)
        }
        return opticalReferenceElapsedMs(nowMs)
    }

    fun prepareInitialStepPreviewForPhoto(identity: RecognitionSceneIdentity, debugBuild: Boolean, nowMs: Long) =
        beginNewSession(identity, debugBuild, nowMs)

    fun beginStepPreview(
        stage: RecognitionSceneStage,
        nowMs: Long,
        startImmediately: Boolean = true,
    ) {
        if (stage.ordinal > currentStage.ordinal && stageAdvanceAuthorizer != null) {
            if (stage.ordinal != currentStage.ordinal + 1 ||
                !canAdvance(currentStage, successfulRevealAllowed = true) ||
                !isStageAdvanceAuthorized(currentStage, nowMs)
            ) return
        }
        mode = ScenePlaybackMode.MANUAL
        currentStage = stage
        stageOutcomes[stage] = RecognitionSceneStageOutcome.RUNNING
        paused = !startImmediately
        previewCompleted = false
        previewElapsedBeforePauseMs = 0L
        previewStartedAtMs = nowMs.takeIf { startImmediately && photoFirstFrameCommitted }
        if (startImmediately && photoFirstFrameCommitted) startSceneClock(nowMs)
        diagnosticAuto = false
        autoStartedAtMs = null
        autoElapsedBeforePauseMs = 0L
        if (photoFirstFrameCommitted && stageStartedAtMs == UNSET) stageStartedAtMs = nowMs
        bumpEventSequence()
    }

    /**
     * Advance past a stage that already carries a documented SOFT_VISUAL degradation.
     *
     * The screen-scoped authorizer is deliberately skipped here: the Recognizing screen is disposed by the
     * Result handoff before a Glyph-less renderer finishes timing out, so an authorizer owned by that screen
     * would park the stage forever. Only stages that already recorded a DEGRADED_* outcome are eligible, so
     * this never releases a stage whose real visual receipt was still expected.
     */
    fun advanceDegradedStage(nowMs: Long): RecognitionSceneStage? {
        if (mode != ScenePlaybackMode.AUTO || paused || failed || !photoFirstFrameCommitted) return null
        val stage = currentStage
        if (!hasStageLocalVisualAdvance(stage)) return null
        if (stageElapsedMs(nowMs) < minimum(stage)) return null
        if (!canAdvanceAfterDegradation(stage)) return null
        val next = next(stage, true)
        if (next == stage) return null
        bumpEventSequence()
        closeStage(stage = stage, endedAtMs = nowMs, sequence = eventSequence)
        currentStage = next
        if (stage == RecognitionSceneStage.ORB_RETURN && next != RecognitionSceneStage.ORB_RETURN) {
            pendingReturnEnergyEvents.clear()
        }
        if (stageOutcome(next) == RecognitionSceneStageOutcome.PENDING) {
            stageOutcomes[next] = RecognitionSceneStageOutcome.RUNNING
        }
        stageStartedAtMs = nowMs
        stageGateWaitStartedAtMs = null
        stageGateWaitReason = null
        lastObservedGeometryVersion = 0L
        stageElapsedBeforePauseMs = 0L
        autoElapsedBeforePauseMs = 0L
        autoStartedAtMs = nowMs.takeIf { diagnosticAuto }
        previewCompleted = false
        if (next == RecognitionSceneStage.FISH_GOLD_PEAK) {
            fishStabilityStartedAtMs = null
            fishStabilityCompletedAtMs = null
            fishStabilitySignature = computeFishStabilitySignature()
            fishGoldLastFrameSequence = 0L
            lastAcceptedFishGoldReceipt = null
            fishGoldLastPresentedAtMs = null
            fishGoldComplete = minimum(RecognitionSceneStage.FISH_GOLD_PEAK) <= 0L
        }
        emitStageEvent(
            action = RecognitionSceneStageEventAction.ENTERED,
            stage = next,
            nowMs = nowMs,
            progress = 0f,
            waitingReason = null,
        )
        return currentStage
    }

    /** Diagnostics for the app-scope stage clock: why a stalled stage has not advanced yet. */
    fun stageAdvanceDiagnostics(nowMs: Long): String {
        val stage = currentStage
        val authorized = stageAdvanceAuthorizer?.let { it(stage, nowMs).toString() } ?: "NO_AUTHORIZER"
        val snapshot = gateSnapshot(nowMs)
        val missing = snapshot["missing"]
        return "stage=$stage outcome=${stageOutcome(stage).name} authorized=$authorized " +
            "canAdvance=${canAdvance(stage, successfulRevealAllowed = true)} " +
            "stageElapsedMs=${stageElapsedMs(nowMs)} minVisibleMs=${minimum(stage)} " +
            "revealDecision=${revealDecisionState.name} maskTrusted=$maskTrusted " +
            "missing=$missing"
    }

    fun advanceToNextStage(nowMs: Long): RecognitionSceneStage? {        if (mode != ScenePlaybackMode.MANUAL || !photoFirstFrameCommitted ||
            currentStage == RecognitionSceneStage.entries.last()
        ) return null
        if (stageAdvanceAuthorizer != null &&
            (!canAdvance(currentStage, successfulRevealAllowed = true) ||
                !isStageAdvanceAuthorized(currentStage, nowMs))
        ) return null
        val next = RecognitionSceneStage.entries[currentStage.ordinal + 1]
        beginStepPreview(next, nowMs)
        return next
    }

    fun returnToPreviousStage(nowMs: Long): RecognitionSceneStage? {
        if (mode != ScenePlaybackMode.MANUAL || !photoFirstFrameCommitted ||
            currentStage == RecognitionSceneStage.entries.first()
        ) return null
        val previous = RecognitionSceneStage.entries[currentStage.ordinal - 1]
        beginStepPreview(previous, nowMs)
        return previous
    }

    fun restartCurrentStage(nowMs: Long) = beginStepPreview(currentStage, nowMs)

    fun previewElapsedMs(nowMs: Long): Long {
        updatePreviewCompletion(nowMs)
        return previewElapsedMsWithoutUpdate(nowMs)
    }

    fun previewProgress(nowMs: Long): Float =
        (previewElapsedMs(nowMs).toFloat() / DIAGNOSTIC_STEP_DURATION_MS).coerceIn(0f, 1f)

    fun previewRemainingMs(nowMs: Long): Long =
        (DIAGNOSTIC_STEP_DURATION_MS - previewElapsedMs(nowMs)).coerceAtLeast(0L)

    fun seek(stage: RecognitionSceneStage, nowMs: Long) = beginStepPreview(stage, nowMs)

    fun step(delta: Int, @Suppress("UNUSED_PARAMETER") currentStage: RecognitionSceneStage, nowMs: Long) {
        val nextIndex = (this.currentStage.ordinal + delta).coerceIn(0, RecognitionSceneStage.entries.lastIndex)
        beginStepPreview(RecognitionSceneStage.entries[nextIndex], nowMs)
    }

    fun pause(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        if (paused) return
        if (mode == ScenePlaybackMode.MANUAL) {
            previewElapsedBeforePauseMs = previewElapsedMsWithoutUpdate(nowMs)
            previewStartedAtMs = null
            previewCompleted = previewElapsedBeforePauseMs >= DIAGNOSTIC_STEP_DURATION_MS
        } else if (diagnosticAuto) {
            autoElapsedBeforePauseMs = autoStageElapsedMs(nowMs).coerceAtMost(DIAGNOSTIC_STEP_DURATION_MS)
            autoStartedAtMs = null
        } else {
            stageElapsedBeforePauseMs = stageElapsedMs(nowMs)
            stageStartedAtMs = UNSET
        }
        paused = true
        stopSceneClock(nowMs)
    }

    fun resume(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        if (!paused || previewCompleted) return
        if (mode == ScenePlaybackMode.MANUAL) previewStartedAtMs = nowMs
        else if (diagnosticAuto) autoStartedAtMs = nowMs
        else stageStartedAtMs = nowMs - stageElapsedBeforePauseMs
        paused = false
        startSceneClock(nowMs)
    }

    fun playAuto(authoritativeReferenceMs: Long, nowMs: Long) = playProductionTimeline(authoritativeReferenceMs, nowMs)

    /** Switch to production pace while retaining the selected stage and its current visual progress. */
    fun playProductionTimeline(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        val progress = stageProgress(nowMs)
        val elapsed = (minimum(currentStage) * progress).toLong()
        mode = ScenePlaybackMode.AUTO
        diagnosticAuto = false
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        stageElapsedBeforePauseMs = elapsed
        stageStartedAtMs = if (photoFirstFrameCommitted) nowMs - elapsed else UNSET
        if (photoFirstFrameCommitted) startSceneClock(nowMs)
        autoStartedAtMs = null
        autoElapsedBeforePauseMs = 0L
    }

    /** Debug AUTO uses the same stage and event gates with a 3s minimum per stage. */
    fun playDiagnosticAuto(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        val elapsed = previewElapsedMsWithoutUpdate(nowMs)
        mode = ScenePlaybackMode.AUTO
        diagnosticAuto = true
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        autoElapsedBeforePauseMs = elapsed
        autoStartedAtMs = nowMs.takeIf { photoFirstFrameCommitted }
        if (photoFirstFrameCommitted) startSceneClock(nowMs)
    }

    fun switchToStepDiagnostic(@Suppress("UNUSED_PARAMETER") authoritativeReferenceMs: Long, nowMs: Long) {
        val progress = stageProgress(nowMs)
        beginStepPreview(currentStage, nowMs, startImmediately = photoFirstFrameCommitted)
        previewElapsedBeforePauseMs = (progress * DIAGNOSTIC_STEP_DURATION_MS).toLong()
    }

    /** Compatibility no-op; Result geometry never controls the recognition SceneClock. */
    @Deprecated("Result geometry must not control SceneClock")
    fun holdCurrentPreviewAtStart() {
    }

    fun canControl(): Boolean = photoFirstFrameCommitted

    fun sceneElapsedMs(nowMs: Long): Long {
        val startedAt = sceneClockStartedAtMs ?: return sceneElapsedBeforePauseMs.coerceAtLeast(0L)
        return (sceneElapsedBeforePauseMs + (nowMs - startedAt).coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    /**
     * Release predicate for a stage that already carries a documented DEGRADED_* outcome.
     *
     * SPECIES_NAME_REVEAL and RESIDUE_SETTLE normally require Result-page handoff receipts
     * (NAME_STABLE / accepted native name receipt / residue settle receipt). Those receipts can only be
     * produced after the Result screen mounts, so requiring them here deadlocks the name reveal for every
     * renderer that cannot capture Glyph masks (software renderers, and any device that fails Glyph
     * capture). For a degraded stage the honest release condition is: the stage is degraded, the
     * recognition decision is real, and the mask/path contract that authorises naming still holds.
     */
    private fun canAdvanceAfterDegradation(stage: RecognitionSceneStage): Boolean {
        if (!hasStageLocalVisualAdvance(stage)) return false
        return when (stage) {
            // ORB_TO_NAME has no glyph-free path of its own: `orbToGlyphComplete` can only ever be
            // produced by the production Glyph runtime, so on a renderer that cannot capture glyph
            // masks the stage can only be released by this honest degradation branch. Keeping the
            // recognition page alive through stages 10-13 (so the reveal plays there) makes that
            // branch load-bearing, not just a post-navigation safety net.
            RecognitionSceneStage.ORB_TO_NAME,
            RecognitionSceneStage.SPECIES_NAME_REVEAL,
            RecognitionSceneStage.RESIDUE_SETTLE,
            -> revealDecisionState in setOf(
                RecognitionRevealDecisionState.FISH_FOCUS_READY,
                RecognitionRevealDecisionState.ORB_ONLY_READY,
            ) && classifierReady &&
                (!maskTrusted || revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY ||
                    hasCommittedFishPathBinding())

            else -> canAdvance(stage, successfulRevealAllowed = true)
        }
    }

    private fun canAdvance(stage: RecognitionSceneStage, successfulRevealAllowed: Boolean): Boolean = when (stage) {
        RecognitionSceneStage.PHOTO_STABLE -> photoFirstFrameCommitted && photoTransformReady
        RecognitionSceneStage.ORB_WAKE -> photoTransformReady && orbAnchorReady
        RecognitionSceneStage.ORB_RELEASE -> orbAnchorReady && photoTransformReady &&
            (releasePathReady || hasStageLocalVisualAdvance(stage))
        RecognitionSceneStage.PERIMETER_ARRIVAL -> detectorReady && photoTransformReady &&
            (hasStageLocalVisualAdvance(stage) || (perimeterArrivalPathReady && perimeterArrivalPresented))
        RecognitionSceneStage.PATH_TO_FISH -> detectorReady && photoTransformReady && classifierReady &&
            magicTouchTerminal && revealDecisionReady && when (revealDecisionState) {
                RecognitionRevealDecisionState.FISH_FOCUS_READY -> maskTrusted && hasCommittedFishPathBinding()
                RecognitionRevealDecisionState.ORB_ONLY_READY -> true
                else -> false
            }
        RecognitionSceneStage.CONTOUR_A -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && contourValid && contourClosed && hasCommittedFishPathBinding() &&
            (hasContourReceipt(stage) || hasStageLocalVisualAdvance(stage))
        RecognitionSceneStage.CONTOUR_B -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && contourValid && contourClosed && hasCommittedFishPathBinding() &&
            (hasContourReceipt(stage) || hasStageLocalVisualAdvance(stage))
        RecognitionSceneStage.CONTOUR_C -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && contourValid && contourClosed && hasCommittedFishPathBinding() &&
            (hasContourReceipt(stage) || hasStageLocalVisualAdvance(stage))
        RecognitionSceneStage.FISH_GOLD_PEAK -> revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            maskTrusted && contourValid && contourClosed &&
            hasCommittedFishPathBinding() && classifierReady && revealDecisionReady &&
            (hasStageLocalVisualAdvance(stage) || (fishGoldComplete &&
                (mode == ScenePlaybackMode.MANUAL || fishStabilityCompletedAtMs != null)))
        RecognitionSceneStage.ORB_RETURN -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            (!maskTrusted || revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY || hasCommittedFishPathBinding()) &&
            (hasStageLocalVisualAdvance(stage) || (orbReturnRenderReceipt != null && orbReturnComplete && orbAnchorReady))
        RecognitionSceneStage.ORB_TO_NAME -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            (orbToGlyphComplete || hasStageLocalVisualAdvance(stage))
        RecognitionSceneStage.SPECIES_NAME_REVEAL -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            if (hasStageLocalVisualAdvance(stage)) {
                // A visual timeout releases the stage's wait, but Result still needs an actual
                // classifier name draw receipt. This is separate from Glyph success and never
                // treats the fallback Text receipt as a Glyph receipt.
                acceptedNamePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT &&
                    acceptedNativeNameRenderReceipt != null &&
                    ResultHandoffSubstage.NAME_STABLE in completedResultHandoffSubstages
            } else {
                glyphRevealComplete && glyphAvailable &&
                    ResultHandoffSubstage.NAME_STABLE in completedResultHandoffSubstages
            }
        RecognitionSceneStage.RESIDUE_SETTLE -> successfulRevealAllowed &&
            revealDecisionState in setOf(RecognitionRevealDecisionState.FISH_FOCUS_READY, RecognitionRevealDecisionState.ORB_ONLY_READY) &&
            (residueSettleComplete || hasStageLocalVisualAdvance(stage))
    }

    private fun hasStageLocalVisualAdvance(stage: RecognitionSceneStage): Boolean =
        stageOutcome(stage) in setOf(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            RecognitionSceneStageOutcome.DEGRADED_RESOURCE_UNAVAILABLE,
        )

    private fun stageForGate(gateId: RecognitionGateId?): RecognitionSceneStage? = when (gateId) {
        RecognitionGateId.MASK_CONTOUR_PSTAR -> RecognitionSceneStage.PATH_TO_FISH
        RecognitionGateId.RELEASE_RENDER -> RecognitionSceneStage.ORB_RELEASE
        RecognitionGateId.PERIMETER_ARRIVAL_RENDER -> RecognitionSceneStage.PERIMETER_ARRIVAL
        RecognitionGateId.CONTOUR_RENDER -> currentStage.takeIf {
            it in setOf(RecognitionSceneStage.CONTOUR_A, RecognitionSceneStage.CONTOUR_B, RecognitionSceneStage.CONTOUR_C)
        } ?: RecognitionSceneStage.CONTOUR_A
        RecognitionGateId.CONTOUR_A_RENDER -> RecognitionSceneStage.CONTOUR_A
        RecognitionGateId.CONTOUR_B_RENDER -> RecognitionSceneStage.CONTOUR_B
        RecognitionGateId.CONTOUR_C_RENDER -> RecognitionSceneStage.CONTOUR_C
        RecognitionGateId.FISH_GOLD_RENDER -> RecognitionSceneStage.FISH_GOLD_PEAK
        RecognitionGateId.RETURN_RENDER -> RecognitionSceneStage.ORB_RETURN
        RecognitionGateId.GLYPH_PATH, RecognitionGateId.ORB_TO_GLYPH_RENDER -> RecognitionSceneStage.ORB_TO_NAME
        RecognitionGateId.GLYPH_REVEAL_NAME_STABLE -> RecognitionSceneStage.SPECIES_NAME_REVEAL
        RecognitionGateId.NATIVE_NAME_PRESENTATION -> RecognitionSceneStage.SPECIES_NAME_REVEAL
        RecognitionGateId.RESIDUE_SETTLE_RENDER -> RecognitionSceneStage.RESIDUE_SETTLE
        else -> null
    }

    /** One predicate owns both AUTO transition authorization and the emitted stage-complete flag. */
    private fun stageEventComplete(stage: RecognitionSceneStage, nowMs: Long): Boolean =
        canAdvance(stage, successfulRevealAllowed = true) && isStageAdvanceAuthorized(stage, nowMs)

    private fun isStageAdvanceAuthorized(stage: RecognitionSceneStage, nowMs: Long): Boolean =
        stageAdvanceAuthorizer?.invoke(stage, nowMs) != false

    private fun hasContourReceipt(stage: RecognitionSceneStage): Boolean =
        contourRenderReceipts[stage]?.let(RecognitionContourRenderContract::isComplete) == true

    private fun hasCommittedFishPathBinding(): Boolean {
        val active = identity ?: return false
        val path = fishPathSnapshot ?: return false
        val receiptId = fishPathBindingCommitReceiptId ?: return false
        return receiptId.isNotBlank() && path.isValid() && path.sessionId == active.sessionId &&
            path.attemptId == active.attemptId && path.imageId == active.imageId &&
            path.photoSha256 == active.photoSha256 && path.maskSha256 == activeMaskSha256 &&
            path.maskVersion == activeMaskVersion && path.geometryVersion == activeMaskGeometryVersion &&
            path.fishPathId == activeFishContactPathId && path.calculateContentSha256().matches(Regex("(?i)^[a-f0-9]{64}$"))
    }

    private fun receiptDiagnosticPayload(
        expected: Map<String, Any?>,
        actual: Map<String, Any?>,
        checks: Map<String, Boolean>,
    ): Map<String, Any?> = mapOf(
        "expected" to expected,
        "actual" to actual,
        "fieldChecks" to checks,
        "failedFields" to checks.filterValues { !it }.keys.toList(),
        "contractAccepted" to checks["renderCompletionContract"],
    )

    private fun next(stage: RecognitionSceneStage, successfulRevealAllowed: Boolean): RecognitionSceneStage = when (stage) {
        RecognitionSceneStage.PHOTO_STABLE -> RecognitionSceneStage.ORB_WAKE
        RecognitionSceneStage.ORB_WAKE -> RecognitionSceneStage.ORB_RELEASE
        RecognitionSceneStage.ORB_RELEASE -> RecognitionSceneStage.PERIMETER_ARRIVAL
        RecognitionSceneStage.PERIMETER_ARRIVAL -> RecognitionSceneStage.PATH_TO_FISH
        RecognitionSceneStage.PATH_TO_FISH -> if (revealDecisionState == RecognitionRevealDecisionState.ORB_ONLY_READY) {
            RecognitionSceneStage.ORB_RETURN
        } else RecognitionSceneStage.CONTOUR_A
        RecognitionSceneStage.CONTOUR_A -> RecognitionSceneStage.CONTOUR_B
        RecognitionSceneStage.CONTOUR_B -> RecognitionSceneStage.CONTOUR_C
        RecognitionSceneStage.CONTOUR_C -> if (successfulRevealAllowed) RecognitionSceneStage.FISH_GOLD_PEAK else RecognitionSceneStage.ORB_RETURN
        RecognitionSceneStage.FISH_GOLD_PEAK -> RecognitionSceneStage.ORB_RETURN
        RecognitionSceneStage.ORB_RETURN ->
            if (resultDeliveryMode == RecognitionResultDeliveryMode.DIRECT_RESULT_MODE_V1) {
                // Hold at ORB_RETURN: the production handoff and resultVisualReady both key off this
                // stage. Skips only orb-disassembly / particle-glyph reveal; all underwater visuals
                // through FISH_GOLD_PEAK plus the ORB_RETURN residue already played. next == current
                // is handled by currentSceneStage as "stay on this stage".
                RecognitionSceneStage.ORB_RETURN
            } else {
                RecognitionSceneStage.ORB_TO_NAME
            }
        RecognitionSceneStage.ORB_TO_NAME -> RecognitionSceneStage.SPECIES_NAME_REVEAL
        RecognitionSceneStage.SPECIES_NAME_REVEAL -> RecognitionSceneStage.RESIDUE_SETTLE
        RecognitionSceneStage.RESIDUE_SETTLE -> RecognitionSceneStage.RESIDUE_SETTLE
    }

    private fun minimum(stage: RecognitionSceneStage): Long = minVisibleMs[stage] ?: DEFAULT_MIN_VISIBLE_MS[stage] ?: 0L

    private fun waitingReason(): String? {
        if (failed) return "MODEL_OR_ATTEMPT_FAILED"
        if (!photoFirstFrameCommitted) return "WAITING_FOR_PHOTO_FIRST_FRAME"
        if (mode == ScenePlaybackMode.MANUAL) return when (currentStage) {
            RecognitionSceneStage.PHOTO_STABLE -> null
            RecognitionSceneStage.ORB_WAKE -> if (!orbAnchorReady) "WAITING_FOR_ORB_ANCHOR" else null
            RecognitionSceneStage.ORB_RELEASE -> when {
                !orbAnchorReady -> "WAITING_FOR_ORB_ANCHOR"
                !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                !releasePathReady -> "WAITING_FOR_RENDERED_RELEASE_EVENT"
                else -> null
            }
            RecognitionSceneStage.PERIMETER_ARRIVAL -> when {
                !detectorReady -> "WAITING_FOR_DETECTOR_TARGET"
                !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                !perimeterArrivalPathReady -> "WAITING_FOR_PERIMETER_ARRIVAL_PATH"
                !perimeterArrivalPresented -> "WAITING_FOR_PERIMETER_ARRIVAL_EVENT"
                else -> null
            }
            RecognitionSceneStage.PATH_TO_FISH -> when {
                !detectorReady -> "WAITING_FOR_DETECTOR_TARGET"
                !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                !classifierReady -> "WAITING_FOR_CLASSIFIER"
                !magicTouchTerminal -> "WAITING_FOR_MAGIC_TOUCH_TERMINAL"
                revealDecisionState == RecognitionRevealDecisionState.WAITING_PSTAR_PATH -> fishPathBindingStatus.name
                revealDecisionState == RecognitionRevealDecisionState.STATIC_RESULT -> "WAITING_FOR_STATIC_RESULT_NAVIGATION"
                !revealDecisionReady -> "WAITING_FOR_REVEAL_BRANCH_DECISION"
                revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY && !fishContactPathReady ->
                    "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                else -> null
            }
            RecognitionSceneStage.CONTOUR_A,
            RecognitionSceneStage.CONTOUR_B,
            RecognitionSceneStage.CONTOUR_C,
            RecognitionSceneStage.FISH_GOLD_PEAK -> when {
                !classifierReady -> "WAITING_FOR_CLASSIFIER"
                !magicTouchTerminal -> "WAITING_FOR_MAGIC_TOUCH_TERMINAL"
                !maskTrusted -> "WAITING_FOR_TRUSTED_MASK"
                !fishContactPathReady -> "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                !contourValid -> "WAITING_FOR_REAL_MASK_CONTOUR"
                !contourClosed -> "CONTOUR_NOT_CLOSED"
                !activeMaskGeometryVersion.let { it != null && it == activePhotoGeometryVersion } -> "MASK_GEOMETRY_INVALID"
                currentStage == RecognitionSceneStage.FISH_GOLD_PEAK && !fishGoldComplete ->
                    "WAITING_FOR_FISH_GOLD_EVENT(${fishStabilityDebugReason()})"
                else -> null
            }
            RecognitionSceneStage.ORB_RETURN -> when {
                !classifierReady || !magicTouchTerminal -> "WAITING_FOR_MODEL_JOIN"
                !revealDecisionReady -> "WAITING_FOR_REVEAL_BRANCH_DECISION"
                !orbAnchorReady -> "WAITING_FOR_ORB_ANCHOR"
                maskTrusted && !contourValid -> "WAITING_FOR_TRUSTED_CONTOUR"
                !orbReturnComplete -> "WAITING_FOR_RETURN_ENERGY_EVENT"
                else -> null
            }
            RecognitionSceneStage.ORB_TO_NAME -> when {
                !orbReturnComplete -> "WAITING_FOR_ORB_ENERGY_RECEIVE_EVENT"
                !orbToGlyphComplete -> "WAITING_FOR_ORB_TO_GLYPH_COMPLETION"
                else -> null
            }
            RecognitionSceneStage.SPECIES_NAME_REVEAL -> when {
                !glyphAvailable -> "WAITING_FOR_REAL_CLASSIFIER_GLYPH"
                !glyphRevealComplete -> "WAITING_FOR_GLYPH_REVEAL_COMPLETION"
                else -> null
            }
            RecognitionSceneStage.RESIDUE_SETTLE -> when {
                !glyphAvailable -> "WAITING_FOR_REAL_CLASSIFIER_GLYPH"
                !residueSettleComplete -> "WAITING_FOR_RESIDUE_SETTLE_COMPLETION"
                else -> null
            }
        }
        if (stageElapsedBeforePauseMs >= minimum(currentStage) || stageElapsedMs(lastNowMs) >= minimum(currentStage)) {
            if (!canAdvance(currentStage, successfulRevealAllowed = classifierReady && revealDecisionReady)) {
                return when (currentStage) {
                    RecognitionSceneStage.PHOTO_STABLE -> if (!photoTransformReady) {
                        "WAITING_FOR_PROCESSING_GEOMETRY"
                    } else "WAITING_FOR_PHOTO_FIRST_FRAME_AND_GEOMETRY_GATES"
                    RecognitionSceneStage.ORB_WAKE -> when {
                        !photoTransformReady -> "WAITING_FOR_PROCESSING_GEOMETRY"
                        !orbAnchorReady -> "WAITING_FOR_ORB_ANCHOR"
                        else -> "WAITING_FOR_GEOMETRY_AND_ORB_ANCHOR_GATES"
                    }
                    RecognitionSceneStage.ORB_RELEASE -> when {
                        !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                        !releasePathReady -> "WAITING_FOR_RENDERED_RELEASE_EVENT"
                        else -> "WAITING_FOR_RELEASE_PATH_AND_PERIMETER_ARRIVAL"
                    }
                    RecognitionSceneStage.PERIMETER_ARRIVAL -> when {
                        !detectorReady -> "WAITING_FOR_DETECTOR_TARGET"
                        !photoTransformReady -> "WAITING_FOR_PHOTO_TRANSFORM"
                        !perimeterArrivalPathReady -> "WAITING_FOR_PERIMETER_ARRIVAL_PATH"
                        else -> "WAITING_FOR_PERIMETER_ARRIVAL_EVENT"
                    }
                    RecognitionSceneStage.PATH_TO_FISH -> when {
                        !classifierReady -> "WAITING_FOR_CLASSIFIER"
                        !magicTouchTerminal -> "WAITING_FOR_MAGIC_TOUCH_TERMINAL"
                        revealDecisionState == RecognitionRevealDecisionState.WAITING_PSTAR_PATH -> "WAITING_FOR_PSTAR_PATH"
                        revealDecisionState == RecognitionRevealDecisionState.STATIC_RESULT ->
                            "WAITING_FOR_STATIC_RESULT_NAVIGATION"
                        !revealDecisionReady -> "WAITING_FOR_REVEAL_BRANCH_DECISION"
                        revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY && !fishContactPathReady ->
                            "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                        else -> null
                    }
                    RecognitionSceneStage.CONTOUR_A,
                    RecognitionSceneStage.CONTOUR_B,
                    RecognitionSceneStage.CONTOUR_C,
                    RecognitionSceneStage.FISH_GOLD_PEAK -> when {
                        !maskTrusted -> "WAITING_FOR_TRUSTED_MASK"
                        !contourValid -> "WAITING_FOR_REAL_MASK_CONTOUR"
                        !contourClosed -> "CONTOUR_NOT_CLOSED"
                        !fishContactPathReady -> "WAITING_FOR_MASK_BOUND_PSTAR_ABSORB_EVENT"
                        else -> "MASK_GEOMETRY_INVALID"
                    }
                    RecognitionSceneStage.ORB_RETURN -> when {
                        orbReturnRenderReceipt == null -> "WAITING_FOR_RETURN_RENDER_RECEIPT"
                        !orbReturnEventAccepted -> "WAITING_FOR_RETURN_ENERGY_EVENT"
                        else -> "WAITING_FOR_ORB_ANCHOR_OR_STAGE_FLOOR"
                    }
                    RecognitionSceneStage.ORB_TO_NAME -> "WAITING_FOR_ORB_TO_GLYPH_COMPLETION"
                    RecognitionSceneStage.SPECIES_NAME_REVEAL -> "WAITING_FOR_GLYPH_REVEAL_COMPLETION"
                    RecognitionSceneStage.RESIDUE_SETTLE -> "WAITING_FOR_RESIDUE_SETTLE_COMPLETION"
                }
            }
        }
        return null
    }

    private var lastNowMs: Long = 0L

    private fun recordClockObservation(nowMs: Long) {
        if (nowMs >= 0L) lastNowMs = maxOf(lastNowMs, nowMs)
    }

    private fun currentReceiptTimestampMs(explicitNowMs: Long? = null): Long {
        val live = monotonicClockMs?.invoke()?.coerceAtLeast(0L)
        return when {
            live != null && explicitNowMs != null -> maxOf(live, explicitNowMs.coerceAtLeast(0L))
            live != null -> maxOf(live, lastNowMs.coerceAtLeast(0L))
            explicitNowMs != null -> explicitNowMs.coerceAtLeast(0L)
            else -> lastNowMs.coerceAtLeast(0L)
        }
    }

    private fun computeFishStabilitySignature(): String? {
        val active = identity ?: return null
        val maskSha = activeMaskSha256 ?: return null
        val maskVer = activeMaskVersion ?: return null
        val geomVer = activeMaskGeometryVersion ?: return null
        val pathId = activeFishContactPathId ?: return null
        val pathSnapshot = fishPathSnapshot?.takeIf { it.isValid() && hasCommittedFishPathBinding() } ?: return null
        if (!maskTrusted || !contourValid || !contourClosed || activePhotoGeometryVersion != geomVer) return null
        return "${active.sessionId}|${active.attemptId}|${active.imageId}|${active.photoSha256.orEmpty()}|" +
            "$maskSha|$maskVer|$geomVer|$pathId|${pathSnapshot.calculateContentSha256()}"
    }

    private fun resetFishStabilityWindow(nowMs: Long) {
        if (currentStage != RecognitionSceneStage.FISH_GOLD_PEAK) return
        fishStabilityStartedAtMs = nowMs
        fishStabilityCompletedAtMs = null
        fishStabilitySignature = computeFishStabilitySignature()
        fishStabilityResetCount += 1
        fishGoldLastFrameSequence = 0L
        lastAcceptedFishGoldReceipt = null
        fishGoldLastPresentedAtMs = null
        fishGoldComplete = false
    }

    /**
     * Inter-frame budget for the FISH_GOLD_PEAK stability window, derived from the renderer that is
     * actually presenting frames.
     *
     * The window used to be a hard 150ms, which silently encodes "the renderer sustains 60fps".
     * On a software rasterizer or a heavily loaded device a frame can take a second, so every frame
     * counted as a dropped frame, the window reset forever (180+ resets observed on SwiftShader) and
     * the stage could never complete no matter how correct the pipeline was. The requirement itself
     * is unchanged - consecutive presented frames with no dropped frame - but it is now measured
     * against the observed cadence, capped so that "one frame every few seconds" can never pass.
     */
    private fun effectiveGoldMaxFrameGapMs(): Long {
        val observed = observedFrameIntervalMs ?: return FISH_GOLD_MAX_FRAME_GAP_MS
        return (observed * 3).coerceIn(FISH_GOLD_MAX_FRAME_GAP_MS, FISH_GOLD_MAX_FRAME_GAP_CAP_MS)
    }

    private fun effectiveGoldStallToleranceMs(): Long {
        val observed = observedFrameIntervalMs ?: return FISH_GOLD_STALL_TOLERANCE_MS
        return maxOf(FISH_GOLD_STALL_TOLERANCE_MS, observed * 4)
    }

    /**
     * Stage 09 (FISH_GOLD_PEAK) completion is driven exclusively by the accepted gold receipt stream.
     *
     * This tick used to re-derive `computeFishStabilitySignature()` from live scene flags and to wipe the
     * whole stability window whenever that sample came back null. Those flags (mask trusted, contour
     * validity, path binding) are event-driven and momentarily false while the renderer publishes the next
     * frame, so on a slow renderer the window was nulled several times per second and could never reach its
     * minimum: the stage reported `unmet=[fishGoldComplete]` forever with `fishStabilityStartedAtMs=null`.
     * The tick now only watches the receipt stream for stalls; identity / geometry drift is detected on the
     * receipts themselves, which are the only authoritative evidence that a frame was really presented.
     */
    private fun updateFishStabilityWindow(nowMs: Long) {
        val lastPresentedAt = fishGoldLastPresentedAtMs ?: return
        // `nowMs` is the vsync timestamp of the frame being composed. The renderer stamps a swap
        // receipt with the wall time at which the frame actually reached the surface, which is
        // *after* that vsync instant - on a software rasterizer the compose loop body alone can take
        // tens of milliseconds. Subtracting the two directly produced a permanent "clock regression",
        // the window was cleared dozens of times per second and Stage 09 could never accumulate its
        // minimum. Sample a fresh clock and treat only a genuine backwards jump as a fault.
        val observedNowMs = maxOf(nowMs, currentReceiptTimestampMs())
        val rawStalledMs = observedNowMs - lastPresentedAt
        val windowElapsedMs = fishStabilityStartedAtMs?.let { observedNowMs - it } ?: 0L
        if (rawStalledMs < -GOLD_CLOCK_SKEW_TOLERANCE_MS) {
            fishStabilityLastResetCode = "clock_regression:now=$observedNowMs,last=$lastPresentedAt"
            fishStabilityResetCount += 1
            clearFishStabilityWindow()
            return
        }
        val stalledMs = rawStalledMs.coerceAtLeast(0L)
        if (stalledMs <= effectiveGoldMaxFrameGapMs()) return
        if (windowElapsedMs in 0..effectiveGoldStallToleranceMs()) {
            // A starved render thread is not a frozen scene: tolerate schedule gaps in the budget.
            fishGoldStarvationToleratedCount += 1
            return
        }
        fishStabilityLastResetCode = "stall:stalled=$stalledMs,tolerance=${effectiveGoldStallToleranceMs()}"
        fishStabilityResetCount += 1
        fishGoldGapResetCount += 1
        clearFishStabilityWindow()
    }
    private fun clearFishStabilityWindow() {
        goldDebug("clear_window reason=$fishStabilityLastResetCode")
        fishStabilityStartedAtMs = null
        fishStabilityCompletedAtMs = null
        fishStabilitySignature = null
        fishGoldLastFrameSequence = 0L
        lastAcceptedFishGoldReceipt = null
        fishGoldLastPresentedAtMs = null
        fishGoldComplete = false
    }

    private var fishGoldStarvationToleratedCount = 0
    private var fishGoldGapResetCount = 0
    private var fishStabilityLastResetCode = "none"

    private fun fishStabilityDebugReason(): String =
        "reason=$fishStabilityLastResetCode,started=${fishStabilityStartedAtMs},completed=${fishStabilityCompletedAtMs}," +
            "lastPresented=${fishGoldLastPresentedAtMs},resetCount=$fishStabilityResetCount," +
            "observedInterval=$observedFrameIntervalMs,gapLimit=${effectiveGoldMaxFrameGapMs()},minMs=${minimum(RecognitionSceneStage.FISH_GOLD_PEAK)}"

    /** EMA of accepted gold receipt intervals; null until the renderer has presented two frames. */
    private var observedFrameIntervalMs: Long? = null

    /** Public trigger for geometry/identity stability drift during Stage 09 FISH_GOLD_PEAK. */
    fun notifyFishStabilityDrift(nowMs: Long, currentIdentity: RecognitionSceneIdentity? = null): Boolean {
        if (!isCurrent(currentIdentity) || currentStage != RecognitionSceneStage.FISH_GOLD_PEAK) return false
        recordClockObservation(nowMs)
        resetFishStabilityWindow(nowMs)
        return true
    }

    private fun matchesActiveMaskPathId(pathId: String?, geometryVersion: Long): Boolean =
        !pathId.isNullOrBlank() &&
            pathId == activeFishContactPathId &&
            activeMaskGeometryVersion == geometryVersion &&
            activePhotoGeometryVersion == geometryVersion &&
            activeMaskContactPointNormalizedSource != null

    private fun invalidateMaskContactPath(reason: String = "unspecified") {
        goldDebug("invalidate_mask_path reason=$reason stage=$currentStage fishGoldComplete=$fishGoldComplete")
        val routeWasActive = revealDecisionState == RecognitionRevealDecisionState.FISH_FOCUS_READY &&
            currentStage in setOf(
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
                RecognitionSceneStage.FISH_GOLD_PEAK,
            )
        activeMaskGeometryVersion = null
        activeMaskContactPointNormalizedSource = null
        activeFishContactPathId = null
        acceptedMaskContactPathReceiptId = null
        acceptedGlyphPathReceiptKey = null
        fishContactPathId = null
        fishPathSnapshot = null
        fishPathBindingCommitReceiptId = null
        preparedFishPathSnapshot = null
        fishContactPathReady = false
        fishPathBindingStatus = RecognitionFishPathBindingStatus.WAITING_FOR_PHOTO_GEOMETRY
        contourRenderReceipts.clear()
        lastContourDrawPassSequence = 0L
        fishGoldComplete = false
        fishStabilityStartedAtMs = null
        fishStabilityCompletedAtMs = null
        fishStabilitySignature = null
        fishGoldLastFrameSequence = 0L
        lastAcceptedFishGoldReceipt = null
        fishGoldLastPresentedAtMs = null
        orbReturnComplete = false
        orbReturnEventAccepted = false
        orbReturnRenderReceipt = null
        orbToGlyphComplete = false
        orbCoreDissolveReceipt = null
        glyphRevealComplete = false
        glyphReadiness = RecognitionGlyphReadiness()
        glyphAvailable = false
        residueSettleComplete = false
        residueRenderReceipt = null
        if (routeWasActive) onRevealDecision(RecognitionRevealDecisionState.ORB_ONLY_READY, currentReceiptTimestampMs(), identity)
    }

    private fun isCurrent(candidate: RecognitionSceneIdentity?): Boolean =
        if (identity == null) candidate == null else candidate == identity

    private fun resetClockState(nowMs: Long) {
        currentStage = RecognitionSceneStage.PHOTO_STABLE
        stageOutcomes.keys.forEach { stageOutcomes[it] = RecognitionSceneStageOutcome.PENDING }
        paused = false
        previewCompleted = false
        previewStartedAtMs = null
        sceneElapsedBeforePauseMs = 0L
        sceneClockStartedAtMs = null
        previewElapsedBeforePauseMs = 0L
        diagnosticAuto = false
        autoElapsedBeforePauseMs = 0L
        autoStartedAtMs = null
        resultGeometryVersions = emptySet()
        stageStartedAtMs = nowMs
        sceneStartedAtMs = nowMs
        stageElapsedBeforePauseMs = 0L
        eventSequence = 1L
        lastAcceptedEventSequence = 0L
        lastAcceptedEventTimestampMs = 0L
        acceptedEnergyEvents.clear()
        acceptedEnergyEventTrace.clear()
        pendingEnergyPathRenderReceipts.clear()
        pendingReturnEnergyEvents.clear()
        completedEnergyPathRenderEventIds.clear()
        completedEnergyRenderGates.clear()
        gateProducerReceiptSequence = 0L
        acceptedRevealDecisionGate = null
        acceptedMaskContactPathReceiptId = null
        acceptedGlyphPathReceiptKey = null
        acceptedResultHandoffEvents.clear()
        completedResultHandoffSubstages.clear()
        acceptedNamePresentationMode = null
        acceptedNativeNameRenderReceipt = null
        resultDeliveryOutcome = RecognitionResultDeliveryOutcome.IN_PROGRESS
        lastResultHandoffEventSequence = 0L
        lastResultHandoffTimestampMs = 0L
        stageTimeline.clear()
        stageGateWaitStartedAtMs = null
        stageGateWaitReason = null
        photoFirstFrameReceiptAccepted = false
        lastObservedGeometryVersion = 0L
        resultSceneStable = false
        resultSceneOwnerTransferReceiptId = null
        detectorReady = false
        classifierReady = false
        magicTouchTerminal = false
        magicTouchFailed = false
        maskTerminalState = RecognitionMaskTerminalState.PENDING
        maskTerminalCommitted = false
        maskTrusted = false
        contourValid = false
        contourClosed = false
        orbAnchorReady = false
        releasePathReady = false
        perimeterArrivalPresented = false
        perimeterArrivalPathReady = false
        perimeterArrivalPathId = null
        perimeterArrivalPathGeometry = null
        perimeterArrivalGeometryVersion = null
        photoTransformReady = false
        activePhotoGeometryVersion = null
        activePhotoViewportIdentity = null
        cachedPhotoGeometry = null
        acceptedPhotoGeometryContentHash = null
        acceptedOrbAnchorContentHash = null
        acceptedResultHostGeometryContentHash = null
        cachedResultHostGeometryMeasuredAtMs = null
        cachedOrbAnchor = null
        activeMaskSha256 = null
        activeMaskVersion = null
        activeMaskGeometryVersion = null
        activeMaskContactPointNormalizedSource = null
        activeFishContactPathId = null
        fishContactPathId = null
        fishPathSnapshot = null
        fishPathBindingCommitReceiptId = null
        preparedFishPathSnapshot = null
        orbOnlyReturnPathSnapshot = null
        revealDecisionState = RecognitionRevealDecisionState.WAITING_BOTH
        contourRenderReceipts.clear()
        lastContourDrawPassSequence = 0L
        revealDecisionReady = false
        lastRejectedEnergyEvent = null
        fishContactPathReady = false
        fishGoldComplete = false
        fishStabilityStartedAtMs = null
        fishStabilityCompletedAtMs = null
        fishStabilityResetCount = 0
        fishStabilitySignature = null
        fishGoldLastFrameSequence = 0L
        lastAcceptedFishGoldReceipt = null
        fishGoldLastPresentedAtMs = null
        orbReturnComplete = false
        orbReturnEventAccepted = false
        orbReturnRenderReceipt = null
        orbToGlyphComplete = false
        orbCoreDissolveReceipt = null
        glyphRevealComplete = false
        residueSettleComplete = false
        glyphAvailable = false
        revealDecisionReady = false
        resultGeometryState = SceneGeometryState.PENDING
        residueRenderReceipt = null
        failed = false
        lastGateFailureCode = null
        nativeNamePresentationTimedOut = false
        lastNowMs = nowMs
    }

    private fun bumpEventSequence() {
        eventSequence += 1L
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }

    private fun emitGateProducerReceipt(
        gateId: RecognitionGateId,
        sourceEvent: String,
        stage: RecognitionSceneStage,
        kfId: String? = null,
        geometryVersion: Long? = null,
        contentHash: String? = null,
        viewportIdentity: String? = null,
        snapshotId: String? = null,
        snapshotContentHash: String? = null,
        nowMs: Long = currentReceiptTimestampMs(),
        resultStatus: String = "ACCEPTED",
        measuredAtMonotonicMs: Long? = null,
    ): Boolean {
        val active = identity ?: return false
        val observer = gateProducerObserver ?: return false
        val gateIdentity = pinGateIdentity(gateId)
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        val receiptSeq = ++gateProducerReceiptSequence
        return observer(
            RecognitionGateProducerEvent(
                gateId = gateId,
                producerId = spec.producerId,
                producerVersion = spec.producerVersion,
                recognitionSessionId = active.sessionId,
                attemptId = active.attemptId,
                photoId = active.imageId,
                photoIdentityHash = active.photoSha256.orEmpty(),
                snapshotId = snapshotId ?: gateIdentity?.snapshotId,
                snapshotContentHash = snapshotContentHash ?: gateIdentity?.snapshotContentHash,
                sourceEventId = "${active.attemptId}:${gateId.name}:$receiptSeq:$sourceEvent",
                stageId = stage.name,
                kfId = kfId,
                geometryVersion = geometryVersion,
                contentHash = contentHash,
                viewportIdentity = viewportIdentity ?: gateIdentity?.viewportIdentity,
                monotonicTimestampMs = nowMs.coerceAtLeast(0L),
                resultStatus = resultStatus,
                measuredAtMonotonicMs = measuredAtMonotonicMs,
            ),
        )
    }

    /**
     * Reads the Gate-pinned identity once per gate. The provider is the same source the control
     * plane used to arm the Gate; later snapshot replacement must not move an armed Gate's identity.
     */
    private fun pinGateIdentity(gateId: RecognitionGateId): RecognitionGateIdentity? {
        val provided = gateIdentityProvider?.invoke(gateId)
        if (provided != null) pinnedGateIdentities.putIfAbsent(gateId, provided)
        return pinnedGateIdentities[gateId] ?: provided
    }

    private fun clearPinnedGateIdentities() {
        pinnedGateIdentities.clear()
    }

    private fun closeCurrentStage(endedAtMs: Long, sequence: Long) {
        closeStage(currentStage, endedAtMs, sequence)
    }

    private fun closeStage(stage: RecognitionSceneStage, endedAtMs: Long, sequence: Long) {
        if (stageTimeline.lastOrNull()?.stage == stage) return
        val activeIdentity = identity ?: return
        val start = stageStartedAtMs.takeIf { it != UNSET } ?: endedAtMs
        val duration = (endedAtMs - start).coerceAtLeast(0L)
        val gateWait = stageGateWaitStartedAtMs?.let { (endedAtMs - it).coerceAtLeast(0L) }
            ?.coerceAtMost(duration) ?: 0L
        stageTimeline += RecognitionSceneStageTraceEntry(
            stage = stage,
            stageOrdinal = stage.ordinal,
            stageStartTimestampMs = start,
            stageEndTimestampMs = endedAtMs,
            stageDurationMs = duration,
            requiredDurationMs = minimum(stage),
            gateWaitDurationMs = gateWait,
            gateWaitReason = stageGateWaitReason,
            localProgress = 1f,
            sessionId = activeIdentity.sessionId,
            attemptId = activeIdentity.attemptId,
            eventSequence = sequence,
        )
        emitStageEvent(
            action = RecognitionSceneStageEventAction.EXITED,
            stage = stage,
            nowMs = endedAtMs,
            elapsedMs = duration,
            progress = 1f,
            waitingReason = null,
            sequence = sequence,
        )
    }

    private fun emitStageEvent(
        action: RecognitionSceneStageEventAction,
        stage: RecognitionSceneStage,
        nowMs: Long,
        progress: Float,
        waitingReason: String?,
        elapsedMs: Long = if (stage == currentStage) stageElapsedMs(nowMs) else 0L,
        sequence: Long = eventSequence,
    ) {
        val activeIdentity = identity ?: return
        stageEventObserver?.invoke(
            RecognitionSceneStageEvent(
                action = action,
                stage = stage,
                sceneElapsedMs = sceneElapsedMs(nowMs),
                stageElapsedMs = elapsedMs.coerceAtLeast(0L),
                stageProgress = progress.coerceIn(0f, 1f),
                geometryVersion = lastObservedGeometryVersion,
                playbackMode = mode,
                modelGates = modelGates,
                waitingReason = waitingReason,
                eventSequence = sequence,
                sessionId = activeIdentity.sessionId,
                attemptId = activeIdentity.attemptId,
            ),
        )
    }

    private fun stopSceneClock(nowMs: Long) {
        sceneElapsedBeforePauseMs = sceneElapsedMs(nowMs)
        sceneClockStartedAtMs = null
    }

    private fun startSceneClock(nowMs: Long) {
        if (photoFirstFrameCommitted && sceneClockStartedAtMs == null && !paused) {
            sceneClockStartedAtMs = nowMs
        }
    }

    private fun updatePreviewCompletion(nowMs: Long) {
        lastNowMs = nowMs
        if (mode != ScenePlaybackMode.MANUAL || paused || previewCompleted || previewStartedAtMs == null) return
        if (previewElapsedMsWithoutUpdate(nowMs) >= DIAGNOSTIC_STEP_DURATION_MS) {
            previewElapsedBeforePauseMs = DIAGNOSTIC_STEP_DURATION_MS
            previewStartedAtMs = null
            paused = true
            previewCompleted = true
            stopSceneClock(nowMs)
        }
    }

    private fun autoStageElapsedMs(nowMs: Long): Long {
        lastNowMs = nowMs
        if (paused) return autoElapsedBeforePauseMs
        val startedAt = autoStartedAtMs ?: return autoElapsedBeforePauseMs
        return (autoElapsedBeforePauseMs + (nowMs - startedAt).coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    private fun previewElapsedMsWithoutUpdate(nowMs: Long): Long {
        lastNowMs = nowMs
        if (mode != ScenePlaybackMode.MANUAL || paused || previewCompleted) {
            return previewElapsedBeforePauseMs.coerceIn(0L, DIAGNOSTIC_STEP_DURATION_MS)
        }
        val startedAt = previewStartedAtMs ?: return previewElapsedBeforePauseMs.coerceIn(0L, DIAGNOSTIC_STEP_DURATION_MS)
        return (previewElapsedBeforePauseMs + (nowMs - startedAt).coerceAtLeast(0L)).coerceIn(0L, DIAGNOSTIC_STEP_DURATION_MS)
    }

    private fun RecognitionSceneStage.toRecognitionPhase(): RecognitionPhase = when (this) {
        RecognitionSceneStage.PHOTO_STABLE -> RecognitionPhase.CAPTURED
        RecognitionSceneStage.ORB_WAKE,
        RecognitionSceneStage.ORB_RELEASE,
        RecognitionSceneStage.PERIMETER_ARRIVAL,
        RecognitionSceneStage.PATH_TO_FISH -> RecognitionPhase.DETECTING
        RecognitionSceneStage.CONTOUR_A,
        RecognitionSceneStage.CONTOUR_B,
        RecognitionSceneStage.CONTOUR_C -> RecognitionPhase.OUTLINE
        RecognitionSceneStage.FISH_GOLD_PEAK,
        RecognitionSceneStage.ORB_RETURN -> RecognitionPhase.CLASSIFYING
        RecognitionSceneStage.ORB_TO_NAME,
        RecognitionSceneStage.SPECIES_NAME_REVEAL,
        RecognitionSceneStage.RESIDUE_SETTLE -> RecognitionPhase.RESULT
    }

    /**
     * DB R1 FINAL: real initialization receipt of this production scene controller.
     * Validates the loaded 13-stage configuration (count, 6000 ms total minimum
     * visibility, gate policy coverage for both reveal-decision branches, initialized
     * stage outcome table and initial stage) instead of assuming construction = ready.
     */
    fun productionStageContract(): ProductionSceneStageContract {
        val stages = RecognitionSceneStage.entries
        val stageCount = stages.size
        val configuredStageCount = stages.count { minVisibleMs[it] != null || DEFAULT_MIN_VISIBLE_MS[it] != null }
        val total = stages.sumOf { minimum(it) }
        val gatePolicyStageCount = stages.count { stage ->
            RecognitionSceneGateRequirements.forStage(stage, RecognitionRevealDecisionState.FISH_FOCUS_READY) != null &&
                RecognitionSceneGateRequirements.forStage(stage, RecognitionRevealDecisionState.ORB_ONLY_READY) != null
        }
        val outcomeEntries = stageOutcomes.size
        val rejection = when {
            stageCount != ProductionSceneStageContract.EXPECTED_STAGE_COUNT ->
                "STAGE_COUNT_MISMATCH expected=${ProductionSceneStageContract.EXPECTED_STAGE_COUNT} actual=$stageCount"
            configuredStageCount != ProductionSceneStageContract.EXPECTED_STAGE_COUNT ->
                "STAGE_CONFIG_INCOMPLETE configured=$configuredStageCount"
            total != ProductionSceneStageContract.EXPECTED_TOTAL_MIN_VISIBLE_MS ->
                "STAGE_TOTAL_MISMATCH expected=${ProductionSceneStageContract.EXPECTED_TOTAL_MIN_VISIBLE_MS} actual=$total"
            gatePolicyStageCount != ProductionSceneStageContract.EXPECTED_STAGE_COUNT ->
                "GATE_POLICY_INCOMPLETE stages=$gatePolicyStageCount"
            outcomeEntries != ProductionSceneStageContract.EXPECTED_STAGE_COUNT ->
                "STAGE_OUTCOME_TABLE_INCOMPLETE entries=$outcomeEntries"
            currentStage != RecognitionSceneStage.PHOTO_STABLE ->
                "INITIAL_STAGE_UNEXPECTED actual=${currentStage.name}"
            else -> null
        }
        return ProductionSceneStageContract(
            stageCount = stageCount,
            configuredStageCount = configuredStageCount,
            totalMinimumVisibleMs = total,
            gatePolicyStageCount = gatePolicyStageCount,
            stageOutcomeEntries = outcomeEntries,
            initialStage = currentStage,
            rejection = rejection,
        )
    }

    companion object {
        const val PHOTO_STABLE_MIN_MS = 0L
        const val ORB_WAKE_MIN_MS = 350L
        const val ORB_RELEASE_MIN_MS = 600L
        const val PERIMETER_ARRIVAL_MIN_MS = 125L
        const val PATH_TO_FISH_MIN_MS = 125L
        const val CONTOUR_STAGE_MIN_MS = 450L
        const val GOLD_PEAK_HOLD_MS = 1_000L
        /** Opt-in trace switch for the Stage-09 receipt/window bookkeeping (`[GOLDDBG#n]`). */
        const val GOLD_TRACE_ENABLED = false
        const val FISH_GOLD_MAX_FRAME_GAP_MS = 150L
        /**
         * Upper bound for the renderer-throughput adapted frame budget. Even a software rasterizer
         * must present at least one frame per second for the gold window to be considered stable;
         * above this the window still resets, so a degenerate renderer can never fake a pass.
         */
        const val FISH_GOLD_MAX_FRAME_GAP_CAP_MS = 1_000L
        /**
         * Budget of render-thread starvation the gold window tolerates before a stall is treated as a
         * real hold violation. The 150 ms per-frame gap alone could never survive a 13 s GPU prewarm
         * that shares the single Tab3 render thread: the window restarted 98 times and the stage only
         * passed 14.19 s later. Starvation inside this budget keeps the window (the scene is not frozen,
         * it is merely not scheduled), beyond it the reset is still enforced.
         */
        const val FISH_GOLD_STALL_TOLERANCE_MS = 2_000L
        /**
         * Tolerance for a receipt timestamp that sits slightly ahead of the compose tick clock.
         * The tick runs on the vsync instant while a receipt is stamped when the frame actually
         * reached the surface, so `lastPresented > now` by tens of milliseconds is normal, not a
         * clock fault. Anything beyond this is treated as a real regression and clears the window.
         */
        const val GOLD_CLOCK_SKEW_TOLERANCE_MS = 250L
        const val FISH_GOLD_FIRST_FRAME_GRACE_MS = 50L
        const val ORB_RETURN_MIN_MS = 350L
        const val ORB_TO_NAME_MIN_MS = 850L
        const val NAME_REVEAL_MIN_MS = 800L
        const val RESIDUE_SETTLE_MIN_MS = 450L
        private const val UNSET = Long.MIN_VALUE
        private val DEGRADED_STAGE_OUTCOMES = setOf(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            RecognitionSceneStageOutcome.DEGRADED_RESOURCE_UNAVAILABLE,
        )
        private const val MAX_PENDING_RETURN_ENERGY_EVENTS = 32

        val DEFAULT_MIN_VISIBLE_MS = mapOf(
            RecognitionSceneStage.PHOTO_STABLE to PHOTO_STABLE_MIN_MS,
            RecognitionSceneStage.ORB_WAKE to ORB_WAKE_MIN_MS,
            RecognitionSceneStage.ORB_RELEASE to ORB_RELEASE_MIN_MS,
            RecognitionSceneStage.PERIMETER_ARRIVAL to PERIMETER_ARRIVAL_MIN_MS,
            RecognitionSceneStage.PATH_TO_FISH to PATH_TO_FISH_MIN_MS,
            RecognitionSceneStage.CONTOUR_A to CONTOUR_STAGE_MIN_MS,
            RecognitionSceneStage.CONTOUR_B to CONTOUR_STAGE_MIN_MS,
            RecognitionSceneStage.CONTOUR_C to CONTOUR_STAGE_MIN_MS,
            RecognitionSceneStage.FISH_GOLD_PEAK to GOLD_PEAK_HOLD_MS,
            RecognitionSceneStage.ORB_RETURN to ORB_RETURN_MIN_MS,
            RecognitionSceneStage.ORB_TO_NAME to ORB_TO_NAME_MIN_MS,
            RecognitionSceneStage.SPECIES_NAME_REVEAL to NAME_REVEAL_MIN_MS,
            RecognitionSceneStage.RESIDUE_SETTLE to RESIDUE_SETTLE_MIN_MS,
        )
    }
}

private fun EnergyEvent.hasRenderablePath(): Boolean =
    (pathGeometry?.isValid() == true || pathSegments.any(WaterLightPathGeometry::isValid)) && level.isFinite() && level >= 0f
