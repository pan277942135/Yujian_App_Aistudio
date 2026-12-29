package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.feedback.*
import com.yujian.ai.ui.recognition.realm.FishRealmCrop
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.geometry.Offset
import androidx.lifecycle.Lifecycle
import com.yujian.ai.ui.recognition.reveal.PhotoRevealReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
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
import com.yujian.ai.recognition.ui.BuildConfig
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
    onPhotoReveal: (com.yujian.ai.ui.recognition.reveal.PhotoRevealReceipt) -> Boolean = { false },
    onV3RevealEvidence: (RecognitionV3RevealEvidence) -> Boolean = { false },
    onCancelScan: () -> Unit = {},
    onRetryScan: () -> Unit = {},
    onReselect: () -> Unit = {},
    firstCatch: Boolean = false,
    knownSpecies: Set<String>? = null,
    reduceMotion: Boolean = false,
    scientificName: (String) -> String? = { null },
    deadline: com.yujian.ai.ai.RecognitionAttemptDeadline? = null,
    recognitionSessionId: String? = null,
    recognitionAttemptId: String? = null,
) {
    val selected = image
    val appContext = LocalContext.current.applicationContext
    var frame by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf(FishScanFrame(FishScanStage.PHOTO_STABLE, 0f)) }
    var assets by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<FishScanRenderAssets?>(null) }
    var alias by remember { mutableStateOf("") }
    var speciesName by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<String?>(null) }
    // K02: the water world and the brush face are ready before the first reveal frame.
    var environment by remember { mutableStateOf<ImageBitmap?>(null) }
    // The one fish-realm scene this attempt locked (V3.2 R2 §05). Null = conservative photo path.
    var sceneLocked by remember(selected?.imageId,recognitionAttemptId) { mutableStateOf<FishRealmRuntime.LockedScene?>(null) }
    var inkTypeface by remember { mutableStateOf<Typeface?>(null) }
    var shutterImage by remember { mutableStateOf<ImageBitmap?>(null) }
    var inkAsset by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<InkRankAsset?>(null) }
    var shardSamples by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<List<ShutterParticleSample>>(emptyList()) }
    var wave by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<ScanWave?>(null) }
    var celebrationTier by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf(FishScanCelebrationTier.NORMAL) }
    var drawReceiptCollector by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<FishDrawReceiptCollector?>(null) }
    var drawReceiptKey by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<String?>(null) }
    var drawFrameSeq by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf(-1L) }
    var targetCropRect by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<Rect?>(null) }
    var resolvedProtectedSubject by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf(ProtectedSubjectGeometry()) }
    var viewportOrigin by remember { mutableStateOf(Offset.Zero) }
    var resultHeroPlan by remember(selected?.imageId, recognitionAttemptId) { mutableStateOf<PhotoDisplayPlan?>(null) }

    val scanKey = remember(selected,recognitionSessionId,recognitionAttemptId) {
        selected?.scanOwner(recognitionSessionId.orEmpty(),recognitionAttemptId.orEmpty())
    }
    val timeline = remember(scanKey) { GalleryLight.claim(scanKey) }
    val renderHost = androidx.compose.ui.platform.LocalView.current
    var original by remember(scanKey) { mutableStateOf(timeline.staged?.takeIf { it.stage.owner == scanKey }) }
    val reframe = remember(scanKey) { mutableStateOf<Rect?>(null) }
    val captureTime = remember(selected?.imageId, recognitionAttemptId) {
        selected?.takeIf { it.source.contains("camera",true) }?.captureTimestampEpochMs ?: System.currentTimeMillis()
    }
    val photoDraw = remember(scanKey) { CompletableDeferred<Long>() }
    val inkDraw = remember(scanKey) { CompletableDeferred<Pair<Long, androidx.compose.ui.geometry.Offset>>() }
    val formDraw = remember(scanKey) { CompletableDeferred<Long>() }
    val finalDraw = remember(scanKey) { CompletableDeferred<Long>() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var noContour by remember(scanKey) { mutableStateOf(false) }
    val draws=remember(scanKey) { FlowDraws() }
    val preludeMs=remember(scanKey) { mutableLongStateOf(-1L) }
    val edgeMs=remember(scanKey) { mutableLongStateOf(0L) }
    val visibleClock = remember(scanKey) { ForegroundClock() }
    val interruptions = remember(scanKey) { java.util.concurrent.atomic.AtomicLong() }
    DisposableEffect(lifecycle,scanKey) {
        val observer = LifecycleEventObserver { _, event ->
            if (event==Lifecycle.Event.ON_PAUSE) interruptions.incrementAndGet()
            visibleClock.visibility(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED), SystemClock.uptimeMillis())
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    var acknowledgedWait by remember(scanKey) { mutableStateOf(false) }
    var cancelled by remember(scanKey) { mutableStateOf(false) }
    var waiting by remember(scanKey) { mutableStateOf(true) }
    // Read the frame clock only in DrawScope. Recompose the controls only at a change of message.
    val waitMs = remember(scanKey) {
        val drawn = timeline.snapshot()["firstPhotoDraw"]
        mutableLongStateOf(if (drawn == null) 0L else (SystemClock.uptimeMillis() - drawn).coerceAtLeast(0L))
    }
    val waitControls by remember(scanKey) {
        derivedStateOf { scanWait(waitMs.longValue, !waiting, cancelled) }
    }
    val bridge=LocalFlowTransfer.current
    BoxWithConstraints(modifier = Modifier.fillMaxSize()
        .onGloballyPositioned { viewportOrigin = it.positionInWindow() }.drawWithContent {
        if(bridge!=null && scanKey!=null && frame.transition>=1f) {
            bridge.layer.record { this@drawWithContent.drawContent() }
            drawLayer(bridge.layer)
            bridge.capture(scanKey,androidx.compose.ui.unit.IntSize(size.width.toInt(),size.height.toInt()))
        } else drawContent()
    }) {
        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val safeInsets = WindowInsets.safeDrawing
        val vpW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val vpH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val heightOverWidth = selected?.bitmap?.let { it.height.toFloat() / it.width } ?: 1f
        val activeMaskBounds = remember(wave, assets) {
            FishResultFramingPlanner.normalizedMaskBounds(wave?.master?.spec) ?: assets?.fishBounds
        }
        val activeMaskSource = if (activeMaskBounds != null) {
            ProtectedEnvelopeSource.REAL_MASK
        } else {
            ProtectedEnvelopeSource.NONE
        }
        val heroPlacement = remember(
            heightOverWidth,
            activeMaskBounds,
            activeMaskSource,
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
                heightOverWidth = heightOverWidth,
                viewportHeightPx = vpH,
                density = density.density,
                safeTopPx = safeInsets.getTop(density).toFloat(),
                safeStartPx = safeInsets.getLeft(density, layoutDirection).toFloat(),
                safeEndPx = safeInsets.getRight(density, layoutDirection).toFloat(),
                safeBottomPx = safeInsets.getBottom(density).toFloat(),
                protectedBoundsNorm = activeMaskBounds,
                protectedSource = activeMaskSource,
            )
        }
        val latestPlacement by rememberUpdatedState(heroPlacement)
        val latestViewport by rememberUpdatedState(vpW to vpH)
        val fallbackFormHeightPx = remember(
            density.density,
            density.fontScale,
            alias,
            selected?.source,
            safeInsets.getBottom(density),
        ) {
            ResultFormBudgetSpec.estimateResultFormHeightPx(
                density = density.density,
                fontScale = density.fontScale,
                hasAlias = alias.isNotBlank(),
                fromGallery = selected?.source == "gallery",
                navigationBarBottomPx = safeInsets.getBottom(density).toFloat(),
            )
        }
        val minHeroPx = ResultFormBudgetSpec.MIN_HERO_HEIGHT_DP * density.density
        val maxHeroPx = (vpH - fallbackFormHeightPx).coerceAtLeast(minHeroPx)
        val activeProtectedSubject = remember(resolvedProtectedSubject, activeMaskBounds, activeMaskSource) {
            if (resolvedProtectedSubject.isTrusted) {
                resolvedProtectedSubject
            } else {
                ProtectedSubjectGeometry(
                    normalizedEnvelope = activeMaskBounds,
                    source = activeMaskSource,
                )
            }
        }
        val fallbackPlan = remember(
            selected?.imageId,
            selected?.photoSha256,
            selected?.bitmap?.width,
            selected?.bitmap?.height,
            selected?.sourceExifOrientation,
            vpW,
            maxHeroPx,
            minHeroPx,
            activeProtectedSubject,
        ) {
            val bmp = selected?.bitmap
            if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                PhotoDisplayPlanner.solve(
                    PhotoDisplayRequest(
                        photoIdentity = selected.imageId,
                        photoVersion = selected.photoIdentity?.photoContentVersion ?: 0L,
                        uprightWidthPx = bmp.width,
                        uprightHeightPx = bmp.height,
                        exifOrientation = selected.sourceExifOrientation,
                        stage = PhotoDisplayStage.REVEAL_K11,
                        availableWidthPx = vpW,
                        maxAvailableHeightPx = maxHeroPx,
                        minHeroHeightPx = minHeroPx,
                        protectedSubject = activeProtectedSubject,
                    ),
                )
            } else {
                null
            }
        }
        val activeTargetPlan = resultHeroPlan ?: fallbackPlan
        val latestTargetPlan by rememberUpdatedState(activeTargetPlan)
        val latestMaxHeroPx by rememberUpdatedState(maxHeroPx)
        val latestMinHeroPx by rememberUpdatedState(minHeroPx)
        val latestProtectedSubject by rememberUpdatedState(activeProtectedSubject)
        val view = scanViewport(vpW,vpH)
        val measures=remember(scanKey,view,density.density,density.fontScale) { FlowR2MainMeasurements() }
        val latestMeasures by rememberUpdatedState(measures)
        var titleSlot by remember(measures) { mutableStateOf<Rect?>(null) }
        val inkTarget = inkAsset?.let { ink ->
            titleSlot?.let { ink.geometry().destination(it.translate(-viewportOrigin)) }
        }
        val currentInkTarget by rememberUpdatedState(inkTarget)
        val water=remember(measures,resultHeroPlan?.heroRect) {
            resultHeroPlan?.let { com.yujian.ai.ui.screens.FlowR2VisualWater(it.heroRect.bottom) }
        }
        val latestWater by rememberUpdatedState(water)
        val currentView by rememberUpdatedState(view)
        val controller = remember(scanKey) { FishScanRevealController(renderTimeScale = 1f).apply { useNativeReveal = true } }
        // Rebuild only presentation data on a genuine viewport change. Never restart inference.
        LaunchedEffect(view,scanKey) {
            if (selected == null || scanKey == null) return@LaunchedEffect
            timeline.staged = null
            val cached = original
            if (cached != null && cached.stage.accepts(scanKey,view)) {
                timeline.retain(cached)
                timeline.projection(cached.stage)
                return@LaunchedEffect
            }
            val rebuilt = withContext(Dispatchers.Default) {
                val prior = cached?.stage?.protection
                if (prior == null || prior.owner != scanKey) selected.preparePlate(scanKey,view)
                else ScanPlate.prepare(NaturalFraming.select(
                    ScanProjection.flow(scanKey,view,selected.bitmap.width,selected.bitmap.height),
                    prior.union,prior.protectMotion),selected.bitmap)
            }
            val prepared = assets
            val locked = sceneLocked
            if (prepared != null && locked != null && wave != null) {
                val resized = locked.forViewport(view)
                val previous = wave?.master
                val replacement = withContext(Dispatchers.Default) {
                    makeWave(rebuilt,prepared,resized,previous?.spec?.maskSha.orEmpty(),wave?.onPhoto==true)?.also {
                        if (previous!=null) it.master?.reprojectFrom(previous)
                    }
                }
                ensureActive()
                if (replacement == null || currentView!=view || wave?.master!==previous) return@LaunchedEffect
                if (previous?.water!=null || previous?.derivedOnly==true) replacement.master?.lockPresentation(resized.duration)
                val limit = rebuilt.stage.bounce(prepared.fishBounds,prepared.centroid)
                controller.setSafeScalePeak(limit.peak)
                timeline.projection(rebuilt.stage,limit)
                wave = replacement
                sceneLocked = resized
            }
            timeline.retain(rebuilt)
            original = rebuilt
            timeline.projection(rebuilt.stage)
        }

        if (!cancelled) androidx.compose.runtime.LaunchedEffect(scanKey) {
        if (selected == null) return@LaunchedEffect
        val effectStartedAt = SystemClock.uptimeMillis()
        val attemptKey = recognitionAttemptId?.takeIf(String::isNotBlank) ?: "image:${selected.imageId}"
        V131.begin(attemptKey, selected.bitmap, selected.sourceExifOrientation, selected.source)
        if (BuildConfig.V101_QA) V101Receipt.begin(attemptKey)
        var sceneReadyAtMs = -1L
        val sceneJob = launch {
            val locked = withContext(Dispatchers.IO) {
                FishRealmRuntime.lockForAttempt(appContext, attemptKey, SystemClock.uptimeMillis(),
                    latestViewport.first.toInt(),latestViewport.second.toInt(),reduceMotion)
            }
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
        val shutterJob = launch {
            withContext(Dispatchers.IO) { WaterRelief.warm(); CatchSpray.load(appContext) }
            val face = withContext(Dispatchers.IO) { InkGlyphFactory.typeface(appContext.assets) }
            inkTypeface = face
            val loadedShutter = withContext(Dispatchers.IO) { SharedShutterAsset.load(appContext) }
            shutterImage = loadedShutter
        }
        // Clear only the previous current frame pointer; keep per-attempt frames alive for in-flight saves.
        FishScanResultHandoff.clearAttempt(attemptKey)

        // T0: the next frame is the first frame where the selected photo is actually submitted.
        var fallback: ProductionRecognitionResult? = null
        var photoRetry = false
        while (!photoDraw.isCompleted) {
            if (withTimeoutOrNull(3000L) { photoDraw.await() } != null) break
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
            if (photoRetry) {
                onFailure(PresentationUnavailable("PHOTO_TIMEOUT"))
                return@LaunchedEffect
            }
            photoRetry=true
            renderHost.postInvalidateOnAnimation()
        }
        val t0 = photoDraw.await()
        timeline.reportTiming("photo")
        controller.start(t0)
        V131.mark(attemptKey,"T0",t0)
        val glowId = attemptKey.hashCode().toUInt().toString(16)
        val waitJob = launch {
            while (waiting) {
                withFrameMillis { }
                if (!waiting) break
                val now = SystemClock.uptimeMillis()
                waitMs.longValue = (now - t0).coerceAtLeast(0L)
                if (!BuildConfig.WAIT_GLOW) frame = controller.frame(now)
            }
        }
        fun finishWait(reason: String) {
            V131.note(attemptKey, "exit" to reason)
            if (reason != "REVEAL") V101Receipt.complete(attemptKey,reason)
            if (!waiting) return
            waiting = false
            waitJob.cancel()
            if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG) {
                val now = SystemClock.uptimeMillis()
                val model = timeline.snapshot()["modelDone"]
                Log.d("YJWaitGlow", "attempt=$glowId exit=$reason elapsed=${now - t0} " +
                    "modelMs=${model?.minus(t0)} afterModelMs=${model?.let { now - it }}")
            }
        }
        Log.i(
            V3_TAG,
            "V3_T0 image=${selected.imageId} attempt=${recognitionAttemptId.orEmpty()} " +
                "session=${recognitionSessionId.orEmpty()} t0=$t0 effectStart=$effectStartedAt " +
                "renderScale=${controller.renderTimeScale}",
        )

        var maskStartedAt = -1L
        var maskCompletedAt = -1L

        suspend fun prepareAssets(subject: FishSubjectResult): FishScanRenderAssets? {
            val trusted = subject.trustedContourGeometry?.takeIf { it.isComplete() } ?: return null
            val roiRect = subject.geometry?.normalizedRoi()?.let { Rect(it.x1,it.y1,it.x2,it.y2) }
                ?: Rect(0f,0f,1f,1f)
            if (roiRect != Rect(0f,0f,1f,1f)) return null
            val maskBytes = subject.maskPngBytes?.copyToByteArray()
            val owner = selected.scanOwner(recognitionSessionId.orEmpty(), attemptKey)
            val started = SystemClock.uptimeMillis()
            val labels = "run=${android.os.Process.myPid()} session=${owner.session.hashCode().toUInt().toString(16)} " +
                "attempt=${owner.attempt.hashCode().toUInt().toString(16)} version=${owner.version} " +
                "image=${owner.image.hashCode().toUInt().toString(16)} gen=${subject.runtimeGeneration} " +
                "foreground=${lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)} frame=$drawFrameSeq"
            fun audit(message: String) {
                val now = SystemClock.uptimeMillis()
                Log.i(V3_TAG, "V3_ASSET $message uptime=$now ms=${now-started} thread=${Thread.currentThread().name} $labels")
            }
            audit("A0 trusted=true status=${subject.status} raw=${trusted.rawPointCount} " +
                "metadata=${subject.geometry != null} png=${maskBytes?.size} binary=${subject.immutableBinaryMask?.size}")
            return try { withContext(Dispatchers.Default) {
                val metadata = subject.geometry
                val binary = subject.immutableBinaryMask
                val issue = ScanAssetLink.firstFailure(
                    metadata, maskBytes, owner, selected.bitmap.width, selected.bitmap.height, trusted,
                ) ?: when {
                    recognitionSessionId.isNullOrBlank() || recognitionAttemptId.isNullOrBlank() -> "MISSING_OWNER"
                    metadata?.photoIdentity != selected.photoIdentity -> "PHOTO_VERSION"
                    metadata?.runtimeGeneration != subject.runtimeGeneration -> "GENERATION"
                    metadata?.maskSha256 != subject.maskSha256 -> "PNG_VERSION"
                    binary == null -> "BINARY_BYTES"
                    else -> null
                }
                if (issue != null || binary == null) {
                    audit("A1 first=$issue expected=matching actual=mismatch factoryEntered=false")
                    return@withContext null
                }
                audit("A1 first=NONE factoryEntered=true size=${selected.bitmap.width}x${selected.bitmap.height} " +
                    "grid=${trusted.maskGridWidth}x${trusted.maskGridHeight}")
                val candidate = FishScanRenderAssetFactory.prepare(
                    photo = selected.bitmap,
                    maskPng = maskBytes,
                    contour = trusted,
                    roi = roiRect,
                    canonicalMask = binary,
                    samplerPath = selected.filePath,
                    samplerRotationDegrees = selected.sourceOrientationDegrees,
                    diagnostic = ::audit,
                )
                audit("A4 factoryReady=${candidate != null}")
                candidate
            } } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                audit("prepare exception=${error.javaClass.simpleName}")
                throw error
            } finally { maskBytes?.fill(0) }
        }
        val preparation = this
        var maskAssets: kotlinx.coroutines.Deferred<FishScanRenderAssets?>? = null
        suspend fun glyph(name: String) = withContext(Dispatchers.Default) {
            InkRankBuilder.prepare(name, inkTypeface ?: InkGlyphFactory.typeface(appContext.assets))
        }
        var earlyInk: kotlinx.coroutines.Deferred<Pair<InkRankAsset?, List<ShutterParticleSample>>>? = null
        suspend fun prepareText(name:String):Pair<InkRankAsset?,List<ShutterParticleSample>> {
            val ink=glyph(name)
            return ink to withContext(Dispatchers.Default) { SharedShutterAsset.samples(ink,264) }
        }
        try {
            val limit = deadline ?: com.yujian.ai.ai.RecognitionAttemptDeadline(t0)
            var timely: ProductionRecognitionResult? = null
            val combined = withTimeoutOrNull(limit.remainingMs(SystemClock.uptimeMillis())) {
                resolveRevealRecognitionAndMask(
                selected = selected,
                recognize = recognize,
                generateSubject = generateSubject,
                generateSubjectWithConfidence = generateSubjectWithConfidence,
                prepareSubject = prepareSubject,
                t0 = t0,
                onMaskProduced = { ready ->
                    if (ready?.status == SubjectStatus.READY && V131.enabled(attemptKey) &&
                        NaturalCapture.onTime(limit,SystemClock.uptimeMillis())) {
                        V131.mark(attemptKey,"M0_READY")
                        maskAssets = preparation.async { prepareAssets(ready) }
                    }
                },
                onClassified = { classified ->
                    if (NaturalCapture.onTime(limit, SystemClock.uptimeMillis())) timely = classified
                    classified.prediction?.takeIf { V131.enabled(attemptKey) &&
                        resolveRecognitionResultState(it) == RecognitionUiState.RESULT_HIGH }?.let { prediction ->
                        earlyInk = preparation.async { prepareText(prediction.top1.speciesName) }
                    }
                },
                onClassifierReady = { at ->
                    V131.mark(attemptKey,"classifier",at)
                    controller.onClassifierReady(at)
                    timeline.mark("modelDone",at)
                },
                )
            }
            ensureActive()
            if (cancelled) return@LaunchedEffect
            val accepted = timely ?: throw java.util.concurrent.TimeoutException("Recognition attempt deadline")
            val outcome = if (combined != null && (combined.maskCompletedAtMs < 0 ||
                NaturalCapture.onTime(limit, combined.maskCompletedAtMs))) combined else {
                maskAssets?.cancel()
                Log.w(V3_TAG, "V3_MASK_LATE_KEEP_CLASSIFICATION")
                RevealPipelineOutcome(accepted, null, -1L, -1L)
            }
            val result = outcome.result
            fallback=result
            val launch = FlowLaunch(visibleClock.time(SystemClock.uptimeMillis()))
            var refreshed=false
            var playing=false
            suspend fun nextFrame() {
                while (withTimeoutOrNull(3000L) { withFrameMillis { true } } == null) {
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
                    if (refreshed) throw PresentationUnavailable("FRAME_TIMEOUT")
                    refreshed=true
                    drawFrameSeq++
                    renderHost.postInvalidateOnAnimation()
                }
                if (!playing && launch.remaining(visibleClock.time(SystemClock.uptimeMillis()))==0L)
                    throw PresentationUnavailable("PREP_TIMEOUT")
            }
            val subject = outcome.subject
            maskStartedAt = outcome.maskStartedAtMs
            maskCompletedAt = outcome.maskCompletedAtMs
            if (maskStartedAt>=0) V131.mark(attemptKey,"maskStart",maskStartedAt)
            if (maskCompletedAt >= 0) timeline.mark("maskDone",maskCompletedAt)

            V131.boxes(attemptKey, result.detectorRun.detections, result.assessment.primary)
            subject?.productionEvidence?.let {
                V131.note(attemptKey,"runtime" to it.timings,"qualityMs" to it.qualityGateMs,
                    "postprocessMs" to it.postProcessingMs,"grid" to "${it.maskGridWidth}x${it.maskGridHeight}")
            }
            val prediction = result.prediction
            if (prediction != null) {
                speciesName = prediction.top1.speciesName
                alias = scientificName(prediction.top1.speciesKey).orEmpty()
            }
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
                val cause=when {
                    result.detectorRun.detections.isEmpty() -> "NO_DETECTION"
                    prediction==null -> "NO_PREDICTION"
                    else -> "UNTRUSTED_CLASSIFIER"
                }
                V101Receipt.note(attemptKey,"检测" to result.detectorRun.detections.size,
                    "分类" to prediction?.let { resolveRecognitionResultState(it).name })
                maskAssets?.cancel()
                finishWait(cause)
                onFinished(result)
                return@LaunchedEffect
            }

            val primary = result.assessment.primary
            if (!result.ready || primary == null) {
                maskAssets?.cancel()
                finishWait("PRIMARY_UNAVAILABLE")
                onFinished(result)
                return@LaunchedEffect
            }
            val detections = result.detectorRun.detections
            val overlap = NaturalCapture.overlap(primary, detections)
            if (BuildConfig.DEBUG) Log.d("Natural27", "primary=${primary.confidence} boxes=${detections.size} " +
                "legacyCount=${detections.count { it.confidence>=.5f }} overlap=$overlap mask=${subject?.status} " +
                "terminal=${subject?.errorCode?.takeIf(PhotoRevealReceipt::noContour) ?: "OTHER"}")
            val trusted = subject?.trustedContourGeometry?.takeIf { it.isComplete() }
                ?.takeIf { subject.status==SubjectStatus.READY }
            val queuedAssets=maskAssets
            val prepared=if(subject!=null && trusted!=null) {
                if(queuedAssets==null) prepareAssets(subject) else queuedAssets.await()
            } else null
            if(prepared==null) {
                maskAssets?.cancel()
                val terminal = subject?.status == SubjectStatus.FAILED &&
                    subject.trustedContourGeometry == null && PhotoRevealReceipt.noContour(subject.errorCode)
                if(reduceMotion || !terminal) {
                    val failure = when {
                        reduceMotion -> "REDUCED"
                        trusted != null -> "MASK_ASSET_FAILURE"
                        else -> "MASK_UNAVAILABLE"
                    }
                    if (BuildConfig.DEBUG) Log.w("Natural27", "fallback=$failure")
                    finishWait(failure)
                    onFinished(result)
                    return@LaunchedEffect
                }
                onSubjectGeometry(requireNotNull(subject))
                noContour=true
                resolvedProtectedSubject=PhotoDisplayPlanner.protectedSubjectFromDetections(
                    result.detectorRun.detections,result.assessment.primary)
            }
            val roiRect=prepared?.roi ?: Rect(0f,0f,1f,1f)
            val capturedExif = selected.sourceExifOrientation
            val capturedSnapshot = if(prepared==null || trusted==null) null else FishVisualGeometrySnapshot.capture(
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

            val integrity = prepared?.let {
                FishBodyIntegrityClassifier.classify(it.fishBounds,it.maskCoverage,it.aspect,it.edgeCut)
            }
            val reason = when {
                prepared==null || integrity==null -> "NO_CONTOUR"
                !(BuildConfig.R22 || V131.enabled(attemptKey)) || (BuildConfig.V101_QA && V101Receipt.option(attemptKey)?.off != false) -> "V9_DISABLED"
                overlap -> "OVERLAPPING_SUBJECTS"
                !integrity.allowsStandaloneBFace || prepared.edgeCut -> "BODY_${integrity.status}"
                integrity.status != com.yujian.ai.ui.recognition.realm.FishBodyIntegrityStatus.FULL &&
                    !(prepared.roi==Rect(0f,0f,1f,1f) &&
                      (prepared.separated || integrity.reason.startsWith("THIN_BODY") &&
                        prepared.fishBounds.let { it.left>.012f && it.top>.012f && it.right<.988f && it.bottom<.988f })) -> "BODY_${integrity.status}"
                else -> "PREPARING"
            }
            if(prepared!=null && subject!=null && integrity!=null) {
                if(BuildConfig.DEBUG) Log.d("Natural27","input=${selected.bitmap.width}x${selected.bitmap.height} " +
                    "boxes=${detections.size} overlap=$overlap integrity=${integrity.reason} ${prepared.edgeEvidence}")
                V131.note(attemptKey,"runtimeGeneration" to subject.runtimeGeneration,
                    "viewport" to "${view.width}x${view.height}","geometry" to "VERIFIED")
                V101Receipt.note(attemptKey,"M0" to prepared.edgeEvidence,"原始" to integrity.status,
                    "复核" to reason,"边界裁切" to prepared.edgeCut,"蒙版摘要" to subject.geometry?.maskSha256?.take(12),
                    "原因" to integrity.reason,"候选框" to detections.size,"置信" to result.assessment.primary?.confidence)
            }
            val generation = selected.bitmap.generationId
            suspend fun prepareLayer(master: RealmMaster, plate: ScanPlate): Boolean {
                master.markEligibility(reason,reduceMotion)
                if (reason != "PREPARING") return true
                val begin = SystemClock.elapsedRealtimeNanos()
                val epoch = interruptions.get()
                fun stale() = epoch != interruptions.get() || original !== plate || plate.stage.viewport != currentView ||
                    selected.bitmap.isRecycled || selected.bitmap.generationId != generation ||
                    !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                val outcome = withTimeoutOrNull(launch.remaining(visibleClock.time(SystemClock.uptimeMillis()))) {
                    withContext(Dispatchers.Default) {
                        val request = coroutineContext[Job]
                        master.enhance(selected.bitmap,begin) { request?.isActive != true || stale() }
                    }
                } ?: throw PresentationUnavailable("PREP_TIMEOUT")
                ensureActive()
                check(!selected.bitmap.isRecycled && selected.bitmap.generationId==generation)
                if (BuildConfig.DEBUG) Log.d("FlowR1","attempt=$glowId prep=$outcome ms="+
                    (SystemClock.elapsedRealtimeNanos()-begin)/1000000)
                return !stale() && plate.stage.owner==scanKey
            }
            assets = prepared
            // Prepare R4 off-main-thread assets: InkRank BFS map, 264 paired shutter samples, wave flecks.
            val (r4Ink,pairedSamples) = earlyInk?.await() ?: prepareText(prediction.top1.speciesName)
            inkAsset = r4Ink
            shardSamples = pairedSamples
            val primaryDet = result.assessment.primary
            val framingDecision = FishResultFramingPlanner.planSubjectSafeCrop(
                photoWidthPx = selected.bitmap.width,
                photoHeightPx = selected.bitmap.height,
                targetAspect = latestPlacement.heroAspect,
                primaryDetection = primaryDet,
            )
            targetCropRect = framingDecision.sharedCropRect
            // Weight records require data which is first entered on Result, after G.
            val key = prediction.top1.speciesKey
            celebrationTier = R13.tier(reduceMotion,record=false,
                first=firstCatch || knownSpecies?.contains(key)==false,
                trusted=key.isNotBlank() && (firstCatch || knownSpecies!=null))
            if(integrity!=null && subject!=null) {
                FishRealmRuntime.recordIntegrityForAttempt(attemptKey,integrity)
                onSubjectGeometry(subject)
            }
            sceneJob.join()
            shutterJob.join()
            Log.i(V3_TAG,"A4 standalone=${integrity?.allowsStandaloneBFace} scene=${sceneLocked!=null} ink=${r4Ink!=null} " +
                "shutter=${shutterImage!=null} samples=${pairedSamples.size}")
            suspend fun prelude() {
                val stage = original?.stage ?: return
                if (stage.radius<=0 || !BuildConfig.WAIT_GLOW || reduceMotion) return
                val began = SystemClock.uptimeMillis()
                var stalled=0L
                val from = (waitMs.longValue % 6000L).toInt()
                val remaining = (1470L-from+6000L)%6000L
                var p = 0L
                var prev = began
                while(p<1880L) {
                    nextFrame()
                    val now = SystemClock.uptimeMillis()
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                        original?.stage?.viewport==currentView && (p==0L || draws.prelude==p)) {
                        stalled=0L
                        p = minOf(1880L,p+(now-prev).coerceIn(1,48))
                        preludeMs.longValue = p
                        edgeMs.longValue = if (p<1350)
                            (from + remaining*p/1350) else 1470L
                    } else if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                        stalled+=minOf(now-prev,100L)
                    }
                    if(stalled>3000L) throw PresentationUnavailable("PRELUDE_TIMEOUT")
                    prev=now
                }
            }
            suspend fun scanOnly(cause:String) {
                finishWait(cause)
                if (!reduceMotion) {
                    prelude()
                    val at=SystemClock.uptimeMillis()
                    controller.onMaskReady(at)
                    val clock=FlowClock(at,6200)
                    var lastCanvas=at
                    visibleClock.start(at)
                    frame=controller.frame(at)
                    while(clock.position<2420) {
                        nextFrame()
                        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
                        val foreground=visibleClock.time(SystemClock.uptimeMillis())
                        if(draws.submitted==clock.position) lastCanvas=foreground
                        if(foreground-lastCanvas>3000L) break
                        val elapsed=clock.advance(foreground,draws.submitted==clock.position)
                        drawFrameSeq++
                        frame=controller.frame(at+elapsed).copy(sceneVisible=false)
                    }
                }
                activeCollector?.cancel(cause)
                if(BuildConfig.DEBUG) Log.d("FlowR1","attempt=$glowId scanOnly=$cause "+draws.summary())
                onFinished(result)
            }
            if (reduceMotion || sceneLocked == null || r4Ink == null ||
                r4Ink.strokes.isEmpty() || shutterImage == null) {
                if(prepared==null) { finishWait("RESOURCE_UNAVAILABLE"); onFinished(result); return@LaunchedEffect }
                scanOnly(when {
                    reduceMotion -> "REDUCED"
                    sceneLocked==null -> "SCENE_UNAVAILABLE"
                    r4Ink==null || r4Ink.strokes.isEmpty() -> "INK_UNAVAILABLE"
                    else -> "SHUTTER_UNAVAILABLE"
                })
                return@LaunchedEffect
            }
            var realm = requireNotNull(sceneLocked)
            var safePeak=1f
            if(prepared!=null && subject!=null) while (true) {
                val plate = original
                if (plate == null || plate.stage.viewport != currentView) {
                    nextFrame()
                    continue
                }
                val stage = plate.stage
                if (stage.protection == null && prepared.roi == Rect(0f,0f,1f,1f) && V131.enabled(attemptKey)) {
                    // The union protects the entire verified mask and other plausible fish.
                    val enclosure = detections.fold(prepared.fishBounds) { box, det ->
                        if (det.confidence < .35f) box else det.box.normalized().let { b ->
                            Rect(minOf(box.left,b.x1),minOf(box.top,b.y1),maxOf(box.right,b.x2),maxOf(box.bottom,b.y2))
                        }
                    }
                    val framed = NaturalFraming.select(stage,enclosure,protectMotion=reason=="PREPARING")
                    if (framed !== stage) {
                        val next = withContext(Dispatchers.Default) { ScanPlate.prepare(framed,selected.bitmap) }
                        if (currentView != stage.viewport || original !== plate) continue
                        if (BuildConfig.DEBUG) Log.d("Natural27","projection=${if(framed.radius==0f) "FILL" else "FRAME"} " +
                            "src=${stage.sourceWidth}x${stage.sourceHeight} before=${stage.photo} after=${framed.photo} fish=${framed.map(prepared.fishBounds)}")
                        val startBox = stage.photo
                        val endBox = framed.photo
                        if (startBox != endBox && !reduceMotion) {
                            val zoom = FlowClock(0,7800)
                            val began = visibleClock.time(SystemClock.uptimeMillis())
                            try {
                                while (zoom.position < 360L && original===plate && currentView==stage.viewport) {
                                    nextFrame()
                                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
                                    val elapsed=visibleClock.time(SystemClock.uptimeMillis())-began
                                    val u=R13.ease(0f,360f,zoom.advance(elapsed,true).toFloat())
                                    reframe.value=androidx.compose.ui.geometry.lerp(startBox,endBox,u)
                                }
                            } finally { reframe.value=null }
                        }
                        if (currentView != stage.viewport || original !== plate) continue
                        original=next
                        timeline.retain(next)
                        timeline.projection(framed)
                        continue
                    }
                }
                realm = realm.forViewport(stage.viewport)
                if(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    nextFrame()
                    continue
                }
                val candidate = withContext(Dispatchers.Default) {
                    makeWave(plate,prepared,realm,subject.geometry?.maskSha256.orEmpty(),reason!="PREPARING")
                }
                if (stage.viewport != currentView || original !== plate) continue
                if (candidate?.master!=null && !prepareLayer(candidate.master,plate)) continue
                val limit = stage.bounce(prepared.fishBounds,prepared.centroid)
                safePeak = limit.peak
                controller.setSafeScalePeak(safePeak)
                timeline.projection(stage,limit)
                Log.i(V3_TAG, "R8_PROJECTION reason=${stage.reason} photo=${stage.photo} " +
                    "fade=${stage.fadeStart}..${stage.fadeEnd} fish=${stage.map(prepared.fishBounds)} " +
                    "centroid=${stage.map(prepared.centroid)} scale=$safePeak edge=${limit.edge}")
                sceneLocked = realm
                wave = candidate
                V101Receipt.note(attemptKey,"场景" to realm.scene.id,"时长" to realm.duration,
                    "准备" to reason, "提前" to false)
                resolvedProtectedSubject = withContext(Dispatchers.Default) {
                    val masterSpec = candidate?.master?.spec
                    if (masterSpec != null) {
                        PhotoDisplayPlanner.protectedSubjectFromSpec(
                            spec = masterSpec,
                            maskBitmap = prepared.fishCutout.asAndroidBitmap(),
                        )
                    } else {
                        val detSubject = PhotoDisplayPlanner.protectedSubjectFromDetections(
                            detections = result.detectorRun.detections,
                            primary = primaryDet,
                        )
                        if (detSubject.isTrusted) {
                            detSubject
                        } else {
                            ProtectedSubjectGeometry(
                                normalizedEnvelope = prepared.fishBounds,
                                source = ProtectedEnvelopeSource.REAL_MASK,
                            )
                        }
                    }
                }
                break
            }
            Log.i(V3_TAG,"A4 wave=${wave!=null} r14Enabled=${RealmMaster.enabled} master=${wave?.master!=null}")
            if (prepared!=null && wave==null) {
                scanOnly(if (wave == null) "MISSING_CONTOUR_FIELD" else "R14_PREPARATION_FAILED")
                return@LaunchedEffect
            }
            while (SystemClock.uptimeMillis() - t0 < 120L || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                nextFrame()
            }
            nextFrame()
            ensureActive()
            finishWait("REVEAL")
            if(prepared!=null) prelude() else {
                // Continue the current outer-edge phase. H never enters the convergence prelude.
                edgeMs.longValue=waitMs.longValue-FlowR2MainLight.edgeClock(0f)
            }
            while (true) {
                val target = resultHeroPlan
                val pending = launch.missing(
                    photo = photoDraw.isCompleted && original?.stage?.owner == scanKey &&
                        currentView == original?.stage?.viewport,
                    mask = assets === prepared,
                    // Wave is published only after prepareLayer returns, including safe static decisions.
                    tailResolved = noContour || wave?.optics?.source?.let { it!=LightSource.NONE }==true,
                    name = inkAsset === r4Ink && currentInkTarget?.isEmpty == false,
                    form = target != null && target.photoIdentity == selected.imageId &&
                        target.photoVersion == (selected.photoIdentity?.photoContentVersion ?: 0L) &&
                        kotlin.math.abs(target.viewportWidthPx - currentView.width) < 1f,
                    resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                ) ?: break
                if (launch.stalled(visibleClock.time(SystemClock.uptimeMillis()), pending)) {
                    activeCollector?.cancel("UNAVAILABLE_$pending")
                    if (BuildConfig.DEBUG) Log.w("FlowR1", "attempt=$glowId missing=$pending")
                    onFinished(result)
                    return@LaunchedEffect
                }
                nextFrame()
            }
            playing=true
            val start = SystemClock.uptimeMillis()
            if (PageMatte.enabled && (realm.back != null || V131.enabled(attemptKey))) {
                controller.lockComparisonClock(realm.duration)
                wave?.master?.lockPresentation(realm.duration)
            }
            if(wave?.onPhoto!=false) controller.setSafeScalePeak(1f)
            if(BuildConfig.DEBUG) Log.d("FlowR27","mode="+(wave?.optics?.motion(wave?.onPhoto==false,
                wave?.master?.motion?.route) ?: CaptureMotion.PHOTO)+" source="+
                (wave?.optics?.source ?: LightSource.NONE)+" cause="+reason+" scene="+realm.scene.id)
            V101Receipt.note(attemptKey,"S0" to start,"等待ms" to start-t0,
                "分割ms" to maskCompletedAt-maskStartedAt)
            V131.mark(attemptKey,"S",start)
            timeline.mark("showStart", start)
            timeline.reportTiming("reveal")
            visibleClock.start(start)
            controller.onMaskReady(start)
            controller.onResultPrepared(start)
            frame = controller.frame(start)
            if(prepared!=null) R4EventLogger.log(attemptKey, selected.imageId,"SCAN_START",
                controller.sAtMs-t0,"FishScanRevealScene")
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

            val displayClock=FlowClock(start,controller.timeline.sToOrderBudgetMs.toInt(),wave?.master?.turnDurationMs ?: 640)
            if (BuildConfig.DEBUG) Log.d("FlowR1","attempt=$glowId source="+
                (if(selected.source=="gallery") "gallery" else "camera")+" frame="+
                (original?.stage?.radius!=0f)+" duration="+controller.timeline.sToOrderBudgetMs+" eligibility="+reason)
            var lastIssued=start
            var lastStage = FishScanStage.CAPTURE_READY
            var lastOrbitBeat = -1
            var lastWaveBeat = -1
            var confettiSeen = false
            var nameSeenAt = -1L
            var loop1Logged = false
            var loop2Logged = false
            var handoffLogged = false
            var loopFrameSeq = 0L
            while (true) {
                nextFrame()
                loopFrameSeq += 1L
                drawFrameSeq = loopFrameSeq
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
                val visibleNow = visibleClock.time(SystemClock.uptimeMillis())
                val delivered = draws.submitted==displayClock.position && currentView==original?.stage?.viewport
                if (delivered) lastIssued=visibleNow
                if (visibleNow-lastIssued>3000L && !refreshed) {
                    refreshed=true
                    lastIssued=visibleNow
                    drawFrameSeq++
                    renderHost.postInvalidateOnAnimation()
                } else if (visibleNow-lastIssued>3000L) {
                    activeCollector?.cancel("CANVAS_UNAVAILABLE")
                    Log.w("FlowR1","attempt=$glowId CANVAS_UNAVAILABLE")
                    onFinished(result)
                    return@LaunchedEffect
                }
                if (BuildConfig.DEBUG && delivered) Log.d("Natural27","submitted=${displayClock.position} active=${visibleNow-start}")
                val now=start+displayClock.advance(visibleNow,delivered)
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
                if (nameSeenAt < 0L && inkDraw.isCompleted) {
                    val (drawn, center) = inkDraw.await()
                    nameSeenAt = drawn
                    timeline.mark("fullInkDraw",drawn)
                    controller.onNameFullyDrawn(now)
                    R4EventLogger.log(attemptKey, selected.imageId, "INK_FULL", drawn - t0, "FishScanRevealScene",
                        extra = """"centerPx":[${center.x},${center.y}]""")
                }
                if (!handoffLogged && current.transition > 0f) {
                    handoffLogged = true
                    timeline.mark("handoffStart",SystemClock.uptimeMillis())
                    R4EventLogger.log(attemptKey, selected.imageId, "HANDOFF_START", now - t0, "FishScanRevealScene")
                }
                if (current.transition >= 1f) break
            }
            val transitionEnd = SystemClock.uptimeMillis()
            val receipts = withTimeoutOrNull(1500L) { finalDraw.await() to formDraw.await() }
            val committed = receipts?.let { maxOf(it.first,it.second) }
            val doneAt = SystemClock.uptimeMillis()
            if(BuildConfig.DEBUG) Log.d("FlowR1","attempt=$glowId "+draws.summary()+
                " final="+finalDraw.isCompleted+" form="+formDraw.isCompleted+" ink="+inkDraw.isCompleted)
            if (committed != null) timeline.mark("showFinalDraw",committed)
            val evidence = if(prepared==null || subject==null || trusted==null) null else RecognitionV3RevealEvidence(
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
            val sealedReceipt = if (activeBindingKey != null) {
                activeCollector?.seal(activeBindingKey, doneAt)
            } else null
            if(prepared==null) {
                Log.i(V3_TAG,"R27 H no contour receipt applicable")
            } else if (sealedReceipt == null) {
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
            val sealedAt = SystemClock.uptimeMillis()
            // Preserve actual Canvas observations even when the handoff fails.
            wave?.master?.reportDraw()
            receipts?.let {
                V131.mark(attemptKey,"finalDraw",it.first)
                V131.mark(attemptKey,"formDraw",it.second)
            }
            V131.note(attemptKey,"sealed" to (sealedReceipt!=null),"ink" to (nameSeenAt>=0))
            V101Receipt.note(attemptKey,"末幅提交ms" to committed?.minus(controller.sAtMs),
                "描边" to (sealedReceipt?.let { "SEALED ${it.pass1.frameCount}/${it.pass2.frameCount}" }
                    ?: activeCollector?.lastRejectReason ?: "NO_COLLECTOR"),
                "证据" to "Canvas，屏幕未证实")
            val photoReceipt = if (noContour && receipts != null && nameSeenAt >= 0) {
                PhotoRevealReceipt(
                    RecognitionRevealKey(recognitionSessionId.orEmpty(), recognitionAttemptId.orEmpty()),
                    selected.imageId, selected.photoSha256, selected.photoIdentity?.photoContentVersion ?: 0L,
                    prediction.top1.speciesKey, prediction.top1.speciesName, subject?.errorCode.orEmpty(),
                    t0, nameSeenAt, receipts.first, receipts.second
                )
            } else null
            if (committed == null || nameSeenAt < 0L ||
                (noContour && (photoReceipt == null || !onPhotoReveal(photoReceipt))) ||
                (!noContour && (sealedReceipt == null || evidence==null || !onV3RevealEvidence(evidence)))) {
                V131.note(attemptKey,"exit" to "HANDOFF_REJECTED")
                V101Receipt.complete(attemptKey,"HANDOFF_REJECTED")
                Log.w(V3_TAG, "V3_HANDOFF_REJECTED attempt=$attemptKey")
                onFinished(result)
                return@LaunchedEffect
            }
            val finalizedSnapshot = capturedSnapshot?.copy(receipt = sealedReceipt)
            controller.onHandedOff(doneAt)
            val handoffAssets = assets
            var publishedAt: Long? = null
            if (handoffAssets != null || noContour) {
                val detached=wave?.onPhoto==false && wave?.master?.approved==true
                val fish=handoffAssets?.fishCutout?.takeIf { detached }
                val finalPlan = latestTargetPlan ?: PhotoDisplayPlanner.solve(
                    PhotoDisplayRequest(
                        photoIdentity = selected.imageId,
                        photoVersion = selected.photoIdentity?.photoContentVersion ?: 0L,
                        uprightWidthPx = selected.bitmap.width,
                        uprightHeightPx = selected.bitmap.height,
                        exifOrientation = capturedExif,
                        stage = PhotoDisplayStage.RESULT_A,
                        availableWidthPx = latestViewport.first.coerceAtLeast(1f),
                        maxAvailableHeightPx = latestMaxHeroPx,
                        minHeroHeightPx = latestMinHeroPx,
                        protectedSubject = latestProtectedSubject,
                    ),
                )
                val sharedCrop = finalPlan.sourceCropRect.takeIf {
                    it.width < selected.bitmap.width - 0.5f || it.height < selected.bitmap.height - 0.5f
                }
                FishScanResultHandoff.publish(
                    FishScanResultHandoff.Frame(
                        session = recognitionSessionId,
                        viewportHeightPx = currentView.height,
                        photoSha = selected.photoSha256,
                        version = selected.photoIdentity?.photoContentVersion ?: 0L,
                        ink = r4Ink.inkImage,
                        inkGeometry = r4Ink.geometry(),
                        soft = handoffAssets?.flatBackground,
                        realm = (realm.back?.image ?: realm.image).takeIf { detached },
                        master = wave?.master?.takeIf { detached },
                        verifiedMaskSha = subject?.maskSha256?.takeIf { detached },
                        captureTime = captureTime,
                        imageId = selected.imageId,
                        speciesName = prediction.top1.speciesName,
                        cutout = fish,
                        cutoutWidthPx = fish?.width ?: 0,
                        cutoutHeightPx = fish?.height ?: 0,
                        tintArgb = 0xFFC6DED8.toInt(),
                        nameInkArgb = 0xFF082E3B.toInt(),
                        photoAspect = heightOverWidth.let { 1f/it },
                        handedOffAtMs = doneAt,
                        sceneId = sceneLocked?.scene?.key?.takeIf { detached },
                        sharedCropRect = sharedCrop,
                        layoutVersion = 1,
                        inkCenterNormX = if (SharedShutterAnchor.active) SharedShutterAnchor.centerNormX else 0.5f,
                        inkCenterNormY = if (SharedShutterAnchor.active) SharedShutterAnchor.centerNormY else 0.845f,
                        celebrationTier = celebrationTier.name,
                        safeBouncePeak = controller.safeScalePeak,
                        attemptId = attemptKey,
                        visualSnapshot = finalizedSnapshot,
                        exifOrientation = capturedExif,
                        displayPlan = finalPlan,
                        protectedSubject = finalPlan.protectedSubjectGeometry,
                        visual=latestMeasures.last?.copy(overlayOwnsInk=false),
                        water=latestWater,
                    ),
                )
                scanKey?.let { bridge?.arm(it) }
                publishedAt = SystemClock.uptimeMillis()
                Log.i(
                    V3_TAG,
                    "V3_RESULT_HANDOFF_PUBLISHED image=${selected.imageId} " +
                        "species=${prediction.top1.speciesName} sceneId=${sceneLocked?.scene?.key ?: "NONE"} " +
                        "cutout=${fish!=null} " +
                        "framing=${framingDecision.mode.name} crop=$sharedCrop " +
                        "safePeak=${round3(controller.safeScalePeak)} ts=$publishedAt",
                )
            }
            Log.i(V3_TAG, "V91_RECEIPTS attempt=$attemptKey s=${controller.sAtMs} transition=$transitionEnd " +
                "fish=${receipts?.first} form=${receipts?.second} last=$committed seal=$sealedAt " +
                "published=$publishedAt")
            R4EventLogger.log(
                attemptKey,
                selected.imageId,
                "HANDOFF_DONE",
                (publishedAt ?: SystemClock.uptimeMillis()) - t0,
                "FishScanRevealScene",
                extra = """"sceneId":"${sceneLocked?.scene?.key ?: "NONE"}","scale":${round3(controller.safeScalePeak)}""",
            )
            Log.i(
                V3_TAG,
                "V3_BUDGET t0=0 s=${controller.sAtMs - t0} revealMs=${doneAt - controller.sAtMs} r=${controller.rAtMs - t0} " +
                    "h=${controller.hAtMs - t0} o=${doneAt - t0} " +
                    "maskStart=${maskStartedAt - t0} maskDone=${maskCompletedAt - t0} " +
                    "prepare=${prepared?.prepareMs} name=${nameSeenAt - t0} " +
                    "budget=${controller.timeline.sToOrderBudgetMs} " +
                    "contour=${prepared!=null} species=${prediction.top1.speciesName}",
            )
            publishedAt?.let { V131.mark(attemptKey,"publish",it) }
            V101Receipt.note(attemptKey,"交接ms" to publishedAt?.minus(controller.sAtMs))
            V101Receipt.complete(attemptKey,"交接")
            onFinished(result)
        } catch (cancelled: CancellationException) {
            if (waiting && com.yujian.ai.recognition.ui.BuildConfig.DEBUG) {
                Log.d("YJWaitGlow", "attempt=$glowId exit=CANCELLED elapsed=${SystemClock.uptimeMillis() - t0}")
            }
            V131.cancel(attemptKey)
            V101Receipt.complete(attemptKey,"取消")
            drawReceiptCollector?.cancel("CANCELLED")
            throw cancelled
        } catch (failure: PresentationUnavailable) {
            finishWait("PRESENTATION_UNAVAILABLE")
            drawReceiptCollector?.cancel(failure.message.orEmpty())
            Log.w("FlowR27","presentation incomplete: ${failure.message}")
            if (!cancelled) fallback?.let { onFinished(it) } ?: onFailure(failure)
        } catch (error: Throwable) {
            drawReceiptCollector?.cancel("FAILED")
            Log.e(V3_TAG, "V3_FAILED image=${selected.imageId}", error)
            finishWait("FAILED")
            if (!cancelled) onFailure(error)
        }
    }

        if (selected != null) {
            val visible = original
            val directDraw = PageMatte.enabled
            val initialFrame = remember(scanKey) { FishScanFrame(FishScanStage.PHOTO_STABLE, 0f) }
            val handoff by remember(scanKey) { androidx.compose.runtime.derivedStateOf { frame.h440Ms } }
            if (visible == null) PendingCrystal(timeline,view) else FishScanRevealOverlay(
                photo = remember(selected.bitmap) { selected.bitmap.asImageBitmap() },
                environment = environment,
                assets = assets,
                frame = if (directDraw) initialFrame else frame,
                liveFrame = if (directDraw) ({ frame }) else null,
                liveSequence = if (directDraw) ({ drawFrameSeq }) else null,
                speciesName = speciesName,
                typeface = inkTypeface ?: Typeface.DEFAULT_BOLD,
                modifier = Modifier.fillMaxSize(),
                sceneCrop = sceneLocked?.crop,
                shutterImage = shutterImage,
                shardSamples = shardSamples,
                inkAsset = inkAsset,
                wave = wave, noContour=noContour, water=water,
                celebrationTier = celebrationTier,
                resultHeroRect = activeTargetPlan?.heroRect ?: heroPlacement.heroRectPx,
                resultTitleCenter = inkTarget?.center ?: heroPlacement.titleCenterPx,
                resultTitleWidthPx = inkTarget?.width ?: heroPlacement.titleWidthPx,
                targetCropRect = activeTargetPlan?.sourceCropRect ?: targetCropRect,
                targetPhotoPlan = activeTargetPlan,
                drawReceiptCollector = drawReceiptCollector,
                drawReceiptKey = drawReceiptKey,
                drawFrameSeq = if (directDraw) -1L else drawFrameSeq,
                timeline = timeline,
                original = visible, reframe = reframe,
                waitElapsedMs = waitMs, draws=draws, preludeMs=preludeMs, edgeMs=edgeMs,
                waitActive = waiting && !cancelled,
                reduceMotion = reduceMotion,
                onPhotoDrawn = {
                    if (!photoDraw.isCompleted) {
                        val at = SystemClock.uptimeMillis()
                        timeline.mark("firstPhotoDraw", at)
                        // A still held by the camera can already own the first original.draw.
                        val originalDraw = timeline.snapshot()["firstPhotoDraw"] ?: at
                        if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG) {
                            val key = recognitionAttemptId?.takeIf(String::isNotBlank) ?: "image:${selected.imageId}"
                            Log.d("YJWaitGlow", "attempt=${key.hashCode().toUInt().toString(16)} firstPhotoDraw=$originalDraw overlayCallback=$at")
                        }
                        timeline.submitted(renderHost, photo = true)
                        photoDraw.complete(originalDraw)
                    }
                },
                onInkDrawn = { if (!inkDraw.isCompleted) inkDraw.complete(SystemClock.uptimeMillis() to it) },
                onFinalDrawn = { if (!finalDraw.isCompleted) finalDraw.complete(SystemClock.uptimeMillis()) },
            )
            // Measure the read-only form with the correct photo and bounds before
            // the final transition. Do not expose it to the screen or accessibility
            // until the actual handoff. The interactive Result still owns edits.
            if (noContour || assets != null && activeMaskBounds != null) {
                val fields = remember(
                    captureTime,
                    heightOverWidth,
                    alias,
                    selected.source,
                    selected.imageId,
                    selected.bitmap.width,
                    selected.bitmap.height,
                    selected.sourceExifOrientation,
                    activeMaskBounds,
                    activeMaskSource,
                    activeProtectedSubject,
                ) {
                    ResultFields(
                        time = captureDisplayTime(captureTime),
                        galleryDefault = selected.source == "gallery",
                        alias = alias,
                        heightOverWidth = heightOverWidth,
                        protectedBoundsNorm = activeMaskBounds,
                        protectedSource = activeMaskSource,
                        uprightWidthPx = selected.bitmap.width,
                        uprightHeightPx = selected.bitmap.height,
                        photoIdentity = selected.imageId,
                        photoVersion = selected.photoIdentity?.photoContentVersion ?: 0L,
                        exifOrientation = selected.sourceExifOrientation,
                        protectedSubject = activeProtectedSubject,
                    )
                }
                val visibleForm = handoff > 0f
                val visual=inkAsset?.let { ink ->
                    val target = inkTarget ?: return@let null
                    val destination = inkDestination(visible?.stage?.unit ?: view.unit, ink.aspect, visible?.stage?.viewport?.shutter ?: view.shutter,
                        target.center, target.width, handoff * 520f / 440f).translate(viewportOrigin)
                    val safe = Rect(view.safeLeft, view.safeTop, vpW - view.safeRight,
                        vpH - safeInsets.getBottom(density)).translate(viewportOrigin)
                    FlowR2VisualFrame(selected.imageId,selected.photoIdentity?.photoContentVersion ?: 0L,
                        measures.epoch,Rect.Zero,0f,safe,density.density,true).project(
                            Rect(0f,0f,ink.width.toFloat(),ink.height.toFloat()),ink.alphaBounds,ink.baseline,destination)
                }
                val form = if (visibleForm) Modifier else Modifier.clearAndSetSemantics {}
                androidx.compose.foundation.layout.Box(form.fillMaxSize().drawWithContent {
                    if (visibleForm) {
                        drawContent()
                        measures.last=visual
                        if (frame.transition >= 1f && !formDraw.isCompleted) formDraw.complete(SystemClock.uptimeMillis())
                    }
                }) {
                    ResultSurface(
                        fields = fields,
                        speciesName = speciesName.orEmpty(),
                        actions = null,
                        h = handoff,
                        visual=visual,
                        onVisualField=measures::field,
                        onHeroPlanResolved = { resultHeroPlan = it },
                        // Measure only. The reveal overlay paints the sole visible inscription.
                        name = { slot ->
                            androidx.compose.foundation.layout.Box(slot.fillMaxSize().onGloballyPositioned {
                                val start = it.positionInWindow()
                                titleSlot = Rect(start, start + Offset(it.size.width.toFloat(), it.size.height.toFloat()))
                            })
                        },
                        locationPrompt = null,
                    )
                }
            }
            WaitControls(if (acknowledgedWait && !cancelled && waitControls.message != null)
                ScanWait(rfTitle(21),false) else waitControls, cancelled,visible?.stage?.viewport ?: view, onLeft = {
                if (waiting && cancelled) onRetryScan()
                else if (waiting) {
                    cancelled = true
                    onCancelScan()
                }
            }, onRight = { if (waiting && cancelled) onReselect() else acknowledgedWait = true })
        }
    }
}

