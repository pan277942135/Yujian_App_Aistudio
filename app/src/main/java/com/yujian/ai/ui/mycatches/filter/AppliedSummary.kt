package com.yujian.ai.ui.mycatches.filter

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Frozen `06_Applied.png` summary chip row placed OUTSIDE `LazyColumn` so scroll offset never
 * jumps when chips appear, change, or clear.
 */
@Composable
fun AppliedSummary(
    chips: List<AppliedSummaryChip>,
    animationsEnabled: Boolean,
    onChipClick: (FilterDimension, FocusRequester) -> Unit,
    onRemoveDimension: (FilterDimension) -> Unit,
    onOverflowClick: (FocusRequester) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = chips.isNotEmpty(),
        enter = expandVertically(tween(if (animationsEnabled) R4Tokens.SummaryDurationMs else 0)) +
            fadeIn(tween(if (animationsEnabled) R4Tokens.SummaryDurationMs else 0)),
        exit = shrinkVertically(tween(if (animationsEnabled) R4Tokens.SummaryDurationMs else 0)) +
            fadeOut(tween(if (animationsEnabled) R4Tokens.SummaryDurationMs else 0)),
        modifier = modifier,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp)
                .testTag("mc4_summary"),
        ) {
            val maxVisibleCount = when {
                maxWidth < 340.dp -> 2
                maxWidth < 400.dp -> 3
                else -> 4
            }
            val overflowCount = (chips.size - maxVisibleCount).coerceAtLeast(0)
            val visibleChips = if (overflowCount > 0) chips.take(maxVisibleCount) else chips

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    visibleChips.forEach { chip ->
                        val trigger = remember(chip.dimension) { FocusRequester() }
                        SummaryChipPill(
                            chip = chip,
                            trigger = trigger,
                            onBodyClick = { onChipClick(chip.dimension, trigger) },
                            onRemoveClick = { onRemoveDimension(chip.dimension) },
                        )
                    }
                    if (overflowCount > 0) {
                        val trigger = remember { FocusRequester() }
                        Box(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .focusRequester(trigger)
                                .clickable(role = Role.Button) { onOverflowClick(trigger) }
                                .semantics { contentDescription = "还有 $overflowCount 项筛选条件" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(R4Tokens.SummaryChipBrush)
                                    .border(1.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(15.dp))
                                    .padding(horizontal = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "+$overflowCount",
                                    color = R4Tokens.ActiveEnd,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                // Right-pinned "清除" button
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .width(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onClearAll)
                        .semantics { contentDescription = "清除全部筛选" }
                        .testTag("mc4_clear"),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = "清除",
                        color = R4Tokens.Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryChipPill(
    chip: AppliedSummaryChip,
    trigger: FocusRequester,
    onBodyClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    val pillShape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(30.dp)
                .shadow(1.dp, pillShape, ambientColor = R4Tokens.Ink.copy(alpha = 0.10f))
                .clip(pillShape)
                .background(R4Tokens.SummaryChipBrush)
                .border(1.dp, Color.White.copy(alpha = 0.88f), pillShape),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .focusRequester(trigger)
                    .clickable(role = Role.Button, onClick = onBodyClick)
                    .semantics { contentDescription = "编辑${chip.accessibilityLabel}" }
                    .padding(start = 11.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = chip.label,
                    color = R4Tokens.Ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onRemoveClick)
                    .semantics { contentDescription = "移除${chip.accessibilityLabel}" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = R4Tokens.Ink.copy(alpha = 0.78f),
                    modifier = Modifier.size(13.dp),
                )
            }
            Spacer(Modifier.width(2.dp))
        }
    }
}
