package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CompletableDeferred
import kotlin.math.*

data class PhotoEndpoint(val box: Rect, val image: Rect, val top: Float, val bottom: Float) {
    companion object {
        fun fit(box: Rect, aspect: Float, radius: Float, crop: Rect? = null): PhotoEndpoint {
            val width = if (crop == null) min(box.width,box.height*aspect) else box.width/crop.width
            val height = width/aspect
            val x = if(crop == null) box.center.x-width/2 else box.left-crop.left*width
            val y = if(crop == null) box.center.y-height/2 else box.top-crop.top*height
            return PhotoEndpoint(box,Rect(x,y,x+width,y+height),radius,radius)
        }

        internal fun home(box: Rect, radius: Float, plan: AquaGlassRenderPlan): PhotoEndpoint {
            val density = box.width/plan.mediaWidthDp.coerceAtLeast(1f)
            val fill = plan.fillMode == AquaGlassPhotoMode.FULL_BLEED.name
            val scale = if (fill) box.width/plan.cropWidthPx.coerceAtLeast(1f) else plan.scale*density
            val w = plan.sourceWidthPx*scale
            val h = plan.sourceHeightPx*scale
            val x = if(fill) box.left-plan.cropLeftPx*scale else box.center.x-w/2+plan.offsetXDp*density
            val y = if(fill) box.top-plan.cropTopPx*scale else box.center.y-h/2+plan.offsetYDp*density
            return PhotoEndpoint(box,Rect(x,y,x+w,y+h),radius,0f)
        }
    }
    fun toward(to: PhotoEndpoint, progress: Float): PhotoEndpoint {
        fun mix(a: Float,b: Float) = a+(b-a)*progress
        return PhotoEndpoint(lerp(box,to.box,progress),lerp(image,to.image,progress),mix(top,to.top),mix(bottom,to.bottom))
    }
}

internal fun DrawScope.drawSharedSource(bitmap: Bitmap, pose: PhotoEndpoint) {
    if (bitmap.isRecycled || pose.image.isEmpty || pose.box.isEmpty) return
    val top = CornerRadius(pose.top)
    val bottom = CornerRadius(pose.bottom)
    val p = Path().apply { addRoundRect(RoundRect(pose.box,top,top,bottom,bottom)) }
    clipPath(p) {
        drawRect(Color(0xFFE4F8F7),pose.box.topLeft,pose.box.size)
        val dst = pose.image
        drawImage(bitmap.asImageBitmap(),dstOffset=IntOffset(dst.left.roundToInt(),dst.top.roundToInt()),
            dstSize=IntSize(dst.width.roundToInt().coerceAtLeast(1),dst.height.roundToInt().coerceAtLeast(1)),
            filterQuality=FilterQuality.Medium)
    }
}

data class SaveDestinationKey(val token:String,val owner:String,val record:String,val version:String,val home:Boolean,
                              val attempt:String?=null,val client:String?=null) {
    fun accepts(candidate: SaveDestinationKey, centered: Boolean) = this == candidate && (!home || centered)
}

internal object SaveMotion {
    fun position(p:Float) = ((1-((420*(1-p)-40)/290).coerceIn(0f,1f))).pow(3)
    fun opacity(p:Float) = FishFilmMotion.smoothstep(40f,150f,420*(1-p))
}

/** Geometry alone grants travel. Only a draw of the same photo in that exact slot grants arrival. */
internal class ArrivalReceipt(private val key: SaveDestinationKey) {
    var stamp: CardStamp? = null
        private set
    private var box: PhotoEndpoint? = null
    var valid = true
        private set
    var drawn = false
        private set
    fun receive(candidate: SaveDestinationKey, endpoint:PhotoEndpoint, centered:Boolean, actual: CardStamp,
                painted:Boolean): Boolean {
        if (!valid || !key.accepts(candidate,centered) || endpoint.box.isEmpty || endpoint.image.isEmpty) return false
        if (box != null && (stamp != actual || endpoint != box)) {
            valid = false
            return false
        }
        stamp = actual
        box = endpoint
        drawn = drawn || painted
        return true
    }
    fun ready(progress: Float) = valid && drawn && progress >= 1f
}