internal fun FishRealmRuntime.LockedScene.forViewport(view: ScanViewport) = copy(
    crop = if (back != null) com.yujian.ai.ui.recognition.realm.RealmPairs.crop(
        scene, sourceWidth, sourceHeight, view.width, view.height
    ) else FishRealmCrop.keepSurfaceBand(FishRealmCrop.cover(
        sourceWidth = sourceWidth, sourceHeight = sourceHeight, targetWidth = view.width, targetHeight = view.height,
        anchorX = scene.anchorX, anchorY = scene.anchorY), sourceHeight = sourceHeight))

internal fun makeWave(plate: ScanPlate, prepared: FishScanRenderAssets, realm: FishRealmRuntime.LockedScene, maskSha: String, photoOnly:Boolean=false, ready: ((RealmMaster) -> Unit)? = null): ScanWave? {
    val stage = plate.stage
    val view = stage.viewport
    val fish = stage.map(prepared.fishBounds)
    val pivot = stage.map(prepared.centroid)
    val waveY = FishScanWaveProfile.r4SafePivot(pivot.y,fish.bottom,view.shutter.y - view.diameter/2,12*stage.unit)
    val master = if(photoOnly) null else try {
        RealmMaster.build(stage, prepared, realm, maskSha)
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Log.w(V3_TAG, "R14 master unavailable, keep original result type=${error.javaClass.simpleName}")
        null
    }
    if (master != null) ready?.invoke(master)
    val edges = FishContourDistanceField.build(prepared, view.width, view.height, stage.normalizedPhoto, 640)
        ?: FishContourDistanceField.build(prepared,view.width,view.height,stage.normalizedPhoto,384)
        ?: return null
    val bitmap=prepared.fishCutout.asAndroidBitmap()
    val grid=FishWorkGrid.choose(bitmap.width,bitmap.height,0f) ?: return null
    val light=FlowR2MainLight.from(grid.sample(bitmap),grid.width,grid.height)
    if(light.source==LightSource.NONE) return null
    return ScanWave(edges,stage,plate.frozen,realm.image.asAndroidBitmap(),realm.crop,
        view.width,view.height,Offset(pivot.x,waveY),master,light,
        master?.spec?.fish ?: Rect(stage.sourceToWindow.map(prepared.cutoutSrcPx.topLeft),
            stage.sourceToWindow.map(prepared.cutoutSrcPx.bottomRight)),master==null,
        TailWater.lockAt(realm.duration-520f))
}

