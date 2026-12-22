package com.yujian.ai.ui.recognition.v3

import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.RecognitionProgress
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.identify.RecognitionUiState
import com.yujian.ai.ui.identify.resolveRecognitionResultState
import com.yujian.ai.ui.recognition.reveal.RecognitionV3RevealEvidence
import com.yujian.ai.ui.recognition.realm.FishBodyIntegrityClassifier
import com.yujian.ai.ui.recognition.realm.FishRealmRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val V3_TAG = "YujianV3Reveal"

/** P10 absolute model ceiling for one Attempt (recognize + mask). */
private const val V3_MODEL_DEADLINE_MS = 60_000L
/** Guard so a broken visual clock can never own the screen forever. */
private const val V3_VISUAL_HARD_LIMIT_MS = 12_000L

/**
 * V3.1 production scene: one Attempt, one clock.
 *
 * T0 is the first drawn photo frame; the mask job starts from the Detector's real primary as soon
 * as the pipeline reports it (Classifier keeps running), so segmentation is no longer serialized
 * behind classification. Nothing is drawn before the trusted mask exists; a late mask simply starts
 * scanning on the next frame.
 */
@Composable
fun FishScanRevealScene(
    image: SelectedImage?,
    onBack: () -> Unit,
    recognize: suspend ((RecognitionProgress) -> Unit) -> ProductionRecognitionResult,
    generateSubject: (suspend (SelectedImage, NormalizedFishBox) -> FishSubjectResult)? = null,
    generateSubjectWithConfidence:
        (suspend (SelectedImage, NormalizedFishBox, Float) -> FishSubjectResult)? = null,
    prepareSubject: (suspend (SelectedImage) -> Unit)? = null,
    onFinished: (ProductionRecognitionResult) -> Unit,
    onFailure: (Throwable) -> Unit = {},
    onSubjectGeometry: (FishSubjectResult) -> Unit = {},
    onV3RevealEvidence: (RecognitionV3RevealEvidence) -> Boolean = { false },
    recognitionSessionId: String? = null,
    recognitionAttemptId: String? = null,
) {
    val selected = image
    val appContext = LocalContext.current.applicationContext
    var frame by remember(selected?.imageId) { mutableStateOf(FishScanFrame(FishScanStage.PHOTO_STABLE, 0f)) }
    var assets by remember(selected?.imageId) { mutableStateOf<FishScanRenderAssets?>(null) }
    var speciesName by remember(selected?.imageId) { mutableStateOf<String?>(null) }
    // K02: the water world and the brush face are ready before the first reveal frame.
    var environment by remember { mutableStateOf<ImageBitmap?>(null) }
    // The one fish-realm scene this attempt locked (V3.2 R2 §05). Null = conservative photo path.
    var sceneLocked by remember { mutableStateOf<FishRealmRuntime.LockedScene?>(null) }
    var inkTypeface by remember { mutableStateOf<Typeface?>(null) }
    var shutterImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var inkAsset by remember(selected?.imageId) { mutableStateOf<InkRankAsset?>(null) }
    var shardSamples by remember(selected?.imageId) { mutableStateOf<List<ShutterParticleSample>>(emptyList()) }
    var waveFlecks by remember(selected?.imageId) { mutableStateOf<List<WaveFleck>>(emptyList()) }
    var distanceField by remember(selected?.imageId) { mutableStateOf<FishContourDistanceField?>(null) }
    var celebrationTier by remember(selected?.imageId) { mutableStateOf(FishScanCelebrationTier.NORMAL) }
    var drawReceiptCollector by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<FishDrawReceiptCollector?>(null) }
    var drawReceiptKey by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<String?>(null) }
    var drawFrameSeq by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf(-1L) }
    var targetCropRect by remember(selected?.imageId) { mutableStateOf<Rect?>(null) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val safeInsets = WindowInsets.safeDrawing
        val vpW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val vpH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val heroPlacement = remember(
            vpW,
            vpH,
            density.density,
            safeInsets.getTop(density),
            safeInsets.getLeft(density, layoutDirection),
            safeInsets.getRight(density, layoutDirection),
            safeInsets.getBottom(density),
        ) {
            FishResultFramingPlanner.resolvePlacementPx(
                viewportWidthPx = vpW,
                viewportHeightPx = vpH,
                density = density.density,
                safeTopPx = safeInsets.getTop(density).toFloat(),
                safeStartPx = safeInsets.getLeft(density, layoutDirection).toFloat(),
                safeEndPx = safeInsets.getRight(density, layoutDirection).toFloat(),
                safeBottomPx = safeInsets.getBottom(density).toFloat(),
            )
        }
        val latestPlacement by rememberUpdatedState(heroPlacement)
        val latestViewport by rememberUpdatedState(vpW to vpH)

        androidx.compose.runtime.LaunchedEffect(selected?.imageId) {
        if (selected == null) return@LaunchedEffect
        val controller = FishScanRevealController(
            renderTimeScale = FishScanDebugClock.renderScale(appContext),
        )
        val effectStartedAt = SystemClock.uptimeMillis()
        val attemptKey = recognitionAttemptId?.takeIf(String::isNotBlank) ?: "image:${selected.imageId}"
        var sceneReadyAtMs = -1L
        launch {
            val locked = FishRealmRuntime.lockForAttempt(appContext, attemptKey, SystemClock.uptimeMillis())
            if (locked != null) {
                sceneLocked = locked
                environment = locked.image
                sceneReadyAtMs = SystemClock.uptimeMillis()
                Log.i(
                    V3_TAG,
                    "V32_SCENE_READY attempt=$attemptKey id=${locked.scene.key} " +
                        "readyAt=${sceneReadyAtMs - effectStartedAt}ms crop=${FishRealmRuntime.cropReceipt(locked)}",
                )
            } else {
                environment = FishScanEnvironmentPlate.load(appContext)
                Log.i(V3_TAG, "V32_SCENE_UNAVAILABLE attempt=$attemptKey path=PHOTO_CONSERVATIVE")
            }
        }
        launch {
            val face = withContext(Dispatchers.IO) { InkGlyphFactory.typeface(appContext.assets) }
            inkTypeface = face
            val loadedShutter = withContext(Dispatchers.IO) { SharedShutterAsset.load(appContext) }
            shutterImage = loadedShutter
            shardSamples = withContext(Dispatchers.Default) { SharedShutterAsset.samples(null, 264) }
        }
        // Clear only the previous current frame pointer; keep per-attempt frames alive for in-flight saves.
        FishScanResultHandoff.clearAttempt(attemptKey)

        // T0: the next frame is the first frame where the selected photo is actually submitted.
        withFrameMillis { }
        val t0 = SystemClock.uptimeMillis()
        controller.start(t0)
        Log.i(
            V3_TAG,
            "V3_T0 image=${selected.imageId} attempt=${recognitionAttemptId.orEmpty()} " +
                "session=${recognitionSessionId.orEmpty()} t0=$t0 effectStart=$effectStartedAt " +
                "renderScale=${controller.renderTimeScale}",
        )

        var maskStartedAt = -1L
        var maskCompletedAt = -1L

        try {
            val outcome = resolveRevealRecognitionAndMask(
                selected = selected,
                recognize = recognize,
                generateSubject = generateSubject,
                generateSubjectWithConfidence = generateSubjectWithConfidence,
                prepareSubject = prepareSubject,
                t0 = t0,
                onClassifierReady = controller::onClassifierReady,
            )
            val result = outcome.result
            val subject = outcome.subject
            maskStartedAt = outcome.maskStartedAtMs
            maskCompletedAt = outcome.maskCompletedAtMs

            val prediction = result.prediction
            if (prediction != null) speciesName = prediction.top1.speciesName
            // Only a trusted classification may play the reveal; medium/low confidence keeps the
            // real photo path + candidate correction and never shows a success glow.
            if (prediction == null || resolveRecognitionResultState(prediction) != RecognitionUiState.RESULT_HIGH) {
                Log.i(
                    V3_TAG,
                    "V3_NO_REVEAL reason=UNTRUSTED_CLASSIFIER state=" +
                        (prediction?.let { resolveRecognitionResultState(it).name } ?: "NULL") +
                        " ready=${result.ready}",
                )
                speciesName = null
                onFinished(result)
                return@LaunchedEffect
            }

            val trusted = subject?.trustedContourGeometry?.takeIf { it.isComplete() }
            if (subject == null || subject.status != SubjectStatus.READY || trusted == null) {
                Log.i(
                    V3_TAG,
                    "V3_NO_REVEAL reason=MASK_UNTRUSTED subject=${subject?.status} " +
                        "error=${subject?.errorCode} maskMs=${maskCompletedAt - maskStartedAt}",
                )
                onFinished(result)
                return@LaunchedEffect
            }
            val roiRect = subject.geometry?.normalizedRoi()?.let { Rect(it.x1, it.y1, it.x2, it.y2) }
                ?: Rect(0f, 0f, 1f, 1f)
            val capturedExif = when ((selected.sourceOrientationDegrees % 360 + 360) % 360) {
                90 -> 6
                180 -> 3
                270 -> 8
                else -> 1
            }
            val capturedSnapshot = FishVisualGeometrySnapshot.capture(
                contour = trusted,
                attemptId = attemptKey,
                imageId = selected.imageId,
                sourceVersion = selected.photoSha256,
                uprightWidthPx = selected.bitmap.width,
                uprightHeightPx = selected.bitmap.height,
                exifOrientation = capturedExif,
                roiLeft = roiRect.left,
                roiTop = roiRect.top,
                roiRight = roiRect.right,
                roiBottom = roiRect.bottom,
            )
            val activeBindingKey = capturedSnapshot?.let { snap ->
                "$attemptKey|${selected.imageId}|${selected.photoSha256}|${snap.contourSha256}"
            }
            val activeCollector = activeBindingKey?.let { FishDrawReceiptCollector(it) }
            drawReceiptKey = activeBindingKey
            drawReceiptCollector = activeCollector
            drawFrameSeq = 0L

            val maskBytes = subject.maskPngBytes?.copyToByteArray()
            val prepared = withContext(Dispatchers.Default) {
                FishScanRenderAssetFactory.prepare(
                    photo = selected.bitmap,
                    maskPng = maskBytes,
                    contour = trusted,
                    roi = roiRect,
                    samplerPath = selected.filePath,
                    samplerRotationDegrees = selected.sourceOrientationDegrees,
                )
            }
            maskBytes?.fill(0)
            if (prepared == null) {
                activeCollector?.cancel("RENDER_ASSETS_UNAVAILABLE")
                Log.i(V3_TAG, "V3_NO_REVEAL reason=RENDER_ASSETS_UNAVAILABLE")
                onFinished(result)
                return@LaunchedEffect
            }
            assets = prepared
            // Prepare R4 off-main-thread assets: InkRank BFS map, 264 paired shutter samples, wave flecks.
            val activeFace = inkTypeface ?: withContext(Dispatchers.IO) { InkGlyphFactory.typeface(appContext.assets) }
            val r4Ink = withContext(Dispatchers.Default) {
                InkRankBuilder.prepare(prediction.top1.speciesName, activeFace)
            }
            inkAsset = r4Ink
            val pairedSamples = withContext(Dispatchers.Default) {
                SharedShutterAsset.samples(r4Ink, 264)
            }
            shardSamples = pairedSamples
            val pivotNorm = androidx.compose.ui.geometry.Offset(prepared.centroid.x, (prepared.fishBounds.bottom + 0.015f).coerceAtMost(0.80f))
            val flecks = withContext(Dispatchers.Default) {
                R4WaveMath.bakeFlecks(selected.bitmap, prepared.fishBounds, pivotNorm, count = 220)
            }
            waveFlecks = flecks
            val primaryDet = result.assessment.primary
                ?: result.detectorRun.detections.maxByOrNull { it.confidence }
            val framingDecision = FishResultFramingPlanner.planSubjectSafeCrop(
                photoWidthPx = selected.bitmap.width,
                photoHeightPx = selected.bitmap.height,
                targetAspect = latestPlacement.heroAspect,
                primaryDetection = primaryDet,
            )
            targetCropRect = framingDecision.sharedCropRect
            val (curVpW, curVpH) = latestViewport
            val fieldBuilt = withContext(Dispatchers.Default) {
                val aspect = prepared.aspect.coerceAtLeast(0.2f)
                val stageFullW = 0.96f * curVpW
                val stageFullH = 0.675f * curVpH
                val fitScale = kotlin.math.min(stageFullW / aspect, stageFullH)
                val fitW = aspect * fitScale
                val fitH = fitScale
                val fitL = curVpW * 0.02f + (stageFullW - fitW) * 0.5f
                val fitT = curVpH * 0.045f + (stageFullH - fitH) * 0.46f
                FishContourDistanceField.build(
                    contour = trusted,
                    viewportWidth = curVpW,
                    viewportHeight = curVpH,
                    stageNormRect = Rect(
                        left = (fitL / curVpW).coerceIn(0f, 1f),
                        top = (fitT / curVpH).coerceIn(0f, 1f),
                        right = ((fitL + fitW) / curVpW).coerceIn(0f, 1f),
                        bottom = ((fitT + fitH) / curVpH).coerceIn(0f, 1f),
                    ),
                    maxDim = 160,
                )
            }
            distanceField = fieldBuilt
            val safePeak = R4WaveMath.safeBouncePeak(
                fishBoundsInCanvas = prepared.fishBounds,
                centroidInCanvas = prepared.centroid,
                viewportWidth = 1f,
                viewportHeight = 1f,
                marginPx = 0.008f,
            )
            controller.setSafeScalePeak(safePeak)
            celebrationTier = FishScanCelebrationTier.NORMAL
            // §10: what may be shown as a standalone fish on B is decided here, once, and logged.
            val integrity = FishBodyIntegrityClassifier.classify(
                bounds = prepared.fishBounds,
                coverage = prepared.maskCoverage,
                photoAspect = prepared.aspect,
            )
            Log.i(
                V3_TAG,
                "V32_FISH_INTEGRITY status=${integrity.status} reason=${integrity.reason} " +
                    "bFaceAllowed=${integrity.allowsStandaloneBFace} bounds=${prepared.fishBounds}",
            )
            FishRealmRuntime.recordIntegrityForAttempt(attemptKey, integrity)
            onSubjectGeometry(subject)
            controller.onMaskReady(SystemClock.uptimeMillis())
            R4EventLogger.log(
                attemptId = attemptKey,
                sourceId = selected.imageId,
                event = "SCAN_START",
                timeMs = controller.sAtMs - t0,
                owner = "FishScanRevealScene",
                extra = """"maskVersion":"${subject.maskSha256.take(12)}","axis":"${if (FishScanWaveProfile.r4LongScanAxis(prepared.fishBounds.left, prepared.fishBounds.top, prepared.fishBounds.right, prepared.fishBounds.bottom)) "LEFT_TO_RIGHT" else "BOTTOM_TO_TOP"}"""",
            )
            Log.i(
                V3_TAG,
                "V3_MASK_BOUND maskSha=${subject.maskSha256.take(12)} points=${trusted.rawPointCount} " +
                    "segments=${trusted.segments.size} roi=${prepared.roi} maskMs=${maskCompletedAt - maskStartedAt} " +
                    "prepareMs=${prepared.prepareMs} bounds=${prepared.fishBounds} " +
                    "centroid=${prepared.centroid} coverage=${prepared.maskCoverage} " +
                    "grains=${prepared.grains.size} flecks=${flecks.size} safePeak=${round3(safePeak)}",
            )
            Log.i(
                V3_TAG,
                "V3_SPECIES_TOPK key=${prediction.top1.speciesKey} name=${prediction.top1.speciesName} " +
                    "conf=${round3(prediction.top1.confidence)} " +
                    "margin=${round3(
                        prediction.top1.confidence -
                            (prediction.candidates.getOrNull(1)?.confidence ?: 0f),
                    )} " +
                    "candidates=" + prediction.candidates.take(3).joinToString("|") {
                        "${it.speciesKey}:${round3(it.confidence)}"
                    },
            )

            var lastStage = FishScanStage.CAPTURE_READY
            var lastOrbitBeat = -1
            var lastWaveBeat = -1
            var peakScale = 0f
            var confettiSeen = false
            var nameSeenAt = -1L
            var loop1Logged = false
            var loop2Logged = false
            var handoffLogged = false
            val hardLimit = t0 + (V3_VISUAL_HARD_LIMIT_MS / controller.renderTimeScale).toLong()
            var loopFrameSeq = 0L
            while (true) {
                withFrameMillis { }
                loopFrameSeq += 1L
                drawFrameSeq = loopFrameSeq
                val now = SystemClock.uptimeMillis()
                val current = controller.frame(now)
                frame = current
                if (!loop1Logged && current.orbitProgress >= 1f) {
                    loop1Logged = true
                    R4EventLogger.log(attemptKey, selected.imageId, "ORBIT_LOOP_1", now - t0, "FishScanRevealScene", extra = """"U":1.0""")
                }
                if (!loop2Logged && current.orbitProgress >= 2f) {
                    loop2Logged = true
                    R4EventLogger.log(attemptKey, selected.imageId, "ORBIT_LOOP_2", now - t0, "FishScanRevealScene", extra = """"U":2.0""")
                }
                val orbitBeat = current.orbitPass * 10 + (current.orbitProgress % 1f * 4f).toInt().coerceIn(0, 3)
                if (current.orbitPass > 0 && current.orbitProgress < 2f && orbitBeat != lastOrbitBeat) {
                    lastOrbitBeat = orbitBeat
                    Log.i(
                        V3_TAG,
                        "V32_ORBIT_BEAT pass=${current.orbitPass} " +
                            "p=${round3(current.orbitProgress % 1f)} sElapsed=${current.sElapsedMs}",
                    )
                }
                val waveBeat = (current.wave * 3f).toInt().coerceIn(0, 3)
                if (current.sceneVisible && waveBeat != lastWaveBeat) {
                    lastWaveBeat = waveBeat
                    Log.i(
                        V3_TAG,
                        "V32_WAVE_BEAT wave=${round3(current.wave)} sceneVisible=${current.sceneVisible} sElapsed=${current.sElapsedMs}",
                    )
                }
                if (current.fishScale > peakScale) {
                    peakScale = current.fishScale
                    if (current.fishScale >= controller.safeScalePeak - 0.001f) {
                        Log.i(V3_TAG, "V32_SCALE_PEAK scale=${round3(current.fishScale)} sElapsed=${current.sElapsedMs}")
                    }
                }
                if (!confettiSeen && current.confetti > 0f) {
                    confettiSeen = true
                    Log.i(V3_TAG, "V32_CONFETTI tier=${celebrationTier.name} pieces=${celebrationTier.pieceCount} at=${current.sElapsedMs} species=${speciesName.orEmpty()}")
                }
                if (current.stage != lastStage) {
                    Log.i(
                        V3_TAG,
                        "V32_STAGE stage=${current.stage.name} sElapsed=${current.sElapsedMs} " +
                            "scan=${round3(current.drawProgress)} U=${round3(current.orbitProgress)} " +
                            "scene=${current.sceneVisible} wave=${round3(current.wave)} scale=${round3(current.fishScale)} " +
                            "r=${current.rScaledMs.toInt()} ink=${round3(current.ink)} " +
                            "confetti=${round3(current.confetti)} h440=${current.h440Ms.toInt()} transition=${round3(current.transition)}",
                    )
                    lastStage = current.stage
                }
                if (nameSeenAt < 0L && current.rScaledMs >= 360f) {
                    nameSeenAt = now
                    controller.onNameFullyDrawn(now)
                    R4EventLogger.log(
                        attemptKey,
                        selected.imageId,
                        "INK_FULL",
                        now - t0,
                        "FishScanRevealScene",
                        extra = """"inkCoverage":1.0,"centerPx":[0.5,0.845]""",
                    )
                    Log.i(V3_TAG, "V32_NAME_FULLY_DRAWN at=${now - t0}ms r=${current.rScaledMs.toInt()}")
                }
                if (controller.hAtMs < 0L && controller.rAtMs >= 0L && nameSeenAt >= 0L) {
                    controller.onResultPrepared(now)
                    if (controller.hAtMs >= 0L) {
                        Log.i(
                            V3_TAG,
                            "V3_H_SCHEDULED at=${now - t0}ms r=${controller.rAtMs - t0} " +
                                "h=${controller.hAtMs - t0} nameSeen=${nameSeenAt - t0}",
                        )
                    }
                }
                if (!handoffLogged && current.transition > 0f) {
                    handoffLogged = true
                    R4EventLogger.log(attemptKey, selected.imageId, "HANDOFF_START", now - t0, "FishScanRevealScene")
                }
                if (current.transition >= 1f) break
                if (now > hardLimit) {
                    Log.w(V3_TAG, "V3_VISUAL_DEADLINE exceeded=${now - t0}ms")
                    break
                }
            }
            val doneAt = SystemClock.uptimeMillis()
            val evidence = RecognitionV3RevealEvidence(
                photoSha256 = selected.photoSha256,
                maskSha256 = subject.maskSha256,
                contourSha256 = trusted.contourContentSha256,
                contourSegments = trusted.segments.size,
                contourPoints = trusted.rawPointCount,
                roiX1 = prepared.roi.left,
                roiY1 = prepared.roi.top,
                roiX2 = prepared.roi.right,
                roiY2 = prepared.roi.bottom,
                detectorConfidence = result.assessment.primary?.confidence
                    ?: result.detectorRun.detections.maxOfOrNull { it.confidence } ?: 0f,
                maskProcessingMs = subject.processingMs,
                speciesKey = prediction.top1.speciesKey,
                speciesName = prediction.top1.speciesName,
                classifierConfidence = prediction.top1.confidence,
                recordedAtUptimeMs = doneAt,
                imageId = selected.imageId,
                attemptId = recognitionAttemptId.orEmpty(),
                sessionId = recognitionSessionId.orEmpty(),
                t0AtMs = t0,
                sAtMs = controller.sAtMs,
                rAtMs = controller.rAtMs,
                hAtMs = controller.hAtMs,
                revealPrepareMs = prepared.prepareMs,
            )
            val accepted = onV3RevealEvidence(evidence)
            if (!accepted) {
                activeCollector?.cancel("EVIDENCE_REJECTED")
                Log.w(V3_TAG, "V3_HANDOFF_REJECTED attempt=${recognitionAttemptId.orEmpty()}")
                onFinished(result)
                return@LaunchedEffect
            }
            val sealedReceipt = if (activeBindingKey != null) {
                activeCollector?.seal(activeBindingKey, doneAt)
            } else null
            if (sealedReceipt == null) {
                // Never synthesize a receipt: surface the exact real-frame coverage failure so
                // slow-clock/device runs can distinguish sparse frames from a missing stroke.
                Log.w(
                    V3_TAG,
                    "V3_DRAW_RECEIPT_UNSEALED attempt=$attemptKey " +
                        "reason=${activeCollector?.lastRejectReason ?: "NO_COLLECTOR"} " +
                        "frameSeq=$drawFrameSeq orbitPass=${frame.orbitPass} " +
                        "orbitProgress=${round3(frame.orbitProgress)} " +
                        "renderScale=${controller.renderTimeScale}",
                )
            } else {
                Log.i(
                    V3_TAG,
                    "V3_DRAW_RECEIPT_SEALED attempt=$attemptKey " +
                        "p1Frames=${sealedReceipt.pass1.frameCount} p2Frames=${sealedReceipt.pass2.frameCount} " +
                        "p1Peak=${round3(sealedReceipt.pass1.peakProgress)} " +
                        "p2Peak=${round3(sealedReceipt.pass2.peakProgress)}",
                )
            }
            val finalizedSnapshot = capturedSnapshot?.copy(receipt = sealedReceipt)
            controller.onHandedOff(doneAt)
            val handoffAssets = assets
            if (handoffAssets != null) {
                val sharedCrop = framingDecision.sharedCropRect
                FishScanResultHandoff.publish(
                    FishScanResultHandoff.Frame(
                        imageId = selected.imageId,
                        speciesName = prediction.top1.speciesName,
                        cutout = handoffAssets.fishCutout,
                        cutoutWidthPx = handoffAssets.fishCutout.width,
                        cutoutHeightPx = handoffAssets.fishCutout.height,
                        tintArgb = 0xFFC6DED8.toInt(),
                        nameInkArgb = 0xFF082E3B.toInt(),
                        photoAspect = handoffAssets.aspect,
                        handedOffAtMs = doneAt,
                        sceneId = sceneLocked?.scene?.key,
                        sharedCropRect = sharedCrop,
                        layoutVersion = 1,
                        inkCenterNormX = if (SharedShutterAnchor.active) SharedShutterAnchor.centerNormX else 0.5f,
                        inkCenterNormY = if (SharedShutterAnchor.active) SharedShutterAnchor.centerNormY else 0.845f,
                        celebrationTier = celebrationTier.name,
                        safeBouncePeak = controller.safeScalePeak,
                        attemptId = attemptKey,
                        visualSnapshot = finalizedSnapshot,
                        exifOrientation = capturedExif,
                    ),
                )
                Log.i(
                    V3_TAG,
                    "V3_RESULT_HANDOFF_PUBLISHED image=${selected.imageId} " +
                        "species=${prediction.top1.speciesName} sceneId=${sceneLocked?.scene?.key ?: "NONE"} " +
                        "cutout=${handoffAssets.fishCutout.width}x${handoffAssets.fishCutout.height} " +
                        "framing=${framingDecision.mode.name} crop=$sharedCrop " +
                        "safePeak=${round3(controller.safeScalePeak)} ts=$doneAt",
                )
            }
            R4EventLogger.log(
                attemptKey,
                selected.imageId,
                "HANDOFF_DONE",
                doneAt - t0,
                "FishScanRevealScene",
                extra = """"sceneId":"${sceneLocked?.scene?.key ?: "NONE"}","scale":${round3(controller.safeScalePeak)}""",
            )
            Log.i(
                V3_TAG,
                "V3_BUDGET t0=0 s=${controller.sAtMs - t0} r=${controller.rAtMs - t0} " +
                    "h=${controller.hAtMs - t0} o=${doneAt - t0} " +
                    "maskStart=${maskStartedAt - t0} maskDone=${maskCompletedAt - t0} " +
                    "prepare=${prepared.prepareMs} name=${nameSeenAt - t0} " +
                    "budget=${controller.timeline.sToOrderBudgetMs} " +
                    "maskSha=${subject.maskSha256.take(12)} species=${prediction.top1.speciesName}",
            )
            onFinished(result)
        } catch (cancelled: CancellationException) {
            drawReceiptCollector?.cancel("CANCELLED")
            throw cancelled
        } catch (error: Throwable) {
            drawReceiptCollector?.cancel("FAILED")
            Log.e(V3_TAG, "V3_FAILED image=${selected.imageId}", error)
            onFailure(error)
        }
    }

        if (selected != null) {
            FishScanRevealOverlay(
                photo = remember(selected.bitmap) { selected.bitmap.asImageBitmap() },
                environment = environment,
                assets = assets,
                frame = frame,
                speciesName = speciesName,
                typeface = inkTypeface ?: Typeface.DEFAULT_BOLD,
                modifier = Modifier.fillMaxSize(),
                sceneCrop = sceneLocked?.crop,
                shutterImage = shutterImage,
                shardSamples = shardSamples,
                inkAsset = inkAsset,
                waveFlecks = waveFlecks,
                celebrationTier = celebrationTier,
                resultHeroRect = heroPlacement.heroRectPx,
                resultTitleCenter = heroPlacement.titleCenterPx,
                resultTitleWidthPx = heroPlacement.titleWidthPx,
                distanceField = distanceField,
                targetCropRect = targetCropRect,
                drawReceiptCollector = drawReceiptCollector,
                drawReceiptKey = drawReceiptKey,
                drawFrameSeq = drawFrameSeq,
            )
        }
    }
}

