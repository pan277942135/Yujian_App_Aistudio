package com.yujian.ai.ui.designsystem.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import com.yujian.ai.ui.designsystem.color.YuJianColors
import com.yujian.ai.ui.designsystem.glass.MistGlass
import com.yujian.ai.ui.designsystem.glass.YuJianGlassLevel
import com.yujian.ai.ui.designsystem.radius.YuJianRadius
import com.yujian.ai.ui.designsystem.spacing.YuJianSpacing
import com.yujian.ai.ui.designsystem.typography.YuJianTypography

@Composable
fun YuJianGlassCard(
    modifier: Modifier = Modifier,
    level: YuJianGlassLevel = YuJianGlassLevel.Medium,
    shape: Shape = YuJianRadius.glassCard,
    contentPadding: PaddingValues = PaddingValues(YuJianSpacing.md),
    content: @Composable ColumnScope.() -> Unit,
) {
    MistGlass(
        modifier = modifier,
        level = level,
        shape = shape,
        contentPadding = contentPadding,
    ) {
        Column(content = content)
    }
}

enum class YuJianPrimaryButtonTone {
    Default,
    Primary,
    Gold,
}

enum class YuJianActionButtonVariant {
    PRIMARY,
    SECONDARY_STRONG,
    SECONDARY,
}

@Composable
fun YuJianPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: YuJianPrimaryButtonTone = YuJianPrimaryButtonTone.Default,
    variant: YuJianActionButtonVariant = YuJianActionButtonVariant.PRIMARY,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    val effectiveEnabled = enabled && !loading
    if (variant == YuJianActionButtonVariant.SECONDARY) {
        OutlinedButton(
            onClick = onClick,
            enabled = effectiveEnabled,
            shape = YuJianRadius.button,
            border = androidx.compose.foundation.BorderStroke(1.dp, YuJianColors.GlassBorder),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = YuJianColors.GlassWhite,
                contentColor = YuJianColors.DeepInk,
            ),
            modifier = modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = YuJianColors.DeepInk,
                )
                Spacer(Modifier.width(8.dp))
            } else if (leadingIcon != null) {
                leadingIcon()
                Spacer(Modifier.width(6.dp))
            }
            Text(text = text, style = YuJianTypography.buttonText.copy(color = YuJianColors.DeepInk))
        }
        return
    }

    val containerColor = when {
        tone == YuJianPrimaryButtonTone.Gold -> YuJianColors.MorningGold
        variant == YuJianActionButtonVariant.SECONDARY_STRONG -> YuJianColors.DeepLakeBlue
        else -> YuJianColors.LakeBlue
    }
    val contentColor = if (tone == YuJianPrimaryButtonTone.Gold) YuJianColors.DeepInk else YuJianColors.OnDark

    Button(
        onClick = onClick,
        enabled = effectiveEnabled,
        shape = YuJianRadius.button,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = containerColor.copy(alpha = 0.45f),
            disabledContentColor = contentColor.copy(alpha = 0.65f),
        ),
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = contentColor,
            )
            Spacer(Modifier.width(8.dp))
        } else if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(6.dp))
        }
        Text(text = text, style = YuJianTypography.buttonText.copy(color = contentColor))
    }
}

enum class YuJianTextActionRole {
    NORMAL,
    STRONG,
    MUTED,
}

enum class YuJianTextActionTone {
    ON_LIGHT,
    DEFAULT,
    ON_MEDIA,
}

