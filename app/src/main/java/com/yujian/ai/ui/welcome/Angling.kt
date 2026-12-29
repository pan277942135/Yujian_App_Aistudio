package com.yujian.ai.ui.welcome

import kotlin.math.*

internal data class Point(val x: Double, val y: Double) {
    fun to(b: Point, p: Double) = Point(mix(x,b.x,p), mix(y,b.y,p))
}
internal fun cl(t: Double) = t.coerceIn(0.0,1.0)
internal fun sm(a: Double,b: Double,x: Double): Double {
    val u = cl((x-a)/(b-a))
    return u*u*(3-2*u)
}
internal fun mix(a: Double,b: Double,p: Double) = a+(b-a)*p
internal fun sq(t: Double) = t*t
private fun ridge(t: Double,u: Double,d: Double) = exp(-sq((t-u)/d))
private const val X = 196.5
private const val biting = 4.14
internal const val tau = PI*2
private const val sinkLen = 68.0
private const val pole = 108.0
private fun clampAngle(v: Double) = v.coerceIn(-0.47,0.37)
private fun key(t: Double,vararg points: Double): Double {
    for (i in 2 until points.size step 2) if(t<points[i])
        return mix(points[i-1],points[i+1],sm(points[i-2],points[i],t))
    return points.last()
}

internal data class Pose(val x: Double,val y: Double,val w: Double,val t: Double,
    val yaw: Double,val bend: Double,val phase: Double,val amp: Double,val arch: Double,
    val twist: Double,val bank: Double,val angle: Double,val wet: Double,val breath: Double,val bite: Double)

internal fun pickerPose(t: Double) = Pose(X+2*sin(t*1.45),386+5*sin(t*1.38),316.0,t,
    0.0,0.0,t*3.11,0.33,0.0,0.0,0.044*sin(t*1.38),2.7*sin(t*1.53),0.0,1.0,0.0)

internal fun swimming(chosenTime: Double,hitSecond: Double,extra: Double): Pose {
    val t = hitSecond + extra
     val k = sm(0.13,1.03,t)
     val a = sm(0.66,1.67,t)
     val b = sm(2.33,3.35,t)
     val r = max(0.0,t-biting)
     val locked = sm(4.11,4.29,t)
     val j = sm(4.20,4.5,t)
     val struggling = sin(r*6.5+sin(3.0*r))
     val burst = (0.5+0.5*cos(3.71*r+0.45*sin(1.22*r))).pow(3)
     var x = key(t,0.0,X,0.17,X,1.08,107.0,2.81,288.0,3.5,253.0,3.88,224.0,4.18,191.0,4.5,212.0)+j*(struggling*6.0+20.0*sin(2.713*r))
     var y = key(t,0.0,386.0,0.22,361.0,1.1,550.0,1.93,485.0,2.87,451.0,3.63,416.0,3.98,415.0,4.17,408.0,4.34,428.0)+j*(sin(5.7*r)*8.0+sin(8.8*r+2.0)*4.0+5.0*sin(1.6*r))
     val tug = t-biting
     val dive = sm(4.13,4.345,t)*(18.1+4.3*sin(4.63*tug-0.82)+34.1*ridge(tug,0.299,0.095)+4.56*sin(9.43*tug+2.11))
     y+=dive*(1.0-sm(0.0,0.252,extra))
     var angle = key(t,0.0,0.0,0.53,-38.0,1.47,3.0,2.16,-4.0,3.0,5.0,3.56,12.0,4.12,8.0,4.46,25.0)+j*(struggling*(6.0+burst*6.0)+3.0*sin(8.11*r))
     var w = key(t,0.0,316.0,1.12,171.0,1.9,162.0,2.88,181.0,3.44,207.0,4.43,244.0)
     var phase = 3.11*chosenTime+7.7*t+4.3*sm(3.7,4.23,t)+4.7*r+0.63*sin(6.0*r)*j
     var amp = 0.33+0.65*k+0.22*(sin(a*PI)+sin(b*PI))-0.46*sm(3.15,3.73,t)+0.78*ridge(t,4.11,0.156)+j*(0.14+0.59*burst)
     var wet = sm(0.3,0.81,t)
     var jaw = ridge(t,4.07,0.106)
     var breath = 1.0-locked*0.9
     var arch = j*(0.17*sin(r*9.11)+0.11*burst)
     var twist = 0.27*j*struggling
     var yaw = tau*0.5*(a+b)+j*(0.23*sin(3.3*r)+0.14*sin(r*7.13))
     var bend = 2.15*(sin(PI*a)+sin(PI*b))+j*(0.52*struggling)
     var bank = 0.095*sin(t*3.1)+0.21*struggling*burst*j
     val prev = pickerPose(chosenTime)
     val kp = 1.0-sm(0.0,0.47,t)
     x+=(prev.x-X)*kp;y+=(prev.y-386.0)*kp;angle+=prev.angle*kp
     if(extra>0.0){
        val e = extra
        val flight = sm(0.17,0.97,e)
        val up = sm(0.03,0.48,e)
        val tension = sm(0.0,0.23,e)
        val rest = sm(1.1,2.44,e)
        val after = max(0.0,e-1.08)
        val drip = sin(3.56*after+0.22*sin(2.6*after))
        x=mix(x,226.0,up)+flight*(-27.0-6.0*drip+rest*6.0*sin(2.19*after))
        y=mix(y,457.0,sm(0.01,0.28,e))-flight*102.0+rest*(47.0+7.0*drip)+6.0*sin(3.0*after)*sm(0.0,0.45,after)
        angle=mix(angle,60.0,up)-32.0*sm(0.47,1.18,e)+rest*(6.0+4.5*drip+2.0*sin(after*6.8))
        w=mix(w,366.0,sm(0.1,0.98,e))-rest*15.0
        wet=1.0-sm(0.41,0.72,e)
        phase=3.11*chosenTime+7.7*hitSecond+4.3+4.7*(hitSecond-biting)+0.63*sin(6.0*(hitSecond-biting))+14.2*min(e,0.61)+max(0.0,e-0.61)*4.44
        amp=mix(amp,1.16,tension)-sm(0.39,1.05,e)*0.91+rest*(0.21+0.11*drip)
        arch=mix(arch,-0.72,sm(0.0,0.25,e))+0.49*sm(0.19,0.5,e)+0.37*sm(0.46,1.11,e)+0.11*sin(5.0*after)*rest
        twist=mix(twist,0.79*sin(e*9.1),tension)*(1.0-0.7*flight)+0.2*drip
        bank=mix(bank,0.07,tension)+0.085*sin(5.5*e)*flight
        bend=mix(bend,0.81,tension)-0.88*flight+0.18*drip
        yaw=mix(yaw,tau+0.17*sin(e*4.4)*(0.98-0.67*flight),tension)
        jaw=0.3*flight+0.11*drip*rest
        breath=0.42
     }
    return Pose(x,y,w,t,yaw,bend,phase,amp,arch,twist,bank,angle,wet,breath,jaw)
}

