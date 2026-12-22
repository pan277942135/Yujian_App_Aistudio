package com.yujian.ai.ui.designsystem.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import com.yujian.ai.recognition.ui.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.haptic.YuJianHaptic
import com.yujian.ai.ui.designsystem.haptic.rememberYuJianHaptic
import com.yujian.ai.ui.designsystem.motion.YuJianMotion
import com.yujian.ai.ui.designsystem.motion.rememberYuJianInfiniteTransition
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.home.CaptureVisualTokens
import com.yujian.ai.ui.home.CaptureNavigationTransition
import com.yujian.ai.ui.home.captureIdleBreathScale
import kotlin.math.PI
import kotlin.math.sin

private val CaptureVisualSize = 56.dp
private val CaptureIconSize = 24.dp
private val RasterCaptureVisualSize = 64.dp

/** Frozen idle art belongs to the capture control, not to an Orb renderer. */
object YuJianCaptureButtonAssets {
    // Alpha > 128 spans 320/384 of this frozen texture. The optical reference
    // fills 238/240 of its slot. Preserve the touch target and layout diameter.
    const val GlassTextureScale = (238f / 240f) * (384f / 320f)

    val HOME_IDLE: Int get() = R.drawable.ai_orb_camera_activated_v1
}

/** Frozen Empty Home V2 raster masters, passed by the home renderer. */
data class YuJianCaptureButtonRasterAssets(
    val base: ImageBitmap,
    val goldRimSweep: ImageBitmap,
    val breathGlow: ImageBitmap,
)

/** Scene-clock values keep Empty Home idle effects phase-independent. */
data class YuJianCaptureButtonRasterMotion(
    val breathScale: Float,
    val breathGlowAlpha: Float,
    val sweepRotationDegrees: Float,
    val sweepAlpha: Float,
)

/**
 * Native Core UI V1 capture control.
 *
 * Defaults remain density-based for shared callers. Empty Home may supply a
 * reference-space visual/touch size so its raster master lands on the exact
 * Frozen V2 bbox without changing other capture-button call sites.
 */
