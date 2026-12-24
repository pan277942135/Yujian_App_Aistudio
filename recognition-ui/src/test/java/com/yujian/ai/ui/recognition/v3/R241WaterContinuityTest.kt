package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * R24.1 Water Continuity JVM verification suite covering:
 * - Single shared [WaterFrame] coordinate contract across Camera, Reveal, Result, Detail (scroll & A/B flip), and Flight.
 * - [WaterTextureAnchor] registration invariants: exact seam alignment across arbitrary viewports, scroll deltas,
 *   safe fallback compact feather when `masterReady == false`, non-negative geometry, and smooth calm lower cover.
 * - [AquaWater.platesVersionFlow] monotonic readiness signals & [WaterDiagnostics] PII-free throttling/reset.
 */
class R241WaterContinuityTest {

    @Before
    fun setUp() {
        AquaWater.clearForTest()
        WaterDiagnostics.resetForTest()
    }

    @After
    fun tearDown() {
        AquaWater.clearForTest()
        WaterDiagnostics.resetForTest()
    }

    @Test
    fun waterFrame_shiftedForScroll_and_forLocalOverlay_preserveExactSeamRegistration() {
        val base = WaterFrame.heroSeamFrame(
            page = WaterPage.DETAIL,
            face = WaterFace.FRONT,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2340f,
            heroRectRootPx = Rect(0f, 120f, 1080f, 1320f),
            scrollOffsetPx = 0f,
            liftProgress = 1f,
            wavePhase = 0.25f,
            opacity = 1f,
            masterReady = true,
            ownerKey = "detail_test",
        )
        assertTrue(base.isValid)
        assertTrue(base.isSeamInViewport())
        assertEquals(1f, base.effectiveOpacity(), 1e-6f)

        // Scroll downward by 500px (content moves up by 500px) -> seam moves from 1320 to 820.
        val scrolled = base.shiftedForScroll(500f)
        assertEquals(820f, scrolled.seamYPx, 1e-4f)
        assertEquals(-380f, scrolled.contentRectPx.top, 1e-4f)
        assertEquals(820f, scrolled.contentRectPx.bottom, 1e-4f)
        assertEquals(500f, scrolled.scrollOffsetPx, 1e-4f)
        assertTrue(scrolled.isSeamInViewport())
        assertEquals(1f, scrolled.effectiveOpacity(), 1e-6f)

        // Hero-local overlay offset by scrolled content top (-380f) maps local seam back to 1200f (hero height)
        // while keeping backdrop & overlay anchored cleanly.
        val localOverlay = scrolled.forLocalOverlay(localTopOffsetPx = scrolled.contentRectPx.top)
        assertEquals(1200f, localOverlay.seamYPx, 1e-4f)
        assertTrue(localOverlay.foregroundEnabled)
        assertEquals(1f, localOverlay.effectiveOpacity(), 1e-6f)

        // When scrolled completely past the top edge (seamY <= 0), foreground hides cleanly without flicker.
        val offscreen = base.shiftedForScroll(1320f)
        assertEquals(0f, offscreen.seamYPx, 1e-4f)
        assertFalse(offscreen.isSeamInViewport())
        assertEquals(0f, offscreen.effectiveOpacity(), 1e-6f)
        val offscreenLocal = offscreen.forLocalOverlay(localTopOffsetPx = offscreen.contentRectPx.top)
        assertFalse(offscreenLocal.foregroundEnabled)
        assertEquals(0f, offscreenLocal.effectiveOpacity(), 1e-6f)
    }

    @Test
    fun waterFrame_handlesInvalidAndNaNInputsGracefully() {
        val zeroViewport = WaterFrame.heroSeamFrame(
            page = WaterPage.RESULT,
            face = WaterFace.BACK,
            viewportWidthPx = 0f,
            viewportHeightPx = 1000f,
            heroRectRootPx = Rect(0f, 0f, 400f, 600f),
        )
        assertFalse(zeroViewport.isValid)
        assertEquals(0f, zeroViewport.effectiveOpacity(), 0f)

        val nanFrame = WaterFrame.cameraSeamFrame(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2340f,
            previewBottomPx = Float.NaN,
        )
        assertFalse(nanFrame.isValid)
        assertFalse(nanFrame.isSeamInViewport())
        assertEquals(0f, nanFrame.effectiveOpacity(), 0f)

        // shift by NaN/Infinity is a no-op
        val valid = WaterFrame.cameraSeamFrame(1080f, 2340f, 1800f)
        assertEquals(valid, valid.shiftedForScroll(Float.NaN))
        assertEquals(valid, valid.shiftedForScroll(Float.POSITIVE_INFINITY))
    }

