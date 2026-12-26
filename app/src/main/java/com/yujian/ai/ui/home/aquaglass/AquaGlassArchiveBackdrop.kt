package com.yujian.ai.ui.home.aquaglass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import com.yujian.ai.ui.home.HomeMotionState

/**
 * Static Aqua Glass V6 data-home backdrop shared by the My Catches archive timeline and day detail
 * screens. Reuses the exact Home `AquaGlassBackdrop` data-home branch (`detail = false`) so shader
 * brightness, caustics, and viewport crop match Home, while suppressing bubbles, water lift, save
 * flight, and ambient animation loops. Never recycles shared frozen bitmaps.
 */
@Composable
internal fun AquaGlassStaticArchiveBackdrop(
    modifier: Modifier = Modifier,
) {
    val mapsLoadState = rememberAquaGlassFrozenMapsLoadState(retryNonce = 0)
    val maps = (mapsLoadState.value as? AquaGlassMapsLoadState.Ready)?.maps
    if (maps == null) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color(0xFFBFE9EA),
                        0.55f to Color(0xFF9EE6EA),
                        1f to Color(0xFF69CDD8),
                    ),
                )
                .testTag("archive_aqua_backdrop_loading"),
        )
        return
    }
    val capability = remember(maps) { resolveAquaGlassCapability(maps) }
    val staticMotion = remember {
        HomeMotionState().apply {
            running = false
            reduceMotion = true
            sceneTimeNanos = 0L
        }
    }
    CompositionLocalProvider(
        LocalSaveFlight provides null,
        LocalLanding provides null,
    ) {
        AquaGlassBackdrop(
            maps = maps,
            capability = capability,
            motionState = staticMotion,
            transition = null,
            detail = false,
            showBubbles = false,
            modifier = modifier
                .fillMaxSize()
                .testTag("archive_aqua_backdrop"),
        )
    }
}
