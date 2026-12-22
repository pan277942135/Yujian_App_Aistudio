package com.yujian.ai.ui.home

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

internal fun Modifier.captureHomeExit(): Modifier =
    graphicsLayer { alpha = CaptureNavigationTransition.homeAlpha() }
