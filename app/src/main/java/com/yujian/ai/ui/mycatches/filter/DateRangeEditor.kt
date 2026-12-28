package com.yujian.ai.ui.mycatches.filter

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.TimeZone

private val WEEKDAY_HEADERS = listOf("一", "二", "三", "四", "五", "六", "日")

/**
 * Frozen `03_Dates.png` Monday-first calendar range editor with continuous week-row range bands
 * and API 24-safe `Calendar` math.
 */
@Composable
fun DateRangeEditor(
    editor: FilterEditorRoute.Dates,
    todayIso: String,
    timeZone: TimeZone,
    animationsEnabled: Boolean,
    bottomInsetPadding: PaddingValues,
    onBack: () -> Unit,
    onFocusChange: (DateFieldFocus) -> Unit,
    onChangeMonth: (year: Int, month: Int) -> Unit,
    onTapDate: (String) -> Unit,
    onReset: () -> Unit,
    onConfirm: () -> Unit,
) {
    val cells = remember(editor.cursorYear, editor.cursorMonth, todayIso, timeZone.id) {
        buildR4DatePickerMonth(editor.cursorYear, editor.cursorMonth, todayIso, timeZone)
    }
    val weeks = remember(cells) { cells.chunked(7) }

    val (prevYear, prevMonth) = remember(editor.cursorYear, editor.cursorMonth) {
        if (editor.cursorMonth == 1) (editor.cursorYear - 1) to 12 else editor.cursorYear to (editor.cursorMonth - 1)
    }
    val (nextYear, nextMonth) = remember(editor.cursorYear, editor.cursorMonth) {
        if (editor.cursorMonth == 12) (editor.cursorYear + 1) to 1 else editor.cursorYear to (editor.cursorMonth + 1)
    }
    val canGoNext = remember(nextYear, nextMonth, todayIso) {
        !isMonthEntirelyInFuture(nextYear, nextMonth, todayIso)
    }

    val rangeStart = editor.startDate
    val rangeEnd = editor.endDate
    val selectedDays = remember(rangeStart, rangeEnd, timeZone.id) {
        if (rangeStart != null && rangeEnd != null) {
            countInclusiveNaturalDays(rangeStart, rangeEnd, timeZone)
        } else {
            0
        }
    }
    val hasPartialEndpoint = (rangeStart != null) != (rangeEnd != null)
    val canConfirm = !hasPartialEndpoint && (rangeEnd == null || rangeEnd <= todayIso)

    Column(modifier = Modifier.fillMaxSize()) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = R4Tokens.SheetPadX, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            R4BackButton(onClick = onBack)
            Spacer(Modifier.width(2.dp))
            Text(
                text = "自定义日期",
                color = R4Tokens.Ink,
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = R4Tokens.SheetPadX),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Dual date cards: 开始日期 -> 结束日期
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DateEndpointCard(
                    label = "开始日期",
                    value = rangeStart?.let(::formatDotDate) ?: "请选择",
                    isPlaceholder = rangeStart == null,
                    isFocused = editor.focus == DateFieldFocus.START,
                    onClick = { onFocusChange(DateFieldFocus.START) },
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    tint = R4Tokens.SubInk,
                    modifier = Modifier.size(18.dp),
                )
                DateEndpointCard(
                    label = "结束日期",
                    value = rangeEnd?.let(::formatDotDate) ?: "请选择",
                    isPlaceholder = rangeEnd == null,
                    isFocused = editor.focus == DateFieldFocus.END,
                    onClick = { onFocusChange(DateFieldFocus.END) },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(14.dp))

            // Month navigation row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { onChangeMonth(prevYear, prevMonth) }
                        .semantics { contentDescription = "上个月" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                        contentDescription = null,
                        tint = R4Tokens.Ink,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Text(
                    text = "${editor.cursorYear}年${editor.cursorMonth}月",
                    color = R4Tokens.Ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canGoNext, role = Role.Button) {
                            onChangeMonth(nextYear, nextMonth)
                        }
                        .semantics { contentDescription = "下个月" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = if (canGoNext) R4Tokens.Ink else R4Tokens.DisabledInk,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            // Monday-first weekday header
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                WEEKDAY_HEADERS.forEach { day ->
                    Text(
                        text = day,
                        color = R4Tokens.SubInk,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            // Calendar week rows with continuous rounded range bands
            weeks.forEach { week ->
                CalendarWeekRow(
                    week = week,
                    rangeStart = rangeStart,
                    rangeEnd = rangeEnd,
                    todayIso = todayIso,
                    onTapDate = { cell ->
                        if (!cell.inMonth) {
                            val parts = cell.isoDate.split('-')
                            val y = parts.getOrNull(0)?.toIntOrNull()
                            val m = parts.getOrNull(1)?.toIntOrNull()
                            if (y != null && m != null) onChangeMonth(y, m)
                        }
                        onTapDate(cell.isoDate)
                    },
                )
            }

            Spacer(Modifier.height(14.dp))

            // Selection summary text
            when {
                selectedDays > 0 -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "已选 ",
                            color = R4Tokens.SubInk,
                            fontSize = 15.sp,
                            modifier = Modifier.alignByBaseline(),
                        )
                        Text(
                            text = selectedDays.toString(),
                            color = R4Tokens.Ink,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.alignByBaseline(),
                        )
                        Text(
                            text = " 天",
                            color = R4Tokens.SubInk,
                            fontSize = 15.sp,
                            modifier = Modifier.alignByBaseline(),
                        )
                    }
                }
                hasPartialEndpoint -> {
                    Text(
                        text = rfTitle(140),
                        color = R4Tokens.ActiveEnd,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                else -> {
                    Text(
                        text = rfTitle(141),
                        color = R4Tokens.MutedInk,
                        fontSize = 14.sp,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }

        // Footer bar
        R4FooterBar(
            resetLabel = "重置",
            primaryLabel = "确定日期",
            onReset = onReset,
            onPrimary = onConfirm,
            resetEnabled = rangeStart != null || rangeEnd != null,
            primaryEnabled = canConfirm,
            resetTestTag = "mc4_date_reset",
            primaryTestTag = "mc4_date_confirm",
            animationsEnabled = animationsEnabled,
            modifier = Modifier.padding(
                top = 8.dp,
                bottom = maxOf(bottomInsetPadding.calculateBottomPadding(), 10.dp),
            ),
        )
    }
}

@Composable
private fun DateEndpointCard(
    label: String,
    value: String,
    isPlaceholder: Boolean,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(68.dp)
            .shadow(
                elevation = if (isFocused) 4.dp else 1.dp,
                shape = shape,
                ambientColor = if (isFocused) R4Tokens.FocusBorder.copy(alpha = 0.25f) else R4Tokens.Ink.copy(alpha = 0.08f),
            )
            .clip(shape)
            .background(if (isFocused) R4Tokens.FocusCardBrush else R4Tokens.RestBrush)
            .border(
                width = if (isFocused) 1.6.dp else 1.dp,
                color = if (isFocused) R4Tokens.FocusBorder else Color.White.copy(alpha = 0.90f),
                shape = shape,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                color = R4Tokens.SubInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = value,
                color = if (isPlaceholder) R4Tokens.MutedInk else R4Tokens.Ink,
                fontSize = 18.sp,
                fontWeight = if (isPlaceholder) FontWeight.Medium else FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CalendarWeekRow(
    week: List<R4CalendarDayCell>,
    rangeStart: String?,
    rangeEnd: String?,
    todayIso: String,
    onTapDate: (R4CalendarDayCell) -> Unit,
) {
    val hasFullRange = rangeStart != null && rangeEnd != null && rangeStart <= rangeEnd
    val rowHeight = 48.dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .drawBehind {
                if (!hasFullRange || rangeStart == rangeEnd) return@drawBehind
                val startBound = rangeStart ?: return@drawBehind
                val endBound = rangeEnd ?: return@drawBehind
                val cellWidth = size.width / 7f
                val bandHeight = 36.dp.toPx()
                val bandTop = (size.height - bandHeight) / 2f
                val bandRadius = bandHeight / 2f

                // Find contiguous selected cells inside this week row
                var runStart = -1
                for (i in week.indices) {
                    val iso = week[i].isoDate
                    val inRange = iso >= startBound && iso <= endBound
                    if (inRange && runStart == -1) runStart = i
                    val flush = (runStart != -1) && (!inRange || i == week.lastIndex)
                    if (flush) {
                        val runEnd = if (inRange) i else i - 1
                        val startX = runStart * cellWidth + if (week[runStart].isoDate == startBound) cellWidth * 0.14f else 0f
                        val endX = (runEnd + 1) * cellWidth - if (week[runEnd].isoDate == endBound) cellWidth * 0.14f else 0f
                        if (endX > startX) {
                            drawRoundRect(
                                color = R4Tokens.RangeBand,
                                topLeft = Offset(startX, bandTop),
                                size = Size(endX - startX, bandHeight),
                                cornerRadius = CornerRadius(bandRadius, bandRadius),
                            )
                        }
                        runStart = -1
                    }
                }
            },
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            week.forEach { cell ->
                val isStart = cell.isoDate == rangeStart
                val isEnd = cell.isoDate == rangeEnd
                val isEndpoint = isStart || isEnd
                val isToday = cell.isoDate == todayIso
                val textColor = when {
                    isEndpoint -> Color.White
                    cell.isFuture -> R4Tokens.DisabledInk
                    !cell.inMonth -> Color(0xFF8CA4A6)
                    else -> R4Tokens.Ink
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(rowHeight)
                        .clickable(
                            enabled = !cell.isFuture,
                            role = Role.Button,
                            onClick = { onTapDate(cell) },
                        )
                        .semantics {
                            contentDescription = buildString {
                                append(formatDotDate(cell.isoDate))
                                if (isStart) append(" 开始日期")
                                if (isEnd) append(" 结束日期")
                                if (cell.isFuture) append(" 不可选未来日期")
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isEndpoint) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .shadow(2.dp, CircleShape, ambientColor = R4Tokens.ActiveMid.copy(alpha = 0.25f))
                                .clip(CircleShape)
                                .background(R4Tokens.ActiveVerticalBrush),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = cell.dayNumber.toString(),
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .then(
                                    if (isToday && !cell.isFuture) {
                                        Modifier
                                            .clip(CircleShape)
                                            .border(1.dp, R4Tokens.NeutralSelectedBorder, CircleShape)
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = cell.dayNumber.toString(),
                                color = textColor,
                                fontSize = 15.sp,
                                fontWeight = if (cell.inMonth && !cell.isFuture) FontWeight.Medium else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}
