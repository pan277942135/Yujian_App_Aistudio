package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.*

/** The original UV frame is only rotated, uniformly scaled and sheared along its
 * transverse axis. The same pose is used for the subject, material and shadow. */
internal class Swim private constructor(
    private val source: Rect, private val axis: Offset, private val ratio: Float,
    val route: String, val handoff: Float, private val path: Array<Pose>
) {
    private data class Pose(val center: Offset, val angle: Float)
    private val normal = Offset(-axis.y,axis.x)
    private val length = abs(axis.x)*source.width + abs(axis.y)*source.height
    val columns = if (abs(axis.x) > .3f) 48 else 10
    val rows = if (abs(axis.y) > .3f) 48 else 10

    internal class Frame(
        val center: Offset, val scale: Float, val angle: Float,
        val wave: Float, val phase: Float
    ) {
        val c = cos(angle)
        val s = sin(angle)
    }

    fun frame(base: Rect, time: Float, register: Float): Frame {
        val step = ((time-3920f)/(handoff-4050f)).coerceIn(0f,1f)*STEPS
        val i = min(step.toInt(),STEPS-1)
        val f = step-i
        val a = path[i]
        val b = path[i+1]
        val pos = a.center + (b.center-a.center)*f
        val depth = 1f+(ratio-1f)*smooth((time-3860f)/620f)
        val home = smooth(register/220f)
        return Frame(pos+(base.center-pos)*home,depth+(base.width/source.width-depth)*home,
            (a.angle+(b.angle-a.angle)*f)*(1-home),
            .033f*length*sin(PI.toFloat()*step/STEPS).coerceAtLeast(0f)*(1-home),
            (time-3860f)/165f + smooth(step/STEPS)*3f)
    }

    // UV coordinates, amplitude profile and phase lag never change over
    // one plan. Expand sin(phase-lag) once per frame for both optical layers.
    inner class Grid(xPad: Float, yPad: Float) {
        private val coefficients = FloatArray((columns+1)*(rows+1)*4)
        init {
            var n = 0
            for (j in 0..rows) for (i in 0..columns) {
                val x=(i.toFloat()/columns*(1+2*xPad)-xPad-.5f)*source.width
                val y=(j.toFloat()/rows*(1+2*yPad)-yPad-.5f)*source.height
                val u=((.5f-(x*axis.x+y*axis.y)/length-.11f)/.89f).coerceIn(0f,1f)
                coefficients[n++]=x
                coefficients[n++]=y
                coefficients[n++]=u*u*cos(6.535f*u)
                coefficients[n++]=u*u*sin(6.535f*u)
            }
        }
        fun write(frame: Frame, dst: FloatArray) {
            val a=frame.wave*sin(frame.phase)
            val b=frame.wave*cos(frame.phase)
            var n=0
            var k=0
            while (n<coefficients.size) {
                val x=coefficients[n++]
                val y=coefficients[n++]
                val wave=a*coefficients[n++]-b*coefficients[n++]
                val dx=x+normal.x*wave
                val dy=y+normal.y*wave
                dst[k++]=frame.center.x+(frame.c*dx-frame.s*dy)*frame.scale
                dst[k++]=frame.center.y+(frame.s*dx+frame.c*dy)*frame.scale
            }
        }
    }

    // Transverse displacement in the unscaled frame at the tail station.
    fun tailResidual(frame: Frame) = frame.wave*sin(frame.phase-6.535f)

    fun point(uv: Offset, base: Rect, time: Float, register: Float) =
        if (register >= 220f) base.topLeft+Offset(uv.x*base.width,uv.y*base.height)
        else point(uv,frame(base,time,register))

    fun point(uv: Offset, frame: Frame): Offset {
        val x = (uv.x-.5f)*source.width
        val y = (uv.y-.5f)*source.height
        val u = ((.5f-(x*axis.x+y*axis.y)/length-.11f)/.89f).coerceIn(0f,1f)
        val wave = frame.wave*u*u*sin(frame.phase-6.535f*u)
        val dx = x + normal.x*wave
        val dy = y + normal.y*wave
        return frame.center+Offset(frame.c*dx-frame.s*dy,frame.s*dx+frame.c*dy)*frame.scale
    }

    companion object {
        private const val STEPS = 96
        private fun smooth(x: Float): Float {
            val f = x.coerceIn(0f,1f)
            return f*f*(3-2*f)
        }
        private fun angle(v: Offset) = atan2(v.y,v.x)
        private fun delta(a: Float) = atan2(sin(a),cos(a))

        // For an upward head the target lies behind the subject. A cubic
        // with collinear controls has a cusp there. Join a directed circular
        // arc to its forward tangent instead. A radius that cannot fit or
        // finish at a safe angular speed is never rendered.
        private fun returnArc(start: Offset, finish: Offset, axis: Offset, side: Float,
                              radius: Float, duration: Float, bodyLength: Float): ((Float) -> Offset)? {
            val sign = if (side==0f) (if (start.x<finish.x) 1f else -1f) else side
            val center = start+Offset(-axis.y,axis.x)*(sign*radius)
            val target = finish-center
            val dist = target.getDistance()
            if (dist <= radius) return null
            val initial = angle(axis)
            val tangent = angle(target)+sign*asin(radius/dist)
            var sweep = sign*delta(tangent-initial)
            if (sweep < 0f) sweep += 2*PI.toFloat()
            val length = sweep*radius
            val total = length+sqrt(dist*dist-radius*radius)
            // A uniform speed capped by the tightest radius wastes time on the
            // straight exit. Ease up to cruise, then match position and speed at
            // the tangent with a Hermite stop. Both budgets include the lead-in.
            if (total>bodyLength*duration) return null
            val ramp=.10f
            val rate=min(3.48f,max(2f,sweep/(duration*.55f)))
            val arcTime=sweep/rate+ramp/2
            val coast=duration-arcTime
            val exit=total-length
            val velocity=radius*rate
            if (coast<=0f || velocity*coast>2*exit || exit>bodyLength*coast*1.6f) return null
            val vector = Offset(cos(tangent),sin(tangent))
            return { t ->
                val seconds=t*duration
                if (seconds<arcTime) {
                    val elapsed=if(seconds<ramp) seconds*seconds/(2*ramp) else seconds-ramp/2
                    val a=initial+sign*rate*elapsed
                    if (t==0f) start else center+Offset(sin(a),-cos(a))*(sign*radius)
                } else {
                    val f=((seconds-arcTime)/coast).coerceIn(0f,1f)
                    val remaining=exit*(1-smooth(f))-velocity*coast*f*(1-f)*(1-f)
                    finish-vector*remaining
                }
            }
        }

        fun plan(source:Rect,width:Float,titleTop:Float,route:String,handoff:Float):Swim? =
            evaluate(source,width,titleTop,route,handoff,Offset(0f,1f),0f).first

        fun evaluate(source: Rect, width: Float, titleTop: Float, route: String, handoff: Float,
                     forward: Offset, margin: Float): Pair<Swim?,String> {
            if (source.isEmpty || !source.isFinite || width<=0f || handoff<5680f ||
                !forward.x.isFinite() || !forward.y.isFinite() || abs(forward.getDistance()-1f)>.001f) return null to "POSE_INVALID"
            val axis = forward
            val length = abs(axis.x)*source.width + abs(axis.y)*source.height
            val ratio = min(1f,width*.42f/length)
            val start = source.center
            val finish = Offset(width/2,titleTop-width*.08f-(length/2+margin)*ratio)
            val dy = finish.y-start.y
            if (dy < width*.14f || length < .38f*width) return null to "ROUTE_SPACE"
            val side = when (route) {
                "left" -> -1f
                "center" -> 0f
                "right" -> 1f
                else -> return null to "ROUTE_UNKNOWN"
            }
            val duration = (handoff-4050f)/1000f
            var reason = "ROUTE_BOUNDS"
            var firstUnsafe:String?=null
            // Cubic tangent follows the observed head. A zero-slope lateral lobe
            // separates the banks without changing either terminal tangent.
            val reversing = axis.y < -.55f
            val leads=when {
                !reversing -> floatArrayOf(.35f,.24f,.48f,.16f)
                side==0f -> floatArrayOf(.044f)
                else -> floatArrayOf(.11f,.10f,.094f,.085f,.075f,.066f,.062f)
            }
            for (lead in leads) {
                val arcTurn = if (reversing) returnArc(start,finish,axis,side,
                    width*lead,duration,length*ratio) else null
                if (reversing && arcTurn==null) {
                    reason="ROUTE_TURN_RATE"
                    continue
                }
                val control = start+axis*min(width*.37f,dy*lead)
                val approach = finish-Offset(0f,dy*.32f)
                val bend = side*min(width*.13f,dy*.21f)
                fun position(t: Float): Offset {
                    if (arcTurn != null) return arcTurn(t)
                    val v = 1-t
                    return start*(v*v*v)+control*(3*v*v*t)+approach*(3*v*t*t)+finish*(t*t*t)+
                        Offset(16*bend*t*t*v*v,0f)
                }
                val points=Array(STEPS+1) { position(it.toFloat()/STEPS) }
                val arc = FloatArray(STEPS+1)
                for (i in 1..STEPS) arc[i] = arc[i-1]+(points[i]-points[i-1]).getDistance()
                if (arc.last()>length*ratio*duration) {
                    reason="ROUTE_TIME"
                    continue
                }
                // Give tight bends more clock time. The subsequent independent numerical
                // envelope checks still reject every infeasible turn and every swept bound.
                val effort=FloatArray(STEPS+1)
                var prev=angle(axis)
                if (arcTurn==null) for (j in 1..STEPS) {
                    val deltaPos=points[j]-points[j-1]
                    val tangent=angle(deltaPos)
                    val ds=arc[j]-arc[j-1]
                    val turnCost=abs(delta(tangent-prev))*arc.last()/(3.7f*duration)
                    effort[j]=effort[j-1]+hypot(ds,turnCost)
                    prev=tangent
                }
                var k = 1
                val path = Array(STEPS+1) { i ->
                    if (arcTurn!=null) return@Array Pose(points[i],0f)
                    val t = i.toFloat()/STEPS
                    val d = effort.last()*smooth(t)
                    while (k<STEPS && effort[k]<d) k++
                    val f = ((k-1)+(d-effort[k-1])/(effort[k]-effort[k-1]).coerceAtLeast(.00001f))/STEPS
                    Pose(position(f),0f)
                }
                var turn = 0f
                var safe = true
                for (i in 1..STEPS) {
                    val drift = path[i].center-path[i-1].center
                    val heading = angle(drift)
                    val change = delta(heading-angle(axis)-turn)
                    if (drift.getDistance()<.0001f || abs(change)*STEPS>3.7f*duration || cos(change)<.82f) {
                        safe=false
                        reason="ROUTE_TURN_RATE"
                        if (firstUnsafe==null) firstUnsafe="segment=$i angle=$heading rad_s=${abs(change)*STEPS/duration} d=$drift"
                        break
                    }
                    turn += change
                    path[i] = Pose(path[i].center,turn)
                }
                if (!safe) continue
                val plan = Swim(source,axis,ratio,route,handoff,path)
                // Rotated bounding box plus the full analytic tail envelope and
                // material padding bounds all 539 (or denser) mesh vertices.
                for (i in -1..STEPS*2) {
                    val frame = plan.frame(source,if(i<0) 3860f else 3920f+i*duration*500/STEPS,0f)
                    val w = source.width/2+margin
                    val h = source.height/2+margin
                    val rx = (abs(frame.c)*w+abs(frame.s)*h+frame.wave)*frame.scale
                    val ry = (abs(frame.c)*h+abs(frame.s)*w+frame.wave)*frame.scale
                    if (frame.center.x-rx<width*.025f || frame.center.x+rx>width*.975f ||
                        frame.center.y-ry<width*.08f || frame.center.y+ry>titleTop-width*.04f) {
                        reason="ROUTE_BOUNDS"
                        if (firstUnsafe==null) firstUnsafe="halfStep=$i center=${frame.center} angle=${frame.angle} rx=$rx ry=$ry"
                        safe=false
                        break
                    }
                }
                if (safe) return plan to "NONE"
            }
            return null to (firstUnsafe?.let { "$reason first=$it seconds=$duration" } ?: reason)
        }
    }
}

internal object ReturnField {
    fun extent(size: Float) = (size*.5f+2f)*1.415f
    fun coverage(h: Float): Float {
        val t=((h-220f)/32f).coerceIn(0f,1f)
        return 1f-t*t*(3f-2f*t)
    }
}
