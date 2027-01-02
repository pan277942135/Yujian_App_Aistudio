package com.yujian.ai

import androidx.compose.ui.semantics.clearAndSetSemantics
import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.layout.statusBarsPadding
import com.yujian.ai.catches.GuestSyncResult
import com.yujian.ai.catches.SyncAction
import com.yujian.ai.ui.recognition.v3.V131Panel
import com.yujian.ai.visualdiagnostics.V101Panel

import com.yujian.ai.catches.canSubmitCatch
import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.recognition.v3.ScanOwner
import com.yujian.ai.ui.home.aquaglass.Landing
import com.yujian.ai.ui.home.aquaglass.StatChange
import com.yujian.ai.ui.home.aquaglass.LocalLanding
import com.yujian.ai.catches.confirmedSpecies
import com.yujian.ai.ui.home.aquaglass.SavedPhotoFlight
import com.yujian.ai.ui.home.aquaglass.SaveMotion
import com.yujian.ai.ui.home.aquaglass.WaterPlatesPreloader
import com.yujian.ai.ui.home.aquaglass.SaveDestinationKey
import com.yujian.ai.ui.home.aquaglass.SavedPhotoOverlay
import com.yujian.ai.ui.home.aquaglass.PhotoEndpoint
import com.yujian.ai.ui.home.aquaglass.LocalSaveFlight
import com.yujian.ai.ui.home.aquaglass.freezeDeparture
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.recognition.v3.ResultFaceState
import android.net.Uri
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import android.content.ClipData
import android.content.ClipboardManager
import androidx.core.content.FileProvider
import com.yujian.ai.ai.RecognitionAttemptDiagnostics
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import com.yujian.ai.ui.home.CaptureEntryButtonHandoff
import com.yujian.ai.ui.home.CaptureNavigationTransition
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.yujian.ai.ui.home.aquaglass.LocalResultLanding
import com.yujian.ai.ui.home.aquaglass.ResultLandingUi
import com.yujian.ai.ui.home.aquaglass.homeControlsReady
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.magictouch.runtime.MagicTouchProductionSegmenter
import com.yujian.ai.auth.ApiException
import com.yujian.ai.auth.AuthRepository
import com.yujian.ai.catches.CatchCompositionHintParser
import com.yujian.ai.catches.CatchCompositionStore
import com.yujian.ai.catches.CatchRepository
import com.yujian.ai.catches.CatchLocalOverlayStore
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.BsideStatus
import com.yujian.ai.catches.GuestCatchRepository
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.feedback.FeedbackRepository
import com.yujian.ai.inference.InferenceAsset
import com.yujian.ai.inference.InferenceRecorder
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.knowledge.FishKnowledgeDetail
import com.yujian.ai.knowledge.FishKnowledgeRepository
import com.yujian.ai.model.DemoData
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.session.UserSessionManager
import com.yujian.ai.presentation.presentationSpeciesName
import com.yujian.ai.privacy.AccountPrivacyCapabilities
import com.yujian.ai.privacy.PrivacyPromptFrequency
import com.yujian.ai.privacy.PrivacyPromptFrequencyStore
import com.yujian.ai.privacy.canPrompt
import com.yujian.ai.privacy.recordDismissal
import com.yujian.ai.privacy.suppressAfterManualWithdrawal
import com.yujian.ai.ui.fishguide.FishGuideTransitionCoordinator
import com.yujian.ai.ui.fishguide.FishGuideTransitionPhase
import com.yujian.ai.ui.screens.FishGuideHomeScreen
import com.yujian.ai.ui.screens.FishSpeciesDetailScreen
import com.yujian.ai.ui.screens.HomeScreen
import com.yujian.ai.ui.screens.CameraBindingSlot
import com.yujian.ai.ui.screens.IdentifyScreen
import com.yujian.ai.ui.auth.LoginV2Screen
import com.yujian.ai.ui.auth.LocalAuthPortrait
import com.yujian.ai.ui.auth.LocalAuthPhoto
import com.yujian.ai.ui.auth.LocalAuthRecord
import com.yujian.ai.ui.auth.RegisterV2Screen
import com.yujian.ai.ui.screens.MyScreen
import com.yujian.ai.ui.recorddate.RecordCalendarScreen
import com.yujian.ai.ui.screens.MyCatchesDayDetailScreen
import com.yujian.ai.ui.screens.AccountMyScreen
import com.yujian.ai.ui.screens.AccountLoginScreen
import com.yujian.ai.ui.screens.AboutYujianScreen
import com.yujian.ai.ui.screens.ChangePasswordScreen
import com.yujian.ai.ui.screens.ComingSoonKind
import com.yujian.ai.ui.screens.ComingSoonSheet
import com.yujian.ai.ui.screens.CorrectionConsentPromptSheet
import com.yujian.ai.ui.screens.DataPrivacyScreen
import com.yujian.ai.ui.screens.EditProfileScreen
import com.yujian.ai.ui.screens.LegalDocumentScreen
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.ui.screens.RecognitionIssueScreen
import com.yujian.ai.ui.screens.RecognitionResultScreen
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceIdentity
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceZipExporter
import com.yujian.ai.ui.recognition.diagnostics.RecognitionSessionEvidenceRecorder
import com.yujian.ai.ui.recognition.diagnostics.RecognitionPixelCopyGateEvent
import com.yujian.ai.ui.screens.RecognitionSaveDestination
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.identify.resolveRecognitionResultState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealEligibility
import com.yujian.ai.ui.recognition.v3.FishScanBFaceComposer
import com.yujian.ai.ui.recognition.v3.FishScanResultHandoff
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHandoff
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealSessionStore
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.matches
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionGate
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionResultNavigationReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffConsumer
import com.yujian.ai.ui.recognition.reveal.RecognitionResultProductionEvidenceWriter
import com.yujian.ai.ui.recognition.reveal.RecognitionDirectResultDeliveryContract
import com.yujian.ai.ui.recognition.reveal.RecognitionVisualGateFailureDisposition
import com.yujian.ai.ui.recognition.reveal.RecognitionVisualGateFailureRoutePolicy
import com.yujian.ai.ui.screens.RecognizingScreen
import com.yujian.ai.ui.screens.RecognitionSubjectAttemptRunner
import com.yujian.ai.ui.waterlight.core.RecognitionProgressDisplayMode
import com.yujian.ai.ui.waterlight.core.RecognitionMaskTerminalState
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEvent
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEventAction
import com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlinePolicyV1
import com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlineTracker
import com.yujian.ai.ui.waterlight.core.RecognitionGateEvent
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionGateRunStatus
import com.yujian.ai.ui.waterlight.core.RecognitionGateReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionGateProducerEvent
import com.yujian.ai.ui.waterlight.core.RecognitionSceneGateRequirements
import com.yujian.ai.ui.waterlight.core.isActiveForGateArm
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt
import com.yujian.ai.ui.waterlight.core.SceneMotionCoordinator
import com.yujian.ai.ui.home.CatchArchiveState
import com.yujian.ai.ui.home.HomeState
import com.yujian.ai.ui.home.resolveHomeState
import com.yujian.ai.ui.home.validHomeRecords
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.yujian.ai.ui.p1.AuthEntryContext
import com.yujian.ai.ui.p1.AuthOrigin
import com.yujian.ai.ui.p1.AuthMode
import com.yujian.ai.ui.p1.GuestMineScreen
import com.yujian.ai.ui.p1.FirstSavePromptCoordinator
import com.yujian.ai.ui.p1.FirstSavePromptRequest
import com.yujian.ai.ui.p1.FirstSavePromptDecision
import com.yujian.ai.ui.p1.SaveLandingDestination
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.CompositionLocalProvider
import com.yujian.ai.ui.screens.LocalArchivePhotoModifier
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionController
import com.yujian.ai.ui.home.aquaglass.CatchDetailTransitionPhase
import com.yujian.ai.ui.home.aquaglass.CatchSharedPhotoOverlay
import com.yujian.ai.ui.home.aquaglass.CatchVisualGeometryStore
import com.yujian.ai.ui.recorddetail.FishRecordDetailPresentation
import com.yujian.ai.ui.recorddetail.ResultPhotoCompositionStore
import com.yujian.ai.ui.recorddetail.FishRecordDetailScreen
import com.yujian.ai.ui.recorddetail.FishRecordDetailRoute
import com.yujian.ai.ui.recorddate.journal.*
import com.yujian.ai.ui.recorddetail.rememberRecordEditor
import com.yujian.ai.ui.recorddetail.CatchEditTarget
import com.yujian.ai.ui.recorddetail.FishMemoryCaptureMode
import com.yujian.ai.ui.recorddetail.FishMemoryCaptureScreen
import com.yujian.ai.ui.theme.WarmBackground
import com.yujian.ai.ui.theme.WaterTeal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong


