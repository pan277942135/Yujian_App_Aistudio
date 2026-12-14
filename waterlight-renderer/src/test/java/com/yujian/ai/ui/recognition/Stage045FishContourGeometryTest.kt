package com.yujian.ai.ui.recognition

import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometry
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage045FishContourGeometryTest {
    @Test
    fun contourSamplingRequiresClosedConnectedMaskGeometryAndHonorsProgress() {
        val contour = closedContour()
        assertTrue(stage045ContourPolyline(contour, 0f).isEmpty())

        val partial = stage045ContourPolyline(contour, 1f / 3f)
        val complete = stage045ContourPolyline(contour, 1f)
        assertTrue(partial.size >= 2)
        assertEquals(contour.first().start, partial.first())
        assertFalse(partial.last() == contour.first().start)
        assertTrue(complete.size >= 4)
        assertEquals(complete.first(), complete.last())

        val disconnected = contour.toMutableList().apply {
            this[1] = this[1].copy(start = WaterLightPathPoint(80f, 80f))
        }
        assertTrue(stage045ContourPolyline(disconnected, 1f).isEmpty())
        assertTrue(stage045ContourPolyline(contour.take(2), 1f).isEmpty())
    }

    @Test
    fun contourStagesBindToOneThirdTwoThirdsAndCompletePath() {
        assertEquals(1f / 3f, requireNotNull(stage045ContourTargetProgress(RecognitionSceneStage.CONTOUR_A)), 0.0001f)
        assertEquals(2f / 3f, requireNotNull(stage045ContourTargetProgress(RecognitionSceneStage.CONTOUR_B)), 0.0001f)
        assertEquals(1f, requireNotNull(stage045ContourTargetProgress(RecognitionSceneStage.CONTOUR_C)), 0f)
        assertEquals(null, stage045ContourTargetProgress(RecognitionSceneStage.FISH_GOLD_PEAK))
    }

    @Test
    fun contourRibbonProducesFiniteViewportNdcVertices() {
        val points = stage045ContourPolyline(closedContour(), 1f)
        val vertices = stage045FishContourRibbonVertices(
            points = points,
            viewportWidthPx = 100f,
            viewportHeightPx = 100f,
            widthPx = 4f,
            colorMix = 1.3f,
            vertexAlpha = 1.2f,
            phase = 2.5f,
        )

        assertEquals(points.size * 16, vertices.size)
        assertTrue(vertices.all(Float::isFinite))
        val vertexPairs = vertices.toList().chunked(8).map { it.take(2) }
        assertTrue(vertexPairs.flatten().all { it in -1.1f..1.1f })
        assertTrue(vertices.toList().chunked(8).all { it[4] == 1f && it[5] == 1f })
        assertTrue(stage045FishContourRibbonVertices(points, 1f, 100f, 4f, 0f, 1f, 0f).isEmpty())
    }

    private fun closedContour(): List<WaterLightPathGeometry> {
        val a = WaterLightPathPoint(15f, 50f)
        val b = WaterLightPathPoint(50f, 15f)
        val c = WaterLightPathPoint(85f, 50f)
        val d = WaterLightPathPoint(50f, 85f)
        return listOf(
            WaterLightPathGeometry(a, WaterLightPathPoint(20f, 30f), WaterLightPathPoint(30f, 20f), b),
            WaterLightPathGeometry(b, WaterLightPathPoint(70f, 20f), WaterLightPathPoint(80f, 30f), c),
            WaterLightPathGeometry(c, WaterLightPathPoint(80f, 70f), WaterLightPathPoint(70f, 80f), d),
            WaterLightPathGeometry(d, WaterLightPathPoint(30f, 80f), WaterLightPathPoint(20f, 70f), a),
        )
    }
}
