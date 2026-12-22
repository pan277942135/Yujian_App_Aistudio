package com.yujian.ai.ui.recognition.v3

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.yujian.ai.model.SelectedImage
import java.util.UUID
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
    internal val bloom by lazy { BloomBatch(owner?.hashCode() ?: origin.hashCode()) }
    var imageId: String? = null
    var claimed = false
    var owner: ScanOwner? = null
    internal var staged: ScanPlate? = null
    internal var retained: java.lang.ref.WeakReference<ScanPlate>? = null
    internal fun retain(plate: ScanPlate) {
        retained = java.lang.ref.WeakReference(plate)
    }
    @Synchronized fun projection(stage: ScanProjection, bounce: BounceLimit? = null) {
        events["fadeStartPx"] = stage.fadeStart.toLong()
        events["fadeEndPx"] = stage.fadeEnd.toLong()
        events["shutterDiameterPx"] = stage.viewport.diameter.toLong()
        events["shutterCenterYPx"] = stage.viewport.shutter.y.toLong()
        if (bounce != null) {
            events.keys.removeAll { it.startsWith("bounceLimit_") }
            events["bounceLimit_" + bounce.edge] = (bounce.peak * 100000).toLong()
        }
    }
    @Synchronized internal fun trace(pass:Int,coverage:Float,head:Float) {
        events["loop"+pass+"LastBasePermille"] = (coverage*1000).toLong()
        events["loop"+pass+"LastHeadPermille"] = (head*1000).toLong()
    }
    @Synchronized fun mark(key: String, now: Long) { events.putIfAbsent(key, now) }
    @Synchronized fun snapshot() = events.toMap()
    @Synchronized fun hasCallback() = "galleryCallback" in events
    @Synchronized fun drawn(now: Long) {
        if ("showStart" in events || ("galleryCallback" in events && "drawable" !in events) ||
            ("galleryCallback" !in events && !claimed)) return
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
    suspend fun prepare(image: SelectedImage, view: ScanViewport): PreparedStill {
        val clock = if (image.source == "gallery") current else null
        val time = clock ?: CrystalTimeline(SystemClock.uptimeMillis()).also { current = it }
        val key = image.scanOwner(UUID.randomUUID().toString(), UUID.randomUUID().toString())
        time.imageId = key.image
        time.owner = key
        val plate = withContext(Dispatchers.Default) { image.preparePlate(key,view) }
        check(time === current && key == time.owner)
        time.staged = plate
        time.projection(plate.stage)
        return PreparedStill(time,plate)
    }
    internal fun claim(key: ScanOwner?): CrystalTimeline {
        val entry = current
        if (key != null && entry?.owner == key && !entry.claimed) {
            entry.claimed = true
            return entry
        }
        val retry = key != null && entry?.owner?.let { it.image == key.image && it.sha == key.sha && it.version == key.version } == true
        val clock = CrystalTimeline(if (retry) requireNotNull(entry).origin else SystemClock.uptimeMillis())
        clock.owner = key
        clock.imageId = key?.image
        clock.claimed = true
        if (retry && key != null) {
            clock.staged = entry?.retained?.get()?.retry(key)
            current = clock
        }
        return clock
    }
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
    CrystalLayer(timeline,viewportWidth,viewportHeight,cx,cy,Modifier.fillMaxSize())
}

@Composable
internal fun PendingCrystal(timeline: CrystalTimeline, view: ScanViewport) {
    val size = with(LocalDensity.current) { view.diameter.toDp() }
    CrystalLayer(timeline,view.width,view.height,view.shutter.x,view.shutter.y,
        Modifier.offset { IntOffset((view.shutter.x-view.diameter/2).roundToInt(),
            (view.shutter.y-view.diameter/2).roundToInt()) }.size(size))
}

@Composable
private fun CrystalLayer(timeline: CrystalTimeline, viewportWidth: Float, viewportHeight: Float,
                         cx: Float, cy: Float, modifier: Modifier) {
    val time = crystalTime(timeline)
    Canvas(modifier) {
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

class PreparedStill internal constructor(val time: CrystalTimeline, internal val plate: ScanPlate)

internal fun SelectedImage.scanOwner(session: String, attempt: String) =
    ScanOwner(session,attempt,imageId,photoSha256,photoIdentity?.photoContentVersion ?: 0)

internal fun SelectedImage.preparePlate(key: ScanOwner, view: ScanViewport): ScanPlate =
    ScanPlate.prepare(ScanProjection.create(key,view,bitmap.width,bitmap.height),bitmap)

@Composable
fun scanViewport(width: Float, height: Float): ScanViewport {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val safe = WindowInsets.safeDrawing
    val known = SharedShutterAnchor.active
    val base = ScanViewport(width,height)
    return base.copy(
        shutter = if (known) Offset(width*SharedShutterAnchor.centerNormX, height*SharedShutterAnchor.centerNormY) else base.shutter,
        diameter = if (known) SharedShutterAnchor.opticalDiameterPx else base.diameter,
        safeTop = safe.getTop(density).toFloat(),
        safeLeft = safe.getLeft(density,direction).toFloat(),
        safeRight = safe.getRight(density,direction).toFloat(),
        promptHalfHeight = maxOf(20*base.unit, (10*density.fontScale+5)*density.density),
    )
}

@Composable
fun UprightStill(bitmap: Bitmap, still: PreparedStill, preview: Bitmap?, measured: Rect?,
                 initialPhoto: Rect?, progress: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val stage = still.plate.stage
        val start = initialPhoto ?: stage.photo
        val to = lerp(start,stage.photo,progress)
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            still.plate.draw(nc,bitmap,to)
            if (progress < 1f && preview != null && measured != null && !preview.isRecycled) {
                // The frozen preview and the saved file transform together over the common field of view.
                val scale = to.width/start.width
                val mapped = Rect(to.topLeft + (measured.topLeft-start.topLeft)*scale,
                    to.topLeft + (measured.bottomRight-start.topLeft)*scale)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = ((1-progress)*255).toInt() }
                nc.drawBitmap(preview,null,RectF(mapped.left,mapped.top,mapped.right,mapped.bottom),paint)
            }
        }
        if (progress >= 1f) still.time.mark("firstPhotoDraw",SystemClock.uptimeMillis())
    }
}
