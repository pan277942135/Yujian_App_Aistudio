package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.identify.DisplayPoint
import com.yujian.ai.ui.identify.DisplayRect
import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometry
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometryFactory
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint

/** Geometry builders shared by the Stage-04/05 producer and its decision gate. */
object RecognitionRevealPathGeometry {
    fun perimeterArrival(
        transform: RecognitionImageTransform,
        detectorBox: NormalizedFishBox,
        releaseEndpoint: WaterLightPathPoint,
        seed: Int,
    ): WaterLightPathGeometry? {
        if (!releaseEndpoint.isValid() || !detectorBox.isValidNormalized()) return null
        val rect = transform.photoContentRect
        if (!rect.isValid()) return null
        val detectorRect = transform.mapBoxRect(detectorBox)
        // Target the detector boundary point facing the Orb's release contact instead of the
        // dead center of the box, preventing tall centered fish from jumping 90 deg to a side edge.
        val facingOnDetector = DisplayPoint(
            releaseEndpoint.x.coerceIn(detectorRect.left, detectorRect.right),
            releaseEndpoint.y.coerceIn(detectorRect.top, detectorRect.bottom),
        )
        val entry = nearestPerimeterAnchor(
            rect = rect,
            point = facingOnDetector,
            preferNear = releaseEndpoint,
            preserveSameEdgeAs = releaseEndpoint,
        ) ?: return null
        val start = DisplayPoint(releaseEndpoint.x, releaseEndpoint.y)
        if (kotlin.math.hypot(entry.x - start.x, entry.y - start.y) < 1f) {
            // The release already touched the perimeter: advance along that edge.
            val step = minOf(24f, maxOf(rect.width, rect.height) * .08f)
            val target = when {
                kotlin.math.abs(entry.y - rect.top) < .01f || kotlin.math.abs(entry.y - rect.bottom) < .01f ->
                    DisplayPoint((entry.x + (if (entry.x + step <= rect.right) step else -step)).coerceIn(rect.left, rect.right), entry.y)
                else -> DisplayPoint(entry.x, (entry.y + (if (entry.y + step <= rect.bottom) step else -step)).coerceIn(rect.top, rect.bottom))
            }
            return collinearSegment(releaseEndpoint, WaterLightPathPoint(target.x, target.y))
        }
        val entryPoint = WaterLightPathPoint(entry.x, entry.y)
        if (shareSamePerimeterEdge(rect, releaseEndpoint, entryPoint)) {
            // Travel strictly along the shared boundary edge without bowing into the photo interior.
            return collinearSegment(releaseEndpoint, entryPoint)
        }
        val corner = outerCornerBetween(rect, releaseEndpoint, entryPoint)
        if (corner != null) {
            return WaterLightPathGeometry(
                start = releaseEndpoint,
                control1 = WaterLightPathPoint(
                    releaseEndpoint.x + (corner.x - releaseEndpoint.x) * .65f,
                    releaseEndpoint.y + (corner.y - releaseEndpoint.y) * .65f,
                ),
                control2 = WaterLightPathPoint(
                    entryPoint.x + (corner.x - entryPoint.x) * .65f,
                    entryPoint.y + (corner.y - entryPoint.y) * .65f,
                ),
                end = entryPoint,
            ).takeIf(WaterLightPathGeometry::isValid)
        }
        return WaterLightPathGeometryFactory.between(
            start = releaseEndpoint,
            end = entryPoint,
            seed = seed,
        )?.takeIf(WaterLightPathGeometry::isValid)
    }

    fun fishContact(
        transform: RecognitionImageTransform,
        contactPointNormalizedSource: WaterLightPathPoint,
        seed: Int,
        taskSplitPoint: WaterLightPathPoint? = null,
    ): WaterLightPathGeometry? {
        if (!contactPointNormalizedSource.isValid() ||
            contactPointNormalizedSource.x !in 0f..1f || contactPointNormalizedSource.y !in 0f..1f
        ) return null
        val rect = transform.photoContentRect
        if (!rect.isValid()) return null
        val contact = transform.mapNormalized(contactPointNormalizedSource.x, contactPointNormalizedSource.y)
        if (!contact.isInside(rect)) return null
        val perimeter = taskSplitPoint?.let { DisplayPoint(it.x, it.y) }
            ?: nearestPerimeterAnchor(rect, contact)
            ?: return null
        val onPerimeter =
            (kotlin.math.abs(perimeter.x - rect.left) <= .5f || kotlin.math.abs(perimeter.x - rect.right) <= .5f) &&
                perimeter.y in rect.top - .5f..rect.bottom + .5f ||
                (kotlin.math.abs(perimeter.y - rect.top) <= .5f || kotlin.math.abs(perimeter.y - rect.bottom) <= .5f) &&
                perimeter.x in rect.left - .5f..rect.right + .5f
        if (!onPerimeter) return null
        return WaterLightPathGeometryFactory.between(
            start = WaterLightPathPoint(perimeter.x, perimeter.y),
            end = WaterLightPathPoint(contact.x, contact.y),
            seed = seed,
        )?.takeIf(WaterLightPathGeometry::isValid)
    }

