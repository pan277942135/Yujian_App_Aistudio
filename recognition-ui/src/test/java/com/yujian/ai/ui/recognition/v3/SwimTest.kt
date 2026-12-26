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

    @Test fun dualEvidenceRotatesWithTheOriginalMask() {
        for (angle in listOf(0.0, .52, 1.57, 2.65, 3.14, -1.57)) {
            val c = kotlin.math.cos(angle)
            val s = kotlin.math.sin(angle)
            val pixels = IntArray(260*260) { i ->
                val x = i%260-130
                val y = i/260-130
                val u = x*c + y*s
                val v = y*c - x*s
                val half = when {
                    u < -76 -> 22.0
                    u < -73 -> 10.0
                    u < -57 -> 10.0 + (u+73)*1.375
                    else -> 32.0
                }
                when {
                    kotlin.math.abs(u)>102 || kotlin.math.abs(v)>half -> 0
                    (u-78)*(u-78)+(v-12)*(v-12)<6.25 -> -0x1000000
                    else -> -0x444445
                }
            }
            val result = SwimEvidence.inspect(BodyProfile(260,260,pixels),pixels)
            val axis = requireNotNull(result.axis) { result.toString() }
            assertTrue(axis.x*c+axis.y*s>.99)
            val noEye = IntArray(pixels.size) { if(pixels[it]<0) -1 else 0 }
            assertNull(SwimEvidence.inspect(BodyProfile(260,260,noEye),noEye).axis)
        }
    }

    @Test fun longPeduncleNeedsAnIntactWaistAndAnIndependentEye() {
        fun inspect(fault: String): SwimEvidence.Decision {
            val smallEye = fault !in setOf("noEye","largeEye","stripe")
            val pixels = IntArray(400*100) { i ->
                val x = i%400
                val y = i/400-50
                val half = when {
                    x < 54 -> 32 - x/3
                    x < 70 -> 14
                    x < 123 -> 14 + (x-70)/2
                    x < 365 -> 40
                    else -> 40 - (x-365)
                }
                val eye = (x-356)*(x-356)+(y+11)*(y+11)
                val axial = (x-356)*(x-356)+y*y
                when {
                    kotlin.math.abs(y)>half -> 0
                    fault=="stripe" && x in 352..360 -> -0x1000000
                    fault=="largeEye" && axial<36 -> -0x1000000
                    fault=="bilateral" && (x-44)*(x-44)+y*y<36 -> -0x1000000
                    fault=="hole" && x in 72..77 && y in -6..6 -> 0
                    fault=="notch" && x in 72..77 && y>4 -> 0
                    fault=="break" && x==75 -> 0
                    fault=="trunk" && x in 170..192 && kotlin.math.abs(y)>14 -> 0
                    smallEye && eye<10 -> -0x1000000
                    else -> -0x444445
                }
            }
            return SwimEvidence.inspect(BodyProfile(400,100,pixels),pixels)
        }
        val normal = inspect("intact")
        assertTrue(normal.toString(), (normal.axis?.x ?: 0f)>.99f)
        assertTrue((inspect("largeEye").axis?.x ?: 0f)>.99f)
        for (fault in listOf("hole","notch","break","trunk","noEye","stripe","bilateral"))
            assertNull(fault,inspect(fault).axis)
    }

    @Test fun headingAndMeshRemainForwardThroughBothHorizontalTurns() {
        val body = Rect(170f,420f,550f,530f)
        for (sign in listOf(-1f,1f)) {
            val axis = Offset(sign,0f)
            val result = Swim.evaluate(body,720f,1150f,"center",7280f,axis,0f)
            val path = requireNotNull(result.first) { result.second }
            var last = body.center
            for (i in 1..96) {
                val pose = path.frame(body,3980f+3170f*i/96,0f)
                val v = pose.center-last
                assertTrue(sign*(pose.c*v.x+pose.s*v.y)>.82f*v.getDistance())
                val a = path.point(Offset(.2f,.3f),pose)
                val b = path.point(Offset(.21f,.3f),pose)-a
                val d = path.point(Offset(.2f,.31f),pose)-a
                assertTrue(b.x*d.y-b.y*d.x>0f)
                last = pose.center
            }
            assertEquals(body.center,path.point(Offset(.5f,.5f),body,7540f,220f))
        }
    }
    @Test fun upwardTurnsNeedTimeAndRemainForward() {
        val src = Rect(295f,360f,425f,800f)
        for (route in listOf("left","right")) {
            val axis = Offset(0f,-1f)
            val result = Swim.evaluate(src,720f,1150f,route,7280f,axis,0f)
            val path = requireNotNull(result.first) { result.second }
            var last = src.center
            for(i in 1..96) {
                val pose = path.frame(src,3980f+3170f*i/96,0f)
                val v = pose.center-last
                assertTrue(pose.s*v.x-pose.c*v.y>.82f*v.getDistance())
                if(i==1) assertTrue(v.y<0f)
                last=pose.center
            }
            assertEquals(360f,last.x,.1f)
            assertNull(Swim.evaluate(src,720f,1150f,route,5680f,axis,0f).first)
        }
    }
}
