package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * V3.2 geometry: the anti-aliased outline of the *real* fish, plus the outward water ring that
 * drives the environment retreat (K06).
 *
 * Everything here is expressed in photo-normalized space (0..1 on both axes). The overlay maps that
 * space onto the canvas with a single non-uniform transform, so the outline, the water ring and the
 * fish pixels always share one coordinate system and can never drift apart.
 */
internal object FishScanGeometryPaths {

    /** The real contour as one closed cubic path. One path, drawn once per frame at most. */
    fun contourPath(contour: FishSubjectContourGeometry): Path {
        val path = Path()
        val segments = contour.segments
        if (segments.isEmpty()) return path
        val first = segments.first()
        path.moveTo(first.startX, first.startY)
        for (s in segments) {
            path.cubicTo(s.control1X, s.control1Y, s.control2X, s.control2Y, s.endX, s.endY)
        }
        return path
    }

    /** Arc length of the closed contour in normalized units, for progress mapping. */
    fun contourLength(path: Path): Float {
        val measure = PathMeasure()
        measure.setPath(path, true)
        val length = measure.length
        return if (length.isFinite() && length > 0f) length else 0f
    }

    /**
     * Partial outline: the exact sub-arc of the real path. Used by K03 (one closed ring, 360ms) only
     * — it is the same path every frame, so the stroke is identical to the finished outline.
     */
    fun partial(path: Path, length: Float, progress: Float): Path {
        val out = Path()
        if (length <= 0f || progress <= 0f) return out
        val measure = PathMeasure()
        measure.setPath(path, true)
        val end = (length * progress.coerceIn(0f, 1f))
        if (end <= 0f) return out
        measure.getSegment(0f, end, out, true)
        return out
    }

    /** Point at a fraction of the real arc, for the travelling water light. */
    fun pointAt(path: Path, length: Float, fraction: Float): Offset {
        if (length <= 0f) return Offset.Zero
        val measure = PathMeasure()
        measure.setPath(path, true)
        val d = (length * fraction.coerceIn(0f, 1f))
        val p = runCatching { measure.getPosition(d) }.getOrDefault(Offset.Zero)
        return p
    }

    /**
     * Samples the real path into a polygon, so the water ring is the fish's own outline offset
     * outward — never a circle or a rectangle standing in for the fish.
     */
    fun sample(path: Path, length: Float, steps: Int): List<Offset> {
        if (length <= 0f) return emptyList()
        val measure = PathMeasure()
        measure.setPath(path, true)
        val n = steps.coerceIn(24, 512)
        val points = ArrayList<Offset>(n)
        for (i in 0 until n) {
            val d = length * (i.toFloat() / n.toFloat())
            points += runCatching { measure.getPosition(d) }.getOrDefault(Offset.Zero)
        }
        return points
    }

    /** Samples an already-measured canvas path into a polygon, in canvas units. */
    fun sample(measure: PathMeasure, length: Float, steps: Int): List<Offset> {
        if (length <= 0f) return emptyList()
        val n = steps.coerceIn(24, 512)
        val points = ArrayList<Offset>(n)
        for (i in 0 until n) {
            val d = length * (i.toFloat() / n.toFloat())
            points += runCatching { measure.getPosition(d) }.getOrDefault(Offset.Zero)
        }
        return points
    }

