package com.yujian.ai.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.yujian.ai.ui.designsystem.background.YuJianMorningLakeBackground
import com.yujian.ai.ui.designsystem.background.YuJianMorningLakeVariant
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate

/** Shared content backdrop used by App and recognition/result screens (B01: Aqua Glass V6). */
@Composable
fun BgContentSurface() {
    val plate = SharedAquaGlassPlate.current()
    if (plate != null) {
        Canvas(Modifier.fillMaxSize()) {
            SharedAquaGlassPlate.drawCover(this, plate)
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0x16FFFFFF),
                    0.42f to Color(0x00000000),
                    1.0f to Color(0x1C11454F),
                ),
            )
        }
    } else {
        YuJianMorningLakeBackground(variant = YuJianMorningLakeVariant.CONTENT)
    }
}

