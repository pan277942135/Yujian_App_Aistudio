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
        val band = Paint(Paint.DITHER_FLAG)
        val right = dstLeft + dstW
        val bottom = dstTop + dstH
        fun fill(vertical: Boolean, far: Boolean, l: Float, t: Float, r: Float, b: Float) {
            val colors = samplePerimeterFrostColors(bitmap, src, vertical, far)
            val clamp = android.graphics.Shader.TileMode.CLAMP
            fun along(samples: IntArray) = android.graphics.LinearGradient(
                dstLeft, dstTop, if (vertical) dstLeft else right, if (vertical) bottom else dstTop,
                samples, null, clamp,
            )
            // Retain detail near the join, then diffuse along the edge toward the outer glass.
            val near = if (vertical) (if (far) l else r) else (if (far) t else b)
            val outer = if (vertical) (if (far) r else l) else (if (far) b else t)
            val fade = android.graphics.LinearGradient(
                if (vertical) near else 0f, if (vertical) 0f else near,
                if (vertical) outer else 0f, if (vertical) 0f else outer,
                android.graphics.Color.TRANSPARENT, android.graphics.Color.BLACK, clamp,
            )
            val diffuse = android.graphics.ComposeShader(
                along(colors.diffuse), fade, android.graphics.PorterDuff.Mode.DST_IN,
            )
            band.shader = android.graphics.ComposeShader(
                along(colors.near), diffuse, android.graphics.PorterDuff.Mode.SRC_OVER,
            )
            canvas.drawRect(l, t, r, b, band)
        }
        val margin = 10f*density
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
        val seam = if (extend) 10f * density else 0f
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

private class FrostRamp(val near: IntArray, val diffuse: IntArray = near)

private class EdgeColors(val generation: Int, val crop: Rect) {
    val bands = arrayOfNulls<FrostRamp>(4)
}

// Draw-thread cache. The values retain neither the photo nor an account/record key.
private val edgeCache = java.util.WeakHashMap<Bitmap, EdgeColors>()

@Synchronized
private fun samplePerimeterFrostColors(bitmap: Bitmap, src: Rect, vertical: Boolean, far: Boolean): FrostRamp {
    if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
        return FrostRamp(intArrayOf(0xffdcf2f1.toInt(),0xffbadedc.toInt()))
    }
    val cache = edgeCache[bitmap]?.takeIf { it.generation == bitmap.generationId && it.crop == src }
        ?: EdgeColors(bitmap.generationId, Rect(src)).also { edgeCache[bitmap] = it }
    val index = (if (vertical) 2 else 0) + (if (far) 1 else 0)
    cache.bands[index]?.let { return it }
    val length = if (vertical) src.height() else src.width()
    val width = if (vertical) src.width() else src.height()
    // Low-pass the perimeter only. No full bitmap readback or second scaled photograph.
    val samples = IntArray(49) { i ->
        var red = 0
        var green = 0
        var blue = 0
        for (j in -4..4) {
            val along = ((i*4+j)*length/192).coerceIn(0,length-1)
            val inset = (kotlin.math.abs(j)*width/128).coerceAtMost(width-1)
            val across = if (far) width-1-inset else inset
            val color = if (vertical) bitmap.getPixel(src.left+across,src.top+along)
                        else bitmap.getPixel(src.left+along,src.top+across)
            red += android.graphics.Color.red(color)
            green += android.graphics.Color.green(color)
            blue += android.graphics.Color.blue(color)
        }
        android.graphics.Color.rgb(red/9, green/9, blue/9)
    }
    val diffuse = IntArray(samples.size) { i ->
        fun channel(shift: Int): Int {
            var sum = 0
            for (j in -10..10) {
                val color = samples[(i+j).coerceIn(samples.indices)]
                sum += (color ushr shift and 255) * (11 - kotlin.math.abs(j))
            }
            return sum / 121
        }
        android.graphics.Color.rgb(channel(16), channel(8), channel(0))
    }
    return FrostRamp(samples, diffuse).also { cache.bands[index] = it }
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
