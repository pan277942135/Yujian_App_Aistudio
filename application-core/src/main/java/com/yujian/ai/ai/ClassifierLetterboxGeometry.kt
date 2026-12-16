package com.yujian.ai.ai

import kotlin.math.max
import kotlin.math.min

internal data class ClassifierLetterboxFit(
    val scale: Double,
    val drawWidth: Int,
    val drawHeight: Int,
    val left: Int,
    val top: Int,
)

internal object ClassifierLetterboxGeometry {
    fun centerFit(sourceWidth: Int, sourceHeight: Int, targetWidth: Int, targetHeight: Int): ClassifierLetterboxFit {
        require(sourceWidth > 0 && sourceHeight > 0 && targetWidth > 0 && targetHeight > 0)
        val scale = min(targetWidth.toDouble() / sourceWidth, targetHeight.toDouble() / sourceHeight)
        val drawWidth = max(1, (sourceWidth.toDouble() * scale).toInt())
        val drawHeight = max(1, (sourceHeight.toDouble() * scale).toInt())
        return ClassifierLetterboxFit(
            scale = scale,
            drawWidth = drawWidth,
            drawHeight = drawHeight,
            left = (targetWidth - drawWidth) / 2,
            top = (targetHeight - drawHeight) / 2,
        )
    }
}
