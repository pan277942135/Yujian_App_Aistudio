package com.yujian.ai.ui.waterlight.mask

import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ui.recognition.RecognitionContourSegment

/** Convert the actual output-grid contour into canonical, EXIF-normalized PhotoSpace once. */
object WaterLightMaskAdapter {
    fun toPhotoSpace(metadata: MaskGeometryMetadata, gridContour: List<RecognitionContourSegment>): List<RecognitionContourSegment> {
        require(metadata.canonicalWidth > 0 && metadata.canonicalHeight > 0 &&
            metadata.maskGridWidth > 0 && metadata.maskGridHeight > 0)
        fun map(x: Float, y: Float): Pair<Float, Float> {
            val points = floatArrayOf(x * metadata.maskGridWidth, y * metadata.maskGridHeight)
            metadata.modelToPhotoTransform.mapPoints(points)
            return (points[0] / metadata.canonicalWidth) to (points[1] / metadata.canonicalHeight)
        }
        return gridContour.map { s ->
            require(listOf(s.startX, s.startY, s.endX, s.endY, s.control1X, s.control1Y,
                s.control2X, s.control2Y).all { it.isFinite() && it in 0f..1f })
            val start = map(s.startX, s.startY)
            val end = map(s.endX, s.endY)
            val control1 = map(s.control1X, s.control1Y)
            val control2 = map(s.control2X, s.control2Y)
            s.copy(startX = start.first, startY = start.second, endX = end.first, endY = end.second,
                control1X = control1.first, control1Y = control1.second,
                control2X = control2.first, control2Y = control2.second)
        }
    }
}