@Composable
fun YuJianTextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    role: YuJianTextActionRole = YuJianTextActionRole.NORMAL,
    tone: YuJianTextActionTone = YuJianTextActionTone.ON_LIGHT,
    showChevron: Boolean = false,
    enabled: Boolean = true,
) {
    val textColor = when (tone) {
        YuJianTextActionTone.ON_MEDIA -> YuJianColors.OnDark
        YuJianTextActionTone.ON_LIGHT, YuJianTextActionTone.DEFAULT -> when (role) {
            YuJianTextActionRole.STRONG -> YuJianColors.LakeBlue
            YuJianTextActionRole.MUTED -> YuJianColors.TextSecondary
            YuJianTextActionRole.NORMAL -> YuJianColors.TextPrimary
        }
    }
    Row(
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(YuJianRadius.button)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = text,
            style = YuJianTypography.buttonText.copy(
                color = textColor,
                fontWeight = if (role == YuJianTextActionRole.STRONG) FontWeight.SemiBold else FontWeight.Medium,
            ),
        )
        if (showChevron) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

enum class YuJianIconActionFamily {
    UTILITY,
    BACK,
    CONTEXT,
}

enum class YuJianIconActionTone {
    ON_LIGHT,
    ON_MEDIA,
}

@Composable
fun YuJianIconAction(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    family: YuJianIconActionFamily = YuJianIconActionFamily.UTILITY,
    tone: YuJianIconActionTone = YuJianIconActionTone.ON_LIGHT,
    supportDisc: Boolean = false,
    enabled: Boolean = true,
) {
    val iconTint = when (tone) {
        YuJianIconActionTone.ON_MEDIA -> YuJianColors.OnDark
        YuJianIconActionTone.ON_LIGHT -> YuJianColors.DeepInk
    }
    val containerColor = when {
        !supportDisc -> Color.Transparent
        tone == YuJianIconActionTone.ON_MEDIA -> YuJianColors.DeepOverlay.copy(alpha = 0.42f)
        else -> YuJianColors.GlassWhite
    }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(containerColor)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                if (!contentDescription.isNullOrBlank()) {
                    this.contentDescription = contentDescription
                }
            }
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(if (family == YuJianIconActionFamily.BACK) 22.dp else 20.dp),
        )
    }
}

@Composable
fun YuJianBackAction(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: YuJianIconActionTone = YuJianIconActionTone.ON_LIGHT,
    supportDisc: Boolean = false,
    enabled: Boolean = true,
) {
    YuJianIconAction(
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = "返回",
        onClick = onClick,
        modifier = modifier,
        family = YuJianIconActionFamily.BACK,
        tone = tone,
        supportDisc = supportDisc,
        enabled = enabled,
    )
}

@Composable
fun YuJianTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    statusBarInset: Boolean = true,
    actions: (@Composable RowScope.() -> Unit) = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (statusBarInset) Modifier.statusBarsPadding() else Modifier)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = YuJianSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            YuJianBackAction(onClick = onBack)
        }
        Text(
            text = title,
            style = YuJianTypography.pageTitle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = YuJianSpacing.xs),
        )
        actions()
    }
}

@Composable
fun YuJianBackTitleTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    statusBarInset: Boolean = true,
    actions: (@Composable RowScope.() -> Unit) = {},
) {
    YuJianTopBar(
        title = title,
        onBack = onBack,
        modifier = modifier,
        statusBarInset = statusBarInset,
        actions = actions,
    )
}

@Composable
fun YuJianBackCenterTitleTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    statusBarInset: Boolean = true,
    titleStyle: TextStyle = YuJianTypography.pageTitle,
    actions: (@Composable RowScope.() -> Unit) = {},
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (statusBarInset) Modifier.statusBarsPadding() else Modifier)
            .defaultMinSize(minHeight = 56.dp)
            .padding(horizontal = YuJianSpacing.xs),
    ) {
        YuJianBackAction(
            onClick = onBack,
            enabled = backEnabled,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        Text(
            text = title,
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp),
        )
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            content = actions,
        )
    }
}

@Composable
fun YuJianPinnedCenterTitleTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    statusBarInset: Boolean = true,
    titleStyle: TextStyle = YuJianTypography.pageTitle,
    actions: (@Composable RowScope.() -> Unit) = {},
) {
    YuJianBackCenterTitleTopBar(
        title = title,
        onBack = onBack,
        modifier = modifier,
        backEnabled = backEnabled,
        statusBarInset = statusBarInset,
        titleStyle = titleStyle,
        actions = actions,
    )
}

@Composable
fun YuJianTitleOnlyTopBar(
    title: String,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp,
    minHeight: Dp = 56.dp,
    statusBarInset: Boolean = true,
    titleStyle: TextStyle = YuJianTypography.pageTitle,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (statusBarInset) Modifier.statusBarsPadding() else Modifier)
            .defaultMinSize(minHeight = minHeight)
            .padding(horizontal = horizontalPadding),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = title,
            style = titleStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

enum class YuJianHeroMaterial {
    GLASS,
    KF00_NATIVE,
}