    private enum class Edge { TOP, RIGHT, BOTTOM, LEFT }

    private fun perimeterEdgeOf(rect: DisplayRect, point: DisplayPoint): Edge? = when {
        kotlin.math.abs(point.y - rect.top) <= .5f && point.x in rect.left - .5f..rect.right + .5f -> Edge.TOP
        kotlin.math.abs(point.y - rect.bottom) <= .5f && point.x in rect.left - .5f..rect.right + .5f -> Edge.BOTTOM
        kotlin.math.abs(point.x - rect.left) <= .5f && point.y in rect.top - .5f..rect.bottom + .5f -> Edge.LEFT
        kotlin.math.abs(point.x - rect.right) <= .5f && point.y in rect.top - .5f..rect.bottom + .5f -> Edge.RIGHT
        else -> null
    }

    private fun shareSamePerimeterEdge(rect: DisplayRect, a: WaterLightPathPoint, b: WaterLightPathPoint): Boolean {
        val ea = perimeterEdgeOf(rect, DisplayPoint(a.x, a.y)) ?: return false
        val eb = perimeterEdgeOf(rect, DisplayPoint(b.x, b.y)) ?: return false
        return ea == eb
    }

    private fun outerCornerBetween(
        rect: DisplayRect,
        start: WaterLightPathPoint,
        end: WaterLightPathPoint,
    ): WaterLightPathPoint? {
        val es = perimeterEdgeOf(rect, DisplayPoint(start.x, start.y)) ?: return null
        val ee = perimeterEdgeOf(rect, DisplayPoint(end.x, end.y)) ?: return null
        if (es == ee) return null
        val startHorizontal = es == Edge.TOP || es == Edge.BOTTOM
        val endHorizontal = ee == Edge.TOP || ee == Edge.BOTTOM
        if (startHorizontal == endHorizontal) return null
        return WaterLightPathPoint(
            if (startHorizontal) end.x else start.x,
            if (startHorizontal) start.y else end.y,
        )
    }

    private fun collinearSegment(
        start: WaterLightPathPoint,
        end: WaterLightPathPoint,
    ): WaterLightPathGeometry? = WaterLightPathGeometry(
        start = start,
        control1 = WaterLightPathPoint(start.x + (end.x - start.x) / 3f, start.y + (end.y - start.y) / 3f),
        control2 = WaterLightPathPoint(start.x + (end.x - start.x) * 2f / 3f, start.y + (end.y - start.y) * 2f / 3f),
        end = end,
    ).takeIf(WaterLightPathGeometry::isValid)

    private fun nearestPerimeterAnchor(
        rect: DisplayRect,
        point: DisplayPoint,
        preferNear: WaterLightPathPoint? = null,
        preserveSameEdgeAs: WaterLightPathPoint? = null,
    ): DisplayPoint? {
        if (!rect.isValid() || !point.x.isFinite() || !point.y.isFinite()) return null
        val candidates = listOf(
            Edge.TOP to DisplayPoint(point.x.coerceIn(rect.left, rect.right), rect.top),
            Edge.RIGHT to DisplayPoint(rect.right, point.y.coerceIn(rect.top, rect.bottom)),
            Edge.BOTTOM to DisplayPoint(point.x.coerceIn(rect.left, rect.right), rect.bottom),
            Edge.LEFT to DisplayPoint(rect.left, point.y.coerceIn(rect.top, rect.bottom)),
        )
        fun distSq(a: DisplayPoint, b: DisplayPoint): Float {
            val dx = a.x - b.x
            val dy = a.y - b.y
            return dx * dx + dy * dy
        }
        val best = candidates.minWithOrNull(compareBy<Pair<Edge, DisplayPoint>> { (_, candidate) ->
            distSq(candidate, point)
        }.thenBy { (_, candidate) ->
            preferNear?.let { distSq(candidate, DisplayPoint(it.x, it.y)) } ?: 0f
        }) ?: return null
        val releaseEdge = preserveSameEdgeAs?.let { perimeterEdgeOf(rect, DisplayPoint(it.x, it.y)) }
        if (releaseEdge != null && releaseEdge != best.first) {
            val sameEdgeCandidate = candidates.firstOrNull { it.first == releaseEdge }?.second
            if (sameEdgeCandidate != null) {
                val bestDist = kotlin.math.sqrt(distSq(best.second, point))
                val sameEdgeDist = kotlin.math.sqrt(distSq(sameEdgeCandidate, point))
                if (sameEdgeDist <= bestDist * 1.45f) {
                    return sameEdgeCandidate
                }
            }
        }
        return best.second
    }

    private fun DisplayRect.isValid(): Boolean =
        listOf(left, top, right, bottom).all(Float::isFinite) && width > 1f && height > 1f

    private fun DisplayPoint.isInside(rect: DisplayRect): Boolean =
        x.isFinite() && y.isFinite() && x > rect.left && x < rect.right && y > rect.top && y < rect.bottom
}
