package com.yujian.ai.ui.recorddate.journal

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.home.aquaglass.AquaGlassStaticArchiveBackdrop
import kotlinx.coroutines.*
import java.util.UUID

internal val LocalJournalHost = staticCompositionLocalOf<JournalHost?> { null }
internal val LocalCalendarEntry = staticCompositionLocalOf<Any?> { null }

internal data class Lift(val visual: Visual, val pose: Pose, val pixels: ImageBitmap)

internal class Trip(
    val calendar: Any, val scope: String, val day: String, val visual: Visual,
    val client: String?, val animated: Boolean, var lift: Lift?, var paper: ImageBitmap?, val cache: JournalCache,
) {
    val token = UUID.randomUUID()
    var destination: Any? = null
    var hero: Rect? by mutableStateOf(null)
    var drawn by mutableStateOf(false)
    var returning by mutableStateOf(false)
    var detail: ImageBitmap? = null
    var busy = false
    val start = SystemClock.uptimeMillis()
    fun matches(record: RemoteCatch?) = record != null && visual.id == record.id &&
        client == record.clientRecordId && visual.version == record.imageUrl.trim().ifBlank { null }
    fun clearPixels() {
        paper = null
        detail = null
        lift = null
    }
    fun log(event: String) = Log.d("JournalTrip", "${token.toString().take(8)} $event +${SystemClock.uptimeMillis()-start}")
}

internal class JournalHost(val owner: String) {
    var trip by mutableStateOf<Trip?>(null)
    fun bind(entry: Any, previous: Any?, id: String): Trip? {
        val t = trip ?: return null
        if (t.visual.id != id || t.calendar !== previous || t.returning) return null
        if (t.destination == null) t.destination = entry
        return t.takeIf { it.destination === entry }
    }
    fun finish(t: Trip) {
        t.clearPixels()
        if (trip === t) trip = null
    }
}

internal suspend fun GraphicsLayer.capture() = try {
    if (size.width > 0 && size.height > 0) toImageBitmap() else null
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w("JournalTrip", "capture ${e.javaClass.simpleName}")
    null
}

internal suspend fun awaitFrames(limit: Long, ready: () -> Boolean): Boolean =
    withTimeoutOrNull(limit) {
        do { withFrameNanos { } } while (!ready())
        true
    } ?: false

internal fun Modifier.shield(enabled: Boolean) = if (!enabled) this else pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            .changes.forEach { it.consume() }
    }
}

@Composable
internal fun JournalTransitionHost(owner: String, content: @Composable (JournalHost) -> Unit) {
    val host = remember(owner) { JournalHost(owner) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(host, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                host.trip?.clearPixels()
                host.trip?.cache?.evictAll()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            host.trip?.let(host::finish)
        }
    }
    CompositionLocalProvider(LocalJournalHost provides host) { content(host) }
}