internal fun waterLevel(t: Double,e: Double) = 253+212*(1-sm(0.36,1.18,t))+649*sm(0.24,1.22,e)
internal fun waver(x: Double,t: Double) = 2.3*sin(2.3*t+x*0.024)+1.7*sin(t*1.6-x*0.067)+0.68*cos(4*t+x*0.091)
internal data class Tackle(val foot: Point,val tip: Point,val tilt: Double,val bait: Point,
    val source: Point,val entry: Point,val bow: Double,val bend: Double)

internal fun tackle(t: Double,e: Double,mouth: Point,water: Double): Tackle {
     val mx = mouth.x
     val my = mouth.y
     val a = t-biting
     val pull = sm(0.014,0.214,e)
     val tight = sm(4.085,4.216,t)
     val cast = 1.0-sm(1.125,2.08,t)
     val settle = max(0.0,t-1.774)
     val delta = sin(settle*13.34)*exp(-2.86*settle)
     val jolt = 3.85*ridge(t,4.044,0.053)-1.83*ridge(t,4.13,0.055)
     val drift = 0.89*sin(1.91*t)+0.7*sin(t*3.28)
     var x = 102.48+3.45*sin(1.67*t+0.09)+1.14*cos(2.9*t)+cast*36.0+3.26*delta
     var angle = (1.65*sin(3.38*t)+1.35*sin(t*1.97)+0.4*sin(t*5.33)+1.1+19.0*delta+(1.0-sm(1.853,2.236,t))*23.0+cast*9.0)*PI/180.0
     val tipY = water+waver(x+sin(angle)*74.0,t)
     var y = tipY+73.32-cast*305.0+8.4*delta+jolt+drift
     val ex = 10.2+2.44*sin(3.3*t)+29.0*cast+16.0*ridge(t,1.836,0.185)
     var end = Point(x-ex,y+sqrt(sq(sinkLen)-sq(ex))+0.89*sin(3.4*t)-jolt)
     val hit = sm(4.121,4.28,t)
     val eat = sm(4.016,4.116,t)
     end=Point(mix(end.x,mx,eat),mix(end.y,my,eat))
     val j = sm(4.14,4.49,t)
     val foot = 107.5+2.6*sin(t*1.27)+0.37*(mx-111.0)+2.24*sin(t*5.21)
     x=mix(x,foot,j)
     val dx = mx-x
     val lockY = my-sqrt(max(100.0,sq(sinkLen)-sq(dx)))
     y=mix(y,lockY,tight)
     angle=mix(angle,clampAngle(-0.0071*dx-0.176*ridge(t,4.434,0.105)+0.023*sin(5.73*t)+0.035*sin(7.4*t)),j)
     val tipBob = 2.2*exp(-3.8*max(0.0,a))*sin(a*17.0)*hit
     y+=tipBob
     if(e>0.0){
      val side = key(e,0.0,0.2,0.14,0.32,0.35,0.57,0.57,0.66,0.78,0.56,1.17,0.49)
      val len = mix(sinkLen,105.0,sm(0.14,0.69,e))
      val k = sm(0.035,0.228,e)
      x=mix(x,mx-side*len,k)
      y=mix(y,my-len*sqrt(1.0-side*side),k)
      val move = sm(0.28,0.79,e)
      x=mix(x,-19.6+4.52*sin(5.0*e),move)
      y-=move*20.0
      angle=mix(angle,key(e,0.0,0.0,0.08,0.08,0.235,0.367,0.39,0.72,0.605,0.51,0.789,0.12,1.17,0.05),sm(0.01,0.19,e))
     }
     val tip = Point(x+sin(angle)*pole,y-cos(angle)*pole)
     val base = Point(x,y)
     val load = sm(4.06,4.46,t)
     val hold = sm(0.053,0.322,e)
     val run = sm(1.52,1.91,t)
     val span = max(10.0,my-y)
     val slope = (mx-x)/span
     val ratio = mix(0.58+0.073*load+0.044*sin(t*2.65),slope,hold)
     val wind = 1.96*cos(1.94*t)*cl((y-water)/72.0)*(1.0-load)*(1.0-pull)
     var xp = x-ratio*max(0.0,y-water)+wind
     repeat(3) { xp=x-ratio*max(0.0,y-water-waver(xp,t))+wind }
     val surfacePoint = Point(xp,water+waver(xp,t))
     val source = Point(mix(-57.0,x-302.0*slope,hold),mix(28.0,y-302.0,hold))
     val bend = (7.21+2.46*cos(t*1.68))*(1.0-0.77*load)*(1.0-pull)
     val bow = (2.1+1.41*sin(t*2.2)-5.94*(1.0-run))*(1.0-tight)-0.18*(1.0-pull)
    return Tackle(base,tip,angle,end,source,surfacePoint,bow,bend)
}

