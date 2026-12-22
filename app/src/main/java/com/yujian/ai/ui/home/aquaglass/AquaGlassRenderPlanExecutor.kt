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
        // Replace cover-scaled blurred photo duplication (which created blurry ghost fins in side
        // bands) with a clean, luminous frosted-aqua glass wash subtly harmonized to the photo edges.
        val (topFrost, bottomFrost) = samplePerimeterFrostColors(bitmap, src)
        val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isDither = true
            shader = android.graphics.LinearGradient(
                viewport.left,
                viewport.top,
                viewport.left,
                viewport.top + viewport.height,
                intArrayOf(topFrost, 0xFFE4F8F7.toInt(), bottomFrost),
                floatArrayOf(0f, 0.52f, 1f),
                android.graphics.Shader.TileMode.CLAMP,
            )
        }
        canvas.save()
        canvas.clipRect(viewport.left, viewport.top, viewport.left + viewport.width, viewport.top + viewport.height)
        canvas.drawRect(
            viewport.left, viewport.top, viewport.left + viewport.width, viewport.top + viewport.height, bandPaint,
        )
        canvas.restore()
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

private fun samplePerimeterFrostColors(bitmap: Bitmap, src: Rect): Pair<Int, Int> {
    val defaultTop = 0xFFF0FCFB.toInt()
    val defaultBottom = 0xFFD4F1EF.toInt()
    if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return defaultTop to defaultBottom
    if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
        return defaultTop to defaultBottom
    }
    return runCatching {
        val x0 = src.left.coerceIn(0, bitmap.width - 1)
        val x1 = (src.right - 1).coerceIn(x0, bitmap.width - 1)
        val y0 = src.top.coerceIn(0, bitmap.height - 1)
        val y1 = (src.bottom - 1).coerceIn(y0, bitmap.height - 1)
        var rSum = 0
        var gSum = 0
        var bSum = 0
        var count = 0
        val xs = intArrayOf(x0, x0 + (x1 - x0) / 3, x0 + (x1 - x0) * 2 / 3, x1)
        val ys = intArrayOf(y0, y0 + (y1 - y0) / 2, y1)
        for (px in xs) {
            for (py in ys) {
                val c = bitmap.getPixel(px, py)
                rSum += (c shr 16) and 0xFF
                gSum += (c shr 8) and 0xFF
                bSum += c and 0xFF
                count++
            }
        }
        if (count == 0) return@runCatching defaultTop to defaultBottom
        val avgR = rSum / count
        val avgG = gSum / count
        val avgB = bSum / count
        fun blendWithFrost(base: Int, tintWeight: Float): Int {
            val br = (base shr 16) and 0xFF
            val bg = (base shr 8) and 0xFF
            val bb = base and 0xFF
            val r = (br * (1f - tintWeight) + avgR * tintWeight).roundToInt().coerceIn(205, 250)
            val g = (bg * (1f - tintWeight) + avgG * tintWeight).roundToInt().coerceIn(230, 254)
            val b = (bb * (1f - tintWeight) + avgB * tintWeight).roundToInt().coerceIn(230, 254)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        blendWithFrost(defaultTop, 0.14f) to blendWithFrost(defaultBottom, 0.18f)
    }.getOrDefault(defaultTop to defaultBottom)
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
