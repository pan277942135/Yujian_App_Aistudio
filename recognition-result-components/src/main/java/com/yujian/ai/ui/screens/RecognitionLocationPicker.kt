package com.yujian.ai.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.*
import com.yujian.ai.privacy.*
import com.yujian.ai.recognition.result.components.R
import com.yujian.ai.ui.recognition.result.*
import kotlinx.coroutines.*

private enum class PickerPage { DEFAULT, PRECISE, SEARCH, MANUAL }

private suspend fun <T> queryPlace(block: suspend () -> T?): T? = try {
    boundedLookup(8000L, block)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}

@Composable
fun ResultLocationPickerSheet(
    value: String, resolving: Boolean, currentLocationError: String?,
    onDismiss: () -> Unit, onSelectPlace: (RecognitionPlace) -> Unit,
    onClearLocation: () -> Unit, ownerKey: String, editingHistory: Boolean = false,
    fromGallery: Boolean = false, initial: RecognitionPlace? = null,
    onRequest: (LocationIntent, PlaceProvider?) -> Unit = { _, _ -> }, onCancelRequest: () -> Unit = {},
    unnamedPoint: PlacePoint? = null, onRetryAddress: (PlaceProvider?) -> Unit = {},
    recentered: RecognitionPlace? = null, onRecentered: () -> Unit = {},
) = key(ownerKey, value) {
    val context = LocalContext.current
    val store = remember(context) { OwnerLocationPreferences(context) }
    fun current() = store.currentOwnerKey() == ownerKey
    fun recents() = if (!current()) emptyList() else store.visibleRecents(value, 2, ownerKey)
        .map { RecognitionPlace(it.name) }
    var recent by remember { mutableStateOf(recents()) }
    val factory = LocalPlaceMapFactory.current
    val lookup = LocalAddressLookup.current
    var attempt by remember { mutableIntStateOf(0) }
    var mapConsent by remember(ownerKey) { mutableStateOf(false) }
    var failed by remember(attempt) { mutableStateOf(false) }
    val map = remember(factory, attempt, mapConsent, failed) {
        if (!mapConsent || failed || !current()) null else runCatching { factory?.invoke() }.getOrNull()
    }
    DisposableEffect(map) { onDispose { map?.close() } }
    val provider = map?.places ?: remember(context, lookup) { SystemPlaces(context, lookup) }
    val session = remember { PlaceSelection(initial?.takeIf { it.name == value }) }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var page by rememberSaveable(ownerKey) { mutableStateOf(PickerPage.DEFAULT) }
    var input by rememberSaveable(ownerKey, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var hits by remember { mutableStateOf<List<RecognitionPlace>?>(null) }
    var target by remember { mutableStateOf(session.target) }
    var device by remember { mutableStateOf(target?.takeIf { it.source == PointSource.DEVICE }) }
    var selected by remember { mutableStateOf(session.candidate) }
    var moving by remember { mutableStateOf(false) }
    var gesture by remember(attempt) { mutableLongStateOf(-1L) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }
    val searching = page == PickerPage.SEARCH
    val manual = page == PickerPage.MANUAL
    val editing = searching || manual
    val precise = page == PickerPage.PRECISE
    val clean = DeltaPlace.clean(input.text)
    val valid = input.composition == null && DeltaPlace.valid(clean)
    val keyboard = LocalSoftwareKeyboardController.current
    val hostInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    val permission = if (!editingHistory) LocationPermissionInspector.resolve(context) else null
    LaunchedEffect(unnamedPoint) {
        if (!editingHistory && unnamedPoint != null && current()) {
            device = unnamedPoint
            target = unnamedPoint
            selected = null
            session.idle(unnamedPoint)
        }
    }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(300)) }
    fun invalidate() {
        session.invalidate()
        job?.cancel()
        job = null
        busy = false
        moving = false
        problem = null
        hits = null
        onCancelRequest()
    }
    DisposableEffect(session) { onDispose { session.invalidate(); job?.cancel() } }
    fun finish(commit: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        keyboard?.hide()
        invalidate()
        scope.launch {
            progress.animateTo(0f, tween(300))
            if (commit != null && current()) commit() else onDismiss()
        }
    }
    fun choose(place: RecognitionPlace) {
        if (!current() || closing) return
        if (!DeltaPlace.valid(place.name)) {
            problem = "地点名称需为 1–40 个字符，请换一个地点。"
            return
        }
        finish { onSelectPlace(place.copy(name = DeltaPlace.clean(place.name))) }
    }
    fun update(next: TextFieldValue) {
        invalidate()
        input = next
        val q = DeltaPlace.clean(next.text)
        if (page != PickerPage.SEARCH || q.isEmpty() || next.composition != null) return
        val ticket = session.search(q)
        busy = true
        job = scope.launch {
            delay(300)
            if (!current()) return@launch
            val result = queryPlace { provider.search(q) }
            ensureActive()
            if (!current() || !session.acceptSearch(ticket, DeltaPlace.clean(input.text))) return@launch
            busy = false
            hits = result
            if (result == null) problem = "搜索暂不可用，请重试或手动填写。"
        }
    }
    fun go(next: PickerPage) {
        invalidate()
        page = next
        if (next == PickerPage.SEARCH || next == PickerPage.MANUAL) {
            val seed = if (next == PickerPage.MANUAL) input.text.ifBlank { value }
                else value.takeIf { session.target == null }.orEmpty()
            update(TextFieldValue(seed, TextRange(seed.length)))
        } else {
            keyboard?.hide()
            input = TextFieldValue()
        }
    }
    fun back() {
        when (page) {
            PickerPage.MANUAL, PickerPage.PRECISE -> go(PickerPage.DEFAULT)
            PickerPage.SEARCH -> go(PickerPage.PRECISE)
            PickerPage.DEFAULT -> finish()
        }
    }
    fun preview(place: RecognitionPlace) {
        if (!current()) return
        if (!session.preview(place)) {
            problem = "未取得有效坐标，无法定位此结果。"
            return
        }
        go(PickerPage.PRECISE)
        target = place.point
        selected = place
        if (!DeltaPlace.valid(place.name)) problem = "名称超过 40 个字符，请换一个地点。"
    }
    LaunchedEffect(recentered) {
        if (!editingHistory && recentered != null && current()) {
            device = recentered.point
            preview(recentered)
            onRecentered()
        }
    }

    Dialog(onDismissRequest = { back() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.setDimAmount(0f)
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            window?.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT)
            if (android.os.Build.VERSION.SDK_INT >= 30 && window != null) {
                window.attributes = window.attributes.apply { setFitInsetsTypes(0) }
                window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            }
            onDispose { }
        }
        val ime = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val kb = LocalSoftwareKeyboardController.current
        val focus = LocalFocusManager.current
        BackHandler { if (ime && editing) { kb?.hide(); focus.clearFocus() } else back() }
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            val w = maxWidth
            val density = LocalDensity.current
            val scale = (w.value / 360f).coerceIn(.85f,1.22f)
            val safe = hostInsets.union(WindowInsets.systemBars).union(WindowInsets.displayCutout)
            val top = with(density) { safe.getTop(this).toDp() }
            val available = (maxHeight - top).coerceAtLeast(0.dp)
            val portion = when { editing -> .824f; precise -> .806f; else -> .654f }
            val sheet by animateDpAsState((maxHeight*portion).coerceIn(minOf(available, 420.dp), available),
                tween(320), label = "location height")
            val bottom = with(density) { safe.getBottom(this).toDp() }
            val reserve = if (precise) 264.dp else 222.dp
            val targetHeight = if (precise) minOf(w*.955f,maxHeight*.43f) else minOf(w*.464f,maxHeight*.22f)
            val limit = maxHeight * portion - bottom - reserve * maxOf(1f,density.fontScale)
            val mapHeight by animateDpAsState(minOf(targetHeight,limit).coerceAtLeast(126.dp),
                tween(320), label = "map height")
            val corners = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
            Box(Modifier.fillMaxSize().background(Color(0xff032226).copy(alpha = .38f*(progress.value*1.2f).coerceAtMost(1f)))
                .clickable(remember { MutableInteractionSource() }, indication = null) { finish() })
            Column(Modifier.fillMaxWidth().height(sheet).graphicsLayer { translationY = (1-progress.value)*size.height }
                .clip(corners).background(sheetWash).border(1.dp, Color.White.copy(.8f), corners)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .windowInsetsPadding((if (editing) safe.union(WindowInsets.ime) else safe)
                    .only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = w*.04f).testTag("recognition-location-page")) {
                Box(Modifier.fillMaxWidth().heightIn(min = 56.dp*scale)
                    .clickable(enabled = !editing) { go(if (precise) PickerPage.DEFAULT else PickerPage.PRECISE) }
                    .pointerInput(page) {
                        var dy = 0f
                        detectVerticalDragGestures(onDragStart = { dy = 0f }, onDragEnd = {
                            if (dy > 35.dp.toPx()) back()
                            if (dy < -35.dp.toPx() && page == PickerPage.DEFAULT) go(PickerPage.PRECISE)
                        }) { change, delta -> change.consume(); dy += delta }
                    }, contentAlignment = Alignment.Center) {
                    if (!editing) Box(Modifier.align(Alignment.TopCenter).padding(top = 7.dp)
                        .size(w*.11f,5.dp).background(Color(0xff71aba8), CircleShape))
                    Text(stringResource(R.string.yj_loc31_title), fontSize = (19*scale).sp, fontWeight = FontWeight.Bold,
                        color = LocationInk, modifier = Modifier.padding(top = 12.dp, bottom = 3.dp))
                    IconButton({ finish() }, Modifier.align(Alignment.CenterEnd).testTag("location-close")) {
                        Image(painterResource(R.drawable.yj_loc31_close), "关闭", Modifier.size(21.dp))
                    }
                }
                PlaceField(editing, manual, input, ::update) { go(PickerPage.SEARCH) }
                Spacer(Modifier.height(10.dp))
                val historyState = rememberScrollState()
                val otherState = rememberScrollState()
                // Keep one live map even when search temporarily covers it.
                Box(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxSize().then(if (editing) Modifier.clearAndSetSemantics {} else Modifier)
                        .graphicsLayer { alpha = if (editing) 0f else 1f }
                        .verticalScroll(historyState), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LocationMap(map, mapHeight, precise, moving, target, device,
                            onMoving = { id ->
                                if (!editing && !closing && id > gesture && current()) {
                                    invalidate()
                                    gesture = id
                                    page = PickerPage.PRECISE
                                    session.moving()
                                    target = null
                                    selected = null
                                    moving = true
                                }
                            },
                            onIdle = { id, point ->
                                if (moving && id == gesture && !closing && current()) {
                                    moving = false
                                    target = point
                                    val ticket = session.idle(point)
                                    busy = true
                                    job = scope.launch {
                                        val result = queryPlace { provider.reverse(point) }
                                        ensureActive()
                                        if (!current() || ticket.target != target || !busy) return@launch
                                        busy = false
                                        if (session.acceptAddress(ticket, result)) selected = session.candidate
                                        else problem = "未能解析此处地址，请移动地图或搜索"
                                    }
                                }
                            },
                            onFailure = { failed = true; invalidate() },
                            needsConsent = factory != null && !mapConsent,
                            canRetry = factory != null && mapConsent,
                            retry = {
                                invalidate()
                                mapConsent = true
                                attempt++
                            },
                            manual = { go(PickerPage.MANUAL) },
                            recenter = if (editingHistory || resolving || map?.loaded != true) null else ({
                                invalidate()
                                onRequest(LocationIntent.RECENTER, map?.places)
                            }))
                        if (!editing) {
                            val warning = currentLocationError ?: problem
                            if (warning != null) Text(warning, color = Color(0xff973918), fontSize = 14.sp)
                            if (unnamedPoint != null) TextButton({ onRetryAddress(map?.places) },
                                enabled = !resolving, modifier = Modifier.testTag("location-reverse-retry")) {
                                Text("重查地名", color = LocationInk)
                            }
                            if (precise) {
                                val place = selected
                                Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp).heightIn(min = 64.dp)) {
                                    Text(when {
                                        moving -> "移动地图选点"
                                        busy || resolving -> "定位中…"
                                        else -> place?.name ?: "请选择地点"
                                    }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = LocationInk,
                                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (place != null) Text(place.secondaryAddress, color = LocationSub,
                                        fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                LocationAction("使用该地点", !busy && !moving && !resolving && selected != null &&
                                    session.confirmed() != null, Modifier.fillMaxWidth().testTag("location-confirm")) {
                                    session.confirmed()?.let(::choose)
                                }
                            } else {
                                if (!editingHistory) LocationAction(if (resolving) "定位中…" else "使用当前位置",
                                    !resolving, Modifier.fillMaxWidth().testTag("location-current"), icon = true) {
                                    invalidate()
                                    onRequest(LocationIntent.COMMIT_CURRENT, map?.places)
                                }
                                if (permission != null) Text(when {
                                    !permission.hasAnyGrant -> "仅在你主动定位时请求位置，用于确定钓点，可拒绝。"
                                    !permission.fineGranted -> "系统仅提供大致位置，请核对钓点。"
                                    else -> "定位用于确定钓点，准星仅移动地图。"
                                }, color = LocationSub, fontSize = 13.sp)
                                if (recent.isNotEmpty()) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text("最近钓点", color = LocationInk, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f))
                                        TextButton({
                                            if (current()) { store.clearRecents(ownerKey); recent = emptyList() }
                                        }) { Text("清空最近", color = LocationSub) }
                                    }
                                    recent.forEachIndexed { i, place ->
                                        Box(Modifier.clip(RoundedCornerShape(18.dp))) {
                                            LocationRow(place, true, i) { choose(place) }
                                        }
                                    }
                                }
                                if (value.isNotBlank()) TextButton({ finish(onClearLocation) },
                                    Modifier.align(Alignment.CenterHorizontally).testTag("location-clear")) {
                                    Text("清除本次地点", color = LocationInk)
                                }
                                if (fromGallery) Text("拍摄地可能和当前位置不同", fontSize = 14.sp,
                                    color = LocationSub, modifier = Modifier.align(Alignment.CenterHorizontally))
                            }
                            if (map != null) TextButton({ go(PickerPage.MANUAL) },
                                Modifier.align(Alignment.CenterHorizontally).testTag("location-write")) {
                                Text("手动填写", color = LocationInk)
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    if (editing) Column(Modifier.fillMaxSize().background(sheetWash)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { kb?.hide() }
                        .verticalScroll(otherState)) {
                        if (manual) {
                            val count = LocationInputValidator.codePointCount(clean)
                            Text(if (count > 40) "地点过长，请缩短至 40 个字符以内（$count/40）" else "$count/40",
                                color = if (count > 40) Color(0xff973918) else LocationSub, modifier = Modifier.padding(10.dp))
                            LocationAction("填入", valid, Modifier.fillMaxWidth().testTag("recognition-location-manual")) {
                                if (valid) choose(RecognitionPlace(clean))
                            }
                        } else {
                            Column(Modifier.clip(RoundedCornerShape(16.dp))) {
                                hits.orEmpty().forEachIndexed { i, place ->
                                    if (i > 0) HorizontalDivider(color = Color(0x12093f41))
                                    LocationRow(place, false, i) { preview(place) }
                                }
                            }
                            val hint = when {
                                problem != null -> problem
                                busy -> "搜索中…"
                                hits?.isEmpty() == true -> stringResource(R.string.yj_loc31_empty)
                                else -> null
                            }
                            if (hint != null) Text(hint, Modifier.padding(12.dp), color = LocationSub)
                            Row {
                                TextButton({ go(PickerPage.PRECISE) }) { Text("地图选点", color = LocationInk) }
                                TextButton({ go(PickerPage.MANUAL) }) {
                                    Text("手动填写", color = LocationInk)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
