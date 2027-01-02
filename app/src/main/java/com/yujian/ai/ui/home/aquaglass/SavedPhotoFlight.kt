package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import com.yujian.ai.ui.recognition.v3.HeroEdgeBlendBand
import com.yujian.ai.ui.recognition.v3.HeroSubjectProtection
import com.yujian.ai.ui.recognition.v3.RealmMaster
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import kotlinx.coroutines.CompletableDeferred
import kotlin.math.*

data class PhotoEndpoint(
    val box: Rect,
    val image: Rect,
    val top: Float,
    val bottom: Float,
    val membraneAlpha: Float = 1f,
) {
    companion object {
        fun fit(box: Rect, aspect: Float, radius: Float, crop: Rect? = null): PhotoEndpoint {
            val width = if (crop == null) min(box.width,box.height*aspect) else box.width/crop.width
            val height = width/aspect
            val x = if(crop == null) box.center.x-width/2 else box.left-crop.left*width
            val y = if(crop == null) box.center.y-height/2 else box.top-crop.top*height
            return PhotoEndpoint(box,Rect(x,y,x+width,y+height),radius,radius, membraneAlpha = 1f)
        }

        internal fun detail(box:Rect,aspect:Float,radius:Float,spec:com.yujian.ai.ui.recognition.v3.RealmSpec?):PhotoEndpoint {
            if (spec==null || box.width<=0 || box.height<=0) return fit(box,aspect,radius)
            val frame=spec.immersed(box.width,box.height).map(spec.photo).translate(box.topLeft)
            return PhotoEndpoint(box,frame,radius,radius, membraneAlpha = 1f)
        }

        fun fromPlan(
            box: Rect,
            radius: Float,
            plan: com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan,
            membraneAlpha: Float = 1f,
        ): PhotoEndpoint {
            val sx = box.width / plan.heroRect.width.coerceAtLeast(1f)
            val sy = if (plan.immersive != null) sx else box.height / plan.heroRect.height.coerceAtLeast(1f)
            val d = plan.imageDrawRect
            val image = Rect(
                left = box.left + d.left * sx,
                top = box.top + d.top * sy,
                right = box.left + d.right * sx,
                bottom = box.top + d.bottom * sy,
            )
            return PhotoEndpoint(box, image, radius, radius, membraneAlpha = membraneAlpha)
        }

        internal fun home(box: Rect, radius: Float, plan: AquaGlassRenderPlan): PhotoEndpoint {
            val density = box.width/plan.mediaWidthDp.coerceAtLeast(1f)
            val fill = plan.fillMode == AquaGlassPhotoMode.FULL_BLEED.name
            val scale = if (fill) box.width/plan.cropWidthPx.coerceAtLeast(1f) else plan.scale*density
            val w = plan.sourceWidthPx*scale
            val h = plan.sourceHeightPx*scale
            val x = if(fill) box.left-plan.cropLeftPx*scale else box.center.x-w/2+plan.offsetXDp*density
            val y = if(fill) box.top-plan.cropTopPx*scale else box.center.y-h/2+plan.offsetYDp*density
            return PhotoEndpoint(box,Rect(x,y,x+w,y+h),radius,0f, membraneAlpha = 0f)
        }
    }
    fun toward(to: PhotoEndpoint, progress: Float): PhotoEndpoint {
        fun mix(a: Float,b: Float) = a+(b-a)*progress
        return PhotoEndpoint(
            lerp(box,to.box,progress),
            lerp(image,to.image,progress),
            mix(top,to.top),
            mix(bottom,to.bottom),
            mix(membraneAlpha, to.membraneAlpha),
        )
    }
}

