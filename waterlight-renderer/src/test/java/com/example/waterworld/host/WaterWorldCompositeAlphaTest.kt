package com.example.waterworld.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterWorldCompositeAlphaTest {
    private val sphereRadiusPx = 422.3f

    @Test
    fun sceneSphereUsesRequestedProductionOrbGeometry() {
        val diameter = 112f
        val sceneSide = WaterWorldCompositeAlpha.sceneSideForOrbCoreDiameter(diameter)
        assertEquals(diameter, sceneSide * WaterWorldCompositeAlpha.SPHERE_DIAMETER_RATIO, 0.001f)
        assertEquals(283f, WaterWorldCompositeAlpha.sceneOriginXForOrbCenter(283f, 200f) +
            200f * WaterWorldCompositeAlpha.SPHERE_CENTER_X_RATIO, 0.001f)
        assertEquals(200f, WaterWorldCompositeAlpha.sceneOriginYForOrbCenter(200f, 200f) +
            200f * WaterWorldCompositeAlpha.SPHERE_CENTER_Y_RATIO, 0.001f)
    }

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
