package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Local coordinates are pixel centres in the upright cutout. Never edits the source mask. */
internal class BodyProfile(val width: Int, val height: Int, mask: IntArray,
                           previous: BodyProfile? = null, changed: BooleanArray? = null, private val robust: Boolean = false) {
    val vertical = height > width
    val length = max(width, height)
    val cross = min(width, height)
    val low = IntArray(length) { cross }
    val high = IntArray(length) { -1 }
    private val mass = IntArray(length)
    var area = 0
        private set
    val thickness: Int

    init {
        require(width > 0 && height > 0 && width.toLong() * height == mask.size.toLong())
        require(previous == null || previous.width == width && previous.height == height && changed?.size == length)
        val step = if (vertical) 1 else width
        for (x in 0 until length) {
            if (previous != null && changed?.get(x) == false) {
                low[x] = previous.low[x]
                high[x] = previous.high[x]
                mass[x] = previous.mass[x]
                area += mass[x]
                continue
            }
            var i = if (vertical) x*width else x
            var first = cross
            var last = -1
            var total = 0
            for (y in 0 until cross) {
                if (mask[i] < 0) {
                    if (first == cross) first=y
                    last=y
                    total++
                }
                i += step
            }
            low[x]=first
            high[x]=last
            mass[x]=total
            area+=total
        }
        thickness = mass.sortedArray()[length * 2 / 3]
    }

    fun solid(station: Int): Boolean =
        high[station] >= low[station] && high[station]-low[station]+1 == mass[station]

    fun index(x: Int, y: Int) = if (vertical) y + x * width else x + y * width
    fun protected(x: Int): Boolean = x < length / 6 || x >= length - length / 6 ||
        mass[x] < thickness * .48 || high[x] - low[x] + 1 > mass[x] * 1.12

    data class Gap(val side: Int, val left: Int, val right: Int, val depth: Int, val safe: Boolean)
    fun edge(side: Int, x: Int) = if (side > 0) high[x] else low[x]
    fun target(g: Gap, x: Int): Int {
        val a = edge(g.side, g.left)
        val b = edge(g.side, g.right)
        val span=g.right-g.left
        val support=min(min(g.left,length-1-g.right),max(1,span/6))
        if (support==0 || a==b) return a
        val delta=(b-a).toFloat()
        // Monotone cubic Hermite, with tangents measured outside the missing arc.
        fun slope(rise: Int) = (rise*span/(delta*support)).coerceIn(0f,2f)
        fun shoulder(x:Int,dir:Int):Int {
            if (!robust || support<3) return edge(g.side,x+dir*support)
            val mid=x+dir*(support-1)
            return intArrayOf(edge(g.side,mid-1),edge(g.side,mid),edge(g.side,mid+1)).sorted()[1]
        }
        val l=slope(a-shoulder(g.left,-1))
        val r=slope(shoulder(g.right,1)-b)
        val t=(x-g.left).toFloat()/span
        return a+(delta*t*(l+t*(3-2*l-r+t*(l+r-2)))).roundToInt()
    }

    /** Multi-scale chords with two real shoulders. A chord is evidence for inspection only. */
    fun gaps(): List<Gap> {
        if (length < 48 || thickness < 16 || length < thickness * 1.6) return emptyList()
        val out = ArrayList<Gap>()
        val depth = IntArray(length)
        for (side in intArrayOf(-1, 1)) {
            depth.fill(0)
            for (radius in intArrayOf(thickness / 12, thickness / 5, thickness / 2)) {
                for (x in radius until length - radius) {
                    val v = edge(side, x)
                    val a = edge(side, x - radius)
                    val b = edge(side, x + radius)
                    if (a !in 0 until cross || b !in 0 until cross || protected(x)) continue
                    depth[x] = max(depth[x], min((a-v)*side, (b-v)*side))
                }
            }
            var x = 1
            val threshold = max(2, thickness / 35)
            while (x < length - 1 && out.size < 32) {
                if (depth[x] < threshold) { x++; continue }
                var l = x - 1
                while (x < length - 1 && depth[x] >= threshold) x++
                var r = x
                if (r-l < max(4, thickness / 20)) continue
                val reach = max(2, thickness / 10)
                for (u in l-1 downTo max(1,l-reach))
                    if ((edge(side,u)-edge(side,l))*side > 0) l=u
                for (u in r+1..min(length-2,r+reach))
                    if ((edge(side,u)-edge(side,r))*side > 0) r=u
                // Trim only at an independently trusted shoulder. Never traverse a
                // protected section or extend a repair onto a fin or a narrow peduncle.
                while (l+1<r && protected(l)) l++
                while (r>l+1 && protected(r)) r--
                if (r-l < max(4,thickness/20)) continue
                val probe = Gap(side,l,r,0,false)
                var peak = 0
                var safe = r-l <= thickness && abs(edge(side,l)-edge(side,r)) <= (r-l)*.48
                for (u in l..r) {
                    val d = (target(probe,u)-edge(side,u))*side
                    if (protected(u) || d < -threshold || d > mass[u]*.55) safe=false
                    peak=max(peak,d)
                }
                if (peak >= threshold) out.add(probe.copy(depth=peak,safe=safe))
                x = r + 1
            }
        }
        return out
    }
}
