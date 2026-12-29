package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Supplement to the unchanged canonical-mask and integrity gates. Uses only upright photo pixels. */
internal data class EdgeReview(val separated: Boolean, val evidence: String) {
    companion object {
        fun inspect(f: MaskForeground, mask: IntArray): EdgeReview {
            val w=f.gridWidth
            val h=f.gridHeight
            val box=f.box
            val gaps=intArrayOf(box.x1,box.y1,w-box.x2,h-box.y2)
            val spans=intArrayOf(box.width,box.height)
            var ok=!f.edgeCut && min(w,h)>=64 && max(w,h)<=6*min(w,h)
            val report=mutableListOf<String>()
            for (side in 0..3) {
                val dim=if (side%2==0) w else h
                val band=ceil(.012*dim).toInt()
                val gap=gaps[side]
                if (gap>band) continue
                val extent=spans[1-side%2]
                val curve=IntArray(5)
                var bandMass=0
                var strict=0
                for (d in 0..minOf(gap+4,dim-1)) {
                    var run=0
                    for (j in 0 until (if (side%2==0) h else w)) {
                        val i=when(side) {
                            0 -> j*w+d
                            1 -> d*w+j
                            2 -> j*w+w-1-d
                            else -> (h-1-d)*w+j
                        }
                        if (mask[i]==0) { run=0; continue }
                        run++
                        if (d==0) strict=max(strict,run)
                        if (d<band) bandMass++
                        if (d>=gap) curve[d-gap]++
                    }
                }
                // A contact needs a narrow tip and a supported taper towards the edge.
                val taper=curve.first()*4<extent && curve.last()>=max(3,curve.first()) &&
                    curve.all { it>0 } && curve.last()*2>=curve.max()
                val touch=100L*strict/extent.coerceAtLeast(1)
                val taperedTip=gap==0 && strict in 1..2 && touch<10 && curve.last()>=curve.first()*3
                report+="side=$side gap=$gap run=$strict/$extent"
                val clear=(gap>=1 && strict==0 || taperedTip) && taper && bandMass*100L <= f.count*2L
                ok=ok && clear
                report += "${"LTRB"[side]} gap=$gap run=$strict band=$bandMass/${f.count} cross=${curve.joinToString()} clear=$clear"
            }
            return EdgeReview(ok && report.isNotEmpty(), "grid=${w}x$h margins=${gaps.joinToString()} cut=${f.edgeCut} "+report.joinToString())
        }
    }
}
