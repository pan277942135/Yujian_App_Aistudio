package com.yujian.ai.ai.subject.segmentation

import com.yujian.ai.ai.NormalizedFishBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MagicTouchPromptMapperTest {
    @Test
    fun buildsPositivePointsOnlyFromCanonicalDetectorBoxAcrossPhotoGeometries() {
        val cases = listOf(
            Triple(1080, 1440, NormalizedFishBox(.18f, .12f, .78f, .88f)),
            Triple(4000, 3000, NormalizedFishBox(.06f, .24f, .92f, .62f)),
            Triple(2048, 2048, NormalizedFishBox(.31f, .22f, .55f, .91f)),
        )

        cases.forEach { (width, height, box) ->
            val mapping = MagicTouchPromptMapper.map(box, .87f, width, height)
            assertEquals("DETECTOR_BBOX_POSITIVE_STROKE", mapping.source)
            assertEquals("CANONICAL_EXIF_NORMALIZED_PHOTO", mapping.coordinateSpace)
            assertEquals(box, mapping.detectorBox)
            assertEquals(1, mapping.strokes.size)
            assertEquals(SegmentationStrokeMode.POSITIVE, mapping.strokes.single().mode)
            assertEquals(SegmentationPromptSource.DETECTOR, mapping.strokes.single().source)
            assertEquals(3, mapping.points.size)
            mapping.points.forEach { point ->
                assertTrue(point.x in box.x1..box.x2)
                assertTrue(point.y in box.y1..box.y2)
                assertTrue(point.x in 0f..1f && point.y in 0f..1f)
            }
        }
    }

    @Test
    fun rejectsInvalidSmallAndLowConfidenceDetectorBoxes() {
        assertFailure("MAGICTOUCH_PROMPT_DETECTOR_BOX_INVALID") {
            MagicTouchPromptMapper.map(NormalizedFishBox(.8f, .2f, .1f, .9f), .9f, 1000, 1000)
        }
        assertFailure("MAGICTOUCH_PROMPT_DETECTOR_CONFIDENCE_LOW") {
            MagicTouchPromptMapper.map(NormalizedFishBox(.1f, .1f, .9f, .9f), .44f, 1000, 1000)
        }
        assertFailure("MAGICTOUCH_PROMPT_DETECTOR_BOX_TOO_SMALL") {
            MagicTouchPromptMapper.map(NormalizedFishBox(.1f, .1f, .12f, .14f), .9f, 1000, 1000)
        }
        assertFailure("MAGICTOUCH_PROMPT_PHOTO_DIMENSIONS_INVALID") {
            MagicTouchPromptMapper.map(NormalizedFishBox(.1f, .1f, .9f, .9f), .9f, 0, 1000)
        }
    }

    private fun assertFailure(code: String, block: () -> Unit) {
        val failure = runCatching(block).exceptionOrNull()
        assertTrue("Expected $code but got ${failure?.message}", failure is IllegalArgumentException)
        assertEquals(code, failure?.message)
    }
}
