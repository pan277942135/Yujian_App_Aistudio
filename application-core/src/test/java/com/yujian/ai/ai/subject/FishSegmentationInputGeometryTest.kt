package com.yujian.ai.ai.subject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FishSegmentationInputGeometryTest {
    @Test
    fun landscapeLetterboxMapsContentEdgesAndRejectsPadding() {
        val geometry = requireNotNull(
            FishSegmentationInputGeometry.create(
                photoWidth = 1_600,
                photoHeight = 1_000,
                roi = SlimSamMaskQualityGate.PixelRect(100, 100, 1_300, 700),
            ),
        )

        assertEquals(256, geometry.resizedWidth)
        assertEquals(128, geometry.resizedHeight)
        assertEquals(64, geometry.padTop)
        assertEquals(64, geometry.padBottom)
        assertEquals(FishSegmentationInputGeometry.DEFAULT_INPUT_SIZE, geometry.contentRect.rightExclusive)
        assertEquals(100f, geometry.outputEdgeToPhoto(0f, 64f)!!.x, 0.0001f)
        assertEquals(100f, geometry.outputEdgeToPhoto(0f, 64f)!!.y, 0.0001f)
        assertEquals(1_300f, geometry.outputEdgeToPhoto(256f, 192f)!!.x, 0.0001f)
        assertEquals(700f, geometry.outputEdgeToPhoto(256f, 192f)!!.y, 0.0001f)
        assertEquals(700f, geometry.outputEdgeToPhoto(128f, 128f)!!.x, 0.0001f)
        assertEquals(400f, geometry.outputEdgeToPhoto(128f, 128f)!!.y, 0.0001f)

        assertNull(geometry.outputEdgeToPhoto(128f, 63.99f))
        assertFalse(geometry.isOutputPixelInsidePhotoRoi(128, 0))
        assertTrue(geometry.isOutputPixelInsidePhotoRoi(128, 64))
        assertEquals(128f, geometry.photoEdgeToOutput(700f, 400f)!!.x, 0.0001f)
        assertEquals(128f, geometry.photoEdgeToOutput(700f, 400f)!!.y, 0.0001f)
        assertNull(geometry.photoEdgeToOutput(99.99f, 400f))
        assertNull(geometry.outputEdgeToPhoto(Float.NaN, 10f))
    }

    @Test
    fun portraitLetterboxSplitsOddPaddingAndRoundTripsPhotoCoordinates() {
        val geometry = requireNotNull(
            FishSegmentationInputGeometry.create(
                photoWidth = 400,
                photoHeight = 800,
                roi = SlimSamMaskQualityGate.PixelRect(20, 10, 339, 710),
            ),
        )

        assertEquals(117, geometry.resizedWidth)
        assertEquals(256, geometry.resizedHeight)
        assertEquals(69, geometry.padLeft)
        assertEquals(70, geometry.padRight)
        assertEquals(0, geometry.padTop)
        assertEquals(20f, geometry.outputEdgeToPhoto(69f, 0f)!!.x, 0.0001f)
        assertEquals(10f, geometry.outputEdgeToPhoto(69f, 0f)!!.y, 0.0001f)
        assertEquals(339f, geometry.outputEdgeToPhoto(186f, 256f)!!.x, 0.0001f)
        assertEquals(710f, geometry.outputEdgeToPhoto(186f, 256f)!!.y, 0.0001f)
        assertNull(geometry.outputEdgeToPhoto(68.99f, 128f))
        assertFalse(geometry.isOutputPixelInsidePhotoRoi(0, 128))

        val original = FishSegmentationPoint(179.5f, 333.75f)
        val output = requireNotNull(geometry.photoEdgeToOutput(original.x, original.y))
        val roundTrip = requireNotNull(geometry.outputEdgeToPhoto(output.x, output.y))
        assertEquals(original.x, roundTrip.x, 0.0001f)
        assertEquals(original.y, roundTrip.y, 0.0001f)
    }

    @Test
    fun edgeClippedRoiRemainsWithinPhotoAndInvalidRoisAreRejected() {
        val edgeGeometry = requireNotNull(
            FishSegmentationInputGeometry.create(
                photoWidth = 300,
                photoHeight = 400,
                roi = SlimSamMaskQualityGate.PixelRect(0, 0, 80, 200),
            ),
        )
        assertTrue(edgeGeometry.contentRect.isValidWithin(256, 256))
        assertEquals(77, edgeGeometry.padLeft)
        assertEquals(77, edgeGeometry.padRight)
        assertEquals(0f, edgeGeometry.outputEdgeToPhoto(77f, 0f)!!.x, 0.0001f)
        assertEquals(0f, edgeGeometry.outputEdgeToPhoto(77f, 0f)!!.y, 0.0001f)
        assertEquals(80f, edgeGeometry.outputEdgeToPhoto(179f, 256f)!!.x, 0.0001f)
        assertEquals(200f, edgeGeometry.outputEdgeToPhoto(179f, 256f)!!.y, 0.0001f)

        assertNull(
            FishSegmentationInputGeometry.create(
                photoWidth = 300,
                photoHeight = 400,
                roi = SlimSamMaskQualityGate.PixelRect(-1, 0, 80, 200),
            ),
        )
        assertNull(
            FishSegmentationInputGeometry.create(
                photoWidth = 300,
                photoHeight = 400,
                roi = SlimSamMaskQualityGate.PixelRect(10, 10, 10, 100),
            ),
        )
    }
}
