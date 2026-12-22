package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * Unit tests for KF00 V2.3 pure visual-contract helpers:
 * - B02 `SharedShutterAnchor.opticalScaleAt`
 * - B03 `SharedShutterAnchor.clampInkCenterY`
 * - B14 `SharedShutterAnchor.resolveCropPixels` (handles normalized & pixel coordinates without double scaling)
 * - B05 `FishContourDistanceField.waveCurveQ`, `revealAt`, and exact Felzenszwalb-Huttenlocher EDT
 * - B08 `CatchSpray.DURATION_MS` and `MAX_PIECES`
 */
class V23VisualContractTest {

    @Test
    fun shutterOpticalScale_startsAtOneAndCubicEasesOutTo106() {
        assertEquals(1.00f, SharedShutterAnchor.opticalScaleAt(-20f), 1e-4f)
        assertEquals(1.00f, SharedShutterAnchor.opticalScaleAt(0f), 1e-4f)
        val mid = SharedShutterAnchor.opticalScaleAt(80f)
        // t = 0.5 -> cubicOut = 1 - 0.125 = 0.875 -> 1.00 + 0.06 * 0.875 = 1.0525
        assertEquals(1.0525f, mid, 1e-4f)
        assertEquals(1.06f, SharedShutterAnchor.opticalScaleAt(160f), 1e-4f)
        assertEquals(1.06f, SharedShutterAnchor.opticalScaleAt(500f), 1e-4f)
    }

    @Test
    fun clampInkCenterY_enforcesMinimumGapBelowPhotoBottom() {
        // Too close -> pushed down so ink top = photoClipBottom + minGapPx
        val clamped = SharedShutterAnchor.clampInkCenterY(
            rawCenterY = 500f,
            inkDrawHeight = 80f,
            photoClipBottom = 480f,
            minGapPx = 18f,
        )
        assertEquals(538f, clamped, 1e-4f)
        assertTrue((clamped - 40f) - 480f >= 18f - 1e-4f)

        // Already far enough -> unchanged
        val unchanged = SharedShutterAnchor.clampInkCenterY(
            rawCenterY = 620f,
            inkDrawHeight = 80f,
            photoClipBottom = 480f,
            minGapPx = 18f,
        )
        assertEquals(620f, unchanged, 1e-4f)
    }

    @Test
    fun resolveCropPixels_handlesNormalizedAndPixelSpaceWithoutDoubleMultiplying() {
        val norm = SharedShutterAnchor.resolveCropPixels(
            left = 0.10f,
            top = 0.20f,
            right = 0.60f,
            bottom = 0.70f,
            bitmapWidth = 1000,
            bitmapHeight = 2000,
        )
        assertEquals(100f, norm.left, 1e-3f)
        assertEquals(400f, norm.top, 1e-3f)
        assertEquals(600f, norm.right, 1e-3f)
        assertEquals(1400f, norm.bottom, 1e-3f)

        val px = SharedShutterAnchor.resolveCropPixels(
            left = 120f,
            top = 240f,
            right = 720f,
            bottom = 1240f,
            bitmapWidth = 1000,
            bitmapHeight = 2000,
        )
        assertEquals(120f, px.left, 1e-3f)
        assertEquals(240f, px.top, 1e-3f)
        assertEquals(720f, px.right, 1e-3f)
        assertEquals(1240f, px.bottom, 1e-3f)
    }

    @Test
    fun waveCurveQ_andRevealAt_honorStartGateAndFishExclusion() {
        assertEquals(0f, FishContourDistanceField.waveCurveQ(-0.2f), 1e-5f)
        assertEquals(0f, FishContourDistanceField.waveCurveQ(0f), 1e-5f)
        assertEquals(0.16f * 0.5f + 0.84f * 0.25f, FishContourDistanceField.waveCurveQ(0.5f), 1e-5f)
        assertEquals(1f, FishContourDistanceField.waveCurveQ(1f), 1e-5f)
        assertEquals(1f, FishContourDistanceField.waveCurveQ(1.4f), 1e-5f)

        // Strictly zero before wave start
        assertEquals(
            0f,
            FishContourDistanceField.revealAt(
                sMs = FishScanWaveProfile.R4_WAVE_START_MS - 1f,
                dNorm = 0.05f,
                maxDistNorm = 0.8f,
                bandNorm = 0.025f,
                isInsideFish = false,
            ),
            1e-5f,
        )
        // Strictly zero inside real fish silhouette even at wave end
        assertEquals(
            0f,
            FishContourDistanceField.revealAt(
                sMs = FishScanWaveProfile.R4_WAVE_START_MS + FishScanWaveProfile.R4_WAVE_MS,
                dNorm = 0f,
                maxDistNorm = 0.8f,
                bandNorm = 0.025f,
                isInsideFish = true,
            ),
            1e-5f,
        )
        // Monotonic progression outside the fish
        val rEarly = FishContourDistanceField.revealAt(
            sMs = FishScanWaveProfile.R4_WAVE_START_MS + 200f,
            dNorm = 0.15f,
            maxDistNorm = 0.8f,
            bandNorm = 0.025f,
            isInsideFish = false,
        )
        val rMid = FishContourDistanceField.revealAt(
            sMs = FishScanWaveProfile.R4_WAVE_START_MS + 600f,
            dNorm = 0.15f,
            maxDistNorm = 0.8f,
            bandNorm = 0.025f,
            isInsideFish = false,
        )
        val rEnd = FishContourDistanceField.revealAt(
            sMs = FishScanWaveProfile.R4_WAVE_START_MS + FishScanWaveProfile.R4_WAVE_MS,
            dNorm = 0.15f,
            maxDistNorm = 0.8f,
            bandNorm = 0.025f,
            isInsideFish = false,
        )
        assertTrue(rEarly <= rMid && rMid <= rEnd)
        assertEquals(1f, rEnd, 1e-4f)
    }

    @Test
    fun exactDistanceTransform_computesZeroInsideAndEuclideanOutside() {
        val w = 7
        val h = 7
        val inside = BooleanArray(w * h)
        // Single fish pixel at (3, 3)
        inside[3 * w + 3] = true
        val dist = FishContourDistanceField.computeExactDistanceTransform(inside, w, h)
        assertEquals(0f, dist[3 * w + 3], 1e-5f)
        assertEquals(1f, dist[3 * w + 4], 1e-4f)
        assertEquals(sqrt(2f), dist[4 * w + 4], 1e-4f)
        assertEquals(sqrt(18f), dist[0], 1e-4f)
    }

    @Test
    fun catchSpray_enforcesV23DurationAndPieceCap() {
        assertEquals(650f, CatchSpray.DURATION_MS, 1e-4f)
        assertEquals(34, CatchSpray.MAX_PIECES)
    }
}
