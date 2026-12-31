package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.recognition.v3.RealmMotion.mix
import com.yujian.ai.ui.recognition.v3.RealmMotion.sm
import kotlin.math.*

/** Phase seeds are motion styles. They never identify an archive or a record. */
enum class SwimStyle(val seed:Int,val speed:Float,val rest:Float,val hz:Float,val beat:Float,
                     val impulse:Float,val flex:Float) {
    Mandarin(1,.302f,.82f,4.65f,.39f,1.14f,1.08f),
    Grass(2,.329f,.22f,5.42f,.62f,.53f,.84f),
    Carp(3,.256f,.33f,4.8f,.53f,.85f,1.03f),
    Crucian(4,.475f,.44f,7.94f,.63f,1.14f,.95f),
    Yellow(13,.354f,.34f,6.25f,.76f,1.52f,1.17f);

    companion object {
        fun of(key:String?)=when(key){
            "mandarin_fish" -> Mandarin
            "common_carp" -> Carp
            "crucian_carp" -> Crucian
            "yellow_catfish" -> Yellow
            else -> Grass
        }
    }
}

data class RealmWave(val time:Float,val x:Float,val y:Float)

object RealmSchool {
    private fun ridge(x:Float,r:Float)=exp(-(x/r)*(x/r))
    private fun angle(a:Float,b:Float,k:Float)=a+atan2(sin(b-a),cos(b-a))*k

    fun blend(a:HomePose,b:HomePose,k:Float):HomePose {
        if(k<=0) return a
        if(k>=1) return b
        return HomePose(mix(a.x,b.x,k),mix(a.y,b.y,k),mix(a.w,b.w,k),mix(a.angle,b.angle,k),
            angle(a.yaw,b.yaw,k),angle(a.phase,b.phase,k),mix(a.t,b.t,k),mix(a.bend,b.bend,k),
            mix(a.amp,b.amp,k),mix(a.bank,b.bank,k),mix(a.arch,b.arch,k),mix(a.wet,b.wet,k),
            mix(a.kick,b.kick,k),mix(a.twist,b.twist,k),mix(a.bite,b.bite,k),
            mix(a.breath,b.breath,k),mix(a.finBeat,b.finBeat,k),mix(a.flight,b.flight,k))
    }

    fun hero(h:Float,s:SwimStyle,t:Float,m:Float,landing:Boolean=false):HomePose {
        val seed=s.seed*.913f
        val speed=if(s==SwimStyle.Mandarin)1.22f else .96f
        val clock=t*speed+seed
        val thrust=ridge(sin(.45f*clock),.25f)
        val a=s.speed*(t-s.rest*(sin(clock)-sin(seed))/speed)-.14f+.075f*(sin(.62f*t+seed)-sin(seed))
        val q=sin(a)
        val d=cos(a)
        val near=sm(-.95f,.99f,d)
        val turn=ridge(d,.29f)
        val drift=when(s){
            SwimStyle.Carp -> .022f*(1-cos(.8f*t))
            SwimStyle.Yellow -> .021f*sin(.64f*t)
            else -> 0f
        }
        val phase=t*s.hz+.8f*s.rest*sin(clock)+.31f*sin(t*1.7f)
        val size=1-m*.207f
        val cruise=HomePose(196.5f-(62+13*m)*q+4*sin(t*1.08f),
            h*(.513f+.020f*sin(2*a-.12f)+.009f*sin(t*1.1f)+.006f*sin(t*.52f)+drift*(1-.72f*m)),
            (235+110*near-24*q*q)*min(1f,h/782)*size,
            (5*cos(2*a)+2.4f*sin(.9f*t))*sign(d)*min(1f,abs(d)*4)+.9f*sin(t*2),
            atan2(.34f*q,d)+.046f*sin(t*1.28f),phase,t,(.67f*turn+.09f*q)*(.95f+.14f*s.flex),
            s.beat*(1-.32f*s.rest*cos(clock))+.18f*turn+.23f*s.impulse*thrust,
            .085f*sin(phase*.32f)-.23f*turn,.045f*sin(t*1.6f)+.06f*thrust,.86f-.37f*near,
            .09f*s.flex*sin(phase-4.3f),.16f*s.flex*sin(phase-2.5f),.035f*(1+sin(t*3.3f)),
            1+.22f*sin(t*2.1f),1.4f+.6f*s.rest)
        if(t<0 || t>=1.37f) return cruise
        val first=RealmMotion.patrol(h,t)
        return blend(if(landing) first else first.copy(w=first.w*size),cruise,sm(0f,1.37f,t))
    }

