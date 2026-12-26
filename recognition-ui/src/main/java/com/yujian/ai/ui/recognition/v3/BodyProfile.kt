package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Local coordinates are pixel centres in the upright cutout. Never edits the source mask. */
internal class BodyProfile(val width: Int, val height: Int, mask: IntArray) {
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
        for (i in mask.indices) if (mask[i] < 0) {
            val x = if (vertical) i / width else i % width
            val y = if (vertical) i % width else i / width
            if (y < low[x]) low[x] = y
            if (y > high[x]) high[x] = y
            mass[x]++
            area++
        }
        thickness = mass.sortedArray()[length * 2 / 3]
    }

    fun index(x: Int, y: Int) = if (vertical) y + x * width else x + y * width
    fun protected(x: Int): Boolean = x < length / 6 || x >= length - length / 6 ||
        mass[x] < thickness * .48 || high[x] - low[x] + 1 > mass[x] * 1.12

    data class Gap(val side: Int, val left: Int, val right: Int, val depth: Int, val safe: Boolean)
    fun edge(side: Int, x: Int) = if (side > 0) high[x] else low[x]
    fun target(g: Gap, x: Int): Int {
        val a = edge(g.side, g.left)
        val b = edge(g.side, g.right)
        return a + ((b - a) * (x - g.left).toFloat() / (g.right - g.left)).roundToInt()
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
