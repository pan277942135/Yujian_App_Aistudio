package com.yujian.ai.ui.recorddetail

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.dp
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan

// The regular shared photo painter extends individual edges. Detail composites a single
// low-frequency copy of the full visible photograph instead, for both local and remote sources.
internal fun DrawScope.drawDetailPhoto(bitmap: Bitmap, image: Rect): Boolean {
    if (bitmap.isRecycled || image.isEmpty || !image.isFinite) return false
    drawContext.canvas.nativeCanvas.drawBitmap(bitmap, null,
        RectF(image.left, image.top, image.right, image.bottom), Paint(Paint.FILTER_BITMAP_FLAG))
    return true
}

@Composable
internal fun Modifier.detailPhoto(plan: PhotoDisplayPlan?): Modifier {
    if (plan == null || plan.immersive != null) return this
    val source = rememberGraphicsLayer()
    val soft = rememberGraphicsLayer()
    val clear = rememberGraphicsLayer()
    return drawWithContent {
        val frame = Rect(Offset.Zero, size)
        val window = plan.mapSourceNormToHero(Rect(
            plan.sourceCropRect.left / plan.uprightWidthPx, plan.sourceCropRect.top / plan.uprightHeightPx,
            plan.sourceCropRect.right / plan.uprightWidthPx, plan.sourceCropRect.bottom / plan.uprightHeightPx,
        )).intersect(frame)
        if (window.isEmpty) {
            drawContent()
            return@drawWithContent
        }
        // CanvasDrawScope is reused by record(). Never read density via that mutable
        // scope from a nested layer (its draw params can point back to itself).
        val frozen = androidx.compose.ui.unit.Density(density, fontScale)
        val direction = layoutDirection
        val pixels = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
        val fade = minOf(24.dp.toPx(), window.minDimension * .09f)
        source.record { this@drawWithContent.drawContent() }
        val factor = 1.15f * maxOf(size.width / window.width, size.height / window.height)
        // Render the diffuse background separately at low resolution. A portrait in a
        // wide frame needs more diffusion to avoid a second readable outline.
        val shrink = 8f
        val low = androidx.compose.ui.unit.IntSize((size.width / shrink).toInt().coerceAtLeast(1),
            (size.height / shrink).toInt().coerceAtLeast(1))
        val sx = size.width / low.width
        val sy = size.height / low.height
        val radius = maxOf(13.dp.toPx(), size.minDimension * ((factor - 1.15f) * .23f).coerceIn(0f, .19f))
        val origin = center - window.center * factor
        soft.alpha = 1f
        soft.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        soft.colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(.94f) })
        if (Build.VERSION.SDK_INT >= 31) soft.renderEffect = BlurEffect(radius / sx, radius / sy, TileMode.Clamp)
        soft.record(frozen, direction, low) {
            withTransform({
                scale(1f / sx, 1f / sy, Offset.Zero)
                translate(origin.x, origin.y)
                scale(factor, factor, Offset.Zero)
            }) { drawLayer(source) }
        }
        withTransform({ scale(sx, sy, Offset.Zero) }) { drawLayer(soft) }
        if (Build.VERSION.SDK_INT < 31) {
            // Older hardware lacks RenderEffect. Average offset samples of the same scaled source.
            var samples = 0
            for (i in -2..2) for (j in -2..2) {
                soft.alpha = 1f / (++samples + 1)
                withTransform({ translate(i * radius / 2, j * radius / 2); scale(sx, sy, Offset.Zero) }) { drawLayer(soft) }
            }
        }
        clear.compositingStrategy = androidx.compose.ui.graphics.layer.CompositingStrategy.Offscreen
        clear.record(frozen, direction, pixels) {
            drawLayer(source)
            fun edge(a: Offset, b: Offset) = drawRect(
                Brush.linearGradient(listOf(Color.Transparent, Color.Black), a, b), blendMode = BlendMode.DstIn)
            if (window.top > 0) edge(window.topLeft, window.topLeft + Offset(0f, fade))
            if (window.bottom < size.height) edge(window.bottomRight, window.bottomRight - Offset(0f, fade))
            if (window.left > 0) edge(window.topLeft, window.topLeft + Offset(fade, 0f))
            if (window.right < size.width) edge(window.bottomRight, window.bottomRight - Offset(fade, 0f))
        }
        drawLayer(clear)
    }
}
