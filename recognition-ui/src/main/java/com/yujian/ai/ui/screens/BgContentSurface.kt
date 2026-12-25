package com.yujian.ai.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate

/**
 * R25.4 shared static Aqua Glass backdrop for Result, Detail, and sibling content surfaces.
 *
 * Reactively observes [SharedAquaGlassPlate.plateFlow] and uses a tone-matched static Aqua Glass
 * gradient before the plate finishes registering — never swapping from a mismatched morning-lake
 * drawable or drawing dynamic water waves/membranes.
 */
@Composable
fun BgContentSurface(modifier: Modifier = Modifier) {
    val plate by SharedAquaGlassPlate.plateFlow.collectAsState()
    Canvas(modifier.fillMaxSize()) {
        val resolved = plate
        if (resolved != null) {
            SharedAquaGlassPlate.drawCover(this, resolved)
        } else {
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0xFF9EE6EA),
                    0.5f to Color(0xFF6FD3DD),
                    1.0f to Color(0xFF2FA4B6),
                ),
            )
        }
        drawRect(
            brush = Brush.verticalGradient(
                0.0f to Color(0x16FFFFFF),
                0.42f to Color(0x00000000),
                1.0f to Color(0x1C11454F),
            ),
        )
    }
}
