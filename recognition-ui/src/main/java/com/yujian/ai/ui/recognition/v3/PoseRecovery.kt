package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Per-adopted-layer state. A frame is chosen once, before shadow, colour or light.
 * Retries always use the current S, without starting a new trip from the photo. */
internal class PoseRecovery(private val waterWidth:Float=0f) {
    @Volatile var mode="TRACKING"
        private set
    var longestHold=0f
        private set
    var attenuated=0
        private set
    val static get()=mode=="STATIC"
    val inPlace get()=mode=="IN_PLACE"
    var limited = 0
        private set
    var firstReject: String? = null
        private set
    private var fixed:Swim.Frame?=null
    private var fixedAt=0f
    private var heldAt=Float.NaN
    private var lastTime=Float.NaN
    private var lastChange=-1L
    private var lastCallback=-1L
    private var gain=1f

    fun choose(time:Float, now:Long, requested:Swim.Frame, prior:Swim.Frame?, heading:Offset?,
               bend:Float=requested.wave, safe:(Swim.Frame)->Boolean):Swim.Frame? {
        if (prior!=null && time==lastTime) return prior.takeIf(safe)
        lastTime=time
        // A rejected mesh consumed its slot. Do not spend the skipped slots on re-entry.
        val callbackStep=if (lastCallback<0) 0L else (now-lastCallback).coerceIn(0L,48L)
        lastCallback=now
        val step=if (lastChange<0) 0L else (now-lastChange).coerceIn(0L,48L)
        // A stop in FlowClock can repay logical time on the very next submission.
        // Consume only the angle physically available since the last adopted pose.
        val limit = step * .00371f
        val delta = requested.angle - (prior?.angle ?: requested.angle)
        val turn = atan2(sin(delta), cos(delta))
        val capped = prior != null && abs(turn) > limit + .0001f
        val rotated = if (prior != null && capped) {
            limited++
            Swim.Frame(requested.center, requested.scale, prior.angle + turn.coerceIn(-limit,limit),
                requested.wave, requested.phase)
        } else requested
        val target = if (waterWidth>0f && prior!=null && !heldAt.isNaN()) {
            // Rejoin the live phase with a bounded displacement, including after a long stall.
            val gap=rotated.center-prior.center
            val allowance=waterWidth*.00032f*callbackStep
            val k=(allowance/gap.getDistance().coerceAtLeast(.001f)).coerceAtMost(1f)
            Swim.Frame(prior.center+gap*k,prior.scale+(rotated.scale-prior.scale)*k,
                rotated.angle,rotated.wave,rotated.phase)
        } else rotated
        val advance = if (prior==null) Offset.Zero else target.center-prior.center
        val direction = heading?.let { Offset(it.x*target.c-it.y*target.s,it.x*target.s+it.y*target.c) }
        val forward = time<=4720f || direction==null || advance.getDistance()<=.0001f ||
            Swim.forward(advance,direction)
        if (fixed==null && forward) {
            var amplitude=(gain+.25f).coerceAtMost(1f)
            while (true) {
                val frame=if (amplitude==1f) target else target.amplitude(amplitude)
                // A zeroed wave at cruise cannot be accepted indefinitely.
                // Recover around the last safe transform if no bend fits.
                if (amplitude==0f && prior!=null && requested.wave>0f) break
                if (safe(frame)) {
                    gain=amplitude
                    if (amplitude<1f) attenuated++
                    mode=if (amplitude<1f) "ATTENUATED" else "TRACKING"
                    if (target===rotated || (rotated.center-target.center).getDistance()<.01f)
                        heldAt=Float.NaN
                    lastChange=now
                    return frame
                }
                if (amplitude==0f) break
                amplitude=if (amplitude<=.25f) 0f else amplitude*.5f
            }
        }
        if (firstReject == null) firstReject = if (forward) "UNSAFE_MESH" else "BACKWARDS"
        if (prior==null) return null
        if (heldAt.isNaN()) heldAt=time
        val age=time-heldAt
        if (fixed==null) longestHold=max(longestHold,age)
        if (waterWidth>0f) {
            if (age>=50f && forward) {
                // Keep moving on a valid rigid mesh if only the local deformation failed.
                for (part in floatArrayOf(1f,.5f,.25f)) {
                    val rigid=Swim.Frame(prior.center+advance*part,
                        prior.scale+(target.scale-prior.scale)*part,target.angle,0f,target.phase)
                    if (safe(rigid)) {
                        gain=0f
                        lastChange=now
                        mode=if (age<120f) "ATTENUATED" else "GLIDE"
                        return rigid
                    }
                }
            }
            mode="REUSE"
            return prior.takeIf(safe)
        }
        if (fixed==null && age<120f && safe(prior)) {
            mode="REUSE"
            return prior
        }
        // Hold only the rigid transform. Continue the wave here, never rejoin
        // a later scheduled position or teleport to the start of another route.
        val base=fixed ?: prior.also { fixed=it; fixedAt=time }
        val ramp=((time-fixedAt)/220f).coerceIn(0f,1f)
        var size=base.wave+(bend-base.wave)*ramp
        val phase=base.phase+(time-fixedAt)/175f
        repeat(6) {
            val pose=Swim.Frame(base.center,base.scale,base.angle,size,phase)
            if (size>0f && safe(pose)) {
                mode="IN_PLACE"
                return pose
            }
            size*=.5f
        }
        mode="STATIC"
        longestHold=max(longestHold,age)
        return prior.takeIf(safe)
    }
}
