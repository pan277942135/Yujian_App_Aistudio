package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import kotlin.math.roundToInt

/**
 * R2-06B: the ONLY production executor of [AquaGlassRenderPlan].
 *
 * HeroCard calls [aquaGlassPlanDraw] to obtain the exact destination rect + crop window produced by
 * `decideAquaGlassPhoto`, then draws the decoded source bitmap through [drawAquaGlassPlan]. The
 * renderer never re-infers a crop, never calls the planner again and never changes the plan: if the
 * plan says `cropLeftPx=12, cropWidthPx=900`, those are the source pixels drawn.
 */
internal data class AquaGlassPlanDraw(
    val dstLeftPx: Float,
    val dstTopPx: Float,
    val dstWidthPx: Float,
    val dstHeightPx: Float,
    val cropLeftPx: Float,
    val cropTopPx: Float,
    val cropWidthPx: Float,
    val cropHeightPx: Float,
    val scale: Float,
)

/**
 * Pure math for the plan draw. Inputs come only from the immutable plan + density.
 * @return null when the plan is unusable (zero media / zero crop) — caller shows the placeholder.
 */
internal fun aquaGlassPlanDraw(plan: AquaGlassRenderPlan, density: Float): AquaGlassPlanDraw? {
    if (plan.mediaWidthDp <= 0f || plan.mediaHeightDp <= 0f || density <= 0f) return null
    if (plan.cropWidthPx <= 0f || plan.cropHeightPx <= 0f) return null
    val dstW = plan.mediaWidthDp * density
    val dstH = plan.mediaHeightDp * density
    val fallbackScale = minOf(dstW / plan.cropWidthPx, dstH / plan.cropHeightPx)
    // plan.scale is dp-per-source-px (unitless at density 1.0) -> convert to device px.
    val scalePx = if (plan.scale > 0f) plan.scale * density else fallbackScale
    return AquaGlassPlanDraw(
        dstLeftPx = plan.mediaLeftDp * density,
        dstTopPx = plan.mediaTopDp * density,
        dstWidthPx = dstW,
        dstHeightPx = dstH,
        cropLeftPx = plan.cropLeftPx,
        cropTopPx = plan.cropTopPx,
        cropWidthPx = plan.cropWidthPx,
        cropHeightPx = plan.cropHeightPx,
        scale = scalePx,
    )
}

/**
 * F03 — explicit draw outcome. The caller may only write a final draw receipt on [Success];
 * every rejection means the plan photo did NOT reach the canvas and an old receipt must stand
 * only for its own older identity (never be renewed for this attempt).
 */
internal sealed interface AquaGlassPlanDrawResult {
    data object Success : AquaGlassPlanDrawResult
    data class Rejected(val reason: String) : AquaGlassPlanDrawResult
}

/**
 * Pure pre-draw validation (no Canvas/Bitmap pixels), so invalid plans/crops and zero-size bitmaps
 * are JVM-testable. Returns null when drawing may proceed.
 */
internal fun aquaGlassDrawBlocker(
    plan: AquaGlassRenderPlan?,
    bitmapWidthPx: Int,
    bitmapHeightPx: Int,
    density: Float,
): AquaGlassPlanDrawResult.Rejected? = when {
    plan == null -> AquaGlassPlanDrawResult.Rejected("NULL_PLAN")
    density <= 0f -> AquaGlassPlanDrawResult.Rejected("BAD_DENSITY")
    bitmapWidthPx <= 0 || bitmapHeightPx <= 0 ->
        AquaGlassPlanDrawResult.Rejected("BITMAP_INVALID_SIZE")
    plan.mediaWidthDp <= 0f || plan.mediaHeightDp <= 0f ->
        AquaGlassPlanDrawResult.Rejected("INVALID_MEDIA_RECT")
    plan.cropWidthPx <= 0f || plan.cropHeightPx <= 0f ->
        AquaGlassPlanDrawResult.Rejected("INVALID_CROP")
    plan.sourceWidthPx <= 0 || plan.sourceHeightPx <= 0 ->
        AquaGlassPlanDrawResult.Rejected("INVALID_SOURCE_SIZE")
    else -> null
}

/**
 * Draws [bitmap] through the plan: source rect = plan crop window, destination = media viewport.
 *  - FULL_BLEED: the crop covers the entire media viewport (cover scale, centred).
 *  - FIT_WITH_FROSTED_BANDS: the full source uses the policy's largest safe scale and translation;
 *    its protected subject box stays in the clear region while the same-photo blur fills any bands.
 *
 * F03: returns [AquaGlassPlanDrawResult] instead of Unit. Early returns and canvas exceptions are
 * explicit rejections; only a completed draw returns [AquaGlassPlanDrawResult.Success].
 */
