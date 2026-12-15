package com.yujian.ai.ai.subject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FishContourGeometryProductionTest {
    @Test
    fun maskPayloadCopiesBytesAtBothOwnershipBoundaries() {
        val source = byteArrayOf(0x00, 0x7f, 0xff.toByte())
        val immutable = ImmutableMaskBytes(source)
        source[0] = 0x55
        val callerCopy = immutable.copyToByteArray()
        assertArrayEquals(byteArrayOf(0x00, 0x7f, 0xff.toByte()), callerCopy)
        callerCopy[1] = 0x11
        assertArrayEquals(byteArrayOf(0x00, 0x7f, 0xff.toByte()), immutable.copyToByteArray())
    }

    @Test
    fun fishPathContourComesFromTheLargestClosedMaskBoundary() {
        val width = 96
        val height = 64
        val fishOutline = listOf(
            6f to 31f, 21f to 17f, 42f to 13f, 61f to 19f,
            78f to 29f, 61f to 31f, 74f to 46f, 48f to 40f,
            29f to 48f, 18f to 43f,
        )
        val mask = ByteArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            if (insidePolygon(x + .5f, y + .5f, fishOutline)) mask[y * width + x] = 0xFF.toByte()
        }
        // A detached noise component must not become the result path.
        for (y in 2..4) for (x in 2..4) mask[y * width + x] = 0xFF.toByte()

        val component = FishContourGeometry.getLargestConnectedComponent(mask, width, height)
        val contour = FishContourGeometry.extractContourFromComponent(
            lcc = component,
            width = width,
            height = height,
            simplificationTolerance = .4f,
            smoothingPasses = 1,
        )

        assertTrue(component.pixelCount > 500)
        assertTrue(component.bbox.x1 > 2 && component.bbox.y1 > 4)
        assertNotNull(contour)
        assertTrue(contour!!.traceClosed)
        assertEquals(BoundaryTerminationReason.RETURNED_TO_START, contour.terminationReason)
        assertTrue(contour.rawPointCount >= FishMaskQualityGate.MIN_CLOSED_CONTOUR_POINTS)
        assertTrue(contour.simplifiedPoints.size >= 3)
        assertEquals(contour.simplifiedPoints.size, contour.bezierSegments.size)
        assertTrue(contour.totalLength > 0f)
        assertTrue(contour.rawPoints.any { it.x > 70f && it.y > 40f })
        assertTrue(contour.rawPoints.any { it.x > 70f && it.y < 35f })

        val sourceLcc = FishContourGeometry.getLargestConnectedComponent(mask, width, height)
        val sourceTrace = FishContourGeometry.extractBoundaryTrace(
            sourceLcc.cleanMask,
            width,
            height,
            sourceLcc.startX,
            sourceLcc.startY,
        )
        val contentHash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(sourceLcc.cleanMask)
            .joinToString("") { "%02x".format(it) }
        val trusted = FishContourGeometry.buildTrustedContourGeometry(
            width = width,
            height = height,
            trace = sourceTrace,
            canonicalMaskContentSha256 = contentHash,
            simplificationTolerance = .4f,
            smoothingPasses = 1,
        )
        assertNotNull(trusted)
        assertTrue(requireNotNull(trusted).isComplete())
        assertEquals(BoundaryTerminationReason.RETURNED_TO_START.name, trusted!!.terminationReason)
        assertEquals(contentHash, trusted.canonicalMaskContentSha256)
        assertTrue(trusted.contourContentSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        assertTrue(trusted.segments.first().beginsContour)
        assertTrue(trusted.segments.last().closesContour)
    }

    private fun insidePolygon(x: Float, y: Float, vertices: List<Pair<Float, Float>>): Boolean {
        var inside = false
        var previous = vertices.last()
        for (current in vertices) {
            val crosses = (current.second > y) != (previous.second > y) &&
                x < (previous.first - current.first) * (y - current.second) /
                (previous.second - current.second) + current.first
            if (crosses) inside = !inside
            previous = current
        }
        return inside
    }
}
