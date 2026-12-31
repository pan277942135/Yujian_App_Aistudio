package com.yujian.ai.ui.recognition.v3

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import kotlinx.coroutines.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics


internal fun pairedTap(elapsed: Long, distanceDp: Float, full: Boolean) =
    elapsed in 0L..(if (full) 260L else 255L) && distanceDp < (if (full) 38f else 34f)

@Composable
internal fun Modifier.photoTaps(full: Boolean, single: () -> Unit, pond: PondSession? = null, rejectDrags: Boolean = false, double: (Offset) -> Unit): Modifier {
    val one by rememberUpdatedState(single)
    val two by rememberUpdatedState(double)
    return pointerInput(full, pond, rejectDrags) {
        coroutineScope {
            var pending: Job? = null
            var send: () -> Unit = {}
            var last = 0L
            var point = Offset.Zero
            // A cancelled edge swipe can finish inside the photo. Observe the
            // entire path before Main pass, without consuming scroll or Back.
            var dragged = false
            if (rejectDrags) launch(start = CoroutineStart.UNDISPATCHED) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    dragged = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.any { it.id != down.id ||
                                (it.position - down.position).getDistance() > viewConfiguration.touchSlop }) {
                            dragged = true
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            detectTapGestures(onTap = { next ->
                if (dragged) return@detectTapGestures
                val now = android.os.SystemClock.uptimeMillis()
                val prior = pending?.isActive == true
                pending?.cancel()
                if (prior && pairedTap(now - last, (next - point).getDistance() / density, full)) {
                    pending = null
                    two(next)
                } else {
                    if (prior) send()
                    val generation = pond?.gesture
                    val at = pond?.time?.ms
                    val hit = next * (420f / size.width.coerceAtLeast(1))
                    val dynamic = pond?.presenting == true
                    send = action@{
                        if(generation != pond?.gesture) return@action
                        if (dynamic && at != null) pond?.tap(at,hit,one) else one()
                    }
                    point = next
                    last = now
                    pending = launch { delay(if (full) 261L else 256L); send() }
                }
            })
        }
    }
}

@Composable
fun Modifier.realmGestures(enabled: Boolean, back: Boolean, turn: () -> Unit, expand: () -> Unit, pond: PondSession? = null, rejectDrags: Boolean = false): Modifier =
    (if (enabled) photoTaps(false, turn, pond, rejectDrags) { expand() } else this).semantics {
        contentDescription = if (back) "鱼境" else "鱼获原照"
        if (enabled) {
            onClick(if (back) "切回原照" else "查看鱼境") { turn(); true }
            customActions = buildList {
                add(CustomAccessibilityAction("全屏查看") { expand(); true })
                if (pond?.presenting == true && !pond.reduced) add(CustomAccessibilityAction("唤鱼") {
                    pond.tap(pond.time.ms,Offset(210f,210f),turn)
                    true
                })
            }
        }
    }
