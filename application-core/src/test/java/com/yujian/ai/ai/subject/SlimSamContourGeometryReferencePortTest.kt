package com.yujian.ai.ai.subject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlimSamContourGeometryReferencePortTest {
    @Test
    fun pinnedGoldContourFixtureMatchesTheReferenceLccAndClosedBezierContract() {
        val width = 240
        val height = 160
        val mask = ByteArray(width * height)

        var ellipsePixels = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                val dx = (x - 120) / 70.0
                val dy = (y - 80) / 36.0
                if (dx * dx + dy * dy <= 1.0) {
                    mask[y * width + x] = 0xff.toByte()
                    ellipsePixels++
                }
            }
        }
        for (y in 4..10) for (x in 4..10) mask[y * width + x] = 0xff.toByte()

        val largest = SlimSamContourGeometry.getLargestConnectedComponent(mask, width, height)
        assertEquals(ellipsePixels, largest.pixelCount)
        assertEquals(PixelBox(50, 44, 190, 116), largest.bbox)
        assertEquals(120, largest.startX)
        assertEquals(44, largest.startY)

        val contour = SlimSamContourGeometry.extractContourFromMask(
            mask = mask,
            width = width,
            height = height,
            simplificationTolerance = 2.2f,
            smoothingPasses = 3,
        )
        assertNotNull(contour)
        val actual = requireNotNull(contour)
        assertTrue(actual.traceClosed)
        assertEquals(BoundaryTerminationReason.RETURNED_TO_START, actual.terminationReason)
        assertTrue(actual.rawPointCount >= 200)
        assertTrue(actual.simplifiedPointCount >= 8)
        assertEquals(actual.simplifiedPointCount, actual.bezierSegments.size)
        assertTrue(actual.totalLength > 200f)
    }
}
