package com.example.waterworld.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterWorldCompositeAlphaTest {
    private val sphereRadiusPx = 422.3f

    @Test
    fun sphereInteriorIsOpaqueForPhotoRefraction() {
        assertEquals(1f, WaterWorldCompositeAlpha.alpha(0f, 0f, sphereRadiusPx), 0f)
        assertEquals(1f, WaterWorldCompositeAlpha.alpha(sphereRadiusPx - 30f, 0f, sphereRadiusPx), 0f)
    }

    @Test
    fun emptyBackdropOutsideOrbIsTransparent() {
        assertEquals(0f, WaterWorldCompositeAlpha.alpha(620f, 0f, sphereRadiusPx), 0f)
    }

    @Test
    fun litResidentsCanExtendBeyondGlassSphere() {
        val alpha = WaterWorldCompositeAlpha.alpha(sphereRadiusPx + 40f, 0.08f, sphereRadiusPx)
        assertTrue(alpha > 0f)
    }

    @Test
    fun squareCornerIsTransparentEvenWhenTextureContainsColor() {
        assertEquals(0f, WaterWorldCompositeAlpha.alpha(700f, 1f, sphereRadiusPx), 0f)
    }
}
