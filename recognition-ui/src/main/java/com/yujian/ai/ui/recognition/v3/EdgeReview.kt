package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Supplement to the unchanged canonical-mask and integrity gates. Uses only upright photo pixels. */
internal data class EdgeReview(val separated: Boolean, val evidence: String, val nativeSides:Int=0) {
    companion object {
        fun inspect(f: MaskForeground, mask: IntArray, sourceWidth: Int=f.gridWidth,
                    sourceHeight: Int=f.gridHeight,
                    pixel: ((Int,Int)->Int?)?=null): EdgeReview {
            val w=f.gridWidth
            val h=f.gridHeight
            val box=f.box
            val gaps=intArrayOf(box.x1,box.y1,w-box.x2,h-box.y2)
            val spans=intArrayOf(box.width,box.height)
            var ok=min(w,h)>=64 && max(w,h)<=6*min(w,h)
            val report=mutableListOf<String>()
            var exterior=0
            for (side in 0..3) {
                val dim=if (side%2==0) w else h
                val band=ceil(.012*dim).toInt()
                val gap=gaps[side]
                if (gap>band) continue
                val extent=spans[1-side%2]
                val curve=IntArray(5)
                var bandMass=0
                var strict=0
                var firstTouch=-1
                for (d in 0..minOf(max(gap+4,band-1),dim-1)) {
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
                        if (d==0) {
                            if (firstTouch<0) firstTouch=j
                            strict=max(strict,run)
                        }
                        if (d<band) bandMass++
                        if (d in gap..gap+4) curve[d-gap]++
                    }
                }
                // A contact needs a narrow tip and a supported taper towards the edge.
                val taper=curve.first()*4<extent && curve.last()>=max(3,curve.first()) &&
                    curve.all { it>0 } && curve.last()*2>=curve.max()
                val touch=100L*strict/extent.coerceAtLeast(1)
                val taperedTip=gap==0 && strict in 1..2 && touch<10 && curve.last()>=curve.first()*3
                // A coarse segmentation cell can reach the border before the native fin.
                // Reverse a raw cut only when there is a real strip of exterior on the
                // upright photo, continuous across the entire contact and both flanks.
                val pitch=if (side%2==0) sourceWidth.toFloat()/w else sourceHeight.toFloat()/h
                fun clearStrip():Boolean {
                    val sample=pixel ?: return false
                    if (pitch<3f || strict!=curve.first() || strict<4 ||
                        touch !in 22..34 || firstTouch<2 || curve.last()<strict*2 ||
                        (1..4).any { curve[it]<curve[it-1] }) return false
                    val length=if (side%2==0) sourceHeight else sourceWidth
                    val scale=length.toDouble()/(if (side%2==0) h else w)
                    val left=floor(firstTouch*scale).toInt()
                    val right=ceil((firstTouch+strict)*scale).toInt()
                    if (left<2 || right>=length-1) return false
                    fun read(j:Int,d:Int)=when(side) {
                        0 -> sample(d,j)
                        1 -> sample(j,d)
                        2 -> sample(sourceWidth-1-d,j)
                        else -> sample(j,sourceHeight-1-d)
                    }
                    val l=read(left-2,0) ?: return false
                    val r=read(right+1,0) ?: return false
                    if (BodyRepair.distance(l,r)>62) return false
                    for (j in left until right) {
                        val edge=read(j,0) ?: return false
                        val inner=read(j,pitch.toInt()) ?: return false
                        if (Contact.skin(edge) || BodyRepair.distance(edge,l)>62 ||
                            BodyRepair.distance(edge,r)>62 || BodyRepair.distance(edge,inner)<100) return false
                    }
                    return true
                }
                val nativeGap=gap==0 && f.edgeCut && clearStrip()
                if (nativeGap) exterior=exterior or (1 shl side)
                report+="side=$side gapCells=$gap pxPerCell=$pitch run=$strict/$extent nativeGap=$nativeGap"
                val clear=((gap>=1 && strict==0 || taperedTip) && taper || nativeGap) && bandMass*100L <= f.count*2L
                ok=ok && clear
                report += "${"LTRB"[side]} gap=$gap run=$strict band=$bandMass/${f.count} cross=${curve.joinToString()} clear=$clear"
            }
            return EdgeReview(ok && report.isNotEmpty(), "grid=${w}x$h margins=${gaps.joinToString()} cut=${f.edgeCut} "+report.joinToString(),exterior)
        }
    }
}
