package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class MotionWindowTest {
    @Test fun bestAvailableOnceInEveryCompletionOrder() {
        fun orders(ids:List<Int>):List<List<Int>> = if(ids.isEmpty()) listOf(emptyList())
            else ids.flatMap { i -> orders(ids-i).map { listOf(i)+it } }
        for (order in orders(listOf(1,2,3,4))) for (n in 1..4) {
            val gate=LayerWindow()
            val seen=mutableListOf<Int>()
            for (i in order.take(n)) gate.stage(100,true,i) { seen.add(i) }
            gate.start(true)
            assertFalse(gate.stage(101,true,1) { fail() })
            gate.start(true)
            assertEquals(listOf(order.take(n).min()),seen)
        }
    }

    @Test fun invalidEnhancementAndRetiredViewportCannotReplaceTheBase() {
        for (active in listOf(true,false)) {
            val gate=LayerWindow()
            var drawn=false
            assertTrue(gate.stage(0,true,4) { drawn=true })
            assertFalse(gate.stage(1,false,1) { fail() })
            if(!active) gate.close()
            gate.start(true)
            assertEquals(active,drawn)
        }
    }
}
