package com.yujian.ai.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal val timeInk = Color(0xff06383c)
internal val timeMint = Color(0xffc1f4ee)
internal fun Int.two() = toString().padStart(2, '0')

internal class WheelMotion {
    val tickets = WheelTicket()
    var axis by mutableStateOf<TimeAxis?>(null)
    var rows by mutableFloatStateOf(0f)
    var job: Job? = null
    var dragging = false
    fun stop() {
        tickets.start()
        job?.cancel()
        rows = 0f
        axis = null
        dragging = false
    }
}

private fun label(axis: TimeAxis, v: CatchMinute, now: CatchMinute): String = when (axis) {
    TimeAxis.DAY -> {
        val date = when {
            v.sameDay(now) -> "今天"
            v.sameDay(now.shifted(TimeAxis.DAY,-1)) -> "昨天"
            else -> "${v.month}月${v.day}日"
        }
        "$date  周${"一二三四五六日"[v.weekday]}"
    }
    TimeAxis.HOUR -> v.hour.two()
    TimeAxis.MINUTE -> v.minute.two()
    TimeAxis.YEAR -> "${v.year}年"
    TimeAxis.MONTH -> "${v.month}月"
}

@Composable
internal fun TimeWheels(
    state: CatchSheetState, years: Boolean, scale: Float, focus: TimeAxis?, modifier: Modifier,
) {
    val axes = if (years) listOf(TimeAxis.YEAR, TimeAxis.MONTH)
        else listOf(TimeAxis.DAY, TimeAxis.HOUR, TimeAxis.MINUTE)
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().fillMaxHeight(.218f)
            .background(Brush.horizontalGradient(listOf(Color(0xffdcf9f6), timeMint, Color(0xffd6faf7))),
                RoundedCornerShape(30.dp)))
        Row(Modifier.fillMaxSize()) {
            axes.forEach { axis ->
                val weight = when {
                    years -> .5f
                    axis == TimeAxis.DAY -> .56f
                    else -> .22f
                }
                TimeWheel(state, axis, (if (years) 23f else 16f) * scale,
                    Modifier.weight(weight).fillMaxHeight().then(if (axis == focus)
                        Modifier.background(timeMint.copy(.4f), RoundedCornerShape(16.dp)) else Modifier))
            }
        }
    }
}

@Composable
private fun TimeWheel(state: CatchSheetState, axis: TimeAxis, font: Float, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val motion = state.motion
    val base = state.draft.value
    val now = state.now
    val pos = if (motion.axis == axis) motion.rows else 0f
    val center = pos.roundToInt()
    val values = remember(center, axis, base, now) {
        (-4..4).map { i ->
            val v = base.shifted(axis, center + i)
            label(axis, v, now) to v.allowed(now)
        }
    }
    fun step(delta: Int): Boolean {
        if (state.closed) return false
        state.settle()
        state.change(state.draft.value.move(axis, delta, state.now))
        return true
    }
    val unit = when (axis) {
        TimeAxis.DAY -> "日期"
        TimeAxis.HOUR -> "小时"
        TimeAxis.MINUTE -> "分钟"
        TimeAxis.YEAR -> "年份"
        TimeAxis.MONTH -> "月份"
    }
    BoxWithConstraints(modifier.clipToBounds()
        .testTag("time-${axis.name.lowercase()}")
        .semantics(mergeDescendants = true) {
            contentDescription = unit
            stateDescription = values[4].first
            customActions = listOf(CustomAccessibilityAction("增加$unit") { step(1) },
                CustomAccessibilityAction("减少$unit") { step(-1) })
        }.pointerInput(state, axis) {
            awaitEachGesture {
                val first = awaitFirstDown(false)
                first.consume()
                if (state.closed) return@awaitEachGesture
                val row = size.height / 5f
                if (row <= 0f) return@awaitEachGesture
                val carry = if (motion.axis == axis && !motion.dragging) motion.rows else 0f
                state.settle()
                val id = motion.tickets.start()
                motion.axis = axis
                motion.rows = carry
                motion.dragging = true
                val origin = state.draft.value
                var velocity = 0f
                var moved = false
                var last = first
                var target = 0
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: return@awaitEachGesture
                    if (motion.axis != axis || state.closed) return@awaitEachGesture
                    val dt = change.uptimeMillis - last.uptimeMillis
                    val delta = (last.position.y - change.position.y) / row
                    if (abs(change.position.y - first.position.y) > 4.dp.toPx()) moved = true
                    if (moved && delta != 0f) {
                        velocity = if (dt > 90) 0f else velocity * .58f + .42f * delta / dt.coerceAtLeast(8)
                        motion.rows = carry + (first.position.y - change.position.y) / row
                        last = change
                    }
                    change.consume()
                    if (!change.pressed) {
                        target = if (moved) projectedSteps(motion.rows, velocity, change.uptimeMillis - last.uptimeMillis)
                            else ((change.position.y - size.height / 2f) / row + carry).roundToInt()
                        break
                    }
                }
                if (!motion.tickets.claim(id)) return@awaitEachGesture
                val final = origin.move(axis, target, state.now)
                val distance = target - motion.rows
                motion.dragging = false
                // Publish the final minute before the visual spring can be interrupted.
                state.change(final)
                val initial = if (final == origin.shifted(axis, target)) -distance else 0f
                motion.rows = initial
                if (!state.reduced && initial != 0f) motion.job = scope.launch {
                    animate(initial, 0f, animationSpec = tween(
                        (180 + 40 * abs(distance)).toInt().coerceAtMost(460),
                        easing = Easing { val u = 1f - it; 1f - u*u*u }
                    )) { value, _ -> motion.rows = value }
                }
            }
        }, contentAlignment = Alignment.Center) {
        val row = maxHeight / 5
        val fontSize = minOf(font, row.value * .74f)
        values.forEachIndexed { i, (value, enabled) ->
            val distance = center + i - 4 - pos
            val strength = abs(distance)
            if (strength <= 3.15f) {
                Text(value, Modifier.offset(y = row * distance).graphicsLayer {
                    alpha = if (!enabled) .18f else when {
                        strength < 1 -> 1f - .45f * strength
                        else -> (.55f - .17f * (strength - 1f)).coerceAtLeast(.18f)
                    }
                    scaleX = 1.075f - minOf(.24f, strength * .11f)
                    scaleY = scaleX
                }.clearAndSetSemantics {}, color = Color(0xff043c40),
                    fontWeight = if (strength < .5f) FontWeight.Bold else FontWeight.Medium,
                    fontSize = fontSize.sp, maxLines = 1)
            }
        }
    }
}
