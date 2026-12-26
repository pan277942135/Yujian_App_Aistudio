package com.yujian.ai.ui.recorddate.journal

import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.R
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.recorddate.*
import kotlinx.coroutines.*
import kotlin.math.*

// Calendar and journal stay in the same composition. Reuse the measured
// print's render node here and reserve pixel copies for navigation boundaries.
private data class PrintFlight(val anchor: Anchor, val pose: Pose, val destination: Pose, val peak: Boolean)

@Composable
internal fun JournalPage(
    state: JournalState, day: JournalDay, dataset: R3CalendarDataset, catches: List<RemoteCatch>,
    anchors: Anchors, resolve: (String?) -> String?, token: String, onCatch: (String) -> Unit,
    selectDate: (R3CatchRecord) -> Unit,
) {
    val context = LocalContext.current
    val reader = LocalCutoutReader.current
    val host = LocalJournalHost.current
    val entry = LocalCalendarEntry.current
    val retained = host?.trip?.takeIf { it.calendar === entry && it.scope == state.identity }
    val cache = remember(state,token) { retained?.cache ?: JournalCache() }
    val media = remember(state,token,reader) {
        JournalMedia(context.applicationContext,dataset.ownerKey,state.identity,token,resolve,reader,cache)
    }
    DisposableEffect(cache) { onDispose {
        if (host?.trip?.cache !== cache) cache.evictAll()
    } }
    val originals = remember(dataset,catches) {
        val ids = dataset.recordsByDayKey.values.flatten().mapTo(hashSetOf()) { it.id }
        catches.filter { it.id in ids }.distinctBy { it.id }.associateBy { it.id }
    }
    val trip = host?.trip?.takeIf { it.calendar === entry && it.returning }
    val returned = trip?.takeIf { it.scope == state.identity && it.day == day.key &&
        it.matches(originals[it.visual.id]) && day.rows.any { r -> r.id == it.visual.id } }
    val page = rememberGraphicsLayer()
    val water = rememberGraphicsLayer()
    val clock = LocalJournalClock.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun motionEnabled() = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f &&
            Settings.Global.getFloat(context.contentResolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) > 0f
    }.getOrDefault(false)
    var animate by remember { mutableStateOf(motionEnabled()) }
    var root by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var transfer by remember { mutableStateOf<PrintFlight?>(null) }
    var selected by remember { mutableStateOf<Lift?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var navigation by remember { mutableStateOf<Job?>(null) }
    var blockUntil by remember { mutableLongStateOf(0L) }
    val scene = if (returned != null) Scene.Back else state.scene
    val envelope = state.peak && day.key == state.original && day.fan?.id == state.originId && day.peak == day.key
    val cover = day.origin(envelope)
    val origin = cover?.visual(if (envelope) Part.Fan else Part.Front)
    val time = remember(scene, day, origin) { Timeline(scene, if (scene == Scene.Open) day.index(state.originId) else 0) }
    val old = state.previous
    val dir = if (old != null && old.key > day.key) -1 else 1
    var outgoingScroll by remember { mutableStateOf<LazyListState?>(null) }
    val scroll = remember(state,day.key) {
        val first = day.rowAt(day.index(state.firstId))
        LazyListState(first, state.offset.coerceAtLeast(0))
    }
    fun savePosition() {
        state.firstId = day.rows.getOrNull(day.itemAt(scroll.firstVisibleItemIndex))?.id.orEmpty()
        state.offset = scroll.firstVisibleItemScrollOffset
    }
    LaunchedEffect(scroll,day) {
        snapshotFlow { scroll.firstVisibleItemIndex to scroll.firstVisibleItemScrollOffset }.collect { savePosition() }
    }
    fun reset() {
        transfer = null
        selected = null
        capturing = false
        anchors.clear()
        outgoingScroll = null
        state.settle()
        if (trip != null) host.finish(trip)
    }
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) animate = motionEnabled()
            if (event == Lifecycle.Event.ON_STOP && !state.inDetail) {
                navigation?.cancel()
                reset()
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun close() {
        if (scene == Scene.Close || scene == Scene.Back) return
        if (state.inDetail) {
            navigation?.cancel()
            reset()
            return
        }
        animate = motionEnabled()
        transfer = null
        anchors.clear()
        state.previous = null
        state.elapsed = 0
        state.scene = Scene.Close
    }
    BackHandler { close() }

    fun move(key: String?) {
        if (key == null || key == day.key || key !in dataset.recordsByDayKey ||
            state.inDetail || state.scene != Scene.Idle || trip != null) return
        val next = JournalDay(dataset,key)
        animate = motionEnabled()
        outgoingScroll = scroll
        state.select(next,false,day)
        selectDate(next.first)
    }
    val currentDay by rememberUpdatedState(day)
    val currentOriginals by rememberUpdatedState(originals)
    val open: OpenRecord = open@{ row, part ->
        if (state.inDetail || state.scene != Scene.Idle || trip != null || scroll.isScrollInProgress ||
            SystemClock.uptimeMillis() < blockUntil || row !in day.rows) return@open
        val raw = originals[row.id] ?: return@open
        val visual = row.visual(part)
        savePosition()
        state.focus = row.id
        state.part = part
        state.inDetail = true
        val enabled = motionEnabled()
        navigation = scope.launch {
            val anchor = anchors.items[visual]
            val source = anchor?.pose()
            if (host != null && entry != null) {
                if (source != null && enabled) {
                    val pixels = anchor.layer.capture()
                    if (pixels != null) {
                        selected = Lift(visual,source,pixels)
                        anchors.hidden = visual
                        capturing = true
                        withFrameNanos { }
                        withFrameNanos { }
                    }
                }
                val paper = if (capturing) page.capture() else null
                ensureActive()
                if (currentDay.key != day.key || raw != currentOriginals[row.id] || state.scene != Scene.Idle) {
                    reset()
                    return@launch
                }
                host.trip = Trip(entry,state.identity,day.key,visual,raw.clientRecordId,enabled,selected,paper,cache)
                host.trip?.log("start part=$part animated=${paper != null}")
            }
            onCatch(row.id)
        }
    }

    LaunchedEffect(scene,day,trip,animate) {
        if (trip != null && returned == null) {
            reset()
            return@LaunchedEffect
        }
        if (scene == Scene.Idle) {
            if (host?.trip == null) state.inDetail = false
            return@LaunchedEffect
        }
        val start = SystemClock.uptimeMillis()
        if (scene == Scene.Back && returned != null) {
            val v = returned.visual
            val hero = returned.hero
            returned.log("return shot=${returned.detail != null} measured=${hero != null}")
            if (returned.detail != null && hero != null && animate) {
                awaitFrames(800) { anchors.items[v]?.pose() != null }
                val target = anchors.items[v]
                val end = target?.pose()
                val pixels = target?.layer?.capture()
                if (end != null && pixels != null) {
                    selected = Lift(v,end,pixels)
                    anchors.hidden = v
                    returned.log("restore y=${end.box.top} offset=${state.offset}")
                    clock.play(718,true) { ms ->
                        state.elapsed = ms
                        if (ms >= 470) {
                            anchors.hidden = null
                            anchors.pressed = v
                            anchors.scale = pulse(time.press(ms),true)
                        }
                    }
                } else returned.log("return skipped: source not ready")
            }
            reset()
            return@LaunchedEffect
        }

        if (origin != null && animate && scene != Scene.Switch) {
            val index = day.rowAt(day.index(cover.id))
            if (scene == Scene.Open && index > 1) scroll.scrollToItem(index)
            fun target() = listOf(Part.Photo,Part.Sticker).firstNotNullOfOrNull { part ->
                anchors.items[cover.visual(part)]?.pose()
            }
            awaitFrames(800) { anchors.items[origin]?.pose() != null && target() != null }
            val anchor = anchors.items[origin]
            val a = anchor?.pose()
            val b = target()
            if (a != null && b != null) {
                transfer = PrintFlight(anchor,a,b,envelope)
                anchors.hidden = origin
            }
        }
        if (scene == Scene.Switch && animate) {
            awaitFrames(180) { day.rows.take(2).any { row ->
                !row.hasValidImage || listOf(Part.Photo, Part.Sticker).any { anchors.items[row.visual(it)]?.ready == true }
            } }
        }
        Log.d("JournalPage","$scene lead=${time.lead} flight=${transfer != null} src=${transfer?.pose} dst=${transfer?.destination} wait=${SystemClock.uptimeMillis()-start}")
        clock.play(time.duration(day.rows.size), animate) { ms ->
            state.elapsed = ms
            if (scene == Scene.Close && ms >= 460) {
                anchors.hidden = null
                anchors.pressed = transfer?.anchor?.visual
                anchors.scale = pulse(time.press(ms),false)
            }
        }
        reset()
    }

    Box(Modifier.fillMaxSize().onGloballyPositioned {
        root = it.positionInRoot()
        if (viewport != IntSize.Zero && viewport != it.size && scene != Scene.Idle) reset()
        viewport = it.size
    }.shield(scene == Scene.Close || scene == Scene.Back || capturing).pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
        .drawWithContent {
            val print = transfer
            val ms = state.elapsed
            if (capturing) {
                page.record { this@drawWithContent.drawContent() }
                drawLayer(page)
                selected?.let { drawFlight(it.pixels,it.pose,root) }
            } else if (scene == Scene.Back) {
                drawContent()
                val shot = returned?.detail
                val lift = selected
                val hero = returned?.hero
                if (shot != null && shot.width == size.width.toInt() && shot.height == size.height.toInt()) {
                    if (lift == null || hero == null) drawImage(shot)
                    else drawDetail(time,ms,lift,root,hero,null,shot,water)
                }
            } else if (scene == Scene.Open || scene == Scene.Close) {
                val u = if (time.reverse) 1f-time.page(ms) else time.page(ms)
                val full = Rect(Offset.Zero,size)
                val source = print?.pose?.box?.translate(-root) ?: full
                val box = lerp(source,full,u)
                if (u > 0f) rotate(-2f*(1f-u),box.center) {
                    val r = 7.dp.toPx()*(1f-u)
                    clipPath(Path().apply { addRoundRect(RoundRect(box,CornerRadius(r))) }) {
                        this@drawWithContent.drawContent()
                    }
                } else if (!time.reverse) {
                    // Keep the list measured and drawable behind the initial clip.
                    clipRect(0f,0f,0f,0f) { this@drawWithContent.drawContent() }
                }
                if (print != null && ms < time.flight.duration) {
                    val pose = time.pose(print.pose,print.destination,print.peak,ms,density)
                    if (print.anchor.coords?.isAttached == true &&
                        anchors.items[print.anchor.visual] === print.anchor) {
                        drawPrint(print.anchor.layer,pose,root)
                    }
                }
            } else drawContent()
        }.testTag("journal")) {
        if (scene == Scene.Back) WaterLayer(water)
        Column(Modifier.fillMaxSize().paper().windowInsetsPadding(WindowInsets.safeDrawing)) {
            JournalHeader(day,time,state,::close)
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Rail(day,time,state,old,dir,Modifier.fillMaxWidth(.142f),::move)
                Box(Modifier.weight(1f).fillMaxHeight().padding(end=5.dp)
                    .journalSwipe(false) { delta ->
                        blockUntil = SystemClock.uptimeMillis()+280
                        if (delta != 0) move(if (delta < 0) day.following else day.previous)
                    }) {
                    // Keep the outgoing composition (including decoded photos and scroll)
                    // under its own key until the fold has finished.
                    for (sheet in listOfNotNull(old, day)) key(sheet.key) {
                        val leaving = sheet === old
                        val sheetScroll = if (leaving) outgoingScroll ?: scroll else scroll
                        val motion = if (leaving) remember { Timeline(Scene.Idle) } else time
                        val transform = if (leaving) Modifier.clearAndSetSemantics { }.graphicsLayer {
                            val u = time.outgoing(state.elapsed)
                            transformOrigin = TransformOrigin(0f,.5f)
                            cameraDistance = 1200f*density
                            rotationY = -dir*turn(u,19f,62f)
                            translationX = -dir*size.width*turn(u,.16f,.4f)
                            alpha = 1f-turn(u,.28f,1f)
                        } else Modifier.graphicsLayer {
                            if (scene == Scene.Switch) {
                                val u = time.incoming(state.elapsed)
                                transformOrigin = TransformOrigin(0f,.5f)
                                cameraDistance = 1200f*density
                                alpha = u
                                translationX = dir*size.width*.12f*(1-u)
                                rotationY = dir*13f*(1-u)
                            }
                        }
                        JournalEntries(sheet,originals,media,sheetScroll,motion,state,dir,!animate,
                            Modifier.fillMaxSize().then(transform), if (leaving) { _, _ -> } else open)
                    }
                }
            }
        }
        if (day.rows.size <= 4 && scroll.layoutInfo.visibleItemsInfo.isNotEmpty() && !scroll.canScrollForward && !scroll.canScrollBackward &&
            scroll.layoutInfo.viewportEndOffset - (scroll.layoutInfo.visibleItemsInfo.lastOrNull()?.let { it.offset+it.size } ?: Int.MAX_VALUE) >
            with(LocalDensity.current) { 66.dp.roundToPx() }) {
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(18.dp,12.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                Text("${day.first.year} 年 ${day.first.month} 月",color=Subtle,fontSize=13.sp)
                Image(painterResource(R.drawable.cj4_boat),null,Modifier.width(110.dp))
            }
        }
    }
}

