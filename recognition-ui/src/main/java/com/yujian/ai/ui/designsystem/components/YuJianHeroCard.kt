package com.yujian.ai.ui.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.Text
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.haptic.rememberYuJianHaptic
import com.yujian.ai.ui.designsystem.radius.YuJianRadius
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography

enum class YuJianHeroVariant {
    HOME,
    DETAIL,
}

/**
 * KF00 V2.1 B: how the Hero's media/footer material is composed.
 *
 * [LEGACY_DECORATION] keeps the historical PNG shadow/gradient/outline layers stretched with
 * `ContentScale.FillBounds`. Those layers sit outside the rounded clip and deform with the card
 * box, which produced the reported colour bands, square corners and material seams.
 *
 * [KF00_NATIVE] drops the PNG decoration entirely and composes a continuous native backdrop,
 * a native bottom readability gradient and a native hairline border inside one clip boundary.
 */
enum class YuJianHeroMaterial {
    LEGACY_DECORATION,
    KF00_NATIVE,
}

/**
 * KF00 V2.1 B native material constants.
 *
 * The frozen contract asks for a bottom readability gradient covering the lowest ~34% of the
 * card, a single 16dp rounded clip for every visible layer and a native hairline border.
 */
internal const val YuJianHeroKf00GradientCoverage = 0.34f
private val YuJianHeroKf00CornerRadius = 16.dp
private val YuJianHeroKf00BorderWidth = 1.dp
private val YuJianHeroKf00BorderColor = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.16f)

data class YuJianHeroDecoration(
    val shadow: ImageBitmap? = null,
    val gradient: ImageBitmap? = null,
    val outline: ImageBitmap? = null,
)

private val HomeHeroHeight = 220.dp
private val DetailHeroHeight = 320.dp

/**
 * One dynamic catch Hero family for Home and FishRecordDetail.
 *
 * Consumers supply real or approved page-specific media through [media]; this
 * component never consumes a frozen full-page reference image as a card asset.
 */
