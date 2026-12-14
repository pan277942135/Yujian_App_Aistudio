package com.yujian.ai.ui.recognition

import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometry
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import kotlin.math.hypot

/** Maps canonical photo-normalized Mask contour coordinates through the photo transform used by Canvas. */
internal fun recognitionContourToViewportGeometry(
    contour: List<RecognitionContourSegment>,
    transform: RecognitionImageTransform,
): List<WaterLightPathGeometry> {
    if (contour.size < 3 || contour.firstOrNull()?.beginsContour != true ||
        contour.lastOrNull()?.closesContour != true || contour.drop(1).any { it.beginsContour } ||
        contour.dropLast(1).any { it.closesContour }
    ) return emptyList()

    fun point(x: Float, y: Float): WaterLightPathPoint {
        val mapped = transform.mapNormalized(x, y)
        return WaterLightPathPoint(mapped.x, mapped.y)
    }

    val geometry = contour.map { segment ->
        WaterLightPathGeometry(
            start = point(segment.startX, segment.startY),
            control1 = point(segment.control1X, segment.control1Y),
            control2 = point(segment.control2X, segment.control2Y),
            end = point(segment.endX, segment.endY),
        )
    }
    if (geometry.any { !it.isValid() }) return emptyList()
    fun samePoint(a: WaterLightPathPoint, b: WaterLightPathPoint): Boolean =
        hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) <= 1.5
    if (!samePoint(geometry.first().start, geometry.last().end) ||
        geometry.zipWithNext().any { (a, b) -> !samePoint(a.end, b.start) }
    ) return emptyList()
    return geometry
}
