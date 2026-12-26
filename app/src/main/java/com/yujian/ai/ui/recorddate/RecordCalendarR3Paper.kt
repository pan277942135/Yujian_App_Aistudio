package com.yujian.ai.ui.recorddate

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yujian.ai.R
import com.yujian.ai.ui.components.FishIllustration
import com.yujian.ai.ui.components.RemoteImage
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal object R3Palette {
    val InkPrimary = Color(0xFF073F42)
    val InkSecondary = Color(0xFF225B5D)
    val InkMuted = Color(0xFFA7B9B6)
    val InkFuture = Color(0xFF849892)
    val InkDay = Color(0xFF173E41)
    val AccentTeal = Color(0xFF006963)
    val SegStart = Color(0xFF13837A)
    val SegEnd = Color(0xFF005650)
    val SelectedStart = Color(0xFF19877D)
    val SelectedEnd = Color(0xFF00524E)
    val TodayOutline = Color(0x73057774)
    val PeakStart = Color(0xFFFFF6D8)
    val PeakEnd = Color(0xFFFFE2A2)
    val PeakBorder = Color(0xFFDEB464)
    val PeakSelectedBorder = Color(0xFFEBBB5B)
    val PeakInk = Color(0xFF804717)
    val PeakMonthStart = Color(0xFFFFF9E4)
    val PeakMonthMid = Color(0xFFFFEDBE)
    val PeakMonthEnd = Color(0xFFFFE7A3)
    val PeakMonthBorder = Color(0xFFDDBA6B)
    val PeakMonthInk = Color(0xFF754312)
    val SelectedMonthBg = Color(0xFFDCF4EC)
    val SelectedMonthBorder = Color(0xFF398479)
    val BadgeNormal = Color(0xFF13675F)
    val BadgePeak = Color(0xFF945913)
    val BadgeSelectedBg = Color(0xFFE0FFF8)
    val BadgeSelectedInk = Color(0xFF064441)
    val PhotoPlaceholderBg = Color(0xFFDEF2E7)
    val DashedLine = Color(0x1716615A)
    val PaperGrad0 = Color(0xFFF9FFFE)
    val PaperGrad1 = Color(0xFFFFFEFA)
    val PaperGrad2 = Color(0xFFFCFDF9)
    val PaperGrad3 = Color(0xFFF4FBF9)
    val Dot0 = Color(0xFFDFEBE9)
    val Dot1 = Color(0xFF26A99B)
    val Dot2 = Color(0xFF0B837A)
    val Dot3 = Color(0xFF035750)
    val PeakDot0 = Color(0xFFE8D4A4)
    val PeakDot1 = Color(0xFFD89F40)
    val PeakDot2 = Color(0xFFBC7D23)
    val PeakDot3 = Color(0xFF9D5E12)
    val Scrim = Color(0xA1073F42)
}

private val WeekdayLabels = listOf("一", "二", "三", "四", "五", "六", "日")

/** Cached low-contrast procedural paper grain tile (no per-frame allocation). */
@Composable
internal fun rememberPaperGrainBitmap(): ImageBitmap {
    return remember {
        val size = 96
        val pixels = IntArray(size * size)
        val rng = Random(20260403)
        for (i in pixels.indices) {
            val v = rng.nextInt(185, 255)
            val a = rng.nextInt(8, 22)
            pixels[i] = (a shl 24) or (v shl 16) or (v shl 8) or v
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

/** 4-sheet backing stack drawn behind the active calendar paper. */
@Composable
internal fun R3BackingSheetsStack(
    paperCornerDp: Dp,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        for (i in 4 downTo 1) {
            val scaleW = 1f - 0.007f * i
            val offsetY = (i * 2.05f).dp
            val alpha = 0.88f - i * 0.05f
            val shape = RoundedCornerShape(paperCornerDp)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scaleW
                        translationY = offsetY.toPx()
                        transformOrigin = TransformOrigin(0.5f, 1f)
                    }
                    .shadow(
                        elevation = (1.5f + i * 0.5f).dp,
                        shape = shape,
                        ambientColor = Color(0x280B3F47),
                        spotColor = Color(0x280B3F47),
                        clip = false,
                    )
                    .background(
                        color = Color(0xFFF3F8F6).copy(alpha = alpha),
                        shape = shape,
                    )
                    .border(0.75.dp, Color.White.copy(alpha = 0.85f), shape),
            )
        }
    }
}