@Composable
fun YuJianCaptureButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String = "开始识鱼",
    motionEnabled: Boolean = true,
    rasterAssets: YuJianCaptureButtonRasterAssets? = null,
    rasterMotion: YuJianCaptureButtonRasterMotion? = null,
    visualSize: Dp? = null,
    touchTargetSize: Dp? = null,
    visualModifier: Modifier = Modifier,
    frozenVisual: Boolean = false,
    @androidx.annotation.DrawableRes frozenVisualResource: Int = R.drawable.capture_button_main_v1,
    onCaptureHaptic: (() -> Unit)? = null,
    clickElapsedMs: Long? = null,
    cameraReady: Boolean = false,
) {
    val haptic = rememberYuJianHaptic()
    val effectiveMotionEnabled = motionEnabled && !rememberYuJianReduceMotion()
    val (rimProgress, breathingScale) = if (effectiveMotionEnabled && rasterMotion == null) {
        val transition = rememberYuJianInfiniteTransition(label = "YuJianCaptureButton")
        val localRimProgress by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = YuJianMotion.captureRimSweepSpec(),
            label = "GoldRimSweep",
        )
        val localBreathingScale by transition.animateFloat(
            initialValue = 1f,
            targetValue = YuJianMotion.CaptureBreathingMaxScale,
            animationSpec = YuJianMotion.captureBreathingSpec(),
            label = "CaptureBreathing",
        )
        localRimProgress to localBreathingScale
    } else {
        0f to 1f
    }
    val sweepAlpha = sin(rimProgress * PI.toFloat()).coerceAtLeast(0f)
    val visualScale = if (effectiveMotionEnabled) rasterMotion?.breathScale ?: breathingScale else 1f
    val visibleSweepAlpha = if (effectiveMotionEnabled) rasterMotion?.sweepAlpha ?: sweepAlpha else 0f
    val resolvedVisualSize = visualSize
        ?: if (rasterAssets != null) RasterCaptureVisualSize else CaptureVisualSize
    val textureScale = if (frozenVisual && frozenVisualResource == YuJianCaptureButtonAssets.HOME_IDLE)
        YuJianCaptureButtonAssets.GlassTextureScale else 1f
    val resolvedTouchTarget = touchTargetSize ?: YuJianSpacing.captureTouchTarget
    val idleProgress = if (frozenVisual && effectiveMotionEnabled && clickElapsedMs == null) {
        val idle = rememberYuJianInfiniteTransition(label = "CaptureIdleGlint")
        val value by idle.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(CaptureVisualTokens.IdleCycleMs, easing = LinearEasing), RepeatMode.Restart),
            label = "CaptureIdleCycle",
        )
        value
    } else 0f
    val idleBreathProgress = if (frozenVisual && effectiveMotionEnabled && clickElapsedMs == null) {
        val idle = rememberYuJianInfiniteTransition(label = "CaptureIdleBreathing")
        val value by idle.animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(
                tween(CaptureVisualTokens.IdleBreathCycleMs, easing = LinearEasing),
                RepeatMode.Restart,
            ),
            label = "CaptureIdleBreathingCycle",
        )
        value
    } else 0f
    val clickCycle = clickElapsedMs?.let { CaptureVisualTokens.clickRippleProgress(it) }
    val pressScale = clickElapsedMs?.let(CaptureNavigationTransition::pressScale) ?: 1f
    val resolvedPressScale = clickElapsedMs?.let {
        if (CaptureNavigationTransition.active.value) CaptureNavigationTransition.transitionScale(it) else pressScale
    } ?: pressScale

    Box(
        modifier = modifier
            .size(resolvedTouchTarget)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            }
            .clickable(enabled = enabled) {
                if (onCaptureHaptic != null) onCaptureHaptic()
                else haptic.perform(YuJianHaptic.Feedback.LightImpact)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(resolvedVisualSize)
                .then(visualModifier)
                .graphicsLayer {
                    scaleX = if (frozenVisual) resolvedPressScale * captureIdleBreathScale(idleBreathProgress) * textureScale else visualScale
                    scaleY = if (frozenVisual) scaleX else visualScale
                    alpha = 1f // Visual integrity is independent of whether interaction is enabled.
                }
                .then(if (frozenVisual) Modifier else Modifier.shadow(1.dp, CircleShape, clip = false)),
            contentAlignment = Alignment.Center,
        ) {
            if (frozenVisual) {
                Image(
                    painter = painterResource(frozenVisualResource),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (rasterAssets != null) {
                val glowAlpha = if (effectiveMotionEnabled) rasterMotion?.breathGlowAlpha ?: 0f else 0f
                Image(
                    bitmap = rasterAssets.breathGlow,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = glowAlpha },
                )
                Image(
                    bitmap = rasterAssets.base,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
                if (visibleSweepAlpha > 0f) {
                    Image(
                        bitmap = rasterAssets.goldRimSweep,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            alpha = visibleSweepAlpha
                            rotationZ = rasterMotion?.sweepRotationDegrees ?: (-110f + rimProgress * 360f)
                        },
                    )
                }
            } else {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 1.dp.toPx()
                    drawCircle(color = YuJianColors.LakeWhite)
                    drawCircle(
                        color = YuJianColors.MorningGold.copy(alpha = 0.76f),
                        style = Stroke(width = stroke),
                    )
                    if (visibleSweepAlpha > 0f) {
                        drawArc(
                            color = YuJianColors.MorningGold.copy(alpha = 0.82f * visibleSweepAlpha),
                            startAngle = -110f + rimProgress * 360f,
                            sweepAngle = 56f,
                            useCenter = false,
                            style = Stroke(width = stroke * 1.35f, cap = StrokeCap.Round),
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = YuJianColors.DeepInk,
                    modifier = Modifier.size(CaptureIconSize),
                )
            }
        }
        if (frozenVisual && (effectiveMotionEnabled || clickCycle != null)) {
            CaptureButtonOptics(
                visualSize = resolvedVisualSize * textureScale,
                progress = clickCycle ?: idleProgress,
                click = clickCycle != null,
                cameraReady = cameraReady,
                sceneTimeMs = CaptureNavigationTransition.continuousSceneTimeMs(),
                modifier = Modifier.size(resolvedVisualSize + 76.dp),
            )
        }
    }
}
