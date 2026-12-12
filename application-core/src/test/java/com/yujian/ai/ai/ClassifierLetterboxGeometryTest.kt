package com.yujian.ai.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class ClassifierLetterboxGeometryTest {
    @Test
    fun exactBoundaryDimensionDoesNotLoseAColumnToFloatRounding() {
        val fit = ClassifierLetterboxGeometry.centerFit(
            sourceWidth = 201,
            sourceHeight = 150,
            targetWidth = 224,
            targetHeight = 224,
        )

        assertEquals(224, fit.drawWidth)
        assertEquals(167, fit.drawHeight)
        assertEquals(0, fit.left)
        assertEquals(28, fit.top)
    }
}
