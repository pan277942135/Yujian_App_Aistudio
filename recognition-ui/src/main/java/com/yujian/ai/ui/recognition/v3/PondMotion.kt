package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

internal fun pondEase(a: Double, b: Double, t: Double): Double {
    val u = ((t - a) / (b - a)).coerceIn(0.0, 1.0)
    return u*u*(3 - 2*u)
}

// Share one approach envelope between the rig, projection and lightweight layer.
// Leave time for the B-face flip and first presented surface on a cold opening.
internal const val POND_APPROACH_SECONDS = .91
internal fun pondIntro(t: Double) = pondEase(.07, POND_APPROACH_SECONDS, t)

private fun mix(a: Double, b: Double, f: Double) = a + (b - a)*f

internal data class PondStart(val x: Double, val y: Double, val length: Double)
internal data class PondCall(val t: Double, val x: Double, val y: Double) {
    fun active(now:Double) = now>=t && now<t+3.6
}
internal data class PondPose(
    val x: Double, val y: Double, val w: Double, val yaw: Double, val z: Double,
    val phase: Double, val turn: Double, val angle: Double, val speed: Double,
    val bank: Double, val amp: Double, val tilt: Double, val tailLag:Double=.44,
) {
    // Reserve the measured body height on short cards. The photograph endpoints stay exact.
    fun inViewport(height:Double,aspect:Double,k:Double):PondPose {
        val room=max(1.0,height-12)
        val width=min(w,min(408.0,room/max(.4,aspect+.35)))
        val vertical=min(height*.5,width*(aspect*.5+.17)+4)
        val horizontal=min(210.0,width*(.58+.06*aspect)+4)
        val weight=pondEase(.05,.95,k)
        return copy(x=mix(x,x.coerceIn(horizontal,420-horizontal),weight),
            y=mix(y,y.coerceIn(vertical,height-vertical),weight),w=mix(w,width,weight))
    }

    fun home(to: PondStart, ms: Double): PondPose {
        val k = pondEase(0.0, 900.0, ms)
        return copy(x = mix(x,to.x,k), y = mix(y,to.y,k), w = mix(w,to.length,k),
            yaw = mix(yaw,round(yaw/(2*PI))*2*PI,k), phase = phase+ms*.005,
            turn = turn*(1-k), angle = angle*(1-k), amp = amp*(1-k),
            bank = bank*(1-k), tilt = tilt*(1-k), speed = speed*(1-k))
    }
}

internal class Joint {
    var x = 0.0
    var y = 0.0
    var z = 0.0
    var a = 0.0
    var b = 0.0
    var roll = 0.0
    var px = 0.0
    var py = 0.0
}

// Integrate the unit tangent in three dimensions. Never rescale a projected silhouette through zero.
internal class PondSpine {
    val joints = Array(97) { Joint() }

    fun update(p: PondPose, k: Double) {
        var x = 0.0
        var y = 0.0
        var z = 0.0
        for (i in joints.indices) {
            val j = joints[i]
            val u = i/96.0
            val delay = p.tailLag*(.55*u+.45*pondEase(.10,.94,u))
            val swing = (.029+.4*u*u+.27*pondEase(.70,.92,u))*p.amp
            j.a = p.yaw-p.turn*delay+swing*sin(p.phase-5.65*u-.48*pondEase(.78,1.0,u))+.055*p.amp*sin(2*p.phase-6*u)*u*u
            j.b = p.angle+.021*p.amp*sin(p.phase-4.2*u)*u+.053*k*u*sin(.6*p.phase-2*u)
            j.roll = p.bank*(1-.6*u)+.04*p.amp*sin(p.phase-5*u)
            if (i > 0) {
                val a = (joints[i-1].a+j.a)*.5
                val b = (joints[i-1].b+j.b)*.5
                x += cos(a)*cos(b)/96
                z += sin(a)*cos(b)/96
                y += sin(b)/96
            }
            j.x = x
            j.y = y
            j.z = z
        }
        val cx = joints[43].x+cos(p.yaw)*5/96
        val cy = joints[43].y+sin(p.angle)*5/96
        val cz = joints[43].z+sin(p.yaw)*5/96
        for (j in joints) {
            j.x -= cx
            j.y -= cy
            j.z -= cz
            val scale = p.w/(1-.22*(j.z*cos(p.tilt)-j.y*sin(p.tilt)))
            j.px = p.x+j.x*scale
            j.py = p.y+(j.y*cos(p.tilt)+j.z*sin(p.tilt))*scale
        }
    }
}

internal class PondSwim(private val aspect:Double=.35) {
    private var s = 0.0
    private var x = 290.0
    private var level = 0.0
    private var vy = 0.0
    private var yaw = 0.0
    private var side = 0.0
    private var z = .52
    private var phase = 0.0
    private var speed = 0.0
    private var turn = 0.0
    private var bank = 0.0
    private var angle = 0.0
    private var flipping = false
    private var last = -4.0
    private var duration = 0.0
    private var index = 0

