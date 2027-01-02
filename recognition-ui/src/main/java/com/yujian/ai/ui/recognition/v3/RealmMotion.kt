package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

/** Motion in the original 393-unit viewport. t is monotonic, in seconds. */
data class HomePose(
    val x:Float, val y:Float, val w:Float, val angle:Float, val yaw:Float, val phase:Float,
    val t:Float, val bend:Float, val amp:Float, val bank:Float, val arch:Float, val wet:Float,
    val kick:Float=0f, val twist:Float=0f, val bite:Float=0f,
    val breath:Float=0f, val finBeat:Float=0f, val flight:Float=0f
)

object RealmMotion {
    fun sm(a:Float,b:Float,t:Float):Float {
        val u=((t-a)/(b-a)).coerceIn(0f,1f)
        return u*u*(3-2*u)
    }
    fun mix(a:Float,b:Float,p:Float)=a+(b-a)*p
    private fun ridge(t:Float,u:Float,d:Float)=exp(-((t-u)/d).let{it*it})
    fun surface(h:Float,t:Float,x:Float)=round(h*.352f)+1.9f*sin(1.03f*t)+
        2.3f*sin(2.3f*t+x*.024f)+1.7f*sin(t*1.6f-x*.067f)+.68f*cos(4*t+x*.091f)
    fun patrol(h:Float,t:Float):HomePose {
        val a=t*.365f+.05f*sin(.81f*t)-.14f
        val k=sin(a)
        val c=cos(a)
        val f=sm(-.96f,1f,c)
        val turn=ridge(c,0f,.225f)
        return HomePose(196.5f-59*k+5*sin(t*1.17f),
            h*(.513f+.027f*sin(a*2-.12f)+.006f*sin(t*1.49f)),
            (231+118*f-30*k*k)*min(1f,h/782),
            4.6f*cos(2*a)*sign(c)*min(1f,abs(c)*4)+1.9f*sin(.92f*t),
            atan2(.205f*k,c)+.08f*sin(t*1.55f),6.55f*t+.72f*sin(1.5f*t),t,
            turn*.78f+.13f*sin(a),.7f+.13f*sin(t*1.67f)+.26f*turn,
            .1f*sin(t*1.12f)-.18f*turn,.07f*sin(t*.75f),.88f-.35f*f)
    }

    // Triplets of seconds, position, derivative. End derivatives default to zero.
    private fun track(t:Float,p:FloatArray):Float {
        if(t<=p[0]) return p[1]
        for(i in 3 until p.size step 3) if(t<=p[i]){
            val dt=p[i]-p[i-3]
            val v=(t-p[i-3])/dt
            return mix(p[i-2],p[i+1],v*v*(3-2*v))+dt*v*(1-v)*((1-v)*p[i-1]-v*p[i+2])
        }
        return p[p.size-2]
    }
    private val xs=floatArrayOf(
        0.6f, 199f, 0f,
        1.24f, 238f, 31f,
        1.55f, 252f, 0f,
        1.97f, 235f, -72f,
        2.46f, 196f, -83f,
        2.99f, 151f, -89f,
        3.42f, 117f, -7f,
        3.9f, 151f, 110f,
        4.35f, 202f, 74f,
        4.8f, 205f, -23f)
    private val depth=floatArrayOf(
        0.5f, 0.106f, 0f,
        1.23f, 0.123f, 0.08f,
        1.52f, 0.153f, 0f,
        1.99f, -0.023f, -0.63f,
        2.44f, -0.176f, 0.01f,
        2.92f, -0.014f, 0.665f,
        3.17f, 0.122f, 0.36f,
        3.63f, 0.228f, 0f,
        4.5f, 0.165f, 0f)
    private val angle=floatArrayOf(
        0.61f, 0f, 0f,
        1.21f, -7f, -14f,
        1.39f, -12f, 0f,
        1.69f, 44f, 158f,
        1.9f, 62f, 0f,
        2.19f, 38f, -141f,
        2.47f, -5f, -157f,
        2.84f, -60f, -76f,
        3.08f, -66f, 0f,
        3.44f, -28f, 113f,
        3.88f, 2f, 28f,
        4.5f, 6f, 0f)
    private val width=floatArrayOf(
        0.5f, 302f, 0f,
        1.37f, 276f, -44f,
        1.99f, 208f, -44f,
        2.42f, 199f, 0f,
        2.93f, 214f, 49f,
        3.53f, 237f, 30f,
        4.5f, 350f, 0f)
    private val yaw=floatArrayOf(
        0.55f, 0f, 0f,
        1.41f, 0.25f, 0f,
        2.18f, -0.04f, 0f,
        2.73f, -0.12f, 0f,
        3.58f, -1.13f, 0f,
        4.4f, -0.12f, 0f)
    private val arch=floatArrayOf(
        0.7f, 0f, 0f,
        1.41f, -0.59f, 0f,
        1.68f, 0.35f, 0f,
        1.99f, 0.12f, 0f,
        2.34f, 1.12f, 0f,
        2.63f, 0.61f, 0f,
        2.99f, -0.35f, 0f,
        3.38f, -0.1f, 0f,
        3.86f, 0.31f, 0f,
        4.5f, 0f, 0f)
    // Reflect the trajectory, not the bitmap or the measured input. Select the
    // same lane for the four contacts, the leap and its continuing patrol.
    fun lane(p: HomePose, rightward: Boolean): HomePose =
        if (!rightward) p else p.copy(
            x = 393f - p.x, angle = -p.angle, yaw = PI.toFloat() - p.yaw,
            bend = -p.bend, bank = -p.bank,
        )

