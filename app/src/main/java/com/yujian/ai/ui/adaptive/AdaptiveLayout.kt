package com.yujian.ai.ui.adaptive

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class AdaptiveWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

@Immutable
data class SafeDrawingInsetsDp(
    val start: Dp = 0.dp,
    val top: Dp = 0.dp,
    val end: Dp = 0.dp,
    val bottom: Dp = 0.dp,
)

@Immutable
data class AdaptiveLayoutProfile(
    val widthClass: AdaptiveWidthClass,
    val safeWidthDp: Float,
    val safeHeightDp: Float,
    val horizontalContentInsetDp: Float,
    val accessibilityFontScale: Boolean,
    val fontScale: Float = 1f,
)

@Composable
fun rememberSafeDrawingInsets(): SafeDrawingInsetsDp {
    val padding = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    return SafeDrawingInsetsDp(
        start = padding.calculateStartPadding(direction),
        top = padding.calculateTopPadding(),
        end = padding.calculateEndPadding(direction),
        bottom = padding.calculateBottomPadding(),
    )
}

fun resolveAdaptiveLayoutProfile(
    windowWidthDp: Float,
    windowHeightDp: Float,
    fontScale: Float = 1f,
    safeInsets: SafeDrawingInsetsDp = SafeDrawingInsetsDp(),
): AdaptiveLayoutProfile {
    val safeW = (windowWidthDp - safeInsets.start.value - safeInsets.end.value).coerceAtLeast(1f)
    val safeH = (windowHeightDp - safeInsets.top.value - safeInsets.bottom.value).coerceAtLeast(1f)
    val widthClass = when {
        safeW >= 840f -> AdaptiveWidthClass.EXPANDED
        safeW >= 600f -> AdaptiveWidthClass.MEDIUM
        else -> AdaptiveWidthClass.COMPACT
    }
    val horizontalInset = when (widthClass) {
        AdaptiveWidthClass.EXPANDED -> 32f
        AdaptiveWidthClass.MEDIUM -> 24f
        AdaptiveWidthClass.COMPACT -> if (safeW < 360f) 16f else 20f
    }
    return AdaptiveLayoutProfile(
        widthClass = widthClass,
        safeWidthDp = safeW,
        safeHeightDp = safeH,
        horizontalContentInsetDp = horizontalInset,
        accessibilityFontScale = fontScale >= 1.15f,
        fontScale = fontScale,
    )
}

@Composable
fun rememberAdaptiveLayoutProfile(
    windowWidth: Dp,
    windowHeight: Dp,
): AdaptiveLayoutProfile {
    val safeInsets = rememberSafeDrawingInsets()
    val fontScale = LocalDensity.current.fontScale
    return resolveAdaptiveLayoutProfile(
        windowWidthDp = windowWidth.value,
        windowHeightDp = windowHeight.value,
        fontScale = fontScale,
        safeInsets = safeInsets,
    )
}

fun requiredTextBlockHeightDp(
    lineHeightSp: Float,
    lineCount: Int,
    fontScale: Float,
): Float = lineHeightSp * lineCount.coerceAtLeast(1) * fontScale.coerceAtLeast(1f)
