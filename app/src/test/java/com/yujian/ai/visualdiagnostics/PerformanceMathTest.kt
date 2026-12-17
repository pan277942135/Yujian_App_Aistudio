package com.yujian.ai.visualdiagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceMathTest {

    @Test
    fun `empty intervals produce null`() {
        assertNull(PerformanceMath.summarize(emptyList()))
    }

    @Test
    fun `percentiles and fps are computed`() {
        // 10 frames of 16.666ms ~ 60fps, plus one 50ms jank.
        val intervals = buildList {
            repeat(10) { add(16_666_667L) }
            add(50_000_000L)
        }
        val stats = PerformanceMath.summarize(intervals)!!
        assertEquals(11, stats.sampleCount)
        assertTrue(stats.frameTimeP95Ms >= 16.0)
        assertTrue(stats.frameTimeP99Ms >= 40.0)
        assertTrue(stats.jankyFrames >= 1)
        assertTrue(stats.fpsAverage in 40.0..70.0)
    }

    @Test
    fun `nearest rank percentile`() {
        val sorted = listOf(1.0, 2.0, 3.0, 4.0, 5.0)
        assertEquals(3.0, PerformanceMath.percentile(sorted, 0.50), 1e-9)
        assertEquals(5.0, PerformanceMath.percentile(sorted, 0.95), 1e-9)
    }
}