@Composable
fun YuJianHeroCard(
    title: String,
    metadata: List<String>,
    variant: YuJianHeroVariant,
    modifier: Modifier = Modifier,
    heightOverride: androidx.compose.ui.unit.Dp? = null,
    contentInsetHorizontal: Dp = 0.dp,
    contentInsetVertical: Dp = 0.dp,
    footerPadding: Dp = YuJianSpacing.md,
    cornerRadius: Dp = YuJianRadius.extraLarge,
    footerPaddingHorizontal: Dp? = null,
    footerPaddingVertical: Dp? = null,
    footerContentFillWidth: Boolean = false,
    editLabel: String? = if (variant == YuJianHeroVariant.DETAIL) "编辑 >" else null,
    onClick: (() -> Unit)? = null,
    semanticsTag: String? = null,
    footerTag: String? = null,
    material: YuJianHeroMaterial = YuJianHeroMaterial.LEGACY_DECORATION,
    decoration: YuJianHeroDecoration = YuJianHeroDecoration(),
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
    mediaAction: (@Composable BoxScope.() -> Unit)? = null,
    media: @Composable BoxScope.() -> Unit = { YuJianHeroPlaceholder() },
    /**
     * KF00 V2.0 HOME-only dynamic opacity for the bottom readability gradient and the footer text.
     * Default `1f` keeps every other consumer (and the frozen static material) byte-identical: the
     * gradient values themselves never change, only how much of it is painted during a drag.
     */
    overlayAlpha: Float = 1f,
    /**
     * KF00 V2.0 optional press feedback. Default `1f` disables it, so existing consumers keep the
     * exact previous behaviour.
     */
    pressScale: Float = 1f,
) {
    val haptic = rememberYuJianHaptic()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val animatedPressScale by animateFloatAsState(
        targetValue = if (pressed && pressScale < 1f) pressScale else 1f,
        animationSpec = tween(durationMillis = if (pressed) 100 else 140),
        label = "hero-press-scale",
    )
    val interactionModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
        ) {
            if (variant == YuJianHeroVariant.DETAIL) haptic.performCardClick()
            onClick()
        }
    } else {
        Modifier
    }
    val clampedOverlayAlpha = overlayAlpha.coerceIn(0f, 1f)
    val tagModifier = semanticsTag?.let { Modifier.testTag(it) } ?: Modifier
    val footerTagModifier = footerTag?.let { Modifier.testTag(it) } ?: Modifier
    val height = heightOverride ?: if (variant == YuJianHeroVariant.HOME) HomeHeroHeight else DetailHeroHeight
    val nativeMaterial = material == YuJianHeroMaterial.KF00_NATIVE
    // KF00_NATIVE owns its frozen 16dp radius internally; the caller-supplied
    // cornerRadius only governs the legacy decoration path (KF01 zero regression).
    val shape = if (nativeMaterial) RoundedCornerShape(YuJianHeroKf00CornerRadius)
        else RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier.fillMaxWidth().height(height)
            .graphicsLayer {
                scaleX = animatedPressScale
                scaleY = animatedPressScale
            }
            .then(interactionModifier)
            .then(tagModifier),
    ) {
        // KF00 V2.1 B never stretches the legacy PNG shadow across the unclipped card box:
        // it either uses no decoration at all (native material) or the unchanged legacy path.
        if (!nativeMaterial) decoration.shadow?.let { shadow ->
            Image(shadow, null, Modifier.fillMaxSize().alpha(0.48f), contentScale = ContentScale.FillBounds)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = contentInsetHorizontal, vertical = contentInsetVertical)
                .clip(shape),
        ) {
            if (nativeMaterial) {
                // Continuous backdrop: letterboxed photo areas and every decoration edge share
                // one material, so `ContentScale.Fit` photos never show a hard seam or bare corner.
                Box(
                    modifier = Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            colors = listOf(
                                YuJianColors.LakeBlue,
                                YuJianColors.DeepLakeBlue,
                            ),
                        ),
                    ),
                )
            }
            media()
            if (nativeMaterial) {
                Box(
                    modifier = Modifier.fillMaxSize().alpha(clampedOverlayAlpha).background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to YuJianColors.DeepOverlay.copy(alpha = 0f),
                                (1f - YuJianHeroKf00GradientCoverage) to YuJianColors.DeepOverlay.copy(alpha = 0f),
                                (1f - YuJianHeroKf00GradientCoverage / 2f) to YuJianColors.DeepOverlay.copy(alpha = 0.26f),
                                1f to YuJianColors.DeepOverlay.copy(alpha = 0.58f),
                            ),
                        ),
                    ),
                )
            } else decoration.gradient?.let { gradient ->
                Image(gradient, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            } ?: Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        colors = listOf(
                            YuJianColors.DeepOverlay.copy(alpha = 0f),
                            YuJianColors.DeepOverlay.copy(alpha = 0.10f),
                            // Match the approved fish_card_gradient.png endpoint when the
                            // runtime asset bundle is not available yet.
                            YuJianColors.DeepOverlay.copy(alpha = 0.48f),
                        ),
                    ),
                ),
            )
            mediaAction?.invoke(this)
            Column(
                modifier = Modifier
                    .alpha(clampedOverlayAlpha)
                    .align(Alignment.BottomStart)
                    .then(if (footerContentFillWidth) Modifier.fillMaxWidth() else Modifier)
                    .padding(
                        horizontal = footerPaddingHorizontal ?: footerPadding,
                        vertical = footerPaddingVertical ?: footerPadding,
                    )
                    .then(footerTagModifier),
            ) {
                if (footerContent != null) {
                    footerContent()
                } else {
                    Text(text = title, style = YuJianTypography.heroTitle)
                    if (metadata.isNotEmpty()) {
                        Text(
                            text = metadata.joinToString(separator = " · "),
                            style = YuJianTypography.caption.copy(color = YuJianColors.OnDark),
                            modifier = Modifier.padding(top = YuJianSpacing.xs),
                        )
                    }
                }
            }
            if (nativeMaterial) {
                Box(
                    modifier = Modifier.fillMaxSize().border(
                        YuJianHeroKf00BorderWidth,
                        YuJianHeroKf00BorderColor,
                        shape,
                    ),
                )
            }
            if (editLabel != null) {
                Text(
                    text = editLabel,
                    style = YuJianTypography.caption.copy(color = YuJianColors.OnDark),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(footerPadding),
                )
            }
        }
        if (!nativeMaterial) decoration.outline?.let { outline ->
            Image(outline, null, Modifier.fillMaxSize().alpha(0.72f), contentScale = ContentScale.FillBounds)
        }
    }
}

@Composable
private fun BoxScope.YuJianHeroPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        YuJianColors.LakeBlue,
                        YuJianColors.DeepLakeBlue,
                        YuJianColors.LakeBlue.copy(alpha = 0.82f),
                    ),
                ),
            ),
    )
    Row(
        modifier = Modifier
            .align(Alignment.Center)
            .width(136.dp)
            .height(48.dp)
            .clip(YuJianRadius.pill)
            .background(YuJianColors.MistWhite.copy(alpha = 0.18f)),
    ) {}
}
