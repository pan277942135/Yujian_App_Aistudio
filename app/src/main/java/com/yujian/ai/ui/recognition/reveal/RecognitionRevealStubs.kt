package com.yujian.ai.ui.recognition.reveal

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.ViewModel
import com.example.waterworld.host.WaterWorldGlyphIdentity
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.inference.InferenceAsset
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt
import com.yujian.ai.ui.waterlight.core.SceneMotionCoordinator
import java.util.UUID

data class RecognitionRevealKey(
    val recognitionSessionId: String,
    val recognitionAttemptId: String,
)

enum class RecognitionRevealEligibility {
    ANIMATED_REVEAL,
    STATIC_RESULT,
}

enum class RecognitionRevealDecisionState {
    WAITING_BOTH,
    WAITING_CLASSIFIER,
    WAITING_MAGIC_TOUCH,
    WAITING_PSTAR_PATH,
    FISH_FOCUS_READY,
    ORB_ONLY_READY,
    STATIC_RESULT,
    RECOGNITION_FAILED,
    CANCELLED,
}

enum class FishPathSnapshotBindingState {
    NOT_STARTED,
    BOUND_FISH_PATH,
    ORB_ONLY_FALLBACK,
    FAILED,
}

enum class RecognitionResultTransactionStatus {
    PENDING,
    NAVIGATED,
    ATTACHED,
    FORM_DRAWN,
}

enum class RecognitionNamePresentationMode {
    NATIVE_TEXT,
    GLYPH_REVEAL,
}

enum class ResultHandoffSubstage(val contractId: String) {
    PHOTO_SETTLE("PHOTO_SETTLE"),
    RESULT_SCENE_HANDOFF("RESULT_SCENE_HANDOFF"),
    RESULT_INFO_ARRIVAL("RESULT_INFO_ARRIVAL"),
    RESULT_SCENE_STABLE("RESULT_SCENE_STABLE"),
    NAME_STABLE("NAME_STABLE"),
}

data class RecognitionGlyphReadiness(
    val ready: Boolean = false,
    val speciesKey: String = "",
)

data class FishPathSnapshot(
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
    val photoContentVersion: Long = 0L,
    val maskSha256: String = "",
    val maskVersion: Int = 1,
    val geometryVersion: Long = 1L,
    val fishPathId: String = "path_${UUID.randomUUID()}",
    val modelVersion: String = "stub-v1",
    val pStarNormalizedSource: Offset = Offset(0.5f, 0.5f),
    val returnPathSegments: List<Offset> = emptyList(),
) {
    fun calculateContentSha256(): String = photoSha256.ifBlank { maskSha256 }
    fun isValid(): Boolean = imageId.isNotBlank() && fishPathId.isNotBlank()
}

data class OrbOnlyReturnPathSnapshot(
    val imageId: String,
    val photoSha256: String,
    val pathId: String = "orb_only_${UUID.randomUUID()}",
    val geometryVersion: Long = 1L,
) {
    fun calculateContentSha256(): String = photoSha256
    fun isValid(): Boolean = imageId.isNotBlank() && pathId.isNotBlank()
}

data class ProcessingViewportBounds(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    fun isValid(): Boolean =
        left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() &&
            right > left && bottom > top
}

data class ProcessingPhotoSnapshot(
    val geometryVersion: Long = 1L,
    val viewportBoundsInWindow: ProcessingViewportBounds = ProcessingViewportBounds(),
)

fun Rect.isValid(): Boolean = isFinite && width > 0f && height > 0f

data class CommittedResultPayload(
    val snapshotId: String = "snap_${UUID.randomUUID()}",
    val contentHash: String = "",
)

data class ResultHandoffState(
    val transactionStatus: RecognitionResultTransactionStatus = RecognitionResultTransactionStatus.PENDING,
    val completedSubstages: Set<ResultHandoffSubstage> = emptySet(),
    val lastEventSequence: Long = 0L,
    val lastEventTimestampMs: Long = 0L,
)

data class RecognitionRevealHandoff(
    val key: RecognitionRevealKey,
    val imageId: String,
    val photoSourceIdentity: String,
    val revealDecision: RecognitionRevealDecisionState?,
    val eligibility: RecognitionRevealEligibility = RecognitionRevealEligibility.STATIC_RESULT,
)

