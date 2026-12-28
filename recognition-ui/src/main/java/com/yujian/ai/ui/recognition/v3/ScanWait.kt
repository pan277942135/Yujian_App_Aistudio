package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.feedback.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal data class ScanWait(val message: String?, val actions: Boolean)

internal fun scanWait(ms: Long, ready: Boolean, cancelled: Boolean) = when {
    ready -> ScanWait(null, false)
    cancelled -> ScanWait("已取消 · 原照已保留", true)
    ms < 800 -> ScanWait(null, false)
    ms < 5000 -> ScanWait("鱼种识别中", false)
    else -> ScanWait("识别还需要一点时间", ms >= 10000)
}

@Composable
internal fun WaitControls(state: ScanWait, cancelled: Boolean, view: ScanViewport, onLeft: () -> Unit, onRight: () -> Unit) {
    val text = state.message ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val y = view.shutter.y
        val water = com.yujian.ai.recognition.ui.BuildConfig.WAIT_GLOW
        val glass = if (water) Color(0xE8E2F7F7) else Color(0xDBF0FFFA)
        val ink = if (water) Color(0xFF073F42) else Color(0xFF07585B)
        fun Modifier.at(center: Float) = layout { measurable, limits ->
            val child = measurable.measure(limits)
            layout(child.width, limits.maxHeight) {
                child.place(0, (center - child.height / 2).roundToInt().coerceIn(0, limits.maxHeight - child.height))
            }
        }
        Text(if (cancelled) rfTitle(23) else if (state.actions) rfTitle(22) else if (text == "识别还需要一点时间") rfTitle(21) else text, color = ink, fontSize = if (water) 14.sp else 13.sp, modifier = Modifier.align(Alignment.TopCenter)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .at(view.promptY).background(glass, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp))
        if (state.actions) {
            Row(Modifier.fillMaxWidth().at(y).padding(horizontal = maxWidth * .04f), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onLeft, Modifier.width(this@BoxWithConstraints.maxWidth * (if (water) .31f else .26f)).heightIn(min = 48.dp).background(glass, CircleShape)) {
                    Text(if (cancelled) rfAction(23) else rfAction(22,true), color = ink, fontSize = 12.sp)
                }
                TextButton(onRight, Modifier.width(this@BoxWithConstraints.maxWidth * (if (water) .31f else .26f)).heightIn(min = 48.dp).background(glass, CircleShape)) {
                    Text(if(cancelled) rfAction(23,true) else rfAction(22), color = ink, fontSize = 12.sp)
                }
            }
        }
    }
}