private fun turn(u: Float, mid: Float, end: Float) =
    if (u < .54f) mid*u/.54f else mix(mid,end,(u-.54f)/.46f)

private fun Modifier.paper() = drawWithCache {
    val glow = Brush.radialGradient(listOf(Color(0x65bce9e0),Color.Transparent),
        Offset(size.width,0f),size.width*.56f)
    val water = Brush.radialGradient(listOf(Color(0x72b5e5d7),Color.Transparent),
        Offset(0f,size.height),size.width*.58f)
    val dots = Path()
    val step = 8.dp.toPx()
    var x = step/2
    while (x < size.width) {
        var y = step/2
        while (y < size.height) {
            dots.addOval(Rect(Offset(x,y),.45.dp.toPx()))
            y += step
        }
        x += step
    }
    val fiber = Path()
    val random = kotlin.random.Random(114)
    repeat(1700) {
        fiber.moveTo(random.nextFloat()*size.width,random.nextFloat()*size.height)
        fiber.relativeLineTo(random.nextFloat()*4*density,random.nextFloat()*density)
    }
    onDrawBehind {
        drawRect(Color(0xfffdfbf7))
        drawRect(glow)
        drawRect(water)
        drawPath(dots,Color(0x14064938))
        drawPath(fiber,Color(0x0c68583d),style=Stroke(.4f*density))
    }
}

