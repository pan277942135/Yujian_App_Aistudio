package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

enum class SwimPage(val period:Double) { REVEAL(7.25), RESULT(18.0), DETAIL(30.0) }

/** Canonical 393-wide space. No Android layout, lens or sign conversion in this sampler. */
internal object SwimRouteR2 {
    data class Origin(val x:Double,val y:Double,val length:Double,val angle:Double)
    data class Touch(val at:Double,val x:Double,val y:Double,val lead:Double,val release:Double?=null) {
        fun cancel(now:Double)=if(release==null) copy(release=now) else this
    }
    data class Pose(val x:Double,val y:Double,val near:Double,val length:Double,val yaw:Double,
                    val pitch:Double,val speed:Double,val wave:Double,val swing:Double,val reach:Double)
    private data class Position(val x:Double,val y:Double,val z:Double,val l:Double,
                                val baseX:Double=x,val baseZ:Double=z,val reach:Double=0.0)
    private fun mix(a:Double,b:Double,t:Double)=a+(b-a)*t
    private fun ease(a:Double,b:Double,t:Double):Double {
        val u=((t-a)/(b-a)).coerceIn(0.0,1.0)
        return u*u*(3-2*u)
    }
    private fun pulse(t:Double)=exp(-t*t)
    private fun mod(t:Double,end:Double)=t-floor(t/end)*end
    private class Curve(val loop:Boolean,val q:DoubleArray) {
        private val last=q.size-4
        private val end=q[last]
        private val tangent=DoubleArray(q.size)
        init {
            for(i in 0..last step 4) {
                val a=if(i==0) last-4 else i-4
                val b=if(i==last) 4 else i+4
                if(!loop && (i==0 || i==last)) continue
                for(j in 1..3) {
                    val l=(q[i+j]-q[a+j])/((if(i==0) end else q[i])-q[a])
                    val r=(q[b+j]-q[i+j])/(q[b]-(if(i==last) 0.0 else q[i]))
                    if(l*r>0) tangent[i+j]=2*l*r/(l+r)
                }
            }
        }
        fun value(t:Double,j:Int):Double {
            val s=if(loop) mod(t,end) else t.coerceIn(0.0,end)
            var i=0
            while(i<last-4 && q[i+4]<s) i+=4
            val h=q[i+4]-q[i]
            val u=(s-q[i])/h
            val k=i+j
            val slope=(q[k+4]-q[k])/h
            val m=tangent[k]
            val n=tangent[k+4]
            return q[k]+h*u*(m+u*(3*slope-2*m-n+u*(m+n-2*slope)))
        }
    }
    private val reveal = Curve(false, doubleArrayOf(
        0.0, 195.0, 379.0, 0.98,
        0.68, 195.0, 379.0, 0.98,
        1.55, 220.0, 351.0, 0.79,
        2.06, 236.0, 334.0, 0.64,
        2.72, 222.0, 319.0, 0.57,
        3.63, 188.0, 304.0, 0.72,
        4.25, 166.0, 300.0, 0.9,
        5.22, 138.0, 306.0, 0.97,
        6.14, 106.0, 324.0, 0.84,
        6.48, 100.0, 327.0, 0.77,
        7.25, 98.0, 329.0, 0.68
    ))
    private val revealBeats = doubleArrayOf(1.44, 2.52, 3.09, 4.74)
    private val result = Curve(true, doubleArrayOf(
        0.0, 246.0, 229.0, 0.78,
        1.62, 201.0, 213.0, 0.975,
        2.86, 152.0, 201.0, 0.98,
        4.31, 111.0, 204.0, 0.774,
        5.18, 103.0, 214.0, 0.49,
        6.15, 121.0, 231.0, 0.222,
        8.46, 182.0, 254.0, 0.105,
        10.17, 213.0, 247.0, 0.085,
        12.95, 277.0, 204.0, 0.18,
        14.35, 292.0, 197.0, 0.38,
        15.64, 280.0, 204.0, 0.63,
        17.06, 264.0, 227.0, 0.69,
        18.0, 246.0, 229.0, 0.78
    ))
    private val resultBeats = doubleArrayOf(1.66, 5.57, 8.3, 12.52, 15.95, 17.8)
    private val detail = Curve(true, doubleArrayOf(
        0.0, 246.0, 226.0, 0.93,
        2.4, 170.0, 210.0, 0.86,
        3.8, 119.0, 197.0, 0.64,
        4.65, 99.0, 192.0, 0.43,
        5.46, 111.0, 195.0, 0.2,
        7.8, 189.0, 216.0, 0.08,
        10.4, 266.0, 254.0, 0.23,
        11.75, 294.0, 260.0, 0.57,
        12.86, 271.0, 253.0, 0.88,
        14.24, 208.0, 231.0, 0.99,
        15.62, 168.0, 220.0, 0.9,
        17.54, 125.0, 218.0, 0.65,
        18.92, 102.0, 234.0, 0.27,
        20.5, 143.0, 252.0, 0.09,
        22.82, 220.0, 234.0, 0.23,
        24.8, 270.0, 202.0, 0.37,
        26.25, 295.0, 194.0, 0.54,
        27.32, 282.0, 204.0, 0.72,
        30.0, 246.0, 226.0, 0.93
    ))
    private val expanded = Curve(true, doubleArrayOf(
        0.0, 246.0, 390.0, 0.93,
        2.4, 170.0, 347.0, 0.86,
        3.8, 119.0, 328.0, 0.64,
        4.65, 99.0, 331.0, 0.43,
        5.46, 111.0, 357.0, 0.2,
        7.8, 189.0, 427.0, 0.08,
        10.4, 266.0, 501.0, 0.23,
        11.75, 294.0, 517.0, 0.57,
        12.86, 271.0, 505.0, 0.88,
        14.24, 208.0, 452.0, 0.99,
        15.62, 168.0, 420.0, 0.9,
        17.54, 125.0, 403.0, 0.65,
        18.92, 102.0, 430.0, 0.27,
        20.5, 143.0, 478.0, 0.09,
        22.82, 220.0, 473.0, 0.23,
        24.8, 270.0, 405.0, 0.37,
        26.25, 295.0, 373.0, 0.54,
        27.32, 282.0, 368.0, 0.72,
        30.0, 246.0, 390.0, 0.93
    ))
    private val detailBeats = doubleArrayOf(3.4, 6.7, 12.2, 16.6, 21.1, 29.6)

