package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class GripSeamTest {
    @Test fun aColourSeamCannotCarryAWholeWarmJawWithTheGrip() {
        val w=160
        val h=128
        fun sample(contrast:Boolean)=IntArray(w*h) { i ->
            val x=i%w
            val y=i/w
            when {
                x in 44..87 && y>=50 -> 0xffc99b84.toInt()
                x in 88..113 && y in 46..65 -> if(contrast) 0xff8f6253.toInt() else 0xffc99b84.toInt()
                y in 12..75 -> 0xff586f84.toInt()
                else -> 0
            }
        }
        for(contrast in listOf(false,true)) for(mirror in listOf(false,true)) {
            val orig=sample(contrast)
            fun at(x:Int,y:Int)=if(mirror) y*w+(w-1-x) else y*w+x
            val raw=IntArray(orig.size) { orig[at(it%w,it/w)] }
            val excluded=BooleanArray(raw.size)
            excluded[at(104,52)]=true
            val safe=MotionIsolation.select(raw,raw,w,h,excluded,null,MotionIsolation.BOTTOM)
            for(y in 50 until h) for(x in 44..87) assertEquals(0,safe[at(x,y)])
            assertEquals(0,safe[at(104,52)])
            assertTrue(excluded[at(104,52)])
            assertEquals(if(contrast) raw[at(108,58)] else 0,safe[at(108,58)])
            assertEquals(raw[at(25,36)],safe[at(25,36)])
            assertTrue(VisibleSupport.inspect(safe,w,h,excluded).independent)
        }
    }
}
