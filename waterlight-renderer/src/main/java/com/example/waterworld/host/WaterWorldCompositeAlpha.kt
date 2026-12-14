package com.example.waterworld.host

import kotlin.math.max

/** CPU contract mirrored by the production GLES compositor fragment shader. */
internal object WaterWorldCompositeAlpha {
    const val SPHERE_ALPHA_EDGE_PX = 7f
    const val RESIDENT_LUMA_START = 0.008f
    const val RESIDENT_LUMA_FULL = 0.045f
    const val RESIDENT_OUTER_START_PX = 16f
    const val MAX_RADIUS_PX = 626f

    fun alpha(radialPx: Float, luminance: Float, sphereRadiusPx: Float): Float {
        val sphere = 1f - smoothstep(
            sphereRadiusPx - SPHERE_ALPHA_EDGE_PX,
            sphereRadiusPx + SPHERE_ALPHA_EDGE_PX,
            radialPx,
        )
        val residentAndParticle = smoothstep(RESIDENT_LUMA_START, RESIDENT_LUMA_FULL, luminance) *
            (1f - smoothstep(sphereRadiusPx + RESIDENT_OUTER_START_PX, MAX_RADIUS_PX, radialPx))
        return max(sphere, residentAndParticle).coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
        val x = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }
}