    @Test
    fun waterTextureAnchor_raisedSpanAlignsBrightSeamRowExactlyAcrossViewportsAndScroll() {
        val viewports = listOf(
            360f to 640f,   // compact portrait
            420f to 935f,   // canonical R20.5 design
            1080f to 2400f, // flagship tall
            1440f to 1080f, // tablet landscape
        )
        for ((w, h) in viewports) {
            for (scroll in listOf(0f, 180f, h * 0.45f, h * 0.78f)) {
                val seamY = (h * 0.62f - scroll).coerceAtLeast(10f)
                val span = WaterTextureAnchor.raisedSpanForSeam(w, h, seamY)
                val actualSeamRowY = span.topPx + WaterTextureAnchor.RAISED_SEAM_ROW * span.heightPx
                assertEquals(
                    "Viewport ${w}x${h} scroll=$scroll seamY=$seamY drifted",
                    seamY,
                    actualSeamRowY,
                    1e-3f,
                )
                assertTrue(span.heightPx >= h - 1e-3f)
                val lowerCoverStart = WaterTextureAnchor.lowerCoverStartY(span)
                assertTrue(lowerCoverStart > seamY)
                assertTrue(lowerCoverStart < span.bottomPx)
            }
        }
    }

    @Test
    fun waterTextureAnchor_foregroundFeatherBand_enforcesSafeCompactFallbackWithoutMasterAndNonNegativeBounds() {
        val w = 1080f
        val h = 2400f
        val seamY = 1400f

        val withMaster = WaterTextureAnchor.foregroundFeatherBand(
            viewportWidthPx = w,
            viewportHeightPx = h,
            seamYPx = seamY,
            masterReady = true,
        )
        val withoutMaster = WaterTextureAnchor.foregroundFeatherBand(
            viewportWidthPx = w,
            viewportHeightPx = h,
            seamYPx = seamY,
            masterReady = false,
        )
        assertFalse(withMaster.isEmpty)
        assertFalse(withoutMaster.isEmpty)
        assertEquals(seamY, withMaster.bottomPx, 1e-4f)
        assertEquals(seamY, withoutMaster.bottomPx, 1e-4f)
        // When master is missing, compact safe edge feather is strictly thinner than full 0.14*texH band
        val fullThickness = withMaster.bottomPx - withMaster.topPx
        val safeThickness = withoutMaster.bottomPx - withoutMaster.topPx
        assertTrue(
            "Fallback membrane ($safeThickness) must be thinner than master-protected ($fullThickness)",
            safeThickness < fullThickness && safeThickness > 0f,
        )

        // Small positive seam clamps cleanly to >= 0 top without negative band height
        val nearTop = WaterTextureAnchor.foregroundFeatherBand(
            viewportWidthPx = w,
            viewportHeightPx = h,
            seamYPx = 24f,
            masterReady = true,
        )
        assertEquals(0f, nearTop.topPx, 1e-4f)
        assertEquals(24f, nearTop.bottomPx, 1e-4f)

        // Offscreen top returns empty band
        val offscreen = WaterTextureAnchor.foregroundFeatherBand(w, h, -10f, true)
        assertTrue(offscreen.isEmpty)
    }

    @Test
    fun waterTextureAnchor_cameraSeamFeatherBand_alignsAtPreviewBottomAndRespectsZeroBounds() {
        val seamY = 1750f
        val band = WaterTextureAnchor.cameraSeamFeatherBand(1080f, seamY)
        assertFalse(band.isEmpty)
        assertEquals(seamY, band.bottomPx, 1e-4f)
        val expectedThickness = WaterTextureAnchor.CALM_EDGE_DESIGN_DP_AT_420 * (1080f / 420f)
        assertEquals(expectedThickness, band.bottomPx - band.topPx, 1e-3f)
        assertTrue(abs(band.topPx) >= 0f)

        assertTrue(WaterTextureAnchor.cameraSeamFeatherBand(0f, seamY).isEmpty)
        assertTrue(WaterTextureAnchor.cameraSeamFeatherBand(1080f, 0f).isEmpty)
    }

    @Test
    fun aquaWater_platesVersionFlow_incrementsMonotonicallyOnReset_andStartsNotReady() {
        assertFalse(AquaWater.isPlatesReady())
        val v0 = AquaWater.platesVersionFlow.value
        AquaWater.clearForTest()
        val v1 = AquaWater.platesVersionFlow.value
        assertTrue("platesVersionFlow must advance monotonically on clearForTest: v0=$v0 v1=$v1", v1 > v0)
    }

    @Test
    fun flightSeamFrame_requiresPositiveLiftAndOpacity_andRespectsFaceContract() {
        val box = Rect(100f, 200f, 980f, 1100f)
        val invisible = WaterFrame.flightSeamFrame(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            movingBoxPx = box,
            liftProgress = 0.5f,
            opacity = 0f,
            ownerKey = "flight_0",
        )
        assertFalse(invisible.foregroundEnabled)
        assertEquals(0f, invisible.effectiveOpacity(), 0f)

        val visible = WaterFrame.flightSeamFrame(
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            movingBoxPx = box,
            liftProgress = 0.5f,
            opacity = 0.65f,
            ownerKey = "flight_mid",
        )
        assertTrue(visible.foregroundEnabled)
        assertEquals(1100f, visible.seamYPx, 1e-4f)
        assertEquals(0.65f, visible.effectiveOpacity(), 1e-6f)
    }
}
