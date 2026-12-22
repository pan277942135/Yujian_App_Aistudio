package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs
import kotlin.math.ceil

data class ScanOwner(val session: String, val attempt: String, val image: String, val sha: String, val version: Long)

data class ScanViewport(
    val width: Float,
    val height: Float,
    val shutter: Offset = Offset(width / 2, height * 816.1f / 935),
    val diameter: Float = 99.27f * minOf(width / 420, height / 935),
    val safeTop: Float = 0f,
    val safeLeft: Float = 0f,
    val safeRight: Float = 0f,
    val promptHalfHeight: Float = 20f * height / 935,
) {
    val unit = minOf(width / 420, height / 935)
    val promptY = shutter.y - diameter / 2 - 19 * unit
    val window = Rect(0f, 0f, width, height)
    val protection = Rect(safeLeft, safeTop, width - safeRight, (promptY - promptHalfHeight).coerceIn(height * .1f, height))
}

/** Only an already verified same-frame union of all important regions can opt into cropping. */
data class ScanProtection(val owner: ScanOwner, val viewport: ScanViewport, val union: Rect, val fullWidthTop: Float)

data class PhotoMatrix(val scale: Float, val offset: Offset) {
    fun map(px: Offset) = px * scale + offset
    fun inverse() = PhotoMatrix(1f / scale, -offset / scale)
}

/** Immutable T0 geometry. A late segmentation result cannot choose another projection. */
class ScanProjection private constructor(
    val owner: ScanOwner,
    val viewport: ScanViewport,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val photo: Rect,
    val fadeStart: Float,
    val fadeEnd: Float,
    val protection: ScanProtection?,
) {
    val unit get() = viewport.unit
    val sourceToWindow = PhotoMatrix(photo.width / sourceWidth, photo.topLeft)
    val windowToSource = sourceToWindow.inverse()
    val visible = photo.intersect(viewport.window)
    val reason = if (protection != null) "VERIFIED_VIEW" else "PRESERVE_SOURCE"
    val normalizedPhoto = Rect(photo.left/viewport.width,photo.top/viewport.height,
        photo.right/viewport.width,photo.bottom/viewport.height)

    fun map(p: Offset) = sourceToWindow.map(Offset(p.x*sourceWidth,p.y*sourceHeight))
    fun map(bounds: Rect) = Rect(map(bounds.topLeft), map(bounds.bottomRight))
    fun mapRoi(roi: Rect, point: Offset) = map(roi.topLeft + Offset(point.x*roi.width, point.y*roi.height))
    fun accepts(key: ScanOwner, view: ScanViewport) = key == owner && view == viewport
    fun opacity(y: Float): Float {
        val t = ((y - fadeStart) / (fadeEnd - fadeStart)).coerceIn(0f, 1f)
        return 1 - t * t * (3 - 2*t)
    }
    fun bounce(bounds: Rect, centroid: Offset): BounceLimit {
        val area = viewport.protection
        val box = map(bounds).translate(-area.topLeft)
        return R4WaveMath.bounceLimit(box, map(centroid) - area.topLeft, area.width, area.height, unit)
    }

    companion object {
        fun create(owner: ScanOwner, viewport: ScanViewport, width: Int, height: Int,
                   proof: ScanProtection? = null): ScanProjection {
            require(width > 0 && height > 0 && viewport.width > 0 && viewport.height > 0)
            val area = viewport.protection
            val sy = viewport.height / 935f
            val end = minOf(724 * sy, area.bottom)
            val base = (end - 36 * sy).coerceAtLeast(sy)
            val start = (end - 84 * sy).coerceAtLeast(0f)
            val top = area.top.coerceIn(0f, base * .9f)
            val fullHeight = viewport.width * height / width
            if (proof != null && proof.owner == owner && proof.viewport == viewport &&
                proof.union.isFinite && !proof.union.isEmpty && proof.fullWidthTop.isFinite() &&
                proof.union.left >= 0 && proof.union.top >= 0 && proof.union.right <= 1 && proof.union.bottom <= 1 &&
                proof.fullWidthTop <= 0 && fullHeight + proof.fullWidthTop >= start &&
                fullHeight <= end + 48*sy && proof.fullWidthTop >= -24*sy) {
                val full = Rect(0f,proof.fullWidthTop,viewport.width,proof.fullWidthTop + fullHeight)
                val candidate = ScanProjection(owner,viewport,width,height,full,start,end,proof)
                val important = candidate.map(proof.union)
                if (important.top >= top && important.bottom <= start - 2*sy &&
                    important.left >= area.left && important.right <= area.right) return candidate
            }
            val usableWidth = area.width.coerceIn(1f, viewport.width)
            val scale = minOf(usableWidth / width, (base-top) / height)
            val w = width * scale
            val h = height * scale
            val x = area.center.x - w/2
            val y = top + (base-top-h)/2
            val photo = Rect(x,y,x+w,y+h)
            val from = maxOf(start,ceil(photo.bottom - .0001f)).coerceAtMost(end - sy)
            return ScanProjection(owner,viewport,width,height,photo,from,end,null)
        }
    }
}
internal object MaskGuard {
    /** A tangent fin can touch a border. Reject an extended, flat cross-section at a source edge. */
    fun cutAcrossEdge(px: IntArray,w: Int,h: Int,bounds: Rect): Boolean {
        fun spans(offset:Int, stride:Int, size:Int, extent:Float):Boolean {
            var run=0
            for(index in 0 until size) {
                run = if(px[offset+index*stride] == -1) run+1 else 0
                if(run >= maxOf(4f,.22f*extent)) return true
            }
            return false
        }
        return spans(0,1,w,w*bounds.width) || spans((h-1)*w,1,w,w*bounds.width) ||
            spans(0,w,h,h*bounds.height) || spans(w-1,w,h,h*bounds.height)
    }

    fun accepts(px: IntArray, w: Int, h: Int, bounds: Rect): Boolean {
        if (w < 2 || h < 2 || w.toLong() * h != px.size.toLong()) return false
        var l = w
        var t = h
        var r = 0
        var b = 0
        var count = 0
        for (i in px.indices) {
            if (px[i] == 0) continue
            if (px[i] != -1) return false
            val x = i % w
            val y = i / w
            l = minOf(l, x)
            r = maxOf(r, x + 1)
            t = minOf(t, y)
            b = maxOf(b, y + 1)
            count++
        }
        return count >= 4 && count < (r - l) * (b - t) &&
            abs(l - bounds.left * w) <= 3 && abs(r - bounds.right * w) <= 3 &&
            abs(t - bounds.top * h) <= 3 && abs(b - bounds.bottom * h) <= 3
    }
}
