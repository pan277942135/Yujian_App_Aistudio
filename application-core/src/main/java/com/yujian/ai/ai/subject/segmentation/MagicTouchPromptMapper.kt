package com.yujian.ai.ai.subject.segmentation

import com.yujian.ai.ai.NormalizedFishBox

/** Maps the real YOLOX detector box into positive InteractiveSegmenter prompts. */
object MagicTouchPromptMapper {
    const val SOURCE = "DETECTOR_BBOX_POSITIVE_STROKE"
    const val COORDINATE_SPACE = "CANONICAL_EXIF_NORMALIZED_PHOTO"
    const val MIN_DETECTOR_CONFIDENCE = 0.45f
    const val MIN_DETECTION_WIDTH_PX = 35
    const val MIN_DETECTION_HEIGHT_PX = 35

    data class Mapping(
        val strokes: List<SegmentationPromptStroke>,
        val points: List<SegmentationPoint>,
        val detectorBox: NormalizedFishBox,
        val source: String = SOURCE,
        val coordinateSpace: String = COORDINATE_SPACE,
    )

    fun map(
        detectorBox: NormalizedFishBox,
        detectorConfidence: Float,
        photoWidth: Int,
        photoHeight: Int,
    ): Mapping {
        require(detectorBox.isValidNormalized()) { "MAGICTOUCH_PROMPT_DETECTOR_BOX_INVALID" }
        require(detectorConfidence.isFinite() && detectorConfidence >= MIN_DETECTOR_CONFIDENCE) {
            "MAGICTOUCH_PROMPT_DETECTOR_CONFIDENCE_LOW"
        }
        require(photoWidth > 0 && photoHeight > 0) { "MAGICTOUCH_PROMPT_PHOTO_DIMENSIONS_INVALID" }
        val pixelWidth = (detectorBox.width * photoWidth).toInt()
        val pixelHeight = (detectorBox.height * photoHeight).toInt()
        require(pixelWidth >= MIN_DETECTION_WIDTH_PX && pixelHeight >= MIN_DETECTION_HEIGHT_PX) {
            "MAGICTOUCH_PROMPT_DETECTOR_BOX_TOO_SMALL"
        }

        val points = if (detectorBox.width >= detectorBox.height) {
            listOf(0.32f, 0.50f, 0.68f).map { fraction ->
                SegmentationPoint(detectorBox.x1 + detectorBox.width * fraction, (detectorBox.y1 + detectorBox.y2) / 2f)
            }
        } else {
            listOf(0.32f, 0.50f, 0.68f).map { fraction ->
                SegmentationPoint((detectorBox.x1 + detectorBox.x2) / 2f, detectorBox.y1 + detectorBox.height * fraction)
            }
        }
        val stroke = SegmentationPromptStroke(
            mode = SegmentationStrokeMode.POSITIVE,
            points = points,
            completed = true,
            source = SegmentationPromptSource.DETECTOR,
        )
        return Mapping(listOf(stroke), points, detectorBox)
    }
}
