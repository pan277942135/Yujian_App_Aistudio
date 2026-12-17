package com.yujian.ai.ui.home.aquaglass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.home.HomeCameraButton
import com.yujian.ai.ui.home.HomeMotionState

/**
 * R1-01 — capture entry.
 *
 * The previous implementation copied the permission/guide/transition logic and painted the frozen
 * `dynamic_highlight_mask.png` (an L-channel grayscale image, (0,0)=0) with `Image`, which produced
 * the grey rectangular plate seen on device and pushed the highlight far above the frozen .06 alpha.
 * Both are gone.
 *
 * What is left is a *geometry adapter*: the verified `HomeCameraButton` (frozen capture-control
 * CAPTURE_BUTTON_IDLE artwork, breathing, sweep, camera-provider prewarm, permission, first-run
 * guide, haptic, re-entry guard, back-cancel, `CaptureNavigationTransition`) is hosted at the V2.2
 * optical geometry. There is exactly one capture state machine and one click path.
 */
@Composable
internal fun AquaGlassCaptureCta(
    layout: AquaGlassLayout,
    maps: AquaGlassFrozenMaps,
    motionState: HomeMotionState,
    onIdentify: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Artwork slot: the frozen CTA box (228 x 220 px reference). The capture button draws a square, so
    // the box is the square that contains the frozen artwork and `opticalRatio` carries the frozen
    // 201 px optical sphere inside it. ART / optical / touch stay three different sizes.
    val artVisualDp = maxOf(layout.ctaArt.width, layout.ctaArt.height)
    val opticalRatio = (layout.ctaOpticalDp / artVisualDp).coerceIn(0.5f, 1f)
    val touchDp = maxOf(layout.ctaTouchDp, 48f)

    Box(
        modifier = modifier
            .testTag("aqua-home-cta")
            .size(artVisualDp.dp),
    ) {
        HomeCameraButton(
            onClick = onIdentify,
            motionState = motionState,
            visualSize = artVisualDp.dp,
            touchTargetSize = touchDp.dp,
            opticalRatio = opticalRatio,
            modifier = Modifier.testTag("aqua-home-cta-button"),
        )
    }
}