/** Fixed 12 metal binding rings layered on TOP of the paper and curl sheet (never rotate or drift). */
@Composable
internal fun R3BindingRingsOverlay(
    paperWidthDp: Dp,
    modifier: Modifier = Modifier,
) {
    val ringPainter = painterResource(R.drawable.rc3_ring_3x)
    val startX = 29.dp
    val endX = (paperWidthDp - 39.dp).coerceAtLeast(startX)
    val stepX = if (endX > startX) (endX - startX) / 11f else 0.dp
    Box(modifier = modifier.fillMaxWidth().height(24.dp)) {
        for (i in 0 until 12) {
            val boxX = startX + stepX * i
            Image(
                painter = ringPainter,
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier
                    .offset(x = boxX - 7.dp, y = (-15).dp)
                    .size(width = 24.dp, height = 34.dp),
            )
        }
    }
}

/**
 * Full paper sheet surface used both in static idle state and inside curl source/target layers.
 */
@Composable
internal fun R3CalendarPaperFace(
    snapshot: R3PeriodSnapshot,
    selectedYear: Int,
    selectedMonth: Int,
    selectedDay: Int,
    today: Triple<Int, Int, Int>,
    metrics: RecordCalendarR3Math.Metrics,
    paperHeightDp: Dp,
    grain: ImageBitmap,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    interactive: Boolean,
    dropProgress: Double? = null,
    dropReverse: Boolean = false,
    entryElapsedMs: Double? = null,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onModeChange: (RecordCalendarViewMode) -> Unit = {},
    onDayTap: (year: Int, month: Int, day: Int, inMonth: Boolean, pileCount: Int) -> Unit = { _, _, _, _, _ -> },
    onYearMonthTap: (month: Int) -> Unit = {},
    onReportDayPileBounds: ((dayKey: String, boundsInRoot: Rect) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(metrics.paperCornerDp.dp)
    val paperBrush = remember {
        Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to R3Palette.PaperGrad0,
                0.43f to R3Palette.PaperGrad1,
                0.70f to R3Palette.PaperGrad2,
                1.0f to R3Palette.PaperGrad3,
            ),
            start = Offset.Zero,
            end = Offset(900f, 1100f),
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(paperHeightDp)
            .shadow(
                elevation = 4.dp,
                shape = shape,
                ambientColor = Color(0x2E0B3F47),
                spotColor = Color(0x28345850),
                clip = false,
            )
            .clip(shape)
            .background(paperBrush)
            .border(0.8.dp, Color.White, shape)
            .drawBehind {
                // Subtle low-contrast paper grain tile
                val step = grain.width
                var y = 0
                while (y < size.height.toInt()) {
                    var x = 0
                    while (x < size.width.toInt()) {
                        drawImage(
                            image = grain,
                            topLeft = Offset(x.toFloat(), y.toFloat()),
                            alpha = 0.065f,
                        )
                        x += step
                    }
                    y += step
                }
            },
    ) {
        val paperWidthDp = maxWidth
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 14.dp),
        ) {
            R3PaperHeader(
                mode = snapshot.mode,
                year = snapshot.year,
                month = snapshot.month,
                metrics = metrics,
                interactive = interactive,
                onPrevious = onPrevious,
                onNext = onNext,
                onModeChange = onModeChange,
            )
            if (snapshot.mode == RecordCalendarViewMode.MONTH) {
                R3MonthGrid(
                    snapshot = snapshot,
                    selectedYear = selectedYear,
                    selectedMonth = selectedMonth,
                    selectedDay = selectedDay,
                    today = today,
                    paperWidthDp = paperWidthDp,
                    metrics = metrics,
                    resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken,
                    cacheScopeTag = cacheScopeTag,
                    interactive = interactive,
                    dropProgress = dropProgress,
                    dropReverse = dropReverse,
                    entryElapsedMs = entryElapsedMs,
                    onDayTap = onDayTap,
                    onReportDayPileBounds = onReportDayPileBounds,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                R3YearGrid(
                    snapshot = snapshot,
                    selectedYear = selectedYear,
                    selectedMonth = selectedMonth,
                    interactive = interactive,
                    onYearMonthTap = onYearMonthTap,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun R3PaperHeader(
    mode: RecordCalendarViewMode,
    year: Int,
    month: Int,
    metrics: RecordCalendarR3Math.Metrics,
    interactive: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onModeChange: (RecordCalendarViewMode) -> Unit,
) {
    val title = if (mode == RecordCalendarViewMode.YEAR) {
        "${year}年"
    } else {
        "${year}年${month}月"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(metrics.headerHeightDp.dp)
            .padding(start = 10.dp, end = 17.dp, top = 16.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Prev / Title / Next
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .testTag("r3_prev_period_button")
                    .semantics { contentDescription = if (mode == RecordCalendarViewMode.YEAR) "上一年" else "上一月" }
                    .clickable(
                        enabled = interactive,
                        role = Role.Button,
                        onClick = onPrevious,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = null,
                    tint = R3Palette.InkPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = title,
                color = R3Palette.InkPrimary,
                fontSize = metrics.headerTitleSp.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .padding(horizontal = if (metrics.isCompactWidth) 2.dp else 4.dp)
                    .testTag("r3_period_title"),
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .testTag("r3_next_period_button")
                    .semantics { contentDescription = if (mode == RecordCalendarViewMode.YEAR) "下一年" else "下一月" }
                    .clickable(
                        enabled = interactive,
                        role = Role.Button,
                        onClick = onNext,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = R3Palette.InkPrimary.copy(alpha = 0.85f),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        // Month / Year pill segmented toggle
        val segShape = RoundedCornerShape(16.dp)
        Row(
            modifier = Modifier
                .width(metrics.segmentWidthDp.dp)
                .height(metrics.segmentHeightDp.dp)
                .clip(segShape)
                .background(Color(0x16075751))
                .border(0.8.dp, Color(0x1A075751), segShape)
                .padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            R3SegmentOption(
                label = "月",
                isSelected = mode == RecordCalendarViewMode.MONTH,
                interactive = interactive,
                tag = "r3_mode_month",
                onClick = { if (mode != RecordCalendarViewMode.MONTH) onModeChange(RecordCalendarViewMode.MONTH) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            R3SegmentOption(
                label = "年",
                isSelected = mode == RecordCalendarViewMode.YEAR,
                interactive = interactive,
                tag = "r3_mode_year",
                onClick = { if (mode != RecordCalendarViewMode.YEAR) onModeChange(RecordCalendarViewMode.YEAR) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun R3SegmentOption(
    label: String,
    isSelected: Boolean,
    interactive: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pillShape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(pillShape)
            .then(
                if (isSelected) {
                    Modifier.background(
                        Brush.verticalGradient(listOf(R3Palette.SegStart, R3Palette.SegEnd)),
                        pillShape,
                    )
                } else {
                    Modifier
                },
            )
            .testTag(tag)
            .semantics {
                selected = isSelected
                contentDescription = "${label}视图"
            }
            .clickable(
                enabled = interactive,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (isSelected) Color.White else R3Palette.InkSecondary.copy(alpha = 0.78f),
            fontSize = 13.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            lineHeight = 14.sp,
        )
    }
}

@Composable
private fun R3MonthGrid(
    snapshot: R3PeriodSnapshot,
    selectedYear: Int,
    selectedMonth: Int,
    selectedDay: Int,
    today: Triple<Int, Int, Int>,
    paperWidthDp: Dp,
    metrics: RecordCalendarR3Math.Metrics,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    interactive: Boolean,
    dropProgress: Double?,
    dropReverse: Boolean,
    entryElapsedMs: Double?,
    onDayTap: (year: Int, month: Int, day: Int, inMonth: Boolean, pileCount: Int) -> Unit,
    onReportDayPileBounds: ((dayKey: String, boundsInRoot: Rect) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val cells = remember(snapshot.year, snapshot.month) {
        buildMonthCells(snapshot.year, snapshot.month)
    }
    val rows = remember(cells) { cells.chunked(7) }
    val rowCount = rows.size
    val photoSizeDp = metrics.photoSizeDp(paperWidthDp.value, rowCount).dp
    val recordedDays = snapshot.recordedDaysAscending
    val recordedIndexMap = remember(recordedDays) {
        recordedDays.withIndex().associate { (idx, d) -> d to idx }
    }
    val recordedCount = recordedDays.size
    val density = LocalDensity.current

    Column(
        modifier = modifier.padding(horizontal = 10.dp),
    ) {
        // Weekday header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(metrics.weekdayHeightDp.dp)
                .padding(bottom = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeekdayLabels.forEachIndexed { idx, label ->
                val isWeekend = idx >= 5
                Text(
                    text = label,
                    color = if (isWeekend) R3Palette.AccentTeal else R3Palette.InkSecondary.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // Date rows (5 or 6 equal height)
        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            rows.forEachIndexed { rowIdx, week ->
                val isLastRow = rowIdx == rows.lastIndex
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        week.forEach { cell ->
                            val pile = if (cell.inMonth) snapshot.dayPiles[cell.day] else null
                            val isSelected = cell.year == selectedYear && cell.month == selectedMonth && cell.day == selectedDay
                            val isToday = cell.year == today.first && cell.month == today.second && cell.day == today.third
                            val isFuture = !isSameOrBeforeToday(cell.year, cell.month, cell.day, today)
                            val recIdx = if (cell.inMonth) recordedIndexMap[cell.day] else null
                            val pileTransform = remember(recIdx, dropProgress, dropReverse, recordedCount, entryElapsedMs) {
                                when {
                                    recIdx == null || recordedCount == 0 -> null
                                    dropProgress != null -> {
                                        val d = RecordCalendarR3Math.evaluatePileDrop(
                                            t = dropProgress,
                                            reverse = dropReverse,
                                            count = recordedCount,
                                            i = recIdx,
                                        )
                                        RecordCalendarR3Math.PileTransform(
                                            alpha = d.opacity,
                                            dyDp = d.dy,
                                            scale = d.scale,
                                            deg = d.deg,
                                        )
                                    }
                                    entryElapsedMs != null -> {
                                        RecordCalendarR3Math.evaluateEntryLanding(recIdx, entryElapsedMs)
                                    }
                                    else -> null
                                }
                            }
                            R3DayCell(
                                cell = cell,
                                pile = pile,
                                isSelected = isSelected,
                                isToday = isToday,
                                isFuture = isFuture,
                                photoSizeDp = photoSizeDp,
                                pileTransform = pileTransform,
                                resolveImageUrl = resolveImageUrl,
                                accessToken = accessToken,
                                cacheScopeTag = cacheScopeTag,
                                interactive = interactive,
                                onClick = { onDayTap(cell.year, cell.month, cell.day, cell.inMonth, pile?.count ?: 0) },
                                onReportPileBounds = onReportDayPileBounds,
                                densityPx = density.density,
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                    }
                    if (!isLastRow) {
                        Canvas(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(1.dp),
                        ) {
                            drawLine(
                                color = R3Palette.DashedLine,
                                start = Offset(0f, 0.5f),
                                end = Offset(size.width, 0.5f),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx())),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun R3DayCell(
    cell: RecordCalendarCell,
    pile: R3DayPile?,
    isSelected: Boolean,
    isToday: Boolean,
    isFuture: Boolean,
    photoSizeDp: Dp,
    pileTransform: RecordCalendarR3Math.PileTransform?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    interactive: Boolean,
    onClick: () -> Unit,
    onReportPileBounds: ((dayKey: String, boundsInRoot: Rect) -> Unit)?,
    densityPx: Float,
    modifier: Modifier = Modifier,
) {
    val isPeak = pile?.isPeak == true
    val shape = RoundedCornerShape(12.dp)
    val bgModifier = when {
        isSelected && isPeak -> Modifier
            .padding(start = 2.dp, end = 2.dp, top = 1.dp, bottom = 2.dp)
            .background(
                Brush.linearGradient(listOf(R3Palette.SelectedStart, R3Palette.SelectedEnd)),
                shape,
            )
            .border(2.dp, R3Palette.PeakSelectedBorder, shape)
        isSelected -> Modifier
            .padding(start = 2.dp, end = 2.dp, top = 1.dp, bottom = 2.dp)
            .shadow(2.dp, shape, ambientColor = Color(0x38235E5A), spotColor = Color(0x38235E5A), clip = false)
            .background(
                Brush.linearGradient(listOf(R3Palette.SelectedStart, R3Palette.SelectedEnd)),
                shape,
            )
            .border(1.dp, Color(0x53FFFFFF), shape)
        isPeak -> Modifier
            .padding(start = 2.dp, end = 2.dp, top = 1.dp, bottom = 2.dp)
            .background(
                Brush.linearGradient(listOf(R3Palette.PeakStart, R3Palette.PeakEnd)),
                shape,
            )
            .border(1.dp, R3Palette.PeakBorder, shape)
        isToday -> Modifier
            .padding(start = 2.dp, end = 2.dp, top = 1.dp, bottom = 2.dp)
            .border(1.dp, R3Palette.TodayOutline, shape)
        else -> Modifier
    }

    val digitColor = when {
        isSelected -> Color.White
        isPeak -> R3Palette.PeakInk
        !cell.inMonth -> R3Palette.InkMuted
        isFuture -> R3Palette.InkFuture
        else -> R3Palette.InkDay
    }

    val a11yText = buildString {
        append("${cell.month}月${cell.day}日")
        if (isToday) append("，今天")
        if (pile != null && pile.count > 0) append("，${pile.count}条鱼获")
        if (isPeak) append("，本月最多")
    }

    Box(
        modifier = modifier
            .then(bgModifier)
            .testTag("r3_day_${cell.dayKey}")
            .semantics {
                contentDescription = a11yText
                selected = isSelected
            }
            .clickable(
                enabled = interactive,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.padding(top = 4.dp).height(19.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = cell.day.toString(),
                    color = digitColor,
                    fontSize = 15.sp,
                    lineHeight = 18.sp,
                    fontWeight = if (isSelected || isPeak || (pile != null && pile.count > 0)) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Normal
                    },
                )
            }
            if (pile != null && pile.count > 0) {
                val tiltDeg = RecordCalendarR3Math.pileTiltDeg(cell.month, cell.day).toFloat()
                val frontReportModifier = if (onReportPileBounds != null) {
                    Modifier.onGloballyPositioned { coords ->
                        val base = coords.boundsInRoot()
                        // Compute rotated AABB around center of front photo
                        val rad = Math.toRadians(tiltDeg.toDouble())
                        val c = kotlin.math.abs(cos(rad)).toFloat()
                        val s = kotlin.math.abs(sin(rad)).toFloat()
                        val w = base.width
                        val h = base.height
                        val rw = w * c + h * s
                        val rh = w * s + h * c
                        val cx = base.center.x - (0.06f * w)
                        val cy = base.center.y
                        onReportPileBounds(
                            cell.dayKey,
                            Rect(cx - rw / 2f, cy - rh / 2f, cx + rw / 2f, cy + rh / 2f),
                        )
                    }
                } else {
                    Modifier
                }
                R3DatePhotoPile(
                    pile = pile,
                    tiltDeg = tiltDeg,
                    sizeDp = photoSizeDp,
                    isSelected = isSelected,
                    transform = pileTransform,
                    resolveImageUrl = resolveImageUrl,
                    accessToken = accessToken,
                    cacheScopeTag = cacheScopeTag,
                    densityPx = densityPx,
                    modifier = Modifier.padding(top = 1.dp).then(frontReportModifier),
                )
            }
        }
    }
}

@Composable
private fun R3DatePhotoPile(
    pile: R3DayPile,
    tiltDeg: Float,
    sizeDp: Dp,
    isSelected: Boolean,
    transform: RecordCalendarR3Math.PileTransform?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    densityPx: Float,
    modifier: Modifier = Modifier,
) {
    val sizePx = sizeDp.value * densityPx
    val layerModifier = if (transform != null) {
        Modifier.graphicsLayer {
            alpha = transform.alpha.toFloat().coerceIn(0f, 1f)
            translationY = (transform.dyDp * densityPx).toFloat()
            scaleX = transform.scale.toFloat()
            scaleY = transform.scale.toFloat()
            rotationZ = transform.deg.toFloat()
            transformOrigin = TransformOrigin.Center
        }
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(sizeDp)
            .then(layerModifier),
    ) {
        // Back photo sheet (when count > 1)
        if (pile.count > 1) {
            val backLean = -1.38f * tiltDeg
            R3MiniPrint(
                record = pile.backCover,
                resolveImageUrl = resolveImageUrl,
                accessToken = accessToken,
                cacheScopeTag = cacheScopeTag,
                sizeDp = sizeDp,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = sizePx * 0.12f
                        translationY = -sizePx * 0.03f
                        rotationZ = backLean
                        scaleX = 0.97f
                        scaleY = 0.97f
                        transformOrigin = TransformOrigin.Center
                    },
            )
        }
        // Front photo sheet
        R3MiniPrint(
            record = pile.frontCover,
            resolveImageUrl = resolveImageUrl,
            accessToken = accessToken,
            cacheScopeTag = cacheScopeTag,
            sizeDp = sizeDp,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = -sizePx * 0.06f
                    rotationZ = tiltDeg
                    transformOrigin = TransformOrigin.Center
                },
        )
        // +N overflow badge (never rotated)
        val badgeText = pile.overflowLabel
        if (badgeText != null) {
            val badgeBg = when {
                isSelected -> R3Palette.BadgeSelectedBg
                pile.isPeak -> R3Palette.BadgePeak
                else -> R3Palette.BadgeNormal
            }
            val badgeFg = if (isSelected) R3Palette.BadgeSelectedInk else Color.White
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 2.dp)
                    .background(badgeBg, RoundedCornerShape(8.dp))
                    .border(1.dp, Color.White, RoundedCornerShape(8.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeText,
                    color = badgeFg,
                    fontSize = 10.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun R3MiniPrint(
    record: R3CatchRecord?,
    resolveImageUrl: (String?) -> String?,
    accessToken: String,
    cacheScopeTag: String,
    sizeDp: Dp,
    modifier: Modifier = Modifier,
) {
    val outerCorner = sizeDp * 0.15f
    val innerCorner = sizeDp * 0.10f
    val sidePad = sizeDp * 0.058f
    val bottomPad = sizeDp * 0.09f
    val outerShape = RoundedCornerShape(outerCorner)
    val innerShape = RoundedCornerShape(innerCorner)
    val imageUrl = remember(record?.rawImageRef) { record?.rawImageRef?.let(resolveImageUrl) }

    Box(
        modifier = modifier
            .shadow(
                elevation = 2.dp,
                shape = outerShape,
                ambientColor = Color(0x380A3231),
                spotColor = Color(0x401B383A),
                clip = false,
            )
            .clip(outerShape)
            .background(Color.White)
            .padding(start = sidePad, top = sidePad, end = sidePad, bottom = bottomPad),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(innerShape)
                .background(R3Palette.PhotoPlaceholderBg),
            contentAlignment = Alignment.Center,
        ) {
            if (!imageUrl.isNullOrBlank() && record != null) {
                RemoteImage(
                    url = imageUrl,
                    authToken = accessToken,
                    cacheIdentity = "$cacheScopeTag:pile:${record.id}",
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    placeholder = {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            FishIllustration(size = sizeDp * 0.56f, bodyColor = Color(0xFF4E838A).copy(alpha = 0.72f))
                        }
                    },
                )
            } else {
                FishIllustration(size = sizeDp * 0.56f, bodyColor = Color(0xFF4E838A).copy(alpha = 0.72f))
            }
        }
    }
}

@Composable
private fun R3YearGrid(
    snapshot: R3PeriodSnapshot,
    selectedYear: Int,
    selectedMonth: Int,
    interactive: Boolean,
    onYearMonthTap: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = remember(snapshot.yearMonths) { snapshot.yearMonths.chunked(3) }
    Column(
        modifier = modifier.padding(start = 11.dp, end = 11.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        rows.forEach { rowMonths ->
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                rowMonths.forEach { m ->
                    R3YearMonthCard(
                        cell = m,
                        isSelected = snapshot.year == selectedYear && m.month == selectedMonth,
                        interactive = interactive,
                        onClick = { onYearMonthTap(m.month) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun R3YearMonthCard(
    cell: R3MonthHeatCell,
    isSelected: Boolean,
    interactive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val cardModifier = when {
        cell.isPeak -> Modifier
            .background(
                Brush.linearGradient(
                    colorStops = arrayOf(
                        0.0f to R3Palette.PeakMonthStart,
                        0.7f to R3Palette.PeakMonthMid,
                        1.0f to R3Palette.PeakMonthEnd,
                    ),
                ),
                shape,
            )
            .border(1.dp, R3Palette.PeakMonthBorder, shape)
        isSelected -> Modifier
            .background(R3Palette.SelectedMonthBg, shape)
            .border(1.dp, R3Palette.SelectedMonthBorder, shape)
        else -> Modifier
    }
    val titleColor = if (cell.isPeak) R3Palette.PeakMonthInk else Color(0xFF093F42)
    val countColor = if (cell.isPeak) R3Palette.PeakMonthInk else Color(0xFF507271)

    Column(
        modifier = modifier
            .clip(shape)
            .then(cardModifier)
            .testTag("r3_year_month_${cell.month}")
            .semantics {
                contentDescription = "${cell.month}月，${cell.totalCatches}条鱼获" + if (cell.isPeak) "，全年最多" else ""
                selected = isSelected
            }
            .clickable(
                enabled = interactive,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${cell.month}月",
                color = titleColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 16.sp,
            )
            Text(
                text = cell.totalCatches.toString(),
                color = countColor,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = if (cell.totalCatches > 0) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        // 7x6 dot matrix
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.6.dp),
        ) {
            for (row in 0 until 6) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    for (col in 0 until 7) {
                        val slot = row * 7 + col
                        val dayNum = slot - cell.leadingMonOffset + 1
                        if (dayNum in 1..cell.daysInMonth) {
                            val count = cell.dayCounts[dayNum] ?: 0
                            val dotColor = if (cell.isPeak) {
                                when {
                                    count >= 3 -> R3Palette.PeakDot3
                                    count == 2 -> R3Palette.PeakDot2
                                    count == 1 -> R3Palette.PeakDot1
                                    else -> R3Palette.PeakDot0
                                }
                            } else {
                                when {
                                    count >= 3 -> R3Palette.Dot3
                                    count == 2 -> R3Palette.Dot2
                                    count == 1 -> R3Palette.Dot1
                                    else -> R3Palette.Dot0
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(dotColor, RoundedCornerShape(2.dp)),
                            )
                        } else {
                            Spacer(Modifier.weight(1f).fillMaxHeight())
                        }
                    }
                }
            }
        }
    }
}
