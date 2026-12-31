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
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.recognition.ui.BuildConfig
import java.util.UUID
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Uptime is shared across route changes. No URI, photo or inference result in this diagnostic. */
class CrystalTimeline(val origin: Long) {
    internal var display:CaptureBackdrop?=null
    internal fun exposure()=display ?: CaptureBackdrop().also { display=it }
    private val events = linkedMapOf<String, Long>()
    private var lastDraw: Long? = null
    private var submittedWater = 0
    private var submittedPhoto = false
    private var lastPlan: PhotoPlane? = null
    // The arc geometry belongs to a plate, but the two laps advance with the attempt.
    internal val perimeter = PerimeterCadence()

    internal fun submitted(view: android.view.View, photo: Boolean) {
        if (!BuildConfig.DEBUG) return
        if (photo) {
            if (submittedPhoto) return
            submittedPhoto = true
        } else {
            if (submittedWater >= 2 || !waterStarted()) return
            if (++submittedWater == 2) {
                mark("secondWaterDraw", SystemClock.uptimeMillis())
                return
            }
        }
        if (android.os.Build.VERSION.SDK_INT >= 29 && view.isHardwareAccelerated &&
            view.viewTreeObserver.isAlive) {
            val key = if (photo) "firstPhotoCommit" else "firstWaterCommit"
            view.viewTreeObserver.registerFrameCommitCallback {
                val at = SystemClock.uptimeMillis()
                mark(key, at)
                android.util.Log.d("YJImport", "stage=$key origin=$origin at=$at")
            }
        }
    }

    @Synchronized private fun waterStarted() = "firstWaterDraw" in events
    internal val bloom by lazy { BloomBatch(owner?.hashCode() ?: origin.hashCode(), com.yujian.ai.recognition.ui.BuildConfig.R161_REVEAL) }
    var imageId: String? = null
    var claimed = false
    var owner: ScanOwner? = null
    // Only the first transfer from capture can adopt the prepared identity.
    // Retrying keeps the photo and phase, never the cancelled inference key.
    fun preparedOwnerFor(image: String, sha: String, version: Long): ScanOwner? =
        owner?.takeIf { !claimed && it.image == image && it.sha == sha && it.version == version }

    internal var staged: ScanPlate? = null
    internal var retained: java.lang.ref.WeakReference<ScanPlate>? = null
    internal fun retain(plate: ScanPlate) {
        retained = java.lang.ref.WeakReference(plate)
    }
    @Synchronized fun projection(stage: ScanProjection, bounce: BounceLimit? = null) {
        if (BuildConfig.DEBUG && lastPlan != stage.plane) {
            val sameView = lastPlan?.viewport == stage.viewport
            android.util.Log.d("FlowR27", "projection=${stage.fit?.mode ?: if (stage.fillsWindow) "FILL" else "FRAME"} " +
                "sameView=$sameView area=${stage.viewport.protection} photo=${stage.photo} " +
                "scale=${stage.sourceToWindow.scale} clipRadius=${stage.plane.clipRadius} track=${stage.radius} fit=${stage.fit} gap=${stage.viewport.protection.width-stage.photo.width},${stage.viewport.protection.height-stage.photo.height}")
            V131.note(stage.owner.attempt,"exposure" to stage.exposure,"sourceWindow" to stage.sourceWindow,
                "coverage" to (stage.coverage ?: "UNKNOWN"),"protectedRetained" to
                    (stage.protection?.let { stage.retains(it.union) } ?: "UNKNOWN"),
                "fullRetained" to stage.retains(Rect(0f,0f,1f,1f)))
            lastPlan=stage.plane
        }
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
        if (gap > (events["maxWaitFrameGap"] ?: -1L)) {
            events["maxWaitFrameGap"] = gap
            events["gapEndsAt"] = now
        }
        lastDraw = now
    }
    internal fun reportTiming(point: String) {
        if (!BuildConfig.DEBUG) return
        val times = snapshot()
        android.util.Log.d("YJImport", "stage=$point origin=$origin " +
            listOf("galleryCallback","importStart","uprightReady","previewDraw", "drawable", "firstWaterDraw", "secondWaterDraw",
                "firstPhotoDraw", "plateReady", "maxWaitFrameGap", "gapEndsAt",
                "firstWaterCommit", "firstPhotoCommit")
                .joinToString(" ") { "$it=${times[it] ?: -1L}" })
    }

