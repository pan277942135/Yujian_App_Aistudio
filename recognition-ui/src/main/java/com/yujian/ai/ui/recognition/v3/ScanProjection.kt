package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs

/** All display geometry starts at the EXIF-upright image. */
data class ScanProjection(val photo: Rect, val unit: Float, val fadeStart: Float, val fadeEnd: Float) {
    fun map(p: Offset) = Offset(photo.left + p.x * photo.width, photo.top + p.y * photo.height)
    fun map(bounds: Rect) = Rect(map(bounds.topLeft), map(bounds.bottomRight))

    companion object {
        fun create(w: Float, h: Float, aspect: Float, camera: Boolean, subject: Rect? = null): ScanProjection {
            require(w > 0 && h > 0 && aspect > 0 && aspect.isFinite())
            val u = minOf(w / 420, h / 935)
            val desiredWidth = (if (camera) 420 else 396) * u
            val width = minOf(desiredWidth, 760 * u * aspect)
            val height = width / aspect
            val left = (w - width) / 2
            val y = (h - 935 * u) / 2
            val top = y + when {
                height < 590 * u -> (708 * u - height) / 2
                camera && (subject == null || subject.top * height > 15 * u) -> -14 * u
                else -> 0f
            }
            val start = maxOf(y + 640 * u, top + height * (subject?.bottom ?: 0f) + 2 * u)
            return ScanProjection(Rect(left, top, left + width, top + height), u, start, start + 84 * u)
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
