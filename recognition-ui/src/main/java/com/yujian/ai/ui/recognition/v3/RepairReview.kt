package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Review is keyed by physical side and both supporting columns, never by list order. */
internal object RepairReview {
    data class Block(val id: String, val reason: String, val kept: Int, val reverted: Int)
    data class Report(val blocks: List<Block>, val texture: Int, val source: Int, val remaining: Int,
                      val m1: Int, val unknown: Int, val overlay: IntArray?, val profile: BodyProfile? = null,
                      val structuralFailures: Int = 0) {
        val safe get() = remaining == 0
    }

    fun check(p: BodyProfile, raw: IntArray, photo: IntArray, out: IntArray,
              changes: BodyRepair.Changes, debug: Boolean = false, review:Boolean=false): Report {
        require(out !== raw && out !== photo && out.size == p.width*p.height)
        val seen = if (changes.regions.isEmpty()) null else BooleanArray(out.size)
        val trace = if (debug) IntArray(out.size) else null
        val blocks = mutableListOf<Block>()
        var source = 0
        var texture = 0
        var unknown = 0
        var unresolved = 0
        for (r in changes.regions) {
            val g = r.gap
            val s = g.side
            val id = "$s/${g.left}/${g.right}"
            val inferred = r.action == BodyRepair.Action.OCCLUSION
            val attempted = inferred && r.donorShift != 0
            val real = r.action == BodyRepair.Action.SOURCE
            var reason = when {
                !g.safe -> "PROTECTED"
                inferred && !attempted -> "NO_DONOR"
                !inferred && !real -> r.action.name
                else -> "OK"
            }
            var retained = 0
            var seam = 0
            var joins = 0
            var steps = 0
            var spikes = 0
            var foreign = 0
            for (x in g.left+1 until g.right) {
                val start = p.edge(s,x)
                val d = (p.target(g,x)-start)*s
                if (d <= 0) continue
                if (p.protected(x) || d*2 > abs(p.edge(-s,x)-start)) reason = "STRUCTURE"
                for (j in 1..d) {
                    val i = p.index(x,start+s*j)
                    if (inferred && !seen!![i] && raw[i] >= 0) unknown++
                    if (seen!![i] || raw[i] < 0) reason = "OVERLAP"
                    seen[i] = true
                    trace?.set(i,0xffffff00.toInt())
                    if (!attempted && !real) continue
                    val c = out[i]
                    if (c ushr 24 != 255) { reason = "INCOMPLETE"; continue }
                    retained++
                    if (real && c != photo[i]) reason = "SOURCE_MISMATCH"
                    val delta = BodyRepair.distance(c,out[p.index(x,start+s*(j-1))])
                    if (j==1) { joins++; seam+=delta }
                    if (delta>170) spikes++
                    steps++
                    if (attempted && BodyRepair.distance(c,photo[i]) < 20) foreign++
                }
            }
            if (attempted && (joins==0 || seam>joins*93 || spikes*10>steps || foreign*2>steps)) reason="SEAM"
            if ((attempted || real) && retained == 0) reason="EMPTY"
            val reject = reason != "OK"
            if (reject) unresolved++
            for (x in g.left+1 until g.right) {
                val start = p.edge(s,x)
                val d = (p.target(g,x)-start)*s
                if (d<=0) continue
                for (j in 1..d) {
                    val i = p.index(x,start+s*j)
                    if (reject && (attempted || real)) out[i]=raw[i]
                    trace?.set(i,when {
                        reject && retained>0 -> 0xffff2020.toInt()
                        reject -> 0xffffff00.toInt()
                        real -> 0xff00ff60.toInt()
                        else -> 0xff238aff.toInt()
                    })
                }
                if (reject && attempted) {
                    for (j in 0..min(BodyRepair.MAX_FRINGE,abs(start-p.edge(-s,x)))) {
                        val i = p.index(x,start-s*j)
                        out[i]=raw[i]
                    }
                }
            }
            if (!reject) {
                if (inferred) texture+=retained else source+=retained
            }
            blocks += Block(id,reason,if (reject) 0 else retained,if (reject) retained else 0)
        }
        // Recheck the union, including replacement of contaminated pixels inside the old silhouette.
        val changed=changes.cleaned+changes.removed+changes.texture+changes.source>0
        // SOURCE, fringe cleanup and texture only write inside a candidate's arc.
        // EXTRA can occur outside all arcs. In that case inspect the entire image.
        val dirty = BooleanArray(p.length) { changes.removed > 0 }
        if (changed) for (block in changes.regions) {
            if (block.action==BodyRepair.Action.SOURCE || block.donorShift!=0)
                dirty.fill(true,block.gap.left,block.gap.right+1)
        }
        var m1=p.area
        var replaced=0
        if (changed) for (x in dirty.indices) {
            if (!dirty[x]) continue
            var i=if (p.vertical) x*p.width else x
            val stride=if (p.vertical) 1 else p.width
            for (y in 0 until p.cross) {
                if (raw[i]<0 && raw[i]!=out[i]) {
                    m1--
                    if (out[i]<0) replaced++
                }
                i+=stride
            }
        }
        m1+=source
        val strong=review && unresolved==0 && changes.support!=null &&
            changes.regions.filter { it.donorShift!=0 }.all { it.supported>=2 && it.gap.left>0 && it.gap.right<p.length-1 }
        val within=if (review) BodyRepair.displayBudget(m1,unknown+replaced,texture+replaced,strong)
            else BodyRepair.withinBudget(m1,unknown+replaced,texture+replaced)
        if (texture+replaced>0 && !within) {
            if (!review) {
                raw.copyInto(out)
                return Report(blocks.map { it.copy(reason="GLOBAL_CAP",reverted=it.kept+it.reverted,kept=0) },
                    0,0,1,p.area,unknown,null)
            }
            // Roll back the generated union, including its inward seam. Real source
            // corrections have their own verdict and must not be called donor pixels.
            for ((index,r) in changes.regions.withIndex()) {
                val block=blocks[index]
                if (r.donorShift==0 || block.kept==0) continue
                val g=r.gap
                val side=g.side
                for (x in g.left+1 until g.right) {
                    val edge=p.edge(side,x)
                    val depth=(p.target(g,x)-edge)*side
                    if (depth<=0) continue
                    val fringe=min(BodyRepair.MAX_FRINGE,abs(edge-p.edge(-side,x)))
                    for (j in -fringe..depth) {
                        val i=p.index(x,edge+side*j)
                        if (out[i]!=raw[i]) trace?.set(i,0xffff2020.toInt())
                        out[i]=raw[i]
                    }
                }
                blocks[index]=block.copy(reason="GLOBAL_CAP",reverted=block.kept,kept=0)
                unresolved++
            }
            texture=0
            replaced=0
            m1=p.area
            source=0
            for (i in out.indices) if (out[i]!=raw[i]) {
                if (raw[i]<0) {
                    m1--
                    if (out[i]<0) replaced++
                } else if (out[i]<0 && out[i]==photo[i]) source++
                else return Report(blocks,0,source,unresolved+1,m1,unknown,trace,structuralFailures=1)
            }
            m1+=source
            if (replaced>0 || source!=blocks.sumOf { it.kept }) unresolved++
        }
        val final = if(changed && !raw.contentEquals(out)) BodyProfile(p.width,p.height,out,p,dirty) else p
        val editFailures=unresolved
        // A localized fix cannot stand in for missing anatomy or disconnected trunk.
        for (x in p.length/6 until p.length-p.length/6) {
            if (final.high[x]-final.low[x]<max(2,p.thickness/8) ||
                x>0 && max(final.low[x],final.low[x-1])>min(final.high[x],final.high[x-1])) {
                unresolved++
                break
            }
        }
        if (trace!=null) for (x in 0 until p.length) for (s in listOf(-1,1)) {
            val y = p.edge(s,x)
            if (y in 0 until p.cross) trace[p.index(x,y)] = 0xff00ffff.toInt()
        }
        if (final!==p && final.gaps().isNotEmpty()) unresolved++
        return Report(blocks,texture,source,unresolved,m1,unknown+replaced,trace,final,unresolved-editFailures)
    }
}