    fun age(now: Long) = (now - origin).coerceAtLeast(0L)
    fun phase(now: Long) = (age(now) % 2400) / 1200f
    fun diameter(base: Float) = base
}

object GalleryLight {
    @Volatile internal var assets:android.content.res.AssetManager?=null
    internal var camera:CaptureBackdrop?=null
    @Volatile var current: CrystalTimeline? = null
        private set
    fun launch() { current = CrystalTimeline(SystemClock.uptimeMillis()) }
    fun returned(resumed: Boolean) {
        if (current == null) launch()
        val now = SystemClock.uptimeMillis()
        current?.mark("galleryCallback", now)
        if (resumed) current?.mark("drawable", now)
    }
    /**
     * The importer publishes only an upright, colour-normalised bitmap. Prepare
     * its border concurrently with the identity digest and JPEG. The pending
     * view never owns the scan clock and cannot admit a recognition attempt.
     */
    suspend fun importGallery(
        viewport: () -> ScanViewport,
        display: (GalleryPreview) -> Unit,
        normalize: suspend ((Bitmap) -> Unit) -> SelectedImage,
    ): Pair<SelectedImage, PreparedStill> = coroutineScope {
        val clock = requireNotNull(current)
        val initial = viewport()
        val pending = UprightWork(this, initial).also { it.display=clock.exposure() }
        clock.mark("importStart",SystemClock.uptimeMillis())
        val image = normalize { pixels ->
            clock.mark("uprightReady",SystemClock.uptimeMillis())
            pending.start(pixels) { border ->
                if (current === clock && initial == viewport()) display(GalleryPreview(clock, border))
            }
        }
        check(clock === current)
        image to prepare(image, viewport(), pending.ready(image.bitmap))
    }

    // Each reader owns a strong reference. No recycle while the render thread or a
    // cancelled native worker may still read the canonical bitmap.
    class UprightWork(private val scope: kotlinx.coroutines.CoroutineScope, private val view: ScanViewport) {
        internal var display:CaptureBackdrop?=camera
        private var job: Deferred<GalleryBorder?>? = null
        fun start(bitmap: Bitmap) = start(bitmap) {}
        internal fun start(bitmap: Bitmap, show: (GalleryBorder) -> Unit) {
            if (!V131.presentation || view.width <= 0 || view.height <= 0) return
            check(job == null)
            val choice=display ?: CaptureBackdrop().also { display=it }
            job = scope.async(Dispatchers.Default) {
                val border = try {
                    measuredBorder(bitmap, pendingPhotoPlane(view,bitmap.width,bitmap.height), false,choice)
                } catch (_: OutOfMemoryError) { null } catch (_: IllegalArgumentException) { null }
                if (border != null) withContext(Dispatchers.Main.immediate) { show(border) }
                border
            }
        }
        internal suspend fun ready(bitmap: Bitmap) = job?.await()?.takeIf { it.source === bitmap }
        suspend fun finish(image: SelectedImage, viewport: ScanViewport) = prepare(image, viewport, ready(image.bitmap),display)
    }