internal fun DrawScope.drawFlightWaterMembrane(
    pose: PhotoEndpoint,
    liftProgress: Float,
    ownerKey: String,
    detail: Boolean,
): Boolean {
    val alpha = pose.membraneAlpha.coerceIn(0f, 1f)
    if (alpha <= 0.004f || !pose.box.isFinite || pose.box.isEmpty || size.width <= 0f || size.height <= 0f) {
        return false
    }
    val topR = CornerRadius(pose.top.coerceAtLeast(0f))
    val botR = CornerRadius(pose.bottom.coerceAtLeast(0f))
    val cardPath = Path().apply {
        addRoundRect(RoundRect(pose.box, topR, topR, botR, botR))
    }
    val flightFrame = com.yujian.ai.ui.recognition.v3.WaterFrame.flightSeamFrame(
        viewportWidthPx = size.width,
        viewportHeightPx = size.height,
        movingBoxPx = pose.box,
        liftProgress = liftProgress.coerceIn(0.01f, 1f),
        wavePhase = 0f,
        opacity = alpha,
        masterReady = false,
        ownerKey = ownerKey,
    )
    var drawn = false
    clipPath(cardPath) {
        drawn = com.yujian.ai.ui.recognition.v3.AquaWater.foregroundAnchored(
            scope = this,
            frame = flightFrame,
            localMinTopPx = pose.box.top.coerceAtLeast(0f),
            localClipLeftPx = pose.box.left.coerceAtLeast(0f),
            localClipRightPx = pose.box.right.coerceAtMost(size.width),
            // A destination water surface is already visible below the overlay.
            // Taper the moving membrane inside its own isolated layer, leaving
            // the photo and the receiving surface untouched.
            protectSubject = if (!detail) null else { canvas ->
                val bottom = minOf(pose.box.bottom, size.height)
                val band = com.yujian.ai.ui.recognition.v3.WaterTextureAnchor.foregroundFeatherBand(
                    size.width, size.height, pose.box.bottom, false, pose.box.top.coerceAtLeast(0f))
                val top = (band.topPx + bottom) * .5f
                if (bottom > top) {
                    val pen = android.graphics.Paint().apply {
                        shader = android.graphics.LinearGradient(0f, top, 0f, bottom,
                            android.graphics.Color.BLACK, android.graphics.Color.TRANSPARENT,
                            android.graphics.Shader.TileMode.CLAMP)
                        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
                    }
                    canvas.drawRect(0f, top, size.width, bottom, pen)
                }
            },
        )
    }
    return drawn
}

// One low-frequency colour field for both ends of a home flight. Sample an
// area per cell, not a single pixel column stretched into a moving gap.
internal fun photoField(photo: Bitmap): Bitmap {
    val sample = Bitmap.createScaledBitmap(photo,64,64,true)
    val src = IntArray(64*64)
    val readable = if (android.os.Build.VERSION.SDK_INT >= 26 && sample.config == Bitmap.Config.HARDWARE)
        requireNotNull(sample.copy(Bitmap.Config.ARGB_8888,false)) else sample
    readable.getPixels(src,0,64,0,0,64,64)
    val cells = IntArray(64) { i ->
        var red = 0
        var green = 0
        var blue = 0
        val start = i/8*512 + i%8*8
        for (y in 0..7) for (x in 0..7) {
            val c = src[start+y*64+x]
            red += android.graphics.Color.red(c)
            green += android.graphics.Color.green(c)
            blue += android.graphics.Color.blue(c)
        }
        android.graphics.Color.rgb(red/64,green/64,blue/64)
    }
    return Bitmap.createBitmap(cells,8,8,Bitmap.Config.ARGB_8888)
}

internal const val HOME_PHOTO_EDGE = .663f

internal fun fieldBounds(box: Rect, aspect: Float): Rect {
    val height = box.height / HOME_PHOTO_EDGE
    val width = max(box.width,height*aspect)
    val center = Offset(box.center.x,box.top+height*.5f)
    return Rect(center - Offset(width*.5f,width/aspect*.5f),Size(width,width/aspect))
}

