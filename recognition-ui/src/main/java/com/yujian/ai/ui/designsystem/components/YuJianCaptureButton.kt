package com.yujian.ai.ui.designsystem.components

import androidx.compose.animation.core.animateFloat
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
import androidx.compose.ui.graphics.asImageBitmap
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
import com.yujian.ai.ui.home.CaptureNavigationTransition
import kotlin.math.PI
import kotlin.math.sin

private val CaptureVisualSize = 56.dp
private val CaptureIconSize = 24.dp
private val RasterCaptureVisualSize = 64.dp

/** Frozen idle art belongs to the capture control, not to an Orb renderer. */
object YuJianCaptureButtonAssets {
    // R21.2 V8: r212_crystal.png is 240x240 RGBA with alpha>128 spanning 1..238.
    // Direct 1.0x texture scale (legacy 1.19x transparent-border compensation removed).
    const val GlassTextureScale = R212CrystalSpec.TEXTURE_SCALE
    const val VisibleDiameterRatio = R212CrystalSpec.VISIBLE_RATIO

    val HOME_IDLE: Int get() = R.drawable.r212_crystal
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
 * Defaults remain density-based for shared callers. When [frozenVisual] is true,
 * the button renders the single unified R21.2 crystal shutter artwork at texture
 * scale 1.0 with continuous foreground annulus highlights.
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
    @androidx.annotation.DrawableRes frozenVisualResource: Int = R.drawable.r212_crystal,
    onCaptureHaptic: (() -> Unit)? = null,
    clickElapsedMs: Long? = null,
    transitionElapsedMs: Long? = null,
    cameraReady: Boolean = false,
    shadowStyle: R212CrystalShadowStyle = R212CrystalShadowStyle.NONE,
    crystalImageOverride: ImageBitmap? = null,
) {
    val haptic = rememberYuJianHaptic()
    val effectiveMotionEnabled = motionEnabled && !rememberYuJianReduceMotion()
    val (rimProgress, breathingScale) = if (!frozenVisual && effectiveMotionEnabled && rasterMotion == null) {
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
    val resolvedTouchTarget = touchTargetSize ?: YuJianSpacing.captureTouchTarget

    // Scale rules: NEVER stack camera press (106%) and home->camera transition (120%).
    val resolvedScale = when {
        !frozenVisual -> visualScale
        transitionElapsedMs != null -> CaptureNavigationTransition.transitionScale(transitionElapsedMs)
        clickElapsedMs != null -> CaptureNavigationTransition.pressScale(clickElapsedMs)
        else -> 1f
    }
    val crystalTimeSec by rememberR212CrystalTimeSec(motionEnabled = frozenVisual && effectiveMotionEnabled)
    val context = androidx.compose.ui.platform.LocalContext.current
    val crystalBitmap = if (frozenVisual) {
        crystalImageOverride ?: androidx.compose.runtime.remember(context, frozenVisualResource) {
            val opts = android.graphics.BitmapFactory.Options().apply { inScaled = false }
            android.graphics.BitmapFactory.decodeResource(context.resources, frozenVisualResource, opts)
                ?.asImageBitmap()
        }
    } else {
        null
    }

    Box(
        modifier = modifier
            .size(resolvedTouchTarget)
            .semantics {
                this.contentDescription = contentDescription
                role = Role.Button
            }
            .clickable(
                interactionSource = androidx.compose.runtime.remember {
                    androidx.compose.foundation.interaction.MutableInteractionSource()
                },
                indication = null,
                enabled = enabled,
            ) {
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
                    scaleX = resolvedScale
                    scaleY = resolvedScale
                    alpha = 1f // Visual integrity is independent of whether interaction is enabled.
                }
                .then(if (frozenVisual) Modifier else Modifier.shadow(1.dp, CircleShape, clip = false)),
            contentAlignment = Alignment.Center,
        ) {
            if (frozenVisual) {
                Canvas(Modifier.fillMaxSize()) {
                    val diam = size.minDimension
                    drawR212CrystalShutter(
                        image = crystalBitmap,
                        center = center,
                        boxDiameter = diam,
                        timeSec = crystalTimeSec,
                        alpha = 1f,
                        shine = 1f,
                        shadowStyle = shadowStyle,
                        transitionScale = resolvedScale,
                    )
                }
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
    }
}
