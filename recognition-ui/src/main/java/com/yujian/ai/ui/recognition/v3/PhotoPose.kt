package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import kotlin.math.*

/** Separate presentation decision. No vote here can authorize a pixel or change a raw verdict. */
internal data class PhotoPose(val head:Offset?, val turn:Float?, val reason:String) {
    val direction get()=SwimEvidence.Decision(head,reason,"photo-v1")

    companion object {
        fun sample(pixels:IntArray,w:Int,h:Int,expired:()->Boolean):InstancePose.Vote {
            val n=min(384,max(w,h)+12)
            val scale=(n-8).toDouble()/max(w,h)
            val raster=IntArray(n*n)
            for(y in 0 until n) {
                val v=floor((y+.5-n*.5)/scale+h*.5).toInt()
                if(v !in 0 until h) continue
                for(x in 0 until n) {
                    val u=floor((x+.5-n*.5)/scale+w*.5).toInt()
                    if(u in 0 until w) raster[y*n+x]=pixels[v*w+u]
                }
            }
            return InstancePose.solve(raster,n,expired)
        }

        fun fuse(raw:SwimEvidence.Decision?,angle:Float?,retry:MotionHeading.Travel?,
                 vote:InstancePose.Vote,backConflict:Boolean):PhotoPose {
            val summary="R1/${raw?.reason}/${retry?.source}/${vote.reason}"
            if(raw?.conflict==true || raw?.reason=="POSE_CURVED" || vote.conflict)
                return PhotoPose(null,null,"$summary/VETO")
            val prior=raw?.axis ?: retry?.head
            val fresh=if(vote.known) Offset(vote.hx.toFloat(),vote.hy.toFloat()) else null
            if(prior!=null && fresh!=null && prior.x*fresh.x+prior.y*fresh.y<.65f)
                return PhotoPose(null,null,"$summary/HEAD_CONFLICT")
            val h=prior ?: fresh ?: return PhotoPose(null,null,summary)
            val previous=angle ?: retry?.turn
            val measured=vote.turn?.toFloat()
            if(backConflict || vote.reason=="BACK_CONFLICT" ||
                (previous!=null && measured!=null && cos(previous-measured)<0))
                return PhotoPose(h,null,"$summary/BACK_VETO")
            return PhotoPose(h,previous ?: if(measured!=null) DorsalVote.turn(h,-vote.side) else null,summary)
        }
    }
}
