package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.max

/** Motion-only evidence on the isolated M0. Projected gaps in the old
 * silhouette estimate can span a fin and the body. Check actual adjacent
 * occupied pixels instead. This cannot authorize an edit or an archive. */
internal object MotionHeading {
    fun review(p:BodyProfile, raw:IntArray, axis:Offset, prior:SwimEvidence.Decision):SwimEvidence.Decision {
        if (prior.axis!=null || prior.conflict || prior.reason=="POSE_CURVED") return prior
        val along=if (p.vertical) axis.y else axis.x
        if (!along.isFinite() || abs(along)<.8f || p.thickness<32 ||
            p.width.toLong()*p.height!=raw.size.toLong()) return prior

        // A one-sided closed iris is mandatory. Shape alone never selects an end.
        val a=FinEvidence.iris(p,raw,raw,false)
        val b=FinEvidence.iris(p,raw,raw,true)
        if ((a<0)==(b<0)) return prior
        val reverse=b>=0
        val first=p.high.indexOfFirst { it>=0 }
        val last=p.high.indexOfLast { it>=0 }
        val n=last-first+1
        if (n<96) return prior
        fun at(d:Int)=if(reverse) last-d else first+d
        val widths=IntArray(n)
        val overlap=IntArray(n)
        for(d in 0 until n) {
            val x=at(d)
            for(v in p.low[x]..p.high[x]) if(raw[p.index(x,v)]<0) {
                widths[d]++
                if(d>0 && raw[p.index(at(d-1),v)]<0) overlap[d]++
            }
        }
        fun median(start:Int,end:Int):Int {
            val values=widths.copyOfRange(n*start/100,n*end/100)
            values.sort()
            return values[values.size/2]
        }
        val skull=median(8,19)
        val trunk=median(30,62)
        val station=(70..88).minBy { median(it-3,it+3) }
        val waist=median(station-3,station+3)
        val distal=median(89,96)
        // Require a sustained narrower posterior and either an actual fan
        // or a still tapering posterior. A one-pixel bridge is not a body.
        if (waist<max(3,trunk/8) || waist*2>trunk || skull*5<waist*6 ||
            skull*2<trunk || distal<=0) return prior
        val fan=distal*10>=waist*11
        val taper=waist*3<trunk && distal<waist && median(92,97)<median(82,87)
        if (!fan && !taper) return prior
        val eye=max(a,b)
        val eyeX=if(p.vertical) eye/p.width else eye%p.width
        val start=if(reverse) last-eyeX else eyeX-first
        if(start !in 1..n/5) return prior
        for(d in start+1..n*station/100) if(overlap[d]<max(3,trunk/8)) return prior
        val heading=if((along>0f)==reverse) axis else -axis
        return SwimEvidence.Decision(heading,"VISIBLE_IRIS_AND_POSTERIOR",
            "prior=${prior.reason} skull=$skull trunk=$trunk waist=$waist station=$station distal=$distal fan=$fan")
    }
}
