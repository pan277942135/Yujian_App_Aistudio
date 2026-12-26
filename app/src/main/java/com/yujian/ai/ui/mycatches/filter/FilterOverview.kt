package com.yujian.ai.ui.mycatches.filter

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.ui.mycatches.CatchLengthRange
import com.yujian.ai.ui.mycatches.CatchTimeRange
import com.yujian.ai.ui.mycatches.CatchWeightRange
import com.yujian.ai.ui.mycatches.MyCatchesFilterState
import com.yujian.ai.ui.mycatches.SpecialCatchMark

/**
 * Frozen `01_Filter.png` overview screen inside the Aqua Glass bottom sheet.
 * Mutates only `draft` inside `FilterSessionState`; clicking "查看 N 条鱼获" commits atomically.
 */
@Composable
fun FilterOverview(
    session: FilterSessionState,
    index: FilterIndex,
    previewCount: Int,
    animationsEnabled: Boolean,
    bottomInsetPadding: PaddingValues,
    onClose: () -> Unit,
    onResetDraft: () -> Unit,
    onApplyDraft: () -> Unit,
    onToggleQuickSpecies: (String) -> Unit,
    onClearSpecies: () -> Unit,
    onOpenSpeciesEditor: () -> Unit,
    onSelectTimePreset: (CatchTimeRange) -> Unit,
    onOpenDateEditor: () -> Unit,
    onSelectSizeTab: (MeasureDimension) -> Unit,
    onSelectLengthPreset: (CatchLengthRange) -> Unit,
    onSelectWeightPreset: (CatchWeightRange) -> Unit,
    onOpenMeasureEditor: (MeasureDimension) -> Unit,
    onToggleMark: (SpecialCatchMark) -> Unit,
    onClearMarks: () -> Unit,
) {
    val draft = session.draft
    val fontScale = LocalDensity.current.fontScale
    val scrollState = rememberScrollState()

    val quickCandidates = remember(index.speciesCandidates, session.quickPickOrder) {
        val byKey = index.speciesCandidates.associateBy { it.key }
        val ordered = session.quickPickOrder.mapNotNull { byKey[it] }
        if (ordered.isNotEmpty()) ordered else index.quickPickSpecies(draft.speciesIds, maxItems = 3)
    }
    val hiddenSelectedCount = remember(draft.speciesIds, quickCandidates) {
        val visibleKeys = quickCandidates.mapTo(HashSet()) { it.key }
        draft.speciesIds.count { it !in visibleKeys }
    }

    val isCustomTime = draft.timeRange == CatchTimeRange.Custom &&
        draft.customStartDate != null && draft.customEndDate != null
    val customTimeLabel = if (isCustomTime) {
        formatShortDateRange(draft.customStartDate!!, draft.customEndDate!!)
    } else {
        "自定义"
    }

    val isCustomLength = draft.customLengthMinCm != null || draft.customLengthMaxCm != null
    val isCustomWeight = draft.customWeightMinKg != null || draft.customWeightMaxKg != null

    Column(modifier = Modifier.fillMaxSize()) {
        // Header row: "筛选鱼获" + round close button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = R4Tokens.SheetPadX, end = 12.dp, top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "筛选鱼获",
                color = R4Tokens.Ink,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            R4CloseButton(onClick = onClose)
        }

        // Scrollable 4-section body
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = R4Tokens.SheetPadX),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Section 1: 鱼种
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                R4SectionHeader(title = "鱼种") {
                    R4LinkAction(
                        text = if (hiddenSelectedCount > 0) "全部鱼种 (+$hiddenSelectedCount)" else "全部鱼种",
                        emphasized = hiddenSelectedCount > 0,
                        onClick = onOpenSpeciesEditor,
                        modifier = Modifier.testTag("mc4_species"),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    R4ChoicePill(
                        label = "不限",
                        style = if (draft.speciesIds.isEmpty()) R4PillStyle.NEUTRAL_SELECTED else R4PillStyle.REST,
                        onClick = onClearSpecies,
                        horizontalPadding = 14.dp,
                        animationsEnabled = animationsEnabled,
                    )
                    quickCandidates.forEach { sp ->
                        val selected = sp.key in draft.speciesIds
                        R4ChoicePill(
                            label = sp.name,
                            countBadge = sp.count,
                            style = if (selected) R4PillStyle.ACTIVE else R4PillStyle.REST,
                            onClick = { onToggleQuickSpecies(sp.key) },
                            horizontalPadding = 12.dp,
                            animationsEnabled = animationsEnabled,
                            contentDescriptionOverride = "${sp.name} ${sp.count}条",
                        )
                    }
                    if (quickCandidates.isEmpty()) {
                        Text(
                            text = "暂无鱼种记录",
                            color = R4Tokens.MutedInk,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                }
            }

            // Section 2: 时间
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                R4SectionHeader(title = "时间") {
                    R4LinkAction(
                        text = customTimeLabel,
                        emphasized = isCustomTime,
                        onClick = onOpenDateEditor,
                        modifier = Modifier.testTag("mc4_date"),
                    )
                }
                val timePresets = listOf(
                    CatchTimeRange.All,
                    CatchTimeRange.ThisMonth,
                    CatchTimeRange.Last3Months,
                    CatchTimeRange.ThisYear,
                )
                if (fontScale >= 1.25f) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        timePresets.forEach { range ->
                            TimePresetPill(range, draft, animationsEnabled, onSelectTimePreset)
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        timePresets.forEach { range ->
                            TimePresetPill(
                                range = range,
                                draft = draft,
                                animationsEnabled = animationsEnabled,
                                onSelectTimePreset = onSelectTimePreset,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Section 3: 尺寸 (length / weight segmented switch + 3×2 grid)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                R4SectionHeader(title = "尺寸") {
                    R4SegmentedControl(
                        options = listOf(
                            "长度 (cm)" to (session.sizeTab == MeasureDimension.LENGTH),
                            "重量 (kg)" to (session.sizeTab == MeasureDimension.WEIGHT),
                        ),
                        onSelectIndex = { idx ->
                            onSelectSizeTab(if (idx == 0) MeasureDimension.LENGTH else MeasureDimension.WEIGHT)
                        },
                    )
                }
                if (session.sizeTab == MeasureDimension.LENGTH) {
                    val customLabel = if (isCustomLength) {
                        formatMeasureRangeLabel(draft.customLengthMinCm, draft.customLengthMaxCm, "cm")
                            .removeSuffix(" cm")
                    } else {
                        "自定义"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            R4ChoicePill(
                                label = "不限",
                                style = if (!isCustomLength && draft.lengthRange == CatchLengthRange.All) R4PillStyle.NEUTRAL_SELECTED else R4PillStyle.REST,
                                onClick = { onSelectLengthPreset(CatchLengthRange.All) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = "< 20",
                                style = if (!isCustomLength && draft.lengthRange == CatchLengthRange.Under20) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectLengthPreset(CatchLengthRange.Under20) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = "20–40",
                                style = if (!isCustomLength && draft.lengthRange == CatchLengthRange.From20To40) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectLengthPreset(CatchLengthRange.From20To40) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            R4ChoicePill(
                                label = "40–60",
                                style = if (!isCustomLength && draft.lengthRange == CatchLengthRange.From40To60) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectLengthPreset(CatchLengthRange.From40To60) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = "≥ 60",
                                style = if (!isCustomLength && draft.lengthRange == CatchLengthRange.AtLeast60) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectLengthPreset(CatchLengthRange.AtLeast60) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = customLabel,
                                style = if (isCustomLength) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                showCheck = false,
                                trailingChevron = true,
                                onClick = { onOpenMeasureEditor(MeasureDimension.LENGTH) },
                                modifier = Modifier.weight(1f).testTag("mc4_length"),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                        }
                    }
                } else {
                    val customLabel = if (isCustomWeight) {
                        formatMeasureRangeLabel(draft.customWeightMinKg, draft.customWeightMaxKg, "kg")
                            .removeSuffix(" kg")
                    } else {
                        "自定义"
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            R4ChoicePill(
                                label = "不限",
                                style = if (!isCustomWeight && draft.weightRange == CatchWeightRange.All) R4PillStyle.NEUTRAL_SELECTED else R4PillStyle.REST,
                                onClick = { onSelectWeightPreset(CatchWeightRange.All) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = "< 0.5",
                                style = if (!isCustomWeight && draft.weightRange == CatchWeightRange.UnderHalf) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectWeightPreset(CatchWeightRange.UnderHalf) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = "0.5–1",
                                style = if (!isCustomWeight && draft.weightRange == CatchWeightRange.FromHalfToOne) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectWeightPreset(CatchWeightRange.FromHalfToOne) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            R4ChoicePill(
                                label = "1–3",
                                style = if (!isCustomWeight && draft.weightRange == CatchWeightRange.FromOneToThree) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectWeightPreset(CatchWeightRange.FromOneToThree) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = "≥ 3",
                                style = if (!isCustomWeight && draft.weightRange == CatchWeightRange.AtLeastThree) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                onClick = { onSelectWeightPreset(CatchWeightRange.AtLeastThree) },
                                modifier = Modifier.weight(1f),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                            R4ChoicePill(
                                label = customLabel,
                                style = if (isCustomWeight) R4PillStyle.ACTIVE else R4PillStyle.REST,
                                showCheck = false,
                                trailingChevron = true,
                                onClick = { onOpenMeasureEditor(MeasureDimension.WEIGHT) },
                                modifier = Modifier.weight(1f).testTag("mc4_weight"),
                                horizontalPadding = 6.dp,
                                animationsEnabled = animationsEnabled,
                            )
                        }
                    }
                }
            }

            // Section 4: 珍藏记录
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                R4SectionHeader(title = "珍藏记录")
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    MarkTile(
                        label = "不限",
                        drawableRes = null,
                        style = if (draft.specialMarks.isEmpty()) R4PillStyle.NEUTRAL_SELECTED else R4PillStyle.REST,
                        onClick = onClearMarks,
                        animationsEnabled = animationsEnabled,
                        modifier = Modifier.weight(1.06f),
                    )
                    SpecialCatchMark.entries.forEach { mark ->
                        val isSelected = mark in draft.specialMarks
                        MarkTile(
                            label = FilterAssets.markDisplayLabel(mark),
                            drawableRes = FilterAssets.markDrawableRes(mark),
                            style = if (isSelected) R4PillStyle.ACTIVE else R4PillStyle.REST,
                            onClick = { onToggleMark(mark) },
                            animationsEnabled = animationsEnabled,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }

        // Fixed footer bar (never scrolls away)
        R4FooterBar(
            resetLabel = "重置",
            primaryLabel = "查看 $previewCount 条鱼获",
            onReset = onResetDraft,
            onPrimary = onApplyDraft,
            resetEnabled = draft.isActive,
            primaryEnabled = true, // Always allow user to commit even at 0 so FilterEmpty renders honestly
            animationsEnabled = animationsEnabled,
            modifier = Modifier.padding(
                top = 8.dp,
                bottom = maxOf(bottomInsetPadding.calculateBottomPadding(), 10.dp),
            ),
        )
    }
}

@Composable
private fun TimePresetPill(
    range: CatchTimeRange,
    draft: MyCatchesFilterState,
    animationsEnabled: Boolean,
    onSelectTimePreset: (CatchTimeRange) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isCustom = draft.timeRange == CatchTimeRange.Custom
    val style = when {
        range == CatchTimeRange.All && !isCustom && draft.timeRange == CatchTimeRange.All -> R4PillStyle.NEUTRAL_SELECTED
        !isCustom && draft.timeRange == range -> R4PillStyle.ACTIVE
        else -> R4PillStyle.REST
    }
    R4ChoicePill(
        label = range.label,
        style = style,
        onClick = { onSelectTimePreset(range) },
        modifier = modifier,
        horizontalPadding = 8.dp,
        animationsEnabled = animationsEnabled,
    )
}

@Composable
private fun MarkTile(
    label: String,
    drawableRes: Int?,
    style: R4PillStyle,
    onClick: () -> Unit,
    animationsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && animationsEnabled) 0.96f else 1f,
        animationSpec = tween(if (animationsEnabled) R4Tokens.PressDurationMs else 0),
        label = "markScale",
    )
    val ink by animateColorAsState(
        targetValue = if (style == R4PillStyle.ACTIVE) Color.White else R4Tokens.Ink,
        animationSpec = tween(if (animationsEnabled) R4Tokens.ChoiceDurationMs else 0),
        label = "markInk",
    )
    val shape = RoundedCornerShape(16.dp)
    val borderColor = when (style) {
        R4PillStyle.ACTIVE -> Color.White.copy(alpha = 0.24f)
        R4PillStyle.NEUTRAL_SELECTED -> R4Tokens.NeutralSelectedBorder
        R4PillStyle.REST -> R4Tokens.RestStroke
    }

    Box(
        modifier = modifier
            .heightIn(min = 66.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = if (style == R4PillStyle.ACTIVE) 3.dp else 1.dp,
                shape = shape,
                ambientColor = R4Tokens.ActiveMid.copy(alpha = 0.14f),
            )
            .clip(shape)
            .then(
                when (style) {
                    R4PillStyle.ACTIVE -> Modifier.background(R4Tokens.ActiveVerticalBrush)
                    R4PillStyle.NEUTRAL_SELECTED -> Modifier.background(R4Tokens.NeutralSelectedFill)
                    R4PillStyle.REST -> Modifier.background(R4Tokens.RestBrush)
                },
            )
            .border(if (style == R4PillStyle.NEUTRAL_SELECTED) 1.2.dp else 1.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics {
                selected = style != R4PillStyle.REST
                contentDescription = label
            }
            .padding(horizontal = 3.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (drawableRes == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (style == R4PillStyle.NEUTRAL_SELECTED) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = R4Tokens.ActiveEnd,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(2.dp))
                }
                Text(
                    text = label,
                    color = ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(32.dp),
                )
                Text(
                    text = label,
                    color = ink,
                    fontSize = 12.sp,
                    fontWeight = if (style == R4PillStyle.ACTIVE) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
