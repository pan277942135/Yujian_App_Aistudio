package com.yujian.ai.ui.screens

import android.animation.ValueAnimator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import java.util.TimeZone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class CatchSheetState(initial: TimeDraft, clock: CatchMinute, val reduced: Boolean) {
    var draft by mutableStateOf(initial)
    var now by mutableStateOf(clock)
    var closed by mutableStateOf(false)
    var hint by mutableStateOf<String?>(null)
    val motion = WheelMotion()
    fun settle() {
        val axis = motion.axis
        if (axis != null && motion.dragging) change(draft.value.move(axis, kotlin.math.round(motion.rows).toInt(), now))
        motion.stop()
    }
    fun change(value: CatchMinute) {
        hint = null
        draft = draft.choose(value)
    }
    fun pane(mode: TimePane) {
        settle()
        hint = null
        draft = if (mode == TimePane.YEARS) draft.enterYears(now)
            else draft.copy(pane = mode, visible = draft.value.index)
    }
}

/** One dialog for all three modes. The host revalidates the record and owner at delivery. */
@Composable
fun CatchTimeSheet(
    sessionId: String,
    committed: Long?,
    photoEpoch: Long?,
    zone: TimeZone,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    clock: () -> Long = System::currentTimeMillis,
    reduced: Boolean = !ValueAnimator.areAnimatorsEnabled(),
) = key(sessionId, zone.id) {
    fun current() = CatchMinute.from(clock(), zone)
    val original = remember(committed) { committed?.let { CatchMinute.from(it, zone) } }
    val photo = remember(photoEpoch) { photoEpoch?.let { CatchMinute.from(it, zone) } }
    val initialNow = remember { current() }
    val invalid = original?.allowed(initialNow) != true
    val saver = listSaver<CatchSheetState, Int>(
        save = {
            val d = it.draft
            with(d.value) { listOf(year, month, day, hour, minute, d.visible, d.pane.ordinal,
                d.quick?.ordinal ?: -1) }
        },
        restore = { a ->
            CatchSheetState(TimeDraft(CatchMinute(a[0], a[1], a[2], a[3], a[4]), a[5],
                TimePane.values()[a[6]], TimeQuick.values().getOrNull(a[7])), current(), reduced)
        })
    val state = rememberSaveable(sessionId, saver = saver) {
        CatchSheetState(TimeDraft(if (invalid) initialNow else requireNotNull(original)), initialNow, reduced)
    }
    var corrected by rememberSaveable(sessionId) { mutableStateOf(!invalid) }
    var highlight by remember { mutableStateOf<TimeAxis?>(null) }
    val progress = remember { Animatable(if (reduced) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    val confirm by rememberUpdatedState(onConfirm)
    val slide = tween<Float>(if (reduced) 0 else 340, easing = CubicBezierEasing(.18f,.85f,.28f,1f))
    LaunchedEffect(Unit) { progress.animateTo(1f, slide) }
    LaunchedEffect(state.hint) { if (state.hint != null) { delay(1750); state.hint = null } }
    LaunchedEffect(highlight) { if (highlight != null) { delay(600); highlight = null } }
    LaunchedEffect(state) {
        while (true) {
            val time = clock()
            state.now = CatchMinute.from(time, zone)
            delay(60000L - Math.floorMod(time, 60000L))
        }
    }
    LaunchedEffect(state.draft.value) { if (state.draft.value != initialNow) corrected = true }
    fun finish(value: Long? = null) {
        if (state.closed) return
        state.closed = true
        state.motion.stop()
        scope.launch {
            progress.animateTo(0f, slide)
            if (value == null) dismiss() else confirm(value)
        }
    }
    fun back() {
        if (state.closed) return
        when (state.draft.pane) {
            TimePane.CLOCK -> finish()
            TimePane.DAYS -> state.pane(TimePane.CLOCK)
            TimePane.YEARS -> state.pane(TimePane.DAYS)
        }
    }
    fun submit() {
        if (state.closed) return
        state.settle()
        state.now = current()
        val d = state.draft
        val v = d.value
        val epoch = v.instant(zone, committed?.let { zone.getOffset(it) })
        when {
            d.pane == TimePane.YEARS -> state.pane(TimePane.DAYS)
            !d.canConfirm -> state.hint = "请在当前月选择日期"
            !corrected -> state.hint = "原时间无效，请重新选择时间"
            !v.allowed(state.now) -> state.hint = "不能选择未来时间，请重新选择"
            epoch == null -> state.hint = "该时间在当前时区不存在，请重新选择"
            epoch > clock() -> state.hint = "时间已变化，请重新选择"
            else -> finish(if (original == v) committed else epoch)
        }
    }
    Dialog(onDismissRequest = { back() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.setDimAmount(0f)
            if (android.os.Build.VERSION.SDK_INT >= 30 && window != null) {
                window.attributes = window.attributes.apply { setFitInsetsTypes(0) }
            }
            onDispose { state.motion.stop() }
        }
        val view = LocalView.current
        DisposableEffect(view) {
            val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { active ->
                if (active) state.now = current()
            }
            view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
            onDispose { if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
        }
        BackHandler { back() }
        val pane = state.draft.pane
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            val width = maxWidth
            val factor = (width.value / 360f).coerceIn(.8f,1.2f)
            val density = LocalDensity.current
            val safe = WindowInsets.safeDrawing
            val available = maxHeight - with(density) { safe.getTop(this).toDp() }
            val goal = if (pane == TimePane.CLOCK) maxOf(maxHeight * .48f, 365.dp * factor)
                else maxOf(maxHeight * .72f, 520.dp * factor)
            val height by animateDpAsState(minOf(goal, available), tween(if (reduced) 0 else 390,
                easing = CubicBezierEasing(.22f,.78f,.29f,1f)), label = "catch time height")
            val shape = RoundedCornerShape(topStart = width * .076f, topEnd = width * .076f)
            val bottom = maxOf(minOf(width * .102f, height * .11f), with(density) { safe.getBottom(this).toDp() })
            Box(Modifier.fillMaxSize().background(Color(0xff02282c).copy(alpha = .13f * progress.value))
                .clickable(interactionSource = null, indication = null, onClickLabel = "取消选择") { finish() })
            Column(Modifier.fillMaxWidth().height(height)
                .graphicsLayer { translationY = (1 - progress.value) * size.height }
                .clip(shape).background(Brush.linearGradient(listOf(Color(0xf8dbf9f6), Color(0xf9f4fdfb), Color(0xfad6f8f5))))
                .border(1.dp,Color.White.copy(.8f),shape)
                .clickable(interactionSource = null, indication = null) {}
                .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = width * .04f).padding(bottom = bottom)
                .testTag("time-sheet")) {
                val compact = height < 338.dp
                Box(Modifier.fillMaxWidth().height(if (compact) 48.dp else 58.dp * factor)
                    .pointerInput(pane) {
                        var dy = 0f
                        detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = {
                            if (dy > 40.dp.toPx()) back()
                            else if (dy < -25.dp.toPx() && pane == TimePane.CLOCK) state.pane(TimePane.DAYS)
                        }) { change, delta -> change.consume(); dy += delta }
                    }, contentAlignment = Alignment.Center) {
                    Box(Modifier.align(Alignment.TopCenter).padding(top = 9.dp).size(44.dp,5.dp)
                        .background(Color(0xff71aba8), CircleShape))
                    Text("钓获时间", Modifier.padding(top = 12.dp), color = timeInk, fontSize = (20 * factor).sp,
                        fontWeight = FontWeight.Bold)
                    IconButton({ finish() }, Modifier.align(Alignment.CenterEnd).testTag("time-dismiss")) {
                        Icon(Icons.Outlined.Close, "关闭", tint = timeInk)
                    }
                }
                val cta = (width * .126f).coerceIn(48.dp, 58.dp)
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val bodyMin = if (pane == TimePane.CLOCK) 207.dp else 356.dp
                    val contentHeight = maxOf(maxHeight, bodyMin)
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        Column(Modifier.fillMaxWidth().height(contentHeight)) {
                            Row(Modifier.fillMaxWidth().height(41.dp * factor).padding(horizontal = 7.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                TimeQuick.values().forEach { key ->
                                    val enabled = key != TimeQuick.PHOTO || photo?.allowed(state.now) == true
                                    Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                                        .semantics { if (!enabled) stateDescription = "没有可靠的拍摄时间" }
                                        .clickable(enabled = enabled) {
                                            state.settle()
                                            state.now = current()
                                            state.draft = state.draft.choose(state.draft.value.quick(key, state.now, photo),key)
                                            state.hint = null
                                            corrected = true
                                        }, contentAlignment = Alignment.Center) {
                                        Box(Modifier.fillMaxWidth().height(29.dp * factor)
                                            .background(if (state.draft.quick == key) timeMint else Color.White.copy(.8f), CircleShape)
                                            .border(1.dp,Color.White,CircleShape))
                                        Text(key.label, color = timeInk.copy(if (enabled) 1f else .38f),
                                            fontSize = (13 * factor).sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                            }
                            TimePaneBody(state, factor, highlight, Modifier.weight(1f)) { axis ->
                                state.pane(TimePane.CLOCK)
                                if (!reduced) highlight = axis
                            }
                            Spacer(Modifier.height(14.dp * factor))
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(cta).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xffffedac),Color(0xffffdc7c),Color(0xffffe89b))))
                    .border(1.dp, Color.White, CircleShape).testTag("time-confirm")
                    .clickable(enabled = !state.closed) { submit() }, contentAlignment = Alignment.Center) {
                    Text(if (pane == TimePane.YEARS) "确定年月" else "确定", color = timeInk,
                        fontWeight = FontWeight.Bold, fontSize = (19 * factor).sp)
                }
            }
            val message = state.hint ?: if (!corrected) "原时间无效，请重新选择时间" else null
            if (message != null) Text(message, Modifier.padding(bottom = bottom + 60.dp)
                .background(timeInk, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }, color = Color.White, fontSize = 14.sp)
        }
    }
}
