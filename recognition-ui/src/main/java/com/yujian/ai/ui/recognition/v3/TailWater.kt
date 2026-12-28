package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** S clock in logical milliseconds. No player intro or separate animation time. */
internal object TailWater {
    const val LOCK = 5048f
    // 3448 is the reveal-local instant. Translate once for explicit comparison clocks.
    fun lockAt(handoff:Float) = LOCK + (handoff-7280f)
    fun ease(a: Float, b: Float, s: Float): Float {
        val t = ((s-a)/(b-a)).coerceIn(0f,1f)
        return t*t*(3-2*t)
    }
    fun front(s: Float): Float {
        val t = ((s-2300f)/1120f).coerceIn(0f,1f)
        return t*(.132f+.868f*t)*(1+.85f*ease(.19f,.66f,t))
    }
    fun pull(s: Float) = ease(4190f,5010f,s)
    fun pulse(s: Float) = ease(4450f,4980f,s)*(1-ease(LOCK,5110f,s))
    fun gather(i: Int, s: Float) = ease(4170f+i%17*15,4935f+i%11*8,s)
    fun travel(p: Float) = p*p*(1.18f-.18f*p)
    fun progress(local: Float) = ((local-3448f)/565f).coerceIn(0f,1f)
    fun leadTime(s: Float) = min(s, LOCK)
    class Seed {
        private var state = 34719
        fun next(): Float {
            state = state*1664525+1013904223
            return ((state.toLong() and 0xffffffffL)/4294967296.0).toFloat().coerceAtMost(.99999994f)
        }
    }

    // Derivatives use the pixel pitch of each axis, including the one-sided viewport edges.
    fun normal(d: FloatArray, i: Int, w: Int, dx: Float, dy: Float): Offset {
        val l = if (i%w==0) i else i-1
        val r = if (i%w==w-1) i else i+1
        val t = if (i<w) i else i-w
        val b = if (i+w>=d.size) i else i+w
        val x = (d[r]-d[l])/((r-l).coerceAtLeast(1)*dx)
        val y = (d[b]-d[t])/(((b-t)/w).coerceAtLeast(1)*dy)
        return Offset(x,y)/hypot(x,y).coerceAtLeast(.0001f)
    }

    /** Body UV, never the padded trim's UV. Extrapolate through the nearest border cell. */
    fun project(v: FloatArray, cols: Int, rows: Int, uv: Offset): Offset {
        val x = uv.x.coerceIn(-.35f,1.35f)*cols
        val y = uv.y.coerceIn(-.35f,1.35f)*rows
        val i = x.toInt().coerceIn(0,cols-1)
        val j = y.toInt().coerceIn(0,rows-1)
        val stride = 2*(cols+1)
        val k = stride*j+i*2
        fun row(n: Int) = Offset(v[n]+(v[n+2]-v[n])*(x-i),v[n+1]+(v[n+3]-v[n+1])*(x-i))
        val a = row(k)
        return a+(row(k+stride)-a)*(y-j)
    }

    fun tail(raw: IntArray, shown: IntArray, w: Int, h: Int, axis: Offset?): Offset? {
        if (axis == null || w<=0 || h<=0 || w.toLong()*h !in 1L..FishWorkGrid.PIXELS || raw.size!=w*h || shown.size!=w*h) return null
        var best = Float.POSITIVE_INFINITY
        var index = -1
        for (i in raw.indices) {
            if (raw[i] ushr 24 < 200 || shown[i] ushr 24 < 200) continue
            val d = (i%w+.5f-w*.5f)*axis.x+(i/w+.5f-h*.5f)*axis.y
            if (d<best) { best=d; index=i }
        }
        if (index<0 || best > -.28f*max(w,h)) return null
        return Offset((index%w+.5f)/w,(index/w+.5f)/h)
    }

    fun ridge(diff: Float, alpha: Int, fromHead: Float) =
        if (alpha<85) 0 else (min(220f,max(0f,diff-2)*7)*ease(.08f,.21f,fromHead)).roundToInt()
}
