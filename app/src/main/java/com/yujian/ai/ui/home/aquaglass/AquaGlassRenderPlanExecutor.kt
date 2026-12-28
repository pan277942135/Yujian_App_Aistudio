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
    val slot = homePhotoSlot(plan, bitmap.width, bitmap.height, density)
        ?: return AquaGlassPlanDrawResult.Rejected("CROP_MAPPING_FAILED")
    val src = with(slot.src) { Rect(left,top,right,bottom) }
    val viewport=slot.viewport
    val dstLeft=slot.x
    val dstTop=slot.y
    val dstW=slot.width
    val dstH=slot.height
    return drawPlannedPhoto(canvas, bitmap, src, viewport, dstLeft, dstTop, dstW, dstH,
        density, plan.fillMode != AquaGlassPhotoMode.FULL_BLEED.name)
}

internal data class GoldRect(val left:Int,val top:Int,val right:Int,val bottom:Int) {
    val width get()=right-left
    val height get()=bottom-top
}

internal data class HomePhotoSlot(val src:GoldRect,val viewport:androidx.compose.ui.geometry.Rect,
                                 val x:Float,val y:Float,val width:Float,val height:Float) {
    val dst=GoldRect(x.roundToInt(),y.roundToInt(),(x+width).roundToInt(),(y+height).roundToInt())
    fun mapX(px:Float)=dst.left+(px-src.left)*dst.width/src.width
    fun mapY(py:Float)=dst.top+(py-src.top)*dst.height/src.height
}

internal fun homePhotoSlot(plan:AquaGlassRenderPlan,width:Int,height:Int,density:Float):HomePhotoSlot? {
    val d = aquaGlassPlanDraw(plan, density)
        ?: return null
    // F02: the plan crop lives in source pixels, the decoded bitmap is the sampled source. Mapping
    // replaces the old "clamp the crop into the bitmap" shortcut, which silently changed the visible
    // region and stretched FULL_BLEED photos whenever decode size != plan source size.
    val mapped = aquaGlassMapCrop(plan, width, height)
        ?: return null
    val srcW = mapped.width
    val srcH = mapped.height
    val srcLeft = mapped.left
    val srcTop = mapped.top
    val src = GoldRect(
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
        // The full source moves behind the clipped viewport. Preserve the
        // selected offset and uniform scale even for a partially filled slot.
        val sourceScale = plan.scale * density
        dstW = plan.cropWidthPx * sourceScale
        dstH = plan.cropHeightPx * sourceScale
        dstLeft = d.dstLeftPx + (d.dstWidthPx - dstW) / 2f + plan.offsetXDp * density
        dstTop = d.dstTopPx + (d.dstHeightPx - dstH) / 2f + plan.offsetYDp * density
    }
    val viewport = androidx.compose.ui.geometry.Rect(
        d.dstLeftPx, d.dstTopPx, d.dstLeftPx + d.dstWidthPx, d.dstTopPx + d.dstHeightPx,
    )
    if(src.width<=0 || src.height<=0 || dstW<=0f || dstH<=0f) return null
    return HomePhotoSlot(src,viewport,dstLeft,dstTop,dstW,dstH)
}