internal fun drawAquaGlassPlan(
    canvas: Canvas,
    bitmap: Bitmap,
    plan: AquaGlassRenderPlan,
    density: Float,
): AquaGlassPlanDrawResult {
    aquaGlassDrawBlocker(plan, bitmap.width, bitmap.height, density)?.let { return it }
    if (bitmap.isRecycled) return AquaGlassPlanDrawResult.Rejected("BITMAP_RECYCLED")
    val d = aquaGlassPlanDraw(plan, density)
        ?: return AquaGlassPlanDrawResult.Rejected("PLAN_DRAW_MATH_UNAVAILABLE")
    // F02: the plan crop lives in source pixels, the decoded bitmap is the sampled source. Mapping
    // replaces the old "clamp the crop into the bitmap" shortcut, which silently changed the visible
    // region and stretched FULL_BLEED photos whenever decode size != plan source size.
    val mapped = aquaGlassMapCrop(plan, bitmap.width, bitmap.height)
        ?: return AquaGlassPlanDrawResult.Rejected("CROP_MAPPING_FAILED")
    val srcW = mapped.width
    val srcH = mapped.height
    val srcLeft = mapped.left
    val srcTop = mapped.top
    val src = Rect(
        srcLeft.roundToInt(),
        srcTop.roundToInt(),
        (srcLeft + srcW).roundToInt(),
        (srcTop + srcH).roundToInt(),
    )
    val dstLeft: Float
    val dstTop: Float
    val dstW: Float
    val dstH: Float
    if (plan.fillMode == AquaGlassPhotoMode.FULL_BLEED.name) {
        dstLeft = d.dstLeftPx
        dstTop = d.dstTopPx
        dstW = d.dstWidthPx
        dstH = d.dstHeightPx
    } else {
        // The crop here is the FULL source (a rejected fill never inherits the fill crop), so the
        // whole fish is present. The plan carries the largest scale and translation that keep its
        // complete trusted box inside the media window and above the actual wave boundary.
        // The policy has already chosen a safe intermediate scale. Use its source-space matrix
        // directly; the sampled bitmap size must not trigger a second FIT decision.
        val sourceScale = plan.scale * density
        dstW = plan.cropWidthPx * sourceScale
        dstH = plan.cropHeightPx * sourceScale
        dstLeft = d.dstLeftPx + (d.dstWidthPx - dstW) / 2f + plan.offsetXDp * density
        dstTop = d.dstTopPx + (d.dstHeightPx - dstH) / 2f + plan.offsetYDp * density
    }
    val viewport = androidx.compose.ui.geometry.Rect(
        d.dstLeftPx, d.dstTopPx, d.dstLeftPx + d.dstWidthPx, d.dstTopPx + d.dstHeightPx,
    )
    return drawPlannedPhoto(canvas, bitmap, src, viewport, dstLeft, dstTop, dstW, dstH,
        density, plan.fillMode != AquaGlassPhotoMode.FULL_BLEED.name)
}

