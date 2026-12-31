package com.yujian.ai.ui.recorddetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Read-only detail slots. Editing still enters the record editor with the original value. */
@Composable
internal fun DetailFacts05(length: String?, weight: String?, location: String, time: String,
                           modifier: Modifier, open: (CatchEditTarget) -> Unit) {
    val ink = Color(0xff063e45)
    val measure = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val u = maxWidth / 393
        val base = TextStyle(color = ink, fontWeight = FontWeight.Bold)
        fun width(text: String, style: TextStyle) = measure.measure(text, style, softWrap = false).size.width
        fun metricStyle(text: String, size: Int, lane: Int, serif: Boolean = false): TextStyle {
            val style = base.copy(fontSize = (size * u.value).sp,
                fontFamily = if (serif) FontFamily.Serif else FontFamily.Default,
                fontStyle = if (serif) FontStyle.Italic else FontStyle.Normal)
            val fit = with(density) { (u * lane).toPx() } / width(text, style).coerceAtLeast(1)
            return style.copy(fontSize = style.fontSize * minOf(1f, fit))
        }
        @Composable fun RowScope.metric(value: String?, unit: String, label: String, target: CatchEditTarget) {
            Column(Modifier.weight(1f).clickable(role = Role.Button) { open(target) }
                .heightIn(min = maxOf(48.dp, u * 74)), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                if (value.isNullOrBlank()) {
                    Text("待补充", style = metricStyle("待补充", 22, 133))
                } else Row {
                    Text(value, Modifier.alignByBaseline(), style = metricStyle(value, 45, 133, true), maxLines = 1)
                    Spacer(Modifier.width(u * 5))
                    Text(unit, Modifier.alignByBaseline(), style = metricStyle(unit, 22, 34, true), maxLines = 1)
                }
                Text(label, style = metricStyle(label, 18, 120))
            }
        }
        val place = location.ifBlank { "待补充" }
        val stamp = time.ifBlank { "待补充" }.trim()
        val clockStyle = base.copy(fontSize = (16 * u.value).sp,
            fontFamily = FontFamily.Default, letterSpacing = 0.sp)
        val placeStyle = base.copy(fontSize = (17 * u.value).sp)
        val icon = u * 19
        val gap = u * 5
        val divider = u * 13
        val available = maxWidth - u * 24
        // Keep the whole localized clock, including its icon. Round each occupied slot up.
        val clockText = with(density) { width(stamp, clockStyle).toDp() + 4.dp }
        val clock = with(density) {
            maxOf(48.dp, (icon.roundToPx() + gap.roundToPx()).toDp() + clockText)
        }
        val minimum = with(density) {
            maxOf(48.dp, icon + gap + minOf(width(place, placeStyle), width("待补充", placeStyle)).toDp() + 2.dp)
        }
        val stacked = clock + minimum + divider > available
        val timeLines = if (clock > available)
            stamp.replace(Regex("""\s+(?=\d{1,2}[:：]\d{2})"""), "\n") else stamp
        @Composable fun field(isTime: Boolean, slot: Modifier) {
            val target = if (isTime) CatchEditTarget.TIME else CatchEditTarget.LOCATION
            Row(slot.heightIn(min = maxOf(48.dp, u * 54)).testTag(if (isTime) "detail-clock" else "detail-place")
                .clickable(role = Role.Button) { open(target) }, verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                Icon(if (isTime) Icons.Outlined.Schedule else Icons.Outlined.LocationOn,
                    if (isTime) "钓获时间" else "地点", Modifier.size(icon), ink)
                Spacer(Modifier.width(gap))
                // Give the glyphs their measured width including the rounding allowance.
                // Padding the parent alone leaves BasicText at its intrinsic line edge.
                if (isTime) BasicText(timeLines, modifier = Modifier.width(clockText),
                    style = clockStyle, softWrap = true, maxLines = if (stamp == timeLines) 1 else 2)
                else Text(place, style = placeStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.padding(horizontal = u * 12)) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically) {
                metric(length, "cm", "长度", CatchEditTarget.LENGTH)
                Spacer(Modifier.padding(vertical = 8.dp).width(1.dp).fillMaxHeight().background(ink.copy(alpha = .24f)))
                metric(weight, "kg", "重量", CatchEditTarget.WEIGHT)
            }
            if (stacked) {
                field(false, Modifier.fillMaxWidth())
                field(true, Modifier.fillMaxWidth())
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                field(false, Modifier.weight(1f))
                Box(Modifier.width(divider), contentAlignment = Alignment.Center) {
                    Spacer(Modifier.size(1.dp, u * 18).background(ink.copy(alpha = .24f)))
                }
                field(true, Modifier.widthIn(min = maxOf(clock, (available - divider) / 2)))
            }
        }
    }
}
