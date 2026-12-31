package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** Visual time only. S (body) and revealMs (postponable celebration) are distinct. */
internal object Shutter06Motion {
    const val TAU = 6.2831855f
    fun s(a: Float, b: Float, f: Float): Float {
        val t = ((f-a)/(b-a)).coerceIn(0f,1f)
        return t*t*(3-2*t)
    }
    fun breath(age: Float) = cos(TAU*((age%2400f)-760f)/2400f)
    fun scale(age: Float, f: Float): Float {
        val p = s(4090f,4275f,f)
        return 1+.039f*breath(age)*(1-p)-.048f*p+.10f*s(4275f,4465f,f)
    }
    fun rim(f: Float) = 1-s(4340f,4590f,f)
    fun lift(f: Float) = s(4405f,4925f,f)
    fun core(f: Float) = 1-s(4720f,4926f,f)
    fun focus(f: Float) = s(4510f,4785f,f)*(1-s(4820f,4975f,f))
    fun after(f: Float) = 1-s(5760f,6140f,f)
    fun active(local: Float?, waiting: Boolean, reduced: Boolean, hidden: Boolean) =
        !hidden && !reduced && (local != null || waiting)

    fun waves(age: Float, f: Float, radius: FloatArray, gain: FloatArray) {
        for (i in 0..3) {
            val j = i%2
            val u = if (i<2) (age%2400f+440-310*j)%2400/2180 else (f-4310-190*j)/1250
            radius[i] = 30+264*(1-(1-u.coerceIn(0f,1f)).pow(1.4f))
            gain[i] = s(0f,.13f,u)*(1-s(.45f,1f,u))*
                (if(j==1) .70f else if(i==2) 1.16f else 1f)*
                (if(i<2) 1-s(4200f,4620f,f) else 1f)
        }
    }

    private val time = floatArrayOf(0f,.18f,.4f,.7f,.91f,1f)
    private val speed = floatArrayOf(.18f,.4f,.86f,1.54f,1.64f,.18f)
    private fun area(u: Float): Float {
        var sum=0f
        for (i in 0..4) {
            val w=time[i+1]-time[i]
            val z=((u-time[i])/w).coerceIn(0f,1f)
            sum+=w*(speed[i]*z+(speed[i+1]-speed[i])*z*z*z*(1-.5f*z))
        }
        return sum
    }
    private val total = area(1f)
    fun distance(u: Float) = area(u)/total
    fun age(side: Int,f: Float) = if(side<0) (f-4395)/750 else (f-4515)/820

    /** The first, faint lead stroke precedes the two rank windows. */
    fun ink(f: Float, right: Boolean): Float {
        if(f<4850) return 0f
        return if(right) 114+246*s(5216f,5430f,f)
        else 114+17*s(4850f,5026f,f)+229*s(5026f,5300f,f)
    }
}

/** Local design units. Cached for the final fitted controls, not for a hypothetical viewport. */
internal class Shutter06Route(val side: Int) {
    private val xs=FloatArray(801)
    private val ys=FloatArray(801)
    private val arc=FloatArray(801)
    private var goal=Offset.Unspecified
    private var fit=0f
    private var height=0f
    val length get()=arc[800]
    fun update(end: Offset, widthScale: Float, heightScale: Float) {
        if(end==goal && fit==widthScale && height==heightScale) return
        goal=end
        fit=widthScale
        height=heightScale
        val peak=if(side<0) -174f else -197f
        for(i in 0..800) {
            val t=i/800f
            val q=if(t<.615f) t/.615f else (t-.615f)/.385f
            val a=1-q
            val b=a*a*a
            val c=3*a*a*q
            val d=3*a*q*q
            val e=q*q*q
            if(t<.615f) {
                xs[i]=(120*c+265*d+208*e)*fit*side
                ys[i]=68.2f*b+72.2f*c+(-53*d+peak*e)*height
            } else {
                xs[i]=(208*b+173*c+105*d)*fit*side+end.x*e
                ys[i]=(peak*b+(peak-69)*c-155*d)*height+end.y*e
            }
            if(i>0) arc[i]=arc[i-1]+hypot(xs[i]-xs[i-1],ys[i]-ys[i-1])
        }
    }
    fun point(dist: Float): Offset {
        if(dist<0) {
            val a=max(-3.14159f,dist/68.2f)
            return Offset(side*68.2f*sin(a),68.2f*cos(a))
        }
        var l=0
        var r=800
        while(r-l>1) {
            val k=(r+l)/2
            if(arc[k]<dist) l=k else r=k
        }
        val t=((dist-arc[l])/max(.0001f,arc[r]-arc[l])).coerceIn(0f,1f)
        return Offset(xs[l]+t*(xs[r]-xs[l]),ys[l]+t*(ys[r]-ys[l]))
    }
    fun along(dist: Float, normal: Float): Offset {
        val p=point(dist)
        val tangent=point(dist+1)-point(dist-1)
        val k=normal/max(.001f,tangent.getDistance())
        return Offset(p.x-k*tangent.y,p.y+k*tangent.x)
    }
}

// R1.2 LCG uses unsigned 32-bit wrap and consumes exactly ten numbers per foil.
internal class Shutter06Foil(val index: Int, next: () -> Float) {
    val batch=if(index<86) 0 else if(index<162) 1 else 2
    val side=if(index%2==0) -1 else 1
    private val j=next()
    val v=next()
    val k=next()
    val r=next()
    val b=next()
    private val z=next()
    val start=(when(batch){0->4415+300*j;1->5045+220*j;else->2320+330*j})+if(side>0) 47 else 0
    val life=(when(batch){0->1400;1->1020;else->1240})*(.8f+.26f*z)
    val phase=next()*Shutter06Motion.TAU
    val rank=next()
    val spin=(if(next()>.5f) 1 else -1)*(2.4f+next()*3.4f)
    val kind=when(index%10){in 0..3->0;in 4..6->1;7->2;else->3}
    val color=palette[index%11]
    companion object {
        private val palette=intArrayOf(0,1,3,0,4,1,2,3,5,0,1)
        val all by lazy {
            var seed=932178
            Array(218) { i -> Shutter06Foil(i) {
                seed=seed*1664525+1013904223
                (seed.toLong() and 0xffffffffL)/4294967296f
            } }
        }
    }
}