data class RecognitionResultSnapshot(
    val key: RecognitionRevealKey,
    val image: SelectedImage,
    val prediction: RecognitionPrediction,
    val productionResult: ProductionRecognitionResult,
    val subjectResult: FishSubjectResult,
    val inferenceAsset: InferenceAsset?,
    val revealEligibility: RecognitionRevealEligibility,
    val handoff: RecognitionRevealHandoff,
    val handoffState: ResultHandoffState,
    val committedPayload: CommittedResultPayload,
    val resultDataReady: Boolean = true,
)

data class RecognitionRevealSessionSnapshot(
    val recognitionSessionId: String,
    val recognitionAttemptId: String,
    val image: SelectedImage? = null,
    val attemptStartedUptimeMs: Long = SystemClock.uptimeMillis(),
    val productionResult: ProductionRecognitionResult? = null,
    val prediction: RecognitionPrediction? = null,
    val inferenceAsset: InferenceAsset? = null,
    val subjectResult: FishSubjectResult = FishSubjectResult(SubjectStatus.IDLE),
    val revealDecision: RecognitionRevealDecisionState = RecognitionRevealDecisionState.WAITING_BOTH,
    val fishPathSnapshotBindingState: FishPathSnapshotBindingState = FishPathSnapshotBindingState.NOT_STARTED,
    val fishPathBindingCommitReceiptId: String? = null,
    val fishPathSnapshotBindingDiagnostic: Map<String, Any?> = emptyMap(),
    val fishPathSnapshot: FishPathSnapshot? = null,
    val pendingFishPathSnapshot: FishPathSnapshot? = null,
    val orbOnlyReturnPathSnapshot: OrbOnlyReturnPathSnapshot? = null,
    val committedResultSnapshot: CommittedResultPayload? = null,
    val resultHandoffState: ResultHandoffState = ResultHandoffState(),
    val navigationRequested: Boolean = false,
)

fun RecognitionRevealSessionSnapshot.matches(key: RecognitionRevealKey): Boolean =
    recognitionSessionId == key.recognitionSessionId && recognitionAttemptId == key.recognitionAttemptId

data class ResultHandoffEvent(
    val identity: EvidenceHandoffIdentity,
    val substage: ResultHandoffSubstage,
    val eventSequence: Long,
    val timestampMs: Long,
    val stage: com.yujian.ai.ui.waterlight.core.RecognitionSceneStage =
        com.yujian.ai.ui.waterlight.core.RecognitionSceneStage.RESIDUE_SETTLE,
    val namePresentationMode: RecognitionNamePresentationMode = RecognitionNamePresentationMode.NATIVE_TEXT,
)

data class EvidenceHandoffIdentity(
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String? = null,
)

data class ResultHandoffReceipt(
    val accepted: Boolean,
    val rejectionReason: String? = null,
)

data class DirectResultFormReceipt(
    val identity: EvidenceHandoffIdentity,
    val snapshotId: String,
    val snapshotContentHash: String,
    val resultIdentity: String,
    val layoutWidthPx: Int,
    val layoutHeightPx: Int,
    val contentDrawn: Boolean = true,
    val formVisible: Boolean = true,
    val formInteractive: Boolean = true,
    val drawPassSequence: Long = 1L,
    val completedAtUptimeMs: Long = SystemClock.uptimeMillis(),
)

object RecognitionRevealDecisionGate {
    fun isReady(decision: RecognitionRevealDecisionState): Boolean =
        decision == RecognitionRevealDecisionState.FISH_FOCUS_READY ||
            decision == RecognitionRevealDecisionState.ORB_ONLY_READY ||
            decision == RecognitionRevealDecisionState.STATIC_RESULT

    fun isNavigable(decision: RecognitionRevealDecisionState): Boolean = isReady(decision)
}

object RecognitionResultNavigationReadiness {
    fun canNavigate(
        classifierReady: Boolean,
        identityCurrent: Boolean,
        decision: RecognitionRevealDecisionState,
        fishPathBound: Boolean,
        orbOnlyPathReady: Boolean,
    ): Boolean = classifierReady && identityCurrent && RecognitionRevealDecisionGate.isNavigable(decision)
}

object RecognitionResultHandoffConsumer {
    fun consume(
        key: RecognitionRevealKey,
        event: ResultHandoffEvent,
        store: RecognitionRevealSessionStore,
        controller: SceneMotionCoordinator,
    ): ResultHandoffReceipt {
        store.recordHandoffSubstage(key, event.substage, event.eventSequence, event.timestampMs)
        return ResultHandoffReceipt(accepted = true, rejectionReason = null)
    }
}