@OptIn(ExperimentalSharedTransitionApi::class)
@Suppress("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
internal fun YujianApp(productionAutoPlayback: Boolean = true, welcome: com.yujian.ai.ui.welcome.Welcome? = null) {
    val activityContext = LocalContext.current
    val flightRoot = androidx.compose.ui.platform.LocalView.current
    val context = LocalContext.current.applicationContext
    val revealSessionStore: RecognitionRevealSessionStore = viewModel()
    val gateIdentityProviderRef = remember(revealSessionStore) {
        java.util.concurrent.atomic.AtomicReference<((RecognitionGateId) -> RecognitionGateIdentity?)?>(null)
    }
    val diagnosticPlaybackController = remember(revealSessionStore) {
        SceneMotionCoordinator(
            monotonicClockMs = { SystemClock.uptimeMillis() },
            gateIdentityProvider = { gateId -> gateIdentityProviderRef.get()?.invoke(gateId) },
        ).also { controller ->
            // Production keeps the Water World GL host above NavHost, so Result can mount early
            // for RETURN while the same renderer and stage controller continue through KF20.
            controller.setResultDeliveryMode(
                com.yujian.ai.ui.waterlight.core.RecognitionResultDeliveryMode.LEGACY_GLYPH_REVEAL,
            )
        }
    }
    val pathBindingCommitCoordinator = remember(revealSessionStore) { RecognitionPathBindingCommitCoordinator() }
    var diagnosticReturnRevision by remember(revealSessionStore) { mutableIntStateOf(0) }
    var diagnosticDisplayMode by remember(revealSessionStore) {
        mutableStateOf(
            if (BuildConfig.DEBUG && !productionAutoPlayback) RecognitionProgressDisplayMode.STEP_DIAGNOSTIC
            else RecognitionProgressDisplayMode.NORMAL_PROGRESS,
        )
    }
    var lastVisualGateFailure by remember(revealSessionStore) { mutableStateOf<Pair<String, String>?>(null) }
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val sessionManager = remember { UserSessionManager(context) }
    val guestId = remember { sessionManager.guestId() }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            CatchVisualGeometryStore.cleanupOrphans(activityContext)
        }
    }
    val authRepository = remember { AuthRepository() }
    val promptFrequencyStore = remember { PrivacyPromptFrequencyStore(context) }
    val catchRepository = remember { CatchRepository() }
    val localCatchOverlays = remember(context) { CatchLocalOverlayStore(context) }
    val guestCatchRepository = remember(guestId) { GuestCatchRepository(context) }
    val magicTouchRuntime = remember(context) { (context as YujianApplication).magicTouchRuntimeManager }
    val recognitionPipeline = remember(context) { (context.applicationContext as YujianApplication).recognitionPipeline }
    val recognitionEvidenceRecorder = remember(context) { RecognitionSessionEvidenceRecorder(context) }
    val magicTouchSegmenter = remember(context, magicTouchRuntime, recognitionEvidenceRecorder) {
        MagicTouchProductionSegmenter(context, magicTouchRuntime) { type, payload ->
            recognitionEvidenceRecorder.recordGateDiagnostic(type, payload)
        }
    }
    val subjectAttemptRunner = remember(scope, magicTouchSegmenter) {
        RecognitionSubjectAttemptRunner(scope = scope, segmenter = magicTouchSegmenter)
    }
    val feedbackRepository = remember { FeedbackRepository(context) }
    val inferenceRecorder = remember { InferenceRecorder(context) }
    val fishKnowledgeRepository = remember { FishKnowledgeRepository() }
    var session by remember { mutableStateOf(sessionManager.current()) }

    val authDraft = remember { com.yujian.ai.ui.auth.EntryDraft() }
    var receipt by remember { mutableStateOf<com.yujian.ai.ui.p1.AuthSuccessReceipt?>(null) }
    var receiptOwner by remember { mutableStateOf<String?>(null) }
    var authError by remember { mutableStateOf<String?>(null) }
    var catchesState by remember { mutableStateOf(CatchArchiveState()) }
    var archiveRequest by remember { mutableStateOf(0L) }
    var catchReload by remember { mutableIntStateOf(0) }
    var recognitionSessionId by remember(revealSessionStore) {
        mutableStateOf(revealSessionStore.snapshot?.recognitionSessionId)
    }
    var sessionImage by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.image) }
    var productionResult by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.productionResult) }
    var recognitionTechnicalFailure by remember { mutableStateOf(false) }
    val recognitionDiagnostics = remember(activityContext) { RecognitionAttemptDiagnostics(activityContext) }
    val terminalLoggedAttempts = remember(activityContext) {
        java.util.Collections.synchronizedSet(mutableSetOf<String>())
    }
    val scheduledPStarDeadlineAttempts = remember(revealSessionStore) {
        java.util.Collections.synchronizedSet(mutableSetOf<String>())
    }
    var subjectResult by remember(revealSessionStore) {
        mutableStateOf(revealSessionStore.snapshot?.subjectResult ?: FishSubjectResult(SubjectStatus.IDLE))
    }
    var prediction by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.prediction) }
    var inferenceAsset by remember(revealSessionStore) { mutableStateOf(revealSessionStore.snapshot?.inferenceAsset) }
    var activeRecognitionAttemptId by remember(revealSessionStore) {
        mutableStateOf(revealSessionStore.snapshot?.recognitionAttemptId)
    }
    val gateDeadlineTracker = remember(activeRecognitionAttemptId) {
        activeRecognitionAttemptId?.let(::RecognitionGateDeadlineTracker)
    }
    val gateDeadlineWake = remember(gateDeadlineTracker) { Channel<Unit>(Channel.CONFLATED) }
    var activeGateGeometryVersion by remember(gateDeadlineTracker) { mutableStateOf<Long?>(null) }
    var activeGateViewportIdentity by remember(gateDeadlineTracker) { mutableStateOf<String?>(null) }
    val acceptedGateGeometryVersions = remember(gateDeadlineTracker) { mutableMapOf<RecognitionGateId, Long>() }
    val acceptedGateViewportIdentities = remember(gateDeadlineTracker) { mutableMapOf<RecognitionGateId, String>() }
    fun gateIdentity(gateId: RecognitionGateId? = null): RecognitionGateIdentity? {
        val attemptId = activeRecognitionAttemptId ?: return null
        val image = sessionImage
        val committed = revealSessionStore.snapshot?.committedResultSnapshot
        return RecognitionGateIdentity(
            attemptId = attemptId,
            photoIdentityHash = image?.photoIdentity?.canonicalPixelSha256,
            snapshotId = committed?.snapshotId,
            snapshotContentHash = committed?.contentHash,
            recognitionSessionId = recognitionSessionId,
            photoId = image?.imageId,
            geometryVersion = activeGateGeometryVersion.takeIf {
                gateId in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR)
            },
            viewportIdentity = activeGateViewportIdentity.takeIf {
                gateId in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR)
            },
        )
    }
    // Producer receipts must quote the same pinned identity the Gate control plane armed with.
    gateIdentityProviderRef.set { gateId -> gateIdentity(gateId) }
    fun armRecognitionGate(gateId: RecognitionGateId, blocksAutoPlayback: Boolean = true): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity(gateId) ?: return false
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        val now = SystemClock.uptimeMillis()
        val existing = tracker.snapshot(now).gates[gateId]
        if (existing != null) {
            val active = existing.status.isActiveForGateArm()
            if (!active) {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_ARM_REJECTED",
                    mapOf("gateId" to gateId.name, "status" to existing.status.name, "reason" to "GATE_NOT_ARMABLE"),
                )
            }
            return active
        }
        when (tracker.armDisposition(gateId)) {
            com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.READY -> Unit
            com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.PARENT_PENDING -> {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_ARM_DEFERRED_PARENT_PENDING",
                    mapOf(
                        "gateId" to gateId.name,
                        "parentStates" to tracker.parentStatesSnapshot(gateId),
                        "independentStageDeadlineStarted" to (spec.category ==
                            com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.SOFT_VISUAL),
                    ),
                )
                if (spec.category != com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.SOFT_VISUAL) return false
            }
            com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.UPSTREAM_FAILED -> {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_BLOCKED_BY_UPSTREAM_FAILURE",
                    mapOf("gateId" to gateId.name, "failureCode" to tracker.snapshot(now).firstFailure?.failureCode),
                )
                return false
            }
        }
        val sequence = tracker.nextExternalSequence()
        val run = tracker.armOnce(
            gateId = gateId,
            nowUptimeMs = now,
            identity = identity,
            startEvent = RecognitionGateEvent(spec.startEvent, sequence, identity),
            blocksAutoPlayback = blocksAutoPlayback,
        )
        val started = run?.status?.isActiveForGateArm() == true
        if (!started) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "GATE_ARM_REJECTED",
                mapOf("gateId" to gateId.name, "status" to run?.status?.name, "failureCode" to run?.failureCode),
            )
        }
        gateDeadlineWake.trySend(Unit)
        return started
    }
    fun satisfyRecognitionGate(
        gateId: RecognitionGateId,
        sourceEventId: String,
        stageId: String = diagnosticPlaybackController.currentStage.name,
        kfId: String? = null,
        geometryVersion: Long? = null,
        contentHash: String? = null,
        snapshotId: String? = null,
        snapshotContentHash: String? = null,
        resultStatus: String = "ACCEPTED",
        eventTimestampUptimeMs: Long = SystemClock.uptimeMillis(),
    ): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity(gateId) ?: return false
        val current = tracker.snapshot(SystemClock.uptimeMillis()).gates[gateId] ?: return false
        if (current.status !in setOf(RecognitionGateRunStatus.WAITING, RecognitionGateRunStatus.RETRYING)) return false
        val spec = RecognitionGateDeadlinePolicyV1.spec(gateId)
        val sequence = tracker.nextExternalSequence()
        val receipt = RecognitionGateReceipt(
            receiptId = "${identity.attemptId}:${gateId.name}:$sequence",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = gateId,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = identity.recognitionSessionId.orEmpty(),
            attemptId = identity.attemptId,
            photoId = identity.photoId.orEmpty(),
            photoIdentityHash = identity.photoIdentityHash.orEmpty(),
            snapshotId = snapshotId ?: identity.snapshotId,
            snapshotContentHash = snapshotContentHash ?: identity.snapshotContentHash,
            sourceEventId = sourceEventId,
            eventSequence = sequence,
            stageId = stageId,
            kfId = kfId,
            geometryVersion = geometryVersion ?: identity.geometryVersion,
            contentHash = contentHash,
            monotonicTimestampMs = eventTimestampUptimeMs,
            resultStatus = resultStatus,
            viewportIdentity = identity.viewportIdentity,
        )
        val accepted = tracker.acceptReceipt(
            receipt,
            SystemClock.uptimeMillis(),
            allowLateReceiptForActiveStage = stageId == diagnosticPlaybackController.currentStage.name,
        )
        gateDeadlineWake.trySend(Unit)
        return accepted
    }

    fun acceptControllerGateProducerEvent(event: RecognitionGateProducerEvent): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity(event.gateId) ?: return false
        if (event.attemptId != identity.attemptId || event.recognitionSessionId != identity.recognitionSessionId ||
            event.photoId != identity.photoId || event.photoIdentityHash != identity.photoIdentityHash
        ) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "GATE_RECEIPT_REJECTED",
                mapOf("gateId" to event.gateId.name, "reason" to "STALE_SESSION_ATTEMPT_OR_PHOTO"),
            )
            return false
        }
        if (event.gateId in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR) &&
            (event.geometryVersion != activeGateGeometryVersion ||
                event.viewportIdentity != activeGateViewportIdentity)
        ) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "GATE_RECEIPT_REJECTED",
                mapOf(
                    "gateId" to event.gateId.name,
                    "reason" to "GEOMETRY_VERSION_MISMATCH",
                    "expectedGeometryVersion" to activeGateGeometryVersion,
                    "actualGeometryVersion" to event.geometryVersion,
                    "expectedViewportIdentity" to activeGateViewportIdentity,
                    "actualViewportIdentity" to event.viewportIdentity,
                ),
            )
            return false
        }
        val producerNowMs = SystemClock.uptimeMillis()
        val existingGateRun = tracker.snapshot(producerNowMs).gates[event.gateId]
        if (event.gateId in setOf(
                RecognitionGateId.CONTOUR_A_RENDER,
                RecognitionGateId.CONTOUR_B_RENDER,
                RecognitionGateId.CONTOUR_C_RENDER,
            ) &&
            existingGateRun?.status == RecognitionGateRunStatus.SATISFIED
        ) {
            return true
        }
        val autoArmOnProducerEventGates = setOf(
            RecognitionGateId.MASK_CONTOUR_PSTAR,
            RecognitionGateId.REVEAL_DECISION,
            RecognitionGateId.GLYPH_PATH,
            RecognitionGateId.RELEASE_RENDER,
            RecognitionGateId.PERIMETER_ARRIVAL_RENDER,
            RecognitionGateId.CONTOUR_RENDER,
            RecognitionGateId.CONTOUR_A_RENDER,
            RecognitionGateId.CONTOUR_B_RENDER,
            RecognitionGateId.CONTOUR_C_RENDER,
            RecognitionGateId.FISH_GOLD_RENDER,
            RecognitionGateId.RETURN_RENDER,
            RecognitionGateId.ORB_TO_GLYPH_RENDER,
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            RecognitionGateId.NATIVE_NAME_PRESENTATION,
            RecognitionGateId.RESIDUE_SETTLE_RENDER,
        )
        if (existingGateRun == null && event.gateId in autoArmOnProducerEventGates) {
            val spec = RecognitionGateDeadlinePolicyV1.spec(event.gateId)
            val disposition = tracker.armDisposition(event.gateId)
            if (disposition == com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.READY ||
                (disposition == com.yujian.ai.ui.waterlight.core.RecognitionGateArmDisposition.PARENT_PENDING &&
                    spec.category == com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.SOFT_VISUAL)
            ) {
                val sequence = tracker.nextExternalSequence()
                val armNowMs = minOf(event.monotonicTimestampMs, producerNowMs)
                val armed = tracker.armOnce(
                    gateId = event.gateId,
                    nowUptimeMs = armNowMs,
                    identity = identity,
                    startEvent = RecognitionGateEvent(spec.startEvent, sequence, identity),
                    blocksAutoPlayback = true,
                )
                if (armed?.status?.isActiveForGateArm() != true) {
                    recognitionEvidenceRecorder.recordGateDiagnostic(
                        "GATE_ARM_REJECTED",
                        mapOf("gateId" to event.gateId.name, "status" to armed?.status?.name),
                    )
                }
                gateDeadlineWake.trySend(Unit)
            } else {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_ARM_DEFERRED_PARENT_PENDING",
                    mapOf("gateId" to event.gateId.name, "sourceEventId" to event.sourceEventId),
                )
            }
        }
        val sequence = tracker.nextExternalSequence()
        val receipt = RecognitionGateReceipt(
            receiptId = "${identity.attemptId}:${event.gateId.name}:$sequence",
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
            eventSequence = sequence,
            stageId = event.stageId,
            kfId = event.kfId,
            geometryVersion = event.geometryVersion,
            contentHash = event.contentHash,
            monotonicTimestampMs = event.monotonicTimestampMs,
            measuredAtMonotonicMs = event.measuredAtMonotonicMs,
            resultStatus = event.resultStatus,
            viewportIdentity = event.viewportIdentity,
        )
        val accepted = tracker.acceptReceipt(
            receipt,
            SystemClock.uptimeMillis(),
            allowLateReceiptForActiveStage = event.stageId == diagnosticPlaybackController.currentStage.name,
        )
        val acceptedGeometryVersion = event.geometryVersion
        if (accepted && acceptedGeometryVersion != null && event.gateId in setOf(
                RecognitionGateId.PROCESSING_GEOMETRY,
                RecognitionGateId.ORB_ANCHOR,
            )
        ) {
            acceptedGateGeometryVersions[event.gateId] = acceptedGeometryVersion
            event.viewportIdentity?.let { acceptedGateViewportIdentities[event.gateId] = it }
        }
        recognitionEvidenceRecorder.recordGateDiagnostic(
            if (accepted) "GATE_RECEIPT_ACCEPTED" else "GATE_RECEIPT_REJECTED",
            mapOf(
                "receiptId" to receipt.receiptId,
                "gateId" to receipt.gateId.name,
                "producerId" to receipt.producerId,
                "sourceEventId" to receipt.sourceEventId,
                "eventSequence" to receipt.eventSequence,
                "stageId" to receipt.stageId,
                "geometryVersion" to receipt.geometryVersion,
                "contentHash" to receipt.contentHash,
            ),
        )
        gateDeadlineWake.trySend(Unit)
        return accepted
    }
    fun failRecognitionGate(
        gateId: RecognitionGateId,
        failureCode: String,
        failureKind: com.yujian.ai.ui.waterlight.core.RecognitionGateFailureKind =
            com.yujian.ai.ui.waterlight.core.RecognitionGateFailureKind.HARD,
    ): Boolean {
        val tracker = gateDeadlineTracker ?: return false
        val identity = gateIdentity() ?: return false
        val accepted = tracker.markFailed(
            gateId,
            failureCode,
            RecognitionGateEvent(failureCode, tracker.nextExternalSequence(), identity),
            SystemClock.uptimeMillis(),
            failureKind = failureKind,
        )
        gateDeadlineWake.trySend(Unit)
        return accepted
    }
    fun requiredGatesForStage(stage: RecognitionSceneStage): Set<RecognitionGateId>? =
        RecognitionSceneGateRequirements.forStage(
            stage,
            diagnosticPlaybackController.currentRevealDecision(),
            nativeNameFallbackRequired = diagnosticPlaybackController.nativeNameFallbackRequired(),
        )
    fun gateAffectsCurrentStage(gateId: RecognitionGateId?): Boolean {
        return RecognitionSceneGateRequirements.failureAffectsStage(
            failedGate = gateId,
            stage = diagnosticPlaybackController.currentStage,
            revealDecision = diagnosticPlaybackController.currentRevealDecision(),
        )
    }
    DisposableEffect(gateDeadlineWake) {
        onDispose { gateDeadlineWake.close() }
    }
    LaunchedEffect(gateDeadlineTracker, gateDeadlineWake, recognitionEvidenceRecorder) {
        val tracker = gateDeadlineTracker ?: return@LaunchedEffect
        val diagnosticRecorded = mutableSetOf<String>()
        val propagationAttempted = mutableSetOf<String>()
        var lastDegradedReported: Set<com.yujian.ai.ui.waterlight.core.RecognitionGateId> = emptySet()
        while (true) {
            val now = SystemClock.uptimeMillis()
            tracker.evaluateTimeouts(now)
            val trackerSnapshot = tracker.snapshot(now)
            val currentStage = diagnosticPlaybackController.currentStage
            val currentRequired = requiredGatesForStage(currentStage).orEmpty()
            val nextStage = RecognitionSceneStage.entries.getOrNull(currentStage.ordinal + 1)
            val nextRequired = nextStage?.let(::requiredGatesForStage).orEmpty()
            tracker.failureRecordsSnapshot().forEach { failure ->
                val failureId = "${failure.attemptId}:${failure.eventSequence}:${failure.gateId?.name}:${failure.failureCode}"
                val affectsStage = gateAffectsCurrentStage(failure.gateId)
                val failureSpec = failure.gateId?.let(RecognitionGateDeadlinePolicyV1.specs::get)
                val isObservational = failureSpec?.category in setOf(
                    com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.OBSERVATIONAL,
                    com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.EVIDENCE_ONLY,
                )
                val isOptional = failureSpec?.category == com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.OPTIONAL
                val isSoftVisual = failureSpec?.category == com.yujian.ai.ui.waterlight.core.RecognitionGateCategory.SOFT_VISUAL
                val isStageLocalDegradation = isSoftVisual &&
                    failureSpec?.action == com.yujian.ai.ui.waterlight.core.RecognitionGateFailureAction.DEGRADED_SATISFY &&
                    failure.failureKind in setOf(
                        com.yujian.ai.ui.waterlight.core.RecognitionGateFailureKind.SOFT_TIMEOUT,
                        com.yujian.ai.ui.waterlight.core.RecognitionGateFailureKind.SOFT_RESOURCE_UNAVAILABLE,
                    )
                if (diagnosticRecorded.add(failureId)) {
                    if (trackerSnapshot.firstFailure == failure) {
                        recognitionEvidenceRecorder.recordGateDiagnostic(
                            "FIRST_FAILURE",
                            mapOf(
                                "failureId" to failureId,
                                "gateId" to failure.gateId?.name,
                                "failureCategory" to failure.failureCategory,
                                "failureCode" to failure.failureCode,
                                "eventSequence" to failure.eventSequence,
                                "timestampUptimeMs" to failure.timestampUptimeMs,
                                "expected" to failure.expected,
                                "actual" to failure.actual,
                                "blockedDownstream" to failure.blockedDownstream.map { it.name },
                            ),
                        )
                    }
                    recognitionEvidenceRecorder.recordGateDiagnostic(
                        "GATE_FAILURE_PROPAGATION",
                        mapOf(
                            "failureId" to failureId,
                            "attemptId" to failure.attemptId,
                            "gateId" to failure.gateId?.name,
                            "failureCategory" to failure.failureCategory,
                            "failureCode" to failure.failureCode,
                            "eventSequence" to failure.eventSequence,
                            "timestampUptimeMs" to failure.timestampUptimeMs,
                            "expected" to failure.expected,
                            "actual" to failure.actual,
                            "blockedDownstream" to failure.blockedDownstream.map { it.name },
                            "currentStage" to currentStage.name,
                            "nextRequiredStage" to nextStage?.name,
                            "requiredGates" to currentRequired.map { it.name },
                            "nextRequiredGates" to nextRequired.map { it.name },
                            "diagnosticRecorded" to true,
                            "propagationPending" to (!affectsStage && !isObservational && !isOptional),
                            "controllerFailureDelivered" to false,
                            "deliveryTimestamp" to null,
                            "deliveryResult" to when {
                                isObservational -> "OBSERVATIONAL_ONLY"
                                isOptional -> "OPTIONAL_BRANCH_NOT_SELECTED"
                                else -> "PENDING"
                            },
                        ),
                    )
                }
                if ((affectsStage || isStageLocalDegradation) && propagationAttempted.add(failureId)) {
                    val delivered = diagnosticPlaybackController.onGateFailure(
                        failure.gateId,
                        failure.failureCode,
                        failure.timestampUptimeMs,
                        failure.failureKind,
                    )
                    Log.i(
                        "RecognitionRevealHandoff",
                        "VISUAL_GATE_PROPAGATED gate=${failure.gateId} failureCode=${failure.failureCode} " +
                            "delivered=$delivered stage=${currentStage.name} " +
                            "timestampUptimeMs=${failure.timestampUptimeMs}",
                    )
                    if (delivered) {
                        lastVisualGateFailure = failure.attemptId to failure.failureCode
                    }
                    recognitionEvidenceRecorder.recordGateDiagnostic(
                        "GATE_FAILURE_PROPAGATION",
                        mapOf(
                            "failureId" to failureId,
                            "gateId" to failure.gateId?.name,
                            "failureCode" to failure.failureCode,
                            "currentStage" to currentStage.name,
                            "nextRequiredStage" to nextStage?.name,
                            "requiredGates" to currentRequired.map { it.name },
                            "nextRequiredGates" to nextRequired.map { it.name },
                            "diagnosticRecorded" to true,
                            "propagationPending" to false,
                            "controllerFailureDelivered" to delivered,
                            "deliveryTimestamp" to SystemClock.uptimeMillis(),
                            "deliveryResult" to when {
                                delivered -> "DELIVERED"
                                isStageLocalDegradation -> "STAGE_LOCAL_ADVANCE_PERMISSION"
                                else -> "CONTROLLER_ALREADY_TERMINAL"
                            },
                        ),
                    )
                }
            }
            // Degraded Gates are dependency-satisfied but never equal to a real render success.
            // Report the exact set so release evidence can separate "the frame really drew" from
            // "we stopped waiting for the frame".
            val degradedNow = tracker.degradedGates()
            if (degradedNow != lastDegradedReported) {
                lastDegradedReported = degradedNow
                val strict = tracker.authorizeAdvanceStrict(currentRequired)
                Log.i(
                    "RecognitionRevealHandoff",
                    "VISUAL_GATE_DEGRADED_SET stage=${currentStage.name} " +
                        "degraded=[${degradedNow.joinToString(",") { it.name }}] " +
                        "count=${degradedNow.size} strictAuthorized=$strict",
                )
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_DEGRADED_SET",
                    mapOf(
                        "stage" to currentStage.name,
                        "degradedGates" to degradedNow.map { it.name },
                        "strictAuthorized" to strict,
                    ),
                )
            }
            val deadline = tracker.nextDeadlineUptimeMs()
            if (deadline == null) {
                gateDeadlineWake.receive()
            } else {
                val waitMs = (deadline - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                withTimeoutOrNull(waitMs) { gateDeadlineWake.receive() }
            }
        }
    }
    DisposableEffect(diagnosticPlaybackController, recognitionEvidenceRecorder, gateDeadlineTracker) {
        fun onGateStageEvent(event: RecognitionSceneStageEvent) {
            recognitionEvidenceRecorder.recordStageEvent(event)
            if (event.action == RecognitionSceneStageEventAction.ENTERED &&
                event.stage == RecognitionSceneStage.ORB_RETURN
            ) {
                val path = revealSessionStore.snapshot?.fishPathSnapshot
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "ORB_RETURN_STARTED",
                    mapOf(
                        "sessionId" to event.sessionId,
                        "attemptId" to event.attemptId,
                        "photoSha256" to gateIdentity()?.photoIdentityHash,
                        "eventSequence" to event.eventSequence,
                        "monotonicTimestampMs" to SystemClock.uptimeMillis(),
                        "sceneElapsedMs" to event.sceneElapsedMs,
                        "stageElapsedMs" to event.stageElapsedMs,
                        "fishPathId" to path?.fishPathId,
                        "fishPathHash" to path?.calculateContentSha256(),
                        "maskSha256" to path?.maskSha256,
                        "maskVersion" to path?.maskVersion,
                        "geometryVersion" to path?.geometryVersion,
                        "pathBindingReceiptId" to diagnosticPlaybackController.fishPathBindingCommitReceiptId(),
                        "modelWaitingReason" to event.modelGates.waitingReason,
                        "result" to "STARTED",
                    ),
                )
            }
            val tracker = gateDeadlineTracker ?: return
            val activeAttempt = activeRecognitionAttemptId ?: return
            if (event.attemptId != activeAttempt) return
            val now = SystemClock.uptimeMillis()
            val modelsRunning = event.modelGates.detector.name == "WAITING" ||
                event.modelGates.classifier.name == "WAITING" || event.modelGates.magicTouch.name == "PENDING"
            tracker.setRuntimeContext(
                nowUptimeMs = now,
                autoPlayback = event.playbackMode.name == "AUTO",
                modelRunning = modelsRunning,
            )
            fun startStageGate(gate: RecognitionGateId) {
                armRecognitionGate(gate)
            }
            fun startContourGate(stage: RecognitionSceneStage) {
                startStageGate(RecognitionSceneGateRequirements.contourGateFor(stage))
            }
            when (event.action) {
                RecognitionSceneStageEventAction.ENTERED -> when (event.stage) {
                    RecognitionSceneStage.PHOTO_STABLE -> Unit
                    RecognitionSceneStage.ORB_WAKE -> startStageGate(RecognitionGateId.ORB_ANCHOR)
                    RecognitionSceneStage.CONTOUR_A,
                    RecognitionSceneStage.CONTOUR_B,
                    RecognitionSceneStage.CONTOUR_C -> startContourGate(event.stage)
                    RecognitionSceneStage.FISH_GOLD_PEAK -> startStageGate(RecognitionGateId.FISH_GOLD_RENDER)
                    RecognitionSceneStage.ORB_RETURN -> startStageGate(RecognitionGateId.RETURN_RENDER)
                    RecognitionSceneStage.ORB_TO_NAME -> {
                        startStageGate(RecognitionGateId.GLYPH_PATH)
                        startStageGate(RecognitionGateId.ORB_TO_GLYPH_RENDER)

                    }
                    RecognitionSceneStage.SPECIES_NAME_REVEAL -> {
                        startStageGate(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE)
                        if (diagnosticPlaybackController.nativeNameFallbackRequired()) {
                            startStageGate(RecognitionGateId.NATIVE_NAME_PRESENTATION)
                        }
                    }
                    RecognitionSceneStage.RESIDUE_SETTLE -> startStageGate(RecognitionGateId.RESIDUE_SETTLE_RENDER)
                    else -> Unit
                }
                RecognitionSceneStageEventAction.EXITED -> Unit
                RecognitionSceneStageEventAction.BLOCKED -> if (!diagnosticPlaybackController.isFailed()) {
                    // Stage-completion render gates are only legally satisfiable once the stage
                    // reaches completion (elapsed >= minVisibleMs). Arming them on BLOCKED gives
                    // each render gate its full spec timeout exclusively for rendering and avoids
                    // billing normal stage playback to MAX_NON_MODEL_BLOCKED_WAIT_PER_ATTEMPT_MS.
                    when (event.stage) {
                        RecognitionSceneStage.ORB_RELEASE -> startStageGate(RecognitionGateId.RELEASE_RENDER)
                        RecognitionSceneStage.PERIMETER_ARRIVAL -> if (event.modelGates.detector.name != "WAITING") {
                            startStageGate(RecognitionGateId.PERIMETER_ARRIVAL_RENDER)
                        }
                        RecognitionSceneStage.PATH_TO_FISH -> if (event.modelGates.magicTouch.name != "PENDING") {
                            startStageGate(RecognitionGateId.MASK_CONTOUR_PSTAR)
                        }
                        RecognitionSceneStage.CONTOUR_A,
                        RecognitionSceneStage.CONTOUR_B,
                        RecognitionSceneStage.CONTOUR_C -> startContourGate(event.stage)
                        RecognitionSceneStage.FISH_GOLD_PEAK -> startStageGate(RecognitionGateId.FISH_GOLD_RENDER)
                        RecognitionSceneStage.ORB_RETURN -> startStageGate(RecognitionGateId.RETURN_RENDER)
                        RecognitionSceneStage.ORB_TO_NAME -> startStageGate(RecognitionGateId.ORB_TO_GLYPH_RENDER)
                        RecognitionSceneStage.SPECIES_NAME_REVEAL -> {
                            startStageGate(RecognitionGateId.GLYPH_REVEAL_NAME_STABLE)
                            if (diagnosticPlaybackController.nativeNameFallbackRequired()) {
                                startStageGate(RecognitionGateId.NATIVE_NAME_PRESENTATION)
                            }
                        }
                        RecognitionSceneStage.RESIDUE_SETTLE -> startStageGate(RecognitionGateId.RESIDUE_SETTLE_RENDER)
                        else -> Unit
                    }
                }
            }
            gateDeadlineWake.trySend(Unit)
        }
        diagnosticPlaybackController.setStageEventObserver(::onGateStageEvent)
        diagnosticPlaybackController.setGateProducerObserver(::acceptControllerGateProducerEvent)
        diagnosticPlaybackController.setStageAdvanceAuthorizer { stage, _ ->
            val required = requiredGatesForStage(stage) ?: return@setStageAdvanceAuthorizer false
            val tracker = gateDeadlineTracker ?: return@setStageAdvanceAuthorizer false
            tracker.authorizeAdvance(required) && required.all { gate ->
                gate !in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR) ||
                    (acceptedGateGeometryVersions[gate] == activeGateGeometryVersion &&
                        acceptedGateViewportIdentities[gate] == activeGateViewportIdentity)
            }
        }
        diagnosticPlaybackController.setStageAdvanceBlockReasonProvider { stage, nowMs ->
            val required = requiredGatesForStage(stage)
                ?: return@setStageAdvanceBlockReasonProvider "WAITING_FOR_REVEAL_BRANCH_DECISION"
            val tracker = gateDeadlineTracker ?: return@setStageAdvanceBlockReasonProvider "WAITING_FOR_GATE_TRACKER"
            val runs = tracker.snapshot(nowMs).gates
            val blockers = required.mapNotNull { gate ->
                val run = runs[gate]
                when {
                    run?.status != RecognitionGateRunStatus.SATISFIED ->
                        "${gate.name}=${run?.status?.name ?: "NOT_ARMED"}${run?.failureCode?.let { ":$it" }.orEmpty()}"
                    gate in setOf(RecognitionGateId.PROCESSING_GEOMETRY, RecognitionGateId.ORB_ANCHOR) &&
                        (acceptedGateGeometryVersions[gate] != activeGateGeometryVersion ||
                            acceptedGateViewportIdentities[gate] != activeGateViewportIdentity) ->
                        "${gate.name}=STALE_GEOMETRY_IDENTITY(expectedVersion=${activeGateGeometryVersion ?: "missing"},acceptedVersion=${acceptedGateGeometryVersions[gate] ?: "missing"},expectedViewport=${activeGateViewportIdentity ?: "missing"},acceptedViewport=${acceptedGateViewportIdentities[gate] ?: "missing"})"
                    else -> null
                }
            }
            blockers.takeIf(List<String>::isNotEmpty)?.joinToString(prefix = "WAITING_FOR_GATES:")
        }
        recognitionEvidenceRecorder.setPixelCopyGateObserver { event ->
            val currentIdentity = gateIdentity()
            if (currentIdentity == null || event.identity.sessionId != currentIdentity.recognitionSessionId ||
                event.identity.attemptId != currentIdentity.attemptId ||
                event.identity.imageId != currentIdentity.photoId ||
                event.identity.photoSha256 != currentIdentity.photoIdentityHash
            ) {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "GATE_RECEIPT_REJECTED",
                    mapOf("gateId" to RecognitionGateId.PIXELCOPY_CAPTURE.name, "reason" to "STALE_PIXELCOPY_IDENTITY"),
                )
                return@setPixelCopyGateObserver
            }
            if (event.requestSubmitted) {
                armRecognitionGate(RecognitionGateId.PIXELCOPY_CAPTURE, blocksAutoPlayback = false)
            } else if (event.captureSucceeded == true) {
                satisfyRecognitionGate(
                    RecognitionGateId.PIXELCOPY_CAPTURE,
                    sourceEventId = "PIXELCOPY_RESULT:${event.status}",
                    stageId = event.stageId,
                    contentHash = event.identity.photoSha256,
                    eventTimestampUptimeMs = event.monotonicTimestampMs,
                )
            } else {
                failRecognitionGate(RecognitionGateId.PIXELCOPY_CAPTURE, "PIXELCOPY_${event.status}")
            }
        }
        onDispose {
            diagnosticPlaybackController.setStageEventObserver(null)
            diagnosticPlaybackController.setGateProducerObserver(null)
            diagnosticPlaybackController.setStageAdvanceAuthorizer(null)
            diagnosticPlaybackController.setStageAdvanceBlockReasonProvider(null)
            recognitionEvidenceRecorder.setPixelCopyGateObserver(null)
        }
    }
    val clockOwner = revealSessionStore.snapshot?.takeIf { it.recognitionAttemptId == activeRecognitionAttemptId }
    val recognitionAttemptDeadline = remember(recognitionSessionId, activeRecognitionAttemptId, clockOwner?.attemptStartedUptimeMs) {
        activeRecognitionAttemptId?.let {
            RecognitionAttemptDeadline(
                startedAtUptimeMs = clockOwner?.attemptStartedUptimeMs ?: SystemClock.uptimeMillis(),
                timeoutMs = debugRecognitionAttemptTimeoutMs(context),
            )
        }
    }
    var captureResetToken by remember { mutableIntStateOf(0) }
    val preparing = remember { java.util.concurrent.atomic.AtomicReference<String?>(null) }
    var catchSaving by remember { mutableStateOf(false) }
    var uncertainRecord by rememberSaveable { mutableStateOf<Pair<String,String>?>(null) }
    var catchSaveError by rememberSaveable { mutableStateOf<String?>(null) }
    var catchSaveRequiresLogin by rememberSaveable { mutableStateOf(false) }
    var pendingRecognitionLoginReturn by remember { mutableStateOf(false) }
    var navigatingFromResult by remember { mutableStateOf(false) }
    var pendingSavedAttemptId by remember { mutableStateOf<String?>(null) }
    var flight by remember { mutableStateOf<SavedPhotoFlight?>(null) }
    var collectionNotice by remember { mutableStateOf<SaveDestinationKey?>(null) }
    var collectionNoticeIsFirst by remember { mutableStateOf(false) }
    val flightOwner = session?.userId?.let { "auth:$it" } ?: "guest:$guestId"
    // Only IDs survive activity recreation. No credentials or raw photo references in routes.
    var promptRecordId by rememberSaveable(flightOwner) { mutableStateOf<String?>(null) }
    var authRecordId by rememberSaveable(flightOwner) { mutableStateOf<String?>(null) }
    var authFromMine by rememberSaveable(flightOwner) { mutableStateOf(false) }
    fun guestRecords() = catchesState.catches.filter {
        session == null && catchesState.ownerKey == "guest:$guestId" && it.id.isNotBlank()
    }
    fun guestPhoto(record: RemoteCatch?) = record?.imageUrl?.takeIf { File(it).isFile }
        ?.let { Uri.fromFile(File(it)).toString() }
    fun authContext(mode: AuthMode): AuthEntryContext {
        val records = guestRecords()
        val target = records.firstOrNull { it.id == authRecordId }
        return if (target == null) AuthEntryContext(initialMode = mode)
        else AuthEntryContext(
            initialMode = mode,
            origin = if (authFromMine) AuthOrigin.GUEST_MINE else AuthOrigin.FIRST_SAVE_PROMPT,
            localCatchCount = records.size,
            previewPhotoRef = guestPhoto(target),
        )
    }
    fun consumePrompt(explicit: Boolean = false) {
        if (promptRecordId == null || (!explicit && sessionManager.canShowFirstSavePrompt(guestId))) return
        sessionManager.markFirstSavePromptConsumed(guestId)
        promptRecordId = null
    }
    var migrationToken by remember { mutableStateOf<com.yujian.ai.ui.p1.MigrationLockToken?>(null) }
    var migrationId by remember { mutableStateOf(0L) }
    var syncReport by remember { mutableStateOf<GuestSyncResult?>(null) }
    var migrationJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var checkedGeneration by remember { mutableStateOf(-1L) }
    var syncDetails by remember { mutableStateOf(false) }
    var guideSpecies by remember { mutableStateOf(emptyList<FishGuideItem>()) }
    var guideLoading by remember { mutableStateOf(true) }
    var guideOfflinePreview by remember { mutableStateOf(false) }
    var guideError by remember { mutableStateOf<String?>(null) }
    var guideRetry by remember { mutableIntStateOf(0) }
    val fishGuideTransition = remember { FishGuideTransitionCoordinator() }
    var comingSoon by remember { mutableStateOf<ComingSoonKind?>(null) }
    var promptFrequency by remember { mutableStateOf(promptFrequencyStore.load()) }
    val withdrawals = remember { androidx.compose.runtime.mutableStateMapOf<String,Boolean>() }
    var correctionPromptVisible by remember(flightOwner) { mutableStateOf(false) }
    var consentLoading by remember(flightOwner) { mutableStateOf(false) }
    var consentError by remember(flightOwner) { mutableStateOf<String?>(null) }
    val backStackEntry by nav.currentBackStackEntryAsState()
    val cameraBindings = remember { CameraBindingSlot() }
    val currentRoute = backStackEntry?.destination?.route
    val lastRoute = remember { java.util.concurrent.atomic.AtomicReference<String?>(null) }
    val portraitMs = remember(currentRoute) {
        val from = lastRoute.getAndSet(currentRoute)
        val forms = setOf("auth/login", "register")
        when {
            from in forms && currentRoute in forms -> 330
            currentRoute in forms -> 480
            from in forms && authRecordId != null -> 460
            else -> 380
        }
    }
    val mediaFeedback = remember(backStackEntry, flightOwner) { mutableStateOf<MediaFeedback?>(null) }
    fun tell(scene: Int, count: Int? = null, retry: (() -> Unit)? = null) {
        val prior = mediaFeedback.value
        if (FeedbackPolicy.canShow(prior?.scene,scene))
            mediaFeedback.value = MediaFeedback(scene,count,retry)
    }
    var mediaTarget by remember(flightOwner) {
        mutableStateOf<Pair<androidx.navigation.NavBackStackEntry, String>?>(null)
    }
    fun mediaTargetActive(entry: androidx.navigation.NavBackStackEntry, id: String, owner: String): Boolean =
        nav.currentBackStackEntry === entry && entry.arguments?.getString("catchId") == id &&
            (session?.userId?.let { "auth:$it" } ?: "guest:$guestId") == owner &&
            catchesState.catches.any { it.id == id }

    fun refreshLocalCatch(id: String) {
        val updated = catchesState.catches.map { if (it.id == id) localCatchOverlays.apply(it) else it }
        catchesState = catchesState.copy(
            catches = updated,
            statistics = if (session == null) guestCatchRepository.statistics(updated) else catchesState.statistics,
        )
    }
    val memoryMediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(30),
    ) { selectedUris ->
        val target = mediaTarget
        mediaTarget = null
        if (target != null && selectedUris.isNotEmpty()) {
            val (entry, id) = target
            val owner = flightOwner
            scope.launch {
                var successes = 0
                for (uri in selectedUris.distinct()) {
                    if (!mediaTargetActive(entry, id, owner)) return@launch
                    try {
                        withContext(Dispatchers.IO) { localCatchOverlays.importUri(id, uri) }
                        successes++
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        // The picker can return a mixture of readable and expired grants.
                    }
                }
                if (!mediaTargetActive(entry, id, owner)) return@launch
                refreshLocalCatch(id)
                val failed = selectedUris.distinct().size - successes
                FeedbackPolicy.importIssue(selectedUris.distinct().size,successes)?.let { tell(it,failed) }
            }
        }
    }

    fun logoutToHome() {
        mediaTarget = null
        pendingRecognitionLoginReturn = false
        com.yujian.ai.ui.mycatches.MyCatchesCalendarBridge.clear()
        sessionManager.clear()
        migrationJob?.cancel()
        migrationToken = null
        syncReport = null
        syncDetails = false
        receipt = null
        correctionPromptVisible = false
        authDraft.clear()
        session = null
        catchesState = CatchArchiveState()
        collectionNotice = null
        collectionNoticeIsFirst = false
        CaptureNavigationTransition.fromEmptyHome.value = false
        nav.navigate("home") {
            popUpTo("home") { inclusive = false }
            launchSingleTop = true
        }
    }

    fun clearRecognitionSession(
        preserveSession: Boolean = false,
        completionReason: String = "CANCELLED",
    ) {
        catchSaving = false
        preparing.set(null)
        val clearedAttemptId = activeRecognitionAttemptId
        if (clearedAttemptId != null) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                if (completionReason == "SAVED") "ATTEMPT_COMPLETED" else "ATTEMPT_CANCELLED",
                mapOf(
                    "attemptId" to clearedAttemptId,
                    "reason" to completionReason,
                    "stage" to diagnosticPlaybackController.currentStage.name,
                ),
            )
            terminalLoggedAttempts.remove(clearedAttemptId)
            FishScanResultHandoff.clearAttempt(clearedAttemptId, saved = completionReason == "SAVED")
        }
        subjectAttemptRunner.cancel()
        diagnosticPlaybackController.cancelSession()
        revealSessionStore.clearAttempt(preserveSession)
        activeRecognitionAttemptId = null
        sessionImage = null
        productionResult = null
        recognitionTechnicalFailure = false
        subjectResult = FishSubjectResult(SubjectStatus.IDLE)
        prediction = null
        inferenceAsset = null
        uncertainRecord = null
        catchSaveError = null
        catchSaveRequiresLogin = false
        if (!preserveSession) recognitionSessionId = null
        captureResetToken++
        scope.launch(Dispatchers.IO) {
            runCatching { RecognitionImageStore.pruneStaleInputs(context, keepFilePath = null) }
        }
    }

    val homeResumed = currentRoute == "home" &&
        backStackEntry?.lifecycle?.currentStateFlow?.collectAsState()?.value == androidx.lifecycle.Lifecycle.State.RESUMED
    LaunchedEffect(currentRoute, collectionNotice, homeResumed, flightOwner) {
        val notice = collectionNotice ?: return@LaunchedEffect
        if (currentRoute == "home" && notice.owner == flightOwner) {
            if (!homeResumed) return@LaunchedEffect
            kotlinx.coroutines.delay(1350)
        }
        collectionNotice = null
        collectionNoticeIsFirst = false
    }

    fun startCapture(
        openGallery: Boolean = false,
        preserveSession: Boolean = false,
        returnToHome: Boolean = true,
    ) {
        navigatingFromResult = false
        if (!returnToHome) CaptureNavigationTransition.resetAnchor()
        if (openGallery) CaptureNavigationTransition.fromEmptyHome.value = false
        scope.launch { WaterPlatesPreloader.preload(activityContext, source = if (openGallery) "gallery_entry" else "capture_entry") }
        clearRecognitionSession(preserveSession)
        if (recognitionSessionId == null) recognitionSessionId = UUID.randomUUID().toString()
        nav.navigate(if (openGallery) "identify?openGallery=true" else "identify") {
            if (returnToHome) {
                popUpTo("home") { inclusive = false }
            }
            launchSingleTop = true
        }
    }

    // Keep the previous entry and its image alive until normalization accepts a replacement.
    fun replaceCapture(gallery: Boolean = false) {
        if (nav.currentDestination?.route !in setOf("result","recognition_issue","recognizing")) return
        nav.navigate(if (gallery) "identify?openGallery=true" else "identify") { launchSingleTop = true }
    }

    fun enterCapture(
        openGallery: Boolean = false,
        preserveSession: Boolean = false,
        returnToHome: Boolean = true,
    ) {
        startCapture(
            openGallery = openGallery,
            preserveSession = preserveSession,
            returnToHome = returnToHome,
        )
    }

    fun recordFishPathSessionStoreBinding(phase: String, key: RecognitionRevealKey) {
        val boundState = revealSessionStore.snapshot?.takeIf { it.matches(key) } ?: return
        val payload = linkedMapOf<String, Any?>(
            "phase" to phase,
            "sessionStoreState" to boundState.fishPathSnapshotBindingState.name,
            "pathBindingCommitReceiptId" to boundState.fishPathBindingCommitReceiptId,
            "revealDecision" to boundState.revealDecision.name,
            "pathBound" to (boundState.fishPathSnapshot != null),
            "pathPending" to (boundState.pendingFishPathSnapshot != null),
        ).apply { putAll(boundState.fishPathSnapshotBindingDiagnostic) }
        Log.i(
            "RecognitionRevealHandoff",
            "FISH_PATH_SESSION_STORE_BINDING phase=$phase attempt=${key.recognitionAttemptId} " +
                "state=${boundState.fishPathSnapshotBindingState} decision=${boundState.revealDecision} " +
                "pathBound=${boundState.fishPathSnapshot != null} pending=${boundState.pendingFishPathSnapshot != null} " +
                "reason=${boundState.fishPathSnapshotBindingDiagnostic["reason"]} " +
                "pendingInputs=${boundState.fishPathSnapshotBindingDiagnostic["pendingInputs"]}",
        )
        recognitionEvidenceRecorder.recordGateDiagnostic("FISH_PATH_SESSION_STORE_BINDING", payload)
        boundState.fishPathSnapshot?.let { snapshot ->
            Log.i(
                "RecognitionRevealHandoff",
                "FISH_PATH_SNAPSHOT_BOUND phase=$phase session=${snapshot.sessionId} " +
                    "attempt=${snapshot.attemptId} image=${snapshot.imageId} " +
                    "maskSha=${snapshot.maskSha256.take(16)} maskVersion=${snapshot.maskVersion} " +
                    "geometryVersion=${snapshot.geometryVersion} " +
                    "pStar=${snapshot.pStarNormalizedSource.x},${snapshot.pStarNormalizedSource.y} " +
                    "pathId=${snapshot.fishPathId} returnSegments=${snapshot.returnPathSegments.size} " +
                    "decision=${boundState.revealDecision} snapshotValid=${snapshot.isValid()}",
            )
        }
    }

    fun handleIdentifyImageReady(selected: SelectedImage, replacing: Boolean = false) {
        val caller = nav.currentBackStackEntry
        subjectAttemptRunner.cancel()
        scope.launch { WaterPlatesPreloader.preload(activityContext, source = "identify_ready") }
        val prepared = com.yujian.ai.ui.recognition.v3.GalleryLight.current?.preparedOwnerFor(
            selected.imageId, selected.photoSha256, selected.photoIdentity?.photoContentVersion ?: 0L,
        )
        val sid = prepared?.session ?: UUID.randomUUID().toString()
        val aid = prepared?.attempt ?: UUID.randomUUID().toString()
        if (!preparing.compareAndSet(null,aid)) return
        scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                recognitionDiagnostics.begin(sid, aid, selected)
                recognitionEvidenceRecorder.beginAttempt(
                    RecognitionEvidenceIdentity(
                        sessionId = sid,
                        attemptId = aid,
                        imageId = selected.imageId,
                        photoSha256 = selected.photoSha256,
                    ),
                    directResultMode = false,
                )
                RecognitionResultProductionEvidenceWriter.reset(activityContext)
            } }.onFailure { error ->
                if (error is CancellationException) throw error
                Log.e("FishScan","ATTEMPT_DIAGNOSTICS_INIT_FAILED",error)
            }
            if (!preparing.compareAndSet(aid,null) || !canRecoverRecognitionEntry(caller ?: return@launch,nav.currentBackStackEntry)) return@launch
            if (replacing) activeRecognitionAttemptId?.let { FishScanResultHandoff.clearAttempt(it) }
            recognitionSessionId = sid
            activeRecognitionAttemptId = aid
            sessionImage = selected
            revealSessionStore.beginAttempt(
                requireNotNull(recognitionSessionId),
                requireNotNull(activeRecognitionAttemptId),
                selected,
                createdTimestampUptimeMs = SystemClock.uptimeMillis(),
            )
            diagnosticDisplayMode = if (BuildConfig.DEBUG && !productionAutoPlayback) {
                RecognitionProgressDisplayMode.STEP_DIAGNOSTIC
            } else {
                RecognitionProgressDisplayMode.NORMAL_PROGRESS
            }
            // Both camera and gallery enter the same single-clock lifecycle; Debug defaults to Production AUTO.
            diagnosticPlaybackController.beginNewSession(
                RecognitionSceneIdentity(
                    sessionId = requireNotNull(recognitionSessionId),
                    attemptId = requireNotNull(activeRecognitionAttemptId),
                    imageId = selected.imageId,
                    photoSha256 = selected.photoSha256,
                    photoContentVersion = selected.photoIdentity?.photoContentVersion ?: 0L,
                    photoIdentity = selected.photoIdentity,
                ),
                debugBuild = BuildConfig.DEBUG && !productionAutoPlayback,
                nowMs = SystemClock.uptimeMillis(),
            )
            productionResult = null
            recognitionTechnicalFailure = false
            subjectResult = FishSubjectResult(SubjectStatus.IDLE)
            prediction = null
            inferenceAsset = null
            uncertainRecord = null
        catchSaveError = null
            catchSaveRequiresLogin = false
            nav.navigate("recognizing") {
                if (replacing) popUpTo("home") { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    fun returnToRecognitionAfterLogin(): Boolean {
        if (!pendingRecognitionLoginReturn) return false
        pendingRecognitionLoginReturn = false
        catchSaveRequiresLogin = false
        catchReload++
        return nav.popBackStack("result", inclusive = false)
    }

    fun adoptGuestArchive(loggedIn: com.yujian.ai.session.UserSession, readOnly: Boolean = false) {
        if (migrationToken != null) return
        val generation = sessionManager.currentGeneration()
        if (!sessionManager.matches(loggedIn, generation)) return
        checkedGeneration = generation
        syncReport = null
        val token = com.yujian.ai.ui.p1.MigrationLockToken(loggedIn.userId, generation, ++migrationId)
        migrationToken = token
        fun current() = migrationToken == token && sessionManager.matches(loggedIn, generation)
        migrationJob = scope.launch {
            try {
                val report = guestCatchRepository.migrateToRemote(
                    loggedIn.accessToken, loggedIn.userId, catchRepository, localCatchOverlays, readOnly, ::current
                ) { old, fresh ->
                    if (!current()) throw CancellationException()
                    CatchVisualGeometryStore.migrateOwnerScope(activityContext, "guest:$guestId",
                        "auth:${loggedIn.userId}", mapOf(old.id to fresh.id))
                    if (!current()) throw CancellationException()
                    RealmMaster.archive(activityContext).migrate("guest:$guestId",old.id,old.imageUrl,
                        "auth:${loggedIn.userId}",fresh.id,fresh.imageUrl,old.clientRecordId ?: old.id,
                        requireNotNull(fresh.clientRecordId),retainSource=true)
                }
                if (!current()) return@launch
                if (report.status == 401) {
                    logoutToHome()
                    return@launch
                }
                syncReport = report.takeUnless { it == GuestSyncResult() }
            } finally {
                if (migrationToken == token) {
                    migrationToken = null
                    catchReload++
                }
            }
        }
    }

    fun applyBsideStatus(catchId: String, status: BsideStatus, resultUri: String?) {
        catchesState = catchesState.copy(
            catches = catchesState.catches.map { item ->
                if (item.id == catchId) item.copy(
                    bsideStatus = status,
                    bsideUri = if (status == BsideStatus.READY) resultUri else null,
                ) else item
            },
        )
    }

    fun requestBsideGeneration(record: RemoteCatch) {
        val active = session ?: return
        if (record.bsideStatus == BsideStatus.GENERATING) return
        applyBsideStatus(record.id, BsideStatus.GENERATING, null)
        scope.launch {
            runCatching { catchRepository.createBsideJob(active.accessToken, record.id) }
                .onSuccess { generated -> applyBsideStatus(record.id, generated.status, generated.resultUri) }
                .onFailure {
                    applyBsideStatus(record.id, BsideStatus.FAILED, null)
                }
        }
    }

    suspend fun refreshBsideStatus(catchId: String): Boolean {
        val active = session ?: return true
        return runCatching { catchRepository.bsideStatus(active.accessToken, catchId) }
            .onSuccess { generated -> applyBsideStatus(catchId, generated.status, generated.resultUri) }
            .map { it.status != BsideStatus.GENERATING }
            .getOrDefault(false)
    }

    // Inference uploads are consent-scoped. Existing queued artifacts are not
    // flushed automatically because their original-photo provenance predates
    // the current server consent check.
    val accountGeneration = sessionManager.currentGeneration()
    LaunchedEffect(accountGeneration, session?.accessToken) {
        val active = session ?: return@LaunchedEffect
        if (checkedGeneration != accountGeneration) adoptGuestArchive(active, readOnly = true)
        val order = sessionManager.beginProfileRequest(active, accountGeneration)
        try {
            val fresh = authRepository.getProfile(active.accessToken)
            if (isActive) sessionManager.updateProfile(active, accountGeneration, order, fresh)?.let { session = it }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            if ((error as? ApiException)?.statusCode == 401 && sessionManager.matches(active, accountGeneration)) logoutToHome()
        }
    }
    LaunchedEffect(guideRetry) {
        guideLoading = true
        guideError = null
        runCatching { fishKnowledgeRepository.listSpecies() }
            .onSuccess { remote ->
                guideSpecies = mergeGuideItems(remote)
                guideOfflinePreview = false
            }
            .onFailure { error ->
                android.util.Log.e("YujianHome", "guide load failed", error)
                guideOfflinePreview = guideSpecies.isNotEmpty()
                guideError = error.message ?: "Fish Knowledge API 暂不可用"
            }
        guideLoading = false
    }
    LaunchedEffect(session?.accessToken, accountGeneration, catchReload, migrationToken) {
        val request = ++archiveRequest
        val reload = catchReload
        val migration = migrationToken
        fun current() = isActive && request == archiveRequest && reload == catchReload &&
            migration == migrationToken && sessionManager.isGenerationCurrent(accountGeneration)
        val active = session
        val archiveOwnerKey = active?.userId ?: "guest:$guestId"
        catchesState = catchesState.beginLoad(archiveOwnerKey, accountGeneration)
        val started = catchesState
        runCatching {
            if (active == null) {
                val local = localCatchOverlays.apply(guestCatchRepository.listCatches())
                CatchArchiveState(
                    catches = local,
                    statistics = guestCatchRepository.statistics(local),
                    resolved = true,
                    ownerKey = archiveOwnerKey,
                    sessionGeneration = accountGeneration,
                )
            } else {
                val records = localCatchOverlays.apply(catchRepository.listCatches(active.accessToken))
                if (!current()) throw CancellationException()
                val statistics = catchRepository.statistics(active.accessToken)
                val pending = migration != null || checkedGeneration != accountGeneration ||
                    syncReport?.action?.let { it != SyncAction.VIEW } == true
                if (records.isEmpty() && (pending || statistics.totalCatches > 0) && started.catches.isNotEmpty()) {
                    return@runCatching started.copy(loading = false)
                }
                CatchArchiveState(
                    catches = records,
                    statistics = statistics,
                    resolved = records.isNotEmpty() || (!pending && statistics.totalCatches == 0),
                    error = if (records.isEmpty() && !pending && statistics.totalCatches > 0) activityContext.rfTitle(129) else null,
                    ownerKey = archiveOwnerKey,
                    sessionGeneration = accountGeneration,
                )
            }
        }.onSuccess {
            if (current() && catchesState === started) catchesState = it
        }.onFailure { error ->
            if (error is CancellationException) throw error
            if (!current() || catchesState !== started) return@onFailure
            if ((error as? ApiException)?.statusCode == 401) logoutToHome()
            else catchesState = started.failLoad(activityContext.rfTitle(129)).let {
                if (it.catches.isEmpty()) it.copy(resolved = false) else it
            }
        }
    }

    fun completeRecognitionAttempt(result: ProductionRecognitionResult, attemptId: String): RecognitionRevealHandoff? {
        Log.i("RecognitionRevealHandoff", "RESULT_HANDOFF_ATTEMPT phase=COMPLETE attempt=$attemptId ready=${result.ready} route=$currentRoute")
        productionResult = result
        recognitionTechnicalFailure = false
        prediction = result.prediction
        val sessionId = recognitionSessionId ?: run {
            Log.w("RecognitionRevealHandoff", "RESULT_HANDOFF_REJECTED attempt=$attemptId reason=SESSION_MISSING")
            return null
        }
        val completed = revealSessionStore.completeAttempt(
            key = RecognitionRevealKey(sessionId, attemptId),
            result = result,
            highConfidenceResult = result.prediction?.let {
                resolveRecognitionResultState(it) == RecognitionUiState.RESULT_HIGH
            } == true,
            inferenceAsset = inferenceAsset ?: revealSessionStore.snapshot?.inferenceAsset,
            handoffTimestampUptimeMs = SystemClock.uptimeMillis(),
        )
        val storeState = revealSessionStore.snapshot?.takeIf {
            it.matches(RecognitionRevealKey(sessionId, attemptId))
        }
        Log.i(
            "RecognitionRevealHandoff",
            "RESULT_HANDOFF_${if (completed == null) "REJECTED" else "ACCEPTED"} phase=COMPLETE " +
                "attempt=$attemptId decision=${completed?.revealDecision ?: storeState?.revealDecision} " +
                "reason=${if (completed == null) "COMPLETE_ATTEMPT_UNAVAILABLE" else "NONE"} " +
                "pathBinding=${storeState?.fishPathSnapshotBindingState} " +
                "pathBound=${storeState?.fishPathSnapshot != null} pathPending=${storeState?.pendingFishPathSnapshot != null} " +
                "pendingInputs=${storeState?.fishPathSnapshotBindingDiagnostic?.get("pendingInputs")} " +
                "bindingReason=${storeState?.fishPathSnapshotBindingDiagnostic?.get("reason")}",
        )
        return completed
    }

    /** Re-run the frozen Reveal Decision after any late Subject, Photo, or Path join callback. */
    fun retryReadyRecognitionHandoff(attemptId: String): Boolean {
        if (activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return false
        val handoffNowMs = SystemClock.uptimeMillis()
        val sessionId = recognitionSessionId ?: return false
        val key = RecognitionRevealKey(sessionId, attemptId)
        val saved = revealSessionStore.snapshot?.takeIf { it.matches(key) } ?: return false
        // FishScan owns visual completion. Legacy callbacks cannot navigate early.
        if (saved.v3RevealEvidence == null) return false
        val result = saved.productionResult?.takeIf { it.ready }
        if (!RecognitionResultNavigationReadiness.canNavigate(
                classifierReady = result != null,
                identityCurrent = saved.image?.let { it.imageId.isNotBlank() && it.photoSha256.isNotBlank() } == true,
                decision = saved.revealDecision,
                fishPathBound = saved.fishPathSnapshot != null,
                orbOnlyPathReady = false,
            )
        ) {
            Log.i(
                "RecognitionRevealHandoff",
                "HANDOFF_RETRY_DEFERRED attempt=$attemptId " +
                    "reason=WAITING_FOR_CLASSIFIER_IDENTITY_OR_REVEAL_DECISION decision=${saved.revealDecision} " +
                    "pathBinding=${saved.fishPathSnapshotBindingState} " +
                    "pathBound=${saved.fishPathSnapshot != null} pathPending=${saved.pendingFishPathSnapshot != null} " +
                    "pendingInputs=${saved.fishPathSnapshotBindingDiagnostic["pendingInputs"]}",
            )
            return false
        }
        val visualReady = saved.revealDecision == RecognitionRevealDecisionState.STATIC_RESULT ||
            (diagnosticDisplayMode != RecognitionProgressDisplayMode.STEP_DIAGNOSTIC &&
                diagnosticPlaybackController.resultHostMountReady(handoffNowMs))
        if (!visualReady) {
            Log.i(
                "RecognitionRevealHandoff",
                "HANDOFF_RETRY_DEFERRED attempt=$attemptId reason=WAITING_VISUAL_STAGE_READY " +
                    "stage=${diagnosticPlaybackController.currentStage} decision=${saved.revealDecision}",
            )
            return false
        }
        val readyResult = requireNotNull(result)
        val handoff = completeRecognitionAttempt(readyResult, attemptId) ?: return false
        if (!RecognitionRevealDecisionGate.isNavigable(
                handoff.revealDecision ?: RecognitionRevealDecisionState.WAITING_BOTH,
            )
        ) return false
        if (!revealSessionStore.requestResultNavigation(key, SystemClock.uptimeMillis())) {
            Log.w("RecognitionRevealHandoff", "RESULT_HANDOFF_REJECTED phase=RETRY_NAVIGATION attempt=$attemptId reason=${revealSessionStore.resultNavigationRejectionReason(key)}")
            return false
        }
        runCatching { nav.navigate("result") { popUpTo("recognizing") { inclusive = true } } }
            .onSuccess { Log.i("RecognitionRevealHandoff", "RESULT_NAVIGATION_SUCCESS attempt=$attemptId route=result") }
            .onFailure {
                revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                Log.e("RecognitionRevealHandoff", "RESULT_NAVIGATION_FAILED attempt=$attemptId", it)
                return false
            }
        return true
    }

    fun schedulePStarDeadlineRetry(attemptId: String) {
        val sessionId = recognitionSessionId ?: return
        if (!scheduledPStarDeadlineAttempts.add(attemptId)) return
        val key = RecognitionRevealKey(sessionId, attemptId)
        val initial = revealSessionStore.snapshot?.takeIf { it.matches(key) } ?: run {
            scheduledPStarDeadlineAttempts.remove(attemptId)
            return
        }
        val remainingMs = (recognitionAttemptDeadline ?: RecognitionAttemptDeadline(
            initial.attemptStartedUptimeMs, debugRecognitionAttemptTimeoutMs(context),
        )).remainingMs(SystemClock.uptimeMillis())
        scope.launch {
            try {
                if (remainingMs > 0L) delay(remainingMs)
                if (activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return@launch
                revealSessionStore.expirePendingPathBinding(key, SystemClock.uptimeMillis())
                retryReadyRecognitionHandoff(attemptId)
            } finally {
                scheduledPStarDeadlineAttempts.remove(attemptId)
            }
        }
    }

    fun deliverVisualGateStaticFallback(
        result: ProductionRecognitionResult,
        attemptId: String,
        failureCode: String,
        fishScanFinished: Boolean = false,
    ): Boolean {
        if (!result.ready || activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return false
        if (diagnosticDisplayMode == RecognitionProgressDisplayMode.STEP_DIAGNOSTIC) return false
        // PART 4.2/4.5: a still-running Mask must never be cancelled by a visual-gate fallback.
        // The recognition screen owns the MagicTouch effect; navigating away kills it and the user
        // loses the real fish contour that KF10-KF13 are supposed to draw.
        val maskState = diagnosticPlaybackController.maskTerminalState()
        if (!fishScanFinished && (maskState == RecognitionMaskTerminalState.PENDING || maskState == RecognitionMaskTerminalState.RUNNING)) {
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "VISUAL_GATE_DEFERRED_WAITING_MASK",
                mapOf(
                    "attemptId" to attemptId,
                    "failureCode" to failureCode,
                    "maskTerminalState" to maskState.name,
                ),
            )
            Log.w(
                "RecognitionRevealHandoff",
                "VISUAL_GATE_DEFERRED_WAITING_MASK attempt=$attemptId failureCode=$failureCode " +
                    "maskState=${maskState.name}",
            )
            return false
        }
        val sessionId = recognitionSessionId ?: return false
        val key = RecognitionRevealKey(sessionId, attemptId)
        val nowMs = SystemClock.uptimeMillis()
        val handoff = revealSessionStore.completeAttemptWithStaticFallback(
            key = key,
            result = result,
            failureCode = failureCode,
            inferenceAsset = revealSessionStore.snapshot?.inferenceAsset,
            handoffTimestampUptimeMs = nowMs,
        ) ?: return false
        recognitionEvidenceRecorder.recordGateDiagnostic(
            "VISUAL_GATE_DEGRADED_TO_STATIC_RESULT",
            mapOf(
                "sessionId" to sessionId,
                "attemptId" to attemptId,
                "failureCode" to failureCode,
                "stage" to diagnosticPlaybackController.currentStage.name,
                "speciesKey" to result.prediction?.top1?.speciesKey,
                "handoffEligibility" to handoff.eligibility.name,
            ),
        )
        Log.w(
            "RecognitionRevealHandoff",
            "VISUAL_GATE_DEGRADED_TO_STATIC_RESULT session=$sessionId attempt=$attemptId " +
                "stage=${diagnosticPlaybackController.currentStage} failureCode=$failureCode " +
                "species=${result.prediction?.top1?.speciesKey}",
        )
        productionResult = result
        recognitionTechnicalFailure = false
        if (!revealSessionStore.requestResultNavigation(key, SystemClock.uptimeMillis())) {
            Log.w(
                "RecognitionRevealHandoff",
                "RESULT_HANDOFF_REJECTED phase=VISUAL_FALLBACK_NAVIGATION attempt=$attemptId " +
                    "reason=${revealSessionStore.resultNavigationRejectionReason(key)}",
            )
            return false
        }
        var navigated = false
        runCatching { nav.navigate("result") { popUpTo("recognizing") { inclusive = true } } }
            .onSuccess {
                navigated = true
                Log.i("RecognitionRevealHandoff", "RESULT_NAVIGATION_SUCCESS attempt=$attemptId route=result mode=VISUAL_STATIC_FALLBACK")
            }
            .onFailure {
                revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                Log.e("RecognitionRevealHandoff", "RESULT_NAVIGATION_FAILED attempt=$attemptId mode=VISUAL_STATIC_FALLBACK", it)
            }
        return navigated
    }

    LaunchedEffect(lastVisualGateFailure, currentRoute, diagnosticDisplayMode) {
        val (failedAttemptId, failureCode) = lastVisualGateFailure ?: return@LaunchedEffect
        if (diagnosticDisplayMode == RecognitionProgressDisplayMode.STEP_DIAGNOSTIC) return@LaunchedEffect
        when (
            RecognitionVisualGateFailureRoutePolicy.resolve(
                currentRoute = currentRoute,
                activeAttemptId = activeRecognitionAttemptId,
                failedAttemptId = failedAttemptId,
            )
        ) {
            RecognitionVisualGateFailureDisposition.IGNORE -> return@LaunchedEffect
            RecognitionVisualGateFailureDisposition.RELEASE_MOUNTED_RESULT -> {
                recognitionEvidenceRecorder.recordGateDiagnostic(
                    "VISUAL_GATE_FAILED_AFTER_RESULT",
                    mapOf("attemptId" to failedAttemptId, "failureCode" to failureCode, "route" to currentRoute),
                )
                return@LaunchedEffect
            }
            RecognitionVisualGateFailureDisposition.STATIC_FALLBACK_BEFORE_RESULT -> {
                val sid = recognitionSessionId ?: return@LaunchedEffect
                val readyResult = revealSessionStore.snapshot
                    ?.takeIf { it.matches(RecognitionRevealKey(sid, failedAttemptId)) }
                    ?.productionResult
                    ?.takeIf { it.ready }
                    ?: return@LaunchedEffect
                deliverVisualGateStaticFallback(readyResult, failedAttemptId, failureCode)
            }
        }
    }

    fun deliverRecognitionAttempt(result: ProductionRecognitionResult, attemptId: String) {
        if (activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return
        if (terminalLoggedAttempts.add(attemptId)) {
            recognitionDiagnostics.event("PIPELINE_TERMINAL", "PIPELINE", if (result.ready) "PASS" else "FAIL",
                mapOf("failure_code" to result.failureCode?.name, "status" to result.status.name,
                    "bbox" to result.assessment.primary?.box.toString(), "crop_pixels" to result.cropPixels?.toList(),
                    "top1" to result.prediction?.top1?.toString()), result.failureCause)
        }
        if (result.ready) {
            val handoff = completeRecognitionAttempt(result, attemptId)
            if (handoff == null || !RecognitionRevealDecisionGate.isNavigable(
                    handoff.revealDecision ?: RecognitionRevealDecisionState.WAITING_BOTH,
                )
            ) {
                Log.w(
                    "RecognitionRevealDecision",
                    "NAVIGATION_BLOCKED session=$recognitionSessionId attempt=$attemptId " +
                        "decision=${revealSessionStore.snapshot?.revealDecision} " +
                        "pathBinding=${revealSessionStore.snapshot?.fishPathSnapshotBindingState} " +
                        "pathBound=${revealSessionStore.snapshot?.fishPathSnapshot != null} " +
                        "pendingInputs=${revealSessionStore.snapshot?.fishPathSnapshotBindingDiagnostic?.get("pendingInputs")} " +
                        "bindingReason=${revealSessionStore.snapshot?.fishPathSnapshotBindingDiagnostic?.get("reason")}",
                )
                if (revealSessionStore.snapshot?.revealDecision == RecognitionRevealDecisionState.WAITING_PSTAR_PATH) {
                    schedulePStarDeadlineRetry(attemptId)
                }
                return
            }
            val key = handoff.key
            if (!revealSessionStore.requestResultNavigation(key, SystemClock.uptimeMillis())) {
                Log.w("RecognitionRevealHandoff", "RESULT_HANDOFF_REJECTED phase=NAVIGATION attempt=$attemptId reason=${revealSessionStore.resultNavigationRejectionReason(key)}")
                return
            }
            runCatching { nav.navigate("result") { popUpTo("recognizing") { inclusive = true } } }
                .onSuccess { Log.i("RecognitionRevealHandoff", "RESULT_NAVIGATION_SUCCESS attempt=$attemptId route=result") }
                .onFailure {
                    revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                    Log.e("RecognitionRevealHandoff", "RESULT_NAVIGATION_FAILED attempt=$attemptId", it)
                }
        } else {
            subjectAttemptRunner.cancel()
            diagnosticPlaybackController.cancelSession()
            productionResult = result
            recognitionTechnicalFailure = result.failureCode != null
            recognitionEvidenceRecorder.recordGateDiagnostic(
                "FIRST_FAILURE",
                mapOf(
                    "attemptId" to attemptId,
                    "source" to "PIPELINE_TERMINAL",
                    "failureCode" to (result.failureCode?.name ?: result.status.name),
                    "stage" to diagnosticPlaybackController.currentStage.name,
                ),
            )
            sessionImage?.let { selected ->
                runCatching {
                    RecognitionResultProductionEvidenceWriter.writeAttemptFailure(
                        activityContext, recognitionSessionId.orEmpty(), attemptId,
                        selected.imageId, selected.photoSha256,
                        diagnosticPlaybackController.currentStage.name,
                        result.failureCode?.name ?: result.status.name,
                        result.status.name, subjectResult.status.name, false,
                        revealSessionStore.snapshot?.fishPathSnapshotBindingState?.name ?: "NOT_STARTED",
                    )
                }.onFailure { Log.e("RecognitionResultEvidence", "attempt failure evidence write failed", it) }
            }
            runCatching { nav.navigate("recognition_issue") { popUpTo("recognizing") { inclusive = true } } }
                .onFailure { Log.e("RecognitionRevealHandoff", "RECOGNITION_ISSUE_NAVIGATION_FAILED attempt=$attemptId", it) }
        }
    }

    fun requestDiagnosticReveal(result: ProductionRecognitionResult, attemptId: String): String? {
        if (activeRecognitionAttemptId != attemptId || currentRoute != "recognizing") return "Recognition attempt is no longer active"
        val selected = sessionImage ?: return "PhotoSession is unavailable"
        if (!result.ready) return "真实分类结果尚未就绪"
        val key = RecognitionRevealKey(recognitionSessionId.orEmpty(), attemptId)
        val decision = revealSessionStore.revealDecisionFor(key)
            ?: return "当前识别尝试身份已失效"
        if (!RecognitionRevealDecisionGate.isReady(decision)) {
            return when (decision) {
                RecognitionRevealDecisionState.WAITING_MAGIC_TOUCH -> "等待 MagicTouch 完成质量判断；Next 可继续检查诊断阶段"
                RecognitionRevealDecisionState.WAITING_CLASSIFIER -> "等待 Classifier 返回真实鱼种名称"
                RecognitionRevealDecisionState.WAITING_BOTH -> "等待 Classifier 与 MagicTouch 完成；Next 可继续检查诊断阶段"
                RecognitionRevealDecisionState.WAITING_PSTAR_PATH -> "等待真实 P* 路径绑定；路径终态不可用时将降级为 Orb-only"
                RecognitionRevealDecisionState.STATIC_RESULT -> "当前分类置信度使用静态候选或手动确认 Result"
                RecognitionRevealDecisionState.RECOGNITION_FAILED -> "Classifier 结果未达到揭晓条件"
                RecognitionRevealDecisionState.CANCELLED -> "识别尝试已取消或被新照片替换"
                RecognitionRevealDecisionState.FISH_FOCUS_READY,
                RecognitionRevealDecisionState.ORB_ONLY_READY -> null
            }
        }
        val handoff = completeRecognitionAttempt(result, attemptId)
            ?: return "RecognitionRevealHandoff is unavailable"
        val samePhoto = handoff.imageId == selected.imageId &&
            handoff.photoSourceIdentity.endsWith("|sha256=" + selected.photoSha256)
        if (!samePhoto) return "photo identity mismatch · stage 10 blocked"
        // Next owns stage progression. The stage 10 controller state and its elapsed
        // position are preserved while Result attaches to the same PhotoSession.
        if (!revealSessionStore.requestResultNavigation(key, SystemClock.uptimeMillis())) return "Result navigation is already active for this Attempt"
        if (BuildConfig.DEBUG) {
            // Keep Processing underneath Result so the shared diagnostic session can step back
            // from RR09 stage 10 without recreating recognition or its visual controller.
            runCatching { nav.navigate("result") { launchSingleTop = true } }
                .onFailure {
                    revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                    return "Result navigation failed: ${it.message ?: "unknown error"}"
                }
        } else {
            runCatching { nav.navigate("result") { popUpTo("recognizing") { inclusive = true } } }
                .onFailure {
                    revealSessionStore.markNavigationFailed(key, SystemClock.uptimeMillis())
                    return "Result navigation failed: ${it.message ?: "unknown error"}"
                }
        }
        return null
    }

    val detailDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    val catchDetailTransition = remember(flightOwner) { CatchDetailTransitionController() }
    val openingEntries = remember(nav,flightOwner) { DetailOpeningEntries<androidx.navigation.NavBackStackEntry>() }
    androidx.compose.runtime.DisposableEffect(catchDetailTransition) {
        onDispose { catchDetailTransition.releaseToHome() }
    }
    val isReduceMotion = com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion()
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    LaunchedEffect(currentRoute) {
        if (currentRoute != null && currentRoute !in setOf("auth/login", "register", "login")) {
            pendingRecognitionLoginReturn = false
            authError = null
            authDraft.clear()
            authRecordId = null
            authFromMine = false
            if (currentRoute != "home" && promptRecordId != null) consumePrompt()
        }
    }
    LaunchedEffect(currentRoute,pendingSavedAttemptId) {
        val attempt = pendingSavedAttemptId ?: return@LaunchedEffect
        if (flight == null && currentRoute != null && currentRoute != "result") {
            Log.w("YujianR4Event","PHOTO_SOURCE_UNAVAILABLE token=$attempt")
            pendingSavedAttemptId = null
            if (activeRecognitionAttemptId == attempt) clearRecognitionSession(completionReason = "SAVED")
        }
    }
    val landing = catchDetailTransition.landing
    LaunchedEffect(landing, flightOwner, currentRoute, flight, isReduceMotion) {
        if (landing == null) return@LaunchedEffect
        val destination = if (landing.key.home) currentRoute=="home" else
            backStackEntry?.arguments?.getString("catchId")==landing.key.record
        if (destination && landing.key.owner == flightOwner && flight == null && !isReduceMotion) {
            // R255-08: Lifecycle-bound wait (no fixed 500ms premature timeout).
            // Waits until the matching visible card actually draws and calls ensureStarted(),
            // or until route/owner changes, reduce-motion turns on, or a new flight supersedes it.
            while (!landing.cancelled && !landing.completed &&
                landing.elapsed < com.yujian.ai.ui.home.aquaglass.ArrivalMotion.LANDING_LOOP_DURATION_MS) {
                androidx.compose.runtime.withFrameNanos {
                    landing.tick(SystemClock.uptimeMillis())
                }
            }
        } else if (isReduceMotion) {
            landing.cancelled = true
        }
        landing.complete()
        if (catchDetailTransition.landing === landing) catchDetailTransition.landing = null
    }
    // Source readiness and navigation can finish between composition and effect launch.
    // Never let the outgoing entry consume a newly dispatched flight.
    val routeFlight = flight
    val routeEntry = backStackEntry
    val dispatched = routeFlight?.departing == true
    LaunchedEffect(routeEntry, routeFlight, flightOwner, dispatched) {
        val trip = routeFlight ?: return@LaunchedEffect
        if (flight !== trip) return@LaunchedEffect
        val key = trip.key
        if (key.owner == flightOwner && (!dispatched || nav.currentBackStackEntry !== routeEntry)) {
            return@LaunchedEffect
        }
        val destinationMatches = if (key.home) routeEntry?.destination?.route == "home"
            else routeEntry?.arguments?.getString("catchId") == key.record
        val waitStart = SystemClock.uptimeMillis()
        trip.observe("route", "owner=${key.owner == flightOwner} destination=$destinationMatches home=${key.home}")
        val entry=trip.entry
        if(entry!=null && key.owner==flightOwner && destinationMatches) {
            val ok=entry.play()
            trip.observe("realmEnd","landed=$ok ms=${SystemClock.uptimeMillis()-waitStart}")
            if(flight===trip && ok && trip.announce) {
                collectionNotice=key
                collectionNoticeIsFirst=trip.isFirstCatch
            }
        } else {
        val received = if (key.owner == flightOwner && destinationMatches) {
            trip.observe("awaitTarget", "already=${trip.targetReady.isCompleted}")
            withTimeoutOrNull(5000) { trip.targetReady.await() }
        } else null
        trip.observe("afterTarget", "got=${received != null} ms=${SystemClock.uptimeMillis() - waitStart}")
        if (flight !== trip) return@LaunchedEffect
        if (received != null) {
            val landingStart = SystemClock.uptimeMillis()
            val handedOff = withTimeoutOrNull(5000) { trip.land(isReduceMotion) } == true
            trip.observe("afterLand", "ok=$handedOff ms=${SystemClock.uptimeMillis() - landingStart}")
            if (handedOff) trip.mark(if (key.home) "HOME_FIRST_CARD_DRAWN" else "DETAIL_FIRST_PHOTO_DRAWN")
            if (handedOff && key.home && flight === trip) {
                if (trip.announce) {
                    collectionNotice = key
                    collectionNoticeIsFirst = trip.isFirstCatch
                }
                if (!isReduceMotion) catchDetailTransition.landing = Landing(key,trip.stamp,trip.changes)
            } else if (!handedOff) Log.w("YujianR4Event","PHOTO_HANDOFF_CANCELLED token="+key.token)
        } else {
            Log.w("YujianR4Event","PHOTO_TARGET_UNAVAILABLE token=${key.token} matched=$destinationMatches")
        }
        }
        if (flight === trip) {
            flight = null
            if (pendingSavedAttemptId != null && activeRecognitionAttemptId == pendingSavedAttemptId) {
                clearRecognitionSession(completionReason = "SAVED")
            }
            pendingSavedAttemptId = null
        }
    }
    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
    ) { _ ->
        Box(Modifier.fillMaxSize().background(WarmBackground)) {
            // Home is available before authentication. The same route resolves
            // Empty vs Normal from the active local/remote fish archive.
            val frozenLayer = rememberGraphicsLayer()
            val resultTransfer=com.yujian.ai.ui.recognition.v3.rememberFlowTransfer(flightOwner,recognitionSessionId)
            val resultCover=resultTransfer.cover(activeRecognitionAttemptId,currentRoute=="result")
            val activeFlight = flight?.takeIf { it.key.owner == flightOwner }
            val dawn = welcome?.entry == com.yujian.ai.ui.welcome.Entry.DAWN
            val anchor = remember(flightOwner, dawn) { com.yujian.ai.ui.welcome.Shutter() }
            val interactiveHome = !dawn && homeControlsReady(
                homeResumed, flight != null || pendingSavedAttemptId != null,
                catchDetailTransition.phase != CatchDetailTransitionPhase.HOME,
                CaptureNavigationTransition.active.value,
            )
            if (BuildConfig.DEBUG) {
                LaunchedEffect(currentRoute,homeResumed,interactiveHome,catchDetailTransition.phase) {
                    if (currentRoute == "home") Log.d("Detail051",
                        "landing resumed=$homeResumed interactive=$interactiveHome phase=${catchDetailTransition.phase}")
                }
            }
            val showSaved = interactiveHome && collectionNotice?.owner == flightOwner &&
                syncReport == null && catchesState.error == null && migrationToken == null &&
                !correctionPromptVisible && comingSoon == null && !(collectionNoticeIsFirst && session == null)
            // Keep the water plate below both destinations during a camera or save handoff.
            if (CaptureNavigationTransition.active.value || activeFlight != null) {
                com.yujian.ai.ui.screens.CaptureFrostedBackground()
            }
            val previewId = promptRecordId ?: authRecordId
            val guestPreview = com.yujian.ai.ui.auth.rememberGuestPreview(
                guestId, guestPhoto(guestRecords().firstOrNull { it.id == previewId })
            )
            val heading = activeFlight?.takeIf { it.startOnBack }?.entry?.let { entry ->
                androidx.compose.runtime.key(entry) {
                    val retained = rememberGraphicsLayer()
                    remember(entry, retained) {
                        com.yujian.ai.ui.recognition.v3.BackHeading(retained).also { entry.heading = it }
                    }
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                com.yujian.ai.ui.recognition.v3.LocalBackHeading provides heading,
                com.yujian.ai.ui.recognition.v3.LocalFlowTransfer provides resultTransfer,
                com.yujian.ai.ui.auth.LocalGuestPreview provides guestPreview,
                com.yujian.ai.ui.welcome.LocalDemoCapture provides welcome?.takeIf { interactiveHome && it.camera },
                com.yujian.ai.ui.welcome.LocalDawn provides welcome?.takeIf { dawn },
                com.yujian.ai.ui.welcome.LocalShutter provides (if (dawn) anchor.report else null),
                LocalResultLanding provides ResultLandingUi(interactiveHome, showSaved),
                LocalSaveFlight provides activeFlight, LocalLanding provides landing?.takeIf { it.key.owner==flightOwner }) {
            JournalTransitionHost(flightOwner) { journalHost ->
            com.yujian.ai.ui.designsystem.components.WaterSheetHost {
            SharedTransitionLayout(Modifier.fillMaxSize()) {
            NavHost(nav, startDestination = "home", modifier = resultCover.freezeDeparture(activeFlight, frozenLayer).then(if (dawn) Modifier.clearAndSetSemantics {} else Modifier)) {
                composable("login") {
                    LaunchedEffect(Unit) {
                        nav.navigate("auth/login") {
                            popUpTo("login") { inclusive = true }
                            launchSingleTop = true
                        }
                    }
                }
                composable("guest_mine") {
                    val localRows = guestRecords()
                    var permission by remember(flightOwner) {
                        mutableStateOf(com.yujian.ai.privacy.LocationPermissionInspector.resolve(activityContext))
                    }
                    LifecycleResumeEffect(flightOwner) {
                        permission = com.yujian.ai.privacy.LocationPermissionInspector.resolve(activityContext)
                        onPauseOrDispose { }
                    }
                    fun openGuestAuth(route: String) {
                        authFromMine = true
                        authRecordId = localRows.firstOrNull()?.id
                        nav.navigate(route) { launchSingleTop = true }
                    }
                    val heroId = localRows.firstOrNull()?.id
                    val heroDuration = portraitMs
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalAuthRecord provides heroId,
                        LocalAuthPortrait provides if (isReduceMotion) Modifier else Modifier.sharedElement(
                            rememberSharedContentState("orb:$guestId"), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                        LocalAuthPhoto provides if (isReduceMotion || heroId == null || session != null) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(Triple("auth-photo", guestId, heroId)), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                    ) {
                    GuestMineScreen(
                        localCatchCount = localRows.size,
                        latestLocalPhotoUrl = guestPhoto(localRows.firstOrNull()),
                        locationPermissionLabel = permission.settingsLabel,
                        onRegisterAndSync = { openGuestAuth("register") },
                        onLoginAndSync = { openGuestAuth("auth/login") },
                        onOpenPrivacyPolicy = { nav.navigate("data_privacy") { launchSingleTop = true } },
                        onOpenLocationInfo = { nav.navigate("data_privacy") },
                        onOpenAbout = { nav.navigate("about") },
                        onBack = { nav.popBackStack() },
                    )
                    }
                }
                composable("auth/login",
                    enterTransition = { fadeIn(tween(if (isReduceMotion) 0 else portraitMs)) },
                    exitTransition = { fadeOut(tween(if (isReduceMotion) 0 else portraitMs)) },
                ) { authEntry ->
                    val formScope = rememberCoroutineScope()
                    var authLoading by remember { mutableStateOf(false) }
                    val heroId = authRecordId
                    val heroDuration = portraitMs
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalAuthRecord provides heroId,
                        LocalAuthPortrait provides if (isReduceMotion) Modifier else Modifier.sharedElement(
                            rememberSharedContentState("orb:$guestId"), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                        LocalAuthPhoto provides if (isReduceMotion || heroId == null || session != null) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(Triple("auth-photo", guestId, heroId)), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                    ) {
                    LoginV2Screen(
                        draft = authDraft,
                        entryContext = authContext(AuthMode.LOGIN).copy(autoLoginFailedUsername = authDraft.created),
                        loading = authLoading,
                        error = authError,
                        onLogin = { username, password ->
                            if (authLoading) return@LoginV2Screen
                            val generation = sessionManager.currentGeneration()
                            authLoading = true
                            authError = null
                            formScope.launch {
                                try {
                                    val fromArchive = authRecordId != null
                                    val loggedIn = authRepository.login(username, password)
                                    if (!sessionManager.isGenerationCurrent(generation) || nav.currentBackStackEntry !== authEntry || !isActive) return@launch
                                    check(loggedIn.userId.isNotBlank() && loggedIn.accessToken.isNotBlank())
                                    sessionManager.save(loggedIn)
                                    check(sessionManager.current() == loggedIn)
                                    catchesState = CatchArchiveState(ownerKey = loggedIn.userId)
                                    receiptOwner = loggedIn.userId
                                    receipt = com.yujian.ai.ui.p1.AuthSuccessReceipt.loggedIn(System.nanoTime())
                                    authDraft.clear()
                                    session = loggedIn
                                    adoptGuestArchive(loggedIn)
                                    if (!returnToRecognitionAfterLogin()) {
                                        nav.navigate("home") {
                                            if (fromArchive) popUpTo("home")
                                            else popUpTo(authEntry.destination.route!!) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    if (!sessionManager.isGenerationCurrent(generation) || nav.currentBackStackEntry !== authEntry) return@launch
                                    authError = authErrorMessage(activityContext,error)
                                } finally {
                                    authLoading = false
                                }
                            }
                        },
                        onRegister = {
                            authError = null
                            nav.navigate("register") {
                                popUpTo("auth/login") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onForgotPassword = { comingSoon = ComingSoonKind.FORGOT_PASSWORD },
                        onBack = { authError = null; pendingRecognitionLoginReturn = false; nav.popBackStack() },
                        onFieldEdited = { if (authError != null) authError = null },
                    )
                    }
                }
                composable("register",
                    enterTransition = { fadeIn(tween(if (isReduceMotion) 0 else portraitMs)) },
                    exitTransition = { fadeOut(tween(if (isReduceMotion) 0 else portraitMs)) },
                ) { authEntry ->
                    val formScope = rememberCoroutineScope()
                    var authLoading by remember { mutableStateOf(false) }
                    val heroId = authRecordId
                    val heroDuration = portraitMs
                    androidx.compose.runtime.CompositionLocalProvider(
                        LocalAuthRecord provides heroId,
                        LocalAuthPortrait provides if (isReduceMotion) Modifier else Modifier.sharedElement(
                            rememberSharedContentState("orb:$guestId"), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                        LocalAuthPhoto provides if (isReduceMotion || heroId == null || session != null) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(Triple("auth-photo", guestId, heroId)), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                    ) {
                    RegisterV2Screen(
                        draft = authDraft,
                        entryContext = authContext(AuthMode.REGISTER),
                        loading = authLoading,
                        error = authError,
                        onRegister = { username, password, nickname ->
                            if (authLoading) return@RegisterV2Screen
                            val generation = sessionManager.currentGeneration()
                            authLoading = true
                            authError = null
                            formScope.launch {
                                var accountCreated = false
                                try {
                                    val fromArchive = authRecordId != null
                                    authRepository.register(username, password, nickname)
                                    if (!sessionManager.isGenerationCurrent(generation) || nav.currentBackStackEntry !== authEntry || !isActive) return@launch
                                    accountCreated = true
                                    authDraft.registered(username)
                                    val registered = authRepository.login(username, password)
                                    if (!sessionManager.isGenerationCurrent(generation) || nav.currentBackStackEntry !== authEntry || !isActive) return@launch
                                    check(registered.userId.isNotBlank() && registered.accessToken.isNotBlank())
                                    sessionManager.save(registered)
                                    check(sessionManager.current() == registered)
                                    catchesState = CatchArchiveState(ownerKey = registered.userId)
                                    receiptOwner = registered.userId
                                    receipt = com.yujian.ai.ui.p1.AuthSuccessReceipt.registered(System.nanoTime())
                                    authDraft.clear()
                                    session = registered
                                    adoptGuestArchive(registered)
                                    if (!returnToRecognitionAfterLogin()) {
                                        nav.navigate("home") {
                                            if (fromArchive) popUpTo("home")
                                            else popUpTo(authEntry.destination.route!!) { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    }
                                } catch (error: CancellationException) {
                                    throw error
                                } catch (error: Exception) {
                                    if (!sessionManager.isGenerationCurrent(generation) || nav.currentBackStackEntry !== authEntry) return@launch
                                    if (accountCreated) {
                                        authError = null // Login banner owns the created-account receipt.
                                        nav.navigate("auth/login") {
                                            popUpTo("register") { inclusive = true }
                                            launchSingleTop = true
                                        }
                                    } else {
                                        authError = authErrorMessage(activityContext,error)
                                    }
                                } finally {
                                    authLoading = false
                                }
                            }
                        },
                        onBackToLogin = {
                            authError = null
                            nav.navigate("auth/login") {
                                popUpTo("register") { inclusive = true }
                                launchSingleTop = true
                            }
                        },
                        onExit = { authError = null; nav.popBackStack() },
                        onFieldEdited = { if (authError != null) authError = null },
                    )
                    }
                }
                composable(
                    "home",
                    exitTransition = {
                        if (CaptureNavigationTransition.active.value) {
                            fadeOut(tween(540), targetAlpha = 1f)
                        } else if (catchDetailTransition.phase != CatchDetailTransitionPhase.HOME) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(240))
                        }
                    },
                    popEnterTransition = {
                        if (flight != null || CaptureNavigationTransition.active.value || catchDetailTransition.phase == CatchDetailTransitionPhase.RETURN) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(240))
                        }
                    },
                ) {
                    val active = session
                    // The Home state is derived only from fish records. Login,
                    // loading, and server statistics never select Empty/Normal.
                    val resolvedHomeState = resolveHomeState(catchesState.catches, catchesState.resolved)
                    val showEmpty = resolvedHomeState == HomeState.EMPTY
                    LaunchedEffect(resolvedHomeState, catchesState.error, syncReport, dawn, interactiveHome) {
                        if (dawn) return@LaunchedEffect
                        if (resolvedHomeState != null || catchesState.error != null || syncReport != null) {
                            withFrameNanos { }
                            (activityContext as? MainActivity)?.homeInteractive()
                        }
                    }
                    val localRows = guestRecords()
                    val promptTarget = promptRecordId
                    var centeredPhoto by remember(flightOwner) { mutableStateOf<String?>(null) }
                    var resumed by remember { mutableStateOf(false) }
                    LifecycleResumeEffect(flightOwner) {
                        resumed = true
                        onPauseOrDispose { resumed = false }
                    }
                    val promptReady = !dawn && promptTarget != null && currentRoute == "home" &&
                        catchesState.error == null && migrationToken == null && syncReport == null &&
                        FirstSavePromptCoordinator.evaluate(
                            FirstSavePromptRequest(
                                guestId = guestId, isLoggedIn = active != null,
                                promptState = sessionManager.firstSavePromptState(guestId),
                                destination = SaveLandingDestination.HOME,
                                isForeground = resumed,
                                homePhotoLanded = flight == null && landing == null && centeredPhoto == promptTarget,
                                hasVerifiedHomeCard = localRows.singleOrNull()?.id == promptTarget,
                                localCatchCount = localRows.size,
                                correctionPromptVisible = correctionPromptVisible,
                                otherModalVisible = comingSoon != null,
                            )
                        ) == FirstSavePromptDecision.SHOW_INLINE
                    fun openProfile() {
                        consumePrompt()
                        val route = when {
                            session != null -> "my"
                            localRows.isNotEmpty() -> "guest_mine"
                            else -> "auth/login"
                        }
                        nav.navigate(route) { launchSingleTop = true }
                    }
                    val heroId = authRecordId ?: promptTarget
                    val heroDuration = portraitMs
                    androidx.compose.runtime.CompositionLocalProvider(
                        com.yujian.ai.ui.home.aquaglass.LocalHomeStatisticsPending provides catchesState.statisticsPending,
                        LocalAuthRecord provides heroId,
                        LocalAuthPortrait provides if (isReduceMotion) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(if (active != null) Triple("avatar", active.userId, active.avatarUrl) else "orb:$guestId"), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                        LocalAuthPhoto provides if (isReduceMotion || heroId == null || session != null) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(Triple("auth-photo", guestId, heroId)), this@composable,
                            boundsTransform = { _, _ -> tween(heroDuration) }),
                    ) {
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                    val report = syncReport
                    val banner = Modifier.statusBarsPadding().padding(horizontal = 16.dp)
                    when {
                        catchesState.error != null && !catchesState.loading ->
                            RfBar(rfTitle(75), rfAction(75), { catchReload++ }, banner)
                        migrationToken != null || (!catchesState.resolved && report == null) ->
                            RfBar("正在检查鱼获", modifier = banner)
                        report != null && active != null -> {
                            RfBar(report.message, report.button, {
                                when (report.action) {
                                    SyncAction.CHECK -> adoptGuestArchive(active, readOnly = true)
                                    SyncAction.RETRY -> adoptGuestArchive(active)
                                    SyncAction.DETAILS -> syncDetails = true
                                    SyncAction.VIEW -> {
                                        syncReport = null
                                        nav.navigate("my_catches")
                                    }
                                }
                            }, banner)
                            if (syncDetails) androidx.compose.material3.AlertDialog(
                                onDismissRequest = { syncDetails = false },
                                title = { androidx.compose.material3.Text(report.message) },
                                text = { androidx.compose.material3.Text("已保留本机记录。恢复原照后，请重新检查。") },
                                confirmButton = { androidx.compose.material3.TextButton(onClick = {
                                    syncDetails = false
                                    adoptGuestArchive(active, readOnly = true)
                                }) { androidx.compose.material3.Text("重新检查") } },
                            )
                            LaunchedEffect(report) {
                                if (report.action == SyncAction.VIEW) {
                                    kotlinx.coroutines.delay(3600)
                                    if (syncReport === report) syncReport = null
                                }
                            }
                        }
                    }
                    HomeScreen(
                        onFirstPhotoDrawn = { centeredPhoto = it },
                        firstSavePromptVisible = promptReady,
                        reserveFirstSavePrompt = false,
                        onFirstSaveDisplayed = {
                            if (promptReady && promptTarget == promptRecordId) {
                                sessionManager.markFirstSavePromptShown(guestId)
                            }
                        },
                        onFirstSaveDismiss = { consumePrompt(explicit = true) },
                        // Registration, published terms and migration capability are not jointly verified.
                        onFirstSaveRegister = null,
                        nickname = active?.nickname.orEmpty(),
                        statistics = catchesState.statistics,
                        recentCatches = catchesState.catches,
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        isLoggedIn = active != null,
                        avatarUrl = active?.avatarUrl,
                        showEmptyState = showEmpty,
                        isResolving = resolvedHomeState == null,
                        onIdentify = { enterCapture() },
                        onAlbumClick = { enterCapture(openGallery = true) },
                        onLoginClick = ::openProfile,
                        onSpeciesClick = { nav.navigate("guide") },
                        onCatchesClick = { nav.navigate("my_catches") },
                        onRecordDaysClick = {
                            com.yujian.ai.ui.mycatches.MyCatchesCalendarBridge.clear()
                            nav.navigate("record_calendar")
                        },
                        onProfileClick = ::openProfile,
                        onCatchClick = { catchId -> nav.navigate("catch/" + Uri.encode(catchId)) },
                        transitionController = catchDetailTransition,
                        initialSelectedCatchId = null,
                        ownerScope = active?.userId?.let { "auth:$it" } ?: "guest:$guestId",
                        onCatchOpen = open@{ source ->
                            val origin = nav.currentBackStackEntry ?: return@open
                            if (origin.destination.route != "home" || source.ownerScope != flightOwner ||
                                catchDetailTransition.phase != CatchDetailTransitionPhase.HOME) return@open
                            catchDetailTransition.beginOpen(
                                source = source,
                                reduceMotion = isReduceMotion,
                                scope = scope,
                                onNavigate = {
                                    if (nav.currentDestination?.route == "home" &&
                                        source.ownerScope == flightOwner && catchDetailTransition.session?.recordId == source.recordId
                                    ) {
                                        nav.navigate("catch/" + Uri.encode(source.recordId)) { launchSingleTop = true }
                                    } else {
                                        catchDetailTransition.releaseToHome()
                                    }
                                },
                            )
                            catchDetailTransition.session?.let { opened ->
                                catchesState.catches.firstOrNull { it.id == opened.recordId }?.let { record ->
                                    catchDetailTransition.localPhoto =
                                        com.yujian.ai.ui.home.aquaglass.LocalPhotoTransfer.start(context,scope,opened,record)
                                }
                            }
                            detailDispatcher?.let { dispatcher ->
                                catchDetailTransition.protectOpening(
                                    dispatcher,
                                    stillOnSource = { nav.currentBackStackEntry === origin },
                                    matchingTarget = { id ->
                                        val dest = nav.currentBackStackEntry
                                        dest?.destination?.route == FishRecordDetailRoute &&
                                            dest.arguments?.getString("catchId") == id &&
                                            nav.previousBackStackEntry === origin
                                    },
                                    pop = {
                                        val target = nav.currentBackStackEntry
                                        if (target != null && nav.previousBackStackEntry === origin) {
                                            val attached = openingEntries.request(target)
                                            if (BuildConfig.DEBUG) Log.d("Detail051","earlyBack attached=$attached")
                                            if (attached) nav.popBackStack()
                                        }
                                    },
                                )
                            }
                        },
                    )
                    }
                    }
                }
                composable(
                    route = "memory_capture/{catchId}/{captureMode}",
                    arguments = listOf(
                        navArgument("catchId") { type = NavType.StringType },
                        navArgument("captureMode") { type = NavType.StringType },
                    ),
                ) { entry ->
                    val catchId = entry.arguments?.getString("catchId").orEmpty()
                    val captureMode = FishMemoryCaptureMode.fromRoute(entry.arguments?.getString("captureMode"))
                    FishMemoryCaptureScreen(
                        recordId = catchId,
                        initialMode = captureMode,
                        store = localCatchOverlays,
                        onBack = { nav.popBackStack() },
                        onCaptured = { file, mimeType ->
                            if (!mediaTargetActive(entry, catchId, flightOwner)) false else try {
                                withContext(Dispatchers.IO) { localCatchOverlays.attachCapture(catchId, file, mimeType) }
                                if (mediaTargetActive(entry, catchId, flightOwner)) {
                                    refreshLocalCatch(catchId)
                                    nav.popBackStack()
                                }
                                true
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                false
                            }
                        },
                    )
                }
                composable(
                    route = FishRecordDetailRoute,
                    arguments = listOf(
                        navArgument("catchId") { type = NavType.StringType },
                        navArgument("section") { type = NavType.StringType; defaultValue = "" },
                    ),
                    enterTransition = {
                        if (journalHost.trip?.calendar === initialState || flight != null || catchDetailTransition.phase != CatchDetailTransitionPhase.HOME) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(240))
                        }
                    },
                    popExitTransition = {
                        if (journalHost.trip?.calendar === targetState || catchDetailTransition.phase != CatchDetailTransitionPhase.HOME) {
                            ExitTransition.None
                        } else {
                            fadeOut(tween(240))
                        }
                    },
                ) { entry ->
                    val catchId = entry.arguments?.getString("catchId").orEmpty()
                    DisposableEffect(entry, openingEntries) {
                        if (openingEntries.mounted(entry) && nav.currentBackStackEntry === entry &&
                            nav.previousBackStackEntry?.destination?.route == "home") {
                            if (BuildConfig.DEBUG) Log.d("Detail051","earlyBack commit")
                            nav.popBackStack()
                        }
                        onDispose { openingEntries.disposed(entry) }
                    }
                    val initialSection = entry.arguments?.getString("section").orEmpty()
                    var editingRecord by remember(flightOwner, catchId) { mutableStateOf<RemoteCatch?>(null) }
                    var editTarget by remember(flightOwner, catchId) { mutableStateOf(CatchEditTarget.ALL) }
                    val fromHome = catchDetailTransition.homeOriginRecordId == catchId
                    val direct = remember(catchId,flightOwner) { flight?.takeIf { !it.key.home && it.key.record == catchId && it.key.owner == flightOwner } }
                    // Prepare only the directly committed card, in parallel with the
                    // detail route. No archive restore or neighbour I/O in the back gesture.
                    LaunchedEffect(direct, flightOwner) {
                        val saved = direct?.record ?: return@LaunchedEffect
                        if (direct.memoryMaster == null || direct.bitmap.isRecycled) return@LaunchedEffect
                        val preview = withContext(Dispatchers.IO) {
                            try {
                                com.yujian.ai.ui.home.aquaglass.RealmPage.load(
                                    activityContext, flightOwner, saved, null, "", direct)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                null
                            }
                        }
                        direct.memoryPreview = preview
                        direct.observe("memoryPrepared", "ready=${preview?.playable == true}")
                    }
                    DisposableEffect(direct) {
                        onDispose {
                            direct?.memoryPreview?.release()
                            direct?.memoryPreview = null
                        }
                    }
                    var detailBox by remember(catchId) { mutableStateOf<PhotoEndpoint?>(null) }
                    val journalTrip = remember(entry, journalHost) {
                        journalHost.bind(entry, nav.previousBackStackEntry, catchId)
                    }
                    val journalRecord = catchesState.catches.firstOrNull { it.id == catchId }
                    JournalDetail(journalTrip, entry, journalRecord, { nav.popBackStack() }) { journalBack, reportBox, reportDraw ->
                    // Back can arrive after navigation but before the saved photo is
                    // handed to this entry. Never pop the journal underneath that flight.
                    var pendingMemoryBack by remember(entry, flightOwner, direct) { mutableStateOf(false) }
                    val requestDetailBack: () -> Unit = requestBack@{
                        if (!SaveMotion.canReturn(nav.currentBackStackEntry === entry,
                                flight?.fromMemory == true)) return@requestBack
                        if (SaveMotion.isMemoryArrival(direct?.key, flight?.key)) {
                            pendingMemoryBack = true
                            direct?.observe("memoryBackQueued", "awaiting handoff")
                            return@requestBack
                        }
                        pendingMemoryBack = false
                        val measured = detailBox
                        if (direct != null && measured != null && !direct.bitmap.isRecycled && flight == null) {
                            val back = SavedPhotoFlight(direct.key.copy(token=UUID.randomUUID().toString(),home=true),measured,direct.bitmap,false)
                            back.fromMemory = true
                            val preview = direct.memoryPreview
                            if (preview != null && journalRecord != null && preview.playable &&
                                SaveMotion.ownsMemoryPhoto(back.key, flightOwner, journalRecord.id,
                                    journalRecord.clientRecordId, journalRecord.imageUrl, preview.attachmentRevision,
                                    com.yujian.ai.ui.recognition.v3.RealmArchive.attachmentRevision(
                                        flightOwner, journalRecord.id, journalRecord.clientRecordId).value)) {
                                back.memoryPreview = preview.lease()
                            }
                            back.observe("memoryLease", "ready=${back.memoryPreview != null}")
                            back.observe("memoryBack", "accepted")
                            flight = back
                            scope.launch {
                                // The popped NavHost can discard children of a recorded layer.
                                // Retain pixels before disposal, only for this record and trip.
                                back.memoryFrame = withTimeoutOrNull(600) {
                                    back.sourceReady.await()
                                    if (flight !== back) return@withTimeoutOrNull null
                                    try {
                                        frozenLayer.toImageBitmap()
                                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                                        throw cancel
                                    } catch (_: Exception) {
                                        null
                                    }
                                }
                                if (flight === back) {
                                    back.observe("memoryPixels", "retained=${back.memoryFrame != null}")
                                    if (nav.currentBackStackEntry === entry && flightOwner == back.key.owner) {
                                        back.departing = true
                                        if (nav.popBackStack()) return@launch
                                    }
                                    back.cancelVisual()
                                    if (flight === back) flight = null
                                }
                            }
                        } else if (catchDetailTransition.hasActiveSessionFor(catchId)) {
                            catchDetailTransition.beginReturn(
                                reduceMotion = isReduceMotion,
                                scope = scope,
                                onPopBack = { nav.popBackStack() },
                            )
                        } else {
                            journalBack()
                        }
                    }
                    LaunchedEffect(pendingMemoryBack, flight, entry, flightOwner) {
                        if (pendingMemoryBack && !SaveMotion.isMemoryArrival(direct?.key, flight?.key)) {
                            pendingMemoryBack = false
                            if (flight == null && editingRecord == null && direct?.key?.owner == flightOwner &&
                                nav.currentBackStackEntry === entry) {
                                requestDetailBack()
                            }
                        }
                    }
                    PredictiveBackHandler(enabled = editingRecord == null) { progressFlow ->
                        try {
                            progressFlow.collect { backEvent ->
                                catchDetailTransition.previewReturn(backEvent.progress)
                            }
                            requestDetailBack()
                        } catch (_: CancellationException) {
                            catchDetailTransition.cancelReturn(scope)
                        }
                    }
                    DisposableEffect(catchId, entry, catchDetailTransition) {
                        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                                catchDetailTransition.detailBackReady(catchId)
                            }
                        }
                        entry.lifecycle.addObserver(observer)
                        onDispose {
                            entry.lifecycle.removeObserver(observer)
                            catchDetailTransition.clearHomeOrigin(catchId)
                        }
                    }
                    val detailState = FishRecordDetailPresentation.resolve(
                        catchId = catchId,
                        records = catchesState.catches,
                        loading = catchesState.loading,
                        error = catchesState.error,
                    )
                    val sourceRoute = remember(entry) { nav.previousBackStackEntry?.destination?.route }
                    val archiveSource = sourceRoute?.startsWith("my_catches") == true
                    val archivePhoto: @Composable (RemoteCatch) -> Modifier = { item ->
                        if (isReduceMotion || !archiveSource) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(Triple(flightOwner, item.id, item.imageUrl)),
                            animatedVisibilityScope = this@composable,
                            boundsTransform = { _, _ -> tween(if (currentRoute == FishRecordDetailRoute) 395 else 300) },
                        )
                    }
                    CompositionLocalProvider(LocalArchivePhotoModifier provides archivePhoto) {
                    fun pickForDetail(id: String) {
                        if (mediaTarget != null || !mediaTargetActive(entry,id,flightOwner)) return
                        mediaFeedback.value = null
                        mediaTarget = entry to id
                        try {
                            memoryMediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        } catch (_: android.content.ActivityNotFoundException) {
                            mediaTarget = null
                            tell(52)
                        }
                    }
                    suspend fun unlink(record: RemoteCatch, media: com.yujian.ai.catches.CatchMemoryMedia) {
                        if (!mediaTargetActive(entry,record.id,flightOwner) ||
                            catchesState.catches.none { it.id == record.id && media in it.memoryMedia }) return
                        val removed = withContext(Dispatchers.IO) {
                            runCatching { localCatchOverlays.removeMedia(record.id,media) }.getOrDefault(false)
                        }
                        if (!mediaTargetActive(entry,record.id,flightOwner)) return
                        if (removed) {
                            refreshLocalCatch(record.id)
                            tell(51)
                        } else tell(50) { scope.launch { unlink(record,media) } }
                    }
                    FishRecordDetailScreen(
                        uiState = detailState,
                        // NavHost can compose the outgoing destination after an early pop.
                        // A covered entry may resume. A popped entry cannot own new reads.
                        ownsDetailReads = {
                            nav.currentBackStackEntry === entry || nav.previousBackStackEntry === entry
                        },
                        initialSection = initialSection,
                        imageUrlFor = { record ->
                            if (File(record.imageUrl).exists()) "file://${record.imageUrl}"
                            else catchRepository.resolveUrl(record.imageUrl)
                        },
                        bsideUrlFor = { record ->
                            // A B face composed on this device (real cutout on the reveal's locked
                            // scene) wins over the server one: it is the same fish and the same water.
                            if (RealmMaster.enabled) catchRepository.resolveUrl(record.bsideUri)
                            else FishScanBFaceComposer.localBFaceUri(activityContext, record.id)
                                ?: catchRepository.resolveUrl(record.bsideUri)
                        },
                        accessToken = session?.accessToken.orEmpty(),
                        onBack = requestDetailBack,
                        onRetry = { catchReload++ },
                        fromHome = fromHome || journalTrip != null,
                        directSave = direct,
                        onDirectBox = {
                            detailBox = it
                            reportBox(it.box)
                        },
                        onFirstPhotoDrawn = reportDraw,
                        transitionController = catchDetailTransition,
                        onRequestBack = requestDetailBack,
                        ownerScope = session?.userId?.let { "auth:$it" } ?: "guest:$guestId",
                        onOpenFishGuide = { record ->
                            if (record.speciesId.isNotBlank()) {
                                fishGuideTransition.markDirectEntry()
                                nav.navigate("species/${Uri.encode(record.speciesId)}")
                            } else {
                                tell(67)
                            }
                        },
                        onShare = { record ->
                            val shareText = buildList {
                                add("鱼获记录：${presentationSpeciesName(record.speciesName)}")
                                FishRecordDetailPresentation.measurement(record)?.let { add("尺寸：$it") }
                            }.joinToString(separator = "\n")
                            runCatching {
                                activityContext.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_SUBJECT, "分享鱼获")
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        },
                                        "分享鱼获",
                                    ),
                                )
                            }.onFailure {
                                tell(66)
                            }
                        },
                        onEditRecord = { record ->
                            editTarget = CatchEditTarget.ALL
                            editingRecord = record
                        },
                        onQuickEdit = { record, target ->
                            editTarget = target
                            editingRecord = record
                        },
                        recordEditor = if (editingRecord == null) null else ({
                            val record = requireNotNull(editingRecord)
                            rememberRecordEditor(
                                initialTarget = editTarget,
                                record = record,
                                speciesCatalog = guideSpecies,
                                resolveCoverUrl = fishKnowledgeRepository::resolveAssetUrl,
                                onDismiss = { editingRecord = null },
                                onSave = { draft ->
                                    val saved = mediaTargetActive(entry, record.id, flightOwner) &&
                                        catchesState.catches.any { it.id == record.id && it.imageUrl == record.imageUrl &&
                                            it.clientRecordId == record.clientRecordId } &&
                                        localCatchOverlays.saveEdit(record.id, draft)
                                    if (saved) {
                                        refreshLocalCatch(record.id)
                                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    }
                                    saved
                                },
                            )
                        }),
                        onAddMedia = { record -> pickForDetail(record.id) },
                        onRemoveMedia = { record, media -> unlink(record, media) },
                        mediaMessage = {
                            mediaFeedback.value?.let { event ->
                                val code = event.scene
                                androidx.compose.runtime.key(event) {
                                    if (FeedbackScenes[code].priority == 1) {
                                        RfNotice(code, { if (mediaFeedback.value === event) mediaFeedback.value = null })
                                    } else {
                                        val retry = {
                                            if (mediaFeedback.value === event) {
                                                mediaFeedback.value = null
                                                when (code) {
                                                    52 -> nav.navigate("memory_capture/${Uri.encode(catchId)}/${FishMemoryCaptureMode.PHOTO.routeValue}")
                                                    53,54 -> pickForDetail(catchId)
                                                    else -> event.retry?.invoke()
                                                }
                                            }
                                            Unit
                                        }
                                        RfBar(activityContext.rfTitle(code,event.count) + " " + rfBody(code), rfAction(code), retry)
                                    }
                                }
                            }
                        },
                        onContinuePhoto = { record ->
                            nav.navigate("memory_capture/${Uri.encode(record.id)}/${FishMemoryCaptureMode.PHOTO.routeValue}")
                        },
                        onRecordVideo = { record ->
                            nav.navigate("memory_capture/${Uri.encode(record.id)}/${FishMemoryCaptureMode.VIDEO.routeValue}")
                        },
                        onGenerateMemory = if (session != null) {
                            { record -> requestBsideGeneration(record) }
                        } else null,
                        onRefreshBsideStatus = { id -> refreshBsideStatus(id) },
                    )
                    }
                    }
                }
                composable(
                    route = "identify?openGallery={openGallery}",
                    arguments = listOf(navArgument("openGallery") {
                        type = NavType.BoolType
                        defaultValue = false
                    }),
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = {
                        if (CaptureNavigationTransition.active.value) fadeOut(tween(540), targetAlpha = 1f)
                        else ExitTransition.None
                    },
                ) { entry ->
                    val replacing = remember(entry) {
                        nav.previousBackStackEntry?.destination?.route in setOf("result", "recognition_issue", "recognizing")
                    }
                    IdentifyScreen(
                        replacement = replacing,
                        cameraBindings = cameraBindings,
                        currentEntry = backStackEntry === entry && nav.currentBackStackEntry === entry,
                        image = sessionImage,
                        autoOpenGallery = entry.arguments?.getBoolean("openGallery") == true,
                        captureResetToken = captureResetToken,
                        onBack = {
                            if (!replacing && entry.arguments?.getBoolean("openGallery") != true) CaptureNavigationTransition.reverse()
                            if (!replacing) clearRecognitionSession()
                            nav.popBackStack()
                        },
                        onImageReady = { selected -> if (nav.currentBackStackEntry === entry) handleIdentifyImageReady(selected, replacing) },
                    )
                }
                composable(
                    "recognizing",
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) { recognitionEntry ->
                    val activeSessionId = recognitionSessionId
                    val attemptId = activeRecognitionAttemptId
                    val selectedImage = sessionImage
                    if (!isRecognizingRouteReady(activeSessionId, attemptId, selectedImage != null)) {
                        LaunchedEffect(currentRoute, activeSessionId) {
                            if (currentRoute == "recognizing" &&
                                canRecoverRecognitionEntry(recognitionEntry, nav.currentBackStackEntry)
                            ) {
                                Log.w(
                                    "RecognitionProcessingScene",
                                    "RECOGNIZING_ROUTE_MISSING_ATTEMPT session=${activeSessionId.orEmpty()} " +
                                        "attempt=${attemptId.orEmpty()} image=${selectedImage?.imageId.orEmpty()} " +
                                        "action=REDIRECT_TO_CAPTURE",
                                )
                                startCapture(preserveSession = !activeSessionId.isNullOrBlank())
                            }
                        }
                    } else {
                        BackHandler {
                            if (activeRecognitionAttemptId == attemptId) {
                                startCapture(preserveSession = true)
                            } else {
                                startCapture(preserveSession = !recognitionSessionId.isNullOrBlank())
                            }
                        }
                        RecognizingScreen(
                            image = selectedImage,
                            onBack = {
                                if (activeRecognitionAttemptId == attemptId) {
                                    startCapture(preserveSession = true)
                                } else {
                                    startCapture(preserveSession = !recognitionSessionId.isNullOrBlank())
                                }
                            },
                        scientificName = { key -> com.yujian.ai.ui.recognition.reveal.resolveRecognitionScientificName(
                            key, guideSpecies.ifEmpty { localGuideItems() }) },
                        reduceMotion = isReduceMotion,
                        knownSpecies = catchesState.takeIf { archive ->
                            archive.resolved && archive.ownerKey == (session?.userId ?: "guest:$guestId") &&
                                !archive.loading && archive.statistics.totalCatches == archive.catches.distinctBy { it.id }.size &&
                                archive.statistics.speciesCount == archive.catches.mapNotNull { it.confirmedSpecies }.distinct().size
                        }?.catches?.mapNotNull { it.confirmedSpecies }?.toSet(),
                        firstCatch = catchesState.resolved && !catchesState.loading && catchesState.ownerKey == (session?.userId ?: "guest:$guestId") &&
                            catchesState.statistics.totalCatches == 0 && catchesState.catches.isEmpty(),
                        deadline = recognitionAttemptDeadline,
                        onCancelScan = {
                            if (attemptId == activeRecognitionAttemptId) {
                                subjectAttemptRunner.cancel()
                                diagnosticPlaybackController.cancelSession()
                                revealSessionStore.clearAttempt(true)
                            }
                        },
                        onRetryScan = {
                            if (attemptId == activeRecognitionAttemptId && selectedImage != null) {
                                CaptureNavigationTransition.pressedAt = null
                                handleIdentifyImageReady(selectedImage)
                            }
                        },
                        onReselect = { if (attemptId == activeRecognitionAttemptId) replaceCapture(true) },
                        recognize = { onProgress ->
                            if (attemptId == null || activeRecognitionAttemptId != attemptId) {
                                throw CancellationException("recognition attempt was superseded")
                            }
                            val selected = requireNotNull(sessionImage)
                            val result = recognitionPipeline.recognize(
                                selected.bitmap,
                                onProgress = { progress ->
                                    if (activeRecognitionAttemptId != attemptId ||
                                        sessionImage?.imageId != selected.imageId ||
                                        sessionImage?.photoSha256 != selected.photoSha256
                                    ) {
                                        throw CancellationException("recognition progress belongs to a stale PhotoSession")
                                    }
                                    onProgress(progress)
                                    recognitionDiagnostics.event("PHASE_${progress.phase.name}", progress.phase.name, "STARTED",
                                        mapOf("quality" to progress.assessment?.qualityLevel?.name,
                                            "reason" to progress.assessment?.qualityReason))
                                },
                                modelIdentity = com.yujian.ai.ai.RecognitionModelIdentity(
                                    sessionId = requireNotNull(recognitionSessionId),
                                    attemptId = attemptId,
                                    imageId = selected.imageId,
                                    photoSha256 = selected.photoSha256,
                                    photoIdentity = selected.photoIdentity,
                                    attemptDeadline = recognitionAttemptDeadline,
                                ),
                                onDiagnostic = { name, stage, status, details, error ->
                                    recognitionDiagnostics.event(name, stage, status, details, error)
                                },
                            )
                            if (activeRecognitionAttemptId != attemptId || revealSessionStore.snapshot?.recognitionAttemptId != attemptId) {
                                throw CancellationException("recognition attempt was superseded")
                            }
                            val highConfidence = result.prediction?.let {
                                resolveRecognitionResultState(it) == RecognitionUiState.RESULT_HIGH
                            } == true
                            val savedDecision = revealSessionStore.recordClassifierResult(
                                key = RecognitionRevealKey(requireNotNull(recognitionSessionId), attemptId),
                                result = result,
                                inferenceAsset = null,
                                highConfidenceResult = highConfidence,
                            )
                            recordFishPathSessionStoreBinding(
                                "CLASSIFIER_RESULT",
                                RecognitionRevealKey(requireNotNull(recognitionSessionId), attemptId),
                            )
                            if (result.ready && revealSessionStore.snapshot?.let {
                                    it.matches(RecognitionRevealKey(requireNotNull(recognitionSessionId), attemptId)) &&
                                        it.revealDecision == RecognitionRevealDecisionState.WAITING_PSTAR_PATH
                                } == true
                            ) {
                                schedulePStarDeadlineRetry(attemptId)
                            }
                            if (savedDecision != null) {
                                productionResult = result
                                prediction = result.prediction
                                Log.i(
                                    "RecognitionRevealDecision",
                                    "CLASSIFIER_SAVED session=$recognitionSessionId attempt=$attemptId " +
                                        "image=${selected.imageId} sha256=${selected.photoSha256} ready=${result.ready} " +
                                        "decision=$savedDecision",
                                )
                            }
                            // Persistence is outside the model critical path: the real
                            // Classifier completion is saved and delivered immediately.
                            scope.launch {
                                runCatching { inferenceRecorder.record(selected, result) }
                                    .onSuccess { recordedAsset ->
                                        if (activeRecognitionAttemptId == attemptId &&
                                            sessionImage?.imageId == selected.imageId &&
                                            sessionImage?.photoSha256 == selected.photoSha256
                                        ) {
                                            inferenceAsset = recordedAsset
                                            revealSessionStore.recordClassifierResult(
                                                key = RecognitionRevealKey(requireNotNull(recognitionSessionId), attemptId),
                                                result = result,
                                                inferenceAsset = recordedAsset,
                                                highConfidenceResult = highConfidence,
                                            )
                                        }
                                    }
                                    .onFailure { error ->
                                        Log.w("RecognitionRevealDecision", "INFERENCE_ASSET_WRITE_FAILED image=" + selected.imageId, error)
                                    }
                            }
                            result
                        },
                        generateSubjectWithConfidence = { selected, box, confidence ->
                            val sessionId = recognitionSessionId.orEmpty()
                            val activeAttempt = attemptId.orEmpty()
                            subjectResult = FishSubjectResult(SubjectStatus.PROCESSING)
                            Log.i(
                                "RecognitionSubjectRunner",
                                "MAGIC_TOUCH_QUEUED session=$sessionId attempt=$activeAttempt image=${selected.imageId} " +
                                    "sha256=${selected.photoSha256} detector_confidence=$confidence bbox=$box",
                            )
                            subjectAttemptRunner.request(
                                selected, box, confidence, sessionId, activeAttempt,
                                requireNotNull(recognitionAttemptDeadline),
                                acceptanceInScreen = true,
                            ) { resolved, geometry ->
                                if (resolved.status != SubjectStatus.READY &&
                                    activeRecognitionAttemptId == activeAttempt && sessionImage?.imageId == selected.imageId &&
                                    sessionImage?.photoSha256 == selected.photoSha256) {
                                    subjectResult = resolved
                                    if (resolved.status != SubjectStatus.PROCESSING) {
                                        runCatching {
                                            RecognitionResultProductionEvidenceWriter.writeAttemptFailure(
                                                activityContext, sessionId, activeAttempt,
                                                selected.imageId, selected.photoSha256,
                                                diagnosticPlaybackController.currentStage.name,
                                                resolved.errorCode ?: resolved.status.name,
                                                if (productionResult?.ready == true) "READY" else "NOT_READY",
                                                resolved.status.name, false,
                                                revealSessionStore.snapshot?.fishPathSnapshotBindingState?.name ?: "NOT_STARTED",
                                            )
                                        }.onFailure { Log.e("RecognitionResultEvidence", "subject failure evidence write failed", it) }
                                    }
                                    revealSessionStore.updateSubject(RecognitionRevealKey(sessionId, activeAttempt), resolved, geometry)
                                }
                            }.await()
                        },
                        prepareSubject = { magicTouchRuntime.initialize() },
                        onSubjectGeometry = { resolvedSubject, geometry ->
                            val sessionId = recognitionSessionId
                            if (sessionId != null && attemptId != null &&
                                activeRecognitionAttemptId == attemptId && sessionImage != null &&
                                (geometry == null || sessionImage?.imageId == geometry.imageId)
                            ) {
                                val key = RecognitionRevealKey(sessionId, attemptId)
                                val priorGeometry = revealSessionStore.snapshot?.takeIf { it.matches(key) }?.subjectGeometry
                                subjectResult = resolvedSubject
                                revealSessionStore.updateSubject(key, resolvedSubject, geometry ?: priorGeometry)
                            }
                        },
                        recognitionSessionId = recognitionSessionId,
                        recognitionAttemptId = attemptId,
                        onFinished = { result ->
                            val activeAttempt = attemptId
                            if (activeAttempt != null) {
                                val key = RecognitionRevealKey(recognitionSessionId.orEmpty(), activeAttempt)
                                val state = revealSessionStore.snapshot?.takeIf { it.matches(key) }
                                if (result.ready && state != null && state.v3RevealEvidence == null && state.photoReveal == null) {
                                    // Fish Scan has returned after awaiting its own mask job.
                                    // Preserve the real classifier result when the visual receipt is unavailable.
                                    deliverVisualGateStaticFallback(result, activeAttempt, "FISH_SCAN_RECEIPT_UNAVAILABLE", fishScanFinished = true)
                                } else {
                                    deliverRecognitionAttempt(result, activeAttempt)
                                }
                            }
                        },
                        onPhotoReveal = { receipt ->
                            receipt.key.recognitionSessionId == recognitionSessionId &&
                                receipt.key.recognitionAttemptId == attemptId &&
                                activeRecognitionAttemptId == attemptId && revealSessionStore.recordPhotoReveal(receipt)
                        },
                        onV3RevealEvidence = evidence@{ evidence ->
                            val sessionId = recognitionSessionId
                            val activeAttempt = attemptId
                            if (sessionId == null || activeAttempt == null ||
                                activeRecognitionAttemptId != activeAttempt
                            ) return@evidence false
                            val accepted = revealSessionStore.recordV3RevealEvidence(
                                RecognitionRevealKey(sessionId, activeAttempt),
                                evidence,
                            )
                            Log.i(
                                "RecognitionRevealHandoff",
                                "V3_REVEAL_EVIDENCE_RECORDED attempt=$activeAttempt accepted=$accepted " +
                                    "mask=${evidence.maskSha256.take(12)} species=${evidence.speciesName}",
                            )
                            accepted
                        },
                        onFailure = { error ->
                            if (attemptId != null && activeRecognitionAttemptId == attemptId && currentRoute == "recognizing") {
                                val failureCode = (error as? com.yujian.ai.ai.RecognitionStageFailureException)?.failureCode?.name
                                    ?: "PIPELINE_TECHNICAL_FAILURE"
                                subjectAttemptRunner.cancel()
                                diagnosticPlaybackController.cancelSession()
                                recognitionSessionId?.let { sid ->
                                    revealSessionStore.recordTechnicalFailure(
                                        RecognitionRevealKey(sid, attemptId),
                                        failureCode = failureCode,
                                        nowUptimeMs = SystemClock.uptimeMillis(),
                                    )
                                }
                                recognitionEvidenceRecorder.recordGateDiagnostic(
                                    "FIRST_FAILURE",
                                    mapOf(
                                        "attemptId" to attemptId,
                                        "source" to "PIPELINE_EXCEPTION",
                                        "failureCode" to failureCode,
                                        "errorType" to error.javaClass.simpleName,
                                        "errorMessage" to error.message,
                                    ),
                                )
                                if (terminalLoggedAttempts.add(attemptId)) {
                                    recognitionDiagnostics.event("PIPELINE_TERMINAL", "PIPELINE", "FAIL",
                                        mapOf("failure_code" to (error as? com.yujian.ai.ai.RecognitionStageFailureException)?.failureCode?.name,
                                            "failure_stage" to if (error.message?.contains("CLASSIFIER") == true) "CLASSIFIER_MODEL_LOAD" else "MODEL_PIPELINE"), error)
                                }
                                productionResult = null
                                recognitionTechnicalFailure = true
                                nav.navigate("recognition_issue") { popUpTo("recognizing") { inclusive = true } }
                            }
                        },
                        )
                    }
                }
                composable(
                    "recognition_issue",
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) { issueEntry ->
                    val current = productionResult
                    if (current == null && !recognitionTechnicalFailure) {
                        LaunchedEffect(backStackEntry) {
                            if (canRecoverRecognitionEntry(issueEntry, nav.currentBackStackEntry)) startCapture()
                        }
                    } else {
                        RecognitionIssueScreen(
                            diagnosticsEnabled = BuildConfig.DEBUG && !productionAutoPlayback,
                            image = sessionImage,
                            result = current,
                            technicalFailure = recognitionTechnicalFailure,
                            diagnostics = recognitionDiagnostics.read(activeRecognitionAttemptId),
                            onCopyDiagnostics = {
                                (activityContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                    .setPrimaryClip(ClipData.newPlainText("识别诊断", recognitionDiagnostics.read(activeRecognitionAttemptId)))
                            },
                            onExportDiagnostics = {
                                scope.launch {
                                    val exportedCanonical = if (BuildConfig.DEBUG) {
                                        runCatching {
                                            val exported = RecognitionEvidenceZipExporter.export(
                                                context = activityContext,
                                                recorder = recognitionEvidenceRecorder,
                                                stage = "RECOGNITION_ISSUE",
                                            )
                                            RecognitionEvidenceZipExporter.share(activityContext, exported)
                                        }.onFailure {
                                            Log.w("RecognitionDiagnostics", "CANONICAL_EVIDENCE_EXPORT_FALLBACK", it)
                                        }.isSuccess
                                    } else false
                                    if (!exportedCanonical) {
                                        runCatching {
                                            val file = withContext(Dispatchers.IO) {
                                                recognitionDiagnostics.export(activeRecognitionAttemptId, activityContext.cacheDir)
                                            }
                                            val uri = FileProvider.getUriForFile(activityContext, "${activityContext.packageName}.fileprovider", file)
                                            activityContext.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                                type = "application/zip"; putExtra(Intent.EXTRA_STREAM, uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }, "导出识别诊断").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                        }.onFailure { Log.e("RecognitionDiagnostics", "EXPORT_FAILED", it) }
                                    }
                                }
                            },
                            onBack = { startCapture(preserveSession = true) },
                            onChooseAnother = {
                            val same = sessionImage
                            if (recognitionTechnicalFailure && same != null && !same.bitmap.isRecycled && nav.currentBackStackEntry === issueEntry)
                                handleIdentifyImageReady(same)
                            else replaceCapture()
                        },
                            onChooseGallery = { replaceCapture(true) },
                        )
                    }
                }
                composable(
                    "result",
                    enterTransition = { EnterTransition.None },
                    exitTransition = { ExitTransition.None },
                    popEnterTransition = { EnterTransition.None },
                    popExitTransition = { ExitTransition.None },
                ) { resultEntry ->
                    val revealSnapshot = revealSessionStore.snapshot?.takeIf { snapshot ->
                        snapshot.recognitionSessionId == recognitionSessionId &&
                            snapshot.recognitionAttemptId == activeRecognitionAttemptId
                    }
                    val resultKey = if (recognitionSessionId != null && activeRecognitionAttemptId != null) {
                        RecognitionRevealKey(recognitionSessionId!!, activeRecognitionAttemptId!!)
                    } else null
                    val resultSnapshot = resultKey?.let(revealSessionStore::resultSnapshot)
                    val revealHandoff = resultSnapshot?.handoff
                    // Both a completed scan and the high-confidence recovery form measure the
                    // direct host. Arm its receipt before either route can publish that geometry.
                    val directHost = productionAutoPlayback && resultSnapshot?.prediction?.let {
                        resolveRecognitionResultState(it) == RecognitionUiState.RESULT_HIGH
                    } == true
                    LaunchedEffect(resultSnapshot?.key, gateDeadlineTracker, directHost) {
                        if (resultSnapshot != null &&
                            (directHost || resultSnapshot.revealEligibility != RecognitionRevealEligibility.STATIC_RESULT)
                        ) {
                            if (armRecognitionGate(RecognitionGateId.RESULT_HOST_GEOMETRY, blocksAutoPlayback = false)) {
                                diagnosticPlaybackController.resubmitResultHostGeometryIfReady(
                                    SystemClock.uptimeMillis(),
                                )
                            }
                        }
                    }
                    LaunchedEffect(resultSnapshot?.key) {
                        val attachedSnapshot = resultSnapshot ?: return@LaunchedEffect
                        val attached = revealSessionStore.markResultAttached(
                            attachedSnapshot.key,
                            SystemClock.uptimeMillis(),
                        )
                        val image = attachedSnapshot.image
                        val prediction = attachedSnapshot.prediction
                        val directIdentityValid = productionAutoPlayback &&
                            RecognitionDirectResultDeliveryContract.isSnapshotReady(
                                committed = attachedSnapshot.committedPayload,
                                dataReady = attachedSnapshot.resultDataReady,
                                sessionId = attachedSnapshot.key.recognitionSessionId,
                                attemptId = attachedSnapshot.key.recognitionAttemptId,
                                imageId = image.imageId,
                                photoSha256 = image.photoSha256,
                                photoIdentity = image.photoIdentity,
                                speciesKey = prediction.top1.speciesKey,
                                speciesName = prediction.top1.speciesName,
                                navigationStatus = revealSessionStore.snapshot
                                    ?.resultHandoffState?.transactionStatus
                                    ?: attachedSnapshot.handoffState.transactionStatus,
                            )
                        if (attached && directIdentityValid) {
                            recognitionEvidenceRecorder.recordGateDiagnostic(
                                "DIRECT_RESULT_NAVIGATION_ACCEPTED",
                                mapOf(
                                    "sessionId" to attachedSnapshot.key.recognitionSessionId,
                                    "attemptId" to attachedSnapshot.key.recognitionAttemptId,
                                    "imageId" to image.imageId,
                                    "photoSha256" to image.photoSha256,
                                    "snapshotId" to attachedSnapshot.committedPayload.snapshotId,
                                    "snapshotContentHash" to attachedSnapshot.committedPayload.contentHash,
                                    "resultIdentity" to prediction.top1.speciesKey,
                                    "resultTransaction" to (revealSessionStore.snapshot
                                        ?.resultHandoffState?.transactionStatus?.name ?: "UNKNOWN"),
                                    "source" to "RESULT_ROUTE_ATTACHED_AND_SNAPSHOT_VALIDATED",
                                ),
                            )
                        }
                        Log.i(
                            "RecognitionRevealHandoff",
                            "RESULT_ROUTE_ATTACHED session=${attachedSnapshot.key.recognitionSessionId} " +
                                "attempt=${attachedSnapshot.key.recognitionAttemptId} attached=$attached " +
                                "uptime_ms=${SystemClock.uptimeMillis()}",
                        )
                    }
                    if (resultSnapshot == null) {
                        LaunchedEffect(backStackEntry) {
                            if (!navigatingFromResult && canRecoverRecognitionEntry(resultEntry, nav.currentBackStackEntry)) {
                                startCapture()
                            }
                        }
                    } else {
                        val faceState = remember(resultSnapshot.key) { ResultFaceState() }
                        RecognitionResultScreen(
                            faceState = faceState,
                            directStaticResult = productionAutoPlayback,
                            externalGlyphRuntimeOwnsName = false,
                            onDirectResultFormDrawn = { receipt ->
                                val accepted = revealSessionStore.markDirectResultFormDrawn(
                                    resultSnapshot.key,
                                    receipt,
                                )
                                if (accepted) {
                                    recognitionEvidenceRecorder.recordGateDiagnostic(
                                        "DIRECT_RESULT_FORM_DRAWN_INTERACTIVE",
                                        mapOf(
                                            "sessionId" to receipt.identity.sessionId,
                                            "attemptId" to receipt.identity.attemptId,
                                            "imageId" to receipt.identity.imageId,
                                            "photoSha256" to receipt.identity.photoSha256,
                                            "snapshotId" to receipt.snapshotId,
                                            "snapshotContentHash" to receipt.snapshotContentHash,
                                            "resultIdentity" to receipt.resultIdentity,
                                            "layoutWidthPx" to receipt.layoutWidthPx,
                                            "layoutHeightPx" to receipt.layoutHeightPx,
                                            "contentDrawn" to receipt.contentDrawn,
                                            "formVisible" to receipt.formVisible,
                                            "formInteractive" to receipt.formInteractive,
                                            "drawPassSequence" to receipt.drawPassSequence,
                                            "completedAtUptimeMs" to receipt.completedAtUptimeMs,
                                            "directResultTerminal" to "COMPLETED",
                                        ),
                                    )
                                }
                                accepted
                            },
                            image = resultSnapshot.image,
                            prediction = resultSnapshot.prediction,
                            productionResult = resultSnapshot.productionResult,
                            subjectResult = resultSnapshot.subjectResult,
                            onGenerateSubject = {
                                val selected = resultSnapshot.image
                                val primary = resultSnapshot.productionResult.assessment.primary
                                val activeAttempt = activeRecognitionAttemptId
                                val activeSession = recognitionSessionId
                                if (primary != null && activeAttempt != null && activeSession != null &&
                                    resultSnapshot.subjectResult.status != SubjectStatus.READY &&
                                    resultSnapshot.subjectResult.status != SubjectStatus.PROCESSING) {
                                    scope.launch {
                                        subjectResult = FishSubjectResult(SubjectStatus.PROCESSING)
                                        subjectAttemptRunner.request(
                                            selected, primary.box, primary.confidence, activeSession, activeAttempt,
                                            requireNotNull(recognitionAttemptDeadline),
                                        ) { resolved, geometry ->
                                            if (activeRecognitionAttemptId == activeAttempt &&
                                                revealSessionStore.snapshot?.image?.imageId == selected.imageId
                                            ) {
                                                subjectResult = resolved
                                                revealSessionStore.updateSubject(RecognitionRevealKey(activeSession, activeAttempt), resolved, geometry)
                                            }
                                        }.await()
                                    }
                                }
                            },
                            onBack = { startCapture(preserveSession = true) },
                            onRetry = { replaceCapture() },
                            saving = catchSaving || navigatingFromResult,
                            saveError = catchSaveError,
                        saveUnknown = uncertainRecord != null,
                            saveRequiresLogin = catchSaveRequiresLogin,
                            onLoginRequired = {
                                pendingRecognitionLoginReturn = true
                                nav.navigate("auth/login") { launchSingleTop = true }
                            },
                            availableSpecies = guideSpecies.ifEmpty { localGuideItems() },
                            speciesCoverUrlFor = fishKnowledgeRepository::resolveAssetUrl,
                            revealHandoff = revealHandoff,
                            recognitionEvidenceRecorder = recognitionEvidenceRecorder,
                            onResultGeometryNamespace = { namespace, version ->
                                // Result Hero and Processing publish different fingerprints for the
                                // same attempt; naming the host keeps an apparent "jump" auditable.
                                recognitionEvidenceRecorder.recordGateDiagnostic(
                                    "PHOTO_GEOMETRY_HOST_PUBLISH",
                                    mapOf(
                                        "namespace" to namespace,
                                        "geometryVersion" to version,
                                        "attemptId" to activeRecognitionAttemptId,
                                        "source" to "RESULT_REVEAL_COORDINATOR",
                                    ),
                                )
                            },
                            resultSnapshot = resultSnapshot,
                            initialResultHandoffEventSequence = resultSnapshot.handoffState.lastEventSequence,
                            initialResultHandoffEventTimestampMs = resultSnapshot.handoffState.lastEventTimestampMs,
                            onResultHandoffEvent = { event ->
                                val gateForSubstage = when (event.substage) {
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.PHOTO_SETTLE -> RecognitionGateId.PHOTO_SETTLE
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> RecognitionGateId.HANDOFF_ACK
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> RecognitionGateId.RESULT_INFO_ARRIVAL
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_SCENE_STABLE -> RecognitionGateId.RESULT_SCENE_STABLE
                                    com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.NAME_STABLE ->
                                        if (event.namePresentationMode == com.yujian.ai.ui.recognition.reveal.RecognitionNamePresentationMode.NATIVE_TEXT) {
                                            RecognitionGateId.NATIVE_NAME_PRESENTATION
                                        } else RecognitionGateId.GLYPH_REVEAL_NAME_STABLE
                                }
                                armRecognitionGate(gateForSubstage)
                                val receipt = RecognitionResultHandoffConsumer.consume(
                                    key = resultSnapshot.key,
                                    event = event,
                                    store = revealSessionStore,
                                    controller = diagnosticPlaybackController,
                                )
                                if (receipt.accepted) {
                                    if (event.substage == com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage.RESULT_SCENE_HANDOFF) {
                                        armRecognitionGate(RecognitionGateId.SCENE_OWNER_TRANSFER)
                                        val payload = resultSnapshot.committedPayload
                                        val transferReceipt = RecognitionSceneOwnerTransferReceipt(
                                            receiptId = "scene-owner:${event.identity.attemptId}:${event.eventSequence}",
                                            recognitionSessionId = event.identity.sessionId,
                                            attemptId = event.identity.attemptId,
                                            photoId = event.identity.imageId,
                                            photoIdentityHash = event.identity.photoSha256.orEmpty(),
                                            snapshotId = payload.snapshotId,
                                            snapshotContentHash = payload.contentHash,
                                            handoffAckEventSequence = event.eventSequence,
                                            transferredAtUptimeMs = SystemClock.uptimeMillis(),
                                        )
                                        val controllerTransferred = diagnosticPlaybackController
                                            .transferResultSceneOwnership(transferReceipt)
                                        val storeTransferred = controllerTransferred && revealSessionStore
                                            .transferSceneOwner(resultSnapshot.key, transferReceipt)
                                        if (storeTransferred) {
                                            satisfyRecognitionGate(
                                                RecognitionGateId.SCENE_OWNER_TRANSFER,
                                                sourceEventId = transferReceipt.receiptId,
                                                stageId = event.stage.name,
                                                kfId = "KF22",
                                                contentHash = transferReceipt.snapshotContentHash,
                                                snapshotId = transferReceipt.snapshotId,
                                                snapshotContentHash = transferReceipt.snapshotContentHash,
                                                eventTimestampUptimeMs = transferReceipt.transferredAtUptimeMs,
                                            )
                                        } else {
                                            if (controllerTransferred) diagnosticPlaybackController
                                                .abortResultSceneOwnershipTransfer(transferReceipt)
                                            revealSessionStore.abortSceneOwnerTransfer(resultSnapshot.key, transferReceipt)
                                            failRecognitionGate(
                                                RecognitionGateId.SCENE_OWNER_TRANSFER,
                                                "SCENE_OWNER_TRANSFER_REJECTED",
                                            )
                                        }
                                    }
                                }
                                recognitionEvidenceRecorder.recordResultHandoff(event, receipt.accepted, receipt.rejectionReason)
                                recognitionEvidenceRecorder.recordStageTimeline(diagnosticPlaybackController.stageTimelineSnapshot())
                                receipt
                            },
                            onResultHostGeometryState = { ready, failureCode ->
                                if (!ready && failureCode != null) failRecognitionGate(RecognitionGateId.RESULT_HOST_GEOMETRY, failureCode)
                            },
                            diagnosticPlaybackController = diagnosticPlaybackController,
                            diagnosticDisplayMode = diagnosticDisplayMode,
                            onDiagnosticDisplayModeChange = { diagnosticDisplayMode = it },
                            onDiagnosticReturnToProcessing = {
                                diagnosticReturnRevision++
                                nav.popBackStack()
                            },
                            revealAlreadyPlayed = revealHandoff?.let { handoff ->
                                revealSessionStore.hasPlayed(handoff.key)
                            } ?: true,
                            onClaimReveal = { key ->
                                revealSessionStore.claimPlayback(key) || revealSessionStore.resumePlayback(key)
                            },
                            onPlaybackStart = revealSessionStore::startPlayback,
                            onPlaybackProgress = revealSessionStore::updatePlaybackProgress,
                            onPlaybackInterrupted = revealSessionStore::interruptPlayback,
                            onRevealFinished = { key ->
                                revealSessionStore.releaseAnimationGeometry(key, SystemClock.uptimeMillis())
                                RecognitionResultProductionEvidenceWriter.writeStableResult(
                                    context = activityContext,
                                    key = key,
                                    store = revealSessionStore,
                                    controller = diagnosticPlaybackController,
                                )
                            },
                            onSave = save@{ draft, feedback, destination ->
                                if (!canSubmitCatch(catchSaving,faceState.busy,navigatingFromResult)) return@save
                                val active = session
                                val selected = resultSnapshot.image
                                val saveAttemptId = resultSnapshot.key.recognitionAttemptId
                                val frameForAttempt = FishScanResultHandoff.lookup(resultSnapshot.key.recognitionSessionId,
                                    saveAttemptId, selected.imageId, selected.photoSha256, selected.photoIdentity?.photoContentVersion ?: 0L)
                                val visualSnapshot = frameForAttempt?.visualSnapshot
                                val saveOwnerScope = active?.userId?.let { "auth:$it" } ?: "guest:$guestId"
                                fun markSave(stage: String) {
                                    if (BuildConfig.DEBUG) Log.i("YujianR4Event", "SAVE_OBSERVE stage=$stage up=${SystemClock.uptimeMillis()} to=${destination.name}")
                                }
                                val sourceFile = File(selected.filePath)
                                fun sameOwner() = sessionManager.isGenerationCurrent(accountGeneration) &&
                                    session?.userId == active?.userId && session?.accessToken == active?.accessToken
                                fun stillCurrent() = sameOwner() &&
                                    activeRecognitionAttemptId == saveAttemptId && recognitionSessionId == resultSnapshot.key.recognitionSessionId &&
                                    sessionImage?.imageId == selected.imageId && sessionImage?.photoSha256 == selected.photoSha256 &&
                                    sessionImage?.photoIdentity?.photoContentVersion == selected.photoIdentity?.photoContentVersion
                                if (!stillCurrent()) return@save
                                val verification = uncertainRecord
                                if (verification != null && verification != (saveOwnerScope to draft.clientRecordId)) {
                                    catchSaveError = activityContext.rfTitle(7)
                                    catchSaveRequiresLogin = true
                                    return@save
                                }
                                catchSaving = true
                                markSave("accepted")
                                scope.launch {
                                        catchSaveError = null
                                        catchSaveRequiresLogin = false
                                        val statsBefore = catchesState.takeIf {
                                            it.resolved && !it.statisticsPending && it.error == null &&
                                                it.ownerKey == (active?.userId ?: "guest:$guestId")
                                        }?.statistics
                                        if (!stillCurrent()) return@launch
                                        val identity = ScanOwner(resultSnapshot.key.recognitionSessionId,saveAttemptId,
                                            selected.imageId,selected.photoSha256,selected.photoIdentity?.photoContentVersion ?: 0L)
                                        val master = FishScanResultHandoff.asset(identity)
                                        val preparedEntry = if (master != null && !isReduceMotion &&
                                            destination == RecognitionSaveDestination.HOME) {
                                            async(Dispatchers.Default) {
                                                try {
                                                    com.yujian.ai.ui.home.aquaglass.RealmPage.prepare(activityContext, master)
                                                } catch (_: IllegalArgumentException) {
                                                    null
                                                } catch (_: IllegalStateException) {
                                                    null
                                                }
                                            }
                                        } else null
                                        suspend fun prepareB() = withContext(Dispatchers.IO) {
                                            if (master == null) return@withContext false
                                            runCatching {
                                                require(master.spec.owner == identity)
                                                master.stage(activityContext,saveOwnerScope,draft.clientRecordId,identity,sourceFile)
                                            }.onFailure { Log.w("FishScan","R14_PREPARE_FAILED",it) }.isSuccess
                                        }
                                        markSave("stageStart")
                                        val staged = prepareB()
                                        if (!stillCurrent()) return@launch
                                        markSave("repositoryStart")
                                        val saveResult = runCatching {
                                            if (active == null) {
                                                guestCatchRepository.saveCatch(sourceFile, draft)
                                            } else {
                                                if (verification == null) catchRepository.savePhoto(active.accessToken, sourceFile, draft)
                                                else catchRepository.verifyPhoto(active.accessToken, draft)
                                                    ?: throw java.io.IOException("Unconfirmed record")
                                            }
                                        }
                                        if (!stillCurrent()) return@launch
                                        markSave(if (saveResult.isSuccess) "repositoryOK" else "repositoryError")
                                        if (saveResult.isSuccess) {
                                            uncertainRecord = null
                                            val createdRecord = saveResult.getOrThrow()
                                            val committedAt = SystemClock.uptimeMillis()
                                            var boundRealm: RealmMaster? = null
                                            // Stage is the crash recovery point. Confirm exactly one record using its client key.
                                            if (master != null) {
                                                val bound = if (!staged || !sameOwner()) null else withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        require(createdRecord.clientRecordId == draft.clientRecordId ||
                                                            createdRecord.clientRecordId == null && !master.derivedOnly)
                                                        val entry = RealmMaster.archive(activityContext).resolve(saveOwnerScope,
                                                            createdRecord.id,draft.clientRecordId,createdRecord.imageUrl)
                                                        requireNotNull(entry).also { check(it.spec == master.spec) }
                                                    }.onFailure { Log.w("FishScan","R14_BIND_PENDING",it) }.getOrNull()
                                                }
                                                if (!stillCurrent()) return@launch
                                                if (bound == null) {
                                                    Log.i("FishScan","R14_ARCHIVE_PENDING_AFTER_COMMIT")
                                                } else {
                                                    if (master.spec.owner == identity) boundRealm = master
                                                    markSave("baseBound")
                                                    if (master.derivedOnly) scope.launch {
                                                        if (sameOwner()) withContext(Dispatchers.IO) {
                                                            runCatching { master.attachDisplay(activityContext,bound) }
                                                                .onFailure { Log.w("FishScan","Optional edit skipped") }
                                                        }
                                                    }
                                                }
                                            }
                                            // A verified delivery can win the race with repository I/O.
                                            // Bind only to this commit. Never issue another save or replay entry.
                                            if (master == null && createdRecord.clientRecordId == draft.clientRecordId) {
                                                val pending = FishScanResultHandoff.pendingSave(identity)
                                                if (pending != null) scope.launch {
                                                    val late = pending.await() ?: return@launch
                                                    if (!sameOwner() || late.spec.owner != identity) return@launch
                                                    try {
                                                        val file = if (active == null)
                                                            guestCatchRepository.verifiedPhoto(createdRecord) else sourceFile
                                                        withContext(Dispatchers.IO) {
                                                            if (!sameOwner()) return@withContext
                                                            late.stage(activityContext,saveOwnerScope,draft.clientRecordId,identity,file)
                                                            if (!sameOwner()) return@withContext
                                                            val entry = RealmMaster.archive(activityContext).resolve(saveOwnerScope,
                                                                createdRecord.id,draft.clientRecordId,createdRecord.imageUrl)
                                                            check(entry != null && entry.spec == late.spec)
                                                            if (sameOwner() && late.derivedOnly) late.attachDisplay(activityContext,entry)
                                                        }
                                                    } catch (cancel: kotlinx.coroutines.CancellationException) {
                                                        throw cancel
                                                    } catch (failure:Exception) {
                                                        Log.w("FishScan","R14_LATE_BIND "+failure.javaClass.simpleName)
                                                    }
                                                }
                                            }
                                            // V3.2 R2 §08 + V2.2: freeze the B face using the exact attempt
                                            // captured on save, then atomically persist the verified fish contour
                                            // and sealed two-loop receipt. Failure keeps A; never blocks save.
                                            val bFaceReceipt = if (RealmMaster.enabled || frameForAttempt == null) null else runCatching {
                                                withContext(Dispatchers.IO) { FishScanBFaceComposer.composeAndBindForAttempt(
                                                    context = activityContext,
                                                    catchId = createdRecord.id,
                                                    attemptId = saveAttemptId,
                                                    frameOverride = frameForAttempt,
                                                ) }
                                            }.getOrNull()
                                            runCatching {
                                                withContext(Dispatchers.IO) {
                                                    CatchVisualGeometryStore.commit(
                                                        context = activityContext,
                                                        ownerScope = saveOwnerScope,
                                                        clientRecordId = createdRecord.clientRecordId ?: createdRecord.id,
                                                        recordId = createdRecord.id,
                                                        sourceFile = sourceFile,
                                                        snapshot = visualSnapshot,
                                                        bFaceReceipt = bFaceReceipt,
                                                        accepted = true,
                                                    )
                                                }
                                            }
                                            if (!stillCurrent()) return@launch
                                            // KF00 V2.0: keep the display-only subject geometry that the
                                            // recognition run already produced. No model is re-run here and
                                            // the archived photo is untouched; the home card reads this back
                                            // by clientRecordId, which survives guest -> account migration.
                                            runCatching {
                                                CatchCompositionStore(activityContext).record(
                                                    clientRecordId = createdRecord.clientRecordId
                                                        ?: createdRecord.id,
                                                    imageUrl = createdRecord.imageUrl,
                                                    hint = createdRecord.compositionHint
                                                        ?: CatchCompositionHintParser.fromDetectorResult(draft.detectorResult),
                                                )
                                            }
                                            recognitionEvidenceRecorder.recordSaveOutcome(
                                                stage = diagnosticPlaybackController.currentStage,
                                                savedRecordId = createdRecord.id,
                                            )
                                            val pickerOwner = active?.userId?.let { "account:$it" } ?: "guest:$guestId"
                                            runCatching {
                                                com.yujian.ai.ui.screens.SpeciesR2.saved(activityContext, pickerOwner, draft.speciesId)
                                            }
                                            val updatedInference = resultSnapshot.inferenceAsset
                                                ?.takeUnless { draft.speciesId == com.yujian.ai.ui.screens.SpeciesR2.MANUAL }?.let { asset ->
                                                runCatching { inferenceRecorder.attachFeedback(asset, feedback) }.getOrNull()
                                            }
                                            val effectiveRecord = localCatchOverlays.apply(createdRecord)
                                            effectiveRecord.location?.takeIf { it.isNotBlank() && it == draft.metadata?.location }?.let { savedPlace ->
                                                val owner = active?.userId?.let { "account:$it" } ?: "guest:$guestId"
                                                runCatching {
                                                    val places = com.yujian.ai.privacy.OwnerLocationPreferences(activityContext)
                                                    if (places.currentOwnerKey() == owner) {
                                                        places.commitRecentOnSave(com.yujian.ai.privacy.SavedPlaceEntry(savedPlace), owner)
                                                    }
                                                }
                                            }
                                            val updatedCatches = (listOf(effectiveRecord) + catchesState.catches)
                                                .distinctBy { it.clientRecordId?.takeIf(String::isNotBlank) ?: it.id }
                                                .sortedByDescending { com.yujian.ai.presentation.PresentationSanitizer
                                                    .resolveTimestamp(it.capturedAt,it.createdAt).date?.time ?: 0L }
                                            val statsAfter = if (active == null) {
                                                guestCatchRepository.statistics(updatedCatches)
                                            } else withTimeoutOrNull(650L) {
                                                runCatching { catchRepository.statistics(active.accessToken) }.getOrNull()
                                            }?.takeIf { it.totalCatches >= updatedCatches.size &&
                                                (statsBefore == null || it.totalCatches > statsBefore.totalCatches || verification != null)
                                            }
                                            val changes = StatChange.verified(statsBefore,statsAfter,createdRecord.confirmedSpecies != null)
                                            if (changes == null) Log.i("YujianR4Event","STATS_SNAPSHOT_UNAVAILABLE_OR_CONCURRENT")
                                            val expectedArchiveOwner = active?.userId ?: "guest:$guestId"
                                            val wasEmptyBeforeSave = catchesState.resolved &&
                                                !catchesState.loading &&
                                                catchesState.ownerKey == expectedArchiveOwner &&
                                                validHomeRecords(catchesState.catches).isEmpty() &&
                                                statsBefore?.totalCatches == 0
                                            val isFirstCatchSave = wasEmptyBeforeSave && validHomeRecords(updatedCatches).size == 1
                                            val updatedStats = statsAfter ?: catchesState.statistics
                                            if (!stillCurrent()) return@launch
                                            archiveRequest++
                                            catchesState = catchesState.copy(
                                                error = null,
                                                statisticsPending = statsAfter == null,
                                                catches = updatedCatches,
                                                statistics = updatedStats,
                                                resolved = true,
                                                ownerKey = active?.userId ?: "guest:$guestId",
                                                loading = false,
                                            )
                                            if (statsAfter == null && active != null) {
                                                val committed = catchesState
                                                scope.launch {
                                                    val refreshed = runCatching { catchRepository.statistics(active.accessToken) }.getOrNull()
                                                    if (sameOwner() && catchesState === committed && refreshed != null &&
                                                        refreshed.totalCatches >= updatedCatches.size &&
                                                        (statsBefore == null || refreshed.totalCatches > statsBefore.totalCatches || verification != null)
                                                    ) catchesState = committed.copy(statistics = refreshed, statisticsPending = false)
                                                }
                                            }
                                            CaptureNavigationTransition.fromEmptyHome.value = false
                                            haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                            // The saved record is already in the resolved archive.
                                            // An immediate reload can replace the visible Home snapshot.
                                            if (active != null) {
                                                scope.launch {
                                                    val privacy = runCatching { authRepository.getPrivacySettings(active.accessToken) }.getOrNull()
                                                    if (session?.userId != active.userId) return@launch
                                                    updatedInference?.let { updated ->
                                                        // Inference/training uploads are denied by default. The server
                                                        // consent value is read after the record is durably saved.
                                                        if (active.userId !in withdrawals && privacy?.enabled == true && feedback.correctedSpecies?.isNotBlank() == true) {
                                                            feedbackRepository.submitConsentCrop(updated)
                                                        }
                                                    }
                                                    val corrected = feedback.correctedSpecies?.isNotBlank() == true &&
                                                        !feedback.correctedSpecies.equals(feedback.predictedSpecies, ignoreCase = true)
                                                    if (active.userId !in withdrawals && session?.userId == active.userId && corrected && privacy != null && promptFrequency.canPrompt(
                                                            nowMillis = System.currentTimeMillis(),
                                                            consentEnabled = privacy.enabled,
                                                            speciesCorrected = true,
                                                            fishRecordSaved = true,
                                                        )
                                                    ) {
                                                        consentError = null
                                                        correctionPromptVisible = true
                                                    }
                                                }
                                            }
                                            promptRecordId = createdRecord.id.takeIf {
                                                active == null && isFirstCatchSave &&
                                                    destination == RecognitionSaveDestination.HOME &&
                                                    sessionManager.canShowFirstSavePrompt(guestId)
                                            }
                                            android.util.Log.i(
                                                "YujianR4Event",
                                                """R4_EVENT {"attemptId":"$saveAttemptId","sourceId":"${selected.imageId}","layoutVersion":1,"event":"SAVE_ACCEPTED","timeMs":${SystemClock.uptimeMillis()},"owner":"${destination.name}","recordId":"${createdRecord.id}"}""",
                                            )
                                            android.util.Log.i(
                                                "YujianR4Event",
                                                """R4_EVENT {"attemptId":"$saveAttemptId","sourceId":"${selected.imageId}","layoutVersion":1,"event":"HOME_DATA_READY","timeMs":${SystemClock.uptimeMillis()},"owner":"${destination.name}","recordId":"${createdRecord.id}"}""",
                                            )
                                            if (destination != RecognitionSaveDestination.HOME) faceState.show(false)
                                            if (!stillCurrent()) return@launch
                                            navigatingFromResult = true
                                            catchSaving = false
                                            val startRect = faceState.bounds
                                            val resolvedPlan = faceState.displayPlan?.takeIf {
                                                it.photoIdentity == selected.imageId &&
                                                    it.photoVersion == (selected.photoIdentity?.photoContentVersion ?: 0L)
                                            }
                                            if (resolvedPlan != null && stillCurrent() &&
                                                (createdRecord.clientRecordId == null || createdRecord.clientRecordId == draft.clientRecordId)) {
                                                withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        ResultPhotoCompositionStore.save(activityContext,saveOwnerScope,
                                                            createdRecord.id,createdRecord.clientRecordId,createdRecord.imageUrl,
                                                            identity,sourceFile,resolvedPlan)
                                                    }.onFailure { Log.w("FishScan","Composition cache not written") }
                                                }
                                                if (!stillCurrent()) return@launch
                                            }
                                            val crop = resolvedPlan?.normalizedCropRectOrNull() ?: frameForAttempt?.sharedCropRect?.let {
                                                androidx.compose.ui.geometry.Rect(it.left/selected.bitmap.width,it.top/selected.bitmap.height,
                                                    it.right/selected.bitmap.width,it.bottom/selected.bitmap.height)
                                            }
                                            val home = destination == RecognitionSaveDestination.HOME
                                            val startPose = startRect?.let {
                                                if (resolvedPlan != null) {
                                                    PhotoEndpoint.fromPlan(it, it.width * 24 / 364, resolvedPlan)
                                                } else {
                                                    PhotoEndpoint.fit(it, selected.bitmap.width.toFloat() / selected.bitmap.height, it.width * 24 / 364, crop)
                                                }
                                            }
                                            val trip = startPose?.let { pose ->
                                                SavedPhotoFlight(
                                                    SaveDestinationKey(UUID.randomUUID().toString(), saveOwnerScope, createdRecord.id, createdRecord.imageUrl, home, saveAttemptId, draft.clientRecordId),
                                                    pose,
                                                    selected.bitmap,
                                                    announce = home,
                                                    isFirstCatch = isFirstCatchSave,
                                                    master = master,
                                                    startOnBack = faceState.turn.value == 1f && master != null,
                                                    sourceDigest = identity.sha,
                                                    sourceAtDraw = {
                                                        val latest = faceState.displayPlan
                                                        faceState.bounds?.takeIf { bounds ->
                                                            bounds.isFinite && !bounds.isEmpty && latest?.planId == resolvedPlan?.planId
                                                        }?.let { bounds ->
                                                            resolvedPlan?.let { PhotoEndpoint.fromPlan(bounds, bounds.width * 24 / 364, it) }
                                                        }
                                                    },
                                                    record = createdRecord,
                                                ).also {
                                                    it.memoryMaster = boundRealm
                                                    it.mark("PHOTO_COMMIT_CONFIRMED", committedAt)
                                                    if (home) {
                                                        it.changes = changes
                                                        it.entry = com.yujian.ai.ui.home.aquaglass.RealmEntry(
                                                            createdRecord,boundRealm,faceState.saveBounds)
                                                    }
                                                }
                                            }
                                            catchDetailTransition.homeAnchor.save(saveAttemptId, createdRecord.id)
                                            pendingSavedAttemptId = saveAttemptId
                                            flight = trip
                                            if (trip != null) {
                                                trip.observe("awaitSource", "already=${trip.sourceReady.isCompleted}")
                                                val entry=trip.entry
                                                withTimeoutOrNull(600) {
                                                    val hero = if (entry?.bound != null && trip.startOnBack && !isReduceMotion) {
                                                        async {
                                                            trip.sourceReady.await()
                                                            if (entry.stopped || !stillCurrent() || flight !== trip) null
                                                            else com.yujian.ai.ui.home.aquaglass.DepartureHero.read(
                                                                activityContext as? MainActivity, flightRoot, trip.source.box)
                                                        }
                                                    } else null
                                                    if(entry!=null && !isReduceMotion && entry.bound!=null) {
                                                        entry.prepared=withContext(Dispatchers.IO) {
                                                            runCatching {
                                                                com.yujian.ai.ui.home.aquaglass.RealmPage.load(
                                                                    activityContext,saveOwnerScope,createdRecord,null,"",trip,preparedEntry?.await())
                                                            }.getOrNull()
                                                        }
                                                    }
                                                    trip.sourceReady.await()
                                                    if (entry != null && trip.startOnBack && !entry.stopped &&
                                                        entry.prepared?.playable == true && !isReduceMotion) {
                                                        val frame = hero?.await()
                                                        if (!entry.stopped && stillCurrent() && flight === trip && frame != null) {
                                                            entry.hero = frame
                                                            entry.departure = entry.bound?.departure()
                                                        }
                                                    }
                                                }
                                                if(entry!=null && (!trip.sourceReady.isCompleted || entry.prepared?.playable!=true ||
                                                        isReduceMotion || faceState.busy ||
                                                        trip.startOnBack && (entry.hero == null || entry.departure == null))) {
                                                    entry.stop()
                                                    trip.entry = null
                                                }
                                                trip.observe("afterSource", "got=${trip.sourceReady.isCompleted}")
                                                if (!stillCurrent() || flight !== trip) {
                                                    trip.cancelVisual()
                                                    if (flight === trip) flight = null
                                                    return@launch
                                                }
                                                trip.departing = true
                                            }
                                            if (destination == RecognitionSaveDestination.MEMORY) {
                                                nav.navigate(savedDetailRoute(Uri.encode(createdRecord.id))) {
                                                    popUpTo("home") { inclusive = false }
                                                    launchSingleTop = true
                                                }
                                            } else {
                                                if (trip == null && !isReduceMotion) {
                                                    catchDetailTransition.landing = Landing(
                                                        com.yujian.ai.ui.home.aquaglass.SaveDestinationKey(
                                                            token = saveAttemptId,
                                                            owner = saveOwnerScope,
                                                            record = createdRecord.id,
                                                            version = createdRecord.imageUrl,
                                                            home = true,
                                                            attempt = saveAttemptId,
                                                            client = draft.clientRecordId,
                                                        ),
                                                        stamp = null,
                                                        stats = changes,
                                                    )
                                                }
                                                nav.navigate("home") {
                                                    popUpTo("home") { inclusive = false }
                                                    launchSingleTop = true
                                                }
                                            }
                                        } else {
                                            val error = requireNotNull(saveResult.exceptionOrNull())
                                            if (staged && (error as? ApiException)?.statusCode in listOf(400,403,422)) {
                                                withContext(Dispatchers.IO) {
                                                    RealmMaster.archive(activityContext).discard(saveOwnerScope,draft.clientRecordId)
                                                }
                                            }
                                            recognitionEvidenceRecorder.recordSaveOutcome(
                                                stage = diagnosticPlaybackController.currentStage,
                                                errorType = error.javaClass.simpleName,
                                                errorMessage = error.message,
                                            )
                                            catchSaving = false
                                            if ((error as? ApiException)?.statusCode == 401) {
                                                uncertainRecord = verification
                                                catchSaveRequiresLogin = true
                                                catchSaveError = activityContext.rfTitle(7)
                                            } else {
                                                catchSaveRequiresLogin = false
                                                val status = (error as? ApiException)?.statusCode
                                                val rejected = status != null && status in 400..499 && status !in setOf(408,409,425,429)
                                                uncertainRecord = if (active != null && (verification != null || !rejected))
                                                    saveOwnerScope to draft.clientRecordId else null
                                                catchSaveError = activityContext.rfTitle(if (uncertainRecord == null) 2 else 5)
                                            }
                                        }
                                }
                            },
                        )
                    }
                }
                composable(
                    route = "guide",
                    exitTransition = {
                        if (fishGuideTransition.fromRing && fishGuideTransition.phase != FishGuideTransitionPhase.IDLE) {
                            // Retain the real outgoing layer. Only the flight clock transforms its contents.
                            fadeOut(tween(1, delayMillis = if (isReduceMotion) 0 else 555))
                        } else {
                            fadeOut(tween(220))
                        }
                    },
                    popEnterTransition = {
                        if (fishGuideTransition.fromRing && fishGuideTransition.phase != FishGuideTransitionPhase.IDLE) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(220))
                        }
                    },
                ) {
                    FishGuideHomeScreen(
                        species = guideSpecies.withSavedCatchState(catchesState.catches),
                        loading = guideLoading,
                        offlinePreview = guideOfflinePreview,
                        error = guideError,
                        resolveAssetUrl = fishKnowledgeRepository::resolveAssetUrl,
                        onBack = back@{
                            if (fishGuideTransition.locked) return@back
                            fishGuideTransition.clearSession()
                            nav.popBackStack()
                        },
                        onRetry = { guideRetry++ },
                        onSpeciesClick = { fish ->
                            fishGuideTransition.markDirectEntry()
                            nav.navigate("species/${Uri.encode(fish.id)}")
                        },
                        transitionCoordinator = fishGuideTransition,
                        onSpeciesClickWithOrigin = { fish, origin ->
                            fishGuideTransition.beginEnter(
                                flightOrigin = origin,
                                reduceMotion = isReduceMotion,
                                scope = scope,
                                onNavigate = {
                                    nav.navigate("species/${Uri.encode(fish.id)}") {
                                        launchSingleTop = true
                                    }
                                },
                            )
                        },
                    )
                }
                composable(
                    route = "species/{key}",
                    arguments = listOf(navArgument("key") { type = NavType.StringType }),
                    enterTransition = {
                        if (fishGuideTransition.fromRing && fishGuideTransition.phase != FishGuideTransitionPhase.IDLE) {
                            EnterTransition.None
                        } else {
                            fadeIn(tween(220))
                        }
                    },
                    popExitTransition = {
                        if (fishGuideTransition.fromRing && fishGuideTransition.phase != FishGuideTransitionPhase.IDLE) {
                            // Retain the real outgoing layer. Only the flight clock transforms its contents.
                            fadeOut(tween(1, delayMillis = if (isReduceMotion) 0 else 555))
                        } else {
                            fadeOut(tween(220))
                        }
                    },
                ) { entry ->
                    val key = entry.arguments?.getString("key") ?: "grass_carp"
                    val fallback = guideSpecies
                        .withSavedCatchState(catchesState.catches)
                        .firstOrNull { it.id == key }
                    var detail by remember(entry, key) { mutableStateOf<FishKnowledgeDetail?>(null) }
                    var detailLoading by remember(entry, key) { mutableStateOf(true) }
                    var detailOfflinePreview by remember(entry, key) { mutableStateOf(false) }
                    var detailError by remember(entry, key) { mutableStateOf<String?>(null) }
                    var detailRetry by remember(entry, key) { mutableIntStateOf(0) }
                    LaunchedEffect(entry, key, detailRetry) {
                        val generation = detailRetry
                        detailLoading = true
                        detailError = null
                        val result = runCatching {
                            fishKnowledgeRepository.getDetail(key).also {
                                require(it.species.id == key && it.species.status.equals("ACTIVE", true))
                            }
                        }
                        if (!isActive || generation != detailRetry) return@LaunchedEffect
                        detail = result.getOrNull()
                        detailOfflinePreview = result.exceptionOrNull()?.let {
                            it is java.net.UnknownHostException || it is java.net.ConnectException ||
                                it is java.net.SocketTimeoutException
                        } == true
                        detailError = if (result.isFailure) "鱼种详情暂不可用" else null
                        detailLoading = false
                    }
                    val requestSpeciesBack: () -> Unit = back@{
                        if (nav.currentBackStackEntry !== entry || fishGuideTransition.locked) return@back
                        if (fallback != null && fishGuideTransition.fromRing && fishGuideTransition.origin?.speciesId == key &&
                            nav.previousBackStackEntry?.destination?.route == "guide"
                        ) {
                            fishGuideTransition.beginReturn(
                                speciesId = key,
                                reduceMotion = isReduceMotion,
                                scope = scope,
                                onPopBack = { nav.popBackStack() },
                            )
                        } else {
                            fishGuideTransition.cancelAndReset()
                            nav.popBackStack()
                        }
                    }
                    androidx.activity.compose.BackHandler(enabled = true) {
                        requestSpeciesBack()
                    }
                    FishSpeciesDetailScreen(
                        detail = detail,
                        fallback = fallback,
                        savedCatches = catchesState.catches,
                        loading = detailLoading,
                        offlinePreview = detailOfflinePreview,
                        error = detailError,
                        resolveAssetUrl = fishKnowledgeRepository::resolveAssetUrl,
                        resolveCatchImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        onRetry = { detailRetry++ },
                        onBack = requestSpeciesBack,
                        onRecordCatch = { nav.navigate("identify") },
                        onOpenCatch = { catchId -> nav.navigate("catch/${Uri.encode(catchId)}") },
                        onOpenSpeciesCatches = { speciesId -> nav.navigate("my_catches?speciesId=${Uri.encode(speciesId)}") },
                        savedCatchesResolved = catchesState.resolved,
                        transitionCoordinator = fishGuideTransition,
                    )
                }
                composable("my") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("my") { inclusive = true } } }
                    } else {
                        AccountMyScreen(
                            profile = active,
                            resolveImageUrl = catchRepository::resolveUrl,
                            avatarModifier = if (isReduceMotion) Modifier else Modifier.sharedElement(
                                rememberSharedContentState(Triple("avatar", active.userId, active.avatarUrl)),
                                animatedVisibilityScope = this@composable,
                                boundsTransform = { _, _ -> tween(380) },
                            ),
                            statistics = catchesState.statistics,
                            recordDays = com.yujian.ai.ui.home.resolveHomeStatValues(catchesState.statistics, catchesState.catches).recordDays,
                            onOpenRecordCalendar = {
                                com.yujian.ai.ui.mycatches.MyCatchesCalendarBridge.clear()
                                nav.navigate("record_calendar") { launchSingleTop = true }
                            },
                            onDataPrivacy = { nav.navigate("data_privacy") { launchSingleTop = true } },
                            onEditProfile = { nav.navigate("edit_profile") },
                            onAccountSecurity = { nav.navigate("account_login") },
                            onAbout = { nav.navigate("about") },
                            onOpenFishGuide = { nav.navigate("guide") },
                            onOpenMyCatches = { nav.navigate("my_catches") },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable(
                    route = "record_calendar?scoped={scoped}",
                    exitTransition = { if (journalHost.trip?.calendar === initialState) ExitTransition.None else null },
                    popEnterTransition = { if (journalHost.trip?.calendar === targetState) EnterTransition.None else null },
                    arguments = listOf(
                        navArgument("scoped") {
                            type = NavType.BoolType
                            defaultValue = false
                        },
                    ),
                ) { entry ->
                    val active = session
                    val isScoped = entry.arguments?.getBoolean("scoped") == true
                    val scopedContext = if (isScoped) com.yujian.ai.ui.mycatches.MyCatchesCalendarBridge.current() else null
                    val ownerKey = active?.userId?.let { "auth:$it" } ?: "guest:$guestId"
                    androidx.compose.runtime.CompositionLocalProvider(LocalCalendarEntry provides entry) {
                    RecordCalendarScreen(
                        catches = catchesState.catches,
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        onCatch = { catchId -> nav.navigate("catch/${Uri.encode(catchId)}") },
                        onBack = { nav.popBackStack() },
                        scopedContext = scopedContext,
                        isScopedMissing = isScoped && scopedContext == null,
                        ownerKey = ownerKey,
                    )
                    }
                }
                composable("my_catches/day/{dayKey}", arguments = listOf(navArgument("dayKey") { type = NavType.StringType })) { entry ->
                    val dayKey = entry.arguments?.getString("dayKey").orEmpty()
                    val ids = nav.previousBackStackEntry?.savedStateHandle?.get<Array<String>>("my_catches_day_ids").orEmpty().toSet()
                    val dayCatches = catchesState.catches.filter {
                        it.id in ids && com.yujian.ai.ui.mycatches.resolveCatchTimestamp(it).dayKey == dayKey
                    }
                    val active = session
                    val archivePhoto: @Composable (RemoteCatch) -> Modifier = { item ->
                        if (isReduceMotion) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(Triple(flightOwner, item.id, item.imageUrl)),
                            animatedVisibilityScope = this@composable,
                            boundsTransform = { _, _ -> tween(if (currentRoute == FishRecordDetailRoute) 395 else 300) },
                        )
                    }
                    CompositionLocalProvider(LocalArchivePhotoModifier provides archivePhoto) {
                    MyCatchesDayDetailScreen(
                        dayKey = dayKey,
                        catches = dayCatches,
                        allCatchesForMarks = catchesState.catches,
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        onCatch = { catchId ->
                            // The outgoing list is still composed during the shared photo flight.
                            if (nav.currentBackStackEntry === entry) {
                                nav.navigate("catch/${Uri.encode(catchId)}") { launchSingleTop = true }
                            }
                        },
                        onBack = { nav.popBackStack() },
                    )
                    }
                }
                composable(
                    route = "my_catches?speciesId={speciesId}",
                    arguments = listOf(
                        navArgument("speciesId") {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) { entry ->
                    val active = session
                    val archivePhoto: @Composable (RemoteCatch) -> Modifier = { item ->
                        if (isReduceMotion) Modifier else Modifier.sharedElement(
                            rememberSharedContentState(Triple(flightOwner, item.id, item.imageUrl)),
                            animatedVisibilityScope = this@composable,
                            boundsTransform = { _, _ -> tween(if (currentRoute == FishRecordDetailRoute) 395 else 300) },
                        )
                    }
                    CompositionLocalProvider(LocalArchivePhotoModifier provides archivePhoto) {
                    MyScreen(
                        onFirstPhoto = { enterCapture() },
                        calendarOwner = flightOwner,
                        catches = catchesState.catches,
                        loading = catchesState.loading,
                        error = catchesState.error,
                        initialSpeciesFilterId = entry.arguments?.getString("speciesId"),
                        resolveImageUrl = { path ->
                            if (path != null && File(path).exists()) "file://$path" else catchRepository.resolveUrl(path)
                        },
                        accessToken = active?.accessToken.orEmpty(),
                        onBack = { nav.popBackStack() },
                        onCatch = { catchId ->
                            // The outgoing list is still composed during the shared photo flight.
                            if (nav.currentBackStackEntry === entry) {
                                nav.navigate("catch/${Uri.encode(catchId)}") { launchSingleTop = true }
                            }
                        },
                        onRetry = { catchReload++ },
                        onDayDetail = { day ->
                            val dayKey = day.key
                            nav.currentBackStackEntry?.savedStateHandle?.set("my_catches_day_ids", day.catches.map { it.id }.toTypedArray())
                            nav.navigate("my_catches/day/${Uri.encode(dayKey)}")
                        },
                        onOpenCalendar = { scope ->
                            com.yujian.ai.ui.mycatches.MyCatchesCalendarBridge.set(scope)
                            nav.navigate("record_calendar?scoped=true")
                        },
                    )
                    }
                }
                composable("edit_profile") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("edit_profile") { inclusive = true } } }
                    } else {
                        EditProfileScreen(
                            profile = active,
                            resolveImageUrl = catchRepository::resolveUrl,
                            avatarModifier = if (isReduceMotion) Modifier else Modifier.sharedElement(
                                rememberSharedContentState(Triple("avatar", active.userId, active.avatarUrl)),
                                animatedVisibilityScope = this@composable,
                                boundsTransform = { _, _ -> tween(380) },
                            ),
                            authRepository = authRepository,
                            onProfileUpdated = { updated ->
                                if (sessionManager.matches(active, accountGeneration)) session = updated
                            },
                            onAuthenticationExpired = ::logoutToHome,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("account_login") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("account_login") { inclusive = true } } }
                    } else {
                        AccountLoginScreen(
                            profile = active,
                            resolveImageUrl = catchRepository::resolveUrl,
                            onChangePassword = { nav.navigate("change_password") },
                            onDataPrivacy = { nav.navigate("data_privacy") },
                            onLogout = ::logoutToHome,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("change_password") {
                    val active = session
                    if (active == null) {
                        LaunchedEffect(Unit) { nav.navigate("auth/login") { popUpTo("change_password") { inclusive = true } } }
                    } else {
                        ChangePasswordScreen(
                            authRepository = authRepository,
                            accessToken = active.accessToken,
                            onAuthenticationExpired = ::logoutToHome,
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("data_privacy") {
                    val active = session
                    run {
                        DataPrivacyScreen(
                            authRepository = authRepository,
                            accessToken = active?.accessToken,
                            onAuthenticationExpired = ::logoutToHome,
                            onPrivacyPolicy = { nav.navigate("privacy_policy") },
                            onComingSoon = { kind ->
                                if ((kind == ComingSoonKind.EXPORT_DATA && !AccountPrivacyCapabilities.dataExportEnabled) ||
                                    (kind == ComingSoonKind.DELETE_ACCOUNT && !AccountPrivacyCapabilities.accountDeletionEnabled)
                                ) comingSoon = kind
                            },
                            onConsentPending = { pending ->
                                if (active != null && sessionManager.matches(active, accountGeneration)) {
                                    if (pending) withdrawals[active.userId] = true else withdrawals.remove(active.userId)
                                }
                            },
                            onManualWithdrawal = {
                                val updated = promptFrequency.suppressAfterManualWithdrawal()
                                promptFrequency = updated
                                promptFrequencyStore.save(updated)
                            },
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable("about") {
                    AboutYujianScreen(
                        onUserAgreement = { nav.navigate("user_agreement") },
                        onPrivacyPolicy = { nav.navigate("privacy_policy") },
                        onBack = { nav.popBackStack() },
                    )
                }
                composable("privacy_policy") {
                    LegalDocumentScreen(title = "隐私政策", isPrivacyPolicy = true, onBack = { nav.popBackStack() })
                }
                composable("user_agreement") {
                    LegalDocumentScreen(title = "用户协议", isPrivacyPolicy = false, onBack = { nav.popBackStack() })
                }
            }
            }
            }
            }
            }
            CatchSharedPhotoOverlay(controller = catchDetailTransition)
            if (activeFlight != null) SavedPhotoOverlay(activeFlight, frozenLayer)
            CaptureEntryButtonHandoff()
            if (correctionPromptVisible) {
                CorrectionConsentPromptSheet(
                    loading = consentLoading,
                    error = consentError,
                    onEnable = enable@{
                        val active = session ?: return@enable
                        if (consentLoading) return@enable
                        consentLoading = true
                        consentError = null
                        scope.launch {
                            try {
                                authRepository.setAiModelImprovementConsent(
                                    active.accessToken, enabled = true, source = "species_correction_prompt",
                                )
                                if (!sessionManager.matches(active, accountGeneration)) return@launch
                                val response = authRepository.getPrivacySettings(active.accessToken)
                                if (!sessionManager.matches(active, accountGeneration)) return@launch
                                if (response.enabled) {
                                    correctionPromptVisible = false
                                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                } else consentError = activityContext.rfTitle(126)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                if (sessionManager.matches(active, accountGeneration)) consentError = activityContext.rfTitle(125)
                            } finally {
                                consentLoading = false
                            }
                        }
                    },
                    onDismiss = dismiss@{
                        if (consentLoading) return@dismiss
                        correctionPromptVisible = false
                        consentError = null
                        val updated = promptFrequency.recordDismissal(System.currentTimeMillis())
                        promptFrequency = updated
                        promptFrequencyStore.save(updated)
                    },
                )
            }
            if (!correctionPromptVisible && session != null && session?.userId == receiptOwner &&
                currentRoute !in setOf("register", "auth/login", "login")) {
                val message = receipt
                LaunchedEffect(message?.eventId) {
                    if (message != null) {
                        kotlinx.coroutines.delay(message.durationMs)
                        if (receipt?.eventId == message.eventId) receipt = null
                    }
                }
                if (message != null && syncReport == null && migrationToken == null) {
                    androidx.compose.material3.Text(message.message, color = Color.White,
                        modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter)
                            .padding(bottom = 96.dp).background(Color(0xEE174D58), androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                            .padding(horizontal = 18.dp, vertical = 10.dp))
                }
            }
            // Keep the owner-level effect alive while removing all button semantics and input.
            val allowPanel = interactiveHome && !showSaved && promptRecordId == null
            if (BuildConfig.V101_QA) V101Panel(allowPanel)
            else if (BuildConfig.DEBUG) V131Panel(allowPanel, session?.userId ?: guestId)
            if (dawn && welcome != null) {
                val matching = catchesState.matches(session?.userId ?: "guest:$guestId", accountGeneration)
                val target = resolveHomeState(catchesState.catches,
                    matching && catchesState.resolved && !catchesState.dataPartial && migrationToken == null)
                com.yujian.ai.ui.welcome.Dawn(welcome, anchor, target,
                    currentRoute != null && currentRoute != "home" || syncReport != null ||
                        catchesState.error != null || catchesState.dataPartial || correctionPromptVisible)
            }
        }
    }
}

