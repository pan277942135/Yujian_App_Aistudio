package com.yujian.ai.ui.designsystem.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import com.yujian.ai.ui.theme.SoftWater
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun dismissWaterSheet(fraction: Float, speedDp: Float) =
    fraction > 1f / 3f || (fraction > .04f && speedDp > 950f)

private val LocalSheetDepth = staticCompositionLocalOf<MutableFloatState?> { null }

/** The sheet has its own dialog window, only the underlying page is scaled. */
@Composable
fun WaterSheetHost(content: @Composable () -> Unit) {
    val depth = remember { mutableFloatStateOf(0f) }
    val reduced = rememberYuJianReduceMotion()
    CompositionLocalProvider(LocalSheetDepth provides depth) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            val s = if (reduced) 1f else 1f - .028f * depth.floatValue
            scaleX = s
            scaleY = s
        }) { content() }
    }
}

@Composable
fun WaterSheet(
    onDismissRequest: () -> Unit,
    busy: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduced = rememberYuJianReduceMotion()
    val depth = LocalSheetDepth.current
    val scope = rememberCoroutineScope()
    val close by rememberUpdatedState(onDismissRequest)
    val locked by rememberUpdatedState(busy)
    var visible by remember { mutableFloatStateOf(if (reduced) 1f else 0f) }
    var height by remember { mutableFloatStateOf(1f) }
    var movement by remember { mutableStateOf<Job?>(null) }
    var closing by remember { mutableStateOf(false) }
    fun place(value: Float) {
        visible = value.coerceIn(0f, 1f)
        depth?.floatValue = visible
    }
    fun settle(hide: Boolean, duration: Int) {
        if (closing || (hide && locked)) return
        movement?.cancel()
        closing = hide
        movement = scope.launch {
            val end = if (hide) 0f else 1f
            if (reduced) place(end) else animate(visible, end, animationSpec = tween(duration)) { v, _ -> place(v) }
            if (hide && !locked) {
                close()
                // A dirty form can retain the panel while opening its discard confirmation.
                withFrameNanos { }
            }
            if (locked || hide) {
                closing = false
                place(1f)
            }
        }
    }
    DisposableEffect(depth) {
        settle(false, 315)
        onDispose {
            movement?.cancel()
            depth?.floatValue = 0f
        }
    }
    Dialog(
        onDismissRequest = { settle(true, 225) },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            // The edge-to-edge dialog measures against the entire display. Compose
            // consumes the bars below, so do not inset the window frame a second time.
            if (window != null && android.os.Build.VERSION.SDK_INT >= 30) {
                val params = window.attributes
                if (params.fitInsetsTypes != 0) {
                    params.setFitInsetsTypes(0)
                    window.attributes = params
                }
            }
        }
        val density = LocalDensity.current.density
        BackHandler { settle(true, 225) }
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.matchParentSize()
                .graphicsLayer { alpha = visible }
                .background(Color(0x69032F35))
                .semantics { contentDescription = "关闭面板" }
                .clickable(enabled = !busy && !closing) { settle(true, 225) })
            Column(
                Modifier.align(Alignment.BottomCenter).statusBarsPadding().imePadding()
                    .widthIn(max = 620.dp).fillMaxWidth()
                    .onSizeChanged { height = it.height.coerceAtLeast(1).toFloat() }
                    .graphicsLayer { translationY = (1f - visible) * height }
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(SoftWater).navigationBarsPadding(),
            ) {
                Box(
                    Modifier.fillMaxWidth().height(48.dp)
                        .semantics {
                            contentDescription = "下拉关闭"
                            if (!busy) dismiss { settle(true, 225); true }
                        }
                        .draggable(
                            state = rememberDraggableState { dy -> place(visible - dy / height) },
                            orientation = Orientation.Vertical, enabled = !busy && !closing,
                            onDragStarted = { movement?.cancel() },
                            onDragStopped = { speed ->
                                settle(dismissWaterSheet(1f - visible, speed / density), 225)
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) { Box(Modifier.size(44.dp, 5.dp).background(Color(0x44225B5D), RoundedCornerShape(3.dp))) }
                content()
            }
        }
    }
}