    /**
     * Closed ring at distance [radius] outside the sampled outline, with a slow travelling ripple so
     * the retreat reads as water rather than as a scaling animation.
     *
     * The sign of the normal is resolved from the real polygon orientation, so the ring always grows
     * away from the fish even when the detector traced the contour clockwise.
     */
    fun offsetRing(
        points: List<Offset>,
        radius: Float,
        rippleAmplitude: Float,
        phase: Float,
    ): Path {
        val path = Path()
        if (points.size < 3) return path
        val ccw = signedArea(points) > 0f
        for (i in points.indices) {
            val prev = points[(i - 1 + points.size) % points.size]
            val next = points[(i + 1) % points.size]
            val tx = next.x - prev.x
            val ty = next.y - prev.y
            val len = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-6f)
            // Outward normal for a counter-clockwise polygon is (-ty, tx).
            val sign = if (ccw) 1f else -1f
            val nx = -ty / len * sign
            val ny = tx / len * sign
            val u = i.toFloat() / points.size.toFloat()
            val wobble = rippleAmplitude * sin(u * 6.2831853f * 3f - phase)
            val r = (radius + wobble).coerceAtLeast(0f)
            val x = points[i].x + nx * r
            val y = points[i].y + ny * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    /**
     * The same real cubic path, built directly in canvas coordinates. Control points are mapped one
     * by one, so the outline keeps its true curvature and is never re-approximated by a polyline.
     */
    fun contourPathMapped(
        contour: FishSubjectContourGeometry,
        scaleX: Float,
        scaleY: Float,
        dx: Float,
        dy: Float,
    ): Path {
        val path = Path()
        val segments = contour.segments
        if (segments.isEmpty()) return path
        val first = segments.first()
        path.moveTo(dx + first.startX * scaleX, dy + first.startY * scaleY)
        for (s in segments) {
            path.cubicTo(
                dx + s.control1X * scaleX, dy + s.control1Y * scaleY,
                dx + s.control2X * scaleX, dy + s.control2Y * scaleY,
                dx + s.endX * scaleX, dy + s.endY * scaleY,
            )
        }
        return path
    }

    /** Point at a fraction of an already-measured canvas path. */
    fun pointAt(measure: PathMeasure, length: Float, fraction: Float): Offset {
        if (length <= 0f) return Offset.Zero
        return runCatching { measure.getPosition((length * fraction.coerceIn(0f, 1f))) }
            .getOrDefault(Offset.Zero)
    }

    /** Closed sub-arc of an already-measured path, in canvas units. */
    fun partialOf(measure: PathMeasure, length: Float, from: Float, to: Float): Path {
        val out = Path()
        val start = (length * from.coerceIn(0f, 1f))
        val end = (length * to.coerceIn(0f, 1f))
        if (end <= start) return out
        runCatching { measure.getSegment(start, end, out, true) }
        return out
    }

    /** Reused ripple phase: the crest travels outward while the ring expands. */
    fun ripplePhase(wave: Float): Float = wave * 6.28f

    /**
     * Closed strip between two offsets of the same outline — the refraction band of the wave
     * front. Outer run forward, inner run reversed, so the polygon has no self-crossing and any
     * canvas clip fills it as a band (not as a disc and not as a ring with a hole).
     */
    fun ringBand(
        points: List<Offset>,
        outerRadius: Float,
        innerRadius: Float,
        rippleAmplitude: Float,
        phase: Float,
    ): Path {
        val path = Path()
        if (points.size < 3) return path
        val ccw = signedArea(points) > 0f
        val sign = if (ccw) 1f else -1f
        val normals = FloatArray(points.size * 2)
        for (i in points.indices) {
            val prev = points[(i - 1 + points.size) % points.size]
            val next = points[(i + 1) % points.size]
            val tx = next.x - prev.x
            val ty = next.y - prev.y
            val len = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-6f)
            normals[i * 2] = -ty / len * sign
            normals[i * 2 + 1] = tx / len * sign
        }
        val outer = (outerRadius + rippleAmplitude).coerceAtLeast(0f)
        val inner = (innerRadius - rippleAmplitude).coerceAtLeast(0f)
        var started = false
        for (i in points.indices) {
            val x = points[i].x + normals[i * 2] * outer
            val y = points[i].y + normals[i * 2 + 1] * outer
            if (!started) {
                path.moveTo(x, y)
                started = true
            } else {
                path.lineTo(x, y)
            }
        }
        for (i in points.indices.reversed()) {
            path.lineTo(
                points[i].x + normals[i * 2] * inner,
                points[i].y + normals[i * 2 + 1] * inner,
            )
        }
        path.close()
        return path
    }

    private fun signedArea(points: List<Offset>): Float {
        var area = 0f
        for (i in points.indices) {
            val a = points[i]
            val b = points[(i + 1) % points.size]
            area += (a.x * b.y - b.x * a.y)
        }
        return area * 0.5f
    }

    /** Normalized radius big enough to cover the whole viewport from any contour point. */
    fun coverRadius(aspect: Float): Float {
        val a = if (aspect.isFinite() && aspect > 0f) aspect else 0.75f
        // Diagonal of a 1 x (1/aspect) box plus a margin for the ripple crest.
        return sqrt(1f + (1f / a) * (1f / a)) * 1.15f + 0.08f
    }

    @Suppress("unused")
    private fun unusedAbs(v: Float): Float = abs(v)

    @Suppress("unused")
    private fun unusedCos(v: Float): Float = cos(v)
}