object RecognitionDirectResultDeliveryContract {
    fun isSnapshotReady(
        committed: CommittedResultPayload,
        dataReady: Boolean,
        sessionId: String,
        attemptId: String,
        imageId: String,
        photoSha256: String,
        photoIdentity: PhotoIdentity?,
        speciesKey: String,
        speciesName: String,
        navigationStatus: RecognitionResultTransactionStatus,
    ): Boolean = dataReady && sessionId.isNotBlank() && attemptId.isNotBlank() &&
        imageId.isNotBlank() && speciesKey.isNotBlank() && speciesName.isNotBlank()
}

object RecognitionResultProductionEvidenceWriter {
    fun reset(context: Context) = Unit

    fun writeAttemptFailure(
        context: Context,
        sessionId: String,
        attemptId: String,
        imageId: String,
        photoSha256: String,
        stage: String,
        errorCode: String,
        classifierState: String,
        subjectState: String,
        fallbackUsed: Boolean,
        bindingState: String,
    ) = Unit

    fun writeStableResult(
        context: Context,
        key: RecognitionRevealKey,
        store: RecognitionRevealSessionStore,
        controller: SceneMotionCoordinator,
    ) = Unit
}

enum class RecognitionVisualGateFailureDisposition {
    IGNORE,
    RELEASE_MOUNTED_RESULT,
    STATIC_FALLBACK_BEFORE_RESULT,
}

object RecognitionVisualGateFailureRoutePolicy {
    fun resolve(
        currentRoute: String?,
        activeAttemptId: String?,
        failedAttemptId: String,
    ): RecognitionVisualGateFailureDisposition = when {
        activeAttemptId != failedAttemptId -> RecognitionVisualGateFailureDisposition.IGNORE
        currentRoute == "result" -> RecognitionVisualGateFailureDisposition.RELEASE_MOUNTED_RESULT
        currentRoute == "recognizing" -> RecognitionVisualGateFailureDisposition.STATIC_FALLBACK_BEFORE_RESULT
        else -> RecognitionVisualGateFailureDisposition.IGNORE
    }
}

class RecognitionRevealSessionStore : ViewModel() {
    var snapshot: RecognitionRevealSessionSnapshot? = null
        private set

    private val playedKeys = mutableSetOf<RecognitionRevealKey>()
    private var lastCompletedResultSnapshot: RecognitionResultSnapshot? = null

    fun beginAttempt(
        sessionId: String,
        attemptId: String,
        image: SelectedImage,
        createdTimestampUptimeMs: Long,
    ) {
        lastCompletedResultSnapshot = null
        snapshot = RecognitionRevealSessionSnapshot(
            recognitionSessionId = sessionId,
            recognitionAttemptId = attemptId,
            image = image,
            attemptStartedUptimeMs = createdTimestampUptimeMs,
            committedResultSnapshot = CommittedResultPayload(
                snapshotId = "snap_$attemptId",
                contentHash = image.photoSha256,
            ),
        )
    }

    fun clearAttempt(preserveSession: Boolean) {
        snapshot = null
        lastCompletedResultSnapshot = null
    }

    fun recordClassifierResult(
        key: RecognitionRevealKey,
        result: ProductionRecognitionResult,
        inferenceAsset: InferenceAsset?,
        highConfidenceResult: Boolean,
    ): RecognitionRevealDecisionState? {
        val current = snapshot?.takeIf { it.matches(key) } ?: return null
        val decision = when {
            !result.ready -> RecognitionRevealDecisionState.RECOGNITION_FAILED
            current.fishPathSnapshot != null -> RecognitionRevealDecisionState.FISH_FOCUS_READY
            else -> RecognitionRevealDecisionState.STATIC_RESULT
        }
        snapshot = current.copy(
            productionResult = result,
            prediction = result.prediction ?: current.prediction,
            inferenceAsset = inferenceAsset ?: current.inferenceAsset,
            revealDecision = decision,
        )
        return decision
    }

