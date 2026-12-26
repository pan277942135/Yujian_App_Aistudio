package com.yujian.ai.ui.fishguide

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val GoldProgressStart = Color(0xFFBC892A)
private val GoldProgressEnd = Color(0xFFEABF5A)
private val ProgressTrackColor = Color(0x38083D40)

@Composable
fun FishGuideProgress(
    fraction: Float,
    modifier: Modifier = Modifier,
    reduceMotion: Boolean = false,
    durationMillis: Int = 300,
) {
    val progress by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = if (reduceMotion) 80 else durationMillis),
        label = "FishGuideDiscoveryProgress",
    )
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(FishGuideR2Tokens.PROGRESS_H.dp)
            .clip(shape)
            .background(ProgressTrackColor),
    ) {
        if (progress > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .clip(shape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(GoldProgressStart, GoldProgressEnd),
                        ),
                    ),
            )
        }
    }
}
