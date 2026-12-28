package com.yujian.ai.ui.mycatches.filter

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Frozen R4 Aqua Glass pearl palette (scoped exclusively to MyCatches R4 filter UI). */
object R4Tokens {
    val Ink = Color(0xFF073F42)
    val SubInk = Color(0xFF225B5D)
    val MutedInk = Color(0xFF567D7F)
    val DisabledInk = Color(0xFF9AB2B3)
    val GoldNode = Color(0xFFC19C54)
    val Scrim = Color(0x33003C42) // #003C42 @ 0.20

    val Handle = Color(0xFF8AB5B7)

    val SheetTop = Color(0xF0EAFBF9)
    val SheetMid = Color(0xF2E2F8F6)
    val SheetBottom = Color(0xF5D9F5F3)
    val SheetRimTop = Color(0xE6FFFFFF)
    val SheetRimSide = Color(0xB8FFFFFF)

    val ActiveStart = Color(0xFF1B787E)
    val ActiveMid = Color(0xFF09555B)
    val ActiveEnd = Color(0xFF0E686B)

    val RestTop = Color(0xFFF5FDFC)
    val RestBottom = Color(0xFFDFF5F4)
    val RestStroke = Color(0xCCFFFFFF)

    val NeutralSelectedFill = Color(0xFFEFFBFA)
    val NeutralSelectedBorder = Color(0xFF75C3C5)

    val FocusBorder = Color(0xFF39C1C4)
    val FocusFillTop = Color(0xFFF7FEFD)
    val FocusFillBottom = Color(0xFFE2F7F6)

    val RangeBand = Color(0xFFC6ECEE)
    val ErrorInk = Color(0xFFB34B3C)

    val SheetRadius = 32.dp
    val SheetPadX = 20.dp
    val FooterHeight = 48.dp

    val ActiveBrush = Brush.horizontalGradient(listOf(ActiveStart, ActiveMid, ActiveEnd))
    val ActiveVerticalBrush = Brush.verticalGradient(listOf(ActiveStart, ActiveMid, ActiveEnd))
    val RestBrush = Brush.verticalGradient(listOf(RestTop, RestBottom))
    val FocusCardBrush = Brush.verticalGradient(listOf(FocusFillTop, FocusFillBottom))
    val SheetSurfaceBrush = Brush.verticalGradient(
        0.0f to SheetTop,
        0.48f to SheetMid,
        1.0f to SheetBottom,
    )
    val SummaryChipBrush = Brush.verticalGradient(
        listOf(Color(0xEBEDFDFB), Color(0xE0D4F2F0)),
    )

    const val OpenDurationMs = 320
    const val ScrimDurationMs = 220
    const val CloseDurationMs = 240
    const val PushDurationMs = 250
    const val PopDurationMs = 220
    const val PressDurationMs = 100
    const val ChoiceDurationMs = 160
    const val CountDurationMs = 180
    const val SummaryDurationMs = 220
}

/** API 24-safe system animation preference check (avoids Lint NewApi on API < 26). */
fun areSystemAnimationsEnabled(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ValueAnimator.areAnimatorsEnabled()
    } else {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) > 0f
        }.getOrDefault(true)
    }
}

enum class R4PillStyle {
    REST,
    ACTIVE,
    NEUTRAL_SELECTED,
}

