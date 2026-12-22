package com.yujian.ai.ui.recognition.v3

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
internal fun WaitControls(state: ScanWait, cancelled: Boolean, onLeft: () -> Unit, onRight: () -> Unit) {
    val text = state.message ?: return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val unit = minOf(constraints.maxWidth / 420f, constraints.maxHeight / 935f)
        val y = constraints.maxHeight * if (SharedShutterAnchor.active) SharedShutterAnchor.centerNormY else 707f / 810f
        val radius = if (SharedShutterAnchor.active) SharedShutterAnchor.opticalDiameterPx / 2f else 49.635f * unit
        val glass = Color(0xDBF0FFFA)
        val ink = Color(0xFF07585B)
        fun Modifier.at(center: Float) = layout { measurable, limits ->
            val child = measurable.measure(limits)
            layout(child.width, limits.maxHeight) {
                child.place(0, (center - child.height / 2).roundToInt().coerceIn(0, limits.maxHeight - child.height))
            }
        }
        Text(text, color = ink, fontSize = 13.sp, modifier = Modifier.align(Alignment.TopCenter)
            .at(y - radius - 19 * unit).background(glass, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp))
        if (state.actions) {
            Row(Modifier.fillMaxWidth().at(y).padding(horizontal = maxWidth * .04f), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onLeft, Modifier.width(this@BoxWithConstraints.maxWidth * .26f).heightIn(min = 48.dp).background(glass, CircleShape)) {
                    Text(if (cancelled) "重试识别" else "取消识别", color = ink, fontSize = 12.sp)
                }
                TextButton(onRight, Modifier.width(this@BoxWithConstraints.maxWidth * .26f).heightIn(min = 48.dp).background(glass, CircleShape)) {
                    Text("重新选图", color = ink, fontSize = 12.sp)
                }
            }
        }
    }
}