    private fun measuredBorder(bitmap: Bitmap, plane: PhotoPlane, early: Boolean, choice:CaptureBackdrop): GalleryBorder {
        if (!BuildConfig.DEBUG) return GalleryBorder.make(bitmap,plane,early,display=choice)
        val name = if (early) "scan.previewBorder" else "scan.border"
        val start = SystemClock.uptimeMillis()
        val cpu = SystemClock.currentThreadTimeMillis()
        android.os.Trace.beginSection("YJ.$name")
        return try {
            GalleryBorder.make(bitmap,plane,early,display=choice)
        } finally {
            android.os.Trace.endSection()
            val end = SystemClock.uptimeMillis()
            android.util.Log.d("YJImport", "stage=$name start=$start end=$end duration=${end-start} " +
                "cpu=${SystemClock.currentThreadTimeMillis()-cpu}")
        }
    }

    suspend fun prepare(image: SelectedImage, view: ScanViewport): PreparedStill =
        prepare(image,view,null)

    private suspend fun prepare(image: SelectedImage, view: ScanViewport, border: GalleryBorder?, existing:CaptureBackdrop?=null): PreparedStill {
        val clock = if (image.source == "gallery") current else null
        val time = clock ?: CrystalTimeline(SystemClock.uptimeMillis()).also { current = it }
        val key = image.scanOwner(UUID.randomUUID().toString(), UUID.randomUUID().toString())
        time.display=existing ?: border?.display ?: time.display
        val choice=time.exposure()
        time.imageId = key.image
        time.owner = key
        val queued = SystemClock.uptimeMillis()
        val plate = withContext(Dispatchers.Default) {
            val start = SystemClock.uptimeMillis()
            val cpu = SystemClock.currentThreadTimeMillis()
            if (BuildConfig.DEBUG) android.os.Trace.beginSection("YJ.scan.plate")
            try {
                image.preparePlate(key, view, border,choice)
            } finally {
                if (BuildConfig.DEBUG) {
                    android.os.Trace.endSection()
                    val end = SystemClock.uptimeMillis()
                    android.util.Log.d("YJImport", "stage=scan.plate queued=$queued start=$start end=$end " +
                        "duration=${end-start} cpu=${SystemClock.currentThreadTimeMillis()-cpu}")
                }
            }
        }
        time.mark("plateReady", SystemClock.uptimeMillis())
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
            clock.display=entry?.display
            clock.staged = entry?.retained?.get()?.retry(key)
            current = clock
        }
        return clock
    }
    fun abandon() { current = null; camera=null }
}

@Composable
fun PreloadCrystal() {
    val app = LocalContext.current.applicationContext
    androidx.compose.runtime.SideEffect { GalleryLight.assets=app.assets }
    LaunchedEffect(app) { withContext(Dispatchers.IO) { SharedShutterAsset.load(app) } }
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
fun GalleryCrystal(
    viewportWidth: Float,
    viewportHeight: Float,
    cx: Float,
    cy: Float,
    drawRipple: Boolean = true,
) {
    val timeline = GalleryLight.current ?: return
    CrystalLayer(timeline, viewportWidth, viewportHeight, cx, cy, Modifier.fillMaxSize(), drawRipple = drawRipple)
}

@Composable
internal fun PendingCrystal(timeline: CrystalTimeline, view: ScanViewport, reduced: Boolean) {
    val time=crystalTime(timeline)
    val host=androidx.compose.ui.platform.LocalView.current
    val context=LocalContext.current
    val hidden=produceState(false,context) {
        value=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            FishScanDebugClock.waterIconHidden(context)
        }
    }
    val surface=remember(timeline) { Shutter06Water() }
    Canvas(Modifier.fillMaxSize()) {
        if(hidden.value) return@Canvas
        val now=time.value
        val image=SharedShutterAsset.current()
        if(image==null || reduced) {
            drawCrystalShutter(center=view.shutter,radius=view.diameter/2,phase=timeline.phase(now),
                rScaledMs=0f,inkCenter=view.shutter,shutterImage=image,water=null)
        } else {
            val c=drawContext.canvas.nativeCanvas
            c.save()
            c.translate(view.shutter.x,view.shutter.y)
            c.scale(view.diameter/160,view.diameter/160)
            surface.crystal(c,image.asAndroidBitmap(),timeline.age(now).toFloat(),-1f)
            c.restore()
        }
        timeline.drawn(now)
        timeline.submitted(host,photo=false)
    }
}

