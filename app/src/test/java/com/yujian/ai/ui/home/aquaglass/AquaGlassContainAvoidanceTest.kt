package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ui.imagery.PhotoCropRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R3 FINAL FIX2 P0-02: translate-first / scale-second panel avoidance on the FULL subject box.
 */
class AquaGlassContainAvoidanceTest {

    private val panel = AquaGlassBox(left = 0f, top = 240f, right = 200f, bottom = 300f)

    private fun solve(
        srcW: Int = 100,
        srcH: Int = 200,
        box: PhotoCropRect? = PhotoCropRect(10f, 10f, 90f, 190f),
        panelRect: AquaGlassBox = panel,
        mediaH: Float = 300f,
    ) = aquaGlassContainAvoidance(
        mediaLeftDp = 0f,
        mediaTopDp = 0f,
        mediaWidthDp = 200f,
        mediaHeightDp = mediaH,
        sourceWidthPx = srcW,
        sourceHeightPx = srcH,
        subjectBoxPx = box,
        panelRectCardDp = panelRect,
    )

    @Test
    fun `no subject box means identity placement`() {
        val r = solve(box = null)
        assertEquals(1f, r.scaleFactor, 0f)
        assertEquals(0f, r.offsetYDp, 0f)
        assertFalse(r.engaged)
    }

    @Test
    fun `subject clear of panel does not move`() {
        // box bottom maps well above panel top 240.
        val r = solve(box = PhotoCropRect(10f, 10f, 90f, 120f))
        assertEquals(0f, r.offsetYDp, 0f)
        assertEquals(1f, r.scaleFactor, 0f)
        assertEquals(0f, r.occlusionAfter!!, 0.001f)
    }

    @Test
    fun `translation is preferred when head room exists`() {
        // Landscape letterboxed photo: enough top slack to slide up without scaling.
        val r = solve(
            srcW = 200,
            srcH = 100,
            box = PhotoCropRect(10f, 20f, 190f, 90f),
            panelRect = AquaGlassBox(0f, 170f, 200f, 300f),
        )
        assertFalse("translation should suffice: factor=${r.scaleFactor}", r.scaledToFit)
        assertEquals(1f, r.scaleFactor, 0.001f)
        assertTrue("expected upward offset, was ${r.offsetYDp}", r.offsetYDp < -1f)
        assertTrue(r.occlusionAfter!! <= 0.02f)
    }

    @Test
    fun `scale is used only when translation cannot clear the panel`() {
        // Tall photo fills the viewport: the fish cannot translate up without leaving the media
        // top, so a bounded uniform shrink is the second step.
        val r = solve()
        assertTrue("expected scale-down, factor=${r.scaleFactor}", r.scaledToFit)
        assertTrue(r.scaleFactor < 0.999f)
        assertTrue(r.scaleFactor >= AVOIDANCE_MIN_SCALE_FACTOR)
        assertTrue(r.offsetYDp < 0f)
        assertTrue(
            "residual occlusion ${r.occlusionAfter} should be near zero",
            r.occlusionAfter!! <= AquaGlassReference.PANEL_OCCLUSION_LIMIT + 0.02f,
        )
    }

    @Test
    fun `panel without horizontal overlap never moves the photo`() {
        val sidePanel = AquaGlassBox(left = 300f, top = 0f, right = 500f, bottom = 300f)
        val r = solve(panelRect = sidePanel)
        assertEquals(0f, r.offsetYDp, 0f)
        assertFalse(r.engaged)
    }

    @Test
    fun `invalid geometry is identity rather than a crash`() {
        val r = aquaGlassContainAvoidance(
            mediaLeftDp = 0f, mediaTopDp = 0f, mediaWidthDp = 0f, mediaHeightDp = 0f,
            sourceWidthPx = 100, sourceHeightPx = 100, subjectBoxPx = null,
            panelRectCardDp = panel,
        )
        assertEquals(AquaGlassContainAvoidance.Identity, r)
    }
}
