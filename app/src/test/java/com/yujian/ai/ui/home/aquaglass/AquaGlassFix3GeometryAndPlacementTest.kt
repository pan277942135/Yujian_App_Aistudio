package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ui.imagery.PhotoCropRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AquaGlassFix3GeometryAndPlacementTest {
    @Test fun missingBothMetricsReleasesPhotoAreaWithoutMovingCardEdge() {
        val double = AquaGlassCardGeometryPx.solve(240f, 320f, 2f, 1f, 26, 54)
        val empty = AquaGlassCardGeometryPx.solve(240f, 320f, 2f, 1f, 26, null)
        assertEquals(double.width, empty.width)
        assertEquals(double.height, empty.height)
        assertEquals(double.radius, empty.radius, 0f)
        assertTrue(empty.panelHeight < double.panelHeight)
        assertTrue(empty.panelTop > double.panelTop)
        assertTrue(double.signedDistance(0f, 0f) > 0f)
        assertTrue(double.signedDistance(double.width / 2f, 0f) <= 0.01f)
    }

    @Test fun noTextFieldsCollapsesTheInformationPanelToTheWaveEdge() {
        val empty = AquaGlassCardGeometryPx.solve(240f, 320f, 2f, 1f, 0, null)
        assertEquals(0f, empty.panelHeight, 0f)
        assertEquals(empty.height.toFloat(), empty.panelTop, 0f)
        assertEquals(0f, empty.waveAmplitude, 0f)
        assertTrue(!empty.panelVisible)
    }

    @Test fun safePlacementCanUseIntermediateScaleAndMovesSubjectAboveWave() {
        val box = PhotoCropRect(420f, 50f, 760f, 620f)
        val placement = aquaGlassMaximumSafePlacement(
            1000, 1500, 0f, 0f, 240f, 320f, box,
            AquaGlassBox(0f, 240f, 240f, 320f),
        )
        assertNotNull(placement)
        val p = placement!!
        val cover = maxOf(240f / 1000, 320f / 1500)
        assertEquals(cover, p.scale, 0.00001f)
        val centeredTop = (320f - 1500f * p.scale) / 2f
        val subjectTop = centeredTop + p.offsetY + box.top * p.scale
        val subjectBottom = centeredTop + p.offsetY + box.bottom * p.scale
        assertTrue(subjectTop >= 2f)
        assertTrue(subjectBottom < 237f)
    }

    @Test fun placementUsesLargestScaleAllowedByTheWave() {
        val fish = PhotoCropRect(0f, 0f, 1000f, 1500f)
        val panel = AquaGlassBox(0f, 150f, 240f, 320f)
        val placement = aquaGlassMaximumSafePlacement(1000, 1500, 0f, 0f, 240f, 320f, fish, panel)
        assertNotNull(placement)
        val scale = placement!!.scale
        assertTrue(scale > 0f)
        assertTrue(scale < maxOf(240f / 1000, 320f / 1500))
        assertNotNull(aquaGlassPlacementAtScale(1000, 1500, 0f, 0f, 240f, 320f, fish, panel, scale))
        assertTrue(
            aquaGlassPlacementAtScale(1000, 1500, 0f, 0f, 240f, 320f, fish, panel, scale + 0.0001f) == null,
        )
    }
}
