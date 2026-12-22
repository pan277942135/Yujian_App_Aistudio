package com.yujian.ai.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.ui.designsystem.lakeglass.LakeGlassBackgroundHost
import com.yujian.ai.ui.home.aquaglass.AquaGlassAssets
import com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate

/** Shared Aqua Glass V6 environment behind the protected live preview and capture controls (B01). */
@Composable
internal fun CaptureFrostedBackground(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val plate = remember(context.applicationContext) {
        SharedAquaGlassPlate.current() ?: runCatching {
            val opts = BitmapFactory.Options().apply { inScaled = false }
            BitmapFactory.decodeResource(context.applicationContext.resources, AquaGlassAssets.cleanPlateV6, opts)
                ?.asImageBitmap()
        }.getOrNull()?.also { SharedAquaGlassPlate.register(it) }
    }
    if (plate != null) {
        Canvas(modifier = modifier.fillMaxSize()) {
            SharedAquaGlassPlate.drawCover(this, plate)
            drawRect(
                brush = Brush.verticalGradient(
                    0.0f to Color(0x14FFFFFF),
                    0.40f to Color(0x00000000),
                    1.0f to Color(0x2011454F),
                ),
            )
        }
    } else {
        LakeGlassBackgroundHost(modifier = modifier)
    }
}