    fun call(long:Boolean,at:Double,x:Double,y:Double,depth:Double=1.0):Touch {
        fun pos(t:Double)=position(SwimPage.DETAIL,long,t,depth,0.0,null,null).x
        val now=pos(at)
        val dx=pos(at+.47)-now
        return Touch(at,x.coerceIn(94.0,300.0),if(depth>.5) y.coerceIn(260.0,635.0)
            else y.coerceIn(162.0,274.0),.57+.55*((x-now)*dx/870).coerceIn(0.0,1.0))
    }

    private fun position(page:SwimPage,long:Boolean,t:Double,depth:Double,site:Double,
                         tap:Touch?,origin:Origin?):Position {
        val curve=when(page) {
            SwimPage.RESULT -> result
            SwimPage.DETAIL -> detail
            SwimPage.REVEAL -> reveal
        }
        var reach=0.0
        var advance=0.0
        if(tap!=null && page==SwimPage.DETAIL) {
            val age=t-tap.at
            val fade=tap.release?.let { 1-ease(0.0,.46,t-it) } ?: 1.0
            reach=ease(.2,2.06,age)*(1-ease(2.68,5.65,age))*fade
            advance=tap.lead*ease(.02,1.73,age)*(1-ease(2.43,5.72,age))*fade
        }
        val v=mod(t+advance,page.period)
        val w=v*2*PI/page.period
        val q=if(page==SwimPage.REVEAL) t else v+(if(long) .084 else .32)*sin(4*w-.35)+
            (if(long) .063 else .132)*sin(7*w+.5)+.05*sin(2*w)
        val x=curve.value(q,1)
        var y=curve.value(q,2)
        val z=curve.value(q,3)
        if(page==SwimPage.REVEAL) {
            val o=requireNotNull(origin)
            val b=ease(.54,1.78,t)
            val out=ease(6.42,7.22,t)
            val width=393*((if(long) .342 else .313)+.079*z)
            val l=mix(o.length*(1+.032*pulse((t-.74)/.153)),width,ease(.74,2.14,t))
            return Position(mix(mix(o.x,x,b),o.x,out),mix(mix(o.y,y,b),o.y,out),z,mix(l,o.length,out))
        }
        if(page==SwimPage.DETAIL) y=mix(y,expanded.value(q,2),depth)
        y+=3.6*sin(.47*t)+2.2*sin(.83*t)+1.1*sin(1.14*t)+site
        val length=393*(if(long) .298+.137*z else .278+.121*z)*(1+.055*depth)
        if(reach<=0 || tap==null) return Position(x,y,z,length)
        val dx=((tap.x-x)/165).coerceIn(-1.0,1.0)
        val front=(.2+dx*(curve.value(q+.33,1)-curve.value(q-.33,1))*.08).coerceIn(.12,1.0)
        val limit=32+46*depth
        return Position(x+reach*front*dx*10,y+reach*((tap.y-y)*.72).coerceIn(-limit,limit),
            mix(z,.97,reach*.37),mix(length,if(long) 166.0 else 152.0,reach*.55),x,z,reach)
    }