    fun completeAttempt(
        key: RecognitionRevealKey,
        result: ProductionRecognitionResult,
        highConfidenceResult: Boolean,
        inferenceAsset: InferenceAsset?,
        handoffTimestampUptimeMs: Long,
    ): RecognitionRevealHandoff? {
        val current = snapshot?.takeIf { it.matches(key) } ?: return null
        val img = current.image ?: return null
        val pred = result.prediction ?: current.prediction ?: return null
        val decision = if (result.ready) {
            if (current.fishPathSnapshot != null) RecognitionRevealDecisionState.FISH_FOCUS_READY
            else RecognitionRevealDecisionState.STATIC_RESULT
        } else RecognitionRevealDecisionState.RECOGNITION_FAILED
        val updated = current.copy(
            productionResult = result,
            prediction = pred,
            inferenceAsset = inferenceAsset ?: current.inferenceAsset,
            revealDecision = decision,
        )
        snapshot = updated
        val handoff = RecognitionRevealHandoff(
            key = key,
            imageId = img.imageId,
            photoSourceIdentity = "id=${img.imageId}|sha256=${img.photoSha256}",
            revealDecision = decision,
            eligibility = RecognitionRevealEligibility.STATIC_RESULT,
        )
        lastCompletedResultSnapshot = RecognitionResultSnapshot(
            key = key,
            image = img,
            prediction = pred,
            productionResult = result,
            subjectResult = updated.subjectResult,
            inferenceAsset = updated.inferenceAsset,
            revealEligibility = RecognitionRevealEligibility.STATIC_RESULT,
            handoff = handoff,
            handoffState = updated.resultHandoffState,
            committedPayload = updated.committedResultSnapshot ?: CommittedResultPayload(
                snapshotId = "snap_${key.recognitionAttemptId}",
                contentHash = img.photoSha256,
            ),
            resultDataReady = true,
        )
        return handoff
    }

    fun completeAttemptWithStaticFallback(
        key: RecognitionRevealKey,
        result: ProductionRecognitionResult,
        failureCode: String,
        inferenceAsset: InferenceAsset?,
        handoffTimestampUptimeMs: Long,
    ): RecognitionRevealHandoff? = completeAttempt(
        key = key,
        result = result,
        highConfidenceResult = false,
        inferenceAsset = inferenceAsset,
        handoffTimestampUptimeMs = handoffTimestampUptimeMs,
    )

    fun updateSubject(
        key: RecognitionRevealKey,
        subjectResult: FishSubjectResult,
        geometry: MaskGeometryMetadata?,
    ) {
        val current = snapshot?.takeIf { it.matches(key) } ?: return
        snapshot = current.copy(subjectResult = subjectResult)
    }

    fun updateProcessingPhoto(key: RecognitionRevealKey, photo: ProcessingPhotoSnapshot) = Unit

    fun prepareFishPathSnapshot(key: RecognitionRevealKey, pathSnapshot: FishPathSnapshot): Boolean {
        val current = snapshot?.takeIf { it.matches(key) } ?: return false
        snapshot = current.copy(pendingFishPathSnapshot = pathSnapshot)
        return true
    }

    fun isFishPathWaitingForInputs(key: RecognitionRevealKey): Boolean = false

    fun commitPreparedFishPathSnapshot(key: RecognitionRevealKey, receipt: RecognitionPathBindingReceipt): Boolean {
        val current = snapshot?.takeIf { it.matches(key) } ?: return false
        val pending = current.pendingFishPathSnapshot ?: return false
        snapshot = current.copy(
            fishPathSnapshot = pending,
            pendingFishPathSnapshot = null,
            fishPathSnapshotBindingState = FishPathSnapshotBindingState.BOUND_FISH_PATH,
            fishPathBindingCommitReceiptId = receipt.receiptId,
        )
        return true
    }

    fun abortPreparedFishPathSnapshot(key: RecognitionRevealKey, receiptId: String?) {
        val current = snapshot?.takeIf { it.matches(key) } ?: return
        snapshot = current.copy(pendingFishPathSnapshot = null)
    }

    fun updateOrbOnlyReturnPathSnapshot(
        key: RecognitionRevealKey,
        routeSnapshot: OrbOnlyReturnPathSnapshot,
    ): Boolean {
        val current = snapshot?.takeIf { it.matches(key) } ?: return false
        snapshot = current.copy(
            orbOnlyReturnPathSnapshot = routeSnapshot,
            fishPathSnapshotBindingState = FishPathSnapshotBindingState.ORB_ONLY_FALLBACK,
            revealDecision = if (current.productionResult?.ready == true) {
                RecognitionRevealDecisionState.ORB_ONLY_READY
            } else current.revealDecision,
        )
        return true
    }

    fun expirePendingPathBinding(key: RecognitionRevealKey, nowMs: Long) {
        val current = snapshot?.takeIf { it.matches(key) } ?: return
        if (current.revealDecision == RecognitionRevealDecisionState.WAITING_PSTAR_PATH) {
            snapshot = current.copy(revealDecision = RecognitionRevealDecisionState.ORB_ONLY_READY)
        }
    }

    fun revealDecisionFor(key: RecognitionRevealKey): RecognitionRevealDecisionState? =
        snapshot?.takeIf { it.matches(key) }?.revealDecision