    private val cx=floatArrayOf(96f,292f,106f,287f)
    private val radius=floatArrayOf(60f,59f,64f,60f)
    private val start=floatArrayOf(.06f,3.24f,3.06f,-.23f)
    private val cy=floatArrayOf(.413f,.406f,.620f,.624f)
    private val lane=floatArrayOf(7f,-6f,-7f,6f)
    private val width=floatArrayOf(126f,101f,94f,136f)
    private val origin=floatArrayOf(.417f,.411f,.613f,.613f)
    private val duration=floatArrayOf(2.96f,3.42f,3.85f,3.24f)
    private val limit=floatArrayOf(-.38f,-.065f,.025f,-.24f)

    fun companion(h:Float,s:SwimStyle,j:Int,t:Float,event:RealmWave?):HomePose {
        val seed=s.seed*1.31f+j*.62f
        fun orbit(v:Float)=v*s.speed*1.49f+.17f*sin(v*.87f+seed)+start[j]+.06f*sin(v*1.14f+seed)
        val a=orbit(t)
        val turn=ridge(cos(a),.315f)
        val side=if(j%2==0)-1f else 1f
        var x=cx[j]-radius[j]*sin(a)
        val avoid=sm(110f,55f,abs(x-196.5f))
        x+=side*9*avoid
        var y=h*(cy[j]+.013f*sin(1.3f*a+seed)+.008f*cos(t*1.09f+seed))+avoid*lane[j]
        val depth=.5f+.5f*cos(a-.6f)
        var w=width[j]*(.83f+.24f*depth)*min(1f,h/763)
        var yaw=atan2(.385f*sin(a),cos(a))
        var pitch=sin(t*.91f+seed)*6
        var roll=.09f*sin(a)
        var away=1f
        var early=0f
        var burst=0f
        if(event!=null) {
            val x0=cx[j]-radius[j]*sin(orbit(event.time))
            val lag=.026f+hypot(x0-event.x,h*origin[j]-event.y)*.00092f+(s.seed%3)*.011f
            val dt=t-event.time-lag
            if(dt>0 && dt<3.98f){
                away=if(abs(x0-event.x)<28) side else sign(x0-event.x)
                early=ridge(dt-.15f,.103f)
                burst=ridge(dt-.39f,.264f)
                val shift=sm(.075f,.66f,dt)*(1-sm(.59f,duration[j],dt))
                val edge=limit[j]*w
                x=mix(x,if(away<0)edge else 393-edge,shift)+away*5*early
                y+=shift*(if(j<2)43+13*j else 22-9*j)+12*burst
                w*=1-.26f*shift
                val out=if(away>0) PI.toFloat()-.17f else .11f
                val inside=if(away>0) .23f else PI.toFloat()-.25f
                yaw=angle(yaw,angle(out,inside,sm(.54f,1.16f,dt)),sm(0f,.218f,dt)*(1-sm(1.37f,duration[j],dt)))
                pitch+=away*(27*burst-19*ridge(dt-1.21f,.41f))
                roll+=away*.32f*burst
            }
        }
        val drift=sin(t*.73f+seed)
        val phase=s.hz*t+seed+.7f*s.rest*drift+(if(event==null)0f else 6.2831853f*sm(0f,.62f,t-event.time))
        return HomePose(x,y,w,pitch,yaw,phase,t+seed,.64f*turn+.11f*drift+away*early*1.08f,
            s.beat+.11f*drift+.2f*turn+.57f*burst,roll,.06f*drift-.24f*early,.82f+.24f*(1-depth),
            away*(.60f*early-.48f*burst),s.flex*(.13f+.28f*burst)*sin(phase-3),breath=1.14f,finBeat=1.7f,flight=burst)
    }
}
