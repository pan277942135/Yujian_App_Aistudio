package com.yujian.ai.ui.recognition.v3

import java.util.BitSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Read-only second opinion for a complete, unedited work mask. Never grants edit permission.
 * The caller separately checks ownership, the source cut, anatomy and all contact budgets. */
internal object OriginalBodyReview {
    fun reject(p: BodyProfile, raw: IntArray, photo: IntArray, output: IntArray,
               changes: BodyRepair.Changes, report: RepairReview.Report, residual: Int): String {
        if (residual != 0) return "CONTACT"
        if (changes.cleaned!=0 || changes.removed!=0 || !raw.contentEquals(output)) return "MODIFIED"
        // A discarded edit has no pixels in the proposed layer. Retain its history,
        // then inspect only the real shoulders and exterior of the untouched component.
        val rolledBack=report.blocks.any { it.reverted>0 } && report.blocks.all { it.kept==0 } &&
            report.texture==0 && report.source==0
        if (!rolledBack && (report.profile!==p || report.unknown!=0 || changes.source!=0 ||
                changes.texture!=0 || changes.unknown!=0 || changes.donors.isNotEmpty())) return "MODIFIED"
        if (report.structuralFailures != 0) return "STRUCTURE"
        if (changes.regions.size !in 1..8 || report.blocks.size != changes.regions.size ||
            report.blocks.any { it.kept!=0 || it.reason !in setOf("PROTECTED","STRUCTURE","UNCERTAIN","PROTECT") &&
                    !(rolledBack && it.reason in setOf("SEAM","GLOBAL_CAP","INCOMPLETE")) }) return "EDIT_RISK"
        if (p.thickness < 20 || p.length < 96 || raw.size.toLong() > FishWorkGrid.PIXELS ||
            photo.size != raw.size) return "GRID"
        val first = p.high.indexOfFirst { it >= 0 }
        val last = p.high.indexOfLast { it >= 0 }
        if (first !in 0..2 || last < p.length-3) return "ENDS"
        // The bounding spans can overlap across a hole. Require an occupied central band
        // shared by adjacent sections, including the approach to the peduncle.
        val radius = max(1,p.thickness/16)
        var previous = -1
        for (x in p.length/6 until p.length-p.length/6) {
            val mid = (p.high[x]+p.low[x])/2
            if (mid-radius < p.low[x] || mid+radius > p.high[x] ||
                previous >= 0 && abs(mid-previous) > 2*radius) return "CORE@$x"
            for (y in mid-radius..mid+radius) if (raw[p.index(x,y)] >= 0) return "HOLE@$x"
            previous = mid
        }
        for (region in changes.regions) {
            if (region.crossing>=50 || region.action==BodyRepair.Action.OCCLUSION || !rolledBack && (region.donorShift!=0 ||
                region.action !in setOf(BodyRepair.Action.UNCERTAIN,BodyRepair.Action.PROTECT))) return "FOREIGN"
            val g = region.gap
            val failure = localRecess(p,raw,photo,g)
            if (failure != null) return "${g.side}/${g.left}/${g.right}:$failure"
        }
        return if (connected(raw,p.width,p.area)) "NONE" else "DISCONNECTED"
    }

    private fun connected(mask: IntArray, width: Int, area: Int): Boolean {
        val visited = BitSet(mask.size)
        val queue = IntArray(area)
        var end = 0
        fun add(i: Int) {
            if (mask[i] < 0 && !visited[i]) {
                visited.set(i)
                queue[end++] = i
            }
        }
        add(mask.indexOfFirst { it < 0 })
        var cursor = 0
        while (cursor < end) {
            val i = queue[cursor++]
            if (i % width > 0) add(i-1)
            if (i % width < width-1) add(i+1)
            if (i >= width) add(i-width)
            if (i+width < mask.size) add(i+width)
        }
        return end == area
    }

    /** Prove the negative space between two real shoulders opens into the local scene.
     * Look past the chord, not all the way to an unrelated edge of the working image. */
    private fun localRecess(p: BodyProfile, raw: IntArray, photo: IntArray, g: BodyProfile.Gap): String? {
        val s = g.side
        val band = max(3,p.thickness/24)
        if (g.depth > p.thickness/5 || g.right-g.left > p.thickness ||
            abs(p.edge(s,g.left)-p.edge(s,g.right)) > (g.right-g.left)/2) return "SHOULDERS"
        fun exterior(x: Int): Int? {
            val y = p.edge(s,x)+s*band
            if (y !in 0 until p.cross || raw[p.index(x,y)] < 0) return null
            return photo[p.index(x,y)]
        }
        val left = exterior(g.left) ?: return "LEFT"
        val right = exterior(g.right) ?: return "RIGHT"
        var tested = 0
        var contrast = 0
        var weakRun = 0
        for (x in g.left+1 until g.right) {
            val edge = p.edge(s,x)
            val depth = (p.target(g,x)-edge)*s
            if (depth <= 0) continue
            val reach = depth+band
            val inner = edge-s*band
            if (edge+s*reach !in 0 until p.cross || inner !in 0 until p.cross ||
                raw[p.index(x,inner)] >= 0 || depth*3 > p.high[x]-p.low[x]) return "DEPTH@$x"
            val near=photo[p.index(x,edge+s*reach)]
            val background=if (min(BodyRepair.distance(left,near),BodyRepair.distance(right,near))>100)
                photo[p.index(x,edge+s*(reach-1))] else near
            if (min(BodyRepair.distance(left,background),BodyRepair.distance(right,background)) > 100)
                return "EXTERIOR@$x"
            for (d in 1..reach) {
                val i = p.index(x,edge+s*d)
                if (raw[i]<0) return "CONTACT@$x/$d"
                val delta=BodyRepair.distance(background,photo[i])
                val skin=Contact.skin(photo[i])
                if (skin || d>1 && delta>100) {
                    // Ignore only isolated exterior noise. A stripe, a diagonal contact,
                    // or an uncertain point touching the contour is still a veto.
                    val y=edge+s*d
                    if (d==1 || y<=0 || y>=p.cross-1) return "CONTACT@$x/$d"
                    for (u in x-1..x+1) for (v in y-1..y+1) {
                        if (u==x && v==y) continue
                        val j=p.index(u,v)
                        if (raw[j]<0 || Contact.skin(photo[j]) ||
                            BodyRepair.distance(background,photo[j])>100) return "BAND@$x/$d/$delta"
                    }
                }
            }
            val inside = photo[p.index(x,inner)]
            val distinct = BodyRepair.distance(inside,photo[p.index(x,edge+s*2)]) >= 62
            if (distinct) contrast++
            weakRun = if (distinct) 0 else weakRun+1
            if (weakRun >= band) return "CONTINUATION@$x"
            tested++
        }
        return if (tested >= 3 && contrast*5 >= tested*4) null else "SUPPORT:$contrast/$tested"
    }
}
