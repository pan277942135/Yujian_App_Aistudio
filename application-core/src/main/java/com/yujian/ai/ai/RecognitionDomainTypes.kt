package com.yujian.ai.ai

import kotlin.math.max
import kotlin.math.min

data class NormalizedFishBox(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
) {
    val width: Float get() = max(0f, x2 - x1)
    val height: Float get() = max(0f, y2 - y1)
    val areaRatio: Float get() = width * height

    fun isValidNormalized(): Boolean =
        x1.isFinite() && y1.isFinite() && x2.isFinite() && y2.isFinite() &&
            x1 in 0f..1f && y1 in 0f..1f && x2 in 0f..1f && y2 in 0f..1f &&
            x2 > x1 && y2 > y1

    fun normalized(): NormalizedFishBox {
        val minX = min(x1, x2).coerceIn(0f, 1f)
        val minY = min(y1, y2).coerceIn(0f, 1f)
        val maxX = max(x1, x2).coerceIn(0f, 1f)
        val maxY = max(y1, y2).coerceIn(0f, 1f)
        return NormalizedFishBox(minX, minY, maxX, maxY)
    }

    fun expand(ratio: Float): NormalizedFishBox {
        val n = normalized()
        val dx = n.width * ratio * 0.5f
        val dy = n.height * ratio * 0.5f
        return NormalizedFishBox(
            x1 = (n.x1 - dx).coerceIn(0f, 1f),
            y1 = (n.y1 - dy).coerceIn(0f, 1f),
            x2 = (n.x2 + dx).coerceIn(0f, 1f),
            y2 = (n.y2 + dy).coerceIn(0f, 1f),
        )
    }

    fun touchesEdge(margin: Float): Boolean {
        val n = normalized()
        return n.x1 <= margin || n.y1 <= margin || n.x2 >= 1f - margin || n.y2 >= 1f - margin
    }
}

data class FishDetection(
    val confidence: Float,
    val box: NormalizedFishBox,
    val className: String = "fish",
) {
    val areaRatio: Float get() = box.areaRatio
}

enum class RecognitionPhase {
    CAPTURED,
    DETECTING,
    OUTLINE,
    CLASSIFYING,
    RESULT,
    FAILURE,
}
