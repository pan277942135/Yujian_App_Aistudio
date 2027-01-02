package com.yujian.ai.ui.screens
import com.yujian.ai.ui.recognition.v3.rememberPond
import com.yujian.ai.ui.recognition.v3.PondLayer

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import com.yujian.ai.ui.recognition.v3.FishScanResultHandoff
import com.yujian.ai.ui.recognition.v3.ResultEdits
import com.yujian.ai.ui.recognition.v3.ResultFaceState
import com.yujian.ai.ui.recognition.v3.ResultFields
import com.yujian.ai.ui.recognition.v3.ResultSurface
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate
import com.yujian.ai.ui.recognition.v3.WaterFace
import com.yujian.ai.ui.recognition.v3.WaterFrame
import com.yujian.ai.ui.recognition.v3.WaterSeamGeometry
import com.yujian.ai.ui.recognition.v3.WaterPage
import com.yujian.ai.ui.recognition.v3.captureDisplayTime
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.yujian.ai.recognition.result.BuildConfig
import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawWithContent
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.FishInputStatus
import com.yujian.ai.ai.recognitionRequiresDiscardConfirmation
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.ui.recognition.reveal.RecognitionGeometryTrustState
import com.yujian.ai.ui.recognition.reveal.RecognitionResultSnapshot
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffContract
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.RecognitionResultInfoRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderContract
import com.yujian.ai.ui.recognition.reveal.RecognitionBusinessResultStableReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionNativeNameRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionNamePresentationMode
import com.yujian.ai.ui.recognition.reveal.RecognitionResultDeliveryOutcome
import com.yujian.ai.ui.recognition.reveal.RecognitionFramePresentedReceipt
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_CONSUMER
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffReceipt
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import com.yujian.ai.ui.recognition.reveal.ResultStableReadiness
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceZipExporter
import com.yujian.ai.ui.recognition.diagnostics.RecognitionSessionEvidenceRecorder
import com.yujian.ai.ui.recognition.diagnostics.recognitionEvidenceWindow
import com.yujian.ai.ui.recognition.diagnostics.RecognitionAndroidFramePresentation
import com.yujian.ai.catches.CatchSaveDraft
import com.yujian.ai.catches.CatchSaveMetadataParser
import com.yujian.ai.feedback.FeedbackDraft
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.model.DemoData
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.designsystem.components.YuJianBackCenterTitleTopBar
import com.yujian.ai.ui.adaptive.rememberAdaptiveLayoutProfile
import com.yujian.ai.ui.adaptive.rememberSafeDrawingInsets
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.identify.recognitionFeedbackType
import com.yujian.ai.ui.identify.resolveRecognitionResultState
import com.yujian.ai.ui.recognition.rememberRecognitionMotionPolicy
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealClock
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealEligibility
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.waterlight.core.WaterLightGeometryVersion
import com.yujian.ai.ui.waterlight.core.RecognitionProgressDisplayMode
import com.yujian.ai.ui.waterlight.core.DIAGNOSTIC_STEP_DURATION_MS
import com.yujian.ai.ui.waterlight.core.RecognitionSceneCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionSceneFrame
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.SceneGeometryState
import com.yujian.ai.ui.waterlight.core.SceneMotionCoordinator
import com.yujian.ai.ui.waterlight.core.ScenePlaybackMode
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealGeometryResolver
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealGeometryResolution
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHandoff
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHeroSnapshot
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealMotionPolicy
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealPolicy
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealWindowRect
import com.yujian.ai.ui.recognition.reveal.resolveRecognitionScientificName
import androidx.compose.foundation.layout.Row
import androidx.lifecycle.Lifecycle
import com.yujian.ai.ui.recognition.result.PlaceProvider
import com.yujian.ai.privacy.LocationIntent
import com.yujian.ai.privacy.LocationConsent
import com.yujian.ai.ui.recognition.result.RecognitionPlace
import com.yujian.ai.privacy.LocationPermissionInspector
import com.yujian.ai.privacy.LocationAutoFillMode
import com.yujian.ai.privacy.OwnerLocationPreferences
import com.yujian.ai.ui.recognition.result.RecognitionResultGeometryResolver
import com.yujian.ai.ui.recognition.result.ResultMetric
import com.yujian.ai.ui.recognition.result.MetricProblem
import com.yujian.ai.ui.recognition.result.MetricIssue
import com.yujian.ai.ui.recognition.result.RecognitionResultInputValidation
import com.yujian.ai.ui.recognition.result.RecognitionResultVisualState
import com.yujian.ai.ui.recognition.result.FixStage
import com.yujian.ai.ui.recognition.result.PlacePoint
import com.yujian.ai.ui.recognition.result.resolveCurrentRecognitionPlace
import com.yujian.ai.ui.imagery.FishBoxCoordinateSpace
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.recognition.result.SpeciesSelectorEntryContext
import com.yujian.ai.ui.theme.MutedInk
import com.yujian.ai.ui.theme.WaterTeal
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Finite retry budget for the Result host first-frame present fence. */
private const val RESULT_FIRST_FRAME_MAX_ATTEMPTS = 3