private val ribs = arrayOf(
    doubleArrayOf(0.0,0.54,0.01,0.0,0.10,0.51,0.146,0.034,0.22,0.505,0.20,0.077,0.39,0.49,0.262,0.088,0.55,0.48,0.23,0.072,0.70,0.48,0.141,0.045,0.784,0.492,0.103,0.025,0.85,0.50,0.136,0.009,1.0,0.5,0.23,0.0),
    doubleArrayOf(0.0,0.49,0.005,0.0,0.105,0.535,0.135,0.054,0.235,0.50,0.212,0.084,0.347,0.465,0.266,0.102,0.47,0.46,0.272,0.095,0.575,0.451,0.248,0.082,0.693,0.453,0.157,0.052,0.795,0.549,0.074,0.024,0.86,0.608,0.110,0.009,1.0,0.706,0.18,0.0),
    doubleArrayOf(0.0,0.51,0.02,0.0,0.125,0.537,0.129,0.051,0.29,0.53,0.217,0.088,0.45,0.524,0.238,0.098,0.615,0.503,0.2,0.069,0.715,0.5,0.130,0.048,0.78,0.503,0.104,0.021,0.859,0.50,0.15,0.008,1.0,0.52,0.212,0.0),
)

// Project both skins around a shared arclength spine. All attachments sample this mesh.
internal class FishMesh(val fish: Int) {
    private val bands = ribs[fish]
    private fun rib(i: Int, n: Int): Double {
        val u = i/56.0
        var k = 4
        while (bands[k] < u) k += 4
        return mix(bands[k-4+n],bands[k+n],(u-bands[k-4])/(bands[k]-bands[k-4]))
    }
    private val middle = DoubleArray(57) { rib(it,1) }
    private val radius = DoubleArray(57) { rib(it,2) }
    private val width = DoubleArray(57) { rib(it,3) }
    private val sx = DoubleArray(57)
    private val sy = DoubleArray(57)
    private val sz = DoubleArray(57)
    private val spineAngle = DoubleArray(57)
    private val roll = DoubleArray(57)
    val skins = Array(2) { FloatArray(57*31*2) }
    val colors = Array(2) { IntArray(57*31) }
    var near = 0
    val mouth get() = when (fish) {
        0 -> point(0.031,0.52)
        1 -> point(0.064,0.482)
        else -> point(0.026,0.52)
    }
    val tail get() = point(0.94,if (fish==1) 0.696 else 0.5)
    fun point(u: Double,v: Double): Point {
        val x = u*56
        val y = v*30
        val i = x.toInt().coerceAtMost(55)
        val j = y.toInt().coerceAtMost(29)
        val a = skins[0]
        fun sample(k: Int) = mix(mix(a[k].toDouble(),a[k+2].toDouble(),x-i),
            mix(a[k+114].toDouble(),a[k+116].toDouble(),x-i),y-j)
        val k = (i+j*57)*2
        return Point(sample(k),sample(k+1))
    }

