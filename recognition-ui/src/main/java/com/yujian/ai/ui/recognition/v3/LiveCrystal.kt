package com.yujian.ai.ui.recognition.v3

import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Uptime is shared across route changes. No URI, photo or inference result in this diagnostic. */
class CrystalTimeline(val origin: Long) {
    private val events = linkedMapOf<String, Long>()
    private var lastDraw: Long? = null
    var imageId: String? = null
    var claimed = false
    @Synchronized fun mark(key: String, now: Long) { events.putIfAbsent(key, now) }
    @Synchronized fun snapshot() = events.toMap()
    @Synchronized fun hasCallback() = "galleryCallback" in events
    @Synchronized fun drawn(now: Long) {
        if ("galleryCallback" !in events || "drawable" !in events || "showStart" in events) return
        mark("firstWaterDraw", now)
        val gap = now - (lastDraw ?: now)
        events["maxWaitFrameGap"] = maxOf(events["maxWaitFrameGap"] ?: 0L, gap)
        lastDraw = now
    }
    fun age(now: Long) = (now - origin).coerceAtLeast(0L)
    fun phase(now: Long) = (age(now) % 2400) / 1200f
    fun diameter(base: Float) = base
}

object GalleryLight {
    @Volatile var current: CrystalTimeline? = null
        private set
    fun launch() { current = CrystalTimeline(SystemClock.uptimeMillis()) }
    fun returned(resumed: Boolean) {
        if (current == null) launch()
        val now = SystemClock.uptimeMillis()
        current?.mark("galleryCallback", now)
        if (resumed) current?.mark("drawable", now)
    }
    fun bind(id: String) { current?.imageId = id }
    fun abandon() { current = null }
}

@Composable
fun PreloadCrystal() {
    val app = LocalContext.current.applicationContext
    LaunchedEffect(app) { withContext(Dispatchers.IO) { SharedShutterAsset.load(app); WaterRelief.warm() } }
}

/** Read by DrawScope only. This clock has no dependency on photo, model or scene preparation. */
@Composable
internal fun crystalTime(timeline: CrystalTimeline): State<Long> {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(timeline, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && timeline.hasCallback())
                timeline.mark("drawable", SystemClock.uptimeMillis())
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return produceState(SystemClock.uptimeMillis(), timeline, lifecycle) {
        while (true) withFrameNanos {
            val now = SystemClock.uptimeMillis()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                timeline.hasCallback()) timeline.mark("drawable", now)
            value = now
        }
    }
}

@Composable
fun GalleryCrystal(viewportWidth: Float, viewportHeight: Float, cx: Float, cy: Float) {
    val timeline = GalleryLight.current ?: return
    val time = crystalTime(timeline)
    Canvas(Modifier.fillMaxSize()) {
        val now = time.value
        val diameter = timeline.diameter(size.minDimension)
        val bg = SharedAquaGlassPlate.current()?.asAndroidBitmap()
        val scale = bg?.let { maxOf(viewportWidth / it.width, viewportHeight / it.height) } ?: 1f
        drawCrystalShutter(center, diameter / 2, timeline.phase(now), 0f, center,
            shutterImage = SharedShutterAsset.current(),
            water = WaterRelief.Spec(center, diameter / 118f, timeline.age(now).toFloat(), .69f, false),
            scene = bg, sceneScaleX = scale, sceneScaleY = scale,
            sceneOffsetX = center.x - cx + (viewportWidth - (bg?.width ?: 0) * scale) / 2f,
            sceneOffsetY = center.y - cy + (viewportHeight - (bg?.height ?: 0) * scale) / 2f)
        timeline.drawn(SystemClock.uptimeMillis())
    }
}

@Composable
fun UprightStill(bitmap: android.graphics.Bitmap, camera: Boolean, id: String) {
    Canvas(Modifier.fillMaxSize()) {
        val stage = ScanProjection.create(size.width,size.height,bitmap.width.toFloat()/bitmap.height,camera)
        drawIntoCanvas { it.nativeCanvas.frozenPhoto(bitmap, stage.photo, stage.fadeStart, stage.fadeEnd) }
        if (!camera) GalleryLight.current?.takeIf { it.imageId == id }?.mark("firstPhotoDraw",SystemClock.uptimeMillis())
    }
}
