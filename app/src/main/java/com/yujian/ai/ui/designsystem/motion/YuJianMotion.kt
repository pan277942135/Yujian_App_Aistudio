package com.yujian.ai.ui.designsystem.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

object YuJianMotion {
    val calmEasing: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    const val CarouselDiscoverHintDelayMillis = 480
    const val CarouselDiscoverHintOutDurationMillis = 320
    const val CarouselDiscoverHintReturnDurationMillis = 380
    const val CarouselDiscoverHintOffsetDp = 16f
}