    fun requestResultNavigation(key: RecognitionRevealKey, nowMs: Long): Boolean {
        val current = snapshot?.takeIf { it.matches(key) } ?: return false
        if (current.navigationRequested) return false
        snapshot = current.copy(
            navigationRequested = true,
            resultHandoffState = current.resultHandoffState.copy(
                transactionStatus = RecognitionResultTransactionStatus.NAVIGATED,
            ),
        )
        return true
    }

    fun navigationAccepted(key: RecognitionRevealKey): Boolean =
        snapshot?.takeIf { it.matches(key) }?.navigationRequested == true

    fun resultNavigationRejectionReason(key: RecognitionRevealKey): String =
        if (snapshot?.matches(key) != true) "KEY_MISMATCH" else "ALREADY_NAVIGATED"

    fun markNavigationFailed(key: RecognitionRevealKey, nowMs: Long) {
        val current = snapshot?.takeIf { it.matches(key) } ?: return
        snapshot = current.copy(navigationRequested = false)
    }

    fun resultSnapshot(key: RecognitionRevealKey): RecognitionResultSnapshot? =
        lastCompletedResultSnapshot?.takeIf { it.key == key }

    fun markResultAttached(key: RecognitionRevealKey, nowMs: Long): Boolean {
        val current = snapshot?.takeIf { it.matches(key) } ?: return false
        val updatedState = current.resultHandoffState.copy(
            transactionStatus = RecognitionResultTransactionStatus.ATTACHED,
            lastEventTimestampMs = nowMs,
        )
        snapshot = current.copy(resultHandoffState = updatedState)
        lastCompletedResultSnapshot = lastCompletedResultSnapshot?.copy(handoffState = updatedState)
        return true
    }

    fun markDirectResultFormDrawn(key: RecognitionRevealKey, receipt: DirectResultFormReceipt): Boolean {
        val current = snapshot?.takeIf { it.matches(key) } ?: return false
        val updatedState = current.resultHandoffState.copy(
            transactionStatus = RecognitionResultTransactionStatus.FORM_DRAWN,
            lastEventTimestampMs = receipt.completedAtUptimeMs,
        )
        snapshot = current.copy(resultHandoffState = updatedState)
        lastCompletedResultSnapshot = lastCompletedResultSnapshot?.copy(handoffState = updatedState)
        return true
    }

    fun recordHandoffSubstage(
        key: RecognitionRevealKey,
        substage: ResultHandoffSubstage,
        sequence: Long,
        timestampMs: Long,
    ) {
        val current = snapshot?.takeIf { it.matches(key) } ?: return
        val updatedState = current.resultHandoffState.copy(
            completedSubstages = current.resultHandoffState.completedSubstages + substage,
            lastEventSequence = sequence,
            lastEventTimestampMs = timestampMs,
        )
        snapshot = current.copy(resultHandoffState = updatedState)
        lastCompletedResultSnapshot = lastCompletedResultSnapshot?.copy(handoffState = updatedState)
    }

    fun transferSceneOwner(key: RecognitionRevealKey, receipt: RecognitionSceneOwnerTransferReceipt): Boolean =
        snapshot?.matches(key) == true

    fun abortSceneOwnerTransfer(key: RecognitionRevealKey, receipt: RecognitionSceneOwnerTransferReceipt) = Unit

    fun recordProductionGlyphReadiness(key: RecognitionRevealKey, readiness: RecognitionGlyphReadiness): Boolean =
        snapshot?.matches(key) == true

    fun recordTechnicalFailure(key: RecognitionRevealKey, failureCode: String, nowUptimeMs: Long) {
        val current = snapshot?.takeIf { it.matches(key) } ?: return
        snapshot = current.copy(revealDecision = RecognitionRevealDecisionState.RECOGNITION_FAILED)
    }

    fun hasPlayed(key: RecognitionRevealKey): Boolean = key in playedKeys

    fun claimPlayback(key: RecognitionRevealKey): Boolean = playedKeys.add(key)

    fun resumePlayback(key: RecognitionRevealKey): Boolean = key in playedKeys

    fun startPlayback(key: RecognitionRevealKey) {
        playedKeys.add(key)
    }

    fun updatePlaybackProgress(key: RecognitionRevealKey, progress: Float) = Unit

    fun interruptPlayback(key: RecognitionRevealKey) = Unit

    fun releaseAnimationGeometry(key: RecognitionRevealKey, nowMs: Long) = Unit
}
