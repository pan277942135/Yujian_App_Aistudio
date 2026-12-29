package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*
import androidx.compose.ui.geometry.isSpecified

/** M0 only. The capture mode never grants permission to publish a back face. */
internal enum class LightSource { TAIL, BBOX, NONE }
internal enum class CaptureMotion { SWIM, DRIFT, STILL, PHOTO }

internal class FlowR2MainLight(
    internal val outline: FloatArray, val tip: Offset?, val heading: Offset?
) {
    private var lostAt = Float.NaN
    private var lastTail: Offset? = null
    private var missingSince = Float.NaN
    private var locked: Offset? = null
    var locks=0
        private set
    var source = when {
        outline.size < 6 -> LightSource.NONE
        tip != null -> LightSource.TAIL
        else -> LightSource.BBOX
    }
        private set

    fun motion(detached:Boolean, route:String?) = when {
        !detached || source==LightSource.NONE -> CaptureMotion.PHOTO
        route==null -> CaptureMotion.STILL
        route=="DRIFT" -> CaptureMotion.DRIFT
        else -> CaptureMotion.SWIM
    }

    /** Project *each* edge sample first. Never substitute the texture or detector rectangle. */
    fun center(project:(Offset)->Offset): Offset? {
        if(outline.size<6 || outline.size%2!=0) return null
        var l=Float.POSITIVE_INFINITY
        var t=l
        var r=-l
        var b=-l
        var valid=0
        for (i in outline.indices step 2) {
            val p=project(Offset(outline[i],outline[i+1]))
            if (!p.isSpecified || !p.x.isFinite() || !p.y.isFinite()) return null
            l=min(l,p.x); t=min(t,p.y); r=max(r,p.x); b=max(b,p.y)
            valid++
        }
        return if(valid>=3 && r>l && b>t) Offset((l+r)*.5f,(t+b)*.5f) else null
    }

    fun lockedPoint()=locked

    fun resolve(s:Float, lock:Float, width:Float, height:Float, visibleTip:Offset?,
                project:(Offset)->Offset): Offset? {
        locked?.let { return it }
        fun visible(p:Offset) = p.x in 0f..width && p.y in 0f..height
        val tail=visibleTip?.takeIf { source==LightSource.TAIL && visible(it) }
        val point=if (tail!=null) {
            missingSince=Float.NaN
            lastTail=tail
            tail
        } else {
            if (source==LightSource.TAIL && lastTail!=null && s<lock-48f) {
                if(missingSince.isNaN()) missingSince=s
                if(s-missingSince<32f) return lastTail
            }
            val box=center(project)?.takeIf(::visible) ?: return null
            if (source==LightSource.TAIL) lostAt=s
            source=LightSource.BBOX
            val old=lastTail
            if (old==null || s>=lock) box
            else old+(box-old)*TailWater.ease(lostAt,min(lock,lostAt+160f),s)
        }
        if(s>=lock) { locked=point; locks++ }
        return point
    }

    companion object {
        fun edgeClock(s:Float,phase:Long=0) = phase+(2060+max(0f,s+1400)*.52f).roundToLong()
        fun edgeAlpha(s:Float) = 1f-TailWater.ease(4975f,5450f,s)

        /** A visible paired fan and narrower peduncle are local evidence even without dorsal votes. */
        fun from(pixels:IntArray,w:Int,h:Int):FlowR2MainLight {
            require(w>0 && h>0 && w.toLong()*h<=FishWorkGrid.PIXELS && pixels.size==w*h)
            val p=BodyProfile(w,h,pixels)
            val n=p.length
            fun mass(i:Int)=max(0,p.high[i]-p.low[i]+1)
            fun endpoint(reverse:Boolean):Offset? {
                if(n<32 || p.thickness<6) return null
                fun at(i:Int)=if(reverse) n-1-i else i
                val edge=(0..n/10).firstOrNull { mass(at(it))>=2 } ?: return null
                val widest=(edge..n/6).maxBy { mass(at(it)) }
                val fan=mass(at(widest))
                // The narrower section must be proximal to the fan, never part of the
                // taper *toward* the endpoint (which also occurs at the nose).
                val neck=(max(n/8,widest+max(2,n/40))..n/3).minOf { mass(at(it)) }
                val trunk=(n/3..2*n/3).maxOf { mass(at(it)) }
                if(neck<3 || fan<neck*1.14f || trunk<neck*1.32f) return null
                for (i in edge..n/3) if(mass(at(i))<2) return null
                for(i in edge..min(edge+max(2,n/50),n/8)) {
                    val a=at(i)
                    for(j in p.low[a]..p.high[a]) {
                        val k=p.index(a,j)
                        if(pixels[k] ushr 24<200) continue
                        // Reject disconnected, single-pixel spurs.
                        if ((max(0,j-2)..min(p.cross-1,j+2)).count {
                                pixels[p.index(at(i+1),it)] ushr 24>=200 }<2) continue
                        return Offset((k%w+.5f)/w,(k/w+.5f)/h)
                    }
                }
                return null
            }
            val start=endpoint(false)
            val end=endpoint(true)
            val axis=SwimEvidence.inspect(p,pixels).axis
            val direction=axis?.let { if(p.vertical) it.y else it.x }
            val tail=when {
                direction!=null && direction>.6f -> start
                direction!=null && direction<-.6f -> end
                start!=null && end==null -> start
                end!=null && start==null -> end
                else -> null
            }
            fun boundary(i:Int)=pixels[i]<0 && (i%w==0 || i%w==w-1 || i<w || i>=pixels.size-w ||
                pixels[i-1]>=0 || pixels[i+1]>=0 || pixels[i-w]>=0 || pixels[i+w]>=0)
            val points=FloatArray(2*pixels.indices.count(::boundary))
            var j=0
            for(i in pixels.indices) if(boundary(i)) {
                points[j++]=(i%w+.5f)/w
                points[j++]=(i/w+.5f)/h
            }
            return FlowR2MainLight(points,tail,axis)
        }
    }
}

/** One optical flight per attempt. A viewport change reprojects the original curve. */
internal class FlowR2MainFlight {
    data class Beam(val origin:Offset,val goal:Offset,val bend:Float)
    private var normalized:Beam?=null
    var launches=0
        private set
    fun sample(t:Float,w:Float,h:Float,make:()->Beam?):Beam? {
        if(w<=0 || h<=0) return null
        normalized?.let { b ->
            fun map(p:Offset)=Offset(p.x*w,p.y*h)
            return Beam(map(b.origin),map(b.goal),b.bend*w)
        }
        val ray=make() ?: return null
        if(t>=3448f) {
            fun uv(p:Offset)=Offset(p.x/w,p.y/h)
            normalized=Beam(uv(ray.origin),uv(ray.goal),ray.bend/w)
            launches++
        }
        return ray
    }
}
