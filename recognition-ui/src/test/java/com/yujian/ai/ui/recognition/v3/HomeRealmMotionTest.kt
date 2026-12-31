package com.yujian.ai.ui.recognition.v3

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.*

class HomeRealmMotionTest {
    @Test fun endpointsAndOverrun() {
        val first=RealmMotion.leap(850f,4.8f)
        assertEquals(204.733f,first.x,.002f)
        assertEquals(427.113f,first.y,.002f)
        assertEquals(348.407f,first.w,.002f)
        assertEquals(4.421f,first.angle,.002f)
        assertEquals(-.028881f,first.yaw,.0001f)
        assertEquals(RealmMotion.patrol(850f,5.152f-4.8f),RealmMotion.leap(850f,5.152f))
        for(t in listOf(1.29f,4.8f)){
            val before=RealmMotion.leap(850f,t-.001f)
            val after=RealmMotion.leap(850f,t)
            assertTrue(abs(before.y-after.y)<.3f && abs(before.phase-after.phase)<.02f)
        }
    }
    @Test fun fourSignedRootsAndUnbracketed() {
        for((i,q) in listOf(1.765f,2.075f,2.773f,3.08f).withIndex()){
            assertEquals(q,RealmMotion.crossing(i){(it-q)*(if(i<2)-1 else 1)}!!,.001f)
            assertNull(RealmMotion.crossing(i){1f})
        }
    }
    @Test fun fullPatrol() {
        var previous=1f
        var turns=0
        for(i in 0..1080) {
            val pose=RealmMotion.patrol(850f,i/60f)
            val d=cos(pose.yaw)
            if(previous*d<0) turns++
            previous=d
            assertTrue(pose.x in 130f..263f && pose.w in 200f..350f)
        }
        assertEquals(2,turns)
    }
    @Test fun entryContinuesAndAnglesTakeShortestArc(){
        val p=RealmMotion.leap(850f,4.8f)
        for(style in SwimStyle.entries){
            assertEquals(p,RealmSchool.hero(850f,style,0f,1f,true))
            val first=RealmSchool.hero(850f,style,.0167f,1f,true)
            assertTrue(abs(p.w-first.w)<1f)
            val turn=RealmSchool.blend(first.copy(yaw=3.1f),first.copy(yaw=-3.1f),.5f)
            assertEquals(PI.toFloat(),turn.yaw,.001f)
            val solo=RealmSchool.hero(850f,style,2f,0f)
            val group=RealmSchool.hero(850f,style,2f,1f)
            assertEquals(.793f,group.w/solo.w,.0001f)
        }
    }
    @Test fun delayedEscapeAndReturnToMovingOrbit(){
        for(slot in 0..3) {
            val ev=RealmWave(2.8f,138f,299f)
            fun sample(t:Float,w:RealmWave?)=RealmSchool.companion(850f,SwimStyle.Grass,slot,t,w)
            assertEquals(sample(ev.time,null),sample(ev.time,ev))
            assertEquals(0f,sample(2.82f,ev).flight,0f)
            assertTrue(sample(3.4f,ev).flight>.1f)
            val a=sample(7f,ev)
            val b=sample(7f,null)
            assertEquals(a.x,b.x,.001f)
            assertEquals(a.y,b.y,.001f)
            assertEquals(sin(a.phase),sin(b.phase),.0001f)
        }
    }

    @Test fun transferStartsAtPhotographedAnchorsAndEndsBeforeFirstContact(){
        assertFalse(RealmMotion.ownsBackImage(.359f))
        assertTrue(RealmMotion.ownsBackImage(.36f))
        assertEquals(1f,RealmMotion.photoFocus(.36f),0f)
        assertEquals(0f,RealmMotion.photoFocus(1.29f),.00001f)
        assertEquals(0f,RealmMotion.photoFocus(1.48f),0f)
    }
}
