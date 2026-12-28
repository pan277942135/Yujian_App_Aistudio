package com.yujian.ai.ui.recognition.v3

import androidx.compose.foundation.gestures.detectTapGestures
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
internal fun Modifier.photoTaps(full: Boolean, single: () -> Unit, double: (Offset) -> Unit): Modifier {
    val one by rememberUpdatedState(single)
    val two by rememberUpdatedState(double)
    return pointerInput(full) {
        coroutineScope {
            var pending: Job? = null
            var last = 0L
            var point = Offset.Zero
            detectTapGestures(onTap = { next ->
                val now = android.os.SystemClock.uptimeMillis()
                val prior = pending?.isActive == true
                pending?.cancel()
                if (prior && pairedTap(now - last, (next - point).getDistance() / density, full)) {
                    pending = null
                    two(next)
                } else {
                    if (prior) one()
                    point = next
                    last = now
                    pending = launch { delay(if (full) 261L else 256L); one() }
                }
            })
        }
    }
}

@Composable
fun Modifier.realmGestures(enabled: Boolean, back: Boolean, turn: () -> Unit, expand: () -> Unit): Modifier =
    (if (enabled) photoTaps(false, turn) { expand() } else this).semantics {
        contentDescription = if (back) "鱼境" else "鱼获原照"
        if (enabled) {
            onClick(if (back) "切回原照" else "查看鱼境") { turn(); true }
            customActions = listOf(CustomAccessibilityAction("全屏查看") { expand(); true })
        }
    }
