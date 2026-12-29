package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class MotionIsolationTest {
    private val w=120
    private val h=80
    private val base=IntArray(w*h) { i -> if(i/w in 10..68) 0xff567a82.toInt() else 0 }

    @Test fun exclusionAndBreaksRetainOnlyOneContinuousBodyWithoutChangingM0() {
        val raw=base.clone()
        val blocked=BooleanArray(raw.size) { i -> i%w==35 || i==w*20+74 }
        val safe=MotionIsolation.select(raw,raw,w,h,blocked,null)
        assertArrayEquals(base,raw)
        assertTrue(safe.indices.none { (it%w<=35 || blocked[it]) && safe[it]!=0 })
        assertEquals(base[w*23+100],safe[w*23+100])
        assertTrue(VisibleSupport.inspect(safe,w,h,blocked).independent)
        val noSupport=MotionIsolation.select(raw,raw,w,h,BooleanArray(raw.size){true},null)
        assertFalse(VisibleSupport.inspect(noSupport,w,h,blocked).independent)
    }

    @Test fun obliqueBrightFilamentCrossingTheBoundaryIsNotAThinFin() {
        val raw=base.clone()
        val source=IntArray(w*h) { 0xff485566.toInt() }
        for(y in 0 until h) {
            val i=y*w+12+y/3
            source[i]=0xffdbfffb.toInt()
            if(raw[i]<0) raw[i]=source[i]
        }
        val blocked=BooleanArray(raw.size)
        val safe=MotionIsolation.select(raw,source,w,h,blocked,null)
        assertTrue((10..68).all { safe[it*w+12+it/3]==0 })
        assertEquals(base[40*w+75],safe[40*w+75])
        val fin=base.clone()
        for(x in 0 until 32) fin[6*w+x]=0xffdbfffb.toInt()
        for(y in 7..9) fin[y*w+31]=0xffdbfffb.toInt()
        assertArrayEquals(fin,MotionIsolation.select(fin,fin,w,h,BooleanArray(w*h),null))
    }

    @Test fun warmInternalFinDoesNotBecomeAnExteriorContact() {
        val raw=base.clone()
        for(x in 20..55) for(y in 24..49) raw[y*w+x]=0xff86554a.toInt()
        assertArrayEquals(raw,MotionIsolation.select(raw,raw,w,h,BooleanArray(raw.size),null))
    }
}
