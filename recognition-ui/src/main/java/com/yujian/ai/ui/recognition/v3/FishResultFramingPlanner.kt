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

    /**
     * Exact Result screen placement matching `RecognitionResultScreenContent`:
     * TopBar (`safeTop + 56dp`) -> `Spacer(8dp)` -> `ResultHeroViewport` -> `Spacer(12dp)` -> `SpeciesIdentityRow`.
     */
    fun resolvePlacementPx(
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        density: Float,
        safeTopPx: Float = 0f,
        safeStartPx: Float = 0f,
        safeEndPx: Float = 0f,
        safeBottomPx: Float = 0f,
        state: RecognitionResultVisualState = RecognitionResultVisualState.HIGH,
    ): FishResultHeroPlacement {
        val d = density.coerceAtLeast(1f)
        val safeWidthDp = ((viewportWidthPx - safeStartPx - safeEndPx) / d).coerceAtLeast(1f).roundToInt()
        val safeHeightDp = ((viewportHeightPx - safeTopPx - safeBottomPx) / d).coerceAtLeast(1f).roundToInt()
        val geometry = RecognitionResultGeometryResolver.resolve(
            windowWidthDp = safeWidthDp,
            contentHeightDp = safeHeightDp,
            state = state,
        )
        val contentMaxW = (RecognitionResultGeometryResolver.MAX_CONTENT_WIDTH_DP * d)
        val availableContentW = (viewportWidthPx - safeStartPx - safeEndPx).coerceAtLeast(1f)
        val contentOriginX = safeStartPx + ((availableContentW - minOf(availableContentW, contentMaxW)) * 0.5f)
        val heroLeft = contentOriginX + geometry.horizontalMarginDp * d
        val heroWidth = (geometry.heroWidthDp * d).coerceAtLeast(1f)
        val heroHeight = (geometry.heroHeightDp * d).coerceAtLeast(1f)
        // YuJianBackCenterTitleTopBar has statusBarInset (safeTopPx) + top padding (8dp) + minHeight (56dp),
        // followed by Spacer(8dp) before ResultHeroViewport.
        val topBarBottom = safeTopPx + 8f * d + 56f * d
        val heroTop = topBarBottom + 8f * d
        val heroRect = Rect(heroLeft, heroTop, heroLeft + heroWidth, heroTop + heroHeight)
        val titleTop = heroRect.bottom + 12f * d
        val titleWidth = (heroWidth * 0.48f).coerceAtLeast(48f * d)
        val titleCenter = Offset(heroRect.left + titleWidth * 0.5f, titleTop + 18f * d)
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