/** Use the same band material at an interpolated pose and on the receiving card. */
internal fun drawPlannedPhoto(
    canvas: Canvas, bitmap: Bitmap, src: Rect, viewport: androidx.compose.ui.geometry.Rect,
    dstLeft: Float, dstTop: Float, dstW: Float, dstH: Float, density: Float, extend: Boolean,
): AquaGlassPlanDrawResult {
    if (extend) {
        // Each gap follows its own adjacent source edge. Never reflect the subject into a band.
        val band = Paint(Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
        val right = dstLeft + dstW
        val bottom = dstTop + dstH
        val margin = 4f * density
        fun fill(vertical: Boolean, far: Boolean, l: Float, t: Float, r: Float, b: Float) {
            val texture = samplePerimeterFrostColors(bitmap, src, vertical, far)
            val matrix = android.graphics.Matrix()
            val bounds = if (vertical) android.graphics.RectF(l, dstTop, r, bottom)
                         else android.graphics.RectF(dstLeft, t, right, b)
            matrix.setRectToRect(
                android.graphics.RectF(0f, 0f, texture.width.toFloat(), texture.height.toFloat()),
                bounds, android.graphics.Matrix.ScaleToFit.FILL,
            )
            val clamp = android.graphics.Shader.TileMode.CLAMP
            band.shader = android.graphics.BitmapShader(texture, clamp, clamp).apply { setLocalMatrix(matrix) }
            canvas.drawRect(l, t, r, b, band)
        }
        val saved = canvas.save()
        try {
            canvas.clipRect(viewport.left, viewport.top, viewport.right, viewport.bottom)
            if (dstLeft > viewport.left) fill(true,false,viewport.left,viewport.top,dstLeft+margin,viewport.bottom)
            if (right < viewport.right) fill(true,true,right-margin,viewport.top,viewport.right,viewport.bottom)
            if (dstTop > viewport.top) fill(false,false,viewport.left,viewport.top,viewport.right,dstTop+margin)
            if (bottom < viewport.bottom) fill(false,true,viewport.left,bottom-margin,viewport.right,viewport.bottom)
        } finally {
            canvas.restoreToCount(saved)
        }
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
    var layer = -1
    return try {
        val seam = if (extend) 4f * density else 0f
        val left = dstLeft
        val top = dstTop
        val right = dstLeft + dstW
        val bottom = dstTop + dstH
        val featherLeft = seam > 0f && left > viewport.left + 1.5f
        val featherRight = seam > 0f && right < viewport.left + viewport.width - 1.5f
        val featherTop = seam > 0f && top > viewport.top + 1.5f
        val featherBottom = seam > 0f && bottom < viewport.top + viewport.height - 1.5f
        val needsFeather = featherLeft || featherRight || featherTop || featherBottom
        layer = if (needsFeather) canvas.saveLayer(
            dstLeft, dstTop, dstLeft + dstW, dstTop + dstH, null,
        ) else -1
        canvas.drawBitmap(
            bitmap,
            src,
            Rect(
                dstLeft.roundToInt(),
                dstTop.roundToInt(),
                (dstLeft + dstW).roundToInt(),
                (dstTop + dstH).roundToInt(),
            ),
            paint,
        )
        if (layer >= 0) {
            // Feather only genuine interior edges where the photo stops short of the viewport.
            val fade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
            }
            fun strip(x0: Float, y0: Float, x1: Float, y1: Float, colors: IntArray, horizontal: Boolean) {
                fade.shader = android.graphics.LinearGradient(
                    x0, y0, if (horizontal) x1 else x0, if (horizontal) y0 else y1,
                    colors, null, android.graphics.Shader.TileMode.CLAMP,
                )
                canvas.drawRect(x0, y0, x1, y1, fade)
            }
            val sx = minOf(seam, dstW / 4f)
            val sy = minOf(seam, dstH / 4f)
            if (featherLeft) strip(left, top, left + sx, bottom, intArrayOf(0x00FFFFFF, -1), true)
            if (featherRight) strip(right - sx, top, right, bottom, intArrayOf(-1, 0x00FFFFFF), true)
            if (featherTop) strip(left, top, right, top + sy, intArrayOf(0x00FFFFFF, -1), false)
            if (featherBottom) strip(left, bottom - sy, right, bottom, intArrayOf(-1, 0x00FFFFFF), false)
            canvas.restoreToCount(layer)
            layer = -1
        }
        AquaGlassPlanDrawResult.Success
    } catch (failure: Throwable) {
        if (layer >= 0) runCatching { canvas.restoreToCount(layer) }
        AquaGlassPlanDrawResult.Rejected("CANVAS_DRAW_FAILED:${failure.javaClass.simpleName}")
    }
}

private class EdgeColors(val generation: Int, val crop: Rect) {
    val bands = arrayOfNulls<Bitmap>(4)
}

// Values only hold small derived strips, never the source or an account identifier.
private val edgeCache = java.util.WeakHashMap<Bitmap, EdgeColors>()

/** Continue the light field at a photo edge. Sample a narrow perimeter only, so no
 * scaled or reflected copy of a person, tail or fin can appear across the gap. */
@Synchronized
private fun samplePerimeterFrostColors(bitmap: Bitmap, src: Rect, vertical: Boolean, far: Boolean): Bitmap {
    val cache = edgeCache[bitmap]?.takeIf { it.generation == bitmap.generationId && it.crop == src }
        ?: EdgeColors(bitmap.generationId, Rect(src)).also { edgeCache[bitmap] = it }
    val index = (if (vertical) 2 else 0) + (if (far) 1 else 0)
    cache.bands[index]?.let { return it }
    val length = if (vertical) src.height() else src.width()
    val width = if (vertical) src.width() else src.height()
    val depth = (width / 42).coerceIn(1, 32)
    val x = if (!vertical || !far) src.left else src.right - depth
    val y = if (vertical || !far) src.top else src.bottom - depth
    val w = if (vertical) depth else length
    val h = if (vertical) length else depth
    val pixels = IntArray(w * h)
    if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
        val strip = Bitmap.createBitmap(bitmap, x, y, w, h)
        val readable = checkNotNull(strip.copy(Bitmap.Config.ARGB_8888, false))
        readable.getPixels(pixels, 0, w, 0, 0, w, h)
        readable.recycle()
        if (strip !== bitmap) strip.recycle()
    } else {
        bitmap.getPixels(pixels, 0, w, x, y, w, h)
    }
    // The seam follows the source scanline. Further out, vary the neighbourhood
    // continuously in both dimensions instead of stretching a single colour column.
    val n = minOf(384, length)
    val steps = 80
    // A narrow portrait and a wide landscape require a broader low-pass than
    // small gaps. Derive it from source proportions so the pattern stays locked
    // while the shared photo changes size.
    val spread = ((if (vertical) .82f else 1.22f) - width.toFloat() / length)
        .coerceIn(0f, .8f)
    val out = IntArray(n * steps)
    fun at(row: Int, inset: Int): Int {
        val i = row.coerceIn(0, length - 1)
        val j = if (far) depth - 1 - inset else inset
        return pixels[if (vertical) i * depth + j else j * length + i]
    }
    // Interpolate neighbouring patches in source order. Use the same deterministic
    // offsets on every frame and on both endpoints, including after a cold decode.
    fun noise(i: Int, j: Int): Float {
        var h = i * 374761393 + j * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 65535) / 32767.5f - 1f
    }
    fun field(i: Int, j: Int, size: Int): Float {
        val u = i / size
        val v = j / size
        val a = i % size / size.toFloat()
        val b = j % size / size.toFloat()
        val upper = noise(u, v) * (1f - a) + noise(u + 1, v) * a
        val lower = noise(u, v + 1) * (1f - a) + noise(u + 1, v + 1) * a
        return upper + (lower - upper) * b
    }
    for (v in 0 until n) {
        val row = (v + .5f) * length / n
        for (u in 0 until steps) {
            val t = u.toFloat() / (steps - 1)
            val influence = minOf(1f, u / 9f)
            val coarse = field(u, v, 14)
            val fine = field(u, v, 3)
            val grain = noise(u, v)
            // Keep the horizon stable. Mix a wider range of original rows as
            // distance increases, rather than displacing the horizon itself.
            val shift = (coarse * 2.8f + fine * 1.35f + grain * .34f) * (.45f + t)
            val centre = row + shift * influence * length / n
            val radius = length / n.toFloat() * (.45f + 3.4f * t + .8f * influence)
            val offset = (.5f + .25f * field(v, u, 5) + .09f * grain) * influence
            var r = 0
            var g = 0
            var b = 0
            for (k in -4..4) {
                val along = (centre + k * radius * .31f).toInt()
                val across = ((depth - 1) * (offset + .06f * k * influence).coerceIn(0f, 1f)).roundToInt()
                val c = at(along, across)
                r += c ushr 16 and 255
                g += c ushr 8 and 255
                b += c and 255
            }
            val soft = (t * (spread - .27f) * 5f).coerceIn(0f, 1f)
            if (soft > 0f) {
                val extent = length * (.035f + .26f * t) * spread
                var sr = 0
                var sg = 0
                var sb = 0
                for (j in -10..10) {
                    val c = at((centre + j * extent / 10f).toInt(), depth / 2)
                    sr += c ushr 16 and 255
                    sg += c ushr 8 and 255
                    sb += c and 255
                }
                r += ((sr * (9f / 21f) - r) * soft).roundToInt()
                g += ((sg * (9f / 21f) - g) * soft).roundToInt()
                b += ((sb * (9f / 21f) - b) * soft).roundToInt()
            }
            val col = if (far) u else steps - 1 - u
            out[if (vertical) v * steps + col else col * n + v] =
                android.graphics.Color.rgb(r / 9, g / 9, b / 9)
        }
    }
    return Bitmap.createBitmap(out, if (vertical) steps else n, if (vertical) n else steps,
        Bitmap.Config.ARGB_8888).also { cache.bands[index] = it }
}

/**
 * Compose entry: draws the decoded source bitmap through the immutable plan. Used by HeroCard
 * when a plan exists (`decision?.renderPlan != null`); it NEVER calls the crop planner.
 */
@Composable
internal fun AquaGlassPlanPhoto(
    bitmap: Bitmap?,
    plan: AquaGlassRenderPlan?,
    density: Float,
    modifier: Modifier = Modifier,
    onResult: (AquaGlassPlanDrawResult) -> Unit = {},
) {
    ComposeCanvas(modifier.fillMaxSize().testTag("aqua-home-hero-photo-plan")) {
        if (bitmap == null || plan == null) {
            onResult(AquaGlassPlanDrawResult.Rejected("NULL_INPUT"))
            return@ComposeCanvas
        }
        // The callback fires with the REAL draw result only (F03): geometry math succeeding is not
        // enough to claim that pixels reached the canvas.
        var result: AquaGlassPlanDrawResult? = null
        drawIntoCanvas { canvas ->
            result = drawAquaGlassPlan(canvas.nativeCanvas, bitmap, plan, density)
        }
        onResult(result ?: AquaGlassPlanDrawResult.Rejected("NO_DRAW_CALLBACK"))
    }
}
