package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToLong

// Port into recognition-ui JVM tests. This is a new regression specification.
// Expected to expose catch-up on the pinned R27 code. Never ship it as an app class.
class ClockRecoveryTest {
    @Test fun normalFramesAfterOneStallMustNotCompressTheNextAction() {
        for (trigger in listOf(4810L,5613L,7030L))
        for (gap in listOf(500L,1800L))
        for (hz in listOf(30,60,90,120))
        for (mode in listOf("NO_CALLBACK","NOT_SUBMITTED")) {
            val c = FlowClock(0L,7800)
            val first = mutableMapOf<Long,Long>()
            var now = 0L
            var injected = false
            var i = 0
            val period = 1000.0/hz
            while (c.position < 7800 && i < 3000) {
                val dt = ((i+1)*period).roundToLong() - (i*period).roundToLong()
                i++
                if (!injected && c.position >= trigger) {
                    injected = true
                    now += gap
                    if (mode == "NOT_SUBMITTED") {
                        val prior = c.position
                        val frozen = c.advance(now,false)
                        assertTrue(frozen == prior)
                        now += dt
                    }
                } else now += dt
                val p = c.advance(now,true)
                if (p !in first) first[p]=now
            }
            val label = "at=$trigger gap=$gap hz=$hz mode=$mode"
            assertTrue(label,injected && c.position==7800L)
            for ((start,end) in listOf(5048L to 5613L,5690L to 6010L,6010L to 6450L,
                6450L to 7030L,6720L to 7140L,7280L to 7800L)) {
                if (trigger>=start) continue
                val wall = first.getValue(end)-first.getValue(start)
                assertTrue("$label $start..$end wall=$wall",wall+period>=(end-start)*.90)
            }
        }
    }
}
