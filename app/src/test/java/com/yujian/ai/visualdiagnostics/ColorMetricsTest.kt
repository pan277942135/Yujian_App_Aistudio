package com.yujian.ai.visualdiagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorMetricsTest {

    @Test
    fun `identical colors have zero delta E`() {
        val lab = ColorMetrics.argbToLab(0xFF38B6C4.toInt())
        assertEquals(0.0, ColorMetrics.deltaE2000(lab, lab), 1e-9)
    }

    @Test
    fun `black versus white is a large difference`() {
        val black = ColorMetrics.argbToLab(0xFF000000.toInt())
        val white = ColorMetrics.argbToLab(0xFFFFFFFF.toInt())
        assertTrue(ColorMetrics.deltaE2000(black, white) > 50.0)
    }

    @Test
    fun `delta E is symmetric`() {
        val a = ColorMetrics.argbToLab(0xFF2FA4B6.toInt())
        val b = ColorMetrics.argbToLab(0xFF7FD8DE.toInt())
        assertEquals(
            ColorMetrics.deltaE2000(a, b),
            ColorMetrics.deltaE2000(b, a),
            1e-9,
        )
    }

    @Test
    fun `center crop scale produces exact target dimensions and preserves opaque colors`() {
        val color = 0xFFA8E6EA.toInt()
        val src = IntArray(100 * 200) { color }
        val out = ColorMetrics.centerCropScale(src, 100, 200, 841, 1870)
        assertEquals(841 * 1870, out.size)
        assertEquals(color, out[0])
        assertEquals(color, out[out.size / 2])
    }

    @Test
    fun `comparison aggregates overall and fixed regions`() {
        val w = 84
        val h = 187
        val master = IntArray(w * h) { 0xFF9EE6EA.toInt() }
        // Device differs only in the bottom region.
        val device = IntArray(w * h) { idx ->
            val y = idx / w
            if (y > h * 0.7) 0xFF11454F.toInt() else 0xFF9EE6EA.toInt()
        }
        val result = ColorMetrics.compare(master, device, w, h)
        assertEquals(w * h, result.totalPixels)
        assertEquals(6, result.regions.size)
        val top = result.regions.first { it.id == "top_0_30" }
        val bottom = result.regions.first { it.id == "bottom_70_100" }
        assertEquals(0.0, top.deltaEMedian, 1e-6)
        assertTrue(bottom.deltaEMedian > top.deltaEMedian)
        assertTrue(result.deltaEP95 >= result.deltaEMedian)
        assertTrue(result.deltaEMax >= result.deltaEP95)
    }

    @Test
    fun `visualization maps keep pixel count`() {
        val a = IntArray(16) { 0xFF000000.toInt() }
        val b = IntArray(16) { 0xFFFFFFFF.toInt() }
        assertEquals(16, ColorMetrics.overlay50(a, b).size)
        assertEquals(16, ColorMetrics.rgbDifferenceMap(a, b).size)
        assertEquals(32, ColorMetrics.sideBySide(a, b, 4, 4).size)
        val de = DoubleArray(16) { it.toDouble() }
        assertEquals(16, ColorMetrics.deltaEHeatmap(de).size)
    }
}