@Composable
private fun CrystalLayer(
    timeline: CrystalTimeline,
    viewportWidth: Float,
    viewportHeight: Float,
    cx: Float,
    cy: Float,
    modifier: Modifier,
    drawRipple: Boolean = true,
) {
    val time = crystalTime(timeline)
    val host = androidx.compose.ui.platform.LocalView.current
    Canvas(modifier) {
        val now = time.value
        val diameter = timeline.diameter(minOf(viewportWidth, viewportHeight))
        val anchor = Offset(cx, cy)
        val ripple = if (drawRipple) {
            com.yujian.ai.ui.home.ShutterWaterWaveController.fineRippleSample(
                nowMs = now,
                sMs = -1f,
                idleWhenCalm = false,
            ).let { s ->
                if (s.rings.isEmpty()) com.yujian.ai.ui.home.R24FineRipple.sample(timeline.age(now).toFloat(), kind = "capture")
                else s
            }
        } else null
        drawCrystalShutter(
            center = anchor,
            radius = diameter / 2f,
            phase = timeline.phase(now),
            rScaledMs = 0f,
            inkCenter = anchor,
            shutterImage = SharedShutterAsset.current(),
            water = null,
            fineRipple = ripple,
        )
        timeline.drawn(SystemClock.uptimeMillis())
        timeline.submitted(host, photo = false)
    }
}

class GalleryPreview internal constructor(
    private val clock: CrystalTimeline, private val border: GalleryBorder,
) {
    @Composable
    fun Draw(view: ScanViewport) {
        val plane = border.plane
        if (plane.viewport != view || clock !== GalleryLight.current) return
        val paint = remember { Paint(Paint.FILTER_BITMAP_FLAG) }
        val src = plane.photo
        val dst = remember(plane) { RectF(src.left, src.top, src.right, src.bottom) }
        val window = remember(view) { RectF(0f, 0f, view.width, view.height) }
        val bottomStops = remember(plane) {
            if (src.bottom <= plane.fadeStart) null else IntArray(33) {
                (255 * plane.opacity(plane.fadeStart + (plane.fadeEnd - plane.fadeStart) * it / 32))
                    .roundToInt() shl 24
            }
        }
        val first = remember(border) { java.util.concurrent.atomic.AtomicBoolean(true) }
        Canvas(Modifier.fillMaxSize()) {
            if (clock !== GalleryLight.current || !border.matches(border.source,plane)) return@Canvas
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                if (plane.fit != null || plane.trackRadius>0f) {
                    border.glass.draw(nc,border.source,border.surround,plane.photo)
                    return@drawIntoCanvas
                }
                val hasEdges = border.edges.width > 1 && border.edges.height > 1 && !border.edges.isRecycled
                if (hasEdges) {
                    nc.drawBitmap(border.edges, null, window, paint)
                }
                val featherPx = 0f // The lossless projection protects even the first and last row.
                PhotoEdgeFeather.drawFeatheredPhoto(
                    canvas = nc,
                    bitmap = border.source,
                    rect = dst,
                    featherPx = featherPx,
                    hasLeftEdge = hasEdges && dst.left > 1f,
                    hasRightEdge = hasEdges && dst.right < view.width - 1f,
                    hasTopEdge = hasEdges && dst.top > 1f,
                    bottomFadeStart = if (bottomStops != null) plane.fadeStart else null,
                    bottomFadeEnd = if (bottomStops != null) plane.fadeEnd else null,
                    bottomAlphaStops = bottomStops,
                )
            }
            val firstExposure=first.getAndSet(false)
            if (firstExposure) clock.mark("previewDraw",SystemClock.uptimeMillis())
            if (BuildConfig.DEBUG && firstExposure) {
                android.util.Log.d("YJImport", "stage=previewDraw token=${border.display.token} key=${border.display.effective} at=${SystemClock.uptimeMillis()} photo=${plane.photo} clipRadius=${plane.clipRadius} track=${plane.trackRadius}")
            }
        }
    }
}

