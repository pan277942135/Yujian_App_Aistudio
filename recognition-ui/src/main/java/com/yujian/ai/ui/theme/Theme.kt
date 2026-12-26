package com.yujian.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

private val YujianColorScheme = lightColorScheme(
    primary = WaterTeal,
    onPrimary = Color.White,
    primaryContainer = SoftWater,
    onPrimaryContainer = DeepInk,
    secondary = WarmOrange,
    background = WarmBackground,
    onBackground = DeepInk,
    surface = CardWhite,
    onSurface = DeepInk,
    onSurfaceVariant = MutedInk,
    surfaceVariant = SoftWater,
    scrim = DeepInk,
    outline = Hairline,
)

@Composable
fun YujianTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = YujianColorScheme,
        typography = androidx.compose.material3.Typography(
            headlineMedium = androidx.compose.ui.text.TextStyle(fontSize = 28.sp, lineHeight = 35.sp),
            titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 21.sp, lineHeight = 28.sp),
            bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        ),
        content = content,
    )
}
