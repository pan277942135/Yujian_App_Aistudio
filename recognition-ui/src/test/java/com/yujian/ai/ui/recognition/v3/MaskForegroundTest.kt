package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ai.subject.PixelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MaskForegroundTest {
    // Pure grid tests only; these toy rasters cannot be used as recognition or reveal input.
    private val cells = listOf(1 to 1, 2 to 1, 3 to 1, 4 to 1, 2 to 2, 2 to 3)
    private val px = IntArray(7 * 5).apply { cells.forEach { (x, y) -> this[y * 7 + x] = -1 } }

    @Test fun halfOpenBoundsAndMassUseEveryForegroundCell() {
        val m = requireNotNull(MaskGuard.measure(px, 7, 5))
        assertEquals(PixelBox(1, 1, 5, 4), m.box)
        assertEquals(.5f, m.coverage, 0f)
        assertEquals((14f / 6 + .5f) / 7, m.centroid.x, 1e-6f)
        assertEquals((9f / 6 + .5f) / 5, m.centroid.y, 1e-6f)
        for (w in listOf(2, 3, 7, 8, 193, 2048)) for (h in listOf(2, 5, 97, 1189)) {
            val c = m.crop(w, h)
            assertTrue(c.x1 >= 0 && c.y1 >= 0 && c.x2 <= w && c.y2 <= h)
            assertTrue(c.x1 * 14 <= w && c.y1 * 10 <= h)
            assertTrue(c.x2 * 14 >= 11 * w && c.y2 * 10 >= 9 * h)
        }
    }

    @Test fun rejectsDifferentInteriorEvenWithIdenticalBoundsAndCount() {
        val binary = ByteArray(px.size) { px[it].toByte() }
        val other = px.copyOf().apply { this[16] = 0; this[17] = -1 }
        assertEquals(MaskGuard.measure(px, 7, 5)?.box, MaskGuard.measure(other, 7, 5)?.box)
        assertNull(MaskGuard.measure(other, 7, 5, binary))
        assertNull(MaskGuard.measure(px, 7, 5, binary.copyOf(34)))
        assertNull(MaskGuard.measure(px, 5, 5, binary))
        assertNull(MaskGuard.measure(px.copyOf().apply { this[9] = 0x7fffffff }, 7, 5))
        assertNull(MaskGuard.measure(IntArray(35), 7, 5))
        assertNull(MaskGuard.measure(IntArray(35) { -1 }, 7, 5))
        assertNull(MaskGuard.measure(IntArray(35) { if (it % 7 in 1..4 && it / 7 in 1..3) -1 else 0 }, 7, 5))
    }
}
