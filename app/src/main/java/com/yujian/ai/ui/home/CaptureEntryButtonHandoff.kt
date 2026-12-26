package com.yujian.ai.ui.home

import com.yujian.ai.ui.designsystem.components.YuJianCaptureButton
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonAssets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** One topmost render owner keeps the exact Home physical center through the 540ms handoff. */
@Composable
fun CaptureEntryButtonHandoff() {
    val active = CaptureNavigationTransition.active.value
    val sessionId = CaptureNavigationTransition.sessionId
    val elapsedMs by CaptureNavigationTransition.position
    val reduced = rememberYuJianReduceMotion()

    LaunchedEffect(active, sessionId, reduced) {
        if (active && reduced) {
            CaptureNavigationTransition.finish()
            return@LaunchedEffect
        }
        while (active && CaptureNavigationTransition.active.value) {
            withFrameNanos {
                if (!CaptureNavigationTransition.active.value) return@withFrameNanos
                val t = CaptureNavigationTransition.elapsedMs()
                CaptureNavigationTransition.position.value = t
                ShutterWaterWaveController.tick()
                if (if (CaptureNavigationTransition.reversing) t == 0L
                    else t >= CaptureNavigationTransition.HeroTotalTransitionMs) {
                    CaptureNavigationTransition.finish()
                }
            }
        }
    }
    if (!active || reduced) return
    val anchor = CaptureNavigationTransition.homeCenter
    if (!anchor.isSpecified || !anchor.x.isFinite() || !anchor.y.isFinite()) return

    var origin by remember { mutableStateOf(Offset.Zero) }
    val center = anchor - origin
    val diameter = CaptureNavigationTransition.homeDiameterDp.dp
    // 1.20x scale plus 36dp outward click water-light has reserved transparent bounds.
    val containerSize = diameter * 1.45f + 48.dp
    val half = with(LocalDensity.current) { containerSize.toPx() / 2f }

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(100f)
            .onGloballyPositioned { origin = it.positionInWindow() }
            .clearAndSetSemantics { },
    ) {
        val diameterPx = with(LocalDensity.current) { diameter.toPx() }
        val waterOwner = r3WaterOwner()
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            if (waterOwner == R3ShutterPulse.Owner.NAVIGATION) return@Canvas
            val routeProgress = (elapsedMs.toFloat() / CaptureNavigationTransition.HeroTotalTransitionMs.toFloat())
                .coerceIn(0f, 1f)
            val ripple = R24FineRipple.withRouteFade(
                R24FineRipple.sample(ms = elapsedMs.toFloat(), sMs = -1f, kind = "capture"),
                progress = routeProgress,
            )
            drawR24FineRipple(
                center = center,
                diameterPx = diameterPx,
                sample = ripple,
            )
        }
        Box(
            Modifier
                .offset { IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()) }
                .size(containerSize),
            contentAlignment = Alignment.Center,
        ) {
            YuJianCaptureButton(
                onClick = {},
                motionEnabled = true,
                visualSize = diameter,
                touchTargetSize = diameter,
                frozenVisual = true,
                frozenVisualResource = YuJianCaptureButtonAssets.HOME_IDLE,
                cameraReady = true,
                onCaptureHaptic = {},
                transitionElapsedMs = elapsedMs,
                shadowStyle = com.yujian.ai.ui.designsystem.components.R212CrystalShadowStyle.TRANSITION,
            )
        }
    }
}
