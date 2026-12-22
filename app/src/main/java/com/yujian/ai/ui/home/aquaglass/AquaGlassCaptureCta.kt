package com.yujian.ai.ui.home.aquaglass

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
    // Keep the artwork and handoff in the same coordinate system. The adaptive
    // layout can specify a smaller touch box; it cannot constrain the painted disc.
    val slot = maxOf(layout.ctaArt.width, layout.ctaArt.height)
    val artVisualDp = minOf(slot, layout.ctaOpticalDp)
    val touchDp = maxOf(layout.ctaTouchDp, artVisualDp, 48f)

    Box(
        modifier = modifier
            .testTag("aqua-home-cta")
            .size(slot.dp),
        contentAlignment = Alignment.Center,
    ) {
        HomeCameraButton(
            onClick = onIdentify,
            motionState = motionState,
            visualSize = artVisualDp.dp,
            touchTargetSize = touchDp.dp,
            opticalRatio = 1f,
            modifier = Modifier.testTag("aqua-home-cta-button"),
        )
    }
}