private fun localGuideItems(): List<FishGuideItem> = DemoData.species.map { fish ->
    FishGuideItem(
        id = fish.key,
        nameCn = fish.name,
        aliases = fish.aliases.split("、").map(String::trim).filter(String::isNotBlank),
        category = fish.category,
        summary = fish.description,
        discovered = false,
        catches = 0,
    )
}

private fun mergeGuideItems(remote: List<FishGuideItem>): List<FishGuideItem> {
    val seen = LinkedHashSet<String>()
    val result = ArrayList<FishGuideItem>(remote.size)
    var duplicateCount = 0
    for (item in remote) {
        if (item.catalogStatus != "ACTIVE") continue
        val key = item.id.trim()
        if (key.isEmpty()) continue
        if (seen.add(key)) {
            result.add(item.copy(discovered = false, catches = 0))
        } else {
            duplicateCount++
        }
    }
    if (duplicateCount > 0) {
        android.util.Log.w("YujianHome", "fish guide deduplicated $duplicateCount duplicate species entries")
    }
    return result
}

private fun List<FishGuideItem>.withSavedCatchState(catches: List<RemoteCatch>): List<FishGuideItem> {
    return map { species ->
        val savedRecords = catches.filter { record ->
            if (record.id.isBlank()) false
            else if (record.speciesId.isNotBlank()) record.speciesId.trim().equals(species.id.trim(), ignoreCase = true)
            else record.speciesName.trim().equals(species.nameCn.trim(), ignoreCase = true)
        }
        species.copy(
            discovered = savedRecords.isNotEmpty(),
            catches = savedRecords.size,
        )
    }
}

