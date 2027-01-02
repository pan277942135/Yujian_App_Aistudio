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
    val scanKey = remember(selected,recognitionSessionId,recognitionAttemptId) {
        selected?.scanOwner(recognitionSessionId.orEmpty(),recognitionAttemptId.orEmpty())
    }
    val appContext = LocalContext.current.applicationContext
    var frame by remember(scanKey) { mutableStateOf(FishScanFrame(FishScanStage.PHOTO_STABLE, 0f)) }
    var assets by remember(scanKey) { mutableStateOf<FishScanRenderAssets?>(null) }
    var beamHeading by remember(scanKey) { mutableStateOf(Offset.Unspecified) }
    var alias by remember(scanKey) { mutableStateOf("") }
    var speciesName by remember(scanKey) { mutableStateOf<String?>(null) }
    // K02: the water world and the brush face are ready before the first reveal frame.
    var environment by remember(scanKey) { mutableStateOf<ImageBitmap?>(null) }
    // The one fish-realm scene this attempt locked (V3.2 R2 §05). Null = conservative photo path.
    var sceneLocked by remember(scanKey) { mutableStateOf<FishRealmRuntime.LockedScene?>(null) }
    var inkTypeface by remember(scanKey) { mutableStateOf<Typeface?>(null) }
    var shutterImage by remember(scanKey) { mutableStateOf<ImageBitmap?>(null) }
    var inkAsset by remember(scanKey) { mutableStateOf<InkRankAsset?>(null) }
    var shardSamples by remember(scanKey) { mutableStateOf<List<ShutterParticleSample>>(emptyList()) }
    var wave by remember(scanKey) { mutableStateOf<ScanWave?>(null) }
    var celebrationTier by remember(scanKey) { mutableStateOf(FishScanCelebrationTier.NORMAL) }
    var drawReceiptCollector by remember(scanKey) { mutableStateOf<FishDrawReceiptCollector?>(null) }
    var drawReceiptKey by remember(scanKey) { mutableStateOf<String?>(null) }
    var drawFrameSeq by remember(scanKey) { mutableStateOf(-1L) }
    var targetCropRect by remember(scanKey) { mutableStateOf<Rect?>(null) }
    var resolvedProtectedSubject by remember(scanKey) { mutableStateOf(ProtectedSubjectGeometry()) }
    var viewportOrigin by remember(scanKey) { mutableStateOf(Offset.Zero) }
    var mainBox by remember(scanKey) { mutableStateOf<Rect?>(null) }
    var allBoxes by remember(scanKey) { mutableStateOf<Rect?>(null) }
    var resultHeroPlan by remember(scanKey) { mutableStateOf<PhotoDisplayPlan?>(null) }

    val timeline = remember(scanKey) { GalleryLight.claim(scanKey) }
    val display=androidx.compose.runtime.saveable.rememberSaveable(scanKey,
        saver=androidx.compose.runtime.saveable.Saver<CaptureBackdrop,LongArray>(
            save={it.save()},restore={CaptureBackdrop.restore(it)})) { timeline.exposure() }
    androidx.compose.runtime.SideEffect {
        timeline.display=display
        GalleryLight.assets=appContext.assets
    }
    androidx.compose.runtime.DisposableEffect(display) {
        onDispose {
            if (BuildConfig.DEBUG) android.util.Log.d("Capture03","exit token=${display.token} key=${display.effective}")
        }
    }
    val renderHost = androidx.compose.ui.platform.LocalView.current
    var original by remember(scanKey) { mutableStateOf(timeline.staged?.takeIf { it.stage.owner == scanKey }) }
    val captureTime = remember(scanKey) {
        selected?.takeIf { it.source.contains("camera",true) }?.captureTimestampEpochMs ?: System.currentTimeMillis()
    }
    val photoDraw = remember(scanKey) { CompletableDeferred<Long>() }
    val inkDraw = remember(scanKey) { CompletableDeferred<Pair<Long, androidx.compose.ui.geometry.Offset>>() }
    val watch=remember(scanKey) { RevealWatch(scanKey?.attempt.orEmpty()) }
    val terminal=remember(scanKey) { java.util.concurrent.atomic.AtomicBoolean() }
    val latestOwner by rememberUpdatedState(scanKey)
    val deliverResult by rememberUpdatedState(onFinished)
    val deliverFailure by rememberUpdatedState(onFailure)
    val currentReduce by rememberUpdatedState(reduceMotion)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var noContour by remember(scanKey) { mutableStateOf(false) }
    val draws=remember(scanKey) { FlowDraws(watch) }
    val preludeMs=remember(scanKey) { mutableLongStateOf(-1L) }
    val edgeMs=remember(scanKey) { mutableLongStateOf(0L) }
    val visibleClock = remember(scanKey) { ForegroundClock() }
    val interruptions = remember(scanKey) { java.util.concurrent.atomic.AtomicLong() }
    DisposableEffect(lifecycle,scanKey) {
        watch.resume(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        val observer = LifecycleEventObserver { _, event ->
            if (event==Lifecycle.Event.ON_PAUSE || event==Lifecycle.Event.ON_RESUME)
                watch.resume(event==Lifecycle.Event.ON_RESUME)
            if (event==Lifecycle.Event.ON_PAUSE) interruptions.incrementAndGet()
            visibleClock.visibility(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED), SystemClock.uptimeMillis())
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    DisposableEffect(scanKey) {
        onDispose {
            watch.close()
            wave?.master?.retirePending()
            if (terminal.compareAndSet(false,true)) {
                drawReceiptCollector?.cancel("DISPOSED")
                scanKey?.let { V131.cancel(it.attempt) }
            }
        }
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
        val fallbackPlan = remember(scanKey, selected?.imageId, vpW, activeProtectedSubject, mainBox, allBoxes) {
            selected?.let { photo ->
                val request = PhotoDisplayRequest(photo.imageId, photo.photoIdentity?.photoContentVersion ?: 0L,
                    photo.bitmap.width, photo.bitmap.height, photo.sourceExifOrientation,
                    PhotoDisplayStage.REVEAL_K11, vpW, maxHeroPx, protectedSubject = activeProtectedSubject)
                immersiveWindow(request,mainBox,allBoxes).project(request)
            }
        }
        val activeTargetPlan = resultHeroPlan?.takeIf { it.planId == fallbackPlan?.planId } ?: fallbackPlan
        val latestTargetPlan by rememberUpdatedState(activeTargetPlan)
        val latestMaxHeroPx by rememberUpdatedState(maxHeroPx)
        val latestMinHeroPx by rememberUpdatedState(minHeroPx)
        val latestProtectedSubject by rememberUpdatedState(activeProtectedSubject)
        val view = scanViewport(vpW,vpH)
        val measures=remember(scanKey,view,density.density,density.fontScale) { FlowR2MainMeasurements() }
        val latestMeasures by rememberUpdatedState(measures)
        val formDraw=remember(measures) { CompletableDeferred<Long>() }
        val finalDraw=remember(measures) { CompletableDeferred<Long>() }
        val latestForm by rememberUpdatedState(formDraw)
        val latestFinal by rememberUpdatedState(finalDraw)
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
                optionalVisual(scanKey.attempt,"plate") { selected.preparePlate(scanKey,view,display=display).let { plate ->
                    val ready=assets
                    if (ready==null) plate else plate.protect(selected.bitmap,ready.fishCutout.asAndroidBitmap(),ready.cutoutSrcPx)
                } }
            } ?: return@LaunchedEffect
            ensureActive()
            if (currentView!=view || cancelled || original!==cached) return@LaunchedEffect
            val prepared = assets
            val locked = sceneLocked
            val priorWave = wave
            if (prepared != null && priorWave != null) {
                val resized = locked?.forViewport(view)
                val previous = priorWave.master
                val replacement = withContext(Dispatchers.Default) {
                    makeWave(rebuilt,prepared,resized,priorWave.motionInput?.maskSha ?: previous?.spec?.maskSha.orEmpty(),
                        priorWave.localOnly,priorWave.motionInput)?.also {
                        if (previous!=null) optionalVisual(scanKey.attempt,"restoreLayer") {
                            it.master?.reprojectFrom(previous)
                        }
                    }
                }
                ensureActive()
                if (currentView!=view || wave!==priorWave || cancelled) {
                    replacement?.master?.retirePending()
                    return@LaunchedEffect
                }
                // Pending is not rejected. Before S0 the ordinary lock still owns adoption.
                if (priorWave.presentationLocked) replacement?.lockPresentation(resized?.duration ?: 7800,priorWave)
                if (cached!=null && cached.stage.owner==scanKey) {
                    replacement?.optics?.inheritLock(priorWave.optics,cached.stage.viewport,view)
                }
                previous?.retirePending()
                val limit = rebuilt.stage.bounce(prepared.fishBounds,prepared.centroid)
                controller.setSafeScalePeak(if (replacement?.onPhoto==false) limit.peak else 1f)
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
        val timers=RevealTimers(attemptKey)
        fun takeExit(code:String):Boolean {
            if (cancelled || latestOwner!=scanKey || !terminal.compareAndSet(false,true)) return false
            watch.close()
            V131.note(attemptKey,"terminal" to code,"terminalUptimeMs" to SystemClock.uptimeMillis())
            return true
        }
        fun finishOnce(value:ProductionRecognitionResult) {
            if (takeExit("RESULT")) deliverResult(value)
        }
        fun failOnce(problem:Throwable) {
            if (takeExit("FAILURE")) deliverFailure(problem)
        }
        V131.begin(attemptKey, selected.bitmap, selected.sourceExifOrientation, selected.source)
        if (BuildConfig.V101_QA) V101Receipt.begin(attemptKey)
        val attemptScope=this
        launch(Dispatchers.Default) { watch.observe(renderHost) }
        var sceneReadyAtMs = -1L
        // Discard the prior incarnation before issuing this reveal's delivery token.
        // A frame can still be published independently of the sealed realm.
        FishScanResultHandoff.clearAttempt(attemptKey)
        val assetTicket = scanKey?.let(FishScanResultHandoff::register)
        val sceneJob = launch {
            val locked = optionalVisual(attemptKey,"sceneLoad") {
                withContext(Dispatchers.IO) {
                    FishRealmRuntime.lockForAttempt(appContext,attemptKey,SystemClock.uptimeMillis(),
                        latestViewport.first.toInt(),latestViewport.second.toInt(),reduceMotion && !V131.enabled(attemptKey))
                }
            }
            ensureActive()
            if (terminal.get() || latestOwner!=scanKey) return@launch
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
                environment = optionalVisual(attemptKey,"environment") { FishScanEnvironmentPlate.load(appContext) }
                Log.i(V3_TAG, "V32_SCENE_UNAVAILABLE attempt=$attemptKey path=PHOTO_CONSERVATIVE")
            }
        }
        val faceJob=async(Dispatchers.IO) {
            optionalVisual(attemptKey,"typeface") { InkGlyphFactory.typeface(appContext.assets) }
        }
        val shutterJob=launch {
            val loaded=withContext(Dispatchers.IO) {
                optionalVisual(attemptKey,"shutterLoad") { SharedShutterAsset.load(appContext) }
                    ?: optionalVisual(attemptKey,"shutterRetry") { SharedShutterAsset.load(appContext) }
            }
            ensureActive()
            if (!terminal.get() && latestOwner==scanKey) shutterImage=loaded
        }
        val decorJob=launch(Dispatchers.IO) {
            optionalVisual(attemptKey,"relief") { WaterRelief.warm() }
            if (!V131.enabled(attemptKey)) optionalVisual(attemptKey,"spray") { CatchSpray.load(appContext) }
        }

        // T0: the next frame is the first frame where the selected photo is actually submitted.
        var fallback: ProductionRecognitionResult? = null
        var photoRetry = false
        while (!photoDraw.isCompleted) {
            if (timers.guard("photoDraw",3000L) { photoDraw.await() } != null) break
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
            if (photoRetry) {
                sceneJob.cancel()
                shutterJob.cancel()
                faceJob.cancel()
                decorJob.cancel()
                failOnce(PresentationUnavailable("PHOTO_TIMEOUT"))
                return@LaunchedEffect
            }
            photoRetry=true
            renderHost.postInvalidateOnAnimation()
        }
        val t0 = photoDraw.await()
        timeline.reportTiming("photo")
        controller.start(t0)
        V131.mark(attemptKey,"T0",t0)
        val importTimes=timeline.snapshot()
        for (phase in listOf("galleryCallback","importStart","uprightReady","previewDraw","plateReady",
            "firstPhotoDraw","firstPhotoCommit")) {
            importTimes[phase]?.let { V131.note(attemptKey,"uptime.$phase" to it) }
        }
        val glowId = attemptKey.hashCode().toUInt().toString(16)
        val waitJob = launch {
            while (waiting) {
                withFrameMillis { }
                if (!waiting) break
                watch.frame()
                val now = SystemClock.uptimeMillis()
                waitMs.longValue = (visibleClock.time(now) - t0).coerceAtLeast(0L)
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
            if (roiRect != Rect(0f,0f,1f,1f)) {
                V131.note(attemptKey,"firstReject" to "ROI", "roi" to roiRect, "independent" to "NO_FULL_PLANE")
                return null
            }
            val maskBytes = subject.maskPngBytes?.copyToByteArray()
            val owner = selected.scanOwner(recognitionSessionId.orEmpty(), attemptKey)
            val started = SystemClock.uptimeMillis()
            val labels = "run=${android.os.Process.myPid()} session=${owner.session.hashCode().toUInt().toString(16)} " +
                "attempt=${owner.attempt.hashCode().toUInt().toString(16)} version=${owner.version} " +
                "image=${owner.image.hashCode().toUInt().toString(16)} gen=${subject.runtimeGeneration} " +
                "foreground=${lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)} frame=$drawFrameSeq"
            fun audit(message: String) {
                if ("first=" in message && "first=NONE" !in message)
                    V131.note(attemptKey,"firstReject" to message.substringAfter("first=").substringBefore(' '))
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
            } catch (_:OutOfMemoryError) {
                audit("A4 first=RESOURCE_MEMORY")
                null
            } catch (error: Exception) {
                audit("A4 first=ASSET_ERROR type=${error.javaClass.simpleName}")
                null
            } finally { maskBytes?.fill(0) }
        }
        var preludeWork:kotlinx.coroutines.Job?=null
        val preparation = this
        var maskAssets: kotlinx.coroutines.Deferred<FishScanRenderAssets?>? = null
        suspend fun glyph(name:String):InkRankAsset? {
            val face=faceJob.await() ?: optionalVisual(attemptKey,"fontRetry") {
                withContext(Dispatchers.IO) { InkGlyphFactory.typeface(appContext.assets) }
            } ?: return null
            inkTypeface=face
            return withContext(Dispatchers.Default) {
                optionalVisual(attemptKey,"glyph") { InkRankBuilder.prepare(name,face) }
                    ?: optionalVisual(attemptKey,"glyphRetry") { InkRankBuilder.prepare(name,face) }
            }
        }
        var earlyInk: kotlinx.coroutines.Deferred<Pair<InkRankAsset?, List<ShutterParticleSample>>>? = null
        suspend fun prepareText(name:String):Pair<InkRankAsset?,List<ShutterParticleSample>> {
            val ink=glyph(name)
            if (V131.enabled(attemptKey)) return ink to emptyList()
            return ink to withContext(Dispatchers.Default) { SharedShutterAsset.samples(ink,264) }
        }
        // Keep cancellation and the single cleanup path in a small continuation.
        // Inlining finally at every early exit made the reveal state machine
        // oversized for ART when resuming a cancelled preparation.
        val runReveal: suspend () -> Unit = reveal@{
            val limit = deadline ?: com.yujian.ai.ai.RecognitionAttemptDeadline(t0)
            var timely: ProductionRecognitionResult? = null
            val combined = timers.guard("recognition",limit.remainingMs(SystemClock.uptimeMillis())) {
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
            if (cancelled) return@reveal
            val accepted = timely ?: run {
                V131.note(attemptKey,"classificationDeadline" to "EXPIRED","firstReject" to "CLASSIFICATION_DEADLINE")
                throw java.util.concurrent.TimeoutException("Recognition attempt deadline")
            }
            val outcome = if (combined != null && (combined.maskCompletedAtMs < 0 ||
                NaturalCapture.onTime(limit, combined.maskCompletedAtMs))) combined else {
                maskAssets?.cancel()
                Log.w(V3_TAG, "V3_MASK_LATE_KEEP_CLASSIFICATION")
                RevealPipelineOutcome(accepted, null, -1L, -1L)
            }
            V131.note(attemptKey,"classificationDeadline" to "ON_TIME",
                "segmentationDeadline" to when {
                    combined==null -> "TIMEOUT"
                    combined.maskCompletedAtMs<0 -> "NOT_RUN"
                    combined!==outcome -> "LATE"
                    else -> "ON_TIME"
                })
            val result = outcome.result
            fallback=result
            val launch = FlowLaunch(visibleClock.time(SystemClock.uptimeMillis()))
            fun remaining()=launch.remaining(visibleClock.time(SystemClock.uptimeMillis()))
            V131.note(attemptKey,"timer.preparation" to "originUptimeMs=${SystemClock.uptimeMillis()} foregroundMs=30000")
            var refreshed=false
            var playing=false
            suspend fun nextFrame() {
                while (timers.guard("choreographer",3000L) { withFrameMillis { true } } == null) {
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) continue
                    if (refreshed) throw PresentationUnavailable("FRAME_TIMEOUT")
                    refreshed=true
                    drawFrameSeq++
                    renderHost.postInvalidateOnAnimation()
                }
                watch.frame()
                if (currentReduce && !reduceMotion && playing) throw PresentationUnavailable("REDUCED_DURING_PLAY")
                if (!playing && launch.remaining(visibleClock.time(SystemClock.uptimeMillis()))==0L)
                    throw PresentationUnavailable("PREP_TIMEOUT")
            }
            val subject = outcome.subject
            maskStartedAt = outcome.maskStartedAtMs
            maskCompletedAt = outcome.maskCompletedAtMs
            if (maskStartedAt>=0) V131.mark(attemptKey,"maskStart",maskStartedAt)
            if (maskCompletedAt >= 0) timeline.mark("maskDone",maskCompletedAt)

            V131.boxes(attemptKey, result.detectorRun.detections, result.assessment.primary)
            val assessment=result.assessment
            V131.note(attemptKey,"assessment" to assessment.status,"warning" to assessment.qualityLevel,
                "assessmentReason" to assessment.reason, "primaryArea" to (assessment.bboxAreaRatio ?: "UNKNOWN"),
                "eligible" to assessment.isClassifierEligible,
                "classification" to (result.prediction?.let { resolveRecognitionResultState(it).name } ?: "NO_PREDICTION"),
                "maskTerminal" to (subject?.status?.name ?: if (combined==null) "DEADLINE" else "UNAVAILABLE"),
                "producerGate" to CaptureFacts.quality(subject,selected.bitmap.width,selected.bitmap.height),
                "maskReject" to (subject?.errorCode ?: "UNKNOWN"),"maskQuality" to (subject?.quality ?: "UNKNOWN"),
                "maskPixels" to subject?.maskSize, "maskExpected" to subject?.expectedMaskSize,
                "meanProbability" to (subject?.foregroundMeanProbability ?: "UNKNOWN"),
                "componentInput" to if(subject?.immutableBinaryMask!=null) "LCC_ONLY" else "UNAVAILABLE",
                "otherComponents" to "UNKNOWN", "rawPoints" to subject?.contourRawPointCount,
                "termination" to subject?.contourTerminationReason,
                "maskStartedMs" to outcome.maskStartedAtMs.takeIf { it>=0 },
                "maskEndedMs" to outcome.maskCompletedAtMs.takeIf { it>=0 })
            subject?.productionEvidence?.let {
                V131.note(attemptKey,"runtime" to it.timings,"qualityMs" to it.qualityGateMs,
                    "M0coverage" to it.maskCoverage,"majorSpan" to it.maskMajorSpan,"threshold" to it.threshold,
                    "postprocessMs" to it.postProcessingMs,"grid" to "${it.maskGridWidth}x${it.maskGridHeight}")
            }
            val prediction = result.prediction
            if (prediction != null) {
                speciesName = prediction.top1.speciesName
                alias = scientificName(prediction.top1.speciesKey).orEmpty()
            }
            // A trusted silhouette may exist without a success reveal. Do not run inference again.
            suspend fun deliverWithoutReveal(prepared: FishScanRenderAssets, drive: MotionInput) {
                if (!drive.support.independent || drive.owner != latestOwner) return
                val plate = original ?: return
                if (plate.stage.owner != drive.owner) return
                val scene = sceneLocked?.forViewport(plate.stage.viewport) ?: return
                val base = withContext(Dispatchers.Default) {
                    optionalVisual(attemptKey,"assetOnly") {
                        RealmMaster.build(plate.stage,prepared,scene,drive.maskSha,drive)?.also {
                            it.motionInput = drive
                            it.prepareBase()
                            it.enterResult()
                        }
                    }
                } ?: return
                ensureActive()
                if (drive.owner == latestOwner && !terminal.get()) {
                    val selectedScene = scene.scene
                    FishScanResultHandoff.offerVerified(assetTicket, FishScanResultHandoff.Selection(
                        drive.owner, drive.maskSha, selectedScene.id, selectedScene.version, selectedScene.sha256), base)
                }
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
                val box = result.assessment.primary
                if (prediction != null && box != null && subject?.status == SubjectStatus.READY &&
                    subject.trustedContourGeometry?.isComplete() == true && scanKey != null && V131.enabled(attemptKey)) {
                    val queued = maskAssets
                    val asset = if (queued == null) prepareAssets(subject) else queued.await()
                    if (asset != null) {
                        val drive = withContext(Dispatchers.Default) {
                            val job = coroutineContext[Job]
                            optionalVisual(attemptKey,"confirmedAsset") {
                                val bytes = subject.immutableBinaryMask?.copyToByteArray()
                                try {
                                    val boxes = result.detectorRun.detections
                                    val decision = NaturalCapture.evaluate(asset,box,boxes,subject.productionEvidence?.detectorBbox,bytes)
                                    MotionInput.prepare(scanKey,selected.bitmap,asset,subject.geometry?.maskSha256.orEmpty(),
                                        box,boxes,decision) { job?.isActive != true }
                                } finally { bytes?.fill(0) }
                            }
                        }
                        if (drive != null) deliverWithoutReveal(asset,drive)
                    }
                }
                maskAssets?.cancel()
                finishWait(cause)
                finishOnce(result)
                return@reveal
            }

            val primary = result.assessment.primary
            mainBox = primaryBox(primary)
            allBoxes = PhotoDisplayPlanner.protectedSubjectFromDetections(result.detectorRun.detections,primary)
                .normalizedEnvelope
            if (!result.ready || primary == null) {
                maskAssets?.cancel()
                finishWait("PRIMARY_UNAVAILABLE")
                finishOnce(result)
                return@reveal
            }
            val detections = result.detectorRun.detections
            val boxRisk = NaturalCapture.overlap(primary, detections)
            if (BuildConfig.DEBUG) Log.d("Natural27", "primary=${primary.confidence} boxes=${detections.size} " +
                "legacyCount=${detections.count { it.confidence>=.5f }} boxRisk=$boxRisk mask=${subject?.status} " +
                "terminal=${subject?.errorCode?.takeIf(PhotoRevealReceipt::noContour) ?: "OTHER"}")
            val trusted = subject?.trustedContourGeometry?.takeIf { it.isComplete() }
                ?.takeIf { subject.status==SubjectStatus.READY }
            val queuedAssets=maskAssets
            val prepared=if(subject!=null && trusted!=null) {
                timers.foregroundBudget("asset",::remaining) {
                    if(queuedAssets==null) prepareAssets(subject) else queuedAssets.await()
                }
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
                    finishOnce(result)
                    return@reveal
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

            val generation=selected.bitmap.generationId
            val input=if (prepared!=null && subject!=null) withContext(Dispatchers.Default) {
                val bytes=optionalVisual(attemptKey,"ownership") { subject.immutableBinaryMask?.copyToByteArray() }
                try {
                    NaturalCapture.evaluate(prepared,primary,detections,subject.productionEvidence?.detectorBbox,bytes)
                } finally { bytes?.fill(0) }
            } else null
            val drive=if (V131.enabled(attemptKey) && prepared!=null && input!=null &&
                scanKey!=null && subject!=null) timers.foregroundBudget("motion",::remaining) {
                withContext(Dispatchers.Default) {
                    val work=coroutineContext[Job]
                    optionalVisual(attemptKey,"motionSource") {
                        V131.mark(attemptKey,"rawStart")
                        MotionInput.prepare(scanKey,selected.bitmap,prepared,subject.geometry?.maskSha256.orEmpty(),
                            primary,detections,input) { work?.isActive!=true }.also { V131.mark(attemptKey,"rawDone") }
                    }
                }
            } else null
            val ownership=input?.owner
            val overlap=ownership?.blocked ?: boxRisk
            val integrity=input?.integrity
            val reason = when {
                prepared==null || integrity==null -> "NO_CONTOUR"
                !(BuildConfig.R22 || V131.enabled(attemptKey)) || (BuildConfig.V101_QA && V101Receipt.option(attemptKey)?.off != false) -> "V9_DISABLED"
                !V131.enabled(attemptKey) -> NaturalCapture.archiveReason(prepared,integrity,overlap)
                drive?.support?.independent==true && input?.reason=="OVERLAPPING_SUBJECTS" -> "PREPARING"
                input?.reason!="PREPARING" -> requireNotNull(input).reason
                V131.enabled(attemptKey) && !currentReduce && drive==null -> "SOURCE_UNAVAILABLE"
                else -> "PREPARING"
            }
            if (reason!="PREPARING") V131.note(attemptKey,"firstReject" to reason)
            if(prepared!=null && subject!=null && integrity!=null) {
                val projection=original?.stage
                V131.note(attemptKey,"exposed" to projection?.exposure,"sourceWindow" to projection?.sourceWindow,
                    "coverage" to (projection?.coverage ?: "UNKNOWN"),
                    "M0BoundsRetained" to (projection?.retains(prepared.fishBounds) ?: "UNKNOWN"))
                if(BuildConfig.DEBUG) Log.d("Natural27","input=${selected.bitmap.width}x${selected.bitmap.height} " +
                    "boxes=${detections.size} overlap=$overlap integrity=${integrity.reason} ${prepared.edgeEvidence}")
                V131.note(attemptKey,"ownerSupport" to ownership?.detail,"inputDecision" to reason,
                    "rawIntegrity" to integrity.reason,"rawEdges" to prepared.edgeEvidence,
                    "displayCut" to prepared.displayCut,"bodySupport" to prepared.uprightEvidence,
                    "runtimeGeneration" to subject.runtimeGeneration,
                    "viewport" to "${currentView.width}x${currentView.height}","geometry" to "VERIFIED")
                V101Receipt.note(attemptKey,"M0" to prepared.edgeEvidence,"原始" to integrity.status,
                    "复核" to reason,"边界裁切" to prepared.edgeCut,"蒙版摘要" to subject.geometry?.maskSha256?.take(12),
                    "原因" to integrity.reason,"候选框" to detections.size,"置信" to result.assessment.primary?.confidence)
            }
            if (selected.bitmap.isRecycled || selected.bitmap.generationId!=generation)
                throw PresentationUnavailable("INPUT_CHANGED")
            suspend fun prepareLayer(master: RealmMaster, plate: ScanPlate): Boolean {
                master.markEligibility(reason,reduceMotion)
                if (reason != "PREPARING") return true
                val begin = SystemClock.elapsedRealtimeNanos()
                val epoch = interruptions.get()
                fun stale() = epoch != interruptions.get() || original !== plate || plate.stage.viewport != currentView ||
                    selected.bitmap.isRecycled || selected.bitmap.generationId != generation ||
                    !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                val outcome = timers.foregroundBudget("layer",::remaining) {
                    withContext(Dispatchers.Default) {
                        val request = coroutineContext[Job]
                        master.enhance(selected.bitmap,begin) { request?.isActive != true || stale() }
                    }
                } ?: throw PresentationUnavailable("PREP_TIMEOUT")
                ensureActive()
                check(!selected.bitmap.isRecycled && selected.bitmap.generationId==generation)
                if (BuildConfig.DEBUG) Log.d("FlowR1","attempt=$glowId prep=$outcome ms="+
                    (SystemClock.elapsedRealtimeNanos()-begin)/1000000)
                if (stale() || plate.stage.owner!=scanKey) {
                    master.retirePending()
                    V131.note(attemptKey,"discardedLayer" to "STALE")
                    return false
                }
                return true
            }
            // Complete a corner reveal before publishing the first mask-dependent frame.
            val exposed=original
            if (prepared!=null && exposed!=null && selected!=null && exposed.stage.owner==scanKey) {
                val protected=withContext(Dispatchers.Default) {
                    exposed.protect(selected.bitmap,prepared.fishCutout.asAndroidBitmap(),prepared.cutoutSrcPx)
                }
                if (protected!==exposed && original===exposed && !cancelled && currentView==protected.stage.viewport) {
                    original=protected
                    timeline.retain(protected)
                    timeline.projection(protected.stage)
                }
            }
            beamHeading=drive?.rawDirection?.takeUnless { it.conflict }?.axis ?: Offset.Unspecified
            assets = prepared
            // Prepare R4 off-main-thread assets: InkRank BFS map, 264 paired shutter samples, wave flecks.
            val (r4Ink,pairedSamples) = timers.foregroundBudget("ink",::remaining) {
                earlyInk?.await() ?: prepareText(prediction.top1.speciesName)
            } ?: throw PresentationUnavailable("INK_TIMEOUT")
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
            timers.foregroundBudget("shutter",::remaining) { shutterJob.join() }
                ?: throw PresentationUnavailable("SHUTTER_TIMEOUT")
            // Modern reveal has a photo-only track. Legacy scene clocks still need the pair.
            if (!V131.enabled(attemptKey) && timers.foregroundBudget("scene",::remaining) {
                    sceneJob.join()
                }==null) throw PresentationUnavailable("SCENE_TIMEOUT")
            Log.i(V3_TAG,"A4 standalone=${integrity?.allowsStandaloneBFace} scene=${sceneLocked!=null} ink=${r4Ink!=null} " +
                "shutter=${shutterImage!=null} samples=${pairedSamples.size}")
            suspend fun prelude() {
                val stage = original?.stage ?: return
                if (!stage.framed || !BuildConfig.WAIT_GLOW || reduceMotion) return
                val began = visibleClock.time(SystemClock.uptimeMillis())
                var stalled=0L
                val from = (waitMs.longValue % 6000L).toInt()
                val remaining = (1470L-from+6000L)%6000L
                var p = 0L
                var prev = began
                while(p<1880L) {
                    nextFrame()
                    val now = visibleClock.time(SystemClock.uptimeMillis())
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
                if (!currentReduce) {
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
                finishOnce(result)
            }
            if (currentReduce || sceneLocked == null && !V131.enabled(attemptKey) || r4Ink == null ||
                r4Ink.text!=prediction.top1.speciesName.filterNot(Char::isWhitespace) || r4Ink.strokes.isEmpty() || shutterImage == null) {
                if(prepared==null) { finishWait("RESOURCE_UNAVAILABLE"); finishOnce(result); return@reveal }
                if (drive != null) deliverWithoutReveal(prepared,drive)
                scanOnly(when {
                    currentReduce -> "REDUCED"
                    sceneLocked==null && !V131.enabled(attemptKey) -> "SCENE_UNAVAILABLE"
                    r4Ink==null || r4Ink.text!=prediction.top1.speciesName.filterNot(Char::isWhitespace) || r4Ink.strokes.isEmpty() -> "INK_UNAVAILABLE"
                    else -> "SHUTTER_UNAVAILABLE"
                })
                return@reveal
            }
            // Convergence and preparation can overlap once classification and the
            // real silhouette are fixed. Both still require their own draw receipts.
            val lead=if (prepared!=null && V131.enabled(attemptKey)) async {
                try { prelude(); null } catch (e:PresentationUnavailable) { e }
            } else null
            preludeWork=lead
            if (!sceneJob.isCompleted && V131.enabled(attemptKey)) {
                if (lead!=null) kotlinx.coroutines.selects.select<Unit> {
                    sceneJob.onJoin { }
                    lead.onAwait { error -> if (error!=null) throw error }
                }
                if (!sceneJob.isCompleted) {
                    sceneJob.cancel()
                    V131.note(attemptKey,"sceneLoad" to "LATE_PHOTO_TRACK")
                }
            }
            var realm = sceneLocked
            val duration=realm?.duration ?: 7800
            V131.note(attemptKey,"realmReady" to (realm!=null),"backReady" to (realm?.back!=null),
                "durationMs" to duration,"glyphReady" to true,"shutterReady" to true)
            var safePeak=1f
            if(prepared!=null && subject!=null) while (true) {
                val plate = original
                if (plate == null || plate.stage.viewport != currentView) {
                    nextFrame()
                    continue
                }
                val stage = plate.stage
                // Detection and M0 arrive after the first exposed frame. Project into it;
                // only the independent fish can move to make space for a turn.
                realm = realm?.forViewport(stage.viewport)
                if(!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    nextFrame()
                    continue
                }
                val early = drive!=null && !currentReduce && reason=="PREPARING"
                val waveEpoch = interruptions.get()
                val candidate = timers.foregroundBudget("wave",::remaining) {
                    withContext(Dispatchers.Default) {
                        makeWave(plate,prepared,realm,subject.geometry?.maskSha256.orEmpty(),reason!="PREPARING",drive) {
                            if (early) {
                                val master=it
                                master.markEligibility("PREPARING")
                                master.prepareBase()
                                attemptScope.launch(Dispatchers.IO) {
                                    optionalVisual(attemptKey,"encodeBase") { master.encodeBase() }
                                }
                                // Rasterizing the wave does not depend on repaired pixels.
                                // Keep the original presentation deadline and never await enhancements.
                                val begin = SystemClock.elapsedRealtimeNanos()
                                attemptScope.launch(Dispatchers.Default) {
                                    val request=coroutineContext[Job]
                                    master.enhance(selected.bitmap,begin) {
                                        request?.isActive!=true || terminal.get() ||
                                            interruptions.get()!=waveEpoch || original!==plate ||
                                            stage.viewport!=currentView || selected.bitmap.isRecycled ||
                                            selected.bitmap.generationId!=generation ||
                                            !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                                    }
                                }
                            }
                        }
                    }
                }
                if (remaining()<=0L) throw PresentationUnavailable("PREP_TIMEOUT")
                if (stage.viewport != currentView || original !== plate) {
                    candidate?.master?.retirePending()
                    continue
                }
                candidate?.master?.let { FishScanResultHandoff.offer(assetTicket,it) }
                if (!early && candidate?.master!=null && !prepareLayer(candidate.master,plate)) continue
                val limit = stage.bounce(prepared.fishBounds,prepared.centroid)
                safePeak = limit.peak
                controller.setSafeScalePeak(safePeak)
                timeline.projection(stage,limit)
                Log.i(V3_TAG, "R8_PROJECTION reason=${stage.reason} photo=${stage.photo} " +
                    "fade=${stage.fadeStart}..${stage.fadeEnd} fish=${stage.map(prepared.fishBounds)} " +
                    "centroid=${stage.map(prepared.centroid)} scale=$safePeak edge=${limit.edge}")
                sceneLocked = realm
                wave = candidate
                V101Receipt.note(attemptKey,"场景" to realm?.scene?.id,"时长" to duration,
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
                V131.note(attemptKey,"firstReject" to "LOCAL_RENDER_UNAVAILABLE","wave" to "UNAVAILABLE")
                if (!V131.enabled(attemptKey)) {
                    scanOnly("MISSING_CONTOUR_FIELD")
                    return@reveal
                }
            }
            while (SystemClock.uptimeMillis() - t0 < 120L || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                nextFrame()
            }
            nextFrame()
            ensureActive()
            finishWait("REVEAL")
            if (lead!=null) lead.await()?.let { throw it }
            else if (prepared!=null) prelude() else {
                // Continue the current outer-edge phase. H never enters the convergence prelude.
                edgeMs.longValue=waitMs.longValue-FlowR2MainLight.edgeClock(0f)
            }
            while (true) {
                val target = resultHeroPlan?.takeIf { it.planId == latestTargetPlan?.planId }
                val pending = launch.missing(
                    photo = photoDraw.isCompleted && original?.stage?.owner == scanKey &&
                        currentView == original?.stage?.viewport,
                    mask = assets === prepared,
                    // A staged base is sufficient. Optional work never blocks publication.
                    tailResolved = noContour || prepared!=null && assets===prepared,
                    name = inkAsset === r4Ink && currentInkTarget?.isEmpty == false,
                    form = target != null && target.photoIdentity == selected.imageId &&
                        target.photoVersion == (selected.photoIdentity?.photoContentVersion ?: 0L) &&
                        kotlin.math.abs(target.viewportWidthPx - currentView.width) < 1f,
                    resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                ) ?: break
                if (launch.stalled(visibleClock.time(SystemClock.uptimeMillis()), pending)) {
                    activeCollector?.cancel("UNAVAILABLE_$pending")
                    if (BuildConfig.DEBUG) Log.w("FlowR1", "attempt=$glowId missing=$pending")
                    finishOnce(result)
                    return@reveal
                }
                nextFrame()
            }
            V131.note(attemptKey,"timer.preparation.end" to "COMPLETED remainingMs=${remaining()}")
            watch.play()
            playing=true
            val start = SystemClock.uptimeMillis()
            if (V131.enabled(attemptKey) || PageMatte.enabled && realm?.back!=null) {
                controller.lockComparisonClock(duration)
                wave?.lockPresentation(duration)
            }
            if(wave?.onPhoto!=false) controller.setSafeScalePeak(1f)
            V131.note(attemptKey,"adoptedAction" to (wave?.action ?: CaptureMotion.PHOTO),
                "archiveEligible" to wave?.master?.canArchive)
            if(BuildConfig.DEBUG) Log.d("FlowR27","mode="+(wave?.action ?: CaptureMotion.PHOTO)+" source="+
                (wave?.optics?.source ?: LightSource.NONE)+" cause="+reason+" scene="+realm?.scene?.id)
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
                (original?.stage?.framed==true)+" duration="+controller.timeline.sToOrderBudgetMs+" eligibility="+reason)
            var lastSerial=draws.serial
            var lastIssued=start
            V131.note(attemptKey,"timer.canvas" to "startUptimeMs=$start foregroundLimitMs=3000")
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
                val delivered = draws.serial!=lastSerial && draws.submitted==displayClock.position &&
                    currentView==original?.stage?.viewport && draws.submittedView==currentView
                if (delivered) {
                    lastSerial=draws.serial
                    lastIssued=visibleNow
                }
                if (visibleNow-lastIssued>3000L && !refreshed) {
                    refreshed=true
                    lastIssued=visibleNow
                    V131.note(attemptKey,"timer.canvas.retry" to "REDRAW foregroundMs=$visibleNow")
                    drawFrameSeq++
                    renderHost.postInvalidateOnAnimation()
                } else if (visibleNow-lastIssued>3000L) {
                    V131.note(attemptKey,"timer.canvas" to "FIRED lastMs=$lastIssued nowMs=$visibleNow")
                    activeCollector?.cancel("CANVAS_UNAVAILABLE")
                    Log.w("FlowR1","attempt=$glowId CANVAS_UNAVAILABLE")
                    finishOnce(result)
                    return@reveal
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
            V131.note(attemptKey,"timer.canvas.end" to "COMPLETED uptimeMs=$transitionEnd")
            val receipts=timers.guard("finalCanvas",1500L) {
                while (!latestFinal.isCompleted || !latestForm.isCompleted ||
                    currentView!=original?.stage?.viewport) kotlinx.coroutines.delay(16L)
                latestFinal.await() to latestForm.await()
            }
            draws.report(attemptKey)
            val committed = receipts?.let { maxOf(it.first,it.second) }
            val doneAt = SystemClock.uptimeMillis()
            if(BuildConfig.DEBUG) Log.d("FlowR1","attempt=$glowId "+draws.summary()+
                " final="+latestFinal.isCompleted+" form="+latestForm.isCompleted+" ink="+inkDraw.isCompleted)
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
            V131.note(attemptKey,"captureAction" to wave?.action,"photoMotion" to wave?.localReport(),
                "screen" to "UNKNOWN")
            receipts?.let {
                V131.mark(attemptKey,"finalDraw",it.first)
                V131.mark(attemptKey,"formDraw",it.second)
            }
            V131.note(attemptKey,"starConvergence" to wave?.gatherEvidence(),
                "lightSource" to wave?.optics?.source,"opticalLocks" to wave?.optics?.locks,
                "actualLayer" to when {
                    noContour -> "H"
                    wave?.onPhoto==false -> "INDEPENDENT"
                    wave?.action==CaptureMotion.PHOTO_FLEX -> "LOCAL"
                    else -> "PHOTO_NO_MOTION"
                },
                "screenVisibility" to "UNKNOWN")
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
            ensureActive()
            if (terminal.get() || cancelled || latestOwner!=scanKey) return@reveal
            if (committed == null || nameSeenAt < 0L ||
                (noContour && (photoReceipt == null || !photoReceipt.valid() || !onPhotoReveal(photoReceipt))) ||
                (!noContour && (sealedReceipt == null || evidence==null || !onV3RevealEvidence(evidence)))) {
                V131.note(attemptKey,"exit" to "HANDOFF_REJECTED")
                V101Receipt.complete(attemptKey,"HANDOFF_REJECTED")
                Log.w(V3_TAG, "V3_HANDOFF_REJECTED attempt=$attemptKey")
                finishOnce(result)
                return@reveal
            }
            val finalizedSnapshot = capturedSnapshot?.copy(receipt = sealedReceipt)
            controller.onHandedOff(doneAt)
            val handoffAssets = assets
            var publishedAt: Long? = null
            if (handoffAssets != null || noContour) {
                val detached=(wave?.onPhoto==false || wave?.master?.proof!=null) && wave?.master?.canArchive==true &&
                    (realm?.back!=null || !V131.enabled(attemptKey))
                if (detached) {
                    wave?.master?.enterResult()
                    wave?.master?.takeIf { it.proof!=null && it.canArchive }?.let {
                        FishScanResultHandoff.offer(assetTicket,it)
                    }
                }
                val fish=wave?.master?.raw?.asImageBitmap()?.takeIf { detached }
                if (BuildConfig.DEBUG) Log.d("B1", "standalone=${wave?.onPhoto==false} archive=${wave?.master?.canArchive} reviewed=${wave?.master?.motionInput?.archiveAllowed} scene=${realm?.back!=null}")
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
                val visual=latestMeasures.last
                val fields=latestMeasures.fields.values
                V131.note(attemptKey,"lastCanvas" to "epoch=${visual?.epoch} hero=${finalPlan.heroRect} draw=${finalPlan.imageDrawRect} seam=${latestWater?.seamYPx}",
                    "lastTitle" to "ink=${visual?.ink} baseline=${visual?.baseline} fields=${fields.joinToString { it.id+"="+it.bounds }}")
                FishScanResultHandoff.publish(
                    FishScanResultHandoff.Frame(
                        session = recognitionSessionId,
                        viewportHeightPx = currentView.height,
                        photoSha = selected.photoSha256,
                        version = selected.photoIdentity?.photoContentVersion ?: 0L,
                        ink = r4Ink.inkImage,
                        inkGeometry = r4Ink.geometry(),
                        soft = handoffAssets?.flatBackground,
                        realm = (realm?.back?.image ?: realm?.image)?.takeIf { detached },
                        master = wave?.master?.takeIf { detached },
                        verifiedMaskSha = evidence?.maskSha256,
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
                        visual=visual?.copy(overlayOwnsInk=false),
                        water=latestWater,
                    ),
                    scanKey, assetTicket,
                    sceneLocked?.scene?.let { scene ->
                        if (scanKey == null || evidence == null) null else FishScanResultHandoff.Selection(
                            scanKey, evidence.maskSha256, scene.id, scene.version, scene.sha256)
                    },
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
            finishOnce(result)
        }
        try {
            runReveal()
        } catch (cancelled: CancellationException) {
            if (waiting && com.yujian.ai.recognition.ui.BuildConfig.DEBUG) {
                Log.d("YJWaitGlow", "attempt=$glowId exit=CANCELLED elapsed=${SystemClock.uptimeMillis() - t0}")
            }
            watch.close()
            if (!terminal.get()) V131.cancel(attemptKey)
            V101Receipt.complete(attemptKey,"取消")
            drawReceiptCollector?.cancel("CANCELLED")
            throw cancelled
        } catch (failure: PresentationUnavailable) {
            finishWait("PRESENTATION_UNAVAILABLE")
            drawReceiptCollector?.cancel(failure.message.orEmpty())
            Log.w("FlowR27","presentation incomplete: ${failure.message}")
            if (!cancelled) fallback?.let { finishOnce(it) } ?: failOnce(failure)
        } catch (error: Throwable) {
            drawReceiptCollector?.cancel("FAILED")
            Log.e(V3_TAG, "V3_FAILED image=${selected.imageId}", error)
            finishWait("FAILED")
            if (!cancelled) failOnce(error)
        } finally {
            watch.close()
            preludeWork?.cancel()
            waitJob.cancel()
            decorJob.cancel()
            if (!sceneJob.isCompleted) sceneJob.cancel()
            if (!shutterJob.isCompleted) shutterJob.cancel()
            if (!faceJob.isCompleted) faceJob.cancel()
            maskAssets?.cancel()
            earlyInk?.cancel()
        }
    }

        if (selected != null) {
            val visible = original
            val directDraw = PageMatte.enabled
            val initialFrame = remember(scanKey) { FishScanFrame(FishScanStage.PHOTO_STABLE, 0f) }
            val handoff by remember(scanKey) { androidx.compose.runtime.derivedStateOf { frame.h440Ms } }
            if (visible == null) PendingCrystal(timeline,view,reduceMotion) else FishScanRevealOverlay(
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
                drawEpoch = measures,
                drawFrameSeq = if (directDraw) -1L else drawFrameSeq,
                timeline = timeline,
                original = visible, beamHeading=beamHeading,
                waitElapsedMs = waitMs, draws=draws, preludeMs=preludeMs, edgeMs=edgeMs,
                waitActive = waiting && !cancelled,
                reduceMotion = reduceMotion,
                onPhotoDrawn = {
                    if (latestOwner==scanKey && !cancelled && original===visible && !photoDraw.isCompleted) {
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
                onInkDrawn = { if (!cancelled && latestOwner==scanKey && original===visible && !inkDraw.isCompleted) inkDraw.complete(SystemClock.uptimeMillis() to it) },
                onFinalDrawn = { if (!cancelled && latestOwner==scanKey && original===visible && !finalDraw.isCompleted) finalDraw.complete(SystemClock.uptimeMillis()) },
            )
            // Measure the read-only form with the correct photo and bounds before
            // the final transition. Do not expose it to the screen or accessibility
            // until the actual handoff. The interactive Result still owns edits.
            if (noContour || assets != null && activeMaskBounds != null) {
                val fields = remember(
                    fallbackPlan, captureTime,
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
                        approved = fallbackPlan, immersive = true,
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
                        if (frame.transition >= 1f && visual!=null && visual.epoch==latestMeasures.epoch &&
                            visual.ink.isFinite && !visual.ink.intersect(visual.safe).isEmpty &&
                            !formDraw.isCompleted) formDraw.complete(SystemClock.uptimeMillis())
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
                else if (waiting && terminal.compareAndSet(false,true)) {
                    watch.close()
                    drawReceiptCollector?.cancel("USER_CANCEL")
                    wave?.master?.retirePending()
                    scanKey?.let { V131.cancel(it.attempt) }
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

internal fun makeWave(plate: ScanPlate, prepared: FishScanRenderAssets, realm: FishRealmRuntime.LockedScene?, maskSha: String, photoOnly:Boolean=false, motionInput:MotionInput?=null, ready: ((RealmMaster) -> Unit)? = null): ScanWave? {
    val stage = plate.stage
    val view = stage.viewport
    val fish = stage.map(prepared.fishBounds)
    val pivot = stage.map(prepared.centroid)
    val waveY = FishScanWaveProfile.r4SafePivot(pivot.y,fish.bottom,view.shutter.y - view.diameter/2,12*stage.unit)
    val bitmap=prepared.fishCutout.asAndroidBitmap()
    val input=motionInput?.takeIf { it.matches(stage.owner,bitmap,maskSha) }
    val master = if(photoOnly || realm==null || V131.enabled(stage.owner.attempt) && input==null) null else try {
        RealmMaster.build(stage, prepared, realm, maskSha,input)?.also { it.motionInput=input }
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (error: Exception) {
        V131.note(stage.owner.attempt,"masterFailure" to when(error.message) {
            "GRID_PRECISION","GRID_MEMORY" -> error.message
            else -> "RESOURCE_ERROR"
        })
        Log.w(V3_TAG, "R14 master unavailable, keep original result type=${error.javaClass.simpleName}")
        null
    } catch (_:OutOfMemoryError) {
        V131.note(stage.owner.attempt,"masterFailure" to "RESOURCE_MEMORY")
        null
    }
    val key=stage.owner.attempt
    val light=optionalVisual(key,"light") {
        if (input?.support?.independent==false) return@optionalVisual input.localLight()
        val grid=FishWorkGrid.choose(bitmap.width,bitmap.height,0f,forMotion=input!=null) ?: return@optionalVisual null
        FlowR2MainLight.from(grid.sample(input?.isolated ?: bitmap),grid.width,grid.height)
    } ?: FlowR2MainLight(FloatArray(0),null,null)
    master?.observeLight(light)
    if (master!=null) ready?.invoke(master)
    V131.note(key,"bodyResource" to (master!=null),"lightInitial" to light.source)
    val crop=realm?.crop ?: com.yujian.ai.ui.recognition.realm.FishRealmCropRect(
        0f,0f,plate.frozen.width.toFloat(),plate.frozen.height.toFloat())
    for (size in intArrayOf(640,384,192)) {
        val edges=optionalVisual(key,"field$size") {
            val isolation=input?.takeIf { master?.derivedOnly==true && it.support.independent }
            FishContourDistanceField.build(prepared,view.width,view.height,stage.normalizedPhoto,size,
                compact=size==192,exclusions=isolation?.let { it::waveExclusions })
        } ?: continue
        val wave=optionalVisual(key,"wave$size") {
            ScanWave(edges,stage,plate.frozen,realm?.image?.asAndroidBitmap() ?: plate.frozen,crop,
                view.width,view.height,Offset(pivot.x,waveY),master,light,
                master?.spec?.fish ?: Rect(stage.sourceToWindow.map(prepared.cutoutSrcPx.topLeft),
                    stage.sourceToWindow.map(prepared.cutoutSrcPx.bottomRight)),master==null,
                TailWater.lockAt((realm?.duration ?: 7800)-520f),input)
        } ?: continue
        V131.note(key,"fieldPx" to size,"stars" to wave.starMode,"localStaged" to wave.localPrepared)
        return wave
    }
    V131.note(key,"field" to "UNAVAILABLE")
    // Failure to rasterize a decorative field cannot suppress a usable M0 or
    // its independent layer. Keep only the projected contour and the real plate.
    return optionalVisual(key,"geometryOnly") {
        ScanWave(null,stage,plate.frozen,plate.frozen,crop,view.width,view.height,
            Offset(pivot.x,waveY),master,light,
            master?.spec?.fish ?: Rect(stage.sourceToWindow.map(prepared.cutoutSrcPx.topLeft),
                stage.sourceToWindow.map(prepared.cutoutSrcPx.bottomRight)),master==null,
            TailWater.lockAt((realm?.duration ?: 7800)-520f),input)
    }?.also {
        V131.note(key,"stars" to it.starMode,"localStaged" to it.localPrepared)
    }
}

internal inline fun <T> optionalVisual(key:String,part:String,block:()->T?):T? = try {
    block()
} catch (cancel:CancellationException) {
    throw cancel
} catch (_:OutOfMemoryError) {
    V131.note(key,part to "RESOURCE_MEMORY")
    null
} catch (_:Exception) {
    V131.note(key,part to "RESOURCE_ERROR")
    null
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
            // Detection progress can precede final ranking. A cutout is never
            // transferable across primaries, even within the same attempt.
            if (primaryRef.await()!=finished.assessment.primary) {
                maskProducer.cancel()
                finished to null
            } else finished to maskProducer.await()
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