@Composable
private fun JournalHeader(day: JournalDay, time: Timeline, state: JournalState, close: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal=8.dp).height(48.dp).graphicsLayer {
        if (time.scene == Scene.Open) {
            alpha = time.title(state.elapsed)
            translationY = (alpha-1f)*16*density
        }
    }) {
        IconButton(close,Modifier.align(Alignment.CenterStart).testTag("journal_back")) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack,"返回",tint=Ink)
        }
        Image(painterResource(R.drawable.cj4_title),"鱼获手账",
            Modifier.width((101*LocalDensity.current.fontScale.coerceIn(1f,1.32f)).dp).align(Alignment.Center)
                .semantics { heading() })
        IconButton(close,Modifier.align(Alignment.CenterEnd).testTag("journal_close")) {
            Icon(Icons.Outlined.CalendarToday,"返回日历",tint=Ink)
        }
    }
    Row(Modifier.fillMaxWidth().heightIn(min=66.dp).padding(horizontal=17.dp).graphicsLayer {
        if (time.scene == Scene.Switch) {
            val u = time.date(state.elapsed)
            alpha = .22f+.78f*u
            translationY = 7*density*(1-u)
        }
    },verticalAlignment=Alignment.CenterVertically) {
        val narrow = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale < 350
        val f = if (narrow) 23 else 31
        Text("${day.first.month}月${day.first.day}日",color=Ink,fontSize=f.sp,
            fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold)
        Text(" 周${"一二三四五六日"[day.weekday]}",color=Ink,fontSize=15.sp,fontWeight=FontWeight.Bold)
        val n = day.rows.size
        Text("$n 条鱼获" + if (n > 1 && day.species > 0) " · ${day.species} 种鱼" else "",
            Modifier.weight(1f).testTag("journal_summary_$n"),fontSize=if(narrow) 12.sp else 14.sp,color=Ink,
            textAlign=androidx.compose.ui.text.style.TextAlign.End,fontWeight=FontWeight.Medium)
    }
}

