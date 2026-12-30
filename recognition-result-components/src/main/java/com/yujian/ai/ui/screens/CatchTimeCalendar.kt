package com.yujian.ai.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable
internal fun TimePaneBody(
    state: CatchSheetState, scale: Float, highlight: TimeAxis?, modifier: Modifier,
    returnTo: (TimeAxis) -> Unit,
) {
    val duration = if (state.reduced) 0 else 160
    Crossfade(state.draft.pane, modifier.fillMaxWidth(), tween(duration), label = "time view") { pane ->
        val d = state.draft
        val v = d.value
        Column(Modifier.fillMaxSize()) {
            if (pane == TimePane.CLOCK) {
                Row(Modifier.fillMaxWidth().height(36.dp * scale), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(.56f).fillMaxHeight().testTag("time-month-toggle")
                        .clickable { state.pane(TimePane.DAYS) }.padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.CalendarToday, null, Modifier.size(17.dp), tint = timeInk)
                        Spacer(Modifier.width(6.dp))
                        Text("${v.year}年${v.month}月", color = timeInk, fontWeight = FontWeight.Bold,
                            fontSize = (15 * scale).sp, maxLines = 1)
                        Icon(Icons.Outlined.KeyboardArrowDown,"展开月历", tint = timeInk)
                    }
                    listOf("时","分").forEach { label ->
                        Box(Modifier.weight(.22f), contentAlignment = Alignment.Center) {
                            Text(label, color = timeInk, fontSize = (15 * scale).sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                HorizontalDivider(color = timeInk.copy(.10f))
                TimeWheels(state,false,scale,highlight, Modifier.weight(1f).fillMaxWidth())
            } else {
                if (pane == TimePane.DAYS) TimeGrid(state,scale, Modifier.weight(1f)) else {
                    Spacer(Modifier.height(20.dp * scale))
                    TimeWheels(state,true,scale,null,Modifier.weight(1f).fillMaxWidth())
                    Spacer(Modifier.height(27.dp * scale))
                }
                HorizontalDivider(color = timeInk.copy(.12f))
                Row(Modifier.fillMaxWidth().height(77.dp * scale),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(Icons.Outlined.Schedule, null, Modifier.size(22.dp), tint = timeInk)
                    Text("时间", Modifier.padding(start = 8.dp, end = 28.dp), color = timeInk,
                        fontWeight = FontWeight.Bold,fontSize = (16 * scale).sp)
                    listOf(TimeAxis.HOUR,TimeAxis.MINUTE).forEachIndexed { i, axis ->
                        if (i > 0) Text(":", Modifier.padding(horizontal = 12.dp), color = timeInk, fontWeight = FontWeight.Bold)
                        Box(Modifier.size(72.dp * scale, 48.dp).clickable { returnTo(axis) },
                            contentAlignment = Alignment.Center) {
                            Box(Modifier.fillMaxWidth().height(39.dp).background(timeMint.copy(.65f), RoundedCornerShape(12.dp)))
                            Text((if (i == 0) v.hour else v.minute).two(), color = timeInk,
                                fontWeight = FontWeight.Bold, fontSize = (22 * scale).sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimeGrid(state: CatchSheetState, scale: Float, modifier: Modifier) {
    fun browse(n: Int) {
        state.settle()
        state.draft = state.draft.browse(n,state.now)
        state.hint = null
    }
    val month = state.draft.visible
    Column(modifier.fillMaxWidth().pointerInput(state) {
        var dx = 0f
        detectHorizontalDragGestures(onDragStart = { dx = 0f }, onDragEnd = {
            if (dx > 42.dp.toPx()) browse(-1)
            else if (dx < -42.dp.toPx()) browse(1)
        }) { e, delta -> dx += delta; e.consume() }
    }) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton({ browse(-1) }, enabled = month > CatchMinute.FIRST_MONTH) {
                Icon(Icons.Outlined.KeyboardArrowLeft,"上个月")
            }
            Row(Modifier.fillMaxHeight().testTag("time-month-toggle").clickable { state.pane(TimePane.YEARS) },
                verticalAlignment = Alignment.CenterVertically) {
                Text("${month / 12}年${month % 12 + 1}月", color = timeInk, fontSize = (18*scale).sp,
                    fontWeight = FontWeight.Bold)
                Icon(Icons.Outlined.KeyboardArrowDown, "选择年月", tint = timeInk)
            }
            IconButton({ browse(1) }, enabled = month < state.now.index) {
                Icon(Icons.Outlined.KeyboardArrowRight,"下个月")
            }
        }
        Row(Modifier.fillMaxWidth()) {
            "一二三四五六日".forEach { name ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(name.toString(), fontSize = 14.sp, color = timeInk.copy(.68f))
                }
            }
        }
        AnimatedContent(month, Modifier.weight(1f).fillMaxWidth().testTag("time-grid"),
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                val timing = if (state.reduced) 0 else 225
                (slideInHorizontally(tween(timing)) { it * dir * 8 / 100 } + fadeIn(tween(timing)))
                    .togetherWith(slideOutHorizontally(tween(timing)) { -it * dir * 8 / 100 } + fadeOut(tween(timing)))
            },label = "browse month") { index ->
            val days = remember(index) {
                val first = CatchMinute(index / 12, index % 12 + 1,1,0,0)
                val start = first.firstColumn
                List(first.weeks * 7) { slot ->
                    val n = slot - start + 1
                    if (n in 1..first.dayCount) first.copy(day = n) else null
                }.chunked(7)
            }
            Column(Modifier.fillMaxSize().padding(vertical = 6.dp)) {
                days.forEach { week ->
                    Row(Modifier.fillMaxWidth().weight(1f)) {
                        for (day in week) {
                            if (day == null) Spacer(Modifier.weight(1f)) else {
                                val active = day.sameDay(state.draft.value)
                                val valid = index == state.draft.visible && day <= state.now
                                Box(Modifier.weight(1f).fillMaxHeight().testTag("time-date-${day.dateKey}")
                                    .semantics { selected = active; contentDescription = day.dateKey }
                                    .clickable(enabled = valid) {
                                        val old = state.draft.value
                                        state.change(minOf(day.copy(hour = old.hour,minute = old.minute),state.now))
                                    }, contentAlignment = Alignment.Center) {
                                    Box(Modifier.fillMaxHeight(.96f).aspectRatio(1f,matchHeightConstraintsFirst = true)
                                        .then(when {
                                            active -> Modifier.background(Brush.verticalGradient(listOf(
                                                Color(0xff087a70),Color(0xff003d3e))), CircleShape)
                                            day.sameDay(state.now) -> Modifier.border(2.dp,Color(0xffefbd50),CircleShape)
                                            else -> Modifier
                                        }))
                                    Text(day.day.toString(),color = if (active) Color.White else timeInk.copy(if (valid) 1f else .35f),
                                        fontSize = (16 * scale).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
