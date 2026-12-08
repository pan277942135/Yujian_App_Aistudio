package com.yujian.ai.ui.waterlight.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Regression contract for the geometry fingerprint.
 *
 * `WaterLightGeometryVersion` is used as a cross-frame identity: the ORB_RETURN renderer only
 * submits a receipt when `energyEvent.geometryVersion == waterLightFrame.geometryVersion`, and the
 * Result host only accepts events whose version is in the hosted set. A raw float-bit hash mints a
 * new identity on sub-pixel measurement jitter, which stalled Stage 10 until the Gate timed out.
 *
 * Quantization must therefore absorb layout noise while still separating a real layout change.
 */
class WaterLightGeometryVersionQuantizationTest {

    private val base = 123456789L

    @Test
    fun subPixelJitterKeepsTheSameGeometryIdentity() {
        val stable = WaterLightGeometryVersion.withHostBounds(base, 10f, 10f, 810f, 610f)
        val jittered = WaterLightGeometryVersion.withHostBounds(base, 10.001f, 10f, 810f, 610f)
        assertEquals(stable, jittered)
    }

    @Test
    fun subPixelJitterOnEveryBoundsEdgeKeepsTheSameIdentity() {
        val first = WaterLightGeometryVersion.withHostBounds(base, 10f, 10f, 810f, 610f)
        val second = WaterLightGeometryVersion.withHostBounds(base, 10.002f, 9.998f, 810.003f, 610.001f)
        assertEquals(first, second)
    }

    @Test
    fun aRealLayoutChangeChangesTheGeometryIdentity() {
        val original = WaterLightGeometryVersion.withHostBounds(base, 10f, 10f, 810f, 610f)
        val moved = WaterLightGeometryVersion.withHostBounds(base, 11f, 10f, 810f, 610f)
        assertNotEquals(original, moved)
    }

    @Test
    fun differentBaseGeometryNeverCollapses() {
        val a = WaterLightGeometryVersion.withHostBounds(111L, 10f, 10f, 810f, 610f)
        val b = WaterLightGeometryVersion.withHostBounds(222L, 10f, 10f, 810f, 610f)
        assertNotEquals(a, b)
    }

    @Test
    fun nonFiniteBoundsDoNotThrow() {
        val id = WaterLightGeometryVersion.withHostBounds(base, Float.NaN, 10f, Float.POSITIVE_INFINITY, 610f)
        assertEquals(true, id > 0L)
    }
}
