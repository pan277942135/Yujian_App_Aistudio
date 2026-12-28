package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** H is an exclusion mask, never a new segmentation. Only a connected exterior
 * intrusion with a local discontinuity can authorize removal by BodyRepair. */
internal class Contact(val mask:BooleanArray, val promptHit:Boolean) {
    fun donor(i:Int, raw:IntArray) = i in mask.indices && !mask[i] && raw[i] ushr 24 >= 250
    companion object {
        fun skin(rgb:Int):Boolean {
            val r=rgb shr 16 and 255
            val g=rgb shr 8 and 255
            val b=rgb and 255
            return r>90 && r-b>31 && r-b>1.28f*(g-b) && g-b > -18
        }

        fun inspect(p:BodyProfile, photo:IntArray, prompts:List<Int>, exterior:(Int,Int)->Boolean):Contact {
            val connected=BooleanArray(photo.size)
            val queue=IntArray(photo.size)
            var n=0
            fun add(i:Int) {
                if (!connected[i] && skin(photo[i])) {
                    connected[i]=true
                    queue[n++]=i
                }
            }
            for (x in 0 until p.width) for (y in intArrayOf(0,p.height-1))
                if (exterior(x,y)) add(y*p.width+x)
            for (y in 0 until p.height) for (x in intArrayOf(0,p.width-1))
                if (exterior(x,y)) add(y*p.width+x)
            var head=0
            while (head<n) {
                val i=queue[head++]
                if (i%p.width>0) add(i-1)
                if (i%p.width<p.width-1) add(i+1)
                if (i>=p.width) add(i-p.width)
                if (i+p.width<photo.size) add(i+p.width)
            }
            return Contact(connected,prompts.any { it in connected.indices && connected[it] })
        }
    }
}

/** Independent 64-section check in the original M0 axis frame. */
internal object DorsalVote {
    data class Result(val side:Int, val turn:Float?, val trace:String, val eye:Offset?=null,
                      val nose:Offset?=null, val neck:Offset?=null, val back:Offset?=null)
    fun turn(head:Offset,side:Int):Float {
        val angle=atan2(head.y,head.x)
        val delta=(if(side<0) 0f else PI.toFloat())-angle
        return atan2(sin(delta),cos(delta))
    }
    fun check(p:BodyProfile, raw:IntArray, head:Offset):Result {
        val normal=Offset(-head.y,head.x)
        var lo=Float.POSITIVE_INFINITY
        var hi=-lo
        fun along(i:Int)=(i%p.width+.5f)*head.x+(i/p.width+.5f)*head.y
        for (i in raw.indices) if (raw[i]<0) {
            val u=along(i)
            lo=min(lo,u); hi=max(hi,u)
        }
        if (hi-lo<64) return Result(0,null,"SHORT")
        val a=FloatArray(64){Float.POSITIVE_INFINITY}
        val b=FloatArray(64){Float.NEGATIVE_INFINITY}
        fun bin(i:Int)=((along(i)-lo)*64/(hi-lo)).toInt().coerceIn(0,63)
        for (i in raw.indices) if (raw[i]<0) {
            val j=bin(i)
            val v=(i%p.width+.5f)*normal.x+(i/p.width+.5f)*normal.y
            a[j]=min(a[j],v); b[j]=max(b[j],v)
        }
        if (a.any { !it.isFinite() }) return Result(0,null,"BROKEN")
        fun span(j:Int)=b[j]-a[j]+1
        fun point(j:Int,v:Float)=head*(lo+(j+.5f)*(hi-lo)/64)+normal*v
        fun mid(j:Int)=(a[j]+b[j])/2
        fun lum(q:Offset):Int? {
            val x=floor(q.x).toInt(); val y=floor(q.y).toInt()
            if(x !in 0 until p.width || y !in 0 until p.height) return null
            val c=raw[y*p.width+x]
            if(c ushr 24 < 250) return null
            return ((c shr 16 and 255)+2*(c shr 8 and 255)+(c and 255))/4
        }
        fun score(reverse:Boolean):Float {
            fun w(i:Int)=span(if(reverse) 63-i else i)
            val waist=(7..14).minOf { w(it) }
            val fan=(2..6).maxOf { w(it) }
            val face=(51..57).map { w(it) }.sorted()[3]
            return if (fan<=waist*1.15f) 0f else
                ((fan/waist-1f)*1.5f).coerceIn(0f,1f)*.6f+((face/waist-1f)*.8f).coerceIn(0f,1f)*.4f
        }
        val diffs=mutableListOf<Int>()
        for (j in 14..45) {
            if (span(j) !in p.thickness*.69f..p.thickness*1.35f) continue
            fun band(side:Int)= (3..12).mapNotNull {
                lum(point(j,mid(j)+side*span(j)*(.5f-it*.024f)))
            }.sorted().let { if(it.size<5) null else it[it.size/2] }
            val left=band(-1) ?: continue
            diffs.add(left-(band(1) ?: continue))
        }
        if (diffs.size<8) return Result(0,null,"INSUFFICIENT_DORSAL")
        val gradient=diffs.sorted()[diffs.size/2]
        var best=0
        var eye:Offset?=null
        var offset=0f
        for (j in 50..60) for (k in -8..8) {
            val q=point(j,mid(j)+span(j)*k/24)
            val pupil=lum(q) ?: continue
            val radius=max(2f,p.thickness*.06f)
            val surround=listOf(head,normal,-head,-normal).mapNotNull { lum(q+it*radius) }
            val contrast=if(surround.size==4) surround.min()-pupil else 0
            if(contrast>best) { best=contrast; eye=q; offset=k/24f }
        }
        val eyeScore=((best-20)/62f).coerceIn(0f,1f)
        val side=.62f*(gradient/45f).coerceIn(-1f,1f)+.38f*(offset*eyeScore/.13f).coerceIn(-1f,1f)
        val dorsal=if(side>0) 1 else -1
        val good=score(false); val opposite=score(true)
        val ok=good>.5f && good-opposite>.13f && eyeScore>.13f && abs(side)>.17f &&
            !(gradient*offset<0 && abs(gradient)>18 && abs(offset)>.1f)
        val neck=(7..14).minBy { span(it) }
        return Result(dorsal,if(ok) turn(head,dorsal) else null,
            "head=$head scores=$good/$opposite gradient=$gradient eye=$offset side=$side",
            eye,point(62,mid(62)),point(neck,mid(neck)),point(32,mid(32)+dorsal*span(32)*.45f))
    }
}