@Composable
private fun Rail(day: JournalDay, clock: Timeline, state: JournalState, old: JournalDay?, dir: Int,
                 modifier: Modifier, move: (String?) -> Unit) {
    val changing = old != null && old.week != day.week
    Column(modifier.fillMaxHeight().graphicsLayer {
        if (clock.scene == Scene.Open) {
            alpha = clock.rail(state.elapsed)
            translationX = (alpha-1f)*24*density
        }
    }.journalSwipe(true) { if (it != 0) move(if (it < 0) day.nextWeek else day.previousWeek) },
        horizontalAlignment=Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.cj4_hook),null,Modifier.size(24.dp,27.dp))
        IconButton({ move(day.previousWeek) },Modifier.height(48.dp).testTag("journal_prev_week"),
            enabled=day.previousWeek != null) { if (day.previousWeek != null) Icon(Icons.Filled.KeyboardArrowUp,"上一有记录周",Modifier.size(18.dp),tint=Subtle) }
        Column(Modifier.weight(1f,fill=false).heightIn(max=400.dp).fillMaxWidth().drawBehind {
            drawLine(Color(0x38558b73), Offset(center.x,0f),Offset(center.x,size.height),density*.6f,
                pathEffect=PathEffect.dashPathEffect(floatArrayOf(3*density,4*density)))
        }.graphicsLayer {
            if (changing) {
                val u = clock.week(state.elapsed)
                alpha = .1f+.9f*u
                translationY = dir*27f*density*(1-u)
            }
        }) {
            day.week.forEachIndexed { i,key ->
                val active = key == day.key
                val available = key in day.rail
                Box(Modifier.fillMaxWidth().weight(1f).testTag("journal_day_$key")
                    .semantics { selected = active; contentDescription = key + if (available) "，有鱼获" else "，无记录" }
                    .clickable(enabled=available,role=Role.Button) { move(key) },contentAlignment=Alignment.Center) {
                    if (active) Box(Modifier.fillMaxHeight().width(29.dp).graphicsLayer {
                        if (!changing && old != null) {
                            val u = clock.dot(state.elapsed)
                            translationY = (old.weekday-i)*size.height*(1-u)
                            scaleX = if (u < .74f) mix(.83f,1.09f,u/.74f) else mix(1.09f,1f,(u-.74f)/.26f)
                            scaleY = scaleX
                        }
                    },contentAlignment=Alignment.Center) {
                        Box(Modifier.size(29.dp).background(Color(0xff064938),CircleShape))
                    }
                    Text(key.takeLast(2).toInt().toString(),color=when {
                        active -> Color.White
                        available -> Ink
                        else -> Color(0xff80948d)
                    },fontSize=14.sp,fontWeight=if (available) FontWeight.Bold else FontWeight.Normal)
                    if (available && (!active || key in day.peaks)) {
                        Box(Modifier.offset(x=19.dp).size(5.dp).background(
                            if(key in day.peaks) Color(0xffd3971b) else Color(0xff67ae95),CircleShape))
                    }
                }
            }
        }
        IconButton({ move(day.nextWeek) },Modifier.height(48.dp).testTag("journal_next_week"),
            enabled=day.nextWeek != null) { if (day.nextWeek != null) Icon(Icons.Filled.KeyboardArrowDown,"下一有记录周",Modifier.size(18.dp),tint=Subtle) }
    }
}

@Composable
private fun Modifier.journalSwipe(vertical: Boolean, finish: (Int) -> Unit): Modifier {
    val latest by rememberUpdatedState(finish)
    return pointerInput(vertical) {
        awaitEachGesture {
            val down = awaitFirstDown(false,PointerEventPass.Initial)
            var claimed = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed || event.changes.size > 1) break
                val d = change.position - down.position
                val main = if (vertical) d.y else d.x
                val side = if (vertical) d.x else d.y
                if (!claimed && max(abs(main),abs(side)) >= 10.dp.toPx()) {
                    if (abs(main) <= abs(side)) break
                    claimed = true
                }
                if (claimed) change.consume()
                if (!change.pressed) {
                    if (claimed) latest(if (abs(main) > 34.dp.toPx()) main.sign.toInt() else 0)
                    break
                }
            }
        }
    }
}
