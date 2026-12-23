package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class R161RevealTest {
    @Test fun twoDistinctBeatsRequireInkAndStopBeforeHandoff() {
        for ((count, drops) in listOf(0 to 0, 36 to 24, 52 to 35, 64 to 43)) {
            val batch = BloomBatch(167, twoBeats = true)
            fun draw(ms: Int, ready: Boolean = true) =
                batch.sample(ms.toFloat(), count, ready, 210f, 740f, 1f, 98f, 0f, 420f, 28f)
            draw(120, false)
            assertEquals(0, batch.launched)
            for (ms in 0..960) {
                draw(ms)
                if (ms == 200) assertEquals(drops, batch.launched)
                if (ms >= 822 || count == 0) assertEquals(0, batch.visible)
                if (count > 0 && ms in listOf(100, 350, 450, 700, 760)) assertTrue(batch.visible > 0)
                batch.quads.forEachIndexed { slot, pose ->
                    if (pose.alpha > 0) {
                        if (slot / 4 % 3 == 2) assertTrue(ms in 350..821)
                        else assertTrue(ms in 0..442)
                    }
                }
            }
            assertEquals(830f, batch.duration, 0f)
            assertEquals(count, batch.launched)
            assertEquals(count * 3, batch.split)
            assertEquals(0, batch.duplicates)
        }
    }
}
