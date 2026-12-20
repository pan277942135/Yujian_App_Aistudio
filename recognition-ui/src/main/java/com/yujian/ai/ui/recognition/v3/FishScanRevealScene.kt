package com.yujian.ai.ui.recognition.v3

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
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.RecognitionProgress
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.recognition.reveal.RecognitionV3RevealEvidence
import kotlinx.coroutines.CancellationException

private const val V3_TAG = "YujianV3Reveal"

/** Hard ceiling for real inference + mask; exceeding it hands the real result to Result. */
private const val V3_MODEL_DEADLINE_MS = 12_000L

/**
 * V3 production scene: real photo → real mask → soft scan → background dissolve →
 * fish isolation → bounce → species reveal → Result. KF02..KF06 stay in this screen.
 */
@Composable
fun FishScanRevealScene(
    image: SelectedImage?,
    onBack: () -> Unit,
    recognize: suspend ((RecognitionProgress) -> Unit) -> ProductionRecognitionResult,
    generateSubject: (suspend (SelectedImage, NormalizedFishBox) -> FishSubjectResult)? = null,
    generateSubjectWithConfidence:
        (suspend (SelectedImage, NormalizedFishBox, Float) -> FishSubjectResult)? = null,
    onFinished: (ProductionRecognitionResult) -> Unit,
    onFailure: (Throwable) -> Unit = {},
    onSubjectGeometry: (FishSubjectResult) -> Unit = {},
    onV3RevealEvidence: (RecognitionV3RevealEvidence) -> Boolean = { false },
) {
    val selected = image
    var stage by remember(selected?.imageId) { mutableStateOf(FishScanStage.PHOTO_STABLE) }
    var stageProgress by remember(selected?.imageId) { mutableStateOf(0f) }
    var contour by remember(selected?.imageId) { mutableStateOf<FishSubjectContourGeometry?>(null) }
    var roi by remember(selected?.imageId) { mutableStateOf(Rect(0f, 0f, 1f, 1f)) }
    var speciesName by remember(selected?.imageId) { mutableStateOf<String?>(null) }

    androidx.compose.runtime.LaunchedEffect(selected?.imageId) {
        if (selected == null) return@LaunchedEffect
        val controller = FishScanRevealController()
        val startedAt = SystemClock.uptimeMillis()
        controller.start(startedAt)
        stage = controller.stage
        Log.i(V3_TAG, "V3_SESSION_START image=${selected.imageId} t0=$startedAt")
        var lastLoggedStage = controller.stage
        var result: ProductionRecognitionResult? = null
        try {
            result = recognize { progress ->
                Log.i(V3_TAG, "V3_PROGRESS phase=${progress.phase.name}")
            }
            val finished = result
            controller.onClassifierReady(SystemClock.uptimeMillis())
            val prediction = finished.prediction
            if (prediction != null) {
                speciesName = prediction.top1.speciesName
            }
            if (!finished.ready || prediction == null) {
                Log.i(
                    V3_TAG,
                    "V3_NO_REVEAL reason=RESULT_NOT_READY status=${finished.status} " +
                        "failure=${finished.failureCode}",
                )
                onFinished(finished)
                return@LaunchedEffect
            }
            val detection = finished.detectorRun.detections.maxByOrNull { it.confidence }
            if (detection == null) {
                Log.i(V3_TAG, "V3_NO_REVEAL reason=NO_DETECTION")
                onFinished(finished)
                return@LaunchedEffect
            }
            val subject = when {
                generateSubjectWithConfidence != null ->
                    generateSubjectWithConfidence(selected, detection.box, detection.confidence)
                generateSubject != null -> generateSubject(selected, detection.box)
                else -> null
            }
            if (subject == null) {
                Log.i(V3_TAG, "V3_NO_REVEAL reason=NO_SUBJECT_PRODUCER")
                onFinished(finished)
                return@LaunchedEffect
            }
            onSubjectGeometry(subject)
            val trusted = subject.trustedContourGeometry?.takeIf { it.isComplete() }
            if (subject.status != SubjectStatus.READY || trusted == null) {
                Log.i(
                    V3_TAG,
                    "V3_NO_REVEAL reason=MASK_UNTRUSTED status=${subject.status} " +
                        "quality=${subject.quality} contour=${subject.trustedContourGeometry != null} " +
                        "error=${subject.errorCode}",
                )
                onFinished(finished)
                return@LaunchedEffect
            }
            roi = subject.geometry?.normalizedRoi()?.let {
                Rect(it.x1, it.y1, it.x2, it.y2)
            } ?: Rect(0f, 0f, 1f, 1f)
            contour = trusted
            controller.onMaskReady(SystemClock.uptimeMillis())
            Log.i(
                V3_TAG,
                "V3_MASK_BOUND maskSha=${subject.maskSha256.take(12)} points=${trusted.rawPointCount} " +
                    "segments=${trusted.segments.size} roi=$roi maskMs=${subject.processingMs}",
            )
            val evidence = RecognitionV3RevealEvidence(
                photoSha256 = selected.photoSha256,
                maskSha256 = subject.maskSha256,
                contourSha256 = trusted.contourContentSha256,
                contourSegments = trusted.segments.size,
                contourPoints = trusted.rawPointCount,
                roiX1 = roi.left,
                roiY1 = roi.top,
                roiX2 = roi.right,
                roiY2 = roi.bottom,
                detectorConfidence = detection.confidence,
                maskProcessingMs = subject.processingMs,
                speciesKey = prediction.top1.speciesKey,
                speciesName = prediction.top1.speciesName,
                classifierConfidence = prediction.top1.confidence,
                recordedAtUptimeMs = SystemClock.uptimeMillis(),
            )

            while (!controller.isTerminal()) {
                withFrameMillis { }
                val now = SystemClock.uptimeMillis()
                controller.tick(now)
                stage = controller.stage
                stageProgress = controller.stageProgress(now)
                if (controller.stage != lastLoggedStage) {
                    Log.i(
                        V3_TAG,
                        "V3_STAGE stage=${controller.stage.name} elapsedMs=${now - startedAt} " +
                            "visualProgress=${controller.narrationProgress(now)}",
                    )
                    lastLoggedStage = controller.stage
                }
                if (now - startedAt > V3_MODEL_DEADLINE_MS + controller.timings.visualTotalMs) {
                    Log.w(V3_TAG, "V3_VISUAL_DEADLINE exceeded elapsedMs=${now - startedAt}")
                    break
                }
            }
            val doneAt = SystemClock.uptimeMillis()
            // Evidence is recorded only after KF03..KF06 finished on screen; publishing it earlier
            // would let the legacy retry path jump to Result before the reveal is shown.
            val accepted = onV3RevealEvidence(evidence)
            Log.i(
                V3_TAG,
                "V3_REVEAL_EVIDENCE accepted=$accepted mask=${subject.maskSha256.take(12)} " +
                    "contour=${trusted.contourContentSha256.take(12)} segments=${trusted.segments.size} " +
                    "species=${prediction.top1.speciesName} confidence=${prediction.top1.confidence}",
            )
            Log.i(
                V3_TAG,
                "V3_HANDOFF ok=true stages=${controller.enteredStageCount} " +
                    "totalMs=${doneAt - startedAt} visualBudgetMs=${controller.timings.visualTotalMs} " +
                    "species=${prediction.top1.speciesName} " +
                    "confidence=${prediction.top1.confidence}",
            )
            onFinished(finished)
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
                bitmap = selected.bitmap,
                stage = stage,
                stageProgress = stageProgress,
                contour = contour,
                roi = roi,
                speciesName = speciesName,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