    fun pose(page:SwimPage,long:Boolean,t:Double,depth:Double=0.0,site:Double=0.0,
             tap:Touch?=null,origin:Origin?=null):Pose {
        fun pos(time:Double)=position(page,long,time,depth,site,tap,origin)
        val r=pos(t-.31)
        val c=pos(t)
        val s=pos(t+.31)
        val distance=hypot(s.x-r.x,s.y-r.y)
        val speed=(hypot(distance,72*(s.z-r.z))/.62/49).coerceIn(0.0,1.0)
        val tilt=atan2(r.y-s.y,hypot(s.x-r.x,74*(s.z-r.z))+.06).coerceIn(-.36,.36)
        val period=page.period
        var yaw=atan2(88*(s.baseZ-r.baseZ),r.baseX-s.baseX)
        val pitch:Double
        var active=1.0
        val omega:Double
        val phase:Double
        val impulses:DoubleArray
        if(page==SwimPage.REVEAL) {
            val g=1-ease(6.39,7.19,t)
            val f=ease(.86,1.93,t)*g
            yaw=.23*sin((t-3.1)*1.95)*f
            pitch=mix(requireNotNull(origin).angle,mix(.245,-.29,ease(3.13,5.26,t))+.043*sin(t*2.4),f)
            active=ease(.5,1.72,t)*g
            omega=if(long) 5.53 else 6.3
            phase=t
            impulses=revealBeats
        } else {
            pitch=tilt*(.16+.64*abs(cos(yaw)))
            yaw+=.28*c.reach*cos(yaw)
            val cycles=if(page==SwimPage.RESULT) { if(long) 15 else 17 } else if(long) 22 else 25
            omega=2*PI*cycles/period
            phase=2*PI*t/period
            impulses=if(page==SwimPage.RESULT) resultBeats else detailBeats
        }
        var beat=0.0
        for(a in impulses) {
            val dt=if(page==SwimPage.REVEAL) t-a else mod(t-a+period/2,period)-period/2
            beat+=pulse(dt/(if(long) .64 else .37))
        }
        val amp=((if(long) .31 else .205)+.23*speed+beat*(if(long) .191 else .368))*active
        val wave=omega*t+.32*sin(phase*4)+.27*sin(phase*7-.6)
        return Pose(c.x,c.y,c.z,c.l,yaw,pitch,speed,wave,amp,c.reach)
    }

    fun arc(t:Double)=reveal.value(t,1) to reveal.value(t,2)
}