    fun leap(h:Float,t:Float):HomePose {
        val a=patrol(h,t-4.8f)
        if(t>=4.8f) return a
        val power=ridge(t,1.69f,.22f)
        val fly=ridge(t,2.43f,.38f)
        val thrust=ridge(t,3.25f,.25f)
        val phase=6.55f*(t-4.8f)+2.3f*sm(1.39f,1.91f,t)-1.73f*sm(1.93f,2.8f,t)+1.43f*sm(2.99f,3.5f,t)
        val e=sm(3.65f,4.8f,t)
        fun join(v:Float,to:Float=0f)=mix(v,to,e)
        return HomePose(join(track(t,xs),a.x),join(round(.352f*h)+h*track(t,depth),a.y),
            join(track(t,width)*min(1f,h/815),a.w), join(track(t,angle),a.angle),
            join(track(t,yaw),a.yaw),join(phase,a.phase),t-4.8f,
            join(.26f*sin(6*t)+.45f*power-.62f*thrust,a.bend),
            join(.35f+.76f*power-.15f*fly+.62f*thrust+.37f*sm(3.44f,3.97f,t),a.amp),
            join(.12f*sin(5*t-1)+.14f*fly-.3f*thrust,a.bank),
            join(track(t,arch),a.arch),join(.59f-.52f*sm(1.75f,2.08f,t)+.72f*sm(2.78f,3.13f,t),a.wet),
            join(.64f*ridge(t,1.6f,.14f)-.39f*ridge(t,2.04f,.16f)+.53f*ridge(t,2.25f,.17f)-.61f*ridge(t,2.77f,.18f)+.6f*thrust),
            join(.43f*sin(phase-2.15f)*(.4f+fly+power+thrust)),join(power*.15f+.16f*fly))
    }
    fun ownsBackImage(t:Float)=t>=.36f
    fun photoFocus(t:Float)=1-((t-.36f)/.93f).coerceIn(0f,1f)

    fun crossing(slot:Int,delta:(Float)->Float):Float? {
        var l=when(slot){0->1.48f;1->1.8f;2->2.45f;else->2.61f}
        var r=when(slot){0->2.35f;1->2.45f;2->3.16f;else->3.55f}
        val sign=if(slot<2) -1 else 1
        if(delta(l)*sign>0 || delta(r)*sign<0) return null
        repeat(9){
            val m=(l+r)*.5f
            if(delta(m)*sign<0) l=m else r=m
        }
        return (l+r)*.5f
    }
}
