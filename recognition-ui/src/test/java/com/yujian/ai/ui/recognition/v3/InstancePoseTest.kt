package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class InstancePoseTest {
    @Test fun noLandmarksNoHeading() {
        assertFalse(InstancePose.solve(IntArray(256*256),256).known)
        for(angle in listOf(0.0,PI/4,PI/2)){
            val p=IntArray(256*256){i->
                val x=i%256-127.5
                val y=i/256-127.5
                if(abs(x*cos(angle)+y*sin(angle))<91 && abs(y*cos(angle)-x*sin(angle))<29) -1 else 0
            }
            assertFalse(InstancePose.solve(p,256).known)
        }
    }

    @Test fun oppositeHeadsAndOnlyBackConflictAreSeparate() {
        val prior=SwimEvidence.Decision(Offset(1f,0f),"raw","")
        val right=InstancePose.Vote("R1",1.0,0.0,1)
        assertNull(PhotoPose.fuse(prior,0f,null,right.copy(hx=-1.0),false).head)
        val only=PhotoPose.fuse(prior,0f,null,right.copy(side=-1),false)
        assertNotNull(only.head)
        assertNull(only.turn)
        assertNull(PhotoPose.fuse(prior.copy(reason="TAIL_CONFLICT"),0f,null,right,false).head)
        for(i in 0..7) for(side in listOf(-1,1)) {
            val a=i*PI/4
            val vote=right.copy(hx=cos(a),hy=sin(a),side=side)
            val fused=PhotoPose.fuse(null,null,null,vote,false)
            assertEquals(side.toDouble(),cos(a+requireNotNull(fused.turn)),.0001)
            assertEquals(0.0,sin(a+requireNotNull(fused.turn)),.0001)
        }
    }

    @Test fun overlappingBoxesCompeteAtTheEdgeAndNeverShareAPixel() {
        val w=160
        val h=200
        val left=NormalizedFishBox(.05f,.1f,.63f,.9f)
        val right=NormalizedFishBox(.35f,.1f,.96f,.9f)
        val rgb=IntArray(w*h){i->if(i%w<85+round(4*sin(i/w*.05)).toInt()) -1 else 0xff303030.toInt()}
        val original=rgb.clone()
        val a=InstanceOwnership.classify(rgb,w,h,left,listOf(right,right,left))!!
        val b=InstanceOwnership.classify(rgb,w,h,right,listOf(left))!!
        assertTrue(a.labels.indices.all{a.labels[it].toInt()==-b.labels[it].toInt()})
        assertEquals(1,a.owner(.51f,.15f))
        assertEquals(-1,a.owner(.60f,.5f))
        assertEquals(0,a.owner(-.1f,.1f))
        assertNull(InstanceOwnership.classify(rgb,w,h,left,listOf(right)){true})
        assertArrayEquals(original,rgb)
    }

    @Test fun freshDeliverySurvivesUntilReplacedOrCancelled() {
        val owner = ScanOwner("session", "test-08", "image", "digest", 1)
        val handoff = FishScanResultHandoff
        try {
            val old = handoff.register(owner)
            handoff.clearAttempt(owner.attempt)
            val current = handoff.register(owner)
            assertFalse(handoff.isCurrent(owner, old))
            assertFalse(handoff.isCurrent(owner.copy(version = 2), current))
            assertTrue(handoff.isCurrent(owner, current))
            handoff.clearAttempt(owner.attempt)
            assertFalse(handoff.isCurrent(owner, current))
        } finally {
            handoff.clearAttempt(owner.attempt)
        }
    }

    @Test fun nearViewIsEstablishedBeforePatrolAndMovesForward() {
        for (aspect in listOf(.25, .5)) {
            val swim = PondSwim(aspect)
            val start = PondStart(210.0, 210.0, 380.0)
            val a = swim.sample(1.05, 0.0, start, false, null)
            assertTrue(if (aspect < .32) (a.w / 420) in 0.38..0.44 else (a.w / 420) in 0.34..0.40)
            val b = swim.sample(5.05, 0.0, start, false, null)
            assertTrue(a.x - b.x >= 420 * .20)
        }
    }

    @Test fun patrolIsBoundedOnShortAndNormalCards() {
        for(aspect in listOf(.25,.5)) for(height in listOf(180.0,420.0,720.0)){
            val swim=PondSwim(aspect)
            val start=PondStart(210.0,height/2,270.0)
            for(i in 0..1600){
                val t=i*.01
                val p=swim.sample(t,0.0,start,false,null).inViewport(height,aspect,pondIntro(t))
                if(t>=POND_APPROACH_SECONDS){
                    assertTrue(p.x-p.w*.5>0 && p.x+p.w*.5<420)
                    assertTrue(p.y-p.w*aspect*.5>0 && p.y+p.w*aspect*.5<height)
                }
            }
        }
    }

    @Test fun dorsalRebinKeepsHeadOnlySafeWhenSkinAndBackDisagree() {
        val headOnly=InstancePose.Vote("R1",0.0,-1.0,side=0,skin=0,fan=-1)
        assertTrue(headOnly.known)
        assertNull(headOnly.turn)
        val fused=PhotoPose.fuse(null,null,null,headOnly,false)
        assertNotNull(fused.head)
        assertNull(fused.turn)
        val rebinned=InstancePose.Vote("REBIN_DORSAL",0.0,-1.0,side=1,skin=-1,fan=-1)
        val resolved=PhotoPose.fuse(null,null,null,rebinned,false)
        assertNotNull(resolved.head)
        assertEquals(PI/2,requireNotNull(resolved.turn).toDouble(),1e-4)
        val backConflict=InstancePose.Vote("BACK_CONFLICT",0.0,-1.0,side=0,skin=1,fan=-1)
        assertNull(PhotoPose.fuse(null,null,null,backConflict,false).turn)
    }
}
