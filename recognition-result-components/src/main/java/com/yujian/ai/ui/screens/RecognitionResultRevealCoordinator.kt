package com.yujian.ai.ui.screens

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.dp
import com.yujian.ai.ai.FishInputStatus
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.imagery.FishBoxCoordinateSpace
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.recognition.diagnostics.PhotoGeometryFingerprint
import com.yujian.ai.ui.recognition.diagnostics.RecognitionSessionEvidenceRecorder
import com.yujian.ai.ui.recognition.diagnostics.recognitionEvidenceWindow
import com.yujian.ai.ui.recognition.reveal.OpticalResidueStatus
import com.yujian.ai.ui.recognition.reveal.RecognitionGeometryTrustState
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionNativeNameRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionBusinessResultStableReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionBusinessResultStableContract
import com.yujian.ai.ui.recognition.reveal.RecognitionNamePresentationMode
import com.yujian.ai.ui.recognition.reveal.RecognitionResultDeliveryOutcome
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealClock
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealEligibility
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealFrame
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealGeometry
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealGeometryResolution
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealGeometryResolver
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHandoff
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealCubicPath
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealHeroSnapshot
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealMotionPolicy
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealPhotoGeometry
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealReturnPathProjector
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealPolicy
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealWindowRect
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffContract
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.RecognitionResultGeometryReadiness
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_CONSUMER
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultInfoRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderContract
import com.yujian.ai.ui.recognition.reveal.RecognitionDirectResultDeliveryContract
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import com.yujian.ai.ui.recognition.reveal.ResultSceneStableStatus
import com.yujian.ai.ui.recognition.reveal.ResultStableReadiness
import com.yujian.ai.ui.waterlight.core.DIAGNOSTIC_STEP_DURATION_MS
import com.yujian.ai.ui.waterlight.core.RecognitionProgressDisplayMode
import com.yujian.ai.ui.waterlight.core.RecognitionSceneCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionSceneFrame
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.SceneGeometryState
import com.yujian.ai.ui.waterlight.core.SceneMotionCoordinator
import com.yujian.ai.ui.waterlight.core.ScenePlaybackMode
import com.yujian.ai.ui.waterlight.core.WaterLightGeometryVersion
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private const val RESULT_INFO_ENTRANCE_DURATION_MS = 450f
/**
 * How long Result waits for the scene playback overlay to actually present a frame before it
 * delivers its own first screen through the native-name path. Software renderers mount the
 * overlay but never tick it (stageProgress 0.0 / stageElapsedMs 0), so without this ceiling the
 * Result title stays on "识别中" indefinitely.
 */
private const val DEGRADED_NATIVE_DELIVERY_TIMEOUT_MS = 2_500L
/** Fingerprint namespace of the Result Hero host; Processing uses its own. */
const val RESULT_GEOMETRY_NAMESPACE = "RESULT_HERO"


data class RecognitionResultRevealCoordinatorInput(
    val image: SelectedImage?,
    val prediction: RecognitionPrediction,
    val productionResult: ProductionRecognitionResult?,
    val uiState: RecognitionUiState,
    val revealHandoff: RecognitionRevealHandoff?,
    val resultSnapshot: com.yujian.ai.ui.recognition.reveal.RecognitionResultSnapshot?,
    val directResultMode: Boolean,
    val initialResultHandoffEventSequence: Long,
    val initialResultHandoffEventTimestampMs: Long,
    val onResultHandoffEvent: (RecognitionResultHandoffEvent) -> RecognitionResultHandoffReceipt,
    val evidenceRecorder: RecognitionSessionEvidenceRecorder?,
    val sceneFrameOverrideForTest: RecognitionSceneFrame?,
    val revealAlreadyPlayed: Boolean,
    val onClaimReveal: (RecognitionRevealKey) -> Boolean,
    val onRevealFinished: (RecognitionRevealKey) -> Unit,
    val diagnosticPlaybackController: SceneMotionCoordinator?,
    val diagnosticDisplayMode: RecognitionProgressDisplayMode,
    val onDiagnosticDisplayModeChange: (RecognitionProgressDisplayMode) -> Unit,
    val revealMotionPolicy: RecognitionRevealMotionPolicy,
    val revealGeometryResolutionObserver: ((RecognitionRevealGeometryResolution?) -> Unit)?,
    val onPlaybackStart: (RecognitionRevealKey) -> Boolean,
    val onPlaybackProgress: (RecognitionRevealKey, RecognitionSceneStage, Float) -> Unit,
    val onPlaybackInterrupted: (RecognitionRevealKey) -> Unit,
    val rootBounds: RecognitionRevealWindowRect?,
    val heroSnapshot: RecognitionRevealHeroSnapshot?,
    val revealTitleBounds: RecognitionRevealWindowRect?,
    val resultInfoLayoutReady: Boolean,
    val resultInfoEntranceStartedAtUptimeMs: Long?,
    val resultInfoRenderReceipt: RecognitionResultInfoRenderReceipt?,
    val resultStableRenderReceipt: RecognitionResultStableRenderReceipt?,
    val resultFirstPresentedAtMs: Long?,
    val revealStartAllowed: Boolean,
    val onRevealStartAllowed: (Boolean) -> Unit,
    val diagnosticNowMs: Long,
    val glyphReadinessState: RecognitionGlyphReadiness,
    val nativeNameFallbackActive: Boolean = false,
    val nativeNameRenderReceipt: RecognitionNativeNameRenderReceipt? = null,
    val businessStableRenderReceipt: RecognitionBusinessResultStableReceipt? = null,
    val selectedSpeciesKey: String,
    val selectedSpeciesName: String,
    val onGlyphReadinessChanged: (RecognitionGlyphReadiness) -> Unit,
    val onDiagnosticNowMs: (Long) -> Unit,
    val onResultInfoEntranceStarted: (Long) -> Unit,
    val onResultHostGeometryState: (ready: Boolean, failureCode: String?) -> Unit,
    /**
     * Names the host that authored [resultGeometryVersion].
     *
     * Processing and Result compute their fingerprints from different transforms, so the two
     * numbers live in different namespaces. Reporting which one produced a value is what makes an
     * apparent "geometry jump" diagnosable instead of a bare hash pair.
     */
    val onResultGeometryNamespace: ((String, Long) -> Unit)? = null,
)

