package com.yujian.ai.ui.home.aquaglass

import kotlin.math.abs
import kotlin.math.sign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeR3MotionTest {
    @Test fun reverseSaveUsesSubmittedScreenExitThroughLift() {
        // R040 displayed coordinates, normalized to a 393-unit viewport.
        val samples = listOf(.36f to 224.44972f, .43333f to 224.17822f,
            .63333f to 221.04523f, .98333f to 200.24345f, 1.21666f to 175.25346f,
            1.56666f to 142.77164f, 1.66666f to 142.54617f, 1.91666f to 154.32057f)
        for (right in listOf(true, false)) {
            fun axis(x: Float) = if (right) x else 393f - x
            val start = axis(samples.first().second)
            val screen = samples.map { (time, x) -> axis(entryScreenX(time, axis(x), start, right)) }
            assertEquals(samples.first().second, screen.first(), .001f)
            assertTrue(screen.zipWithNext().all { (a, b) -> b >= a - .001f })
            for (time in listOf(3.42f, 4.799f, 4.8f, 4.817f)) {
                assertEquals(146f, entryScreenX(time, 146f, start, right), 0f)
            }
            assertEquals(axis(265f), entryScreenX(1.7f, axis(265f), start, right), .001f)
        }
    }

    @Test fun bubblesRiseTogetherAndRecycleOnlyOutsideTheVisiblePass() {
        val sizes = listOf(320 to 713, 390 to 844, 844 to 1864, 868 to 1920, 1080 to 2400, 768 to 1024, 1440 to 900)
        for ((w, h) in sizes) {
            val lastY = FloatArray(20) { -1f }
            val lastFrame = IntArray(20) { -1 }
            var frame = 0
            var count = 0
            var resets = 0
            val sink = HomeR3Motion.Sink { lane, index, x, y, radius, alpha, depth ->
                val id = lane * 5 + index
                assertTrue(x >= radius + 1f && x + radius <= w - 1f)
                assertTrue(y >= radius + 1f && y + radius <= h - 1f)
                assertTrue(alpha > 0f && alpha <= 1f && depth in 0..2)
                if (lastY[id] >= 0f && y > lastY[id]) {
                    assertTrue(lastFrame[id] < frame - 1)
                    resets++
                } else if (lastY[id] >= 0f) {
                    assertTrue(y < lastY[id])
                }
                lastY[id] = y
                lastFrame[id] = frame
                if (alpha > .45f) count++
            }
            while (frame <= 3600) {
                count = 0
                HomeR3Motion.bubbles(frame / 60.0, w.toFloat(), h.toFloat(), sink)
                assertTrue(count in 3..16)
                frame++
            }
            assertTrue(resets > 0)
        }
    }

    @Test fun pausedTimePreservesEverySlotAndTheLowerHeadsRiseAtDesignSpeed() {
        fun heads(seconds: Double): List<Float> {
            val result = mutableListOf<Float>()
            HomeR3Motion.bubbles(seconds, 844f, 1864f) { lane, index, _, y, _, _, _ ->
                if (lane < 2 && index == 0) result.add(y)
            }
            return result
        }
        val initial = heads(0.0)
        assertEquals(listOf(1385f, 1587f), initial)
        val later = heads(1.0)
        assertEquals(later, heads(1.0))
        assertEquals(55f, initial[0] - later[0], .001f)
        assertEquals(48f, initial[1] - later[1], .001f)
        assertTrue(heads(Double.NaN).isEmpty())
    }

    @Test fun highlightAndShadowFollowPhysicalPageAcrossRollover() {
        val rest = HomeR3Motion.glass(0f)
        val left = HomeR3Motion.glass(-4.35f)
        val right = HomeR3Motion.glass(4.35f)
        assertEquals(.718f, left.x, .0001f)
        assertEquals(.891f, rest.x, .0001f)
        assertTrue(right.y > rest.y && right.x > rest.x)
        assertTrue(left.contactDx < rest.contactDx && right.contactDx > rest.contactDx)
        assertEquals(rest, HomeR3Motion.glass(-4.35f, 1f, true))
        assertEquals(rest, HomeR3Motion.glass(Float.NaN))
        fun light(page: Int, offset: Float): HomeR3Motion.Light {
            val distance = (page - 5) + offset
            return HomeR3Motion.glass(-5f * sign(distance) * AquaGlassCarouselMotion.smoothDistance(distance))
        }
        val before = light(5, .499f)
        val after = light(6, -.499f)
        assertTrue(abs(before.x - after.x) < .001f)
        assertTrue(abs(before.ambientDx - after.ambientDx) < .03f)
        assertEquals(before, light(5, .499f))
    }

    @Test fun submittedFormRetainsInkWithoutRepaintingTheDepartedBody() {
        assertEquals(312f to 440f, formSeam(440f, 290f, 2f))
        assertEquals(401f to 440f, formSeam(440f, 401f, 2f))
        assertEquals(458f to 482f, formSeam(440f, 458f, 2f))
    }

    @Test fun buttonGlintFollowsTheSubmittedForm() {
        assertEquals(0f, saveGlint(0f, 1f))
        assertEquals(.56f, saveGlint(.225f, 1f), .0001f)
        assertEquals(.28f, saveGlint(.225f, .5f), .0001f)
        assertEquals(0f, saveGlint(.225f, 0f))
        assertEquals(0f, saveGlint(.45f, 1f))
    }
}