private fun authErrorMessage(context: android.content.Context, error: Throwable): String {
    com.yujian.ai.ui.screens.authStageError(error)?.let { return it }
    val status = (error as? ApiException)?.statusCode
    val code = when {
        status == 401 -> 76
        status == 409 -> 80
        status == 400 || status == 422 -> 88
        status == 408 || error.causes().any { it is java.net.SocketTimeoutException } -> 89
        status == 429 -> 87
        status == null && error.causes().any { it is java.io.IOException } -> 86
        else -> 88
    }
    val detail = FeedbackScenes[code].detail
    return context.rfTitle(code) + if (detail == 0) "" else " · " + context.getString(detail)
}

private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { current ->
    current.cause?.takeUnless { it === current }
}

// A departing destination can recompose with an empty attempt before
// currentBackStackEntryAsState catches up. Only recover the live stack entry.
internal fun <T : Any> canRecoverRecognitionEntry(rendered: T, active: T?): Boolean =
    rendered === active

internal fun isRecognizingRouteReady(
    sessionId: String?,
    attemptId: String?,
    hasImage: Boolean,
): Boolean = !sessionId.isNullOrBlank() && !attemptId.isNullOrBlank() && hasImage

/**
 * Debug-only budget override for the authoritative attempt deadline. Release builds always keep
 * [RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS]; the override exists so an emulator run without a
 * GPU can finish the 1024x1024 vision encoder before the shared deadline fires.
 */