    private fun advance(dt: Double, d: Double, stim: PondCall?) {
        fun smooth(a: Double,b: Double,decay: Double) = mix(a,b,1-exp(-dt*decay))
        s += dt
        val call = stim?.active(s)==true
        val axis = cos(side)
        val dx = if (call) stim!!.x-x else 0.0
        val close = call && abs(dx)<94
        if (s>.86 && !flipping && s-last>2 &&
            (if (call) dx*axis>36 else if (axis>0) x<141 else x>279)) {
            last = s
            duration = 1.53+.22*sin(1.31*index++)
            flipping = true
        }
        var desired = side
        var omega = 0.0
        if (flipping) {
            val u = ((s-last)/duration).coerceIn(0.0,1.0)
            desired = side-PI*pondEase(0.0,1.0,u)
            omega = -PI*6*u*(1-u)/duration
            if (u >= 1) {
                side = desired
                flipping = false
            }
        }
        val progress = pondEase(.23,1.3,s)
        val force = abs(omega)/3
        val gear = when {
            close && !flipping -> .06
            call -> 1.02
            else -> .64+.26*sin(s*1.73+.2)+.085*sin(s*3.3)
        }
        speed = smooth(speed,progress*(gear+.13*force),4.7)
        phase += dt*(3.95+4.55*speed+1.75*force)
        yaw = desired+progress*(.094*sin(1.48*s)+.045*sin(.61*s))
        turn = smooth(turn,omega,10.0)
        bank = smooth(bank,.106*turn+.034*sin(phase-.9),6.0)
        val v = (15+36*speed)*progress*(1+.065*cos(2*phase-.9))*(if (close && !flipping) .08 else 1.0)
        x -= v*cos(yaw)*dt*pondEase(101.0,133.0,if (cos(yaw)>0) x else 420-x)
        val target = if (call) ((stim!!.y-168)/(103+440*d)).coerceIn(0.0,1.0)*2-1
            else .65*sin(.89*s-.46)+.29*sin(1.54*s+1)
        val prev = level
        vy += dt*((target-level)*(if (call) 9.0 else 3.4)-vy*(if (call) 5.0 else 3.1))
        level += dt*vy
        angle = smooth(angle,-.26*tanh((level-prev)/dt*1.6)+.025*cos(s*1.4),6.0)
        z = smooth(z,if (call) .025 else .50+.35*cos(yaw)+.14*sin(s*.96),2.4)
    }

    fun sample(t: Double, d: Double, start: PondStart, brook: Boolean, call: PondCall?): PondPose {
        while (s<t-.00001) advance(min(1.0/60,t-s),d,call)
        val k = pondIntro(t)
        val sw = pondEase(.03,.57,t)
        val depth = z.coerceIn(0.0,1.0)
        // The rig length spans real foreground stations, not the transparent bitmap.
        val near=if(aspect<.32) .414 else .378
        val w=420*(near-(near-.308)*depth*pondEase(2.5,5.0,t))
        val y = 221+42*level+d*(211+152*level)+12*(.5-depth)
        return PondPose(mix(start.x,x,k),mix(start.y,y,k),mix(start.length,w,k),yaw*sw,depth,
            phase,turn,angle*k-.049*sin(PI*k),speed,bank*sw,
            (.22+.47*speed+.064*abs(turn)+.48*exp(-(t-.48).pow(2)/.074))*sw,
            k*((if (brook) .22 else .305)+.09*abs(sin(yaw))))
    }
}

internal data class PondWake(val x: Double, val y: Double, val time: Double, val glow: Double, val dir: Double, val side: Double)
internal class PondEffects {
    val wake = ArrayDeque<PondWake>()
    val ripples = ArrayDeque<PondWake>()
    val drops = ArrayDeque<PondCall>()
    var target: PondCall? = null
        private set

    fun call(hit: PondCall) {
        target = hit
        if (drops.size >= 4) drops.removeFirst()
        drops.addLast(hit)
    }

    fun clear() {
        target = null
        wake.clear()
        ripples.clear()
        drops.clear()
    }

    fun update(t: Double, k: Double, p: PondPose, tail: Joint) {
        while (wake.isNotEmpty() && t >= wake.first().time+1.35) wake.removeFirst()
        while (ripples.isNotEmpty() && t >= ripples.first().time+1.66) ripples.removeFirst()
        while (drops.isNotEmpty() && t >= drops.first().t+2) drops.removeFirst()
        if (k <= .14 || t <= (wake.lastOrNull()?.time ?: -1.0)+.052) return
        val e = PondWake(tail.px,tail.py,t,abs(cos(p.phase-5.3))*p.amp,cos(tail.a),sin(p.phase-5.3))
        wake.addLast(e)
        if (e.glow>.28 && t>(ripples.lastOrNull()?.time ?: -1.0)+.34) ripples.addLast(e)
    }
}

internal enum class PondAction { RETURN, CALL, NONE }
internal fun pondAction(at: Double, y: Double, reduced: Boolean, closing: Boolean) = when {
    closing -> PondAction.NONE
    at < 890 || y < 100 -> PondAction.RETURN
    reduced || at < 2350 -> PondAction.NONE
    else -> PondAction.CALL
}

internal fun pondHint(ms: Double, touched: Boolean, expanded: Boolean, closing: Boolean) =
    ms>2500 && ms<3450 && !touched && !expanded && !closing

internal class PondTime(val reduced: Boolean) {
    var ms = if (reduced) 2660.0 else 890.0
        private set
    var depth = 0.0
        private set
    var expand = false
    var returnMs: Double? = null
        private set
    private var last = 0L
    fun pause() { last = 0L }
    private var rejoining=false
    fun resumePatrol() { rejoining=returnMs!=null }
    fun home() {
        rejoining=false
        if (returnMs == null) returnMs = if (reduced) 900.0 else 0.0
        expand = false
    }

    fun frame(nanos: Long) {
        if(nanos<=last) return
        val dt = if (last == 0L) 0.0 else ((nanos-last)*1e-6).coerceIn(0.0,126.0)
        last = nanos
        val goal = if (ms >= 1600 && expand) 1.0 else 0.0
        depth = if (reduced || abs(goal-depth)<.002) goal else mix(depth,goal,1-exp(-dt/157))
        val returning = returnMs
        if (returning != null) {
            returnMs = if(rejoining) (returning-dt).takeIf { it>0 } else min(900.0,returning+dt)
            if(returnMs==900.0) depth=0.0
        }
        else if (!reduced) ms += dt
    }
}