@Composable
fun R4ChoicePill(
    label: String,
    style: R4PillStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    countBadge: Int? = null,
    showCheck: Boolean = style != R4PillStyle.REST,
    trailingChevron: Boolean = false,
    horizontalPadding: Dp = 12.dp,
    visualHeight: Dp = 40.dp,
    animationsEnabled: Boolean = true,
    enabled: Boolean = true,
    contentDescriptionOverride: String? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && animationsEnabled) 0.97f else 1f,
        animationSpec = tween(if (animationsEnabled) R4Tokens.PressDurationMs else 0),
        label = "pillScale",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            !enabled -> R4Tokens.DisabledInk
            style == R4PillStyle.ACTIVE -> Color.White
            else -> R4Tokens.Ink
        },
        animationSpec = tween(if (animationsEnabled) R4Tokens.ChoiceDurationMs else 0),
        label = "pillInk",
    )
    val shape = RoundedCornerShape(visualHeight / 2)
    val isSelected = style != R4PillStyle.REST
    val borderColor = when (style) {
        R4PillStyle.ACTIVE -> Color.White.copy(alpha = 0.24f)
        R4PillStyle.NEUTRAL_SELECTED -> R4Tokens.NeutralSelectedBorder
        R4PillStyle.REST -> R4Tokens.RestStroke
    }
    val borderWidth = if (style == R4PillStyle.NEUTRAL_SELECTED) 1.2.dp else 1.dp

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                selected = isSelected
                contentDescriptionOverride?.let { contentDescription = it }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = visualHeight)
                .shadow(
                    elevation = if (style == R4PillStyle.ACTIVE) 3.dp else 1.dp,
                    shape = shape,
                    ambientColor = R4Tokens.ActiveMid.copy(alpha = 0.16f),
                    spotColor = R4Tokens.ActiveMid.copy(alpha = 0.18f),
                )
                .clip(shape)
                .then(
                    when (style) {
                        R4PillStyle.ACTIVE -> Modifier.background(R4Tokens.ActiveBrush)
                        R4PillStyle.NEUTRAL_SELECTED -> Modifier.background(R4Tokens.NeutralSelectedFill)
                        R4PillStyle.REST -> Modifier.background(R4Tokens.RestBrush)
                    },
                )
                .border(borderWidth, borderColor, shape)
                .padding(horizontal = horizontalPadding),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (showCheck) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = if (style == R4PillStyle.ACTIVE) Color.White else R4Tokens.ActiveEnd,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(Modifier.width(3.dp))
                }
                Text(
                    text = if (trailingChevron) "$label ›" else label,
                    color = contentColor,
                    fontSize = 14.sp,
                    fontWeight = if (style == R4PillStyle.ACTIVE) FontWeight.SemiBold else FontWeight.Medium,
                modifier = Modifier.weight(1f, fill = false),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                if (countBadge != null) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = countBadge.toString(),
                        color = if (style == R4PillStyle.ACTIVE) Color.White.copy(alpha = 0.88f) else R4Tokens.MutedInk,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun R4CloseButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "关闭筛选" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .shadow(2.dp, CircleShape, ambientColor = R4Tokens.Ink.copy(alpha = 0.12f))
                .clip(CircleShape)
                .background(R4Tokens.RestBrush)
                .border(1.dp, Color.White.copy(alpha = 0.88f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = R4Tokens.Ink,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun R4BackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescriptionText: String = "返回筛选总览",
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = contentDescriptionText },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .shadow(2.dp, CircleShape, ambientColor = R4Tokens.Ink.copy(alpha = 0.12f))
                .clip(CircleShape)
                .background(R4Tokens.RestBrush)
                .border(1.dp, Color.White.copy(alpha = 0.88f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = R4Tokens.Ink,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
fun R4SegmentedControl(
    options: List<Pair<String, Boolean>>,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val trackShape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(trackShape)
            .background(Color(0xB8D8F0EE))
            .border(1.dp, Color.White.copy(alpha = 0.72f), trackShape)
            .padding(3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { idx, (label, isSelected) ->
                val pillShape = RoundedCornerShape(16.dp)
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 32.dp)
                        .clip(pillShape)
                        .then(
                            if (isSelected) {
                                Modifier
                                    .shadow(2.dp, pillShape, ambientColor = R4Tokens.Ink.copy(alpha = 0.10f))
                                    .background(Color.White.copy(alpha = 0.94f))
                                    .border(0.8.dp, Color.White, pillShape)
                            } else {
                                Modifier
                            },
                        )
                        .clickable(role = Role.Tab) { onSelectIndex(idx) }
                        .semantics { selected = isSelected }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) R4Tokens.Ink else R4Tokens.SubInk,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun R4FooterBar(
    resetLabel: String,
    primaryLabel: String,
    onReset: () -> Unit,
    onPrimary: () -> Unit,
    modifier: Modifier = Modifier,
    resetEnabled: Boolean = true,
    primaryEnabled: Boolean = true,
    resetTestTag: String = "mc4_reset",
    animateCount: Boolean = false,
    primaryTestTag: String = "mc4_apply",
    animationsEnabled: Boolean = true,
) {
    val resetInteraction = remember { MutableInteractionSource() }
    val resetPressed by resetInteraction.collectIsPressedAsState()
    val resetScale by animateFloatAsState(
        targetValue = if (resetPressed && resetEnabled && animationsEnabled) 0.97f else 1f,
        animationSpec = tween(if (animationsEnabled) R4Tokens.PressDurationMs else 0),
        label = "resetScale",
    )

    val primaryInteraction = remember { MutableInteractionSource() }
    val primaryPressed by primaryInteraction.collectIsPressedAsState()
    val primaryScale by animateFloatAsState(
        targetValue = if (primaryPressed && primaryEnabled && animationsEnabled) 0.97f else 1f,
        animationSpec = tween(if (animationsEnabled) R4Tokens.PressDurationMs else 0),
        label = "primaryScale",
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = R4Tokens.SheetPadX),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val pillShape = RoundedCornerShape(R4Tokens.FooterHeight / 2)
        // 28% Secondary reset / clear button
        Box(
            modifier = Modifier
                .weight(0.28f)
                .heightIn(min = R4Tokens.FooterHeight)
                .graphicsLayer {
                    scaleX = resetScale
                    scaleY = resetScale
                }
                .shadow(2.dp, pillShape, ambientColor = R4Tokens.Ink.copy(alpha = 0.08f))
                .clip(pillShape)
                .background(R4Tokens.RestBrush)
                .border(1.dp, Color.White.copy(alpha = 0.88f), pillShape)
                .clickable(
                    enabled = resetEnabled,
                    interactionSource = resetInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onReset,
                )
                .testTag(resetTestTag),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = resetLabel,
                color = if (resetEnabled) R4Tokens.Ink else R4Tokens.DisabledInk,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }

        // 72% Primary deep teal apply / confirm button
        Box(
            modifier = Modifier
                .weight(0.72f)
                .heightIn(min = R4Tokens.FooterHeight)
                .graphicsLayer {
                    scaleX = primaryScale
                    scaleY = primaryScale
                }
                .shadow(
                    elevation = if (primaryEnabled) 5.dp else 0.dp,
                    shape = pillShape,
                    ambientColor = R4Tokens.ActiveMid.copy(alpha = 0.28f),
                    spotColor = R4Tokens.ActiveMid.copy(alpha = 0.28f),
                )
                .clip(pillShape)
                .then(
                    if (primaryEnabled) {
                        Modifier
                            .background(R4Tokens.ActiveBrush)
                            .border(1.dp, Color.White.copy(alpha = 0.22f), pillShape)
                    } else {
                        Modifier
                            .background(Color(0x889ABFC0))
                            .border(1.dp, Color.White.copy(alpha = 0.40f), pillShape)
                    },
                )
                .clickable(
                    enabled = primaryEnabled,
                    interactionSource = primaryInteraction,
                    indication = null,
                    role = Role.Button,
                    onClick = onPrimary,
                )
                .testTag(primaryTestTag),
            contentAlignment = Alignment.Center,
        ) {
            val duration = if (animationsEnabled && animateCount) R4Tokens.CountDurationMs else 0
            androidx.compose.animation.AnimatedContent(
                targetState = primaryLabel,
                transitionSpec = {
                    androidx.compose.animation.fadeIn(tween(duration)) togetherWith
                        androidx.compose.animation.fadeOut(tween(duration))
                },
                label = "filterCount",
            ) { label ->
                Text(
                    text = label,
                    color = if (primaryEnabled) Color.White else Color.White.copy(alpha = 0.72f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@Composable
fun R4SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = R4Tokens.Ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}

@Composable
fun R4LinkAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Text(
            text = "$text ›",
            color = if (emphasized) R4Tokens.ActiveEnd else R4Tokens.Ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