data class RecognitionResultRevealCoordinatorState(
    val bbox: FishPhotoBoundingBox?,
    val primaryFishAmbiguous: Boolean,
    val photoTransitionGeometry: RecognitionRevealPhotoGeometry?,
    val fallbackReturnPathSegments: List<RecognitionRevealCubicPath>,
    val revealGeometry: RecognitionRevealGeometry?,
    val visualHandoff: RecognitionRevealHandoff?,
    val revealPhotoIdentityMatches: Boolean,
    val revealStartReady: Boolean,
    val resultGeometryReady: Boolean,
    val diagnosticUiAvailable: Boolean,
    val resultSceneIdentity: RecognitionSceneIdentity,
    val resultSceneStage: RecognitionSceneStage,
    val resultGeometryVersion: Long,
    val resultHandoffEventSequence: Long,
    val glyphReadinessState: RecognitionGlyphReadiness,
    val nativeNameFallbackActive: Boolean,
    val diagnosticReferenceMs: Long?,
    val diagnosticPreviewElapsedMs: Long,
    val diagnosticPreviewCompleted: Boolean,
    val diagnosticPaused: Boolean,
    val diagnosticFrame: RecognitionSceneFrame?,
    val latestEvidenceResultFrame: State<RecognitionSceneFrame?>,
    val diagnosticStage: RecognitionSceneStage,
    val resultHandoffMotionActive: Boolean,
    val resultSceneHandoffAccepted: Boolean,
    val resultInteractionsEnabled: Boolean,
    val resultContentAlpha: Float,
    val resultInfoEntranceProgress: Float,
    val resultInfoAlpha: Float,
    val resultInfoTranslationY: androidx.compose.ui.unit.Dp,
    val revealPresentationReady: Boolean,
    val presentedHandoff: RecognitionRevealHandoff?,
    val revealFrameState: State<RecognitionRevealFrame>,
    val opticalResidueStatus: OpticalResidueStatus?,
    val resultSceneStableStatus: ResultSceneStableStatus?,
    val directResultReady: Boolean,
)

