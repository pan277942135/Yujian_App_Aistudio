package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

/** Motion-only evidence on the isolated M0. Projected gaps in the old
 * silhouette estimate can span a fin and the body. Check actual adjacent
 * occupied pixels instead. This cannot authorize an edit or an archive. */
internal object MotionHeading {
    data class Travel(val head:Offset, val turn:Float?, val source:String)

    /** Only the planner can consume this. Never promote a retry into rawDirection.
     * Mirroring can put a closed iris between samples. Recheck the same two ends
     * at unit stride, then measure oblique bodies in a tight axial frame. */
    fun travel(p:BodyProfile, raw:IntArray, axis:Offset, prior:SwimEvidence.Decision):Travel? {
        if (prior.axis!=null || prior.conflict || prior.reason=="POSE_CURVED" ||
            !axis.x.isFinite() || !axis.y.isFinite() || abs(axis.getDistance()-1f)>.001f) return null
        fun result(head:Offset, source:String):Travel {
            val dorsal=DorsalVote.check(p,raw,head)
            return Travel(head,dorsal.turn.takeUnless { dorsal.conflict },source)
        }
        val left=FinEvidence.iris(p,raw,raw,false,true)
        val right=FinEvidence.iris(p,raw,raw,true,true)
        if (left>=0 && right>=0) return null
        if (left>=0 || right>=0)
            review(p,raw,axis,prior,true).axis?.let { return result(it,"DENSE_IRIS") }
        if (min(abs(axis.x),abs(axis.y))<.08f) return null
        val normal=Offset(-axis.y,axis.x)
        var l=Float.POSITIVE_INFINITY
        var r=-l
        var top=l
        var bottom=r
        for (i in raw.indices) if (raw[i]<0) {
            val x=i%p.width+.5f
            val y=i/p.width+.5f
            val u=x*axis.x+y*axis.y
            val v=x*normal.x+y*normal.y
            l=min(l,u)
            r=max(r,u)
            top=min(top,v)
            bottom=max(bottom,v)
        }
        val w=ceil(r-l).toInt()+1
        val h=ceil(bottom-top).toInt()+1
        if (w<96 || h<32 || w<=h || w.toLong()*h>FishWorkGrid.PIXELS) return null
        // Read-only evidence grid. No interpolated colours, filling or edits to M0.
        val aligned=IntArray(w*h) { i ->
            val u=l+i%w
            val v=top+i/w
            val x=floor(u*axis.x+v*normal.x).toInt()
            val y=floor(u*axis.y+v*normal.y).toInt()
            if (x in 0 until p.width && y in 0 until p.height) raw[y*p.width+x] else 0
        }
        val body=BodyProfile(w,h,aligned,robust=true)
        val head=review(body,aligned,Offset(1f,0f),prior,true).axis ?: return null
        return result(axis*head.x,"AXIAL_IRIS")
    }

    fun review(p:BodyProfile, raw:IntArray, axis:Offset, prior:SwimEvidence.Decision, dense:Boolean=false):SwimEvidence.Decision {
        if (prior.axis!=null || prior.conflict || prior.reason=="POSE_CURVED") return prior
        val along=if (p.vertical) axis.y else axis.x
        if (!along.isFinite() || abs(along)<.8f || p.thickness<32 ||
            p.width.toLong()*p.height!=raw.size.toLong()) return prior

        // A one-sided closed iris is mandatory. Shape alone never selects an end.
        val a=FinEvidence.iris(p,raw,raw,false,dense)
        val b=FinEvidence.iris(p,raw,raw,true,dense)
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
