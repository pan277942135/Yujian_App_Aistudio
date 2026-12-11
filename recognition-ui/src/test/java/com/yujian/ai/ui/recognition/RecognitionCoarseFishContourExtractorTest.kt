package com.yujian.ai.ui.recognition

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class RecognitionCoarseFishContourExtractorTest {
    @Test
    fun coarsePathComesFromMaskAndPrunesThinConnectedFinRays() {
        val width = 128
        val height = 96
        val alpha = fishMaskWithThinFins(width, height)
        val original = RecognitionMaskContourExtractor.extract(width, height, alpha)

        val coarse = RecognitionCoarseFishContourExtractor.extract(width, height, alpha)

        assertTrue("input Mask must have a closed source contour", original.traceClosed)
        assertTrue("coarse path must remain a closed Mask-derived contour", coarse.validClosedPath)
        assertEquals(1, coarse.segments.count { it.beginsContour })
        assertEquals(1, coarse.segments.count { it.closesContour })
        assertTrue(coarse.openingRadiusPx >= 1)
        assertTrue(coarse.retainedForegroundPixels in 60 until coarse.sourceForegroundPixels)
        assertTrue(coarse.simplifiedPointCount < coarse.rawPointCount)
        assertTrue(
            "thin dorsal and anal rays should not define the coarse fish body: top=${coarse.segments.minOf { it.startY }}",
            coarse.segments.minOf { it.startY } > .30f,
        )
        assertTrue(
            "the fish body tail and head still come from the asymmetric input Mask: " +
                "minX=${coarse.segments.minOf { it.startX }} maxX=${coarse.segments.maxOf { it.startX }}",
            coarse.segments.minOf { it.startX } < .18f && coarse.segments.maxOf { it.startX } > .78f,
        )
        assertTrue(coarse.segments.all { segment ->
            listOf(
                segment.startX, segment.startY, segment.endX, segment.endY,
                segment.control1X, segment.control1Y, segment.control2X, segment.control2Y,
            ).all { it.isFinite() && it in 0f..1f }
        })
    }

    @Test
    fun emptyAndInvalidMasksReturnNoPath() {
        val empty = RecognitionCoarseFishContourExtractor.extract(64, 48, ByteArray(64 * 48))
        val wrongSize = RecognitionCoarseFishContourExtractor.extract(64, 48, ByteArray(12))

        assertFalse(empty.validClosedPath)
        assertTrue(empty.segments.isEmpty())
        assertFalse(wrongSize.validClosedPath)
        assertTrue(wrongSize.segments.isEmpty())
    }

    @Test
    fun maskConnectedToPhotoEdgeIsNotClosedAsACompleteFish() {
        val width = 128
        val height = 96
        val alpha = fishMaskWithThinFins(width, height)
        // Connect the foreground to the photo boundary to represent a visibly clipped fish.
        for (x in 0..25) for (y in 46..50) alpha[y * width + x] = 0xff.toByte()

        val result = RecognitionCoarseFishContourExtractor.extract(width, height, alpha)

        assertFalse(result.validClosedPath)
        assertTrue(result.truncatedAtImageEdge)
        assertTrue(result.segments.isEmpty())
    }

    @Test
    fun aCoarsePathCannotOutliveItsMaskOrRecognitionAttempt() {
        val width = 128
        val height = 96
        val extraction = RecognitionCoarseFishContourExtractor.extract(width, height, fishMaskWithThinFins(width, height))
        val path = RecognitionCoarseFishPathBinding(
            sessionId = "session-1",
            attemptId = "attempt-1",
            imageId = "image-1",
            photoSha256 = "a".repeat(64),
            maskSha256 = "b".repeat(64),
            extraction = extraction,
            generatedAtUptimeMs = 123L,
        )

        assertTrue(path.isCurrent("session-1", "attempt-1", "image-1", "a".repeat(64), "b".repeat(64), true, true))
        assertFalse(path.isCurrent("session-2", "attempt-1", "image-1", "a".repeat(64), "b".repeat(64), true, true))
        assertFalse(path.isCurrent("session-1", "attempt-2", "image-1", "a".repeat(64), "b".repeat(64), true, true))
        assertFalse(path.isCurrent("session-1", "attempt-1", "image-2", "a".repeat(64), "b".repeat(64), true, true))
        assertFalse(path.isCurrent("session-1", "attempt-1", "image-1", "c".repeat(64), "b".repeat(64), true, true))
        assertFalse(path.isCurrent("session-1", "attempt-1", "image-1", "a".repeat(64), "c".repeat(64), true, true))
        assertFalse(path.isCurrent("session-1", "attempt-1", "image-1", "a".repeat(64), "b".repeat(64), false, true))
        assertFalse(path.isCurrent("session-1", "attempt-1", "image-1", "a".repeat(64), "b".repeat(64), true, false))
    }

    private fun fishMaskWithThinFins(width: Int, height: Int): ByteArray {
        val alpha = ByteArray(width * height)
        for (y in 0 until height) {
            for (x in 18 until 105) {
                val centerY = 48.0 + 2.0 * sin((x.toDouble() / width) * 2.0 * PI)
                val taper = when {
                    x < 26 -> (x - 18) / 8.0
                    x > 94 -> (105 - x) / 11.0
                    else -> 1.0
                }.coerceIn(.05, 1.0)
                val halfHeight = 13.0 * taper
                if (kotlin.math.abs(y - centerY) <= halfHeight) alpha[y * width + x] = 0xff.toByte()
            }
        }
        // One-pixel rays imitate fine fins and remain connected to the real fish-shaped Mask.
        for (y in 18..36) alpha[y * width + 57] = 0xff.toByte()
        for (y in 59..77) alpha[y * width + 72] = 0xff.toByte()
        return alpha
    }
}