@Composable
fun RecognitionResultRevealCoordinator(
    input: RecognitionResultRevealCoordinatorInput,
): RecognitionResultRevealCoordinatorState {
    val image = input.image
    val prediction = input.prediction
    val productionResult = input.productionResult
    val uiState = input.uiState
    val revealHandoff = input.revealHandoff
    val resultSnapshot = input.resultSnapshot
    val directResultMode = input.directResultMode
    val initialResultHandoffEventSequence = input.initialResultHandoffEventSequence
    val initialResultHandoffEventTimestampMs = input.initialResultHandoffEventTimestampMs
    val onResultHandoffEvent = input.onResultHandoffEvent
    val recognitionEvidenceRecorder = input.evidenceRecorder
    val sceneFrameOverrideForTest = input.sceneFrameOverrideForTest
    val revealAlreadyPlayed = input.revealAlreadyPlayed
    val onClaimReveal = input.onClaimReveal
    val onRevealFinished = input.onRevealFinished
    val diagnosticPlaybackController = input.diagnosticPlaybackController
    val diagnosticDisplayMode = input.diagnosticDisplayMode
    val onDiagnosticDisplayModeChange = input.onDiagnosticDisplayModeChange
    val revealMotionPolicy = input.revealMotionPolicy
    val revealGeometryResolutionObserver = input.revealGeometryResolutionObserver
    val onPlaybackStart = input.onPlaybackStart
    val onPlaybackProgress = input.onPlaybackProgress
    val onPlaybackInterrupted = input.onPlaybackInterrupted
    val rootBounds = input.rootBounds
    val heroSnapshot = input.heroSnapshot
    val revealTitleBounds = input.revealTitleBounds
    val resultInfoLayoutReady = input.resultInfoLayoutReady
    val resultInfoEntranceStartedAtUptimeMs = input.resultInfoEntranceStartedAtUptimeMs
    val resultInfoRenderReceipt = input.resultInfoRenderReceipt
    val resultStableRenderReceipt = input.resultStableRenderReceipt
    val resultFirstPresentedAtMs = input.resultFirstPresentedAtMs
    val revealStartAllowed = input.revealStartAllowed
    val diagnosticNowMs = input.diagnosticNowMs
    val glyphReadinessState = input.glyphReadinessState
    val nativeNameFallbackActive = input.nativeNameFallbackActive
    val nativeNameRenderReceipt = input.nativeNameRenderReceipt
    val businessStableRenderReceipt = input.businessStableRenderReceipt
    val selectedKey = input.selectedSpeciesKey
    val selectedName = input.selectedSpeciesName
    val onResultInfoEntranceStarted = input.onResultInfoEntranceStarted

    val resultAssessment = productionResult?.assessment
    val bbox = resultAssessment?.primary?.let { detection ->
        FishPhotoBoundingBox(
            box = detection.box,
            confidence = detection.confidence,
            coordinateSpace = FishBoxCoordinateSpace.DISPLAY_ORIENTED,
            version = "${productionResult?.detectorRun?.modelVersion.orEmpty()}-${resultAssessment.status.wireName}",
        )
    }
    val primaryFishAmbiguous = resultAssessment?.let {
        it.status == FishInputStatus.MULTIPLE_FISH || it.strongDetections.size > 1
    } == true
    val decisionHandoff = when (revealHandoff?.revealDecision) {
        RecognitionRevealDecisionState.FISH_FOCUS_READY -> revealHandoff
        RecognitionRevealDecisionState.ORB_ONLY_READY -> revealHandoff?.let { handoff ->
            if (handoff.eligibility == RecognitionRevealEligibility.FULL_REVEAL) {
                handoff.copy(eligibility = RecognitionRevealEligibility.TITLE_FADE_ONLY)
            } else handoff
        }
        null -> revealHandoff
        else -> null
    }

    val photoTransitionGeometry = remember(
        decisionHandoff,
        heroSnapshot?.boundsInWindow,
        heroSnapshot?.cropRect,
        rootBounds,
    ) {
        when {
            decisionHandoff == null || rootBounds == null -> null
            heroSnapshot == null || !heroSnapshot.renderReady -> RecognitionRevealGeometryResolver.resolveProcessingOnly(
                decisionHandoff, requireNotNull(rootBounds),
            )
            else -> RecognitionRevealGeometryResolver.resolvePhoto(
                handoff = decisionHandoff,
                hero = requireNotNull(heroSnapshot),
                rootBoundsInWindow = requireNotNull(rootBounds),
            )
        }
    }
    val revealGeometryResolution = remember(
        decisionHandoff,
        heroSnapshot?.boundsInWindow,
        heroSnapshot?.cropRect,
        revealTitleBounds,
        rootBounds,
    ) {
        if (decisionHandoff == null) null
        else when {
            rootBounds == null -> RecognitionRevealGeometryResolution(null, "LAYOUT_ROOT_PENDING")
            heroSnapshot == null -> RecognitionRevealGeometryResolution(null, "LAYOUT_HERO_PENDING")
            revealTitleBounds == null -> RecognitionRevealGeometryResolution(null, "LAYOUT_TITLE_PENDING")
            else -> {
                val root = requireNotNull(rootBounds)
                val hero = requireNotNull(heroSnapshot)
                val title = requireNotNull(revealTitleBounds)
                val primary = RecognitionRevealGeometryResolver.resolveDetailed(decisionHandoff, hero, title, root)
                val hasTrustedContour = primary.geometry?.sourceContourPath?.isEmpty() == false
                if (decisionHandoff.eligibility == RecognitionRevealEligibility.FULL_REVEAL && !hasTrustedContour) {
                    val degraded = RecognitionRevealGeometryResolver.resolveDetailed(
                        handoff = decisionHandoff.copy(eligibility = RecognitionRevealEligibility.TITLE_FADE_ONLY),
                        hero = hero,
                        titleBoundsInWindow = title,
                        rootBoundsInWindow = root,
                    )
                    if (degraded.geometry != null) degraded.copy(
                        failureReason = "FULL_REVEAL_DEGRADED:${primary.failureReason ?: "TRUSTED_CONTOUR_EMPTY"}",
                    ) else primary.copy(
                        failureReason = "FULL_REVEAL_DEGRADED:${primary.failureReason ?: "TRUSTED_CONTOUR_EMPTY"};" +
                            "TITLE_ONLY:${degraded.failureReason}",
                    )
                } else primary
            }
        }
    }
    val revealGeometry = revealGeometryResolution?.geometry
    SideEffect {
        if (revealHandoff != null) {
            revealGeometryResolutionObserver?.invoke(revealGeometryResolution)
        }
    }
    val visualHandoff = decisionHandoff
    val fallbackReturnPathSegments = remember(visualHandoff, rootBounds) {
        val handoff = visualHandoff ?: return@remember emptyList()
        val root = rootBounds ?: return@remember emptyList()
        when {
            handoff.eligibility == RecognitionRevealEligibility.FULL_REVEAL -> {
                val snapshot = handoff.fishPathSnapshot ?: return@remember emptyList()
                RecognitionRevealReturnPathProjector.project(handoff, snapshot, root)?.segments.orEmpty()
            }
            handoff.revealDecision == RecognitionRevealDecisionState.ORB_ONLY_READY -> {
                val snapshot = handoff.orbOnlyReturnPathSnapshot ?: return@remember emptyList()
                RecognitionRevealReturnPathProjector.projectOrbOnly(handoff, snapshot, root)
                    ?.let(::listOf).orEmpty()
            }
            else -> emptyList()
        }
    }
    val revealPhotoIdentityMatches = revealHandoff != null && image != null &&
        image.imageId == revealHandoff.imageId &&
        image.bitmap.width == revealHandoff.normalizedSourceWidth &&
        image.bitmap.height == revealHandoff.normalizedSourceHeight &&
        image.photoSha256.isNotBlank() &&
        revealHandoff.photoSourceIdentity.endsWith("|sha256=${image.photoSha256}") &&
        prediction.top1.speciesKey == revealHandoff.resultIdentity
    val revealStartReady = RecognitionRevealPolicy.canStartOnFirstResultFrame(
        eligibility = visualHandoff?.eligibility ?: RecognitionRevealEligibility.STATIC_RESULT,
        photoIdentityMatches = revealPhotoIdentityMatches,
        photoGeometryReady = photoTransitionGeometry != null,
        heroReady = heroSnapshot?.renderReady == true,
        titleBoundsReady = revealTitleBounds?.isValid() == true,
        revealGeometryReady = revealGeometry != null,
        reduceMotion = revealMotionPolicy.reduceMotion,
    )
    val resultGeometryReady = RecognitionResultGeometryReadiness.isReady(
        photoIdentityMatches = revealPhotoIdentityMatches,
        transitionGeometryReady = photoTransitionGeometry != null,
        heroBoundsReady = heroSnapshot?.boundsInWindow?.isValid() == true,
        titleBoundsReady = revealTitleBounds?.isValid() == true,
        revealGeometryReady = revealGeometry != null,
    )
    val diagnosticUiAvailable = false
    val diagnosticManualActive = diagnosticUiAvailable &&
        diagnosticPlaybackController?.mode == ScenePlaybackMode.MANUAL
    val resultSceneIdentity = remember(visualHandoff?.key, image?.imageId, image?.photoIdentity) {
        RecognitionSceneIdentity(
            sessionId = visualHandoff?.key?.recognitionSessionId.orEmpty(),
            attemptId = visualHandoff?.key?.recognitionAttemptId.orEmpty(),
            imageId = image?.imageId.orEmpty(),
            photoSha256 = image?.photoSha256,
            photoContentVersion = image?.photoIdentity?.photoContentVersion ?: 0L,
            photoIdentity = image?.photoIdentity,
        )
    }
    val resultSceneStage = sceneFrameOverrideForTest?.stage
        ?: diagnosticPlaybackController?.currentStage
        ?: RecognitionSceneStage.PHOTO_STABLE
    val resultHostBounds = if (resultSceneStage == RecognitionSceneStage.RESIDUE_SETTLE) {
        photoTransitionGeometry?.heroPhotoClip
    } else photoTransitionGeometry?.processingPhotoClip
    val resultGeometryVersion = photoTransitionGeometry?.heroSourceTransform?.let { transform ->
        val base = WaterLightGeometryVersion.of(transform)
        resultHostBounds?.let { WaterLightGeometryVersion.withHostBounds(base, it.left, it.top, it.right, it.bottom) } ?: base
    } ?: 0L
    val resultGeometryVersions = remember(photoTransitionGeometry) {
        val photoGeometry = photoTransitionGeometry
        val base = photoGeometry?.heroSourceTransform?.let(WaterLightGeometryVersion::of)
        if (photoGeometry == null || base == null) emptySet() else buildSet {
            photoGeometry.processingPhotoClip.let { bounds ->
                add(WaterLightGeometryVersion.withHostBounds(base, bounds.left, bounds.top, bounds.right, bounds.bottom))
            }
            photoGeometry.heroPhotoClip.let { bounds ->
                add(WaterLightGeometryVersion.withHostBounds(base, bounds.left, bounds.top, bounds.right, bounds.bottom))
            }
        }
    }
    var resultHandoffEventSequence by remember(revealHandoff?.key) {
        mutableLongStateOf(initialResultHandoffEventSequence)
    }
    val latestResultGeometryNamespace = rememberUpdatedState(input.onResultGeometryNamespace)
    val resultGeometryTransform = photoTransitionGeometry?.heroSourceTransform
    LaunchedEffect(revealHandoff?.key, resultGeometryVersion, resultGeometryTransform, recognitionEvidenceRecorder) {
        val transform = resultGeometryTransform
        val recorder = recognitionEvidenceRecorder
        if (resultGeometryVersion > 0L && transform != null && recorder != null) {
            latestResultGeometryNamespace.value?.invoke(RESULT_GEOMETRY_NAMESPACE, resultGeometryVersion)
            recorder.recordPhotoGeometryChange(
                source = "RESULT_HERO_TRANSFORM",
                stage = resultSceneStage,
                sceneElapsedMs = 0L,
                previous = null,
                next = PhotoGeometryFingerprint.ofResult(resultGeometryVersion, transform),
            )
        }
    }
    var resultHandoffEventTimestampMs by remember(revealHandoff?.key) {
        mutableLongStateOf(initialResultHandoffEventTimestampMs)
    }
    val latestResultHandoffEvent = rememberUpdatedState(onResultHandoffEvent)
    val latestResultHandoffFinished = rememberUpdatedState(onRevealFinished)
    val latestPlaybackProgress = rememberUpdatedState(onPlaybackProgress)
    fun emitResultHandoffMilestone(
        substage: ResultHandoffSubstage,
        frame: RecognitionSceneFrame,
        progress: Float,
        infoRenderReceipt: RecognitionResultInfoRenderReceipt? = null,
        stableRenderReceipt: RecognitionResultStableRenderReceipt? = null,
        businessStableReceipt: RecognitionBusinessResultStableReceipt? = null,
    ): RecognitionResultHandoffReceipt {
        val handoff = visualHandoff ?: return RecognitionResultHandoffReceipt(false, "HANDOFF_MISSING")
        val path = handoff.fishPathSnapshot
        val eventSequence = resultHandoffEventSequence + 1L
        val eventTimestampMs = maxOf(SystemClock.uptimeMillis(), resultHandoffEventTimestampMs + 1L)
        val sourceTargetFeedback = when (substage) {
            ResultHandoffSubstage.NAME_STABLE -> if (nativeNameFallbackActive) {
                Triple("CLASSIFIER_NATIVE_TEXT", "RESULT_NAME", "NATIVE_NAME_PRESENTED")
            } else Triple("GLYPH", "RESULT_NAME", "NAME_STABLE")
            ResultHandoffSubstage.PHOTO_SETTLE -> Triple("PROCESSING_PHOTO", "RESULT_HERO", "PHOTO_SETTLE")
            ResultHandoffSubstage.RESULT_SCENE_HANDOFF -> Triple("PHOTO_SETTLED_RESULT", "RESULT_SCENE", "RESULT_CONTENT_COMMITTED")
            ResultHandoffSubstage.RESULT_INFO_ARRIVAL -> Triple("RESULT_SNAPSHOT", "RESULT_INFO_LAYOUT", "INFO_ARRIVAL")
            ResultHandoffSubstage.RESULT_SCENE_STABLE -> Triple("RESULT_HOST", "RESULT_SCENE", "SCENE_STABLE")
        }
        val resultNameMode = if (nativeNameFallbackActive ||
            resultSnapshot?.handoffState?.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT
        ) RecognitionNamePresentationMode.NATIVE_TEXT else RecognitionNamePresentationMode.GLYPH
        val eventGlyphReadiness = if (substage == ResultHandoffSubstage.NAME_STABLE) {
            glyphReadinessState.copy(nameStable = true)
        } else glyphReadinessState
        val event = RecognitionResultHandoffEvent(
            identity = resultSceneIdentity,
            maskSha256 = path?.maskSha256,
            maskVersion = path?.maskVersion,
            geometryVersion = frame.geometryVersion,
            pathId = path?.returnPathId,
            pathGeometryVersion = path?.geometryVersion,
            pStarNormalizedSource = path?.pStarNormalizedSource,
            pathSegments = path?.returnPathSegments.orEmpty(),
            stage = frame.stage,
            substage = substage,
            eventSequence = eventSequence,
            monotonicTimestampMs = eventTimestampMs,
            eventProducer = RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER,
            eventConsumer = RECOGNITION_RESULT_HANDOFF_EVENT_CONSUMER,
            source = sourceTargetFeedback.first,
            target = sourceTargetFeedback.second,
            feedback = sourceTargetFeedback.third,
            progress = progress.coerceIn(0f, 1f),
            renderStatus = "READY",
            resultIdentity = resultSnapshot?.glyphSpeciesKey ?: prediction.top1.speciesKey,
            glyphReadiness = eventGlyphReadiness.takeUnless { resultNameMode == RecognitionNamePresentationMode.NATIVE_TEXT },
            namePresentationMode = resultNameMode,
            degradationReason = if (resultNameMode == RecognitionNamePresentationMode.NATIVE_TEXT) {
                diagnosticPlaybackController?.lastGateFailureCode()
            } else null,
            nativeNameRenderReceipt = if (resultNameMode == RecognitionNamePresentationMode.NATIVE_TEXT) {
                nativeNameRenderReceipt ?: resultSnapshot?.handoffState?.nativeNameRenderReceipt
            } else null,
            resultInfoRenderReceipt = infoRenderReceipt,
            resultStableRenderReceipt = stableRenderReceipt,
            businessStableRenderReceipt = businessStableReceipt,
        )
        resultHandoffEventTimestampMs = eventTimestampMs
        if (resultGeometryReady) {
            diagnosticPlaybackController?.setResultGeometryState(
                SceneGeometryState.READY,
                event.monotonicTimestampMs,
                event.identity,
                resultGeometryVersions,
            )
        }
        val receipt = latestResultHandoffEvent.value(event)
        if (receipt.accepted) {
            resultHandoffEventSequence = eventSequence
            if (substage == ResultHandoffSubstage.NAME_STABLE && resultNameMode == RecognitionNamePresentationMode.GLYPH) {
                input.onGlyphReadinessChanged(eventGlyphReadiness)
            }
            if (substage == ResultHandoffSubstage.RESULT_INFO_ARRIVAL) {
                recognitionEvidenceRecorder?.recordResultInfoEntranceCheckpoint(
                    checkpoint = "RESULT_INFO_ARRIVAL_ACCEPTED",
                    identity = resultSceneIdentity,
                    resultIdentity = event.resultIdentity,
                    stage = frame.stage,
                    stageProgress = frame.stageProgress,
                    entranceProgress = infoRenderReceipt?.renderedProgress ?: progress,
                    geometryVersion = event.geometryVersion,
                    drawPassSequence = infoRenderReceipt?.drawPassSequence,
                    renderStatus = "ACCEPTED",
                )
            }
            Log.i(
                "RecognitionResultHandoff",
                "accepted=true substage=${substage.name} session=${event.identity.sessionId} attempt=${event.identity.attemptId} " +
                    "image=${event.identity.imageId} mask=${event.maskSha256} maskVersion=${event.maskVersion} " +
                    "path=${event.pathId} pathGeometry=${event.pathGeometryVersion} pStar=${event.pStarNormalizedSource} " +
                    "geometry=${event.geometryVersion} sequence=${event.eventSequence} " +
                    "timestamp=${event.monotonicTimestampMs}",
            )
            if (receipt.resultSceneStable || resultNameMode == RecognitionNamePresentationMode.NATIVE_TEXT) {
                latestResultHandoffFinished.value(handoff.key)
            }
        } else {
            Log.i(
                "RecognitionResultHandoff",
                "accepted=false substage=${substage.name} reason=${receipt.rejectionReason} " +
                    "sequence=${event.eventSequence} attempt=${event.identity.attemptId}",
            )
        }
        return receipt
    }
    val diagnosticReferenceMs = diagnosticPlaybackController?.opticalReferenceElapsedMs(diagnosticNowMs)
    val diagnosticPreviewElapsedMs = diagnosticPlaybackController?.previewElapsedMs(diagnosticNowMs) ?: 0L
    val diagnosticPreviewCompleted = diagnosticPlaybackController?.previewCompleted == true
    val diagnosticPaused = diagnosticPlaybackController?.paused == true
    LaunchedEffect(diagnosticPlaybackController, revealHandoff?.key, uiState) {
        val playback = diagnosticPlaybackController ?: return@LaunchedEffect
        if (revealHandoff == null) return@LaunchedEffect
        while (isActive) {
            withFrameNanos { it }
            val now = SystemClock.uptimeMillis()
            playback.currentSceneStage(
                nowMs = now,
                trustedMask = revealHandoff.geometryTrustState == RecognitionGeometryTrustState.TRUSTED_MASK,
                subjectTerminal = revealHandoff.geometryTrustState != RecognitionGeometryTrustState.MISSING,
                successfulRevealAllowed = uiState == RecognitionUiState.RESULT_HIGH,
            )
            input.onDiagnosticNowMs(now)
        }
    }
    val diagnosticFrame = if (diagnosticPlaybackController != null && revealHandoff != null && image != null) {
        diagnosticPlaybackController.currentFrame(resultSceneIdentity, diagnosticNowMs, resultGeometryVersion, revealMotionPolicy.reduceMotion)
    } else null
    val latestEvidenceResultFrame = rememberUpdatedState(diagnosticFrame ?: sceneFrameOverrideForTest)
    val diagnosticStage = diagnosticFrame?.stage ?: diagnosticPlaybackController?.currentStage ?: RecognitionSceneStage.ORB_RETURN
    LaunchedEffect(revealHandoff?.key, diagnosticStage, diagnosticDisplayMode, diagnosticPreviewCompleted, diagnosticUiAvailable) {
        if (diagnosticUiAvailable && diagnosticFrame != null) {
            Log.i(
                "RecognitionReveal",
                "DIAGNOSTIC_PRESENT session=${revealHandoff?.key?.recognitionSessionId.orEmpty()} " +
                    "attempt=${revealHandoff?.key?.recognitionAttemptId.orEmpty()} image=${image?.imageId.orEmpty()} " +
                    "sha256=${image?.photoSha256.orEmpty()} stage=${diagnosticStage.ordinal + 1}/13 name=${diagnosticStage.name} " +
                    "reference_ms=${diagnosticFrame.opticalReferenceElapsedMs} preview_ms=$diagnosticPreviewElapsedMs " +
                    "remaining_ms=${DIAGNOSTIC_STEP_DURATION_MS - diagnosticPreviewElapsedMs} " +
                    "completed=$diagnosticPreviewCompleted paused=$diagnosticPaused " +
                    "geometry_ready=$revealStartReady eligibility=${revealHandoff?.eligibility} " +
                    "mask=${revealHandoff?.geometryTrustState} result=${prediction.top1.speciesKey}",
            )
        }
    }
    fun changeDiagnosticDisplayMode(mode: RecognitionProgressDisplayMode) {
        if (mode == diagnosticDisplayMode) return
        // Switching the two display modes must not seek or restart the shared scene clock.
        onDiagnosticDisplayModeChange(mode)
    }
    var geometryWaitExpired by remember(revealHandoff?.key) { mutableStateOf(false) }
    LaunchedEffect(revealHandoff?.key, resultGeometryReady, visualHandoff?.eligibility) {
        if (visualHandoff?.eligibility in setOf(RecognitionRevealEligibility.FULL_REVEAL, RecognitionRevealEligibility.TITLE_FADE_ONLY) &&
            !resultGeometryReady
        ) {
            delay(350L)
            geometryWaitExpired = true
        }
    }
    val geometryResolutionReason = revealGeometryResolution?.failureReason ?: when {
        !revealPhotoIdentityMatches && revealHandoff != null && image != null -> "PHOTO_IDENTITY_MISMATCH"
        !revealPhotoIdentityMatches -> "PHOTO_IDENTITY_PENDING"
        photoTransitionGeometry == null -> "PHOTO_TRANSITION_GEOMETRY_PENDING"
        revealTitleBounds?.isValid() != true -> "RESULT_TITLE_BOUNDS_PENDING"
        revealGeometry == null -> "REVEAL_GEOMETRY_PENDING"
        else -> null
    }
    val geometryStillMeasuring = geometryResolutionReason in setOf(
        "LAYOUT_ROOT_PENDING", "LAYOUT_HERO_PENDING", "LAYOUT_TITLE_PENDING",
        "PHOTO_IDENTITY_PENDING", "PHOTO_TRANSITION_GEOMETRY_PENDING",
        "RESULT_TITLE_BOUNDS_PENDING", "REVEAL_GEOMETRY_PENDING",
    )
    // 350ms is an advisory threshold only. Keep the shared scene clock held while
    // Compose measures; only an explicit geometry rejection enters static fallback.
    val geometryInvalid = !resultGeometryReady && geometryResolutionReason != null && !geometryStillMeasuring
    LaunchedEffect(revealHandoff?.key, geometryResolutionReason, resultGeometryReady, resultGeometryVersion) {
        if (revealHandoff != null) {
            Log.i(
                "RecognitionResultGeometry",
                "reason=${geometryResolutionReason ?: "NONE"} stage=${resultSceneStage.name} " +
                    "session=${resultSceneIdentity.sessionId} attempt=${resultSceneIdentity.attemptId} " +
                    "image=${resultSceneIdentity.imageId} photoSha=${resultSceneIdentity.photoSha256} " +
                    "maskSha=${visualHandoff?.maskSha256} maskVersion=${visualHandoff?.maskVersion} " +
                    "path=${visualHandoff?.fishPathSnapshot?.returnPathId} geometry=$resultGeometryVersion " +
                    "result=${prediction.top1.speciesKey} ready=$resultGeometryReady " +
                    "photoIdentity=$revealPhotoIdentityMatches transition=${photoTransitionGeometry != null} " +
                    "hero=${heroSnapshot?.renderReady == true} title=${revealTitleBounds?.isValid() == true} " +
                    "reveal=${revealGeometry != null}",
            )
            recognitionEvidenceRecorder?.recordResultGeometryDiagnostic(
                resultSceneIdentity, geometryResolutionReason, resultGeometryReady,
                resultGeometryVersion, visualHandoff?.fishPathSnapshot?.returnPathId,
                visualHandoff?.maskSha256, visualHandoff?.maskVersion ?: -1L,
                prediction.top1.speciesKey,
                mapOf(
                    "photoIdentityMatches" to revealPhotoIdentityMatches,
                    "transitionGeometryReady" to (photoTransitionGeometry != null),
                    "heroRenderReady" to (heroSnapshot?.renderReady == true),
                    "titleBoundsReady" to (revealTitleBounds?.isValid() == true),
                    "revealGeometryReady" to (revealGeometry != null),
                    "stage" to resultSceneStage.name,
                ),
            )
        }
    }
    val validatedSnapshotReady = image != null && resultSnapshot != null &&
        revealHandoff?.key == resultSnapshot.key && resultSnapshot.handoff.key == resultSnapshot.key &&
        RecognitionDirectResultDeliveryContract.isSnapshotReady(
            committed = resultSnapshot.committedPayload,
            dataReady = resultSnapshot.resultDataReady,
            sessionId = resultSnapshot.key.recognitionSessionId,
            attemptId = resultSnapshot.key.recognitionAttemptId,
            imageId = image.imageId,
            photoSha256 = image.photoSha256,
            photoIdentity = image.photoIdentity,
            speciesKey = prediction.top1.speciesKey,
            speciesName = prediction.top1.speciesName,
            navigationStatus = resultSnapshot.handoffState.transactionStatus,
        )
    val directResultReady = directResultMode && validatedSnapshotReady
    val recoveryFormReady = RecognitionResultHandoffContract.mayExposeRecoveryForm(
        snapshotReady = validatedSnapshotReady && revealPhotoIdentityMatches,
        nativeNameTimedOut = diagnosticPlaybackController?.nativeNamePresentationTimedOut() == true,
    )
    LaunchedEffect(recoveryFormReady, revealHandoff?.key) {
        if (recoveryFormReady) {
            input.evidenceRecorder?.recordGateDiagnostic(
                "RESULT_FORM_RECOVERY_EXPOSED",
                mapOf("reason" to "NATIVE_NAME_PRESENTATION_TIMEOUT", "visualCompletion" to false),
            )
        }
    }
    val revealControllerFailed = diagnosticPlaybackController?.isFailed() == true &&
        diagnosticDisplayMode != RecognitionProgressDisplayMode.STEP_DIAGNOSTIC
    // Degraded native delivery: the scene playback overlay can mount but never present a frame on
    // software renderers (stageProgress stays 0.0 / stageElapsedMs 0), which used to trap Result on
    // "识别中" forever. When the native-name path is already the accepted presentation mode, the
    // snapshot carries real data and geometry is ready, Result must expose its first screen on its
    // own instead of waiting on a playback that will never tick. Substage state is left untouched,
    // so this never fakes a scene receipt - it only stops gating the Result UI on it.
    val resultSceneHandoffAccepted = resultSnapshot?.handoffState?.has(ResultHandoffSubstage.RESULT_SCENE_HANDOFF) == true
    val nativeNameModeAccepted = resultSnapshot?.handoffState?.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT
    val degradedNativeDelivery = !resultSceneHandoffAccepted && !revealControllerFailed &&
        resultSnapshot?.resultDataReady == true &&
        resultGeometryReady &&
        resultFirstPresentedAtMs != null &&
        diagnosticNowMs - resultFirstPresentedAtMs >= DEGRADED_NATIVE_DELIVERY_TIMEOUT_MS
    LaunchedEffect(degradedNativeDelivery) {
        Log.i(
            "RecognitionResultHandoff",
            "DEGRADED_NATIVE_DELIVERY accepted=$degradedNativeDelivery acceptedSubstage=$resultSceneHandoffAccepted " +
                "nativeName=$nativeNameModeAccepted dataReady=${resultSnapshot?.resultDataReady} " +
                "geometryReady=$resultGeometryReady firstPresented=${resultFirstPresentedAtMs != null} " +
                "elapsedMs=${resultFirstPresentedAtMs?.let { diagnosticNowMs - it }} " +
                "controllerFailed=$revealControllerFailed",
        )
    }
    val resultHandoffMotionActive = !directResultReady && !revealMotionPolicy.reduceMotion && !revealAlreadyPlayed &&
        !geometryInvalid && !revealControllerFailed && !degradedNativeDelivery &&
        uiState == RecognitionUiState.RESULT_HIGH &&
        visualHandoff?.eligibility in setOf(
            RecognitionRevealEligibility.FULL_REVEAL,
            RecognitionRevealEligibility.TITLE_FADE_ONLY,
        ) && !geometryInvalid
    val degradedResultInfoReady = nativeNameModeAccepted && resultSnapshot?.resultDataReady == true &&
        resultGeometryReady && ResultHandoffSubstage.RESULT_INFO_ARRIVAL in
        (resultSnapshot?.handoffState?.completedSubstages ?: emptySet())
    val resultInteractionsEnabled = recoveryFormReady || degradedResultInfoReady || degradedNativeDelivery ||
        RecognitionDirectResultDeliveryContract.formInteractionsEnabled(
        directResultReady = directResultReady,
        legacyHandoffMotionActive = resultHandoffMotionActive,
        legacyResultSceneStable = resultSnapshot?.resultSceneStable == true,
    )
    // Keep the photo and classifier Glyph in the same visible Result host during stages 10–12.
    // Detail controls remain gated by the accepted 13.4 event.
    val resultContentAlpha = 1f
    val resultInfoArrivalPermitted = RecognitionResultHandoffContract.mayExposeResultInfo(
        resultHandoffMotionActive,
        resultSnapshot?.handoffState?.completedSubstages.orEmpty(),
    )
    val resultInfoEntranceProgress = when {
        recoveryFormReady -> 1f
        !resultInfoArrivalPermitted -> 0f
        !resultHandoffMotionActive -> 1f
        !resultSceneHandoffAccepted || !resultInfoLayoutReady || resultInfoEntranceStartedAtUptimeMs == null -> 0f
        diagnosticFrame?.stage != RecognitionSceneStage.RESIDUE_SETTLE -> 0f
        else -> {
            val start = requireNotNull(resultInfoEntranceStartedAtUptimeMs)
            val t = (diagnosticNowMs - start).coerceAtLeast(0L).toFloat() / RESULT_INFO_ENTRANCE_DURATION_MS
            val clamped = t.coerceIn(0f, 1f)
            clamped * clamped * (3f - 2f * clamped)
        }
    }
    val resultInfoAlpha = if (resultHandoffMotionActive) resultInfoEntranceProgress else 1f
    val resultInfoTranslationY = if (resultHandoffMotionActive) 8.dp * (1f - resultInfoEntranceProgress) else 0.dp
    LaunchedEffect(revealHandoff?.key, resultGeometryReady, geometryInvalid, resultGeometryVersions) {
        val playback = diagnosticPlaybackController ?: return@LaunchedEffect
        if (revealHandoff == null) return@LaunchedEffect
        val state = when {
            resultGeometryReady -> SceneGeometryState.READY
            geometryInvalid -> SceneGeometryState.INVALID
            else -> SceneGeometryState.PENDING
        }
        playback.setResultGeometryState(
            state,
            SystemClock.uptimeMillis(),
            resultSceneIdentity,
            geometryVersions = resultGeometryVersions.takeIf { state == SceneGeometryState.READY }.orEmpty(),
        )
        input.onResultHostGeometryState(
            resultGeometryReady,
            "RESULT_HOST_GEOMETRY_INVALID".takeIf { geometryInvalid },
        )
        input.onDiagnosticNowMs(SystemClock.uptimeMillis())
    }
    DisposableEffect(diagnosticPlaybackController, revealHandoff?.key, resultSceneIdentity) {
        onDispose {
            diagnosticPlaybackController?.setResultGeometryState(
                SceneGeometryState.PENDING,
                SystemClock.uptimeMillis(),
                resultSceneIdentity,
            )
        }
    }
    val latestRevealKey = rememberUpdatedState(revealHandoff?.key)
    val latestImageId = rememberUpdatedState(image?.imageId)
    val latestRevealFinished = rememberUpdatedState(onRevealFinished)
    var revealClaimResolved by remember(revealHandoff?.key) { mutableStateOf(revealAlreadyPlayed) }
    LaunchedEffect(revealHandoff?.key, resultFirstPresentedAtMs, revealStartReady, revealAlreadyPlayed) {
        val key = revealHandoff?.key ?: return@LaunchedEffect
        if (resultFirstPresentedAtMs != null && revealStartReady && !revealAlreadyPlayed && !revealStartAllowed &&
            latestRevealKey.value == key
        ) {
            input.onRevealStartAllowed(onClaimReveal(key) && onPlaybackStart(key))
            revealClaimResolved = true
        }
    }
    val revealPresentationReady = !revealControllerFailed && resultFirstPresentedAtMs != null &&
        photoTransitionGeometry != null &&
        (revealMotionPolicy.reduceMotion || revealStartAllowed || revealAlreadyPlayed)
    // P0-05 probe: names which clause keeps the Result reveal overlay from mounting.
    LaunchedEffect(revealHandoff?.key, revealPresentationReady, revealStartAllowed, revealStartReady) {
        if (revealHandoff == null) return@LaunchedEffect
        while (true) {
            Log.i(
                "RecognitionRevealGate",
                "RESULT_REVEAL_START_GATE controllerFailed=$revealControllerFailed " +
                    "firstPresented=${resultFirstPresentedAtMs != null} " +
                    "photoGeometry=${photoTransitionGeometry != null} startReady=$revealStartReady " +
                    "startAllowed=$revealStartAllowed alreadyPlayed=$revealAlreadyPlayed " +
                    "eligibility=${visualHandoff?.eligibility} " +
                    "uiState=$uiState geometryReady=$resultGeometryReady " +
                    "stage=${diagnosticFrame?.stage} progress=${diagnosticFrame?.stageProgress}",
            )
            kotlinx.coroutines.delay(2_000)
        }
    }
    val revealPending = !revealControllerFailed &&
        visualHandoff?.eligibility in setOf(RecognitionRevealEligibility.FULL_REVEAL, RecognitionRevealEligibility.TITLE_FADE_ONLY) &&
        uiState == RecognitionUiState.RESULT_HIGH && !revealAlreadyPlayed && !geometryInvalid &&
        !(resultFirstPresentedAtMs != null && resultGeometryReady &&
            (revealMotionPolicy.reduceMotion || revealClaimResolved))
    val presentedHandoff = visualHandoff.takeIf { !revealControllerFailed && (revealPresentationReady || revealPending) }
    val frameMotionPolicy = if (revealPending && !revealPresentationReady) revealMotionPolicy.copy(reduceMotion = false) else revealMotionPolicy
    val activeRevealSceneFrame = diagnosticFrame ?: sceneFrameOverrideForTest ?: RecognitionSceneCoordinator.frameForStage(
        identity = resultSceneIdentity,
        sceneElapsedMs = 0L,
        opticalReferenceElapsedMs = 0L,
        geometryVersion = resultGeometryVersion,
        stage = RecognitionSceneStage.PHOTO_STABLE,
        stageElapsedMs = 0L,
        stageProgress = 0f,
        playbackMode = ScenePlaybackMode.AUTO,
        reducedMotion = revealMotionPolicy.reduceMotion,
    )
    val revealFrameState = remember(presentedHandoff, frameMotionPolicy, activeRevealSceneFrame) {
        derivedStateOf {
            RecognitionRevealClock.evaluate(
                scene = activeRevealSceneFrame,
                handoff = presentedHandoff,
                policy = frameMotionPolicy,
            )
        }
    }

    val photoTransformAtTarget = remember(photoTransitionGeometry, revealFrameState.value.photoProgress) {
        val photo = photoTransitionGeometry
        val progress = revealFrameState.value.photoProgress
        val current = photo?.photoMatrix(progress)
        val target = photo?.photoMatrix(1f)
        val clip = photo?.photoClip(progress)
        val expectedClip = photo?.let {
            RecognitionRevealWindowRect(
                it.heroPhotoClip.left - it.rootWindowOrigin.x,
                it.heroPhotoClip.top - it.rootWindowOrigin.y,
                it.heroPhotoClip.right - it.rootWindowOrigin.x,
                it.heroPhotoClip.bottom - it.rootWindowOrigin.y,
            )
        }
        current != null && target != null && clip != null && expectedClip != null &&
            kotlin.math.abs(current.scale - target.scale) < 1f &&
            kotlin.math.abs(current.translationX - target.translationX) < 1f &&
            kotlin.math.abs(current.translationY - target.translationY) < 1f &&
            kotlin.math.abs(clip.left - expectedClip.left) < 1f &&
            kotlin.math.abs(clip.top - expectedClip.top) < 1f &&
            kotlin.math.abs(clip.right - expectedClip.right) < 1f &&
            kotlin.math.abs(clip.bottom - expectedClip.bottom) < 1f
    }
    RecognitionResultHandoffMilestoneEffects(
        state = RecognitionResultHandoffMilestoneState(
            handoffKey = revealHandoff?.key,
            frame = diagnosticFrame,
            resultSnapshot = resultSnapshot,
            resultFirstPresentedAtMs = resultFirstPresentedAtMs,
            resultGeometryReady = resultGeometryReady,
            photoProgress = revealFrameState.value.photoProgress,
            photoTransformAtTarget = photoTransformAtTarget,
            heroRenderReady = heroSnapshot?.renderReady,
            revealTitleReady = revealTitleBounds?.isValid() == true,
            resultInfoLayoutReady = resultInfoLayoutReady,
            resultSceneHandoffAccepted = resultSceneHandoffAccepted,
            resultInfoEntranceStartedAtUptimeMs = resultInfoEntranceStartedAtUptimeMs,
            resultInfoRenderReceipt = resultInfoRenderReceipt,
            eventSequence = resultHandoffEventSequence,
            sceneIdentity = resultSceneIdentity,
            geometryVersion = resultGeometryVersion,
            expectedSpeciesKey = prediction.top1.speciesKey,
            expectedSpeciesName = prediction.top1.speciesName,
            selectedSpeciesKey = selectedKey,
            selectedSpeciesName = selectedName,
            glyphReadiness = glyphReadinessState,
            nativeNameFallbackActive = nativeNameFallbackActive,
            nativeNameRenderReceipt = nativeNameRenderReceipt,
        ),
        diagnosticPlaybackController = diagnosticPlaybackController,
        evidenceRecorder = recognitionEvidenceRecorder,
        onResultInfoEntranceStarted = { startedAtMs ->
            input.onResultInfoEntranceStarted(startedAtMs)
        },
        onEmitMilestone = { substage, frame, progress, infoReceipt, businessReceipt ->
            emitResultHandoffMilestone(
                substage = substage,
                frame = frame,
                progress = progress,
                infoRenderReceipt = infoReceipt,
                businessStableReceipt = businessReceipt,
            )
        },
    )
    val opticalResidueStatus = diagnosticFrame?.let { frame ->
        ResultStableReadiness.evaluateOpticalResidue(
            stage = frame.stage,
            stageEventComplete = frame.stageEventComplete,
            stageProgress = frame.stageProgress,
            afterglowAlpha = revealFrameState.value.afterglowAlpha,
        )
    }
    val resultSceneStableStatus = if (opticalResidueStatus != null) {
        ResultStableReadiness.evaluateResultSceneStable(
            opticalResidue = opticalResidueStatus,
            resultInfoLayoutReady = resultInfoLayoutReady,
            resultGeometryReady = resultGeometryReady,
            photoTransformAtTarget = photoTransformAtTarget,
            heroRenderReady = heroSnapshot?.renderReady == true,
            photoProgress = revealFrameState.value.photoProgress,
            resultInfoEntranceProgress = resultInfoEntranceProgress,
            eventSequenceSynced = resultHandoffEventSequence == (resultSnapshot?.handoffState?.lastEventSequence ?: -1L),
            completedSubstages = resultSnapshot?.handoffState?.completedSubstages ?: emptySet(),
            alreadyStable = resultSnapshot?.resultSceneStable == true,
        )
    } else null
    LaunchedEffect(
        revealHandoff?.key,
        diagnosticFrame?.stage,
        resultStableRenderReceipt,
        businessStableRenderReceipt,
        resultHandoffEventSequence,
        diagnosticPlaybackController?.resultSceneStable,
        resultSnapshot?.resultSceneStable,
        resultSnapshot?.handoffState?.completedSubstages,
    ) {
        val frame = diagnosticFrame ?: return@LaunchedEffect
        val completed = resultSnapshot?.handoffState?.completedSubstages.orEmpty()
        val pendingStable = ResultHandoffSubstage.RESULT_SCENE_STABLE !in completed
        val nativeBusinessRoute = resultSnapshot?.handoffState?.namePresentationMode == RecognitionNamePresentationMode.NATIVE_TEXT
        val businessReceipt = businessStableRenderReceipt
        val nativeBusinessReady = nativeBusinessRoute && RecognitionBusinessResultStableContract.isComplete(
            expectedIdentity = resultSceneIdentity,
            expectedResultIdentity = prediction.top1.speciesKey,
            expectedGeometryVersion = resultGeometryVersion,
            completedPrerequisites = completed,
            receipt = businessReceipt,
        )
        val visualReceipt = resultStableRenderReceipt
        val visualReady = visualReceipt != null && RecognitionResultStableRenderContract.isComplete(
            expectedIdentity = resultSceneIdentity,
            expectedResultIdentity = prediction.top1.speciesKey,
            expectedGeometryVersion = resultGeometryVersion,
            receipt = visualReceipt,
        )
        if (frame.stage == RecognitionSceneStage.RESIDUE_SETTLE && pendingStable &&
            (nativeBusinessReady || (!nativeBusinessRoute && visualReady))
        ) {
            emitResultHandoffMilestone(
                ResultHandoffSubstage.RESULT_SCENE_STABLE,
                frame,
                1f,
                stableRenderReceipt = visualReceipt,
                businessStableReceipt = businessReceipt,
            )
        }
    }
    LaunchedEffect(
        revealHandoff?.key,
        revealStartAllowed,
        diagnosticFrame?.stage,
        diagnosticFrame?.stageProgress?.let { (it * 10f).toInt() },
    ) {
        val key = revealHandoff?.key ?: return@LaunchedEffect
        val frame = diagnosticFrame ?: return@LaunchedEffect
        if (revealStartAllowed) latestPlaybackProgress.value(key, frame.stage, frame.stageProgress)
    }
    DisposableEffect(revealHandoff?.key) {
        val key = revealHandoff?.key
        onDispose { if (key != null) onPlaybackInterrupted(key) }
    }

    return RecognitionResultRevealCoordinatorState(
        bbox = bbox,
        primaryFishAmbiguous = primaryFishAmbiguous,
        photoTransitionGeometry = photoTransitionGeometry,
        fallbackReturnPathSegments = fallbackReturnPathSegments,
        revealGeometry = revealGeometry,
        visualHandoff = visualHandoff,
        revealPhotoIdentityMatches = revealPhotoIdentityMatches,
        revealStartReady = revealStartReady,
        resultGeometryReady = resultGeometryReady,
        diagnosticUiAvailable = diagnosticUiAvailable,
        resultSceneIdentity = resultSceneIdentity,
        resultSceneStage = resultSceneStage,
        resultGeometryVersion = resultGeometryVersion,
        resultHandoffEventSequence = resultHandoffEventSequence,
        glyphReadinessState = glyphReadinessState,
        nativeNameFallbackActive = nativeNameFallbackActive || nativeNameModeAccepted,
        diagnosticReferenceMs = diagnosticReferenceMs,
        diagnosticPreviewElapsedMs = diagnosticPreviewElapsedMs,
        diagnosticPreviewCompleted = diagnosticPreviewCompleted,
        diagnosticPaused = diagnosticPaused,
        diagnosticFrame = diagnosticFrame,
        latestEvidenceResultFrame = latestEvidenceResultFrame,
        diagnosticStage = diagnosticStage,
        resultHandoffMotionActive = resultHandoffMotionActive,
        resultSceneHandoffAccepted = resultSceneHandoffAccepted,
        resultInteractionsEnabled = resultInteractionsEnabled,
        resultContentAlpha = resultContentAlpha,
        resultInfoEntranceProgress = resultInfoEntranceProgress,
        resultInfoAlpha = resultInfoAlpha,
        resultInfoTranslationY = resultInfoTranslationY,
        revealPresentationReady = revealPresentationReady,
        presentedHandoff = presentedHandoff,
        revealFrameState = revealFrameState,
        opticalResidueStatus = opticalResidueStatus,
        resultSceneStableStatus = resultSceneStableStatus,
        directResultReady = directResultReady,
    )
}
