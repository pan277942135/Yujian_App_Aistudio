package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ui.recognition.v3.Shutter06Motion as M
import org.junit.Assert.*
import org.junit.Test

class Shutter06MotionTest {
    @Test fun phaseAndWater() {
        assertEquals(1.039f,M.scale(760f,0f),.00001f)
        assertEquals(.961f,M.scale(1960f,0f),.00001f)
        assertEquals(.952f,M.scale(12f,4275f),.00001f)
        assertEquals(1.052f,M.scale(500f,4465f),.00001f)
        val r=FloatArray(4)
        val a=FloatArray(4)
        M.waves(0f,-1f,r,a)
        val first=r[0]
        M.waves(2710f,-1f,r,a)
        assertEquals(first,r[1],.0001f)
        M.waves(0f,4500f,r,a)
        val action=r[2]
        assertEquals(0f,a[3],0f)
        M.waves(0f,4690f,r,a)
        assertEquals(action,r[3],.0001f)
        assertEquals(0f,a[0]+a[1],0f)
    }
    @Test fun noReissueOrEarlyDisappearance() {
        assertTrue(M.rim(4410f)>0 && M.core(4590f)==1f)
        assertEquals(0f,M.core(4926f),0f)
        assertEquals(0f,M.focus(4975f),0f)
        assertEquals(360f,M.ink(5430f,true),0f)
        assertTrue(M.ink(5429f,true)<360)
        assertEquals(114f,M.ink(5216f,true),0f)
        assertTrue(M.after(5761f)>0)
        assertEquals(0f,M.after(6140f),0f)
        assertFalse(M.active(null,false,false,false))
        assertFalse(M.active(5045f,false,true,false))
        assertFalse(M.active(5045f,false,false,true))
        assertTrue(M.active(null,true,false,false))
        assertEquals(0f,M.age(-1,4395f),0f)
        assertEquals(0f,M.age(1,4515f),0f)
        assertEquals(listOf(86,76,56),(0..2).map { b -> Shutter06Foil.all.count { it.batch==b } })
    }
    @Test fun oneOffsetOnly() {
        for(duration in listOf(6200,7000,7800,8600)) {
            val c=FishScanRevealController()
            c.lockComparisonClock(duration)
            c.start(100)
            assertNull(c.frame(100).revealMs)
            c.onMaskReady(110)
            c.onClassifierReady(110)
            for(t in listOf(4090,4395,4410,4515,5430,5680,6140,6200)) {
                val f=c.frame(c.sAtMs+duration-6200+t)
                assertEquals(t.toFloat(),f.revealMs!!,0f)
                assertEquals(t<4410,f.shutterVisible)
            }
        }
    }
    @Test fun arcAndRefit() {
        val samples=floatArrayOf(.0624f,.1974f,.417f,.7309f,1f)
        samples.forEachIndexed { i,r -> assertEquals(r,M.distance((i+1)*.2f),.0002f) }
        for(side in listOf(-1,1)) {
            val path=Shutter06Route(side)
            path.update(Offset(76f*side,-60f),1f,1f)
            var last=path.point(0f)
            var arc=0f
            var maxX=0f
            for(i in 1..100) {
                val p=path.point(M.distance(i/100f)*path.length)
                maxX=maxOf(p.x*side,maxX)
                arc+=(p-last).getDistance()
                last=p
            }
            assertTrue(maxX>208)
            assertEquals(1f,arc/path.length,.005f)
            path.update(Offset(40f*side,-35f),.64f,.78f)
            assertEquals(40f*side,path.point(path.length).x,.001f)
        }
    }
}
