package com.yujian.ai.ui.recognition.v3

import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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

    androidx.compose.runtime.LaunchedEffect(selected?.imageId) {
        if (selected == null) return@LaunchedEffect
        val controller = FishScanRevealController(
            renderTimeScale = FishScanDebugClock.renderScale(appContext),
        )
        val effectStartedAt = SystemClock.uptimeMillis()
        val attemptKey = recognitionAttemptId?.takeIf(String::isNotBlank) ?: "image:${selected.imageId}"
        var sceneReadyAtMs = -1L
        launch {
            // K02: pick and decode one scene in the background while the photo is still frozen.
            // The lock is attempt-scoped, so later frames, flips and the save path reuse it.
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
                // No valid scene: keep the real photo path, never a flat colour. The app's own
                // lake-glass plate is only a last-resort backdrop, still a real decoded asset.
                environment = FishScanEnvironmentPlate.load(appContext)
                Log.i(V3_TAG, "V32_SCENE_UNAVAILABLE attempt=$attemptKey path=PHOTO_CONSERVATIVE")
            }
        }
        launch {
            inkTypeface = withContext(Dispatchers.IO) { InkGlyphFactory.typeface(appContext.assets) }
        }
        // A new attempt must not inherit the previous attempt's Result hero frame.
        FishScanResultHandoff.clear()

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
        var primaryRef: FishDetection? = null

        try {
            val (result, subject) = coroutineScope {
                val maskResult = CompletableDeferred<FishSubjectResult?>()
                val maskProducer: kotlinx.coroutines.Job = launch(start = CoroutineStart.LAZY) {
                    val producerStarted = SystemClock.uptimeMillis()
                    maskStartedAt = producerStarted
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
                        Log.e(V3_TAG, "V3_MASK_FAILED", error)
                        null
                    }
                    maskCompletedAt = SystemClock.uptimeMillis()
                    maskResult.complete(resolved)
                }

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
                                Log.i(
                                    V3_TAG,
                                    "V3_PRIMARY_READY confidence=${primary.confidence} " +
                                        "box=${primary.box} maskStart=${SystemClock.uptimeMillis() - t0}ms",
                                )
                                maskProducer.start()
                            }
                        }
                    }
                }

                val finished = recognition.await()
                controller.onClassifierReady(SystemClock.uptimeMillis())

                // If the pipeline never exposed a usable primary, segmentation falls back to the
                // final Detector result — still the same target the Classifier scored.
                val mask = if (maskProducer.isCompleted || maskStartedAt >= 0L) {
                    maskResult.await()
                } else {
                    val primary = finished.assessment.primary
                        ?: finished.detectorRun.detections.maxByOrNull { it.confidence }
                    if (primary == null) null else {
                        maskStartedAt = SystemClock.uptimeMillis()
                        when {
                            generateSubjectWithConfidence != null ->
                                generateSubjectWithConfidence(selected, primary.box, primary.confidence)
                            generateSubject != null -> generateSubject(selected, primary.box)
                            else -> null
                        }.also { maskCompletedAt = SystemClock.uptimeMillis() }
                    }
                }
                finished to mask
            }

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
            val maskBytes = subject.maskPngBytes?.copyToByteArray()
            val prepared = withContext(Dispatchers.Default) {
                FishScanRenderAssetFactory.prepare(
                    photo = selected.bitmap,
                    maskPng = maskBytes,
                    contour = trusted,
                    roi = subject.geometry?.normalizedRoi()?.let { Rect(it.x1, it.y1, it.x2, it.y2) }
                        ?: Rect(0f, 0f, 1f, 1f),
                    samplerPath = selected.filePath,
                    samplerRotationDegrees = selected.sourceOrientationDegrees,
                )
            }
            maskBytes?.fill(0)
            if (prepared == null) {
                Log.i(V3_TAG, "V3_NO_REVEAL reason=RENDER_ASSETS_UNAVAILABLE")
                onFinished(result)
                return@LaunchedEffect
            }
            assets = prepared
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
            FishRealmRuntime.recordIntegrity(integrity)
            onSubjectGeometry(subject)
            controller.onMaskReady(SystemClock.uptimeMillis())
            Log.i(
                V3_TAG,
                "V3_MASK_BOUND maskSha=${subject.maskSha256.take(12)} points=${trusted.rawPointCount} " +
                    "segments=${trusted.segments.size} roi=${prepared.roi} maskMs=${maskCompletedAt - maskStartedAt} " +
                    "prepareMs=${prepared.prepareMs} bounds=${prepared.fishBounds} " +
                    "centroid=${prepared.centroid} coverage=${prepared.maskCoverage} " +
                    "grains=${prepared.grains.size}",
            )
            Log.i(
                V3_TAG,
                "V3_SPECIES_TOPK key=${prediction?.top1?.speciesKey} name=${prediction?.top1?.speciesName} " +
                    "conf=${round3(prediction?.top1?.confidence ?: 0f)} " +
                    "margin=${round3(
                        (prediction?.top1?.confidence ?: 0f) -
                            (prediction?.candidates?.getOrNull(1)?.confidence ?: 0f),
                    )} " +
                    "candidates=" + prediction?.candidates?.take(3)?.joinToString("|") {
                        "${it.speciesKey}:${round3(it.confidence)}"
                    }.orEmpty(),
            )

            var lastStage = FishScanStage.CAPTURE_READY
            var lastDrawBeat = -1
            var lastOrbitBeat = -1
            var lastWaveBeat = -1
            var lastBreakBeat = -1
            var lastInkBeat = -1
            var peakScale = 0f
            var confettiSeen = false
            var nameSeenAt = -1L
            // A dilated debug capture run needs the same guard in render time, not wall time.
            val hardLimit = t0 + (V3_VISUAL_HARD_LIMIT_MS / controller.renderTimeScale).toLong()
            while (true) {
                withFrameMillis { }
                val now = SystemClock.uptimeMillis()
                val current = controller.frame(now)
                frame = current
                // K03–K10 beats: several of them are shorter than one device recorder frame, so each
                // crossing is receipted here and the slow-motion capture can be cross-checked.
                val drawBeat = (current.drawProgress * 4f).toInt().coerceIn(0, 4)
                if (drawBeat != lastDrawBeat) {
                    lastDrawBeat = drawBeat
                    Log.i(
                        V3_TAG,
                        "V32_DRAW_BEAT p=${round3(current.drawProgress)} sElapsed=${current.sElapsedMs}",
                    )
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
                if (current.wave > 0f && waveBeat != lastWaveBeat) {
                    lastWaveBeat = waveBeat
                    Log.i(
                        V3_TAG,
                        "V32_WAVE_BEAT wave=${round3(current.wave)} sElapsed=${current.sElapsedMs}",
                    )
                }
                if (current.fishScale > peakScale) {
                    peakScale = current.fishScale
                    if (current.fishScale >= controller.timeline.scalePeak - 0.0005f) {
                        Log.i(V3_TAG, "V32_SCALE_PEAK scale=${round3(current.fishScale)} sElapsed=${current.sElapsedMs}")
                    }
                }
                val breakBeat = (current.shutterBreak * 3f).toInt().coerceIn(0, 3)
                if (current.shutterBreak > 0f && breakBeat != lastBreakBeat) {
                    lastBreakBeat = breakBeat
                    Log.i(
                        V3_TAG,
                        "V32_BREAK_BEAT p=${round3(current.shutterBreak)} sElapsed=${current.sElapsedMs}",
                    )
                }
                val inkBeat = (current.ink * 2f).toInt().coerceIn(0, 2)
                if (current.ink > 0f && inkBeat != lastInkBeat) {
                    lastInkBeat = inkBeat
                    Log.i(
                        V3_TAG,
                        "V32_INK_BEAT p=${round3(current.ink)} sElapsed=${current.sElapsedMs}",
                    )
                }
                if (!confettiSeen && current.confetti > 0f) {
                    confettiSeen = true
                    Log.i(V3_TAG, "V32_CONFETTI at=${current.sElapsedMs} species=${speciesName.orEmpty()}")
                }
                if (current.stage != lastStage) {
                    Log.i(
                        V3_TAG,
                        "V32_STAGE stage=${current.stage.name} sElapsed=${current.sElapsedMs} " +
                            "draw=${round3(current.drawProgress)} orbit=${round3(current.orbitProgress)} " +
                            "wave=${round3(current.wave)} scale=${round3(current.fishScale)} " +
                            "break=${round3(current.shutterBreak)} ink=${round3(current.ink)} " +
                            "confetti=${round3(current.confetti)} transition=${round3(current.transition)}",
                    )
                    lastStage = current.stage
                }
                if (nameSeenAt < 0L && current.ink >= 1f) {
                    nameSeenAt = now
                    controller.onNameFullyDrawn(now)
                    Log.i(V3_TAG, "V32_NAME_FULLY_DRAWN at=${now - t0}ms transition=${round3(current.transition)}")
                }
                if (controller.hAtMs < 0L && controller.rAtMs >= 0L) {
                    // Result data and layout are the same immutable snapshot; it is ready now.
                    controller.onResultPrepared(now)
                    if (controller.hAtMs >= 0L) {
                        Log.i(
                            V3_TAG,
                            "V3_H_SCHEDULED at=${now - t0}ms r=${controller.rAtMs - t0} " +
                                "h=${controller.hAtMs - t0} nameSeen=${nameSeenAt - t0}",
                        )
                    }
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
                speciesKey = prediction?.top1?.speciesKey ?: "",
                speciesName = prediction?.top1?.speciesName ?: "",
                classifierConfidence = prediction?.top1?.confidence ?: 0f,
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
            if (prediction == null) {
                Log.i(V3_TAG, "V3_NO_REVEAL reason=CLASSIFIER_UNAVAILABLE")
                onFinished(result)
                return@LaunchedEffect
            }
            val accepted = onV3RevealEvidence(evidence)
            if (!accepted) {
                Log.w(V3_TAG, "V3_HANDOFF_REJECTED attempt=${recognitionAttemptId.orEmpty()}")
                onFinished(result)
                return@LaunchedEffect
            }
            controller.onHandedOff(doneAt)
            // Contract 09 cross-route layer: hand the exact final reveal frame (cutout on tint,
            // one name) to the Result route before navigation, so its hero starts on these pixels.
            val handoffAssets = assets
            if (handoffAssets != null) {
                FishScanResultHandoff.publish(
                    FishScanResultHandoff.Frame(
                        imageId = selected.imageId,
                        speciesName = prediction.top1.speciesName,
                        cutout = handoffAssets.fishCutout,
                        cutoutWidthPx = handoffAssets.fishCutout.width,
                        cutoutHeightPx = handoffAssets.fishCutout.height,
                        tintArgb = 0xFFC6DED8.toInt(),
                        nameInkArgb = 0xFF0E4F4C.toInt(),
                        photoAspect = handoffAssets.aspect,
                        handedOffAtMs = doneAt,
                    ),
                )
                Log.i(
                    V3_TAG,
                    "V3_RESULT_HANDOFF_PUBLISHED image=${selected.imageId} " +
                        "species=${prediction.top1.speciesName} " +
                        "cutout=${handoffAssets.fishCutout.width}x${handoffAssets.fishCutout.height} " +
                        "tint=#C6DED8 ts=$doneAt",
                )
            }
            Log.i(
                V3_TAG,
                "V3_REVEAL_EVIDENCE accepted=$accepted species=${prediction.top1.speciesName} " +
                    "confidence=${prediction.top1.confidence}",
            )
            Log.i(
                V3_TAG,
                "V32_WAVE_WINDOW s=${controller.sAtMs - t0} waveStart=" +
                    "${controller.sAtMs - t0 + controller.timeline.waveStartMs} waveEnd=" +
                    "${controller.sAtMs - t0 + controller.timeline.waveEndMs} tight=" +
                    "${controller.timeline.waveEndMs - controller.timeline.waveStartMs}ms " +
                    "sceneReady=${if (sceneReadyAtMs < 0) -1 else sceneReadyAtMs - t0} " +
                    "scene=${sceneLocked?.scene?.key ?: "NONE"}",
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
            Log.i(
                V3_TAG,
                "V3_HANDOFF ok=$accepted totalMs=${doneAt - t0} " +
                    "budgetMs=${controller.timeline.sToOrderBudgetMs} species=${prediction.top1.speciesName}",
            )
            onFinished(result)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Log.e(V3_TAG, "V3_FAILED image=${selected.imageId}", error)
            onFailure(error)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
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
            )
        }
    }
}

/** Diagnostic rounding: keeps receipts readable without locale-dependent formatting. */
private fun round3(value: Float): Float = kotlin.math.round(value * 1000f) / 1000f