enum class YuJianHeroVariant {
    HOME,
    DETAIL,
}

data class YuJianHeroDecoration(
    val shadow: ImageBitmap? = null,
    val gradient: ImageBitmap? = null,
    val outline: ImageBitmap? = null,
)

@Composable
fun YuJianHeroCard(
    title: String,
    metadata: List<String> = emptyList(),
    variant: YuJianHeroVariant = YuJianHeroVariant.HOME,
    modifier: Modifier = Modifier,
    heightOverride: Dp? = null,
    contentInsetHorizontal: Dp = 0.dp,
    contentInsetVertical: Dp = 0.dp,
    cornerRadius: Dp = 28.dp,
    footerPaddingHorizontal: Dp = 16.dp,
    footerPaddingVertical: Dp = 16.dp,
    footerContentFillWidth: Boolean = false,
    onClick: (() -> Unit)? = null,
    overlayAlpha: Float = 1f,
    pressScale: Float = 0.985f,
    semanticsTag: String? = null,
    footerTag: String? = null,
    material: YuJianHeroMaterial = YuJianHeroMaterial.GLASS,
    decoration: YuJianHeroDecoration? = null,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
    media: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) pressScale else 1f,
        animationSpec = tween(durationMillis = if (pressed) 70 else 110),
        label = "YuJianHeroCardScale",
    )
    val cardHeight = heightOverride ?: if (variant == YuJianHeroVariant.HOME) 293.dp else 320.dp
    val clickMod = if (onClick != null) {
        Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
    } else Modifier
    val tagMod = if (!semanticsTag.isNullOrBlank()) Modifier.testTag(semanticsTag) else Modifier
    val containerColor = if (material == YuJianHeroMaterial.KF00_NATIVE) {
        YuJianColors.NormalHomeNavy
    } else {
        YuJianColors.LakeBlue.copy(alpha = 0.16f)
    }

    Box(
        modifier = modifier
            .then(tagMod)
            .height(cardHeight)
            .then(clickMod)
            .clip(shape)
            .background(containerColor)
            .border(1.dp, YuJianColors.GlassBorder, shape),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = contentInsetHorizontal, vertical = contentInsetVertical)
                .clip(shape),
        ) {
            if (media != null) {
                media()
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(YuJianColors.LakeBlue, YuJianColors.DeepLakeBlue),
                            ),
                        ),
                )
            }
        }

        decoration?.gradient?.let { grad ->
            Image(
                bitmap = grad,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize().alpha(overlayAlpha),
            )
        } ?: run {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.52f to Color.Transparent,
                            1f to YuJianColors.DeepOverlay.copy(alpha = 0.78f * overlayAlpha),
                        ),
                    ),
            )
        }

        decoration?.outline?.let { outline ->
            Image(
                bitmap = outline,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
        }

        val footerBaseMod = Modifier
            .align(Alignment.BottomStart)
            .then(if (footerContentFillWidth) Modifier.fillMaxWidth() else Modifier)
            .then(if (!footerTag.isNullOrBlank()) Modifier.testTag(footerTag) else Modifier)
            .padding(horizontal = footerPaddingHorizontal, vertical = footerPaddingVertical)

        Column(modifier = footerBaseMod) {
            if (footerContent != null) {
                footerContent()
            } else {
                Text(
                    text = title,
                    style = YuJianTypography.heroTitle.copy(
                        shadow = Shadow(YuJianColors.DeepInk.copy(alpha = 0.45f), blurRadius = 4f),
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (metadata.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = metadata.joinToString(" · "),
                        style = YuJianTypography.caption.copy(color = YuJianColors.OnDark.copy(alpha = 0.90f)),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun YuJianFishRow(
    title: String,
    measurements: String = "",
    subtitle: String = "",
    annotation: String? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clip(YuJianRadius.glassCard)
            .clickable(role = Role.Button, onClick = onClick),
        shape = YuJianRadius.glassCard,
        color = YuJianColors.GlassWhite,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = YuJianSpacing.md, vertical = YuJianSpacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = title, style = YuJianTypography.sectionTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (measurements.isNotBlank()) {
                    Text(text = measurements, style = YuJianTypography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (subtitle.isNotBlank()) {
                    Text(text = subtitle, style = YuJianTypography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!annotation.isNullOrBlank()) {
                Spacer(Modifier.width(YuJianSpacing.sm))
                Text(
                    text = annotation,
                    style = YuJianTypography.caption.copy(
                        color = YuJianColors.MorningGold,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }
    }
}

object YuJianCaptureButtonAssets {
    val HOME_IDLE: Int = R.drawable.normal_home_camera_primary_v1
}

data class YuJianCaptureButtonRasterAssets(
    val base: ImageBitmap,
    val goldRimSweep: ImageBitmap,
    val breathGlow: ImageBitmap,
)

data class YuJianCaptureButtonRasterMotion(
    val breathScale: Float = 1f,
    val breathGlowAlpha: Float = 0f,
    val sweepRotationDegrees: Float = 0f,
    val sweepAlpha: Float = 0f,
)

@Composable
fun YuJianCaptureButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = "拍照识别",
    motionEnabled: Boolean = true,
    rasterAssets: YuJianCaptureButtonRasterAssets? = null,
    rasterMotion: YuJianCaptureButtonRasterMotion? = null,
    visualSize: Dp = 76.dp,
    touchTargetSize: Dp = 76.dp,
    visualModifier: Modifier = Modifier,
    frozenVisual: Boolean = true,
    frozenVisualResource: Int = YuJianCaptureButtonAssets.HOME_IDLE,
    cameraReady: Boolean = true,
    clickElapsedMs: Long? = null,
    onCaptureHaptic: (() -> Unit)? = null,
) {
    val resolvedTouch = maxOf(touchTargetSize, 48.dp)
    Box(
        modifier = modifier
            .size(resolvedTouch)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button) {
                onCaptureHaptic?.invoke()
                onClick()
            }
            .semantics {
                if (!contentDescription.isNullOrBlank()) {
                    this.contentDescription = contentDescription
                }
            }
            .alpha(if (enabled) 1f else 0.55f),
        contentAlignment = Alignment.Center,
    ) {
        val motionScale = if (motionEnabled) (rasterMotion?.breathScale ?: 1f) else 1f
        Box(
            modifier = visualModifier
                .size(visualSize)
                .graphicsLayer { scaleX = motionScale; scaleY = motionScale },
            contentAlignment = Alignment.Center,
        ) {
            if (rasterAssets != null) {
                if ((rasterMotion?.breathGlowAlpha ?: 0f) > 0.001f) {
                    Image(
                        bitmap = rasterAssets.breathGlow,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().alpha(rasterMotion?.breathGlowAlpha ?: 0f),
                    )
                }
                Image(
                    bitmap = rasterAssets.base,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
                if ((rasterMotion?.sweepAlpha ?: 0f) > 0.001f) {
                    Image(
                        bitmap = rasterAssets.goldRimSweep,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationZ = rasterMotion?.sweepRotationDegrees ?: 0f }
                            .alpha(rasterMotion?.sweepAlpha ?: 0f),
                    )
                }
            } else if (frozenVisual) {
                Image(
                    painter = painterResource(frozenVisualResource),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(YuJianColors.NormalHomeAccentAqua, YuJianColors.LakeBlue),
                            ),
                        )
                        .border(2.dp, YuJianColors.MorningGold, CircleShape),
                )
            }
            if (clickElapsedMs != null && clickElapsedMs > 0L) {
                val progress = (clickElapsedMs.toFloat() / 300f).coerceIn(0f, 1f)
                CaptureButtonOptics(
                    visualSize = visualSize,
                    progress = progress,
                    click = true,
                    cameraReady = cameraReady,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
fun CaptureButtonOptics(
    visualSize: Dp,
    progress: Float,
    click: Boolean,
    cameraReady: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (!click && !cameraReady) return@Canvas
        val p = progress.coerceIn(0f, 1f)
        val baseRadius = visualSize.toPx() / 2f
        val rippleRadius = baseRadius * (1f + 0.45f * p)
        val rippleAlpha = ((1f - p) * if (click) 0.65f else 0.25f).coerceIn(0f, 1f)
        if (rippleAlpha > 0.005f) {
            drawCircle(
                color = YuJianColors.MorningGold.copy(alpha = rippleAlpha),
                radius = rippleRadius,
                style = Stroke(width = 2.5.dp.toPx()),
            )
        }
    }
}
