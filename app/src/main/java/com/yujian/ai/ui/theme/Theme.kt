package com.yujian.ai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val WarmBackground = Color(0xFFF3F8F7)
val CardWhite = Color(0xFFFCFEFE)
val DeepInk = Color(0xFF18324A)
val MutedInk = Color(0xFF5D7682)
val FishGreen = Color(0xFF2B6F6C)
val WaterTeal = Color(0xFF1D6A73)
val SoftWater = Color(0xFFE4F1EF)
val Hairline = Color(0xFFD5E3E3)
val Achievement = Color(0xFFEBD39D)
val AchievementInk = Color(0xFF75571E)

private val YujianColorScheme = lightColorScheme(
    primary = WaterTeal,
    onPrimary = Color.White,
    secondary = FishGreen,
    onSecondary = Color.White,
    tertiary = Achievement,
    onTertiary = AchievementInk,
    background = WarmBackground,
    onBackground = DeepInk,
    surface = CardWhite,
    onSurface = DeepInk,
    surfaceVariant = SoftWater,
    onSurfaceVariant = MutedInk,
    outline = Hairline,
)

@Composable
fun YujianTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = YujianColorScheme,
        content = content,
    )
}