private fun debugRecognitionAttemptTimeoutMs(context: android.content.Context): Long {
    if (!BuildConfig.DEBUG) return RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS
    val raw = runCatching {
        val file = java.io.File(context.getExternalFilesDir(null), "magictouch_tuning.properties")
        if (!file.isFile) return@runCatching null
        java.util.Properties().apply { file.inputStream().use { load(it) } }.getProperty("attempt_budget_ms")
    }.getOrNull() ?: return RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS
    val parsed = raw.trim().toLongOrNull() ?: return RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS
    return parsed.coerceIn(RecognitionAttemptDeadline.DEFAULT_TIMEOUT_MS, 300_000L)
}


internal fun savedDetailRoute(encodedId: String) = "catch/$encodedId?section=memory"

// A push followed by pop before NavHost has committed the destination can
// coalesce both updates, leaving the origin STARTED and its controls locked.
// Consume back at the first composition commit, without waiting for media,
// animations or ON_RESUME. Never transfer a request to another entry.
internal class DetailOpeningEntries<T : Any> {
    private val active = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<T, Boolean>())
    private var pending: java.lang.ref.WeakReference<T>? = null

    fun request(entry: T): Boolean {
        if (active.contains(entry)) return true
        pending = java.lang.ref.WeakReference(entry)
        return false
    }

    fun mounted(entry: T): Boolean {
        active.add(entry)
        if (pending?.get() !== entry) return false
        pending = null
        return true
    }

    fun disposed(entry: T) {
        active.remove(entry)
        if (pending?.get() === entry) pending = null
    }
}

private class MediaFeedback(val scene: Int, val count: Int?, val retry: (() -> Unit)?)
