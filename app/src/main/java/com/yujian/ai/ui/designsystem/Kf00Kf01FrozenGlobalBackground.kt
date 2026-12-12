package com.yujian.ai.ui.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import com.yujian.ai.R
import kotlin.math.abs
import kotlin.math.ln

/** Aspect-ratio variants derived from the frozen GLOBAL_WATER_BACKGROUND_V2_1 source. */
internal enum class Kf00Kf01BackgroundVariant(val widthToHeight: Float) {
    NINE_BY_SIXTEEN(9f / 16f),
    NINE_BY_EIGHTEEN(9f / 18f),
    NINE_BY_NINETEEN_HALF(9f / 19.5f),
    NINE_BY_TWENTY(9f / 20f),
    NINE_BY_TWENTY_ONE(9f / 21f),
}

internal fun resolveKf00Kf01BackgroundVariant(widthDp: Float, heightDp: Float): Kf00Kf01BackgroundVariant {
    require(widthDp > 0f && heightDp > 0f)
    val aspectRatio = widthDp / heightDp
    return Kf00Kf01BackgroundVariant.entries.minBy { variant ->
        abs(ln(aspectRatio / variant.widthToHeight))
    }
}

/**
 * KF00 and KF01 share the frozen global background. Other product surfaces keep
 * using their existing Lake Glass renderer. CenterCrop preserves the selected
 * source variant's aspect ratio on viewports between registered ratios.
 */
@Composable
internal fun Kf00Kf01FrozenGlobalBackground(modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier = modifier) {
        val variant = remember(maxWidth, maxHeight) {
            resolveKf00Kf01BackgroundVariant(maxWidth.value, maxHeight.value)
        }
        val resource = when (variant) {
            Kf00Kf01BackgroundVariant.NINE_BY_SIXTEEN ->
                R.drawable.kf00_kf01_global_water_background_v2_1_9x16
            Kf00Kf01BackgroundVariant.NINE_BY_EIGHTEEN ->
                R.drawable.kf00_kf01_global_water_background_v2_1_9x18
            Kf00Kf01BackgroundVariant.NINE_BY_NINETEEN_HALF ->
                R.drawable.kf00_kf01_global_water_background_v2_1_9x19_5
            Kf00Kf01BackgroundVariant.NINE_BY_TWENTY ->
                R.drawable.kf00_kf01_global_water_background_v2_1_9x20
            Kf00Kf01BackgroundVariant.NINE_BY_TWENTY_ONE ->
                R.drawable.kf00_kf01_global_water_background_v2_1_9x21
        }
        val alignment = if (maxWidth.value / maxHeight.value > variant.widthToHeight) {
            Alignment.TopCenter
        } else {
            Alignment.Center
        }
        Image(
            painter = painterResource(resource),
            contentDescription = null,
            modifier = Modifier.fillMaxSize().testTag("kf00-kf01-frozen-global-background"),
            contentScale = ContentScale.Crop,
            alignment = alignment,
        )
    }
}
