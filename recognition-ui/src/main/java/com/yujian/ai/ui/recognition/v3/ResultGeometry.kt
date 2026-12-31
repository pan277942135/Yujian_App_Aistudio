package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.HorizontalAlignmentLine
import androidx.compose.ui.layout.layout

/** Bounds propagate through the measured form, independent of scroll, clipping and IME translation. */
internal enum class ResultEditor {
    METRICS, NOTE;

    val top = HorizontalAlignmentLine(::minOf)
    val bottom = HorizontalAlignmentLine(::maxOf)
}

internal fun Modifier.editorBounds(editor: ResultEditor) = layout { measurable, constraints ->
    val child = measurable.measure(constraints)
    layout(child.width, child.height, mapOf(editor.top to 0, editor.bottom to child.height)) {
        child.place(0, 0)
    }
}

internal object ResultGeometry {
    // The window may already have shrunk. Only its remaining overlap belongs to this surface.
    fun overlap(stable: Int, current: Int, ime: Int): Int =
        (ime - (stable - current).coerceAtLeast(0)).coerceIn(0, current)

    fun lift(top: Int, bottom: Int, visible: Int, safeTop: Int, margin: Int): Int {
        val need = (bottom + margin - visible).coerceAtLeast(0)
        val limit = (top - safeTop - margin).coerceAtLeast(0)
        return minOf(need, limit)
    }

    // When present the measured feedback line already contributes its alignment bounds.
    fun metricBottom(measured: Int, hasFeedback: Boolean, line: Int): Int =
        if (hasFeedback) measured else measured + line

    fun headingOffset(lift: Int, top: Int, headerBottom: Int): Int =
        -minOf(lift, (top - headerBottom).coerceAtLeast(0))

    fun noteViewport(available: Int, protectedTop: Int, margin: Int, padding: Int): Int =
        (available - protectedTop - 2 * (margin + padding)).coerceAtLeast(1)

    fun heroLimit(height: Float, form: Int, minimum: Float, fixed: Boolean): Float =
        (if (fixed) height * (370f / 872f) else height - form).coerceAtLeast(minimum)

    // Do not persist this abbreviated label. Leave a hand-written short name intact.
    fun placeLabel(raw: String): String {
        val full = ResultSurfaceInfoPolicy.locationDisplay(raw)
        if (full.codePointCount(0, full.length) <= 14) return full
        val tail = full.substringAfterLast('区').substringAfterLast('县').trim()
        return tail.takeIf { it.codePointCount(0, it.length) >= 3 } ?: full
    }
}

/** Fit the visible strokes, then map back to the original bitmap (including its transparent rim). */
data class ResultInkGeometry(val width: Int, val height: Int, val strokes: Rect, val baseline: Float) {
    fun destination(slot: Rect): Rect {
        val source = Rect(0f, 0f, width.toFloat(), height.toFloat())
        if (source.isEmpty || slot.isEmpty) return Rect.Zero
        val tight = strokes.intersect(source).takeIf { it.isFinite && !it.isEmpty } ?: source
        val scale = minOf(slot.width / tight.width, slot.height / tight.height)
        val x = slot.left - tight.left * scale
        val y = slot.center.y - tight.center.y * scale
        return Rect(x, y, x + width * scale, y + height * scale)
    }
}
