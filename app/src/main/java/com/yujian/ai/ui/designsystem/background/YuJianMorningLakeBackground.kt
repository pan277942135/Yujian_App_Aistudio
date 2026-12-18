package com.yujian.ai.ui.designsystem.background

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

enum class YuJianMorningLakeVariant {
    DEFAULT,
    DATA,
    GUIDE,
}

@Composable
fun YuJianMorningLakeBackground(
    variant: YuJianMorningLakeVariant = YuJianMorningLakeVariant.DEFAULT,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = when (variant) {
        YuJianMorningLakeVariant.DATA -> listOf(
            Color(0xFFDCEEEB),
            Color(0xFFEEF6F5),
            Color(0xFFF6FAF9),
        )
        YuJianMorningLakeVariant.GUIDE -> listOf(
            Color(0xFFD3EAE9),
            Color(0xFFE7F3F2),
            Color(0xFFF4F9F9),
        )
        YuJianMorningLakeVariant.DEFAULT -> listOf(
            Color(0xFFD7ECEA),
            Color(0xFFECF6F5),
            Color(0xFFF5FAFA),
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(colors)),
        content = content,
    )
}