/** Use the same band material at an interpolated pose and on the receiving card. */
internal fun drawPlannedPhoto(
    canvas: Canvas, bitmap: Bitmap, src: Rect, viewport: androidx.compose.ui.geometry.Rect,
    dstLeft: Float, dstTop: Float, dstW: Float, dstH: Float, density: Float, extend: Boolean,
): AquaGlassPlanDrawResult {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
    return try {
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
        if (extend) {
            // Each gap follows its own adjacent source edge. Never reflect the subject into a band.
            val band = Paint(Paint.DITHER_FLAG or Paint.FILTER_BITMAP_FLAG)
            val right = dstLeft + dstW
            val bottom = dstTop + dstH
            // The outer texels continue the edge. The inner texels sit on
            // the same source coordinates and taper to transparent.
            val marginX = dstW * EDGE_OVERLAP
            val marginY = dstH * EDGE_OVERLAP
            fun fill(vertical: Boolean, far: Boolean, l: Float, t: Float, r: Float, b: Float) {
                val texture = samplePerimeterFrostColors(bitmap, src, vertical, far)
                val matrix = android.graphics.Matrix()
                val bounds = if (vertical) android.graphics.RectF(l, dstTop, r, bottom)
                             else android.graphics.RectF(dstLeft, t, right, b)
                val span = if (vertical) bounds.width() else bounds.height()
                val overlap = if (vertical) marginX else marginY
                val portion = (overlap / span).coerceIn(.01f, .99f)
                val axis = if (vertical) texture.width else texture.height
                // Map the two regions separately: changing gap width in flight must
                // never stretch the inner overlap across the actual photograph.
                val split = if (far) INNER_STEPS.toFloat() else (axis - INNER_STEPS).toFloat()
                val cut = if (far) portion else 1f - portion
                fun drawPart(from: Float, to: Float, start: Float, end: Float) {
                    val dest = android.graphics.RectF(bounds)
                    if (vertical) {
                        dest.left = l + span * start
                        dest.right = l + span * end
                    } else {
                        dest.top = t + span * start
                        dest.bottom = t + span * end
                    }
                    matrix.setRectToRect(
                        if (vertical) android.graphics.RectF(from, 0f, to, texture.height.toFloat())
                        else android.graphics.RectF(0f, from, texture.width.toFloat(), to),
                        dest, android.graphics.Matrix.ScaleToFit.FILL,
                    )
                    val clamp = android.graphics.Shader.TileMode.CLAMP
                    band.shader = android.graphics.BitmapShader(texture, clamp, clamp).apply { setLocalMatrix(matrix) }
                    if (vertical) canvas.drawRect(dest.left, t, dest.right, b, band)
                    else canvas.drawRect(l, dest.top, r, dest.bottom, band)
                }
                drawPart(0f, split, 0f, cut)
                drawPart(split, axis.toFloat(), cut, 1f)
            }
            val saved = canvas.save()
            try {
                canvas.clipRect(viewport.left, viewport.top, viewport.right, viewport.bottom)
                if (dstLeft > viewport.left) fill(true,false,viewport.left,viewport.top,dstLeft+marginX,viewport.bottom)
                if (right < viewport.right) fill(true,true,right-marginX,viewport.top,viewport.right,viewport.bottom)
                if (dstTop > viewport.top) fill(false,false,viewport.left,viewport.top,viewport.right,dstTop+marginY)
                if (bottom < viewport.bottom) fill(false,true,viewport.left,bottom-marginY,viewport.right,viewport.bottom)
            } finally {
                canvas.restoreToCount(saved)
            }
        }
        AquaGlassPlanDrawResult.Success
    } catch (failure: Throwable) {
        AquaGlassPlanDrawResult.Rejected("CANVAS_DRAW_FAILED:${failure.javaClass.simpleName}")
    }
}

