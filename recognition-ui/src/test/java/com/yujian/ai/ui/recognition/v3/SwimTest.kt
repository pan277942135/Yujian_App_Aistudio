package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class SwimTest {
    @Test fun clocksKeepRealHandoffAndWetEndpoints() {
        for (duration in listOf(6200,7000,7800,8600)) {
            val c = FishScanRevealController()
            c.start(1000)
            c.lockComparisonClock(duration)
            c.onClassifierReady(1100)
            c.onMaskReady(1300)
            c.onResultPrepared(1300)
            assertEquals(duration.toLong(),c.timeline.sToOrderBudgetMs)
            assertEquals(1300L+duration-520,c.hAtMs)
            val h=duration-520f
            assertEquals(1f,RealmSpec.wet(h,h),.00001f)
            assertEquals(0f,RealmSpec.wet(h+520f,h),.00001f)
        }
    }
    @Test fun distinctPathsAndContinuousPositiveMesh() {
        val body = Rect(318f,360f,402f,740f)
        val home = Rect(290f,240f,430f,620f)
        val middle = mutableSetOf<Float>()
        for (route in listOf("left","center","right")) {
            val path = requireNotNull(Swim.plan(body,720f,1150f,route,5680f))
            middle.add(path.point(Offset(.5f,.5f),body,4700f,0f).x)
            assertEquals(body.topLeft,path.point(Offset.Zero,body,3860f,0f))
            val end=path.point(Offset.Zero,home,5900f,220f)
            assertEquals(home.left,end.x,.0001f)
            assertEquals(home.top,end.y,.0001f)
            var last=0f
            for (i in 0..120) {
                val t=3860f+1820f*i/120
                val tip=path.point(Offset(.5f,1f),body,t,0f)
                val center=path.point(Offset(.5f,.5f),body,t,0f)
                assertTrue(center.y>=last-.001f)
                last=center.y
                assertTrue(tip.y>center.y)
                for (row in 0..48) {
                    val a=path.point(Offset(0f,row/48f),body,t,0f)
                    val b=path.point(Offset(1f,row/48f),body,t,0f)
                    assertTrue(a.x < b.x && a.x>=0 && b.x<=720)
                }
            }
        }
        assertEquals(3,middle.size)
        assertNull(Swim.plan(body,720f,730f,"center",5680f))
    }
    @Test fun silhouetteAloneNeverAuthorizesMotion() {
        val plain=IntArray(60*180){0xff908877.toInt()}
        assertEquals(0,SwimEvidence.direction(BodyProfile(60,180,plain),plain))
    }
}
