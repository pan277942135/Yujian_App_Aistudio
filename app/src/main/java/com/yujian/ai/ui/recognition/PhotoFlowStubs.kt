package com.yujian.ai.ui.recognition

import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.identify.calculateRecognitionImageTransform

data class RecognitionPhotoFlowPlan(
    val startTransform: RecognitionImageTransform,
    val endTransform: RecognitionImageTransform,
)

fun planRecognitionPhotoFlow(
    imageWidth: Int,
    imageHeight: Int,
    containerWidth: Float,
    containerHeight: Float,
    density: Float,
    leftSafeInsetPx: Float,
    topSafeInsetPx: Float,
    rightSafeInsetPx: Float,
    bottomSafeInsetPx: Float,
    resultMode: Boolean,
): RecognitionPhotoFlowPlan {
    val transform = calculateRecognitionImageTransform(
        containerWidth = containerWidth,
        containerHeight = containerHeight,
        imageWidth = imageWidth,
        imageHeight = imageHeight,
        contentScaleMode = RecognitionContentScaleMode.FIT,
    )
    return RecognitionPhotoFlowPlan(
        startTransform = transform,
        endTransform = transform,
    )
}
