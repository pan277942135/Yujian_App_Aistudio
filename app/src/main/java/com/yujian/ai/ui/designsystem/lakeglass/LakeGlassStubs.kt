package com.yujian.ai.ui.designsystem.lakeglass

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

data class LakeGlassEffectParameters(
    val blurRadius: Float = 24f,
    val frostAlpha: Float = 0.72f,
    val tintColor: Color = Color(0xFFDCEEEB),
    val causticsEnabled: Boolean = false,
    val causticsAmount: Float = 0.018f,
    val sunlightEnabled: Boolean = false,
    val sunlightAmount: Float = 0.010f,
    val dropletsEnabled: Boolean = false,
    val dropletAmount: Float = 6f,
    val motionEnabled: Boolean = false,
    val drop01Enabled: Boolean = true,
    val drop02Enabled: Boolean = true,
    val drop03Enabled: Boolean = true,
) {
    val anyEffectEnabled: Boolean
        get() = causticsEnabled || sunlightEnabled || dropletsEnabled || motionEnabled

    fun bounded(): LakeGlassEffectParameters = copy(
        causticsAmount = causticsAmount.coerceIn(0f, 0.035f),
        sunlightAmount = sunlightAmount.coerceIn(0f, 0.018f),
        dropletAmount = dropletAmount.coerceIn(0f, 12f),
    )

    companion object {
        val STATIC_DEFAULT = LakeGlassEffectParameters()
    }
}

@Composable
fun LakeGlassBackgroundHost(
    modifier: Modifier = Modifier,
    parameters: LakeGlassEffectParameters = LakeGlassEffectParameters(),
    effectParameters: LakeGlassEffectParameters = parameters,
    allowOptionalAgsl: Boolean = false,
    onFirstFrame: ((Long, Long, Long) -> Unit)? = null,
) {
    LaunchedEffect(Unit) {
        onFirstFrame?.invoke(1L, 1L, 0L)
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFFCDE8E6),
                        effectParameters.tintColor,
                        Color(0xFFF1F8F7),
                    ),
                ),
            ),
    )
}

fun releaseLakeGlassAssetCache() = Unit

internal fun decodeSampledLakeGlassBitmap(
    bitmap: Bitmap?,
): Bitmap? = bitmap
