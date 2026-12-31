package com.yujian.ai.ui.recognition.v3

import kotlin.math.*

// The central trunk can look narrow even for a deep fish with a tapered silhouette.
// Only a confirmed profile overrides geometry. This does not supply direction or pixels.
internal fun swimSlender(id:String,measured:Boolean)=when(id) {
    "mandarin_fish" -> false
    "grass_carp" -> true
    else -> measured
}

// In unmirrored route space the nose points left. Finish a tailward
// recenter before the shrinking body enters the first broadside window.
// Rotation, apparent length, depth and the patrol clock retain their easing.
internal fun approachPosition(page:SwimPage,startX:Double,x:Double,k:Double):Double =
    if(page!=SwimPage.REVEAL && x>startX) 1-(1-k)*(1-k) else k

internal fun broadsideFit(span:Double,visible:Double,projected:Double,long:Boolean,
                           blend:Double,seconds:Double):Double {
    val target=if(long) .405 else .363
    val deficit=(target*420/(projected.coerceAtLeast(.8)*visible)-span).coerceIn(0.0,.165*span)
    return pondEase(.76,1.0,blend)*(1-pondEase(1.2,2.4,seconds))*deficit
}

/** A single affine map for the whole band. Leave the top controls and the title clear. */
internal data class SwimViewport(val card:Double,val full:Double) {
    private fun factor(d:Double)=min(1.0,card/400.0)*(1-.15*d)
    private fun center(d:Double)=min(229.0,card*.49)*(1-d)+min(445.0,full*.51)*d
    fun y(y:Double,d:Double)=center(d)+(y-226-184*d)*factor(d)*min(1.0,full/640)
    fun inverse(y:Double,d:Double)=226+184*d+(y-center(d))/(factor(d)*min(1.0,full/640))
}

internal class SwimDriver(private val page:SwimPage,scene:String) {
    private val entrySpine=PondSpine()
    private var previous:PondPose?=null
    private var departure:PondPose?=null
    private var sequence=0L
    private var yaw=0.0
    private val site=when(scene) { "r262_lotus" -> 7.0; "r262_reeds" -> -3.0; else -> 0.0 }

    fun next(key:Long,revision:Int,rig:SwimRig,start:PondStart,time:PondTime,view:SwimViewport,
             width:Int,height:Int,call:PondCall?,touch:SwimRouteR2.Touch?,
             lead:Double=0.0):PondFrame {
        val d=time.depth
        val now=(time.ms-890)/1000
        val t=now+lead
        val s=max(0.0,t-POND_APPROACH_SECONDS)
        val k=pondIntro(t)
        val home=time.returnMs
        val canonical=SwimRouteR2.pose(page,rig.slender,s,d,site,touch)
        val earlier=SwimRouteR2.pose(page,rig.slender,s-.06,d,site,touch)
        // GL integrates positive sin(a) along the spine; design depth uses negative sin.
        val a=-canonical.yaw
        val heading=yaw+atan2(sin(a-yaw),cos(a-yaw))
        val delta=a+earlier.yaw
        val rate=(atan2(sin(delta),cos(delta))/.06).coerceIn(-3.8,3.8)
        val near=canonical.near
        val length=if(rig.slender) .302+.121*near else .293+.094*near
        val h=view.card+(view.full-view.card)*d
        val requested=420*length*(1+.021*d)/rig.visible
        val limit=.75*h/max(.45,rig.body.aspect+.32)
        val span=min(requested,limit)
        val x=canonical.x*420/393
        val y=view.y(canonical.y,d)
        val position=approachPosition(page,start.x,x,k)
        val initial=PondPose(start.x+(x-start.x)*position,start.y+(y-start.y)*position,
            start.length+(span-start.length)*k,heading*k,1-near,canonical.wave,rate*k,
            canonical.pitch*k,canonical.speed,-rate*.054*k,canonical.swing*k,
            (.19+.08*abs(sin(a)))*k,if(rig.slender) .52 else .44)
        // The first broadside is oblique. Fit its actual projected axial span,
        // then release compensation before the first dive. Never inflate a turn.
        val live=if(page==SwimPage.RESULT && s<2.4) {
            entrySpine.update(initial,k)
            val nose=entrySpine.joints.first()
            val tail=entrySpine.joints.last()
            val projected=hypot(tail.x-nose.x,(tail.y-nose.y)*cos(initial.tilt)+
                (tail.z-nose.z)*sin(initial.tilt))
            val extra=broadsideFit(span,rig.visible,projected,rig.slender,k,s)
            initial.copy(w=initial.w+min(extra,limit-span))
        } else initial
        if(home==null && lead==0.0) departure=null
        val p=if(home==null) live else {
            val origin=departure ?: previous ?: live
            departure=origin
            origin.home(start,home)
        }
        // Sampling ahead for the first texture must not advance the live trajectory.
        if(lead==0.0) {
            previous=p
            yaw=heading
            sequence++
        }
        val phase=s%page.period
        fun glint(at:Double)=exp(-((phase-at)/.49).pow(2))
        val flash=if(page==SwimPage.DETAIL) glint(13.52)+.58*glint(24.58)+
            (touch?.let { .38*exp(-((s-it.at-1.56)/.43).pow(2))*canonical.reach } ?: 0.0)
            else glint(2.05)+.42*glint(13.03)
        return PondFrame(start,key,sequence,revision,p,k*(1-pondEase(0.0,900.0,home ?: 0.0)),t,d,home,
            flash,call,h.toFloat(),view.full.toFloat(),width,height,now)
    }
}
