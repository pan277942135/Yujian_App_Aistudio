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
}
