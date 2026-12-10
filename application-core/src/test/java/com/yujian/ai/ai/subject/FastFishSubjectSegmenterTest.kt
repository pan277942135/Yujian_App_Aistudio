package com.yujian.ai.ai.subject

import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastFishSubjectSegmenterTest {
    @Test
    fun bboxGuidedRasterProducesClosedContourInsideExpandedRoi() {
        val box = NormalizedFishBox(.30f, .20f, .70f, .80f)
        val raster = requireNotNull(
            buildFastFishSubjectRaster(
                photoWidth = 1_000,
                photoHeight = 800,
                detectorBbox = box,
                detectorConfidence = .88f,
            ),
        )

        assertEquals(raster.geometry.expandedRoi.width, raster.width)
        assertEquals(raster.geometry.expandedRoi.height, raster.height)
        assertEquals(raster.width * raster.height, raster.alpha.size)
        assertTrue(raster.foreground >= SlimSamMaskQualityGate.MIN_MASK_PIXELS)

        val component = SlimSamContourGeometry.getLargestConnectedComponent(raster.alpha, raster.width, raster.height)
        assertTrue(component.pixelCount > 0)
        val trace = SlimSamContourGeometry.extractBoundaryTrace(
            component.cleanMask,
            raster.width,
            raster.height,
            component.startX,
            component.startY,
        )
        assertTrue(trace.traceClosed)
        assertEquals(BoundaryTerminationReason.RETURNED_TO_START, trace.terminationReason)
        val contour = requireNotNull(SlimSamContourGeometry.contourFromBoundaryTrace(trace, 2.2f, 3))
        assertTrue(contour.rawPointCount >= SlimSamMaskQualityGate.MIN_CLOSED_CONTOUR_POINTS)
        assertTrue(contour.bezierSegments.isNotEmpty())
    }

    @Test
    fun untrustedDetectorBoxIsRejectedBeforeRasterWork() {
        assertNull(
            buildFastFishSubjectRaster(
                photoWidth = 1_000,
                photoHeight = 800,
                detectorBbox = NormalizedFishBox(.30f, .20f, .70f, .80f),
                detectorConfidence = SlimSamMaskQualityGate.MIN_DETECTOR_CONFIDENCE - .01f,
            ),
        )
    }

    @Test
    fun tinyDetectorBoxIsRejectedBeforeRasterWork() {
        assertNull(
            buildFastFishSubjectRaster(
                photoWidth = 1_000,
                photoHeight = 800,
                detectorBbox = NormalizedFishBox(.49f, .49f, .50f, .50f),
                detectorConfidence = .90f,
            ),
        )
    }
}
