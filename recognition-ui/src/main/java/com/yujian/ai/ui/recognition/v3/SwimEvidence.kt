package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** All measurements are made on M0. PCA supplies an unsigned frame, never a heading. */
internal object SwimEvidence {
    data class Decision(val axis: Offset?, val reason: String, val detail: String)
    private data class End(val head: Int, val neck: Int, val fan: Int, val eye: Boolean, val shape: Boolean)

    fun direction(p: BodyProfile, pixels: IntArray): Int {
        val v = inspect(p, pixels).axis ?: return 0
        return (if (p.vertical) v.y else v.x).sign.toInt()
    }

    fun inspect(p: BodyProfile, pixels: IntArray): Decision {
        fun reject(reason: String, detail: String = "") = Decision(null, reason, detail)
        if (p.area < 140 * 16 || p.length < 100) return reject("POSE_TOO_SMALL")
        var xx = 0.0
        var yy = 0.0
        var xy = 0.0
        var sx = 0.0
        var sy = 0.0
        for (i in pixels.indices) if (pixels[i] < 0) {
            val x = (i % p.width).toDouble()
            val y = (i / p.width).toDouble()
            sx += x
            sy += y
            xx += x*x
            yy += y*y
            xy += x*y
        }
        xx -= sx*sx/p.area
        yy -= sy*sy/p.area
        xy -= sx*sy/p.area
        if (hypot(xx-yy, 2*xy) < .55*(xx+yy)) return reject("POSE_ISOTROPIC")
        val a = .5*atan2(2*xy,xx-yy)
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val reach = ceil(hypot(p.width.toFloat(),p.height.toFloat())).toInt()+1
        val lo = IntArray(2*reach+1) { reach }
        val hi = IntArray(lo.size) { -reach }
        val count = IntArray(lo.size)
        var first = lo.lastIndex
        var last = 0
        for (i in pixels.indices) if (pixels[i] < 0) {
            val x = i % p.width
            val y = i / p.width
            val u = reach + (c*x+s*y).roundToInt()
            val v = (c*y-s*x).roundToInt()
            lo[u] = min(lo[u],v)
            hi[u] = max(hi[u],v)

            first = min(first,u)
            last = max(last,u)
        }
        val length = last-first+1
        fun width(i: Int) = max(0,hi[i]-lo[i]+1)
        val thick = IntArray(length) { width(it+first) }.sortedArray()[length*2/3]
        val report = "axis=$c,$s length=$length thickness=$thick"
        if (length < 140 || thick < 32 || length !in 2*thick..6*thick)
            return reject("POSE_ASPECT",report)
        // Back-project each pixel centre. Counting splats from a rotated
        // raster would confuse diagonal bin collisions with missing tissue.
        for (i in first..last) {
            val u = i-reach
            for (v in lo[i]..hi[i]) {
                val x = (u*c-v*s).roundToInt()
                val y = (u*s+v*c).roundToInt()
                if (x in 0 until p.width && y in 0 until p.height && pixels[y*p.width+x] < 0) count[i]++
            }
        }
        val center = (first+last)/2
        // Average adjacent oblique bins to avoid rasterisation holes. A disconnected
        // midsection or large lateral bend is not a reliable pose.
        for (i in first+length/6..last-length/6) {
            var mass = 0
            var extent = 0
            for (k in i-2..i+2) {
                mass += count[k]
                extent += width(k)
            }
            if (mass < 2.4f*thick || extent > mass*1.12f) return reject("BODY_DISCONTINUOUS","$report at=$i")
            if (abs(hi[i]+lo[i]-hi[center]-lo[center]) > thick*.8f)
                return reject("POSE_CURVED","$report at=$i")
        }
        fun lum(i: Int): Int {
            val rgb = pixels[i]
            return if (rgb ushr 24 != 255) -1 else
                ((rgb shr 16 and 255)+2*(rgb shr 8 and 255)+(rgb and 255))/4
        }
        fun eye(sign: Int): Boolean {
            val r = max(2,thick/16)
            for (i in pixels.indices) {
                if (pixels[i] >= 0) continue
                val x = i % p.width
                val y = i / p.width
                if (x !in r until p.width-r || y !in r until p.height-r) continue
                val u = reach+(x*c+y*s).roundToInt()
                val depth = if (sign>0) last-u else u-first
                if (depth !in length*6/100..length*17/100 || abs(y*c-x*s-(hi[u]+lo[u])*.5f)<r) continue
                val pupil = lum(i)
                if (pupil !in 0..55 || lum(i+1) !in 0..65 || lum(i-1) !in 0..65 ||
                    lum(i+p.width) !in 0..65 || lum(i-p.width) !in 0..65) continue
                if (minOf(lum(i+r),lum(i-r),lum(i+p.width*r),lum(i-p.width*r))>pupil+68) return true
            }
            return false
        }
        fun end(sign: Int): End {
            fun station(percent: Int): Int {
                val u = if (sign>0) last-length*percent/100 else first+length*percent/100
                return IntArray(5) { width(u+it-2) }.sortedArray()[2]
            }
            val head = station(12)
            val neck = (79..87).minOf { station(it) }
            val fan = (91..96).maxOf { station(it) }
            val shape = head>=thick*.6f && neck in 1..(thick*.52f).toInt() &&
                fan>=neck*1.35f && head>=neck*1.5f
            return End(head,neck,fan,eye(sign),shape)
        }
        val plus = end(1)
        val minus = end(-1)
        val detail = "$report plus=$plus minus=$minus"
        if (plus.shape==minus.shape) return reject("TAIL_AMBIGUOUS",detail)
        if (plus.eye==minus.eye || plus.eye!=plus.shape) return reject("EYE_CONFLICT_OR_MISSING",detail)
        return Decision(Offset(c,s)*(if (plus.eye) 1f else -1f),"NONE",detail)
    }
}
