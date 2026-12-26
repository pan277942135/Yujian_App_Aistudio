package com.yujian.ai.ui.home.aquaglass

import kotlin.math.*

/** Deterministic, stateless. Seconds come from the existing paused home clock.
 *  Reference x/r use min scale. Reference y uses live height. No per-particle state. */
internal object HomeR3Motion {
    private data class Lane(val right:Boolean, val edge:Float, val headY:Float, val speed:Float,
                            val top:Float,val bottom:Float, val radius:Float, val count:Int,
                            val drift:Float,val phase:Float,val wiggle:Float)
    private val lanes=arrayOf(
        Lane(false,69f,1385f,55f,1190f,1864f,25f,5,14f,.21f,8.2f),
        Lane(true,99f,1587f,48f,1215f,1864f,22f,5,13f,2.43f,7.1f),
        Lane(false,24f,282f,35f,75f,612f,9f,3,5f,1.91f,6.2f),
        Lane(true,24f,414f,39f,100f,606f,11f,3,5f,4.1f,7.9f)
    )
    private val delay=floatArrayOf(0f,48f,75f,118f,142f)
    private val spread=floatArrayOf(0f,12f,3f,19f,10f)
    private val ratio=floatArrayOf(1f,.51f,.22f,.31f,.16f)
    private fun smooth(x:Float):Float {val t=x.coerceIn(0f,1f); return t*t*(3f-2f*t)}
    /** The sink is reused, not recreated on every frame. depth 0 near, 1 mid, 2 far. */
    fun interface Sink { fun draw(lane:Int, index:Int, x:Float, y:Float, r:Float, opacity:Float, depth:Int) }
    fun bubbles(seconds:Double,widthPx:Float,heightPx:Float,sink:Sink){
        if(!seconds.isFinite() || !widthPx.isFinite() || !heightPx.isFinite() ||
            widthPx<80f || heightPx<120f) return
        val s=min(widthPx/844f,heightPx/1864f)
        val sy=heightPx/1864f
        val time=max(0.0,seconds)
        for (id in lanes.indices) {
            val a=lanes[id]
            val gap=if(id<2) 1f else .64f
            val count=if (widthPx>heightPx || s<.35f) min(a.count,3) else a.count
            val top=a.top*sy
            val low=a.bottom*sy
            val span=(low-top)+delay[count-1]*s*gap+2f*a.radius*s
            val v=a.speed*s
            val start=(low+a.radius*s-a.headY*sy)
            val clock=((start+time*v)%span).toFloat()
            val t=(time % a.wiggle)*2.0*PI/a.wiggle
            for(j in 0 until count) {
                val k=delay[j]*gap
                val r=a.radius*s*ratio[j]
                if(r<.92f) continue
                val y=low+a.radius*s-clock+k*s
                // Full radius and a separate soft margin. The centre never jumps while visible.
                val feather=max(1f,max(1.5f*r,24f*s))
                val fade=smooth((y-top-r-1f)/feather)*smooth((low-r-y-1f)/feather)
                if (fade<=0f) continue
                val phase=t+a.phase-j*.43
                val wobble=(sin(phase)-sin(a.phase-j*.43))*.73+.17*sin(2.0*t-j*.35)
                val off=(a.edge+spread[j]*gap+a.drift*wobble.toFloat())*s
                val l=if(a.right) widthPx-off else off
                val x=l.coerceIn(r+1.5f,widthPx-r-1.5f)
                val depth=when { a.radius*ratio[j]>=19f -> 0; a.radius*ratio[j]>=9f -> 1; else -> 2 }
                val gain=when(depth){0->.97f;1->.86f;else->.70f}
                sink.draw(id,j,x,y,r,fade*gain,depth)
            }
        }
    }
    data class Light(val x:Float,val y:Float,val power:Float,val lean:Float,
                     val contactDx:Float,val contactDy:Float,val contactBlur:Float,
                     val ambientDx:Float,val ambientDy:Float,val ambientBlur:Float)
    /** Angle is current rendered card rotation, negative for the R3 left tilt.
     * Shadow offsets are local card px, s is cardWidthPx / 642. */
    fun glass(angleDeg:Float,s:Float=1f,reduceMotion:Boolean=false):Light {
        val k=if(reduceMotion || !angleDeg.isFinite())0f else (angleDeg/4.35f).coerceIn(-1f,1f)
        val u=if(s.isFinite())s.coerceIn(.02f,12f) else 1f
        val neg=max(-k,0f)
        val pos=max(k,0f)
        return Light(.891f-.173f*neg+.073f*pos,.061f-.049f*neg+.121f*pos,
            .86f+.11f*abs(k),k,
            (-7f+4f*k)*u,(9f+2f*abs(k))*u,(12f+2f*abs(k))*u,
            (-10f+6f*k)*u,(22f+3f*abs(k))*u,(34f+4f*abs(k))*u)
    }
}
