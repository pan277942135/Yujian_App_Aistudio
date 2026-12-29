package com.yujian.ai.ui.screens

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.RecognitionProgress
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.ui.recognition.v3.FishScanRevealScene
import com.yujian.ai.ui.recognition.RecognitionContourSegment
import com.yujian.ai.ui.recognition.RecognitionMaskContourExtractor

import com.yujian.ai.ui.recognition.reveal.RecognitionSubjectGeometrySnapshot

/**
 * Only arm the shared 60s detector/classifier/MagicTouch deadline when a photo is present and,
 * if bound to a recognition session, an active attempt ID is present. Cleared or restored scenes
 * without an image/attempt must never wait 60s and emit a spurious DETECTOR timeout.
 */
internal fun shouldArmRecognitionAttemptDeadline(
    hasImage: Boolean,
    recognitionSessionId: String?,
    recognitionAttemptId: String?,
): Boolean {
    if (!hasImage) return false
    if (!recognitionSessionId.isNullOrBlank() && recognitionAttemptId.isNullOrBlank()) return false
    return true
}

@Composable
fun RecognizingScreen(
    image: SelectedImage?, onBack: () -> Unit,
    recognize: suspend ((RecognitionProgress) -> Unit) -> ProductionRecognitionResult,
    generateSubject: (suspend (SelectedImage, NormalizedFishBox) -> FishSubjectResult)? = null,
    onFinished: (ProductionRecognitionResult) -> Unit, onFailure: (Throwable) -> Unit = {},
    onSubjectGeometry: (FishSubjectResult, RecognitionSubjectGeometrySnapshot?) -> Unit = { _, _ -> },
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
    generateSubjectWithConfidence: (suspend (SelectedImage, NormalizedFishBox, Float) -> FishSubjectResult)? = null,
    prepareSubject: (suspend (SelectedImage) -> Unit)? = null,
    onPhotoReveal: (com.yujian.ai.ui.recognition.reveal.PhotoRevealReceipt) -> Boolean = { false },
    onV3RevealEvidence: (com.yujian.ai.ui.recognition.reveal.RecognitionV3RevealEvidence) -> Boolean = { false },
) {
    androidx.compose.runtime.key(recognitionSessionId, recognitionAttemptId, image?.imageId, image?.photoSha256, image?.bitmap) {
    FishScanRevealScene(
        firstCatch = firstCatch, knownSpecies = knownSpecies, reduceMotion = reduceMotion,
        scientificName = scientificName,
        onCancelScan = onCancelScan, onRetryScan = onRetryScan, onReselect = onReselect, deadline = deadline,
        image = image,
        onBack = onBack,
        recognize = recognize,
        generateSubject = generateSubject,
        generateSubjectWithConfidence = generateSubjectWithConfidence,
        prepareSubject = prepareSubject,
        recognitionSessionId = recognitionSessionId,
        recognitionAttemptId = recognitionAttemptId,
        onFinished = { result -> onFinished(result) },
        onFailure = onFailure,
        onSubjectGeometry = { resolved -> onSubjectGeometry(resolved, null) },
        onPhotoReveal = onPhotoReveal,
        onV3RevealEvidence = onV3RevealEvidence,
    )
    }
}

internal const val GENERIC_RECOGNITION_FAILURE_MESSAGE = "识别没有完成\n请重新拍摄或选择照片"
internal fun recognitionFailureMessage(@Suppress("UNUSED_PARAMETER") error: Throwable): String = GENERIC_RECOGNITION_FAILURE_MESSAGE

fun extractContour(bitmap: Bitmap): List<RecognitionContourSegment> {
    return RecognitionMaskContourExtractor.extract(bitmap).segments
}