internal data class RevealPipelineOutcome(
    val result: ProductionRecognitionResult,
    val subject: FishSubjectResult?,
    val maskStartedAtMs: Long,
    val maskCompletedAtMs: Long,
)

internal suspend fun resolveRevealRecognitionAndMask(
    selected: SelectedImage,
    recognize: suspend ((RecognitionProgress) -> Unit) -> ProductionRecognitionResult,
    generateSubject: (suspend (SelectedImage, NormalizedFishBox) -> FishSubjectResult)?,
    generateSubjectWithConfidence:
        (suspend (SelectedImage, NormalizedFishBox, Float) -> FishSubjectResult)?,
    prepareSubject: (suspend (SelectedImage) -> Unit)?,
    t0: Long,
    onClassifierReady: (Long) -> Unit = {},
    uptimeMs: () -> Long = { SystemClock.uptimeMillis() },
    logInfo: (String) -> Unit = { msg -> Log.i(V3_TAG, msg) },
    logError: (String, Throwable) -> Unit = { msg, err -> Log.e(V3_TAG, msg, err) },
): RevealPipelineOutcome {
    var maskStartedAt = -1L
    var maskCompletedAt = -1L
    var primaryRef: FishDetection? = null
    val (result, subject) = coroutineScope {
        val maskResult = CompletableDeferred<FishSubjectResult?>()
        val maskProducer: Job = launch(start = CoroutineStart.LAZY) {
            maskStartedAt = uptimeMs()
            val primary = primaryRef
            val resolved = try {
                when {
                    primary != null && generateSubjectWithConfidence != null ->
                        generateSubjectWithConfidence(selected, primary.box, primary.confidence)
                    primary != null && generateSubject != null ->
                        generateSubject(selected, primary.box)
                    else -> null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                logError("V3_MASK_FAILED", error)
                null
            }
            maskCompletedAt = uptimeMs()
            maskResult.complete(resolved)
        }
        try {
            if (prepareSubject != null) {
                launch { runCatching { prepareSubject(selected) } }
            }

            val recognition = async {
                recognize { progress ->
                    val assessment = progress.assessment
                    val primary = assessment?.primary
                    if (primary != null && primaryRef == null && assessment.isClassifierEligible) {
                        primaryRef = primary
                        if (!maskProducer.isCompleted && maskProducer.isActive.not()) {
                            logInfo(
                                "V3_PRIMARY_READY confidence=${primary.confidence} " +
                                    "box=${primary.box} maskStart=${uptimeMs() - t0}ms",
                            )
                            maskProducer.start()
                        }
                    }
                }
            }

            val finished = recognition.await()
            onClassifierReady(uptimeMs())

            // Cancel any unstarted LAZY maskProducer before returning or falling back so coroutineScope
            // never stalls on an orphaned lazy child Job when detections are empty (V24-09).
            val mask = if (maskProducer.isCompleted || maskStartedAt >= 0L) {
                maskResult.await()
            } else {
                maskProducer.cancel()
                val primary = finished.assessment.primary
                    ?: finished.detectorRun.detections.maxByOrNull { it.confidence }
                if (primary == null) {
                    maskResult.cancel()
                    null
                } else {
                    maskStartedAt = uptimeMs()
                    when {
                        generateSubjectWithConfidence != null ->
                            generateSubjectWithConfidence(selected, primary.box, primary.confidence)
                        generateSubject != null -> generateSubject(selected, primary.box)
                        else -> null
                    }.also { maskCompletedAt = uptimeMs() }
                }
            }
            finished to mask
        } finally {
            if (maskStartedAt < 0L && !maskProducer.isCompleted) {
                maskProducer.cancel()
                maskResult.cancel()
            }
        }
    }
    return RevealPipelineOutcome(
        result = result,
        subject = subject,
        maskStartedAtMs = maskStartedAt,
        maskCompletedAtMs = maskCompletedAt,
    )
}

/** Diagnostic rounding: keeps receipts readable without locale-dependent formatting. */
private fun round3(value: Float): Float = kotlin.math.round(value * 1000f) / 1000f
