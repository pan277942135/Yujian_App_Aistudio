package com.yujian.ai.ui.fishguide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.yujian.ai.ui.home.aquaglass.AquaGlassStaticArchiveBackdrop

/**
 * Shared static Aqua Glass backdrop for Fish Guide Home and Species Detail.
 * Reuses the R3 `AquaGlassStaticArchiveBackdrop` (`detail = false`, `showBubbles = false`)
 * so both screens match Home's mint water-light surface with no grass, bubbles, scroll shift,
 * or double wave layer.
 */
@Composable
fun FishGuideBackground(
    modifier: Modifier = Modifier,
    showBackdrop: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        if (showBackdrop) AquaGlassStaticArchiveBackdrop(modifier = Modifier.fillMaxSize())
        content()
    }
}