class SavedPhotoFlight(
    val key: SaveDestinationKey,
    val source: PhotoEndpoint,
    val bitmap: Bitmap,
    val announce: Boolean,
) {
    internal var changes: StatChange? = null
    private val receipt = ArrivalReceipt(key)
    internal val stamp get() = receipt.stamp
    private val marks = linkedMapOf<String,Long>()
    fun mark(name: String, at: Long = android.os.SystemClock.uptimeMillis()) {
        if (marks.putIfAbsent(name,at)==null)
            android.util.Log.i("YujianR4Event",name+" token="+key.token+" uptimeMs="+at)
    }
    fun measured(candidate:SaveDestinationKey, endpoint:PhotoEndpoint, centered:Boolean, page:Int, layout:String) {
        if (bitmap.isRecycled || !receipt.receive(candidate,endpoint,centered,CardStamp(page,layout),false)) return
        mark("PHOTO_GEOMETRY_READY")
        targetReady.complete(endpoint)
    }
    val targetDrawn = CompletableDeferred<Unit>()
    val sourceReady = CompletableDeferred<Unit>()
    val targetReady = CompletableDeferred<PhotoEndpoint>()
    val progress = Animatable(0f)
    var target by mutableStateOf<PhotoEndpoint?>(null)
        private set
    var departing by mutableStateOf(false)
    fun drawn(candidate: SaveDestinationKey, endpoint: PhotoEndpoint, centered:Boolean, page:Int=-1, layout:String="detail") {
        measured(candidate,endpoint,centered,page,layout)
        if (bitmap.isRecycled || !receipt.receive(candidate,endpoint,centered,CardStamp(page,layout),true)) return
        if (targetDrawn.complete(Unit)) mark("PHOTO_FIRST_TARGET_DRAW")
    }
    suspend fun land(reduceMotion:Boolean): Boolean {
        target = targetReady.await()
        android.util.Log.i("YujianR4Event","PHOTO_MOVE_START token=${key.token} home=${key.home}")
        if(reduceMotion) progress.snapTo(1f) else progress.animateTo(1f,tween(320,easing=LinearEasing))
        mark("PHOTO_TRAJECTORY_END")
        targetDrawn.await()
        withFrameNanos { }
        if (!receipt.ready(progress.value) || bitmap.isRecycled) return false
        mark("PHOTO_HANDOFF")
        android.util.Log.i("YujianR4Event","PHOTO_LANDED token=${key.token} home=${key.home}")
        return true
    }
}

val LocalSaveFlight = staticCompositionLocalOf<SavedPhotoFlight?> { null }

fun Modifier.freezeDeparture(flight: SavedPhotoFlight?, layer: GraphicsLayer) = drawWithContent {
    if (flight != null && !flight.departing) {
        layer.alpha = 1f
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
        flight.sourceReady.complete(Unit)
    } else drawContent()
}

@Composable
fun SavedPhotoOverlay(flight:SavedPhotoFlight, layer:GraphicsLayer) {
    Canvas(Modifier.fillMaxSize()) {
        if (!flight.departing) return@Canvas
        if (flight.target != null) flight.mark("PHOTO_FIRST_FLIGHT_DRAW")
        val p = flight.progress.value
        val box = flight.source.box
        val alpha = SaveMotion.opacity(p)
        if (alpha > 0f) {
            drawRect(Color(0xffe4f8f7),box.topLeft,box.size,alpha=alpha)
            layer.alpha = alpha
            clipRect(box.left,box.top,box.right,box.bottom,ClipOp.Difference) { drawLayer(layer) }
        }
        drawSharedSource(flight.bitmap, flight.source.toward(flight.target ?: flight.source, SaveMotion.position(p)))
    }
}
