package com.yujian.ai.ui.identify

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.yujian.ai.model.RecognitionPrediction
import kotlin.math.max
import kotlin.math.min

enum class RecognitionUiState {
    RESULT_HIGH,
    RESULT_LOW,
    NO_DETECTION,
}

fun resolveRecognitionResultState(prediction: RecognitionPrediction): RecognitionUiState =
    if (prediction.lowConfidence) RecognitionUiState.RESULT_LOW else RecognitionUiState.RESULT_HIGH

enum class RecognitionCameraCaptureState {
    INITIALIZING,
    READY,
    CAPTURING,
    SUCCESS,
    ERROR,
}

data class RecognitionCameraCaptureOutput(
    val callbackSucceeded: Boolean,
    val fileExists: Boolean,
    val fileBytes: Long,
    val decodedWidth: Int,
    val decodedHeight: Int,
    val selectedImageCreated: Boolean,
) {
    val isValid: Boolean
        get() = callbackSucceeded && fileExists && fileBytes > 0L &&
            decodedWidth > 0 && decodedHeight > 0 && selectedImageCreated
}

object RecognitionCameraCaptureContract {
    fun canStartCapture(state: RecognitionCameraCaptureState): Boolean =
        state == RecognitionCameraCaptureState.READY || state == RecognitionCameraCaptureState.ERROR

    fun beginCapture(state: RecognitionCameraCaptureState): RecognitionCameraCaptureState? =
        if (canStartCapture(state)) RecognitionCameraCaptureState.CAPTURING else null

    fun completeCapture(output: RecognitionCameraCaptureOutput): RecognitionCameraCaptureState =
        if (output.isValid) RecognitionCameraCaptureState.SUCCESS else RecognitionCameraCaptureState.ERROR

    fun completeError(): RecognitionCameraCaptureState = RecognitionCameraCaptureState.ERROR
}

data class RecognitionCameraControlsPlacement(
    val showGalleryButton: Boolean = true,
    val showFlashButton: Boolean = true,
    val galleryStartPaddingDp: Float = 23f,
    val flashEndPaddingDp: Float = 23f,
)

object RecognitionCameraControlsGeometry {
    fun resolve(
        viewportWidthDp: Float,
        galleryWidthDp: Float,
        rightSafeInsetDp: Float,
        bottomSafeInsetDp: Float,
    ): RecognitionCameraControlsPlacement = RecognitionCameraControlsPlacement()
}

enum class RecognitionContentScaleMode {
    FIT,
    CROP,
}

data class RecognitionImageTransform(
    val scale: Float = 1f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val drawnWidth: Float = 0f,
    val drawnHeight: Float = 0f,
    val contentScaleMode: RecognitionContentScaleMode = RecognitionContentScaleMode.FIT,
)

fun calculateRecognitionImageTransform(
    containerWidth: Float,
    containerHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    contentScaleMode: RecognitionContentScaleMode = RecognitionContentScaleMode.FIT,
): RecognitionImageTransform {
    if (containerWidth <= 0f || containerHeight <= 0f || imageWidth <= 0 || imageHeight <= 0) {
        return RecognitionImageTransform(contentScaleMode = contentScaleMode)
    }
    val sx = containerWidth / imageWidth.toFloat()
    val sy = containerHeight / imageHeight.toFloat()
    val scale = if (contentScaleMode == RecognitionContentScaleMode.CROP) max(sx, sy) else min(sx, sy)
    val drawnW = imageWidth * scale
    val drawnH = imageHeight * scale
    return RecognitionImageTransform(
        scale = scale,
        offsetX = (containerWidth - drawnW) / 2f,
        offsetY = (containerHeight - drawnH) / 2f,
        drawnWidth = drawnW,
        drawnHeight = drawnH,
        contentScaleMode = contentScaleMode,
    )
}

@Composable
fun RecognitionSourcePhoto(
    bitmap: ImageBitmap,
    transform: RecognitionImageTransform,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = contentDescription,
            contentScale = if (transform.contentScaleMode == RecognitionContentScaleMode.CROP) {
                ContentScale.Crop
            } else {
                ContentScale.Fit
            },
            modifier = Modifier.fillMaxSize(),
        )
    }
}
