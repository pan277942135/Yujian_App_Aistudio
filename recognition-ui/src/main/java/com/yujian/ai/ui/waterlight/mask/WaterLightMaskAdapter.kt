package com.yujian.ai.ui.waterlight.mask

import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.FishSubjectContourSegment
import com.yujian.ai.ui.recognition.RecognitionContourSegment

/** Convert the actual output-grid contour into canonical, EXIF-normalized PhotoSpace once. */
object WaterLightMaskAdapter {
    fun toPhotoSpace(
        metadata: MaskGeometryMetadata,
        trustedGeometry: FishSubjectContourGeometry,
    ): List<RecognitionContourSegment> {
        require(trustedGeometry.isComplete()) { "TRUSTED_CONTOUR_GEOMETRY_INVALID" }
        require(metadata.maskGridWidth == trustedGeometry.maskGridWidth &&
            metadata.maskGridHeight == trustedGeometry.maskGridHeight &&
            metadata.contourVersion == trustedGeometry.contourAlgorithmVersion &&
            metadata.canonicalMaskContentSha256 == trustedGeometry.canonicalMaskContentSha256 &&
            metadata.contourContentSha256 == trustedGeometry.contourContentSha256)
        return toPhotoSpace(metadata, trustedGeometry.segments.map { it.toRecognitionSegment() })
    }

    fun toPhotoSpace(metadata: MaskGeometryMetadata, gridContour: List<RecognitionContourSegment>): List<RecognitionContourSegment> {
        require(metadata.canonicalWidth > 0 && metadata.canonicalHeight > 0 &&
            metadata.maskGridWidth > 0 && metadata.maskGridHeight > 0)
        fun map(x: Float, y: Float): Pair<Float, Float> {
            val point = metadata.modelToPhotoTransform.mapGridPoint(
                x * metadata.maskGridWidth,
                y * metadata.maskGridHeight,
            )
            return (point.x / metadata.canonicalWidth) to (point.y / metadata.canonicalHeight)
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

    private fun FishSubjectContourSegment.toRecognitionSegment() = RecognitionContourSegment(
        startX = startX,
        startY = startY,
        endX = endX,
        endY = endY,
        control1X = control1X,
        control1Y = control1Y,
        control2X = control2X,
        control2Y = control2Y,
        beginsContour = beginsContour,
        closesContour = closesContour,
    )
}
