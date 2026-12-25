package com.yujian.ai.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.yujian.ai.ui.recognition.v3.AquaWater
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate
import com.yujian.ai.ui.recognition.v3.WaterFace
import com.yujian.ai.ui.recognition.v3.WaterFrame
import com.yujian.ai.ui.recognition.v3.WaterPage

/**
 * R255-06 shared static Aqua Glass backdrop for Result, Detail, and sibling content surfaces.
 *
 * When [seamYPx] is provided and the frozen R20.5 plates are ready, renders the single complete
 * static `r205_raised` water-fold backdrop (`wavePhase = 0f`) anchored directly at the measured
 * Hero↔form seam — zero dynamic waves, zero second waterline, zero separation membrane.
 * Falls back cleanly to the static [SharedAquaGlassPlate] or tone-matched gradient.
 */
@Composable
fun BgContentSurface(
    modifier: Modifier = Modifier,
    seamYPx: Float? = null,
) {
    val plate by SharedAquaGlassPlate.plateFlow.collectAsState()
    val platesVersion by AquaWater.platesVersionFlow.collectAsState()
    Canvas(modifier.fillMaxSize()) {
        val _version = platesVersion
        val anchoredSeam = seamYPx
        if (anchoredSeam != null && anchoredSeam.isFinite() && _version >= 0 && AquaWater.isPlatesReady()) {
            val frame = WaterFrame.heroSeamFrame(
                page = WaterPage.RESULT,
                face = WaterFace.FRONT,
                viewportWidthPx = size.width,
                viewportHeightPx = size.height,
                heroRectRootPx = Rect(0f, 0f, size.width, anchoredSeam),
                liftProgress = 1f,
                wavePhase = 0f,
                opacity = 1f,
                masterReady = false,
                foregroundEnabled = false,
                ownerKey = "static_backdrop",
            )
            if (AquaWater.drawAnchored(this, frame)) {
                return@Canvas
            }
        }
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
