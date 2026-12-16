package com.yujian.ai.ai.subject

import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FishMaskQualityGateTest {
    @Test
    fun acceptsActualMaskWhenDetectorConfidenceAndMaskGeometryPass() {
        val values = FloatArray(10_000)
        for (y in 25..74) for (x in 30..69) values[y * 100 + x] = .91f
        val metrics = FishMaskQualityGate.evaluate(
            values = values,
            maskWidth = 100,
            maskHeight = 100,
            detectorBox = NormalizedFishBox(.2f, .2f, .8f, .8f),
            detectorConfidence = .9f,
            photoWidth = 1000,
            photoHeight = 1000,
            foregroundPixels = 2000,
            foregroundBounds = PixelBox(30, 25, 69, 74),
            closedContourPoints = 196,
        )
        assertNotNull(metrics)
        assertEquals(FishSubjectQuality.GOOD, metrics?.quality)
        assertEquals(.5555556f, metrics?.coverage ?: 0f, .01f)
    }

    @Test
    fun warnsOnLowConfidenceOrOutOfRangeMaskButRejectsMalformedFloatData() {
        val values = FloatArray(10_000)
        for (y in 25..74) for (x in 30..69) values[y * 100 + x] = .91f
        val lowConfidence = FishMaskQualityGate.evaluate(
            values, 100, 100, NormalizedFishBox(.2f, .2f, .8f, .8f), .4f, 1000, 1000,
            2000, PixelBox(30, 25, 69, 74), 196,
        )
        assertEquals(FishSubjectQuality.WARNING, lowConfidence?.quality)
        values[0] = Float.NaN
        assertNull(FishMaskQualityGate.evaluate(
            values, 100, 100, NormalizedFishBox(.2f, .2f, .8f, .8f), .9f, 1000, 1000,
            2000, PixelBox(30, 25, 69, 74), 196,
        ))
    }
}