    fun pose(p: Pose) = with(p) {
        for (i in 0..56) {
            val u = i/56.0
            spineAngle[i] = yaw-bend*(0.12*u+0.72*sm(0.07,0.94,u))+
                amp*(0.029+0.46*u*u+0.35*sm(0.68,0.92,u))*sin(phase-5.7*u)
            val flex = arch*(u-0.43)*1.8+amp*(0.011+0.17*u*u)*cos(phase*0.98-5*u)+
                0.1*amp*sm(0.64,0.98,u)*sin(phase*1.06-4*u)
            if (i>0) {
                val a = (spineAngle[i-1]+spineAngle[i])*0.5
                sx[i] = sx[i-1]+cos(a)*cos(flex)/56
                sy[i] = sy[i-1]+sin(flex)/56
                sz[i] = sz[i-1]+sin(a)*cos(flex)/56
            }
            roll[i] = bank+0.105*amp*sin(phase-5*u)
        }
        near = if (cos(spineAngle[28])>=0) 0 else 1
        val co = cos(p.angle*PI/180)*w
        val si = sin(p.angle*PI/180)*w
        for (i in 0..56) {
            val u = i/56.0
            val ca = cos(spineAngle[i])
            val sa = sin(spineAngle[i])
            val cr = cos(roll[i])
            val sr = sin(roll[i])
            for (j in 0..30) {
                val v = j/30.0
                val q = (v-middle[i])/radius[i]
                val fin = exp(-sq((u-0.456)*14)-sq((v-0.524)*8))*sm(0.355,0.48,u)
                val gill = exp(-sq((u-0.29)*28)-sq((v-0.57)*6))*breath*(0.5+0.5*sin(t*5))
                val rad = width[i]*sqrt(max(0.0,1-q*q))*(1+0.09*gill)
                val tip = if (u>0.29 && u<0.777) max(0.0,abs(v-middle[i])-radius[i]) else 0.0
                var local = (v-0.5)*0.5+0.08*tip*amp*cos(phase-5.8*u)+0.018*fin*amp*sin(phase*0.6-2*v)
                if (u<0.225) {
                    val gap = if (fish==1) 0.084 else 0.015
                    local += gap*sm(0.206,0.059,u)*sm(0.518,0.59,v)*(-0.92+breath*(0.13+0.1*sin(4*t))+bite*1.1)
                    local -= 0.016*sm(0.21,0.045,u)*sm(0.47,0.34,v)*bite
                }
                if (u>0.72) local += twist*sq((u-0.72)/0.28)*0.075
                val index = i+j*57
                for (side in 0..1) {
                    val sign = 1-2*side
                    val z = sign*(rad+0.047*fin*amp*(0.56+0.44*sin(t*7-0.75*sign)))+
                        0.23*tip*amp*sin(phase-5.8*u+if (v<0.5) 0.0 else 1.7)
                    val lateral = z*cr-local*sr
                    val depth = sz[i]-sz[28]+ca*lateral
                    val inv = 1/(1-0.29*depth)
                    val dx = (sx[i]-sx[28]-sa*lateral)*inv
                    val dy = (sy[i]-sy[28]+local*cr+z*sr+0.17*depth)*inv
                    skins[side][2*index] = (x+dx*co-dy*si).toFloat()
                    skins[side][2*index+1] = (y+dx*si+dy*co).toFloat()
                    val sun = sin(u*18+v*8-t*3+sin(v*7-t*0.6))+cos(u*12-v*9+t*2)
                    val light = cl(1+wet*(-0.16-0.12*q.coerceIn(-1.0,1.0)+0.1*depth+0.22*cl(1-abs(sun)).pow(5)))
                    colors[side][index] = -0x1000000 or ((light*255).toInt()*0x10101)
                }
            }
        }
    }
}