@Composable
internal fun JournalDetail(
    trip: Trip?, entry: Any, record: RemoteCatch?, pop: () -> Unit,
    content: @Composable (back: () -> Unit, measured: (Rect) -> Unit, drawn: (String) -> Unit) -> Unit,
) {
    val host = LocalJournalHost.current
    if (trip == null || host == null) {
        content(pop, {}, {})
        return
    }
    val layer = rememberGraphicsLayer()
    val water = rememberGraphicsLayer()
    val clock = LocalJournalClock.current
    val scope = rememberCoroutineScope()
    val motion = remember { Timeline(Scene.Detail) }
    var ms by remember(trip) { mutableIntStateOf(0) }
    var recording by remember { mutableStateOf(false) }
    var root by remember { mutableStateOf(Offset.Zero) }
    val latest by rememberUpdatedState(record)
    fun valid() = trip === host.trip && entry === trip.destination && trip.matches(latest) && !trip.returning
    val opening = trip.paper != null && trip.lift != null && valid()
    LaunchedEffect(trip, record?.imageUrl, record?.clientRecordId) {
        if (opening) {
            val ready = awaitFrames(800) { trip.drawn && trip.hero != null || !valid() }
            if (ready && valid()) { trip.log("lift src=${trip.lift?.pose} dst=${trip.hero}"); clock.play(669, trip.animated) { ms = it } }
            else trip.log("timeout or changed")
        }
        if (!trip.returning) {
            ms = 669
            trip.clearPixels()
            trip.log("released")
        }
    }
    val back: () -> Unit = {
        if (!trip.busy) {
            trip.busy = true
            scope.launch {
                if (trip.animated && valid() && trip.drawn && trip.hero != null && ms >= 669) {
                    recording = true
                    withFrameNanos { }
                    withFrameNanos { }
                    if (valid()) trip.detail = layer.capture()
                }
                if (host.trip === trip && trip.destination === entry) {
                    trip.returning = true
                    trip.log("pop shot=${trip.detail != null}")
                    pop()
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { root = it.positionInRoot() }
        .shield(opening && ms < 669 || recording)
        .drawWithContent {
            val lift = trip.lift
            val paper = trip.paper
            if (!recording && (ms >= 669 || !opening || lift == null || paper == null)) {
                drawContent()
                return@drawWithContent
            }
            layer.record { this@drawWithContent.drawContent() }
            if (recording || lift == null || paper == null ||
                paper.width != size.width.toInt() || paper.height != size.height.toInt()) {
                drawLayer(layer)
                return@drawWithContent
            }
            drawImage(paper)
            val target = trip.hero
            if (target == null) drawFlight(lift.pixels, lift.pose, root)
            else {
                drawDetail(motion, ms, lift, root, target, layer, null, water)
            }
        }) {
        if (opening && ms < 669) WaterLayer(water)
        content(back, { box ->
            if (valid() && !box.isEmpty && box.isFinite && trip.hero != box) {
                if (trip.hero == null) trip.log("box")
                trip.hero = box
            }
        }, { id ->
            if (valid() && id == trip.visual.id && !trip.drawn) {
                trip.log("draw")
                trip.drawn = true
            }
        })
    }
}

// Keep the circular reveal filled while the actual hero and text dissolve.
// The water comes from the shared native archive background, never a photo.
@Composable
internal fun WaterLayer(water: GraphicsLayer) {
    Box(Modifier.fillMaxSize().drawWithContent {
        water.record { this@drawWithContent.drawContent() }
    }) { AquaGlassStaticArchiveBackdrop() }
}

internal fun DrawScope.drawDetail(
    clock: Timeline, ms: Int, lift: Lift, root: Offset, hero: Rect, layer: GraphicsLayer?, snapshot: ImageBitmap?,
    water: GraphicsLayer,
) {
    val center = lift.pose.box.center - root
    val amount = if (clock.reverse) 1f-clock.page(ms) else clock.page(ms)
    val radius = size.maxDimension * 1.45f * amount
    if (radius > 0f) clipPath(Path().apply { addOval(Rect(center,radius)) }) {
        if (water.size.width > 0 && water.size.height > 0) drawLayer(water)
        val bottom = (hero.bottom-root.y).coerceIn(0f,size.height)
        val top = minOf(bottom, maxOf(hero.top-root.y, 78f*density))
        fun band(y: Float, end: Float, opacity: Float, zoom: Float = 1f, dy: Float = 0f) {
            if (end <= y || opacity <= 0f) return
            clipRect(0f,y,size.width,end) {
                translate(0f,dy) {
                    scale(zoom,zoom,Offset(size.width/2,bottom/2)) {
                        if (snapshot != null) drawImage(snapshot,alpha=opacity)
                        else if (layer != null) {
                            val canvas = drawContext.canvas
                            canvas.saveLayer(Rect(0f,y,size.width,end), Paint().apply { alpha = opacity })
                            drawLayer(layer)
                            canvas.restore()
                        }
                    }
                }
            }
        }
        val photo = if (clock.reverse) 1f-clock.hero(ms) else clock.hero(ms)
        val info = if (clock.reverse) 1f else clock.info(ms)
        band(0f,top,if (clock.reverse) photo else clock.top(ms))
        band(top,bottom,photo,1f+.045f*(1f-photo))
        band(bottom,size.height,info,dy=23f*density*(1-info))
    }
    if (ms < clock.flight.duration) drawFlight(lift.pixels, clock.pose(lift.pose,Pose(hero,0f),false,ms,density),root)
}
