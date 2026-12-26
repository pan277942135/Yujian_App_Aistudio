package com.yujian.ai.ui.recorddate.journal

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.*
import androidx.compose.ui.unit.*
import com.yujian.ai.ui.recorddate.R3CatchRecord
import kotlin.math.*

internal data class Visual(val id: String, val version: String?, val part: Part)
internal fun R3CatchRecord.visual(part: Part) = Visual(id, rawImageRef, part)

internal class Anchor(val visual: Visual, val layer: GraphicsLayer) {
    var coords: LayoutCoordinates? = null
    var ready = false
    fun pose(): Pose? {
        val c = coords?.takeIf { it.isAttached && ready } ?: return null
        val visible = c.boundsInRoot()
        if (visible.isEmpty || layer.size.width == 0 || layer.size.height == 0) return null
        val origin = c.localToRoot(Offset.Zero)
        val x = c.localToRoot(Offset(c.size.width.toFloat(), 0f)) - origin
        val y = c.localToRoot(Offset(0f, c.size.height.toFloat())) - origin
        val mid = origin + (x+y)/2f
        if (x.getDistance() < 1f || y.getDistance() < 1f || !visible.contains(mid)) return null
        val half = Offset(x.getDistance(), y.getDistance())/2f
        return Pose(Rect(mid-half,mid+half), Math.toDegrees(atan2(x.y,x.x).toDouble()).toFloat())
    }
}

internal class Anchors {
    val items = mutableMapOf<Visual, Anchor>()
    var hidden by mutableStateOf<Visual?>(null)
    var pressed by mutableStateOf<Visual?>(null)
    var scale by mutableFloatStateOf(1f)
    fun clear() {
        hidden = null
        pressed = null
        scale = 1f
    }
}
internal val LocalAnchors = staticCompositionLocalOf<Anchors?> { null }

@Composable
internal fun rememberAnchor(row: R3CatchRecord?, part: Part): Anchor? {
    val registry = LocalAnchors.current ?: return null
    if (row == null || !row.hasValidImage) return null
    val layer = rememberGraphicsLayer()
    val key = row.visual(part)
    val anchor = remember(key, registry) { Anchor(key, layer) }
    DisposableEffect(anchor) {
        registry.items[key] = anchor
        onDispose {
            if (registry.items[key] === anchor) registry.items.remove(key)
            anchor.coords = null
        }
    }
    return anchor
}

@Composable
internal fun Modifier.tracked(anchor: Anchor?): Modifier {
    val registry = LocalAnchors.current ?: return this
    if (anchor == null) return this
    return onGloballyPositioned { anchor.coords = it }.drawWithContent {
        anchor.layer.record { this@drawWithContent.drawContent() }
        if (registry.hidden != anchor.visual) {
            val zoom = if (registry.pressed == anchor.visual) registry.scale else 1f
            scale(zoom, zoom) { drawLayer(anchor.layer) }
        }
    }
}

internal fun DrawScope.drawFlight(image: ImageBitmap, pose: Pose, root: Offset) {
    val r = pose.box.translate(-root)
    if (pose.alpha <= 0f || r.isEmpty) return
    rotate(pose.angle, r.center) {
        clipRect(r.left, r.top, r.right, r.bottom) {
            val k = min(r.width/image.width, r.height/image.height)
            val w = image.width*k
            val h = image.height*k
            drawImage(image, dstOffset = IntOffset((r.center.x-w/2).roundToInt(), (r.center.y-h/2).roundToInt()),
                dstSize = IntSize(w.roundToInt(), h.roundToInt()), alpha = pose.alpha, filterQuality = FilterQuality.Medium)
        }

    }
}

internal fun DrawScope.drawPrint(layer: GraphicsLayer, pose: Pose, root: Offset) {
    val box = pose.box.translate(-root)
    val size = layer.size
    if (pose.alpha <= 0f || box.isEmpty || size.width <= 0 || size.height <= 0) return
    val k = max(box.width/size.width, box.height/size.height)
    rotate(pose.angle, box.center) {
        val canvas = drawContext.canvas
        canvas.saveLayer(box, Paint().apply { alpha = pose.alpha })
        clipRect(box.left, box.top, box.right, box.bottom) {
            translate(box.center.x-size.width*k/2, box.center.y-size.height*k/2) {
                scale(k,k,Offset.Zero) { drawLayer(layer) }
            }
        }
        drawRect(Color.White,box.topLeft,box.size,style=Stroke(2.dp.toPx()))
        canvas.restore()
    }
}