internal fun confirmedResult(species: String) = species.isNotBlank()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecognitionResultScreen(
    image: SelectedImage?,
    prediction: RecognitionPrediction,
    productionResult: ProductionRecognitionResult? = null,
    subjectResult: FishSubjectResult = FishSubjectResult(SubjectStatus.IDLE),
    onGenerateSubject: () -> Unit = {},
    onBack: () -> Unit,
    onRetry: () -> Unit,
    saving: Boolean = false,
    saveError: String? = null,
    saveUnknown: Boolean = false,
    saveRequiresLogin: Boolean = false,
    onLoginRequired: () -> Unit = {},
    availableSpecies: List<FishGuideItem> = emptyList(),
    speciesCoverUrlFor: (String?) -> String? = { it },
    revealHandoff: RecognitionRevealHandoff? = null,
    resultSnapshot: RecognitionResultSnapshot? = null,
    initialResultHandoffEventSequence: Long = 0L,
    initialResultHandoffEventTimestampMs: Long = 0L,
    onResultHandoffEvent: (RecognitionResultHandoffEvent) -> RecognitionResultHandoffReceipt = {
        RecognitionResultHandoffReceipt(false, "HANDOFF_EVENT_CONSUMER_UNAVAILABLE")
    },
    onResultHostGeometryState: (ready: Boolean, failureCode: String?) -> Unit = { _, _ -> },
    recognitionEvidenceRecorder: RecognitionSessionEvidenceRecorder? = null,
    /** Names the host that published the Result geometry fingerprint (Processing vs Result Hero). */
    onResultGeometryNamespace: ((String, Long) -> Unit)? = null,
    /** Injects one semantic frame in tests; production reads the shared scene controller. */
    sceneFrameOverrideForTest: RecognitionSceneFrame? = null,
    revealAlreadyPlayed: Boolean = false,
    onClaimReveal: (RecognitionRevealKey) -> Boolean = { true },
    onRevealFinished: (RecognitionRevealKey) -> Unit = {},
    diagnosticPlaybackController: SceneMotionCoordinator? = null,
    diagnosticDisplayMode: RecognitionProgressDisplayMode = RecognitionProgressDisplayMode.NORMAL_PROGRESS,
    onDiagnosticDisplayModeChange: (RecognitionProgressDisplayMode) -> Unit = {},
    onDiagnosticReturnToProcessing: () -> Unit = {},
    revealMotionPolicyOverride: RecognitionRevealMotionPolicy? = null,
    revealGeometryResolutionObserver: ((RecognitionRevealGeometryResolution?) -> Unit)? = null,
    onPlaybackStart: (RecognitionRevealKey) -> Boolean = { true },
    onPlaybackProgress: (RecognitionRevealKey, RecognitionSceneStage, Float) -> Unit = { _, _, _ -> },
    onPlaybackInterrupted: (RecognitionRevealKey) -> Unit = {},
    /** DIRECT_RESULT_MODE_V1: show the real species name directly as text, skipping particle-glyph reveal. */
    directStaticResult: Boolean = false,
    faceState: ResultFaceState? = null,
    /** Hold the Result title and prevent a competing Compose path while Water World owns it. */
    externalGlyphRuntimeOwnsName: Boolean = false,
    /** Accepts only a measured draw of this Attempt's visible, interactive Result form. */
    onDirectResultFormDrawn: (com.yujian.ai.ui.recognition.reveal.RecognitionDirectResultFormDrawReceipt) -> Boolean = { false },
    onSave: (CatchSaveDraft, FeedbackDraft, RecognitionSaveDestination) -> Unit,
) {
    var rootBounds by remember { mutableStateOf<RecognitionRevealWindowRect?>(null) }
    var rootViewportRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var heroSnapshot by remember(resultSnapshot?.key,image?.imageId,image?.photoSha256,image?.photoIdentity?.photoContentVersion) { mutableStateOf<RecognitionRevealHeroSnapshot?>(null) }
    var revealTitleBounds by remember(image?.imageId) { mutableStateOf<RecognitionRevealWindowRect?>(null) }
    var resultInfoLayoutReady by remember(revealHandoff?.key) { mutableStateOf(false) }
    var resultInfoEntranceStartedAtUptimeMs by remember(revealHandoff?.key) { mutableStateOf<Long?>(null) }
    var resultInfoRenderReceipt by remember(revealHandoff?.key) {
        mutableStateOf<RecognitionResultInfoRenderReceipt?>(null)
    }
    var resultStableRenderReceipt by remember(revealHandoff?.key) {
        mutableStateOf<RecognitionResultStableRenderReceipt?>(null)
    }
    var nativeNameRenderReceipt by remember(revealHandoff?.key) {
        mutableStateOf<RecognitionNativeNameRenderReceipt?>(null)
    }
    var businessStableRenderReceipt by remember(revealHandoff?.key) {
        mutableStateOf<RecognitionBusinessResultStableReceipt?>(null)
    }
    var glyphReadinessState by remember(revealHandoff?.key) {
        mutableStateOf(resultSnapshot?.handoffState?.glyphReadiness ?: RecognitionGlyphReadiness())
    }
    val resultInfoDrawPassSequence = remember(revealHandoff?.key) { AtomicLong(0L) }
    val resultInfoProgressBucket = remember(revealHandoff?.key) { AtomicInteger(-1) }
    val resultInfoReceiptInFlight = remember(revealHandoff?.key) { AtomicBoolean(false) }
    val resultStableDrawPassSequence = remember(revealHandoff?.key) { AtomicLong(0L) }
    val resultStableReceiptInFlight = remember(revealHandoff?.key) { AtomicBoolean(false) }
    val businessStableReceiptInFlight = remember(revealHandoff?.key) { AtomicBoolean(false) }
    val businessStableDrawPassSequence = remember(revealHandoff?.key) { AtomicLong(0L) }
    var diagnosticUserPaused by remember(revealHandoff?.key) { mutableStateOf(false) }
    val resultFirstPresentedAtMs = remember(image?.imageId) { mutableStateOf<Long?>(null) }
    val revealStartAllowed = remember(image?.imageId) { mutableStateOf(false) }
    val latestImageId = rememberUpdatedState(image?.imageId)
    val latestRevealKey = rememberUpdatedState(revealHandoff?.key)
    val latestRevealFinished = rememberUpdatedState(onRevealFinished)
    var diagnosticNowMs by remember(revealHandoff?.key) { mutableLongStateOf(SystemClock.uptimeMillis()) }
    val resultFirstFrameCallbackPosted = remember(image?.imageId) { AtomicBoolean(false) }
    val resultFirstFrameRequestAttempts = remember(image?.imageId) { AtomicInteger(0) }
    val resultFirstDrawPassSequence = remember(image?.imageId) { AtomicLong(0L) }
    val resultFrameHandler = remember { Handler(Looper.getMainLooper()) }
    // Re-arm the first-frame callback after any failed attempt, with a finite retry budget.
    // DIRECT_STATIC_RESULT shows the real name regardless of this fence; this repair preserves the
    // fence contract for future AI-Orb-Demo integration without ever hiding plain Result content.
    fun releaseFirstFrameRequest(reason: String) {
        if (resultFirstPresentedAtMs.value != null) return
        val attempts = resultFirstFrameRequestAttempts.incrementAndGet()
        if (attempts > RESULT_FIRST_FRAME_MAX_ATTEMPTS) {
            recognitionEvidenceRecorder?.recordGateDiagnostic(
                "FRAME_PRESENTATION_DEGRADED",
                mapOf(
                    "renderer" to "RESULT_HOST",
                    "reason" to reason,
                    "attempts" to attempts,
                    "snapshotId" to (resultSnapshot?.committedPayload?.snapshotId ?: ""),
                    "frameSequence" to resultFirstDrawPassSequence.get(),
                ),
            )
            return
        }
        resultFirstFrameCallbackPosted.set(false)
    }
    DisposableEffect(resultFrameHandler) {
        onDispose { resultFrameHandler.removeCallbacksAndMessages(null) }
    }
    val systemMotionPolicy = rememberRecognitionMotionPolicy()
    val revealMotionPolicy = revealMotionPolicyOverride ?: RecognitionRevealMotionPolicy(
        reduceMotion = systemMotionPolicy.reduceMotion,
        lowPerformance = systemMotionPolicy.lowPerformance,
    )
    val uiState = remember(prediction) { resolveRecognitionResultState(prediction) }
    val visualState = when (uiState) {
        RecognitionUiState.RESULT_HIGH -> RecognitionResultVisualState.HIGH
        RecognitionUiState.RESULT_MEDIUM -> RecognitionResultVisualState.MEDIUM
        RecognitionUiState.RESULT_LOW -> RecognitionResultVisualState.LOW
        RecognitionUiState.ERROR_NO_FISH -> RecognitionResultVisualState.NO_FISH
        RecognitionUiState.ERROR_IMAGE_QUALITY -> RecognitionResultVisualState.IMAGE_QUALITY
        RecognitionUiState.TECHNICAL_FAILURE -> RecognitionResultVisualState.TECHNICAL
    }
    val configuration = LocalConfiguration.current
    val safeInsets = rememberSafeDrawingInsets()
    val adaptiveProfile = rememberAdaptiveLayoutProfile(
        configuration.screenWidthDp.dp,
        configuration.screenHeightDp.dp,
    )
    val geometry = RecognitionResultGeometryResolver.resolve(adaptiveProfile, visualState)
    val resultPageScrollable = RecognitionResultGeometryResolver.usesScrollableResultPage(
        geometry.compactHeightPolicy, adaptiveProfile.accessibilityFontScale,
    )
    val compactResultActions = geometry.heroWidthDp <= 340
    val candidateFontScale = LocalDensity.current.fontScale
    val candidates = remember(prediction) { validChoices(prediction.candidates) { it.speciesKey } }
    val speciesImages = remember(availableSpecies, speciesCoverUrlFor) {
        availableSpecies.associate { it.id to speciesCoverUrlFor(it.coverImage) }
    }
    val attempt = resultSnapshot?.key
    val face = faceState ?: remember(attempt) { ResultFaceState() }
    // R25.3-04: Result is always the real photo A-side. Never resume a previous B state.
    LaunchedEffect(attempt, face) {
        if (face.turn.value != 0f) face.turn.snapTo(0f)
    }
    val owned = remember(attempt, image?.imageId, image?.photoSha256, image?.photoIdentity?.photoContentVersion,
        FishScanResultHandoff.publicationEpoch) {
        if (image != null && attempt != null) FishScanResultHandoff.claim(attempt.recognitionSessionId,
            attempt.recognitionAttemptId, image.imageId, image.photoSha256, image.photoIdentity?.photoContentVersion ?: 0L)?.also {
                com.yujian.ai.ui.recognition.v3.V131.mark(attempt.recognitionAttemptId,"claim")
                Log.i("FishScan", "V91_CLAIM attempt=${attempt.recognitionAttemptId} uptime=${SystemClock.uptimeMillis()}")
            } ?: FishScanResultHandoff.lookup(attempt.recognitionSessionId,attempt.recognitionAttemptId,
                image.imageId,image.photoSha256,image.photoIdentity?.photoContentVersion ?: 0L) else null
    }
    LaunchedEffect(attempt, owned) {
        if (owned != null) Log.i("FishScan", "V3_RESULT_HANDOFF_CLAIMED sourceEnd=${owned.handedOffAtMs} " +
            "master=${owned.master != null} scene=${owned.sceneId}")
    }
    val draftKey = listOf(attempt?.recognitionSessionId, attempt?.recognitionAttemptId, image?.imageId,
        image?.photoIdentity?.photoContentVersion, image?.photoSha256).joinToString("|")
    var selectedKey by rememberSaveable(draftKey, prediction, uiState) {
        mutableStateOf(if (uiState == RecognitionUiState.RESULT_HIGH) prediction.top1.speciesKey else "")
    }
    var selectedName by rememberSaveable(draftKey, prediction, uiState) {
        mutableStateOf(if (uiState == RecognitionUiState.RESULT_HIGH) prediction.top1.speciesName else "")
    }
    val selectedScientificName = if (selectedKey == SpeciesR2.MANUAL) null else resolveRecognitionScientificName(selectedKey, availableSpecies)
    var selectorVisible by rememberSaveable(draftKey, prediction, uiState) { mutableStateOf(false) }
    val selectorEntryContext = when {
        uiState == RecognitionUiState.RESULT_MEDIUM && selectedKey.isBlank() -> SpeciesSelectorEntryContext.MEDIUM_OTHER
        uiState == RecognitionUiState.RESULT_LOW && selectedKey.isBlank() -> SpeciesSelectorEntryContext.LOW_MANUAL
        else -> SpeciesSelectorEntryContext.EDIT_CONFIRMED
    }
    // Restore only a visible location editor after a font/configuration change.
    // Permission intents, SDK instances and in-flight operations remain ephemeral.
    var resumeLocation by rememberSaveable(draftKey, prediction) { mutableStateOf(false) }
    var editField by remember(draftKey, prediction) {
        mutableStateOf(if (resumeLocation) ResultEditableField.LOCATION else null)
    }
    androidx.compose.runtime.SideEffect { resumeLocation = editField == ResultEditableField.LOCATION }
    var lengthText by rememberSaveable(draftKey, prediction) { mutableStateOf("") }
    var weightText by rememberSaveable(draftKey, prediction) { mutableStateOf("") }
    var locationText by rememberSaveable(draftKey, prediction) { mutableStateOf("") }
    var storyText by rememberSaveable(draftKey, prediction) { mutableStateOf("") }
    val requestsToSave = remember(draftKey, prediction) { SaveQueue() }
    val requestedSaveDestination by requestsToSave.state
    val saveRequested by remember(requestsToSave) {
        androidx.compose.runtime.derivedStateOf { requestsToSave.state.value != null }
    }
    var metadataValidationError by remember(draftKey,prediction) { mutableStateOf<String?>(null) }
    var metricIssue by remember(draftKey, prediction) { mutableStateOf<MetricIssue?>(null) }
    var metricRequest by remember(draftKey, prediction) { mutableStateOf(0) }
    fun editMetric(field: ResultMetric, raw: String) {
        if (field == ResultMetric.LENGTH) lengthText = raw else weightText = raw
        if (metricIssue?.field == field) metricIssue = RecognitionResultInputValidation.issue(field, raw)
    }
    val clientRecordId = rememberSaveable(draftKey,resultSnapshot?.committedPayload?.snapshotId ?: prediction) {
        resultSnapshot?.committedPayload?.snapshotId ?: java.util.UUID.randomUUID().toString()
    }
    var lastSaveDestination by rememberSaveable(draftKey, prediction) { mutableStateOf<RecognitionSaveDestination?>(null) }
    var selectionSource by rememberSaveable(draftKey) { mutableStateOf("prediction") }
    var automaticValue by rememberSaveable(draftKey) { mutableStateOf(false) }
    var discardConfirmationVisible by remember(draftKey,prediction) { mutableStateOf(false) }
    var pendingExitAction by remember(draftKey,prediction) { mutableStateOf<PendingExitAction?>(null) }
    var retryPoint by remember(draftKey) { mutableStateOf<PlacePoint?>(null) }
    var retryAction by remember(draftKey) { mutableStateOf<LocationIntent?>(null) }
    var permissionTicket by remember(draftKey) { mutableLongStateOf(-1) }
    var resolvingLocation by remember(draftKey, prediction) { mutableStateOf(false) }
    var lightNotice by remember(draftKey) { mutableStateOf<Int?>(null) }
    var locationError by remember(draftKey, prediction) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val addressLookup = com.yujian.ai.ui.recognition.result.LocalAddressLookup.current
    val resultView = LocalView.current
    val scope = rememberCoroutineScope()
    var evidenceExportStatus by remember(revealHandoff?.key) { mutableStateOf("READY") }
    var evidenceExportError by remember(revealHandoff?.key) { mutableStateOf<String?>(null) }
    val preferences = remember(context) { OwnerLocationPreferences(context) }
    val placeOwner = remember(draftKey) { preferences.currentOwnerKey() }
    val realmOwner = if (image != null && attempt != null) com.yujian.ai.ui.recognition.v3.ScanOwner(
        attempt.recognitionSessionId, attempt.recognitionAttemptId, image.imageId, image.photoSha256,
        image.photoIdentity?.photoContentVersion ?: 0L) else null
    val resultMaster = remember(realmOwner, owned, FishScanResultHandoff.publicationEpoch) {
        realmOwner?.let(FishScanResultHandoff::asset)
    }
    val turnReady = realmOwner != null && resultRealmReady(
        com.yujian.ai.ui.recognition.v3.RealmMaster.enhancementEnabled,
        owned?.realm != null || resultMaster?.derivedOnly == true, resultMaster?.spec?.owner,realmOwner)
    val pond = rememberPond(resultMaster?.takeIf { turnReady },placeOwner to draftKey,revealMotionPolicy.reduceMotion,com.yujian.ai.ui.recognition.v3.SwimPage.RESULT,selectedKey)
    fun togglePond() {
        if (!turnReady) return
        pond.toggle(pond.returning || face.toggleTarget(),!face.busy && face.turn.value==1f) { back ->
            scope.launch(start=kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                if(revealMotionPolicy.reduceMotion) face.turn.snapTo(if(back) 1f else 0f)
                else face.show(back)
            }
        }
    }
    var attemptedAuto by rememberSaveable(draftKey, placeOwner) { mutableStateOf(false) }
    var pendingLocation by remember(draftKey, placeOwner) { mutableStateOf<LocationIntent?>(null) }
    var pendingPlaces by remember(draftKey, placeOwner) { mutableStateOf<PlaceProvider?>(null) }
    var permissionReturned by remember(draftKey, placeOwner) { mutableStateOf(false) }
    var retainedPlace by remember(draftKey, placeOwner) { mutableStateOf<RecognitionPlace?>(null) }
    var previewFix by remember(draftKey, placeOwner) { mutableStateOf<RecognitionPlace?>(null) }
    var firstUse by remember(draftKey, placeOwner) { mutableStateOf<String?>(null) }
    var revision by remember(draftKey, placeOwner) { mutableLongStateOf(0) }
    val requests = remember(draftKey, placeOwner) { com.yujian.ai.privacy.DraftLocationRequests(placeOwner, draftKey) }
    val activeDraftKey by rememberUpdatedState(draftKey)
    var locationJob by remember(draftKey, placeOwner) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle) { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val busySaving by rememberUpdatedState(saving || saveRequested)
    val sameLocationDraft = {
        foreground && !busySaving && activeDraftKey == draftKey && preferences.currentOwnerKey() == placeOwner
    }

    fun cancelLocation() {
        ++revision
        requests.cancel()
        locationJob?.cancel()
        locationJob = null
        pendingLocation = null
        pendingPlaces = null
        permissionReturned = false
        retryPoint = null
        retryAction = null
        permissionTicket = -1
        resolvingLocation = false
        locationError = null
        previewFix = null
        firstUse = null
    }
    fun closeLocation() {
        cancelLocation()
        editField = null
    }
    fun openLocation() {
        if (!sameLocationDraft()) return
        attemptedAuto = true
        cancelLocation()
        editField = ResultEditableField.LOCATION
    }
    DisposableEffect(lifecycle, draftKey, placeOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> foreground = true
                Lifecycle.Event.ON_PAUSE -> {
                    foreground = false
                    // The runtime dialog pauses the activity. Preserve its intent, never a pending fix.
                    if (pendingLocation == null) cancelLocation()
                }
                Lifecycle.Event.ON_STOP -> cancelLocation()
                else -> Unit
            }
        }
        val unsubscribe = preferences.observeMode(placeOwner) { mode ->
            if (mode != LocationAutoFillMode.ENABLED && resolvingLocation && editField == null) cancelLocation()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            unsubscribe()
            requests.cancel()
            locationJob?.cancel()
        }
    }
    fun resolveCurrentLocation(action: LocationIntent, places: PlaceProvider? = null, retry: PlacePoint? = null) {
        val automatic = action == LocationIntent.AUTO
        if (resolvingLocation || !sameLocationDraft() || action == LocationIntent.SETTINGS) return
        if (!automatic && editField != ResultEditableField.LOCATION) return
        val permission = LocationPermissionInspector.resolve(context)
        val ticket = requests.begin(automatic, preferences.getAutoFillMode(placeOwner), permission)
        if (ticket == null) {
            if (!automatic) locationError = if (permission.hasAnyGrant) "系统定位已关闭，可搜索或手动填写。" else "未授权，可搜索或手动填写，也可在系统设置中开启位置权限。"
            return
        }
        resolvingLocation = true
        locationError = null
        val start = revision
        locationJob = scope.launch {
            val traceLocation = BuildConfig.DEBUG && android.util.Log.isLoggable("Location07", android.util.Log.DEBUG)
            if (traceLocation) android.util.Log.d("Location07", "begin action=$action revision=$start")
            val outcome = resolveCurrentRecognitionPlace(context, addressLookup, places, retry)
            val place = outcome.place
            if (android.util.Log.isLoggable("Location07", android.util.Log.DEBUG))
                android.util.Log.d("Location07", outcome.stage.name)
            if (!isActive || !requests.current(ticket) || revision != start) return@launch
            resolvingLocation = false
            if (!sameLocationDraft() || (!automatic && editField != ResultEditableField.LOCATION)) return@launch
            val latest = LocationPermissionInspector.resolve(context)
            val mode = preferences.getAutoFillMode(placeOwner)
            if (!requests.accept(ticket, preferences.currentOwnerKey(), activeDraftKey, mode, latest, locationText)) return@launch
            if (place == null || !com.yujian.ai.privacy.DeltaPlace.valid(place.name)) {
                if (!automatic) {
                    retryPoint = outcome.point?.takeIf { place == null }
                    retryAction = action
                    locationError = when {
                        place != null -> "地点名称超过 40 个字符，请手动填写。"
                        outcome.point != null -> "已定位，暂未获得地点名称"
                        outcome.stage == FixStage.NO_PROVIDER -> "没有可用的定位来源，请搜索或手动填写。"
                        outcome.stage == FixStage.SERVICE_OFF -> "系统定位已关闭，请开启或手动填写。"
                        outcome.stage == FixStage.NO_PERMISSION -> "未授权，仍可手动填写。"
                        else -> "定位超时，请重试或手动填写。"
                    }
                }
                return@launch
            }
            retryPoint = null
            val clean = place.copy(name = com.yujian.ai.privacy.DeltaPlace.clean(place.name))
            if (traceLocation) android.util.Log.d("Location07", "apply action=$action revision=$start")
            if (action == LocationIntent.RECENTER) {
                previewFix = clean
                return@launch
            }
            automaticValue = automatic
            locationText = clean.name
            retainedPlace = clean
            if (automatic) lightNotice = 32 else editField = null
            if (LocationConsent.canAsk(action, mode, latest)) {
                withFrameNanos { }
                kotlinx.coroutines.delay(400)
                if (sameLocationDraft() && start == revision && locationText == clean.name && editField == null &&
                    !selectorVisible && !discardConfirmationVisible && !face.busy &&
                    LocationConsent.canAsk(action, preferences.getAutoFillMode(placeOwner), LocationPermissionInspector.resolve(context))) {
                    // Consume at presentation so dismissal or backgrounding cannot accidentally enable future fixes.
                    preferences.setAutoFillMode(LocationAutoFillMode.DISABLED, placeOwner)
                    firstUse = clean.name
                }
            }
        }
    }
    val locationPermissionLauncher = androidx.compose.runtime.key(draftKey, placeOwner) {
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (pendingLocation != null && permissionTicket == revision) permissionReturned = true
        }
    }
    LaunchedEffect(permissionReturned, foreground) {
        val intent = pendingLocation
        if (permissionReturned && foreground && intent != null) {
            permissionReturned = false
            pendingLocation = null
            val places = pendingPlaces
            pendingPlaces = null
            resolvingLocation = false
            if (permissionTicket == revision) resolveCurrentLocation(intent, places)
        }
    }
    fun requestCurrentLocation(action: LocationIntent, places: PlaceProvider?) {
        if (!sameLocationDraft() || editField != ResultEditableField.LOCATION) return
        if (pendingLocation != null || resolvingLocation) return
        cancelLocation()
        val state = LocationPermissionInspector.resolve(context, context as? android.app.Activity, preferences)
        when {
            state.hasAnyGrant -> resolveCurrentLocation(action, places)
            else -> {
                pendingPlaces = places
                pendingLocation = action
                permissionTicket = revision
                resolvingLocation = true
                preferences.markPermissionAsked(placeOwner)
                try {
                    locationPermissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION))
                } catch (_: IllegalStateException) {
                    cancelLocation()
                    locationError = "无法申请位置权限，仍可手动填写。"
                }
            }
        }
    }
    val fromGallery = image?.source == "gallery"
    val photoTime = trustedPhotoTime(image?.captureTimestampSource, image?.captureTimestampEpochMs)
    val originalTime = rememberSaveable(draftKey) {
        photoTime ?: owned?.captureTime?.takeIf { it > 0 }
            ?: image?.captureTimestampEpochMs?.takeIf { !fromGallery && it > 0 }
            ?: System.currentTimeMillis()
    }
    var caughtAt by rememberSaveable(draftKey) { mutableStateOf(originalTime) }
    val editedTime = caughtAt != originalTime
    var timeVisible by rememberSaveable(draftKey, placeOwner) { mutableStateOf(false) }
    var timeRevision by remember(draftKey) { mutableStateOf(0) }
    val resultFocus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    fun pickTime() {
        if (timeVisible || saving || saveRequested || selectorVisible || face.busy ||
            activeDraftKey != draftKey || preferences.currentOwnerKey() != placeOwner) return
        resultFocus.clearFocus()
        keyboard?.hide()
        editField = null
        timeVisible = true
    }
    var voiceOwner by rememberSaveable { mutableStateOf<String?>(null) }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val sameDraft = voiceOwner == draftKey && activeDraftKey == draftKey && preferences.currentOwnerKey() == placeOwner
        voiceOwner = null
        if (sameDraft && !saving && !saveRequested && result.resultCode == android.app.Activity.RESULT_OK) {
            val words = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            storyText = appendResultSpeech(storyText, words)
        }
    }
    fun dictate() {
        if (voiceOwner != null) return
        voiceOwner = draftKey
        runCatching { voice.launch(android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
        }.onFailure { voiceOwner = null; lightNotice = 12 }
    }
    val iso = remember(java.util.TimeZone.getDefault().id) { SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US) }
    val currentTime = iso.format(Date(caughtAt))
    // Keep the AndroidImageBitmap wrapper stable across the shared 60fps scene clock.
    // ResultHeroViewport keys its crop render and measured snapshot by this value.
    val heroImageBitmap = remember(image?.imageId, image?.bitmap?.generationId) {
        image?.bitmap?.asImageBitmap()
    }
    LaunchedEffect(saving, saveError) {
        if (!saving && saveRequested) {
            requestsToSave.consume()
        }
    }
    // Production handoffs carry the one completed Classifier × MagicTouch decision.
    // Older isolated Result previews without that field keep their existing preview behavior.
    val nativeNameFallbackActive = diagnosticPlaybackController?.nativeNameFallbackRequired() == true ||
        resultSnapshot?.handoffState?.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT
    val revealRuntime = RecognitionResultRevealCoordinator(
        RecognitionResultRevealCoordinatorInput(
            image = image,
            prediction = prediction,
            productionResult = productionResult,
            uiState = uiState,
            revealHandoff = revealHandoff,
            resultSnapshot = resultSnapshot,
            directResultMode = directStaticResult,
            initialResultHandoffEventSequence = initialResultHandoffEventSequence,
            initialResultHandoffEventTimestampMs = initialResultHandoffEventTimestampMs,
            onResultHandoffEvent = onResultHandoffEvent,
            evidenceRecorder = recognitionEvidenceRecorder,
            onResultGeometryNamespace = onResultGeometryNamespace,
            sceneFrameOverrideForTest = sceneFrameOverrideForTest,
            revealAlreadyPlayed = revealAlreadyPlayed,
            onClaimReveal = onClaimReveal,
            onRevealFinished = onRevealFinished,
            diagnosticPlaybackController = diagnosticPlaybackController,
            diagnosticDisplayMode = diagnosticDisplayMode,
            onDiagnosticDisplayModeChange = onDiagnosticDisplayModeChange,
            revealMotionPolicy = revealMotionPolicy,
            revealGeometryResolutionObserver = revealGeometryResolutionObserver,
            onPlaybackStart = onPlaybackStart,
            onPlaybackProgress = onPlaybackProgress,
            onPlaybackInterrupted = onPlaybackInterrupted,
            rootBounds = rootBounds,
            heroSnapshot = heroSnapshot,
            revealTitleBounds = revealTitleBounds,
            resultInfoLayoutReady = resultInfoLayoutReady,
            resultInfoEntranceStartedAtUptimeMs = resultInfoEntranceStartedAtUptimeMs,
            resultInfoRenderReceipt = resultInfoRenderReceipt,
            resultStableRenderReceipt = resultStableRenderReceipt,
            resultFirstPresentedAtMs = resultFirstPresentedAtMs.value,
            revealStartAllowed = revealStartAllowed.value,
            onRevealStartAllowed = { revealStartAllowed.value = it },
            diagnosticNowMs = diagnosticNowMs,
            glyphReadinessState = glyphReadinessState,
            nativeNameFallbackActive = nativeNameFallbackActive,
            nativeNameRenderReceipt = nativeNameRenderReceipt,
            businessStableRenderReceipt = businessStableRenderReceipt,
            selectedSpeciesKey = selectedKey,
            selectedSpeciesName = selectedName,
            onGlyphReadinessChanged = { glyphReadinessState = it },
            onDiagnosticNowMs = { diagnosticNowMs = it },
            onResultInfoEntranceStarted = { resultInfoEntranceStartedAtUptimeMs = it },
            onResultHostGeometryState = onResultHostGeometryState,
        ),
    )
    val bbox = revealRuntime.bbox
    val primaryFishAmbiguous = revealRuntime.primaryFishAmbiguous
    val photoTransitionGeometry = revealRuntime.photoTransitionGeometry
    val revealGeometry = revealRuntime.revealGeometry
    val visualHandoff = revealRuntime.visualHandoff
    val revealPhotoIdentityMatches = revealRuntime.revealPhotoIdentityMatches
    val revealStartReady = revealRuntime.revealStartReady
    val resultGeometryReady = revealRuntime.resultGeometryReady
    val diagnosticUiAvailable = revealRuntime.diagnosticUiAvailable
    val resultSceneIdentity = revealRuntime.resultSceneIdentity
    LaunchedEffect(revealHandoff?.key, resultSnapshot?.handoffState?.glyphReadiness, resultSceneIdentity) {
        val accepted = resultSnapshot?.handoffState?.glyphReadiness ?: return@LaunchedEffect
        if (accepted.nameStable && accepted.descriptor?.identity == resultSceneIdentity &&
            (!glyphReadinessState.nameStable || glyphReadinessState == accepted)
        ) {
            glyphReadinessState = accepted
        }
    }
    val resultSceneStage = revealRuntime.resultSceneStage
    val resultGeometryVersion = revealRuntime.resultGeometryVersion
    val resultHandoffEventSequence = revealRuntime.resultHandoffEventSequence
    val diagnosticReferenceMs = revealRuntime.diagnosticReferenceMs
    val diagnosticPreviewElapsedMs = revealRuntime.diagnosticPreviewElapsedMs
    val diagnosticPreviewCompleted = revealRuntime.diagnosticPreviewCompleted
    val diagnosticPaused = revealRuntime.diagnosticPaused
    val diagnosticFrame = revealRuntime.diagnosticFrame
    val latestEvidenceResultFrame = revealRuntime.latestEvidenceResultFrame
    val diagnosticStage = revealRuntime.diagnosticStage
    val resultHandoffMotionActive = revealRuntime.resultHandoffMotionActive
    val resultSceneHandoffAccepted = revealRuntime.resultSceneHandoffAccepted
    val resultInteractionsEnabled = revealRuntime.resultInteractionsEnabled
    val resultContentAlpha = revealRuntime.resultContentAlpha
    val resultInfoEntranceProgress = revealRuntime.resultInfoEntranceProgress
    val resultInfoAlpha = revealRuntime.resultInfoAlpha
    val resultInfoTranslationY = revealRuntime.resultInfoTranslationY
    val revealPresentationReady = revealRuntime.revealPresentationReady
    val presentedHandoff = revealRuntime.presentedHandoff
    val revealFrameState = revealRuntime.revealFrameState
    val opticalResidueStatus = revealRuntime.opticalResidueStatus
    val resultSceneStableStatus = revealRuntime.resultSceneStableStatus
    val directResultReady = revealRuntime.directResultReady

    fun save(destination: RecognitionSaveDestination) {
        if (timeVisible || saving || saveRequested || face.busy || (saveUnknown && destination != lastSaveDestination)) return
        if (!confirmedResult(selectedKey)) {
            selectorVisible = true
            return
        }
        if (preferences.currentOwnerKey() != placeOwner || activeDraftKey != draftKey) return
        // Freeze the value the angler saw at the tap, even when a provider is still pending.
        cancelLocation()
        val length = lengthText
        val weight = weightText
        val place = locationText
        val story = storyText
        val issue = RecognitionResultInputValidation.firstIssue(length, weight)
        metricIssue = issue
        if (issue != null) {
            metricRequest++
            if (BuildConfig.DEBUG) android.util.Log.d("ResultSubmit", "reject $issue")
            return
        }
        val metadata = try {
            CatchSaveMetadataParser.parse(length, weight, place, story)
        } catch (error: IllegalArgumentException) {
            metadataValidationError = context.rfTitle(8)
            return
        }
        metadataValidationError = null
        if (!requestsToSave.offer(destination)) return
        if (BuildConfig.DEBUG) android.util.Log.d("ResultSubmit", "accepted $destination")
        lastSaveDestination = destination
        val evidenceFrame = latestEvidenceResultFrame.value
        recognitionEvidenceRecorder?.requestSaveCheckpointCapture(
            stage = evidenceFrame?.stage,
            eventSequence = evidenceFrame?.eventSequence,
        )
        val corrected = selectedKey != SpeciesR2.MANUAL && selectedKey != prediction.top1.speciesKey
        val detector = productionResult?.assessment?.primary?.let {
            JSONObject().put("confidence", it.confidence.toDouble()).put("box", JSONObject()
                .put("x1", it.box.x1.toDouble()).put("y1", it.box.y1.toDouble())
                .put("x2", it.box.x2.toDouble()).put("y2", it.box.y2.toDouble()))
        }
        val feedback = FeedbackDraft(
            sourceEventId = "APP_${java.util.UUID.randomUUID()}", imageId = image?.imageId,
            feedbackType = recognitionFeedbackType(prediction.top1.speciesKey, selectedKey),
            modelVersion = prediction.modelVersion, predictedSpecies = prediction.top1.speciesName,
            confidence = prediction.top1.confidence, correctedSpecies = selectedName.takeIf { corrected },
            userNote = "ui_state=${uiState.name};has_length=${metadata.lengthCm != null};has_weight=${metadata.weightKg != null};has_location=${metadata.location != null};has_story=${metadata.story != null}",
        )
        val classifier = JSONObject()
            .put("ui_state", uiState.name).put("model_version", prediction.modelVersion)
            .put("prediction_species", prediction.top1.speciesKey).put("confidence", prediction.top1.confidence.toDouble())
            .put("user_selected_species", selectedKey).put("selection_source", selectionSource)
            .put("length_cm", metadata.lengthCm ?: JSONObject.NULL)
            .put("weight_kg", metadata.weightKg ?: JSONObject.NULL)
            .put("location", metadata.location ?: JSONObject.NULL)
            .put("story", metadata.story ?: JSONObject.NULL)
            .put("created_at", iso.format(Date()))
        if (BuildConfig.DEBUG) android.util.Log.d("ResultSubmit", "onSave $destination")
        onSave(
            CatchSaveDraft(
                speciesId = selectedKey,
                speciesName = selectedName,
                confidence = prediction.top1.confidence,
                modelVersion = prediction.modelVersion,
                detectorResult = detector,
                classifierResult = classifier,
                metadata = metadata,
                clientRecordId = clientRecordId,
                capturedAt = currentTime,
            ),
            feedback,
            destination,
        )
    }

    val pendingState = uiState == RecognitionUiState.RESULT_MEDIUM || uiState == RecognitionUiState.RESULT_LOW
    val gate = remember(draftKey) { AttemptGate(draftKey) }
    DisposableEffect(gate) { onDispose { gate.close() } }
    var clock by remember(draftKey) { mutableStateOf<PickClock?>(null) }
    var sourceCenter by remember(draftKey) { mutableStateOf<Offset?>(null) }
    var titleCenter by remember(draftKey) { mutableStateOf<Offset?>(null) }
    val movingName = remember(draftKey) {
        object { var coordinates: androidx.compose.ui.layout.LayoutCoordinates? = null }
    }
    val pickScope = androidx.compose.runtime.key(draftKey) { rememberCoroutineScope() }
    val waiting = !confirmedResult(selectedKey)
    var previousId by rememberSaveable(draftKey, placeOwner) { mutableStateOf<String?>(null) }
    fun chooseSpecies(id: String, name: String, source: Offset?, sheet: Boolean): Boolean {
        if (sheet != selectorVisible || !FeedbackPolicy.canConfirm(id, sameLocationDraft(),
                saving || saveRequested || clock != null) || !gate.begin(activeDraftKey)) return false
        val start = SystemClock.uptimeMillis()
        val event = PickClock(sheet, !waiting, 0)
        sourceCenter = source
        clock = event
        pickScope.launch {
            try {
                var applied = false
                while (true) {
                    val ms = if (revealMotionPolicy.reduceMotion) event.unlock else (SystemClock.uptimeMillis()-start).toInt()
                    val tick = event.copy(elapsed=ms)
                    if (!sameLocationDraft()) return@launch
                    if (!tick.showSheet) selectorVisible = false
                    if (!applied && ms >= event.nameStart) {
                        previousId = SpeciesR2.leaving(selectedKey, id, previousId ?: SpeciesR2.previous(context, placeOwner, selectedKey))
                        selectedKey = id
                        selectedName = name
                        selectionSource = when {
                            id == SpeciesR2.MANUAL -> if (name == SpeciesR2.UNKNOWN) "undetermined" else "custom"
                            sheet -> "manual"
                            else -> "candidate"
                        }
                        applied = true
                    }
                    if (!tick.locked) break
                    clock = tick
                    withFrameMillis { }
                }
            } finally {
                clock = null
                gate.release()
            }
        }
        return true
    }
    fun openSpeciesSelector() {
        selectorVisible = true
    }

    val saveScene = FeedbackPolicy.save(saveRequiresLogin,saveUnknown,!saveError.isNullOrBlank())
    val fieldIssue = metricIssue?.let { issue ->
        val length = issue.field == ResultMetric.LENGTH
        if (issue.problem == MetricProblem.INCOMPLETE) {
            context.getString(if (length) com.yujian.ai.recognition.ui.R.string.rf_length_incomplete
                else com.yujian.ai.recognition.ui.R.string.rf_weight_incomplete)
        } else {
            val scene = if (length) 9 else 10
            context.rfTitle(scene) + " · " + context.getString(FeedbackScenes[scene].detail)
        }
    } ?: metadataValidationError
    val inlineErrorAction: (() -> Unit)? = when {
        fieldIssue == context.rfTitle(11) -> ::pickTime
        fieldIssue != null -> null
        saveScene == 7 -> onLoginRequired
        saveScene != null -> ({ lastSaveDestination?.let { save(it) } })
        locationError != null -> ::openLocation
        else -> null
    }
    val inlineErrorActionLabel = when {
        fieldIssue == context.rfTitle(11) -> rfAction(11)
        fieldIssue != null -> null
        saveScene != null -> rfAction(saveScene)
        locationError == context.rfTitle(33) -> rfAction(33)
        locationError != null -> rfAction(34)
        else -> null
    }
    val safeInlineErrorMessage = fieldIssue ?: saveScene?.let { (rfTitle(it) + " " + rfBody(it)).trim() }
    val baselineSpeciesKey = if (uiState == RecognitionUiState.RESULT_HIGH) prediction.top1.speciesKey else ""
    val needsDiscardConfirmation = editedTime || recognitionRequiresDiscardConfirmation(
        speciesChanged = selectedKey != baselineSpeciesKey ||
            selectedName != (if (uiState == RecognitionUiState.RESULT_HIGH) prediction.top1.speciesName else ""),
        length = lengthText,
        weight = weightText,
        location = if (automaticValue) "" else locationText,
        story = storyText,
        saveError = saveError,
        saveRequested = saveRequested,
        saving = saving,
    )

    fun requestExit(action: PendingExitAction) {
        if (clock != null || saving || saveRequested) return
        if (action == PendingExitAction.BACK) {
            if (pond.collapse()) return
            if (face.busy || face.turn.value > 0f) {
                if (!pond.returning && !face.toggleTarget()) togglePond()
                return
            }
        }
        if(face.busy) return
        cancelLocation()
        if (needsDiscardConfirmation) {
            pendingExitAction = action
            discardConfirmationVisible = true
        } else if (action == PendingExitAction.RETAKE) {
            onRetry()
        } else {
            onBack()
        }
    }

    val imeShown = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    BackHandler(enabled = !timeVisible && !selectorVisible) {
        when {
            clock != null -> Unit
            imeShown -> { resultFocus.clearFocus(); keyboard?.hide() }
            selectorVisible -> {
                selectorVisible = false
            }
            editField == ResultEditableField.LOCATION -> closeLocation()
            editField != null -> editField = null
            saving || saveRequested -> Unit
            else -> requestExit(PendingExitAction.BACK)
        }
    }

    val saveBusy = saving || saveRequested
    LaunchedEffect(editField, selectorVisible, saveBusy, discardConfirmationVisible, selectedKey) {
        if ((editField != null && editField != ResultEditableField.LOCATION) ||
            selectorVisible || saveBusy || discardConfirmationVisible) cancelLocation()
    }
    val resultTransfer = com.yujian.ai.ui.recognition.v3.LocalFlowTransfer.current
    androidx.compose.runtime.SideEffect { owned?.let { resultTransfer?.claim(it) } }
    val activeLoadingDestination = requestedSaveDestination.takeIf { saveRequested }
    Box(
        Modifier.fillMaxSize().drawWithContent {
            drawContent()
            if (!waiting && owned!=null && resultGeometryReady && resultInteractionsEnabled && !saveBusy && resultGeometryVersion>0L) {
                if(heroSnapshot?.renderReady==true && owned.ink!=null && selectedName==owned.speciesName &&
                    selectedKey==prediction.top1.speciesKey && revealTitleBounds!=null) resultTransfer?.resultDrawn(owned,size.width.toInt(),size.height.toInt())
                attempt?.let { com.yujian.ai.ui.recognition.v3.V131.mark(it.recognitionAttemptId,"O") }
            }
            if (!waiting && resultSceneStableStatus?.ready == true && resultGeometryVersion > 0L &&
                resultStableRenderReceipt?.geometryVersion != resultGeometryVersion &&
                resultStableReceiptInFlight.compareAndSet(false, true)
            ) {
                val frame = latestEvidenceResultFrame.value
                val receipt = RecognitionResultStableRenderReceipt(
                    identity = resultSceneIdentity,
                    resultIdentity = prediction.top1.speciesKey,
                    geometryVersion = resultGeometryVersion,
                    completedPrerequisites = resultSnapshot?.handoffState?.completedSubstages.orEmpty(),
                    photoProgress = revealFrameState.value.photoProgress,
                    resultInfoProgress = resultInfoEntranceProgress,
                    opticalResidueComplete = opticalResidueStatus?.complete == true,
                    layoutWidthPx = size.width.toInt(),
                    layoutHeightPx = size.height.toInt(),
                    contentDrawn = true,
                    drawPassSequence = resultStableDrawPassSequence.incrementAndGet(),
                )
                resultFrameHandler.post {
                    if (frame?.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                        RecognitionResultStableRenderContract.isComplete(
                            expectedIdentity = resultSceneIdentity,
                            expectedResultIdentity = prediction.top1.speciesKey,
                            expectedGeometryVersion = resultGeometryVersion,
                            receipt = receipt,
                        )
                    ) {
                        resultStableRenderReceipt = receipt
                        recognitionEvidenceRecorder?.recordResultInfoEntranceCheckpoint(
                            checkpoint = "RESULT_SCENE_STABLE_RENDER_COMPLETED",
                            identity = receipt.identity,
                            resultIdentity = receipt.resultIdentity,
                            stage = frame.stage,
                            stageProgress = frame.stageProgress,
                            entranceProgress = receipt.resultInfoProgress,
                            geometryVersion = receipt.geometryVersion,
                            drawPassSequence = receipt.drawPassSequence,
                            renderStatus = "DRAW_RECEIPT_READY",
                        )
                    }
                    resultStableReceiptInFlight.set(false)
                }
            }
            val frame = latestEvidenceResultFrame.value
            val nativeBusinessPrerequisites = resultSnapshot?.handoffState?.namePresentationMode ==
                RecognitionNamePresentationMode.NATIVE_TEXT &&
                ResultHandoffSubstage.RESULT_INFO_ARRIVAL in resultSnapshot.handoffState.completedSubstages
            if (!waiting && frame?.stage == RecognitionSceneStage.RESIDUE_SETTLE && nativeBusinessPrerequisites &&
                revealFrameState.value.photoProgress >= .999f && resultInfoEntranceProgress >= .999f &&
                resultInteractionsEnabled && !saveBusy && resultGeometryVersion > 0L &&
                businessStableRenderReceipt?.geometryVersion != resultGeometryVersion &&
                businessStableReceiptInFlight.compareAndSet(false, true)
            ) {
                val receipt = RecognitionBusinessResultStableReceipt(
                    identity = resultSceneIdentity,
                    resultIdentity = prediction.top1.speciesKey,
                    geometryVersion = resultGeometryVersion,
                    photoProgress = revealFrameState.value.photoProgress,
                    resultInfoProgress = resultInfoEntranceProgress,
                    layoutWidthPx = size.width.toInt(),
                    layoutHeightPx = size.height.toInt(),
                    contentDrawn = true,
                    formInteractive = resultInteractionsEnabled && !saveBusy,
                    drawPassSequence = businessStableDrawPassSequence.incrementAndGet(),
                )
                resultFrameHandler.post {
                    if (latestEvidenceResultFrame.value?.stage == RecognitionSceneStage.RESIDUE_SETTLE &&
                        resultSnapshot?.key == revealHandoff?.key &&
                        resultSnapshot.resultDataReady && resultInteractionsEnabled && !saveBusy
                    ) {
                        businessStableRenderReceipt = receipt
                        recognitionEvidenceRecorder?.recordResultInfoEntranceCheckpoint(
                            checkpoint = "DEGRADED_RESULT_SCENE_DRAW_RECEIPT_READY",
                            identity = receipt.identity,
                            resultIdentity = receipt.resultIdentity,
                            stage = RecognitionSceneStage.RESIDUE_SETTLE,
                            stageProgress = frame.stageProgress,
                            entranceProgress = receipt.resultInfoProgress,
                            geometryVersion = receipt.geometryVersion,
                            drawPassSequence = receipt.drawPassSequence,
                            renderStatus = "BUSINESS_RESULT_DRAWN_AND_INTERACTIVE",
                        )
                    }
                    businessStableReceiptInFlight.set(false)
                }
            }
            val evidenceFrame = latestEvidenceResultFrame.value
            if (evidenceFrame != null) {
                recognitionEvidenceRecorder?.onDrawSubmitted(
                    window = recognitionEvidenceWindow(context),
                    frame = evidenceFrame,
                    latestFrame = { latestEvidenceResultFrame.value },
                    resultSceneStable = evidenceFrame.resultSceneStable,
                    allowPixelCopyCapture = BuildConfig.DEBUG,
                )
            }
            val handoff = revealHandoff
            val frameImageId = image?.imageId
            if (resultFirstFrameCallbackPosted.compareAndSet(false, true)) {
                val snapshotPayload = resultSnapshot?.committedPayload
                val requestFrame = latestEvidenceResultFrame.value
                if (snapshotPayload == null || requestFrame == null) {
                    resultFirstFrameCallbackPosted.set(false)
                } else {
                    val firstDrawPassSequence = resultFirstDrawPassSequence.incrementAndGet()
                    RecognitionAndroidFramePresentation.requestNextFrame(
                        view = resultView,
                        timeoutMs = 1_500L,
                        onFrameCommitted = { _, _ -> Unit },
                        onFramePresented = { signal ->
                            resultFrameHandler.post {
                                val evidenceFrame = latestEvidenceResultFrame.value
                                val identityIsCurrent = latestImageId.value == frameImageId &&
                                    (handoff == null || latestRevealKey.value == handoff.key)
                                if (!identityIsCurrent || resultFirstPresentedAtMs.value != null ||
                                    evidenceFrame == null || resultSnapshot?.committedPayload != snapshotPayload
                                ) return@post
                                val checkpointId = when (evidenceFrame.resultHandoffSubstage) {
                                    ResultHandoffSubstage.NAME_STABLE -> "KF20"
                                    ResultHandoffSubstage.PHOTO_SETTLE -> "KF21"
                                    ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> "KF22"
                                    ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> "KF23"
                                    ResultHandoffSubstage.RESULT_SCENE_STABLE -> "KF24"
                                    null -> "RESULT_HOST_FIRST_FRAME"
                                }
                                val receipt = RecognitionFramePresentedReceipt(
                                    identity = resultSceneIdentity,
                                    snapshotId = snapshotPayload.snapshotId,
                                    snapshotContentHash = snapshotPayload.contentHash,
                                    renderer = "RESULT_HOST",
                                    stage = evidenceFrame.stage,
                                    checkpointId = checkpointId,
                                    frameSequence = signal.frameSequence,
                                    geometryVersion = evidenceFrame.geometryVersion,
                                    drawPassSequence = firstDrawPassSequence,
                                    presentFenceSignalTimeNanos = signal.presentFenceSignalTimeNanos,
                                    observedAtUptimeMs = signal.observedPresentedAtUptimeMs,
                                )
                                if (!receipt.isValid() || recognitionEvidenceRecorder?.recordFramePresented(receipt) == false) {
                                    // Receipt failed validation or Evidence write failed: re-arm a
                                    // bounded retry. Plain Result content is never gated on this.
                                    releaseFirstFrameRequest("RECEIPT_INVALID_OR_EVIDENCE_WRITE_FAILED")
                                    return@post
                                }
                                val presentedAtMs = receipt.observedAtUptimeMs
                                resultFirstPresentedAtMs.value = presentedAtMs
                                recognitionEvidenceRecorder?.recordResultFirstPresented(
                                    sceneElapsedMs = evidenceFrame.sceneElapsedMs,
                                    geometryVersion = evidenceFrame.geometryVersion,
                                    resultIdentity = resultSnapshot.glyphSpeciesKey,
                                )
                                if (handoff == null) {
                                    revealStartAllowed.value = false
                                    Log.i(
                                        "RecognitionReveal",
                                        "RESULT_FIRST_PRESENTED image=${frameImageId.orEmpty()} uptimeMs=$presentedAtMs rr09Started=false reason=HANDOFF_NOT_READY",
                                    )
                                } else {
                                    val sameHandoff = latestRevealKey.value == handoff.key
                                    val eligible = visualHandoff?.eligibility == RecognitionRevealEligibility.FULL_REVEAL ||
                                        visualHandoff?.eligibility == RecognitionRevealEligibility.TITLE_FADE_ONLY
                                    if (sameHandoff && eligible && resultGeometryReady) {
                                        com.yujian.ai.ui.recognition.v3.V131.mark(handoff.key.recognitionAttemptId,"formPresented",presentedAtMs)
                                    }
                                    if (sameHandoff && eligible) {
                                        Log.i(
                                            "RecognitionReveal",
                                            "RESULT_FIRST_PRESENTED session=${handoff.key.recognitionSessionId} attempt=${handoff.key.recognitionAttemptId} image=${handoff.imageId} photoSha256=${handoff.photoSourceIdentity.substringAfterLast("sha256=")} uptimeMs=$presentedAtMs geometryReady=$resultGeometryReady hero=${heroSnapshot?.boundsInWindow} crop=${heroSnapshot?.cropRect} root=${rootBounds}",
                                        )
                                    } else {
                                        val reason = when {
                                            !sameHandoff -> "HANDOFF_CHANGED_BEFORE_FIRST_FRAME"
                                            revealAlreadyPlayed -> "ALREADY_PLAYED"
                                            !eligible -> "INELIGIBLE"
                                            revealMotionPolicy.reduceMotion -> "REDUCE_MOTION"
                                            else -> "STATIC_OR_INELIGIBLE"
                                        }
                                        Log.i(
                                            "RecognitionReveal",
                                            "RESULT_FIRST_PRESENTED session=${handoff.key.recognitionSessionId} attempt=${handoff.key.recognitionAttemptId} image=${handoff.imageId} uptimeMs=$presentedAtMs rr09Started=false reason=$reason",
                                        )
                                        latestRevealFinished.value.invoke(handoff.key)
                                    }
                                }
                            }
                        },
                        onPresentationUnavailable = { frameSequence, reason ->
                            recognitionEvidenceRecorder?.recordGateDiagnostic(
                                "FRAME_PRESENTATION_UNAVAILABLE",
                                mapOf(
                                    "renderer" to "RESULT_HOST",
                                    "stage" to latestEvidenceResultFrame.value?.stage?.name,
                                    "frameSequence" to frameSequence,
                                    "reason" to reason,
                                ),
                            )
                            // Present fence unavailable (e.g. SurfaceFlinger signal timeout): allow a
                            // bounded re-request instead of leaving resultFirstPresentedAtMs null forever.
                            resultFrameHandler.post { releaseFirstFrameRequest("PRESENT_UNAVAILABLE:$reason") }
                        },
                    )
                }
            }
        }.onGloballyPositioned { coordinates ->
            val windowPos = coordinates.positionInWindow()
            rootBounds = RecognitionRevealWindowRect(
                windowPos.x,
                windowPos.y,
                windowPos.x + coordinates.size.width,
                windowPos.y + coordinates.size.height,
            )
            val rootPos = coordinates.positionInRoot()
            rootViewportRect = androidx.compose.ui.geometry.Rect(
                rootPos.x,
                rootPos.y,
                rootPos.x + coordinates.size.width,
                rootPos.y + coordinates.size.height,
            )
        },
    ) {
        if (image != null && heroImageBitmap != null && (pendingState || (directStaticResult && confirmedResult(selectedKey) && resultSnapshot != null))) {
            var showOriginalViewer by remember(draftKey) { mutableStateOf(false) }
            val selectionReady = pendingState && heroSnapshot?.renderReady == true &&
                (resultSnapshot == null || (resultSnapshot.image.imageId == image.imageId &&
                    resultSnapshot.image.photoSha256 == image.photoSha256 &&
                    resultSnapshot.image.photoIdentity?.photoContentVersion == image.photoIdentity?.photoContentVersion))
            val mayTurn = !timeVisible && !waiting && !discardConfirmationVisible && clock == null && (if (pendingState) selectionReady else directResultReady && resultInteractionsEnabled) && !saveBusy && !showOriginalViewer && editField == null && !selectorVisible
            val active = mayTurn && !face.busy
            LaunchedEffect(active, draftKey, placeOwner, selectedKey, foreground) {
                if (foreground && active && confirmedResult(selectedKey) && !saveUnknown &&
                    LocationConsent.autoEligible(image?.source, preferences.getAutoFillMode(placeOwner), locationText, attemptedAuto)) {
                    attemptedAuto = true
                    resolveCurrentLocation(LocationIntent.AUTO)
                }
            }
            val submitted = remember(draftKey) { AtomicBoolean(false) }
            val arrival = com.yujian.ai.ui.recognition.v3.AquaWater.arrival(owned?.handedOffAtMs?.toString())
            val platesVersion by com.yujian.ai.ui.recognition.v3.AquaWater.platesVersionFlow.collectAsState()
            var heroRootRect by remember(draftKey) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
            val waterGeometry = remember(rootViewportRect, heroRootRect) {
                val rootRect = rootViewportRect
                val heroRect = heroRootRect
                if (rootRect != null && heroRect != null && rootRect.width > 0f && rootRect.height > 0f) {
                    WaterSeamGeometry.fromRootRects(heroRect, rootRect)
                } else null
            }
            val resultWaterFrame = remember(waterGeometry, arrival.value, owned?.master, platesVersion) {
                waterGeometry?.toWaterFrame(
                    page = WaterPage.RESULT,
                    face = WaterFace.FRONT,
                    wavePhase = arrival.value,
                    opacity = 1f,
                    masterReady = owned?.master != null,
                    ownerKey = "result",
                )
            }
            val resultImeBottomPx = WindowInsets.ime.getBottom(LocalDensity.current)
            var lockedResultSeamYPx by remember(draftKey) { mutableStateOf<Float?>(null) }
            val liveResultSeamYPx = waterGeometry?.waterSeamY?.takeIf { it.isFinite() && it > 0.5f }
            if (resultImeBottomPx <= 0 && liveResultSeamYPx != null) {
                lockedResultSeamYPx = liveResultSeamYPx
            } else if (lockedResultSeamYPx == null && liveResultSeamYPx != null) {
                lockedResultSeamYPx = liveResultSeamYPx
            }
            // R255-06: Unified static r205_raised backdrop anchored at IME-locked Hero seam (wavePhase=0f).
            val sharedWater=owned?.water?.takeIf { owned.displayPlan?.viewportWidthPx==rootViewportRect?.width &&
                owned.viewportHeightPx==rootViewportRect?.height }
            androidx.compose.runtime.CompositionLocalProvider(LocalFlowR2VisualWater provides sharedWater) {
                BgContentSurface(seamYPx = lockedResultSeamYPx)
            }
            val committed = resultSnapshot?.committedPayload
            val pageDrawn = remember(draftKey) { AtomicBoolean() }
            Box(Modifier.fillMaxSize().then(if (selectorVisible || discardConfirmationVisible)
                Modifier.clearAndSetSemantics {} else Modifier).drawWithContent {
                drawContent()
                if (waiting && selectionReady && size.width > 0f && size.height > 0f && pageDrawn.compareAndSet(false,true)) {
                    recognitionEvidenceRecorder?.recordGateDiagnostic("SPECIES_CHOICE_DRAWN",
                        mapOf("attemptId" to attempt?.recognitionAttemptId.orEmpty(),"state" to uiState.name))
                }
                if (active && directStaticResult && committed != null && resultGeometryReady && heroSnapshot?.renderReady == true &&
                    resultSnapshot.directResultFormDrawReceipt == null && submitted.compareAndSet(false,true)) {
                    val receipt = com.yujian.ai.ui.recognition.reveal.RecognitionDirectResultFormDrawReceipt(
                        identity=resultSceneIdentity, snapshotId=committed.snapshotId, snapshotContentHash=committed.contentHash,
                        resultIdentity=prediction.top1.speciesKey,layoutWidthPx=size.width.toInt(),layoutHeightPx=size.height.toInt(),
                        contentDrawn=true,formVisible=true,formInteractive=true,drawPassSequence=resultInfoDrawPassSequence.incrementAndGet(),
                        completedAtUptimeMs=SystemClock.uptimeMillis())
                    resultFrameHandler.post {
                        if (!onDirectResultFormDrawn(receipt)) submitted.set(false)
                        else Log.i("FishScan","R8_RESULT_FIRST_DRAW attempt=$draftKey time=${receipt.completedAtUptimeMs} sourceEnd=${owned?.handedOffAtMs}")
                    }
                }
            }) {
                var resolvedHeroPlan by remember(
                    draftKey,
                    heroImageBitmap.width,
                    heroImageBitmap.height,
                ) { mutableStateOf<com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan?>(null) }
                val resultMaskBounds = com.yujian.ai.ui.recognition.v3.FishResultFramingPlanner.normalizedMaskBounds(owned?.master?.spec)
                val resultMaskSource = if (resultMaskBounds != null) {
                    com.yujian.ai.ui.recognition.v3.ProtectedEnvelopeSource.REAL_MASK
                } else {
                    com.yujian.ai.ui.recognition.v3.ProtectedEnvelopeSource.NONE
                }
                val resultProtectedSubject = remember(owned, productionResult, bbox, resultMaskBounds, resultMaskSource) {
                    val handoffSubject = owned?.protectedSubject
                    val dets = productionResult?.detectorRun?.detections.orEmpty()
                    val primaryDet = productionResult?.assessment?.primary
                    when {
                        handoffSubject?.isTrusted == true -> handoffSubject
                        resultMaskBounds != null && owned?.master?.spec != null ->
                            com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.protectedSubjectFromSpec(owned.master?.spec)
                        dets.isNotEmpty() || primaryDet != null ->
                            com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.protectedSubjectFromDetections(dets, primaryDet)
                        resultMaskBounds != null -> com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry(
                            normalizedEnvelope = resultMaskBounds,
                            source = resultMaskSource,
                        )
                        else -> com.yujian.ai.ui.recognition.v3.ProtectedSubjectGeometry()
                    }
                }
                ResultSurface(
                    onHomeButton = { face.saveBounds = it },
                    visual=owned?.visual,
                    frontPhoto = if (!pendingState && !waiting)
                        heroImageBitmap.asAndroidBitmap() else null,
                    frontOwner = realmOwner, frontMaster = resultMaster,
                    showingRealm = face.turn.value >= .5f,
                    speciesName = selectedName,
                    onVisualField=resultTransfer?.let { it::field },
                    selection = clock,
                    selectionTitle = if (clock == null) null else ({ movingName.coordinates }),
                    pond = pond,
                    fixedPhoto = pendingState,
                    pendingBack = if (waiting && !selectorVisible && clock == null) ({ requestExit(PendingExitAction.BACK) }) else null,
                    pending = if (!waiting) null else ({
                        val scene = if (uiState == RecognitionUiState.RESULT_MEDIUM) 27 else 28
                        ResultChoices(scene, selectionReady && clock == null && !selectorVisible,
                            candidates, speciesImages,
                            choose = { item, center -> chooseSpecies(item.speciesKey,item.speciesName,center,false) },
                            primary = ::openSpeciesSelector, secondary = { requestExit(PendingExitAction.RETAKE) })
                    }),
                    errorLabel = inlineErrorActionLabel,
                    verifyOnly = saveUnknown,
                    fields=ResultFields(captureDisplayTime(caughtAt),fromGallery && !editedTime,lengthText,weightText,
                        locationText,storyText,selectedScientificName.orEmpty(),if (discardConfirmationVisible) null else safeInlineErrorMessage ?: locationError,
                        activeLoadingDestination?.let { it==RecognitionSaveDestination.HOME },
                        timeRevision = timeRevision, fromGallery=fromGallery, heightOverWidth=heroImageBitmap.height.toFloat()/heroImageBitmap.width,
                        protectedBoundsNorm=resultMaskBounds,
                        protectedSource=resultMaskSource,
                        uprightWidthPx=heroImageBitmap.width,
                        uprightHeightPx=heroImageBitmap.height,
                        photoIdentity=image?.imageId ?: "result",
                        photoVersion=image?.photoIdentity?.photoContentVersion ?: 0L,
                        exifOrientation=image?.sourceExifOrientation ?: android.media.ExifInterface.ORIENTATION_NORMAL,
                        protectedSubject=resultProtectedSubject,
                        metricDraft = clientRecordId, metricError = metricIssue?.field, metricRequest = metricRequest,
                        titleInk = owned?.inkGeometry?.takeIf {
                            owned.ink != null && selectedKey == prediction.top1.speciesKey && selectedName == owned.speciesName
                        },
                        immersive = !pendingState, approved = owned?.displayPlan?.takeIf { !pendingState },
                        mainBox = com.yujian.ai.ui.recognition.v3.primaryBox(productionResult?.assessment?.primary),
                        additional = remember(productionResult) {
                            com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner.protectedSubjectFromDetections(
                                productionResult?.detectorRun?.detections.orEmpty(),productionResult?.assessment?.primary).normalizedEnvelope
                        }),
                    actions=if (!active) null else ResultEdits(
                        { requestExit(PendingExitAction.BACK) },::openSpeciesSelector,::openLocation,
                        ::pickTime,{ editMetric(ResultMetric.LENGTH, it) },{ editMetric(ResultMetric.WEIGHT, it) },
                        { storyText = it },::dictate,
                        { save(if(it) RecognitionSaveDestination.HOME else RecognitionSaveDestination.MEMORY) },
                        inlineErrorAction, storyOverflow = { lightNotice = 13 }),
                    locationPrompt = null,
                    h=440f,
                    hero={ modifier ->
                        ResultHeroABFace(
                            photo = heroImageBitmap,
                            choiceEdge = pendingState,
                            handoff = owned,
                            state = face,
                            pond = pond,
                            modifier = modifier,
                            waterPhase = { 0f },
                            waterFrame = null,
                            displayPlan = resolvedHeroPlan,
                            enableForegroundWaterMembrane = false,
                            viewportWidthPx = rootViewportRect?.width ?: 0f,
                            viewportHeightPx = rootViewportRect?.height ?: 0f,
                            protectedSubject = resultProtectedSubject,
                            trustedContour = subjectResult.trustedContourGeometry,
                            onTurn = if (!waiting && turnReady) ({
                                if (mayTurn) togglePond()
                            }) else null,
                            onTapOriginal = if (waiting) null else ({
                                if (active) showOriginalViewer = true
                            }),
                            onBounds = { rect ->
                                val crop = (resolvedHeroPlan ?: owned?.displayPlan)?.normalizedCropRectOrNull()?.let { n ->
                                    com.yujian.ai.ui.identify.NormalizedSourceRect(n.left, n.top, n.right, n.bottom)
                                } ?: owned?.sharedCropRect?.let {
                                    com.yujian.ai.ui.identify.NormalizedSourceRect(
                                        it.left / heroImageBitmap.width,
                                        it.top / heroImageBitmap.height,
                                        it.right / heroImageBitmap.width,
                                        it.bottom / heroImageBitmap.height,
                                    )
                                }
                                heroSnapshot=RecognitionRevealHeroSnapshot(RecognitionRevealWindowRect(rect.left,rect.top,rect.right,rect.bottom),crop,true)
                            },
                            onRootLayoutBounds = { rect -> heroRootRect = rect },
                        )
                    },
                    onHeroPlanResolved={ plan ->
                        resolvedHeroPlan = plan
                        face.displayPlan = plan
                    },
                    name={ modifier ->
                        val slot=modifier.onGloballyPositioned {
                            val rect=it.boundsInWindow()
                            titleCenter = rect.center
                        revealTitleBounds=RecognitionRevealWindowRect(rect.left,rect.top,rect.right,rect.bottom)
                        }
                        val ink=owned?.ink?.takeIf { selectedKey == prediction.top1.speciesKey && selectedName==owned.speciesName }
                        // Read inside rfName's transform. The untransformed anchor above must stay fixed.
                        val movingSlot = slot.rfName(clock, sourceCenter, titleCenter)
                            .onPlaced { movingName.coordinates = it }
                        com.yujian.ai.ui.recognition.v3.ResultInkTitle(selectedName, ink, movingSlot,
                            geometry = owned?.inkGeometry?.takeIf { ink != null }, white = !pendingState) {
                            if(owned!=null && ink!=null) resultTransfer?.inkDrawn(owned)
                        }
                    })
                // The IME lifts the editors above the normal hero boundary. Keep the
                // existing texture behind both their ink and accessibility nodes while
                // editing, without remounting the pond or changing its viewport.
                Box(Modifier.matchParentSize().zIndex(if (imeShown && face.turn.value == 1f) -1f else 0f)) {
                    PondLayer(pond,!face.busy && face.turn.value==1f,!face.busy && face.turn.value==0f,
                        active && !imeShown,heroRootRect,rootViewportRect,resolvedHeroPlan,::togglePond,
                        { if(active) showOriginalViewer=true }, resultFixed=pendingState,
                        onResultBack=if (pendingState) ({ requestExit(PendingExitAction.BACK) }) else null)
                }
                if (!waiting && !pendingState && !selectorVisible && !showOriginalViewer) {
                    com.yujian.ai.ui.recognition.v3.ResultControls04(
                        modifier = Modifier.align(Alignment.TopCenter).rfRow(clock,1),
                        top = safeInsets.top, enabled = mayTurn, turnReady = turnReady,
                        showingRealm = face.turn.value >= .5f,
                        onBack = { requestExit(PendingExitAction.BACK) },
                        onTurn = { if (mayTurn) togglePond() },
                        onOriginal = { if (mayTurn) { pond.cancelTap(); showOriginalViewer = true } })
                } else if (!waiting && !selectorVisible && turnReady && !showOriginalViewer && !saveBusy) {
                    TextButton(
                        enabled = mayTurn,
                        border = androidx.compose.foundation.BorderStroke(1.dp, androidx.compose.ui.graphics.Color(0xB8FFFFFF)),
                            modifier = Modifier.align(Alignment.TopEnd).rfRow(clock,1).padding(top = if (com.yujian.ai.ui.recognition.v3.PageMatte.enabled) safeInsets.top + 8.dp else 72.dp, end = if (pendingState) 16.dp else 66.dp),
                        colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                            containerColor = androidx.compose.ui.graphics.Color(0x99063542),
                            contentColor = androidx.compose.ui.graphics.Color.White),
                        onClick = { togglePond() },
                    ) { Text(if (com.yujian.ai.ui.recognition.v3.PageMatte.enabled) {
                        if (face.turn.value == 0f) "鱼境 ⇄" else "原照 ⇄"
                    } else if (face.turn.value == 0f) "看鱼境" else "看原图") }
                }
                if (lightNotice != null && active && safeInlineErrorMessage == null && locationError == null &&
                !discardConfirmationVisible) {
                RfNotice(requireNotNull(lightNotice),{lightNotice=null},Modifier.align(Alignment.TopCenter).padding(top=96.dp))
            } else if (lightNotice != null && (discardConfirmationVisible || selectorVisible || saveBusy)) {
                LaunchedEffect(lightNotice) { lightNotice=null }
            }
            if (showOriginalViewer) {
                    com.yujian.ai.ui.recognition.v3.FullScreenOriginalPhotoViewer(
                        bitmap = heroImageBitmap,
                        realm = resultMaster?.takeIf { face.turn.value == 1f },
                        contentDescription = "$selectedName 原照",
                        onDismiss = { showOriginalViewer = false },
                    )
                }
            }
        } else RecognitionResultScreenContent(
            model = RecognitionResultScreenContentModel(
                title = if (resultHandoffMotionActive && !resultSceneHandoffAccepted && !resultInteractionsEnabled) "识别中" else "识别结果",
                backEnabled = !saving && !saveRequested,
                safeInsets = safeInsets,
                resultPageScrollable = resultPageScrollable,
                resultContentAlpha = resultContentAlpha,
                heroBitmap = heroImageBitmap,
                heroImageId = image?.imageId,
                heroSpeciesName = prediction?.top1?.speciesName,
                heroBoundingBox = bbox,
                heroPrimaryAmbiguous = primaryFishAmbiguous,
                heroWidthDp = geometry.heroWidthDp,
                heroHeightDp = geometry.heroHeightDp,
                heroEvidenceFirst = uiState == RecognitionUiState.ERROR_NO_FISH ||
                    uiState == RecognitionUiState.ERROR_IMAGE_QUALITY,
                revealFrameState = revealFrameState,
                sharedPhotoGeometryReady = photoTransitionGeometry != null && revealPresentationReady,
                holdPhotoUntilReady = heroSnapshot?.renderReady == false,
                decisionContent = RecognitionResultDecisionContentModel(
                    uiState = uiState,
                    resultDisplayMode = if (directStaticResult) {
                        com.yujian.ai.ui.screens.RecognitionResultDisplayMode.DIRECT_STATIC_RESULT
                    } else {
                        com.yujian.ai.ui.screens.RecognitionResultDisplayMode.FULL_REVEAL
                    },
                    geometry = geometry,
                    adaptiveProfile = adaptiveProfile,
                    candidateFontScale = candidateFontScale,
                    revealFrameState = revealFrameState,
                    resultInteractionsEnabled = resultInteractionsEnabled,
                    directResultReady = directResultReady,
                    revealAlreadyPlayed = revealAlreadyPlayed,
                    revealHandoff = revealHandoff,
                    resultSceneIdentity = resultSceneIdentity,
                    prediction = prediction,
                    resultSnapshot = resultSnapshot,
                    glyphReadinessState = glyphReadinessState,
                    nativeNameFallbackActive = revealRuntime.nativeNameFallbackActive,
                    diagnosticPlaybackController = diagnosticPlaybackController,
                    selectedKey = selectedKey,
                    selectedName = selectedName,
                    selectedScientificName = selectedScientificName,
                    resultInfoAlpha = resultInfoAlpha,
                    resultInfoTranslationY = resultInfoTranslationY,
                    resultInfoDrawPassSequence = resultInfoDrawPassSequence,
                    externalGlyphRuntimeOwnsName = externalGlyphRuntimeOwnsName,
                    diagnosticFrame = diagnosticFrame,
                    resultSceneHandoffAccepted = resultSceneHandoffAccepted,
                    resultGeometryReady = resultGeometryReady,
                    resultInfoLayoutReady = resultInfoLayoutReady,
                    resultInfoEntranceProgress = resultInfoEntranceProgress,
                    resultInfoProgressBucket = resultInfoProgressBucket,
                    resultInfoRenderReceipt = resultInfoRenderReceipt,
                    resultGeometryVersion = resultGeometryVersion,
                    resultInfoReceiptInFlight = resultInfoReceiptInFlight,
                    directResultFormDrawReceiptInFlight = remember(revealHandoff?.key) {
                        AtomicBoolean(resultSnapshot?.directResultFormDrawReceipt != null)
                    },
                    resultFrameHandler = resultFrameHandler,
                    recognitionEvidenceRecorder = recognitionEvidenceRecorder,
                    onDirectResultFormDrawn = onDirectResultFormDrawn,
                    lengthText = lengthText,
                    weightText = weightText,
                    locationText = locationText,
                    resolvingLocation = resolvingLocation,
                    storyText = storyText,
                    safeInlineErrorMessage = safeInlineErrorMessage,
                    inlineErrorActionLabel = inlineErrorActionLabel,
                    inlineErrorAction = inlineErrorAction,
                    saveBusy = saveBusy,
                    activeLoadingDestination = activeLoadingDestination,
                    compactResultActions = compactResultActions,
                    candidates = candidates,
                    speciesImages = speciesImages,
                ),
                opticalLayer = RecognitionResultOpticalLayerModel(
                    image = image,
                    diagnosticFrame = diagnosticFrame,
                    sceneFrameOverrideForTest = sceneFrameOverrideForTest,
                    photoTransitionGeometry = photoTransitionGeometry,
                    fallbackReturnPathSegments = revealRuntime.fallbackReturnPathSegments,
                    presentedHandoff = presentedHandoff,
                    revealFrameState = revealFrameState,
                    revealMotionPolicy = revealMotionPolicy,
                    resultSceneIdentity = resultSceneIdentity,
                    revealGeometry = revealGeometry,
                    diagnosticPlaybackController = diagnosticPlaybackController,
                    recognitionEvidenceRecorder = recognitionEvidenceRecorder,
                    revealPresentationReady = revealPresentationReady,
                    heroRenderReady = heroSnapshot?.renderReady == true,
                    diagnosticUiAvailable = diagnosticUiAvailable,
                    diagnosticStage = diagnosticStage,
                    diagnosticReferenceMs = diagnosticReferenceMs,
                    diagnosticPreviewElapsedMs = diagnosticPreviewElapsedMs,
                    diagnosticPreviewCompleted = diagnosticPreviewCompleted,
                    diagnosticPaused = diagnosticPaused,
                    revealStartReady = revealStartReady,
                    diagnosticDisplayMode = diagnosticDisplayMode,
                    visualHandoff = visualHandoff,
                    productionResult = productionResult,
                    revealHandoff = revealHandoff,
                    subjectResult = subjectResult,
                    externalGlyphRuntimeOwnsName = externalGlyphRuntimeOwnsName,
                ),
                evidenceExportEnabled = BuildConfig.DEBUG &&
                    recognitionEvidenceRecorder != null &&
                    ResultAcceptanceSwitches.evidenceExportPanelEnabled(context),
                evidenceExportStatus = evidenceExportStatus,
                evidenceExportError = evidenceExportError,
            ),
            actions = RecognitionResultScreenContentActions(
                onBack = { requestExit(PendingExitAction.BACK) },
                onHeroSnapshot = { bounds, cropRect, ready ->
                    heroSnapshot = RecognitionRevealHeroSnapshot(bounds, cropRect, ready)
                },
                decisionContent = RecognitionResultDecisionContentActions(
                    onTitleBounds = { revealTitleBounds = it },
                    onGlyphReadinessChanged = { glyphReadinessState = it },
                    onNativeNamePresented = { receipt ->
                        val expectedName = com.yujian.ai.ui.recognition.result.resultSpeciesDisplayName(prediction.top1.speciesName)
                        if (receipt.identity == resultSceneIdentity && receipt.speciesKey == prediction.top1.speciesKey &&
                            receipt.speciesName == expectedName && receipt.geometryVersion == resultGeometryVersion
                        ) nativeNameRenderReceipt = receipt
                    },
                    onSelectCandidate = { candidate ->
                        chooseSpecies(candidate.speciesKey,candidate.speciesName,null,false)
                    },
                    onStoryTextChange = {
                        val accepted = com.yujian.ai.ui.recognition.v3.limitStoryText(storyText, it)
                        if (accepted != it) lightNotice = 13
                        storyText = accepted
                    },
                    onFieldChange = { if (it == ResultEditableField.LOCATION) openLocation() else editField = it },
                    onInfoLayoutReady = { resultInfoLayoutReady = it },
                    onInfoRenderReceipt = { resultInfoRenderReceipt = it },
                    onDirectResultFormDrawn = onDirectResultFormDrawn,
                    openSpeciesSelector = ::openSpeciesSelector,
                    save = ::save,
                    requestExit = ::requestExit,
                ),
                opticalLayer = RecognitionResultOpticalLayerActions(
                    setDiagnosticUserPaused = { diagnosticUserPaused = it },
                    setDiagnosticNowMs = { diagnosticNowMs = it },
                    onReturnToProcessing = onDiagnosticReturnToProcessing,
                    onDiagnosticDisplayModeChange = onDiagnosticDisplayModeChange,
                ),
                onExportDiagnostics = {
                    if (evidenceExportStatus != "EXPORTING") {
                        evidenceExportStatus = "EXPORTING"
                        evidenceExportError = null
                        scope.launch {
                            try {
                                val recorder = requireNotNull(recognitionEvidenceRecorder)
                                val exported = RecognitionEvidenceZipExporter.export(
                                    context = context,
                                    recorder = recorder,
                                    stage = "RESULT",
                                )
                                val shareOutcome = RecognitionEvidenceZipExporter.share(context, exported)
                                val kb = (exported.sizeBytes / 1024L).coerceAtLeast(1L)
                                evidenceExportStatus = if (shareOutcome.chooserLaunched) {
                                    "EXPORTED · 导出成功 · ${exported.integrityStatus} · ${kb}KB · ${exported.sha256.take(12)}"
                                } else {
                                    "EXPORTED · 已保存(${shareOutcome.errorReason ?: "NO_SHARE_APP"}) · ${exported.file.name} · ${exported.sha256.take(12)}"
                                }
                                Log.i(
                                    "RecognitionEvidenceExport",
                                    "status=EXPORTED sha256=${exported.sha256} sizeBytes=${exported.sizeBytes} " +
                                        "sourceSha=${exported.sourceSha} integrity=${exported.integrityStatus} " +
                                        "chooserLaunched=${shareOutcome.chooserLaunched} degraded=${exported.degradedReasons}",
                                )
                            } catch (failure: Throwable) {
                                if (failure is kotlinx.coroutines.CancellationException) throw failure
                                evidenceExportStatus = "FAILED"
                                evidenceExportError = failure.message ?: failure.javaClass.simpleName
                                Log.e("RecognitionEvidenceExport", "status=FAILED", failure)
                            }
                        }
                    }
                },
            ),
        )
    }

    if (selectorVisible) {
        // The catalogue is only used by the picker. Keep its allocation off the first result frame.
        val selectorSpecies = remember(prediction, availableSpecies) {
            val localCatalog = DemoData.species.map { fish ->
                FishGuideItem(
                    id = fish.key,
                    nameCn = fish.name,
                    aliases = fish.aliases.split("、").map(String::trim).filter(String::isNotBlank),
                )
            }
            val predictionSpecies = prediction.candidates.map { candidate ->
                FishGuideItem(id = candidate.speciesKey, nameCn = candidate.speciesName)
            }
            (availableSpecies + localCatalog + predictionSpecies).filter { it.id.isNotBlank() }.distinctBy { it.id }
        }
        val recent = remember(placeOwner, selectedKey, previousId) {
            previousId ?: SpeciesR2.previous(context, placeOwner, selectedKey)
        }
        Box(Modifier.fillMaxSize().rfOutgoing(clock, true)) {
            RecognitionSpeciesSelectorScreen(
                species = selectorSpecies,
                selectedSpeciesId = selectedKey,
                selectedName = selectedName,
                recentId = recent,
                entryContext = selectorEntryContext,
                onBack = { if (clock == null) selectorVisible = false },
                onChoose = { item -> chooseSpecies(item.id, item.nameCn, null, true) },
            )
        }
    }

    val activeEditField = editField
    if (activeEditField != null) {
        when (activeEditField) {
            ResultEditableField.LENGTH -> ResultFieldEditorSheet(
                title = "鱼获长度", label = "长度", unit = "cm", value = lengthText,
                keyboardType = KeyboardType.Decimal, validation = { RecognitionResultInputValidation.length(it) },
                onDismiss = { editField = null }, onSave = { editMetric(ResultMetric.LENGTH, it); editField = null },
            )
            ResultEditableField.WEIGHT -> ResultFieldEditorSheet(
                title = "鱼获重量", label = "重量", unit = "kg", value = weightText,
                keyboardType = KeyboardType.Decimal, validation = { RecognitionResultInputValidation.weight(it) },
                onDismiss = { editField = null }, onSave = { editMetric(ResultMetric.WEIGHT, it); editField = null },
            )
            ResultEditableField.LOCATION -> ResultLocationPickerSheet(
                value = locationText,
                resolving = resolvingLocation,
                currentLocationError = locationError,
                onDismiss = ::closeLocation,
                ownerKey = placeOwner,
                fromGallery = fromGallery,
                initial = retainedPlace,
                onRequest = ::requestCurrentLocation,
                unnamedPoint = retryPoint,
                onRetryAddress = { provider ->
                    val point = retryPoint
                    val action = retryAction
                    if (point != null && action != null) resolveCurrentLocation(action, provider, point)
                },
                recentered = previewFix,
                onRecentered = { previewFix = null },
                onSelectPlace = { place ->
                    if (preferences.currentOwnerKey() != placeOwner) return@ResultLocationPickerSheet
                    automaticValue = false
                    retainedPlace = place
                    locationText = place.name.trim()
                    closeLocation()
                },
                onClearLocation = {
                    if (sameLocationDraft()) {
                        retainedPlace = null
                        automaticValue = false
                        locationText = ""
                        closeLocation()
                    }
                },
                onCancelRequest = ::cancelLocation,
            )
        }
    }
    firstUse?.let { filled ->
        LocationFirstUseDialog(filled) { enable ->
            if (firstUse == filled && sameLocationDraft() && enable &&
                LocationPermissionInspector.resolve(context).canLocateNow) {
                preferences.setAutoFillMode(LocationConsent.choice(true), placeOwner)
            }
            firstUse = null
        }
    }
    if (timeVisible) {
        CatchTimeSheet(
            sessionId = "$placeOwner|$draftKey", committed = caughtAt, photoEpoch = photoTime,
            zone = java.util.TimeZone.getDefault(), onDismiss = { timeVisible = false },
            onConfirm = { chosen ->
                if (timeVisible && activeDraftKey == draftKey && preferences.currentOwnerKey() == placeOwner &&
                    !saving && !saveRequested) {
                    val next = if (chosen / 60000 == originalTime / 60000) originalTime else chosen
                    if (next != caughtAt) {
                        caughtAt = next
                        timeRevision++
                    }
                    if (metadataValidationError == context.rfTitle(11)) metadataValidationError = null
                }
                timeVisible = false
            },
        )
    }

    if (discardConfirmationVisible) {
        val risk = FeedbackPolicy.saveRisk(pendingExitAction == PendingExitAction.RETAKE,!saveError.isNullOrBlank())
        RfConfirm(risk, onStay = {
            discardConfirmationVisible = false
            pendingExitAction = null
        }) {
            discardConfirmationVisible = false
            pendingExitAction = null
            if (risk == Risk.Retake) onRetry() else onBack()
        }
    }


}

internal class SaveQueue {
    val state = mutableStateOf<RecognitionSaveDestination?>(null)
    fun offer(destination: RecognitionSaveDestination): Boolean {
        if (state.value != null) return false
        state.value = destination
        return true
    }
    fun consume(): RecognitionSaveDestination? = state.value.also { state.value = null }
}

internal fun appendResultSpeech(previous: String, words: String?): String =
    if (words.isNullOrBlank()) previous else (previous + words).takeUnicodeCodePoints(300)

internal fun resultRealmReady(
    enabled: Boolean, hasScene: Boolean, actual: com.yujian.ai.ui.recognition.v3.ScanOwner?,
    expected: com.yujian.ai.ui.recognition.v3.ScanOwner,
) = enabled && hasScene && actual == expected && expected.attempt.isNotBlank()
