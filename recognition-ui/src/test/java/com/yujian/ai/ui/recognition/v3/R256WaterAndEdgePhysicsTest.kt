package com.yujian.ai.ui.recognition.v3

import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R25.6 real algorithmic & rendered pixel-buffer verification suite:
 * - RC-05: Proves spatial UV texture displacement (not brightness shift) at t0, t0+500ms, t0+1500ms,
 *   border clamping, state progression (IDLE < DECAYING < ACTIVATED), and static reduce-motion/bg.
 * - RC-04: Proves continuous monotonic row-knot registration across all water warp knots.
 * - RC-01: Proves subject-protected Hero bottom edge blend keeps fish tail/fins opaque.
 * - RC-03: Proves PhotoEdgeFeather interior fidelity + edge feather + 2D corner continuity + mask key.
 */
class R256WaterAndEdgePhysicsTest {

    private fun synthWaterPlate(w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toFloat() / w
                val v = y.toFloat() / h
                // High-contrast diagonal water fold ridges so spatial UV shifts are unambiguous.
                val ridge = 0.5 + 0.45 * sin((u * 18.0 + v * 9.0) * Math.PI * 2.0) *
                    sin((v * 11.0 - u * 4.0) * Math.PI * 2.0)
                val r = (45 + 140 * ridge).toInt().coerceIn(0, 255)
                val g = (115 + 120 * ridge).toInt().coerceIn(0, 255)
                val b = (145 + 95 * ridge).toInt().coerceIn(0, 255)
                out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun luma(argb: Int): Double {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    private fun meanNormalizedSpatialDiff(
        a: IntArray,
        b: IntArray,
        w: Int,
        h: Int,
        yStart: Int,
        yEnd: Int,
        xStart: Int,
        xEnd: Int,
    ): Double {
        var sumA = 0.0
        var sumB = 0.0
        var n = 0
        for (y in yStart until yEnd) {
            for (x in xStart until xEnd) {
                sumA += luma(a[y * w + x])
                sumB += luma(b[y * w + x])
                n++
            }
        }
        val meanA = sumA / n
        val meanB = sumB / n
        var diff = 0.0
        for (y in yStart until yEnd) {
            for (x in xStart until xEnd) {
                val na = luma(a[y * w + x]) - meanA
                val nb = luma(b[y * w + x]) - meanB
                diff += abs(na - nb)
            }
        }
        return diff / n
    }

    @Test
    fun rc05_waterTextureDisplacementMovesActualRidgesAcrossT0T500T1500() {
        val w = 96
        val h = 128
        val plate = synthWaterPlate(w, h)
        val topNorm = 0.50f

        val f0 = WaterTextureFlowKernel.renderDisplacedArgb(plate, w, h, timeSec = 0.0f, waterTopNorm = topNorm)
        val f500 = WaterTextureFlowKernel.renderDisplacedArgb(plate, w, h, timeSec = 0.5f, waterTopNorm = topNorm)
        val f1500 = WaterTextureFlowKernel.renderDisplacedArgb(plate, w, h, timeSec = 1.5f, waterTopNorm = topNorm)

        // Check active interior water region (well inside damped boundaries).
        val diff0to500 = meanNormalizedSpatialDiff(f0, f500, w, h, 76, 112, 16, 80)
        val diff500to1500 = meanNormalizedSpatialDiff(f500, f1500, w, h, 76, 112, 16, 80)
        val diff0to1500 = meanNormalizedSpatialDiff(f0, f1500, w, h, 76, 112, 16, 80)

        assertTrue("t0->t500ms must spatially displace water folds (diff=$diff0to500)", diff0to500 > 1.5)
        assertTrue("t500->t1500ms must continue moving water folds (diff=$diff500to1500)", diff500to1500 > 1.5)
        assertTrue("t0->t1500ms must show clear fold displacement (diff=$diff0to1500)", diff0to1500 > 1.5)

        // Verify actual UV coordinate shift at interior control points (not just color tint).
        val uv0 = WaterTextureFlowKernel.displacedUv(0.45f, 0.78f, 0.0f, topNorm)
        val uv500 = WaterTextureFlowKernel.displacedUv(0.45f, 0.78f, 0.5f, topNorm)
        val uv1500 = WaterTextureFlowKernel.displacedUv(0.45f, 0.78f, 1.5f, topNorm)
        assertTrue("UV must shift between t0 and t500ms", abs(uv0.first - uv500.first) + abs(uv0.second - uv500.second) > 0.001f)
        assertTrue("UV must shift between t500 and t1500ms", abs(uv500.first - uv1500.first) + abs(uv500.second - uv1500.second) > 0.001f)

        // Verify strict edge seam & border clamping (zero tear above horizon or on borders).
        for (x in 0 until w) {
            assertEquals("Horizon row must stay anchored", 0f, WaterTextureFlowKernel.edgeWeight(x.toFloat() / w, topNorm, topNorm), 0.0001f)
            assertEquals("Bottom border must stay anchored", 0f, WaterTextureFlowKernel.edgeWeight(x.toFloat() / w, 1.0f, topNorm), 0.0001f)
        }
        for (y in 0 until h) {
            assertEquals("Left border must stay anchored", 0f, WaterTextureFlowKernel.edgeWeight(0.0f, y.toFloat() / h, topNorm), 0.0001f)
            assertEquals("Right border must stay anchored", 0f, WaterTextureFlowKernel.edgeWeight(1.0f, y.toFloat() / h, topNorm), 0.0001f)
        }

        // Verify REDUCE_MOTION and BACKGROUND are strictly static (byte-identical to source plate).
        val reduced = WaterTextureFlowKernel.renderDisplacedArgb(plate, w, h, 1.5f, topNorm, state = WaterFlowState.REDUCE_MOTION)
        val bg = WaterTextureFlowKernel.renderDisplacedArgb(plate, w, h, 1.5f, topNorm, state = WaterFlowState.BACKGROUND)
        assertArrayEquals("REDUCE_MOTION must produce zero displacement", plate, reduced)
        assertArrayEquals("BACKGROUND must produce zero displacement", plate, bg)

        // Verify state amplitude ordering: IDLE < DECAYING < ACTIVATED.
        val (dIdleX, dIdleY) = WaterTextureFlowKernel.displacement(0.45f, 0.78f, 0.25f, topNorm, WaterFlowState.IDLE)
        val (dDecX, dDecY) = WaterTextureFlowKernel.displacement(0.45f, 0.78f, 0.25f, topNorm, WaterFlowState.DECAYING)
        val (dActX, dActY) = WaterTextureFlowKernel.displacement(0.45f, 0.78f, 0.25f, topNorm, WaterFlowState.ACTIVATED)
        assertTrue(abs(dActX) + abs(dActY) > abs(dDecX) + abs(dDecY))
        assertTrue(abs(dDecX) + abs(dDecY) >= abs(dIdleX) + abs(dIdleY))
    }

    @Test
    fun rc04_continuousRowWarpIsStrictlyMonotonicAcrossAllKnots() {
        val home = floatArrayOf(0f, .24f, .51f, .58f, .63f, .69f, .76f, .81f, .91f, 1f)
        val raised = floatArrayOf(0f, .24f, .28f, .33f, .37f, .40f, .42f, .46f, .565f, .655f)
        for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
            val dst = FloatArray(home.size) { i -> home[i] + (raised[i] - home[i]) * p }
            var prev = -1f
            for (step in 0..200) {
                val s = step / 200f
                val y = WaterTextureFlowKernel.mapRowNormalized(s, home, dst)
                assertTrue("Warp must be monotonic non-decreasing at p=$p s=$s", y >= prev - 1e-6f)
                prev = y
            }
            assertEquals(0f, WaterTextureFlowKernel.mapRowNormalized(0f, home, dst), 1e-5f)
            assertEquals(dst.last(), WaterTextureFlowKernel.mapRowNormalized(1f, home, dst), 1e-5f)
        }
    }

    @Test
    fun rc01_heroBottomEdgeBlendProtectsFishSubjectNearEdge() {
        // High fish subject (ends at 0.58): default bottom feather (0.86..1.0) applies.
        val highFish = HeroEdgeBlendBand.resolve(heroHeightPx = 600f, subjectBottomNorm = 0.58f)
        assertFalse(highFish.subjectClamped)
        assertEquals(1f, highFish.alphaAt(0.58f), 0.001f)
        assertEquals(1f, highFish.alphaAt(highFish.fadeStartNorm), 0.001f)
        assertEquals(0f, highFish.alphaAt(1f), 0.001f)

        // Low fish tail/fins (ends at 0.93): blend start is pushed below tail + safety pad.
        val lowFish = HeroEdgeBlendBand.resolve(heroHeightPx = 600f, subjectBottomNorm = 0.93f)
        assertTrue("Subject touching lower area must clamp blend band", lowFish.subjectClamped)
        assertTrue("fadeStartNorm (${lowFish.fadeStartNorm}) must stay strictly below tail bottom 0.93", lowFish.fadeStartNorm > 0.93f)
        assertEquals("Fish tail pixel must remain 100% opaque", 1f, lowFish.alphaAt(0.93f), 0.001f)
        assertEquals("Bottom edge must taper to transparent", 0f, lowFish.alphaAt(1f), 0.001f)

        // Verify monotonic DST_IN mask ramp with smooth transitions.
        val stops = lowFish.dstInMaskColors(17)
        assertEquals(255, (stops.first() ushr 24) and 0xFF)
        assertEquals(0, (stops.last() ushr 24) and 0xFF)
        for (i in 1 until stops.size) {
            val prevA = (stops[i - 1] ushr 24) and 0xFF
            val curA = (stops[i] ushr 24) and 0xFF
            assertTrue("Mask alpha must taper monotonically", curA <= prevA)
        }
    }

    @Test
    fun rc03_photoEdgeFeatherPreservesCenterAndAmbientCornerIsContinuous() {
        // Interior pixel stays 100% opaque; borders feather smoothly to 0.
        val centerA = PhotoEdgeFeather.alphaAt(
            x = 200f, y = 300f,
            photoLeft = 20f, photoTop = 10f, photoRight = 380f, photoBottom = 600f,
            featherPx = 10f, fadeOpacity = 1f,
        )
        val leftEdgeA = PhotoEdgeFeather.alphaAt(
            x = 20f, y = 300f,
            photoLeft = 20f, photoTop = 10f, photoRight = 380f, photoBottom = 600f,
            featherPx = 10f, fadeOpacity = 1f,
        )
        val midFeatherA = PhotoEdgeFeather.alphaAt(
            x = 25f, y = 300f,
            photoLeft = 20f, photoTop = 10f, photoRight = 380f, photoBottom = 600f,
            featherPx = 10f, fadeOpacity = 1f,
        )
        assertEquals(1f, centerA, 0.0001f)
        assertEquals(0f, leftEdgeA, 0.0001f)
        assertTrue("Mid feather should be smooth intermediate alpha ($midFeatherA)", midFeatherA in 0.4f..0.6f)

        // Mask version changes strictly when real mask arrives.
        val nullVer = GalleryBorder.computeMaskVersion(null, 0, 0)
        val realMask = ByteArray(16 * 16) { if (it in 60..140) 1 else 0 }
        val realVer = GalleryBorder.computeMaskVersion(realMask, 16, 16)
        assertEquals(0L, nullVer)
        assertTrue("Real mask must yield non-zero version key", realVer != 0L)

        // AmbientPhotoExtension corner samples should change smoothly (no abrupt 50/50 jump).
        val w = 40
        val h = 60
        val pixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val r = (60 + x * 2).coerceIn(0, 255)
            val g = (140 + y).coerceIn(0, 255)
            val b = 185
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val vp = ScanViewport(420f, 935f)
        val stage = ScanProjection.create(ScanOwner("s", "a", "img", "sha", 1L), vp, 800, 1200)
        val ext = AmbientPhotoExtension(pixels, w, h)
        val p1 = ext.sample(stage.plane, stage.photo.left + 0.5f, stage.photo.top + 0.5f)
        val p2 = ext.sample(stage.plane, stage.photo.left + 1.0f, stage.photo.top + 0.5f)
        val p3 = ext.sample(stage.plane, stage.photo.left + 1.0f, stage.photo.top + 1.0f)
        assertTrue("Adjacent corner samples must vary smoothly", abs(((p1 ushr 16) and 255) - ((p2 ushr 16) and 255)) < 25)
        assertTrue("Diagonal corner samples must vary smoothly", abs(((p2 ushr 16) and 255) - ((p3 ushr 16) and 255)) < 25)
    }
}
