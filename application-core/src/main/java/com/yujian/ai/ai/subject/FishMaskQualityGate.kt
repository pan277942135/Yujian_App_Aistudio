package com.yujian.ai.ai.subject

import com.yujian.ai.ai.FishDetectionQualityGate
import com.yujian.ai.ai.NormalizedFishBox
import kotlin.math.ceil
import kotlin.math.floor

/** Geometry and probability checks for an actual segmentation probability mask. */
object FishMaskQualityGate {
    const val VERSION = "FISH_MASK_GEOMETRY_GATE_v1"
    const val THRESHOLD = 0.5f
    const val MIN_DETECTOR_CONFIDENCE = 0.45f
    const val MIN_DETECTION_WIDTH_PX = 35
    const val MIN_DETECTION_HEIGHT_PX = 35
    const val MIN_MASK_PIXELS = 60
    const val MIN_COVERAGE = 0.18f
    const val MAX_COVERAGE = 0.85f
    const val MIN_MAJOR_SPAN = 0.48f
    const val MIN_CLOSED_CONTOUR_POINTS = 20

    data class Metrics(
        val quality: FishSubjectQuality,
        val detectorBoxMaskPixels: IntArray,
        val coverage: Float,
        val majorSpan: Float,
        val foregroundPixels: Int,
    )

    fun evaluate(
        values: FloatArray,
        maskWidth: Int,
        maskHeight: Int,
        detectorBox: NormalizedFishBox,
        detectorConfidence: Float,
        photoWidth: Int,
        photoHeight: Int,
        foregroundPixels: Int,
        foregroundBounds: PixelBox,
        closedContourPoints: Int,
    ): Metrics? {
        if (maskWidth <= 0 || maskHeight <= 0 || values.size.toLong() != maskWidth.toLong() * maskHeight ||
            !values.all { it.isFinite() && it in 0f..1f } || !detectorBox.isValidNormalized() ||
            !detectorConfidence.isFinite() || photoWidth <= 0 || photoHeight <= 0 || foregroundPixels <= 0) return null

        val photoDetection = FishDetectionQualityGate.cropBoxPixels(detectorBox, photoWidth, photoHeight)
        val detectionWidth = photoDetection[2] - photoDetection[0]
        val detectionHeight = photoDetection[3] - photoDetection[1]
        val left = floor(detectorBox.x1 * maskWidth).toInt().coerceIn(0, maskWidth - 1)
        val top = floor(detectorBox.y1 * maskHeight).toInt().coerceIn(0, maskHeight - 1)
        val right = ceil(detectorBox.x2 * maskWidth).toInt().coerceIn(left + 1, maskWidth)
        val bottom = ceil(detectorBox.y2 * maskHeight).toInt().coerceIn(top + 1, maskHeight)
        val targetW = right - left
        val targetH = bottom - top
        val coverage = foregroundPixels.toFloat() / (targetW.toLong() * targetH).coerceAtLeast(1L)
        val majorSpan = if (detectionHeight > detectionWidth * 1.1f) {
            (foregroundBounds.height + 1).toFloat() / targetH
        } else {
            (foregroundBounds.width + 1).toFloat() / targetW
        }
        val trusted = detectorConfidence >= MIN_DETECTOR_CONFIDENCE &&
            detectionWidth >= MIN_DETECTION_WIDTH_PX && detectionHeight >= MIN_DETECTION_HEIGHT_PX &&
            foregroundPixels >= MIN_MASK_PIXELS && coverage in MIN_COVERAGE..MAX_COVERAGE &&
            majorSpan >= MIN_MAJOR_SPAN && closedContourPoints >= MIN_CLOSED_CONTOUR_POINTS
        return Metrics(
            quality = if (trusted) FishSubjectQuality.GOOD else FishSubjectQuality.WARNING,
            detectorBoxMaskPixels = intArrayOf(left, top, right, bottom),
            coverage = coverage,
            majorSpan = majorSpan,
            foregroundPixels = foregroundPixels,
        )
    }
}