private const val EDGE_OVERLAP = .057f
private const val INNER_STEPS = 24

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
    val readDepth = (width * EDGE_OVERLAP).roundToInt().coerceAtLeast(1)
    val x = if (!vertical || !far) src.left else src.right - readDepth
    val y = if (vertical || !far) src.top else src.bottom - readDepth
    val w = if (vertical) readDepth else length
    val h = if (vertical) length else readDepth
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
    val n = minOf(320, length)
    val steps = 48
    // A narrow portrait and a wide landscape require a broader low-pass than
    // small gaps. Derive it from source proportions so the pattern stays locked
    // while the shared photo changes size.
    val nominalAspect = if (vertical) .82f else 1.22f
    val spread = (nominalAspect - width.toFloat() / length)
        .coerceIn(0f, .8f)
    val total = steps + INNER_STEPS
    // A panoramic gap needs broad colour diffusion. Reusing fine details
    // at that scale would drag the edge of a face or fin across the gap.
    // Use the same dimensionless gap share on both axes. Absolute
    // aspect differences exaggerate top/bottom gaps in landscape shots.
    // This only controls texture diffusion, never source crop or placement.
    val gapShare = spread / nominalAspect
    // A landscape image can leave two large bands even below panorama ratios.
    // Diffuse distinct edge pixels before they can form long vertical streaks.
    val panoramic = ((gapShare - .08f) / .28f).coerceIn(0f, 1f)
    val out = IntArray(n * total)
    fun at(row: Int, inset: Int): Int {
        val i = row.coerceIn(0, length - 1)
        val j = if (far) readDepth - 1 - inset else inset
        return pixels[if (vertical) i * readDepth + j else j * length + i]
    }
    // Only the inner transition may see the wider region. Exporting
    // those pixels outside the frame can duplicate a fin or the tip of a tail.
    val depth = (width / 60).coerceIn(1, minOf(readDepth, 32))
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
    // Prefix sums allow the light field to diffuse outwards without pinning
    // isolated objects at the border to an entire row or column.
    val sums = Array(3) { LongArray(length + 1) }
    for (i in 0 until length) {
        var r = 0L
        var g = 0L
        var b = 0L
        for (j in 0 until depth) {
            val c = at(i, j)
            r += c ushr 16 and 255
            g += c ushr 8 and 255
            b += c and 255
        }
        sums[0][i + 1] = sums[0][i] + r
        sums[1][i + 1] = sums[1][i] + g
        sums[2][i + 1] = sums[2][i] + b
    }
    // Measure local texture along the actual boundary. A patch from several
    // rows away can contain a fin or a shoreline even when this row is water.
    // Use one attenuation factor for RGB to avoid coloured speckles.
    fun luma(c: Int) = ((c ushr 16 and 255) + 2 * (c ushr 8 and 255) + (c and 255)) / 4
    for (v in 0 until n) {
        val row = (v + .5f) * length / n
        for (k in 0 until INNER_STEPS) {
            val f = k.toFloat() / (INNER_STEPS - 1)
            val inset = (f * (readDepth - 1)).roundToInt()
            val stride = maxOf(1, length / n)
            val c = at(row.toInt(), inset)
            val a = at(row.toInt() - stride, inset)
            val b = at(row.toInt() + stride, inset)
            fun average(bits: Int) = ((a ushr bits and 255) + 2 * (c ushr bits and 255) +
                (b ushr bits and 255)) / 4
            val col = if (far) INNER_STEPS - 1 - k else steps + k
            out[if (vertical) v * total + col else col * n + v] = android.graphics.Color.argb(
                // The filtering footprint straddles the split when the
                // effective photo boundary falls between two device pixels.
                if (k <= 1) 255 else (255 * (1f - f) * (1f - f)).roundToInt(),
                average(16), average(8), average(0))
        }
        val centreRow = row.toInt()
        val pitch = maxOf(1, length / n)
        var variation = 0
        for (j in -4..3) {
            val start = centreRow + j * pitch
            variation += kotlin.math.abs(luma(at(start, 0)) - luma(at(start + pitch, 0)))
        }
        val texture = .12f + .88f * (variation / 128f).coerceAtMost(1f)
        for (u in 0 until steps) {
            val t = u.toFloat() / (steps - 1)
            val influence = minOf(1f, u / 7f)
            val coarse = field(u, v, 18)
            val fine = field(u, v, 3)
            val grain = noise(u, v)
            // A single expanding box carries both ends of a bright patch
            // out into two distinct rays. Approximate a triangular kernel
            // with nested windows and let small features diffuse early.
            val shift = (coarse * 3f + fine * 1.45f) * influence * (1f - .7f * panoramic)
            val centre = row + shift * (.35f + t) * length / n
            val radius = length * (.014f + spread * spread * .59f) * t * (.65f + .35f * t)
            val wide = length * panoramic * .076f * (1f - 1f / (1f + 36f * t))
            fun light(i: Int, r: Float): Float {
                val start = (centre - r).toInt().coerceIn(0, length - 1)
                val end = (centre + r + 1).toInt().coerceIn(start + 1, length)
                return (sums[i][end] - sums[i][start]).toFloat() / ((end - start) * depth)
            }
            // Return local contrast with small unmirrored fragments from the
            // same narrow strip. No full-photo backdrop or fixed tint.
            val patch = field(u + 31, v + 53, 5)
            val speckle = field(u + 73, v, 2)
            val offset = (.5f + .36f * field(v, u, 6) + .13f * speckle) * influence
            val across = (offset * (depth - 1)).roundToInt()
            val jitter = patch + .32f * speckle + .1f * grain
            val sample = (centre + jitter * influence * length * (.006f + .012f * t)).toInt()
            val stride = maxOf(1, length / n)
            val c0 = at(sample, across)
            val c1 = at(sample + stride, across)
            val c2 = at(sample - stride, across)
            // Carry high-frequency colour differences across the seam without
            // copying whole silhouettes. Decouple the texture from the slow
            // light field so leaves and water do not turn into horizontal strokes.
            val grainRow = (row + (field(u, v, 4) + .28f * grain) *
                length * (.003f + .024f * t) * influence).toInt()
            val grainInset = ((depth - 1) * (.5f + .5f * field(u, v, 2))).roundToInt()
            val grainPixel = at(grainRow, grainInset)
            val lo = (grainRow - 4 * stride).coerceIn(0, length - 1)
            val hi = (grainRow + 4 * stride + 1).coerceIn(lo + 1, length)
            // Isotropic, jittered small patches preserve local changes in light
            // without stretching individual scanlines across the entire gap.
            val textureWeight = texture * influence * (1f - panoramic) * (.62f - .28f * t)
            val along = row + length * influence * (
                (.009f+.028f*t)*field(u+13,v,7) + .012f*field(u,v+11,3) + .003f*grain)
            val inset = ((depth - 1) * (.5f + .5f * field(u + 4, v, 4)) * influence).roundToInt()
            val row0 = along.toInt()
            val adjacent = at(row0,inset)
            val above = at(row0-stride,inset)
            val below = at(row0+stride,inset)
            val gain = texture * influence * .48f * (1f - .94f * panoramic) / (1f + t * (1.8f + spread * 7f))
            val detail = .91f / (1f + 3.7f * t + wide / length * 70f) * (1f - minOf(.96f, spread * t * 2))
            fun channel(i: Int, bits: Int): Int {
                val base = if (panoramic == 0f) light(i, radius) else {
                    val outer = radius * (1f + .6f * panoramic)
                    .22f * light(i, wide + .34f * outer) +
                        .46f * light(i, wide + .75f * outer) +
                        .32f * light(i, wide + 1.35f * outer)
                }
                val near = (2 * (c0 ushr bits and 255) + (c1 ushr bits and 255) +
                    (c2 ushr bits and 255)) * .25f
                val local = (sums[i][hi] - sums[i][lo]).toFloat() / ((hi - lo) * depth)
                val residual = ((grainPixel ushr bits and 255) - local).coerceIn(-32f, 32f)
                val patchColor = ((above ushr bits and 255) + 2*(adjacent ushr bits and 255) +
                    (below ushr bits and 255)) * .25f
                val diffuse = base + (near - base) * detail + residual * gain
                return (diffuse + textureWeight * (patchColor-diffuse)).roundToInt().coerceIn(0,255)
            }
            val col = if (far) u + INNER_STEPS else steps - 1 - u
            out[if (vertical) v * total + col else col * n + v] =
                android.graphics.Color.rgb(channel(0, 16), channel(1, 8), channel(2, 0))
        }
    }
    return Bitmap.createBitmap(out, if (vertical) total else n, if (vertical) n else total,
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
