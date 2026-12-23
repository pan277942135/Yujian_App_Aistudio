package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ui.imagery.FishBoxCoordinateSpace
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import com.yujian.ai.ui.recognition.result.RecognitionResultGeometryResolver
import com.yujian.ai.ui.recognition.result.RecognitionResultVisualState
import kotlin.math.roundToInt

/**
 * Result hero card & title geometry in viewport pixels, derived from the same
 * [RecognitionResultGeometryResolver] contract used by `RecognitionResultScreenContent`.
 */
data class FishResultHeroPlacement(
    val heroRectPx: Rect,
    val titleCenterPx: Offset,
    val titleWidthPx: Float,
    val heroAspect: Float,
)

/**
 * Subject-safe framing decision shared across Reveal K11 handoff and Result Face A.
 * When [sharedCropRect] is non-null, K11 and Result Face A both crop strictly to that rect
 * (never a blind center crop). When null, full-frame FIT + same-source backdrop fusion is kept
 * so edge-touching / vertical / full-frame fish never have head or tail sliced off.
 */
data class FishResultFramingDecision(
    val mode: FishPhotoDisplayMode,
    val sharedCropRect: Rect?,
    val heroAspect: Float,
)

object FishResultFramingPlanner {

    fun photoHeight(heightOverWidth: Float): Int =
        (397f + 34f * (heightOverWidth - 1f)).coerceIn(390f, 420f).roundToInt()

    fun resolvePlacementPx(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        density: Float,
        safeTopPx: Float = 0f,
        safeStartPx: Float = 0f,
        safeEndPx: Float = 0f,
        safeBottomPx: Float = 0f,
        state: RecognitionResultVisualState = RecognitionResultVisualState.HIGH,
        heightOverWidth: Float = 1f,
    ): FishResultHeroPlacement {
        val d = viewportWidthPx / 420f
        val heroWidth = viewportWidthPx
        val heroHeight = photoHeight(heightOverWidth) * d
        val heroRect = Rect(0f, 0f, heroWidth, heroHeight)
        val titleWidth = 152*d
        val titleCenter = Offset(106*d, heroHeight + 30*d)
        return FishResultHeroPlacement(
            heroRectPx = heroRect,
            titleCenterPx = titleCenter,
            titleWidthPx = titleWidth,
            heroAspect = heroWidth / heroHeight,
        )
    }

    /**
     * Plans Result Face A & K11 crop from the EXIF-upright photo size, target hero aspect,
     * and the Attempt's trusted detector bounding box (no blind center crop).
     */
    fun planSubjectSafeCrop(
        photoWidthPx: Int,
        photoHeightPx: Int,
        targetAspect: Float,
        primaryDetection: FishDetection?,
    ): FishResultFramingDecision {
        val safeW = photoWidthPx.coerceAtLeast(1)
        val safeH = photoHeightPx.coerceAtLeast(1)
        val safeAspect = targetAspect.takeIf { it.isFinite() && it > 0.1f } ?: (322f / 210f)
        val boundingBox = primaryDetection?.let { det ->
            FishPhotoBoundingBox(
                box = det.box,
                confidence = det.confidence.coerceIn(0f, 1f),
                coordinateSpace = FishBoxCoordinateSpace.DISPLAY_ORIENTED,
                version = "v24-result-handoff",
            )
        }
        val plan = FishPhotoCropPlanner.plan(
            sourceWidthPx = safeW,
            sourceHeightPx = safeH,
            targetAspectRatio = safeAspect,
            boundingBox = boundingBox,
        )
        val cropRect = if (plan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL && plan.cropRect != null) {
            val c = plan.cropRect
            Rect(c.left, c.top, c.right, c.bottom)
        } else {
            null
        }
        return FishResultFramingDecision(
            mode = plan.mode,
            sharedCropRect = cropRect,
            heroAspect = safeAspect,
        )
    }
}