internal fun DrawScope.drawSharedSource(bitmap: Bitmap, pose: PhotoEndpoint, field: Bitmap? = null): Boolean {
    val box = pose.box
    val image = pose.image
    if (bitmap.isRecycled || image.isEmpty || box.isEmpty || !box.isFinite || !image.isFinite ||
        !box.overlaps(image)) return false
    val top = CornerRadius(pose.top)
    val bottom = CornerRadius(pose.bottom)
    val p = Path().apply { addRoundRect(RoundRect(box, top, top, bottom, bottom)) }
    val gaps = image.left > box.left + .5f || image.top > box.top + .5f ||
        image.right < box.right - .5f || image.bottom < box.bottom - .5f
    var painted = false
    clipPath(p) {
        drawIntoCanvas { canvas ->
            if (gaps) {
                // Match the actual source backdrop. Never stretch a pixel row
                // across exposed space, even before a destination is measured.
                val surround = field?.takeUnless { it.isRecycled } ?: photoField(bitmap)
                val b = fieldBounds(box,bitmap.width.toFloat()/bitmap.height)
                canvas.nativeCanvas.drawBitmap(surround,null,
                    android.graphics.RectF(b.left,b.top,b.right,b.bottom),
                    android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
            }
            painted = drawPlannedPhoto(
                canvas.nativeCanvas, bitmap, android.graphics.Rect(0, 0, bitmap.width, bitmap.height),
                box, image.left, image.top, image.width, image.height, density, extend = false,
            ) is AquaGlassPlanDrawResult.Success
        }
    }
    return painted
}

data class SaveDestinationKey(val token:String,val owner:String,val record:String,val version:String,val home:Boolean,
                              val attempt:String?=null,val client:String?=null) {
    fun accepts(candidate: SaveDestinationKey, centered: Boolean) = this == candidate && (!home || centered)
}

internal object SaveMotion {
    fun ownsMemoryPhoto(key: SaveDestinationKey, owner: String, id: String, client: String?,
                        version: String, captured: Long, current: Long): Boolean =
        key.owner == owner && key.record == id && key.client == client &&
            key.version == version && captured == current

    fun isMemoryArrival(direct: SaveDestinationKey?, active: SaveDestinationKey?): Boolean =
        direct != null && !direct.home && direct == active

    // A second completion must not fall through to the journal while the
    // direct return is waiting for readback, or pop a replacement destination.
    fun canReturn(currentEntry: Boolean, returnInProgress: Boolean) =
        currentEntry && !returnInProgress

    // A navigation layer may still be attached while its children are already gone.
    fun canHoldSource(progress: Float, recorded: Boolean, fromMemory: Boolean, retained: Boolean) =
        progress == 0f && recorded && (!fromMemory || retained)

    const val NORMAL_DURATION_MS = 320f
    const val GUEST_FIRST_CATCH_HOME_DURATION_MS = 490f

    fun durationMs(isFirstCatch: Boolean, home: Boolean, owner: String): Float =
        if (isFirstCatch && home && owner.startsWith("guest:")) GUEST_FIRST_CATCH_HOME_DURATION_MS else NORMAL_DURATION_MS

    fun elapsedProgress(elapsed: Long, durationMs: Float = NORMAL_DURATION_MS): Float =
        (elapsed / durationMs.coerceAtLeast(1f)).coerceIn(0f, 1f)
    fun position(p: Float) = FishFilmMotion.smoothstep(0f, 1f, p)
    fun opacity(p: Float) = 1f - FishFilmMotion.smoothstep(0f, .32f, p)
    fun destinationOpacity(p: Float) = FishFilmMotion.smoothstep(.16f, .81f, p)
    // Outside the travelling photo only the source sheet should fade. Fading the
    // underlying detail as well exposes the app background at ~100 ms.
    fun pageOpacity(p: Float, home: Boolean) = if (home) destinationOpacity(p) else 1f

    // The first draw already presents the whole captured result. Thereafter
    // the moving photo and water are separate; never superpose two sets of labels.
    fun sheetOpacity(p: Float, home: Boolean) = if (home || p <= 0f) opacity(p) else 0f

    fun seam(p: Float, from: Float, to: Float) =
        from + (to - from) * FishFilmMotion.smoothstep(.66f, 1f, p)
    // A transparent destination membrane means the detail already paints its
    // own water. It must still have space to blend with the traveling photo.
    fun arrivalFade(target: PhotoEndpoint, viewport: Size, trusted: Boolean, home: Boolean) =
        fadeStart(target.box, viewport, trusted, if (home) target.membraneAlpha else 1f)

    fun fadeStart(box: Rect, viewport: Size, trusted: Boolean, membrane: Float): Float {
        val unit = minOf(viewport.width / 694f, viewport.height / 1536f).coerceAtLeast(.001f)
        val span = (box.height * .18f).coerceIn(68 * unit, 146 * unit)
        val start = (1f - span / box.height.coerceAtLeast(1f)).coerceAtLeast(0f)
        return .98f + (start - .98f) * membrane.coerceIn(0f, 1f)
    }
}

/** Geometry alone grants travel. Only a draw of the same photo in that exact slot grants arrival. */
internal class ArrivalReceipt(private val key: SaveDestinationKey) {
    var stamp: CardStamp? = null
        private set
    var box: PhotoEndpoint? = null
        private set
    private val retired = mutableSetOf<Pair<CardStamp, PhotoEndpoint>>()
    var drawn = false
        private set

    fun receive(
        candidate: SaveDestinationKey,
        endpoint: PhotoEndpoint,
        centered: Boolean,
        actual: CardStamp,
        painted: Boolean,
    ): Boolean {
        if (!key.accepts(candidate, centered) || !endpoint.box.isFinite || !endpoint.image.isFinite ||
            endpoint.box.isEmpty || endpoint.image.isEmpty || !endpoint.box.overlaps(endpoint.image)
        ) return false
        if (painted) {
            // A draw can confirm a current layout, never select a new layout. A queued draw
            // from a retired layout must not revoke an already painted replacement.
            if (box == null || (actual to endpoint) in retired) return false
            if (stamp != actual || box != endpoint) {
                drawn = false
                return false
            }
            drawn = true
        } else if (box != endpoint || stamp != actual) {
            val old = box
            if (old != null) retired.add(requireNotNull(stamp) to old)
            retired.remove(actual to endpoint)
            stamp = actual
            box = endpoint
            drawn = false
        }
        return true
    }
    fun ready(progress: Float) = drawn && progress >= 1f
}

data class FlowR2VisualSave(val generation: Long, val commit: String, val statsVersion: Long)
enum class FlowR2VisualStage { FIRST_DRAW, LANDED, CANCELLED }
data class FlowR2VisualFlightEvent(
    val key: SaveDestinationKey, val transaction: FlowR2VisualSave?,
    val source: PhotoEndpoint, val destination: PhotoEndpoint?, val stage: FlowR2VisualStage,
)

class SavedPhotoFlight(
    val key: SaveDestinationKey,
    source: PhotoEndpoint,
    val bitmap: Bitmap,
    val announce: Boolean,
    val isFirstCatch: Boolean = false,
    val master: RealmMaster? = null,
    val startOnBack: Boolean = false,
    val transaction: FlowR2VisualSave? = null,
    val onVisual: ((FlowR2VisualFlightEvent) -> Unit)? = null,
    private val sourceAtDraw: (() -> PhotoEndpoint?)? = null,
    val record: com.yujian.ai.catches.RemoteCatch? = null,
    val sourceDigest: String? = null,
) {
    internal var entry: RealmEntry? = null
    var source: PhotoEndpoint = source
        private set

    internal var memoryMaster: RealmMaster? = null
    internal var memoryPreview: RealmPage? = null

    internal fun memoryPage(owner: String, r: com.yujian.ai.catches.RemoteCatch, revision: Long): RealmPage? {
        val page = memoryPreview ?: return null
        if (!fromMemory || !key.home || page.image !== bitmap || bitmap.isRecycled ||
            !SaveMotion.ownsMemoryPhoto(key, owner, r.id, r.clientRecordId, r.imageUrl,
                page.attachmentRevision, revision)) return null
        return page
    }

    internal var fromMemory = false
    internal var memoryFrame: ImageBitmap? = null

    internal fun recordSource() {
        if (!departing) {
            val actual=sourceAtDraw?.invoke()
            if(entry!=null && actual==null) return
            actual?.let { source=it }
        }
        sourceReady.complete(Unit)
    }

    private var finished = false
    private fun report(stage: FlowR2VisualStage) {
        if (finished) return
        if (stage != FlowR2VisualStage.FIRST_DRAW) finished = true
        onVisual?.invoke(FlowR2VisualFlightEvent(key, transaction, source, target ?: receipt.box, stage))
    }
    fun cancelVisual() = report(FlowR2VisualStage.CANCELLED)

    internal val saveDurationMs: Float = SaveMotion.durationMs(isFirstCatch, key.home, key.owner)
    internal var changes: StatChange? = null
    private val receipt = ArrivalReceipt(key)
    internal val stamp get() = receipt.stamp
    private val marks = linkedMapOf<String,Long>()
    private val observations = mutableSetOf<String>()
    internal fun observe(slot: String, facts: String) {
        if (com.yujian.ai.BuildConfig.DEBUG && observations.add(slot)) android.util.Log.i(
            "YujianR4Event", "PHOTO_OBSERVE slot=$slot up=${android.os.SystemClock.uptimeMillis()} $facts",
        )
    }
    fun mark(name: String, at: Long = android.os.SystemClock.uptimeMillis()) {
        if (marks.putIfAbsent(name,at)==null)
            android.util.Log.i("YujianR4Event",name+" token="+key.token+" uptimeMs="+at)
    }
    fun measured(candidate:SaveDestinationKey, endpoint:PhotoEndpoint, centered:Boolean, page:Int, layout:String) {
        if (bitmap.isRecycled || !receipt.receive(candidate,endpoint,centered,CardStamp(page,layout),false)) return
        if (target != null && target != endpoint) {
            if (progress.value > 0f) cancelVisual() else target = endpoint
        }
        if (!receipt.drawn && targetDrawn.isCompleted) targetDrawn = CompletableDeferred()
        observe("measured", "page=$page layout=$layout box=${endpoint.box} image=${endpoint.image}")
        mark("PHOTO_GEOMETRY_READY")
        targetReady.complete(endpoint)
    }
    var targetDrawn = CompletableDeferred<Unit>()
        private set
    private val firstFlightDraw = CompletableDeferred<Unit>()
    internal var paintedFromFlight = false
        private set

    private var drawnProgress = -1f
    internal fun paintedOverlay(q: Float) {
        drawnProgress = progress.value
        if (!firstFlightDraw.isCompleted) {
            mark("PHOTO_FIRST_FLIGHT_DRAW")
            com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logPhotoOwner(
                key.token, key.version, paintReady = true, phase = "SAVE_FLIGHT_OVERLAY",
            )
            report(FlowR2VisualStage.FIRST_DRAW)
            firstFlightDraw.complete(Unit)
        }
        if (q > 0f && q < 1f) mark("PHOTO_INTERMEDIATE_DRAW")
    }
    val sourceReady = CompletableDeferred<Unit>()
    val targetReady = CompletableDeferred<PhotoEndpoint>()
    val progress = Animatable(0f)
    var target by mutableStateOf<PhotoEndpoint?>(null)
        private set
    var departing by mutableStateOf(false)
    fun drawn(
        candidate: SaveDestinationKey,
        endpoint: PhotoEndpoint,
        centered: Boolean,
        pixels: Bitmap,
        page: Int = -1,
        layout: String = "detail",
    ) {
        if (bitmap.isRecycled || pixels !== bitmap ||
            !receipt.receive(candidate, endpoint, centered, CardStamp(page, layout), true)
        ) return
        paintedFromFlight = true
        // Completing a deferred may resume the waiting main-thread coroutine inline.
        if (!targetDrawn.isCompleted) {
            mark("PHOTO_FIRST_TARGET_DRAW")
            com.yujian.ai.ui.recognition.v3.WaterDiagnostics.logPhotoOwner(
                key.token, key.version, paintReady = true, phase = if (key.home) "SAVE_HOME_TARGET" else "SAVE_DETAIL_TARGET",
            )
            targetDrawn.complete(Unit)
        }
    }
    suspend fun land(reduceMotion:Boolean): Boolean {
        if (finished) return false
        try {
            val success = travel(reduceMotion)
            if (success && !finished) {
                report(FlowR2VisualStage.LANDED)
                return true
            }
            return false
        } finally {
            cancelVisual()
        }
    }

    private suspend fun travel(reduceMotion: Boolean): Boolean {
        targetReady.await()
        if (finished || bitmap.isRecycled || bitmap.width < 1 || bitmap.height < 1) return false
        target = receipt.box ?: return false
        android.util.Log.i("YujianR4Event","PHOTO_MOVE_START token=${key.token} home=${key.home}")
        if (reduceMotion) {
            progress.snapTo(1f)
        } else {
            // Destination composition / texture setup must not spend the photo's clock.
            if (departing) firstFlightDraw.await()
            // A delayed first callback must not restart the flight. Sample the same
            // monotonic clock as the draw receipts and retain the target handshake.
            val clock = FlightClock(android.os.SystemClock.uptimeMillis())
            mark("PHOTO_CLOCK_START")
            while (progress.value < 1f) {
                androidx.compose.runtime.withFrameMillis { }
                if (finished || bitmap.isRecycled || target != receipt.box) return false
                val elapsed = clock.step(android.os.SystemClock.uptimeMillis(),
                    !departing || drawnProgress == progress.value)
                progress.snapTo(SaveMotion.elapsedProgress(elapsed, saveDurationMs))
            }
        }
        mark("PHOTO_TRAJECTORY_END")
        targetDrawn.await()
        if (finished || target != receipt.box || !receipt.ready(progress.value) || bitmap.isRecycled) return false
        mark("PHOTO_HANDOFF")
        android.util.Log.i("YujianR4Event","PHOTO_LANDED token=${key.token} home=${key.home}")
        return true
    }
}

val LocalSaveFlight = staticCompositionLocalOf<SavedPhotoFlight?> { null }

fun Modifier.freezeDeparture(flight: SavedPhotoFlight?, layer: GraphicsLayer): Modifier {
    if (flight == null) return this
    if (flight.departing && flight.entry != null && flight.entry?.stopped != true) return this
    if (flight.departing) return graphicsLayer {
        alpha = if (!flight.sourceReady.isCompleted && flight.progress.value == 0f) 1f
        else SaveMotion.pageOpacity(flight.progress.value, flight.key.home)
    }
    return drawWithContent {
        layer.alpha = 1f
        layer.record { this@drawWithContent.drawContent() }
        flight.entry?.layer=layer
        drawLayer(layer)
        flight.recordSource()
    }
}

@Composable
fun SavedPhotoOverlay(flight: SavedPhotoFlight, layer: GraphicsLayer) {
    val entry=flight.entry
    DisposableEffect(flight) { onDispose {
        flight.memoryFrame = null
        entry?.stop()
        flight.cancelVisual()
    } }
    if(entry!=null && !entry.stopped) {
        RealmDeparture(flight,entry,layer)
        return
    }
    val field = remember(flight) {
        if (!flight.bitmap.isRecycled) photoField(flight.bitmap) else null
    }
    Canvas(Modifier.fillMaxSize()) {
        if (!flight.departing || flight.bitmap.isRecycled) return@Canvas
        val p = flight.progress.value
        val source = flight.source
        val target = flight.target ?: source
        if (p >= 1f && flight.targetDrawn.isCompleted) return@Canvas
        val held = flight.memoryFrame?.takeIf {
            it.width == size.width.roundToInt() && it.height == size.height.roundToInt()
        }
        // On a failed readback, let the normal photo path below paint the source.
        if (SaveMotion.canHoldSource(p, flight.sourceReady.isCompleted, flight.fromMemory, held != null)) {
            // Retain the complete composited source for the first frame, including its matte.
            if (held != null) drawImage(held) else {
                layer.alpha = 1f
                drawLayer(layer)
            }
            if (flight.target != null && size.width > 0f && size.height > 0f) flight.paintedOverlay(0f)
            return@Canvas
        }
        val q = SaveMotion.position(p)
        val seam = SaveMotion.seam(p, source.membraneAlpha, target.membraneAlpha)
        val pose = source.toward(target, q).copy(
            membraneAlpha = if (flight.key.home) seam else seam * (1f - SaveMotion.destinationOpacity(p)),
        )
        val trusted = flight.master != null || com.yujian.ai.ui.recognition.v3.PageMatte.enabled
        val start = SaveMotion.fadeStart(source.box, size, trusted, source.membraneAlpha)
        val end = SaveMotion.arrivalFade(target, size, trusted, flight.key.home)
        val alpha = SaveMotion.sheetOpacity(p, flight.key.home)
        if (alpha > 0f && flight.sourceReady.isCompleted) {
            val box = source.box
            val mask = Brush.verticalGradient(
                0f to Color.Black, .21f to Color.Black.copy(alpha = 237f / 255),
                .73f to Color.Black.copy(alpha = 76f / 255), 1f to Color.Transparent,
                startY = box.top + start * box.height, endY = box.bottom,
            )
            val shape = Path().apply { addRoundRect(RoundRect(box, CornerRadius(source.top))) }
            drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), Paint()) {
                if (held != null) drawImage(held, alpha = alpha) else {
                    layer.alpha = alpha
                    drawLayer(layer)
                }
                drawPath(shape, mask, blendMode = BlendMode.DstOut)
            }
        }
        val box = pose.box
        if (box.width <= 1f || box.height <= 1f || flight.bitmap.isRecycled) return@Canvas
        val local = pose.copy(box = Rect(Offset.Zero, box.size), image = pose.image.translate(-box.topLeft))
        val band = HeroEdgeBlendBand(start + (end - start) * q, 1f,
            hasTrustedProtection = trusted, pageEdge = true)
        val protection = HeroSubjectProtection.resolve(box.width, box.height, local.image, flight.master)
        var painted = false
        translate(box.left, box.top) {
            val back = flight.master?.takeIf { flight.startOnBack && q < 1f }
            if (back != null) {
                val canvas = drawContext.canvas.nativeCanvas
                val checkpoint = canvas.save()
                canvas.clipRect(0f,0f,box.width,box.height)
                val scale = local.image.width / back.spec.photo.width
                val poseA = com.yujian.ai.ui.recognition.v3.RealmPlan(scale,
                    local.image.topLeft - back.spec.photo.topLeft * scale)
                back.resultTurn(canvas,flight.bitmap,box.width,box.height,1f-q,poseA)
                canvas.restoreToCount(checkpoint)
                painted = true
            } else HeroEdgeBlendBand.drawWithBottomFade(
                drawContext.canvas.nativeCanvas, box.width, box.height, band, protection,
            ) { painted = drawSharedSource(flight.bitmap, local, field) }
        }
        if (painted) {
            drawFlightWaterMembrane(pose, q, flight.key.token, detail = !flight.key.home)
            if (flight.target != null) flight.paintedOverlay(q)
        }
    }
}

/** A slow destination draw may stretch the motion. It cannot skip the shared photo. */
internal class FlightClock(private var previous: Long) {
    private var elapsed = 0L
    fun step(now: Long, submitted: Boolean): Long {
        if (submitted) elapsed += (now - previous).coerceIn(0L, 48L)
        previous = maxOf(previous, now)
        return elapsed
    }
}
