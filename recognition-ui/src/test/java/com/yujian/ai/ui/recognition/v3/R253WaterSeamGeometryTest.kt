package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R25.3-02/05: a single un-clipped Hero layout rect drives the water seam for both Result
 * (keyboard / IME) and Detail (LazyColumn scroll), including the Hero-local foreground transform.
 */
class R253WaterSeamGeometryTest {

    @Test
    fun keyboardShrinkKeepsHeroFullRectAndSeamUnchanged() {
        val heroRoot = Rect(0f, 0f, 1080f, 1200f)
        val fullViewport = WaterSeamGeometry.fromRootRects(
            heroRootRect = heroRoot,
            rootViewportRootRect = Rect(0f, 0f, 1080f, 2340f),
        )
        // IME raises: root viewport shrinks, but the photo's stable layout rect does not.
        val imeViewport = WaterSeamGeometry.fromRootRects(
            heroRootRect = heroRoot,
            rootViewportRootRect = Rect(0f, 0f, 1080f, 1300f),
        )

        assertEquals(1200f, fullViewport.waterSeamY, 0.001f)
        assertEquals(1200f, imeViewport.waterSeamY, 0.001f)
        assertEquals(fullViewport.heroFullRect, imeViewport.heroFullRect)
        assertEquals(1200f, fullViewport.toWaterFrame(WaterPage.RESULT, WaterFace.FRONT).seamYPx, 0.001f)
        assertEquals(1200f, imeViewport.toWaterFrame(WaterPage.RESULT, WaterFace.FRONT).seamYPx, 0.001f)
        assertEquals(2340f, fullViewport.toWaterFrame(WaterPage.RESULT, WaterFace.FRONT).viewportHeightPx, 0.001f)
        assertEquals(1300f, imeViewport.toWaterFrame(WaterPage.RESULT, WaterFace.FRONT).viewportHeightPx, 0.001f)
    }

    @Test
    fun clippedVisibleRectIsOnlyForClippingAndSeamAlwaysUsesFullHeroBottom() {
        // Root starts below an inset; Hero is partly above the root top after scrolling.
        val rootRoot = Rect(0f, 80f, 1080f, 2420f)
        val heroRoot = Rect(0f, -320f, 1080f, 800f)
        val geometry = WaterSeamGeometry.fromRootRects(heroRoot, rootRoot)

        assertEquals(Rect(0f, -400f, 1080f, 720f), geometry.heroFullRect)
        assertEquals(Rect(0f, 0f, 1080f, 720f), geometry.heroVisibleRect)
        assertEquals(720f, geometry.waterSeamY, 0.001f)
        assertFalse(geometry.isSeamAboveViewport)
        assertTrue(geometry.isSeamInViewport)

        val frame = geometry.toWaterFrame(WaterPage.DETAIL, WaterFace.FRONT, masterReady = true)
        assertEquals(720f, frame.seamYPx, 0.001f)
        assertEquals(-400f, frame.contentRectPx.top, 0.001f)
        assertEquals(720f, frame.contentRectPx.bottom, 0.001f)
        assertTrue(frame.foregroundEnabled)

        // Foreground converts root -> Hero local exactly once.
        val local = frame.forHeroLocalOverlay()
        assertEquals(0f, local.contentRectPx.top, 0.001f)
        assertEquals(1120f, local.seamYPx, 0.001f)
        assertEquals(geometry.heroLocalHeightPx, local.seamYPx - local.contentRectPx.top, 0.001f)
    }

    @Test
    fun scrollingPastTopProducesNoSecondMembrane() {
        val geometry = WaterSeamGeometry.fromRootRects(
            heroRootRect = Rect(0f, -1500f, 1080f, -300f),
            rootViewportRootRect = Rect(0f, 0f, 1080f, 2340f),
        )
        assertEquals(-300f, geometry.waterSeamY, 0.001f)
        assertEquals(Rect.Zero, geometry.heroVisibleRect)
        assertTrue(geometry.isSeamAboveViewport)

        val frame = geometry.toWaterFrame(WaterPage.DETAIL, WaterFace.FRONT, masterReady = true)
        assertFalse(frame.foregroundEnabled)
        assertEquals(0f, frame.effectiveOpacity(), 0f)
        assertEquals(0f, frame.forHeroLocalOverlay().effectiveOpacity(), 0f)
    }

    @Test
    fun scrollingBackToTopRestoresSameSeamCoordinates() {
        val top = WaterSeamGeometry.fromRootRects(
            Rect(0f, 120f, 1080f, 1320f),
            Rect(0f, 0f, 1080f, 2340f),
        )
        val scrolled = WaterSeamGeometry.fromRootRects(
            Rect(0f, -680f, 1080f, 520f),
            Rect(0f, 0f, 1080f, 2340f),
        )
        val backToTop = WaterSeamGeometry.fromRootRects(
            Rect(0f, 120f, 1080f, 1320f),
            Rect(0f, 0f, 1080f, 2340f),
        )
        assertEquals(top.waterSeamY, scrolled.waterSeamY + 800f, 0.001f)
        assertEquals(top, backToTop)
        assertEquals(
            top.toWaterFrame(WaterPage.DETAIL, WaterFace.BACK).seamYPx,
            backToTop.toWaterFrame(WaterPage.DETAIL, WaterFace.BACK).seamYPx,
            0.001f,
        )
    }
}