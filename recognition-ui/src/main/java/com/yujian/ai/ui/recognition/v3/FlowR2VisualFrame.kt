package com.yujian.ai.ui.recognition.v3

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.roundToInt

/** Coordinates are in window pixels, including the current overlay transform. */
data class FlowR2VisualFrame(
    val photoIdentity: String, val photoVersion: Long, val epoch: Long,
    val ink: Rect, val baseline: Float, val safe: Rect, val density: Float,
    val overlayOwnsInk: Boolean,
) {
    /** Project the measured alpha envelope, including any transparent padding in the asset.
     * [destination] is the very same destination passed to the native ink painter, in window px.
     * A cropped bitmap edge is not a typographic baseline. Supply the original font baseline.
     */
    fun project(source: Rect, strokes: Rect, sourceBaseline: Float, destination: Rect): FlowR2VisualFrame? {
        if (!source.isFinite || source.isEmpty || !strokes.isFinite || strokes.isEmpty ||
            !sourceBaseline.isFinite() || destination.isEmpty || !destination.isFinite) return null
        val visible = source.intersect(strokes)
        if (visible.isEmpty) return null
        fun x(a: Float) = destination.left + (a - source.left) / source.width * destination.width
        fun y(a: Float) = destination.top + (a - source.top) / source.height * destination.height
        return copy(ink = Rect(x(visible.left), y(visible.top), x(visible.right), y(visible.bottom)),
            baseline = y(sourceBaseline))
    }

    fun matches(fields: ResultFields, scale: Float) =
        photoIdentity == fields.photoIdentity && photoVersion == fields.photoVersion &&
            density == scale && safe.isFinite && !safe.isEmpty && ink.isFinite && baseline.isFinite()
}

data class FlowR2VisualField(
    val id: String, val bounds: Rect, val baseline: Float?, val alpha: Float, val epoch: Long,
)

/** Keep the authored row curve. Only ink crossing this particular run can attenuate it. */
object FlowR2VisualClearance {
    fun fit(room: Float, measured: Float): Float =
        if (measured > 0f) ((room - 2f) / measured).coerceIn(.1f, 1f) else 1f

    fun opacity(field: Rect, ink: Rect, density: Float): Float {
        if (!field.isFinite || !ink.isFinite || density <= 0f || !density.isFinite()) return 0f
        if (ink.isEmpty) return 1f
        val gap = maxOf(maxOf(field.left - ink.right, ink.left - field.right),
            maxOf(field.top - ink.bottom, ink.top - field.bottom))
        return FishScanHandoffTrack.ease(density, 8f * density, gap)
    }

    // Conservative envelope for older hosts without a tight glyph measurement.
    internal fun envelope(h: Float, view: Rect, slot: Rect): Rect {
        if (slot.isEmpty || view.isEmpty) return view
        val unit = minOf(view.width / 420f, view.height / 935f)
        val p = FishScanHandoffTrack.ease(0f, FishScanHandoffTrack.toTrackMs(465f), h)
        fun mix(start: Float, end: Float) = start + p * (end - start)
        val x = view.left + view.width * SharedShutterAnchor.centerNormX
        val y = view.top + view.height * SharedShutterAnchor.centerNormY
        return Rect(mix(x - 125f * unit, slot.left), mix(y - 86f * unit, slot.top),
            mix(x + 125f * unit, slot.right), mix(y + 86f * unit, slot.bottom))
    }
}

internal class FlowR2VisualLayout {
    var viewport: LayoutCoordinates? = null
    var title: LayoutCoordinates? = null
}

private fun LayoutCoordinates.windowBox() =
    Rect(localToWindow(Offset.Zero), localToWindow(Offset(size.width.toFloat(), size.height.toFloat())))

@Composable
internal fun Modifier.visualField(
    id: String, h: Float, track: Pair<Float, Float>?, layout: FlowR2VisualLayout,
    frame: FlowR2VisualFrame?, report: ((FlowR2VisualField) -> Unit)?,
    selectionTitle: (() -> LayoutCoordinates?)? = null,
): Modifier {
    if (report == null && selectionTitle == null && (track == null || (frame == null && h >= 440f))) return this
    val densityPx = androidx.compose.ui.platform.LocalDensity.current.density
    val node = remember(id) { object { var coordinates: LayoutCoordinates? = null } }
    fun sample(c: LayoutCoordinates): Float {
        val box = c.windowBox()
        val ink = when {
            track == null -> Rect.Zero
            selectionTitle != null -> selectionTitle()?.takeIf { it.isAttached }?.windowBox()
                ?.takeUnless { it.isEmpty } ?: return 0f
            frame != null -> if (frame.overlayOwnsInk) frame.ink.intersect(frame.safe) else Rect.Zero
            h >= 440f -> Rect.Zero
            else -> {
                val view = layout.viewport?.takeIf { it.isAttached } ?: return 0f
                val slot = layout.title?.takeIf { it.isAttached } ?: return 0f
                FlowR2VisualClearance.envelope(h, view.windowBox(), slot.windowBox())
            }
        }
        val attenuation = FlowR2VisualClearance.opacity(box, ink, frame?.density ?: densityPx)
        if (report != null) {
            val baseline = if (id == "title") frame?.baseline else
                c[FirstBaseline].takeIf { it >= 0 }?.let { box.top + it }
            val alpha = if (id == "title" && frame?.overlayOwnsInk == true) 0f else
                track?.let { FishScanHandoffTrack.ease(it, h) } ?: 1f
            report(FlowR2VisualField(id, box, baseline, attenuation * alpha, frame?.epoch ?: -1L))
        }
        return attenuation
    }
    return onGloballyPositioned {
        node.coordinates = it
        if (h <= 0f && report != null) sample(it)
    }.drawWithContent {
        val c = node.coordinates
        val a = if (c != null && c.isAttached) sample(c) else if (track == null || (selectionTitle == null && h >= 440f)) 1f else 0f
        if (a >= 1f) drawContent()
        else if (a > 0f) drawIntoCanvas { canvas ->
            val native = canvas.nativeCanvas
            val layer = native.saveLayerAlpha(0f, 0f, size.width, size.height, (a * 255).roundToInt())
            try { drawContent() } finally { native.restoreToCount(layer) }
        }
    }
}