class PreparedStill internal constructor(val time: CrystalTimeline, internal val plate: ScanPlate)

internal fun SelectedImage.scanOwner(session: String, attempt: String) =
    ScanOwner(session,attempt,imageId,photoSha256,photoIdentity?.photoContentVersion ?: 0)

internal fun SelectedImage.preparePlate(
    key: ScanOwner, view: ScanViewport, border: GalleryBorder? = null, display:CaptureBackdrop=border?.display ?: CaptureBackdrop(),
): ScanPlate {
    val preview = border?.takeIf { it.display===display && it.plane.viewport==view && it.matches(bitmap,it.plane) }
    val stage = if (preview==null) ScanProjection.flow(key,view,bitmap.width,bitmap.height)
        else ScanProjection.bind(key,bitmap.width,bitmap.height,preview.plane)
    return ScanPlate.prepare(stage,bitmap,preview,display)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun scanViewport(width: Float, height: Float): ScanViewport {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    // A transient bar animation must not resize the same exposure.
    val safe = WindowInsets.safeDrawing.union(WindowInsets.systemBarsIgnoringVisibility)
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

/** Pending images have no subject proof. Fit the full upright viewport before inference. */
internal fun pendingPhotoPlane(view: ScanViewport, width: Int, height: Int): PhotoPlane =
    ScanProjection.flow(ScanOwner("","","","",0),view,width,height).plane

@Composable
fun FrozenCameraPreview(bitmap: Bitmap, view: ScanViewport) {
    // PreviewView.bitmap already contains CameraX rotation, zoom, mirror and ViewPort crop.
    // Draw its exact fractional bounds, without a second center crop or integer layout rounding.
    if (view.protection.isEmpty || !view.protection.isFinite || bitmap.isRecycled) return
    val plane = remember(view,bitmap) { pendingPhotoPlane(view,bitmap.width,bitmap.height) }
    val glass = remember(plane) { ScanGlass(plane) }
    val display=remember(bitmap) { CaptureBackdrop().also { GalleryLight.camera=it } }
    androidx.compose.runtime.DisposableEffect(display) {
        onDispose { if (GalleryLight.camera===display) GalleryLight.camera=null }
    }
    val assets=LocalContext.current.assets
    val surround=androidx.compose.runtime.produceState<FlowR2MainSurround?>(null,display,view) {
        value=withContext(Dispatchers.Default) {
            FlowR2MainSurround(bitmap,view,display.prepare(assets,plane.fit?.mode==ScanMode.FRAME))
        }
    }.value ?: return
    Canvas(Modifier.fillMaxSize().semantics { contentDescription = "拍摄定格" }) {
        drawIntoCanvas { glass.draw(it.nativeCanvas,bitmap,surround,plane.photo) }
    }
}

@Composable
fun UprightStill(bitmap: Bitmap, still: PreparedStill) {
    val host = androidx.compose.ui.platform.LocalView.current
    val glow = rememberWaitGlow(still.plate)
    Canvas(Modifier.fillMaxSize()) {
        val target = still.plate.stage.photo
        drawIntoCanvas { canvas ->
            val nc = canvas.nativeCanvas
            if (glow == null) still.plate.draw(nc, bitmap, target)
            else glow.drawPhoto(nc, still.plate, bitmap, target, 0f)
        }
        still.time.mark("firstPhotoDraw", SystemClock.uptimeMillis())
        still.time.submitted(host, photo = true)
        glow?.drawWait(drawContext.canvas.nativeCanvas, 0L, reduced = false)
    }
}
