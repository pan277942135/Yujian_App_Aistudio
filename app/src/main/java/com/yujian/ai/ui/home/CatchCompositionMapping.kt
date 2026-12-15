package com.yujian.ai.ui.home

import com.yujian.ai.catches.CatchCompositionHint
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishBoxCoordinateSpace
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.PhotoExifOrientation

/**
 * KF00 V2.0: bridges the plain, storage-friendly [CatchCompositionHint] to the display-only
 * geometry contract used by the frozen crop planner. Returns null (never a fabricated box) when
 * the stored numbers cannot be trusted, so the caller degrades to natural fusion.
 */
internal fun CatchCompositionHint.toFishPhotoBoundingBox(): FishPhotoBoundingBox? {
    if (!isValid) return null
    return FishPhotoBoundingBox(
        box = NormalizedFishBox(x1 = left, y1 = top, x2 = right, y2 = bottom),
        confidence = confidence,
        coordinateSpace = when (coordinateSpace) {
            CatchCompositionHint.COORDINATE_SPACE_EXIF -> FishBoxCoordinateSpace.RAW_EXIF_SOURCE
            else -> FishBoxCoordinateSpace.DISPLAY_ORIENTED
        },
        exifOrientation = PhotoExifOrientation.fromValue(exifOrientation),
        version = version,
    )
}