private class PresentationUnavailable(reason:String) : IllegalStateException(reason)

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
    onClassified: (ProductionRecognitionResult) -> Unit = {},
    onMaskProduced: (FishSubjectResult?) -> Unit = {},
    uptimeMs: () -> Long = { SystemClock.uptimeMillis() },
    logInfo: (String) -> Unit = { msg -> Log.i(V3_TAG, msg) },
    logError: (String, Throwable) -> Unit = { msg, err -> Log.e(V3_TAG, msg, err) },
): RevealPipelineOutcome {
    var maskStartedAt = -1L
    var maskCompletedAt = -1L
    val primaryRef = CompletableDeferred<FishDetection?>()
    val (result, subject) = coroutineScope {
        // complete() is the single admission point. The producer can be queued
        // after the classifier finishes without triggering a second segment.
        val maskProducer = async {
            val primary = primaryRef.await() ?: return@async null
            maskStartedAt = uptimeMs()
            val resolved = try {
                when {
                    generateSubjectWithConfidence != null ->
                        generateSubjectWithConfidence(selected, primary.box, primary.confidence)
                    generateSubject != null ->
                        generateSubject(selected, primary.box)
                    else -> null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                logError("V3_MASK_FAILED", error)
                null
            }
            ensureActive()
            maskCompletedAt = uptimeMs()
            onMaskProduced(resolved)
            resolved
        }
        val warmup = prepareSubject?.let { prepare ->
            launch {
                try { prepare(selected) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { logInfo("V3_PREPARE_UNAVAILABLE") }
            }
        }
        try {
            val recognition = async {
                recognize { progress ->
                    val assessment = progress.assessment
                    val primary = assessment?.primary
                    if (primary != null && assessment.isClassifierEligible && primaryRef.complete(primary)) {
                        logInfo("V3_PRIMARY_READY confidence=${primary.confidence} queued=${uptimeMs() - t0}ms")
                    }
                }
            }
            val finished = recognition.await()
            onClassifierReady(uptimeMs())
            onClassified(finished)
            primaryRef.complete(finished.assessment.primary)
            finished to maskProducer.await()
        } finally {
            warmup?.cancel()
            primaryRef.cancel()
            maskProducer.cancel()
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

private fun InkRankAsset.geometry() = ResultInkGeometry(width, height, alphaBounds, baseline)
