package com.yujian.ai.ui.recognition

import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionImageTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionContourViewportGeometryTest {
    @Test
    fun photoNormalizedContourMapsThroughTheCurrentPhotoTransform() {
        val transform = RecognitionImageTransform(
            sourceWidthPx = 1_000,
            sourceHeightPx = 1_000,
            viewportWidthPx = 1_000f,
            viewportHeightPx = 1_000f,
            contentScaleMode = RecognitionContentScaleMode.FIT,
            scale = 1f,
            translationX = 0f,
            translationY = 0f,
            drawnWidth = 1_000f,
            drawnHeight = 1_000f,
            visibleSourceRect = com.yujian.ai.ui.identify.NormalizedSourceRect(0f, 0f, 1f, 1f),
        )
        val contour = listOf(
            RecognitionContourSegment(.2f, .25f, .6f, .25f, .3f, .25f, .5f, .25f, beginsContour = true),
            RecognitionContourSegment(.6f, .25f, .4f, .75f, .5f, .35f, .5f, .65f),
            RecognitionContourSegment(.4f, .75f, .2f, .25f, .3f, .65f, .3f, .35f, closesContour = true),
        )

        val geometry = recognitionContourToViewportGeometry(
            contour = contour,
            transform = transform,
        )

        assertEquals(3, geometry.size)
        assertEquals(200f, geometry.first().start.x, .01f)
        assertEquals(250f, geometry.first().start.y, .01f)
        assertEquals(600f, geometry.first().end.x, .01f)
        assertEquals(250f, geometry.first().end.y, .01f)
        assertEquals(400f, geometry.last().start.x, .01f)
        assertEquals(750f, geometry.last().start.y, .01f)
        assertEquals(200f, geometry.last().end.x, .01f)
        assertEquals(250f, geometry.last().end.y, .01f)
    }

    @Test
    fun openOrInvalidContourDoesNotEnterTheGlRenderer() {
        val transform = RecognitionImageTransform(
            1_000, 1_000, 1_000f, 1_000f, RecognitionContentScaleMode.FIT,
            1f, 0f, 0f, 1_000f, 1_000f,
            com.yujian.ai.ui.identify.NormalizedSourceRect(0f, 0f, 1f, 1f),
        )

        assertTrue(
            recognitionContourToViewportGeometry(
                contour = listOf(RecognitionContourSegment(0f, 0f, 1f, 0f, beginsContour = true)),
                transform = transform,
            ).isEmpty(),
        )
        assertTrue(
            recognitionContourToViewportGeometry(
                contour = emptyList(),
                transform = transform,
            ).isEmpty(),
        )
    }
}
