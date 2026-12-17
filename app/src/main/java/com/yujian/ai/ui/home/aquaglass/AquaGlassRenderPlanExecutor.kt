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

        // R3-13e (V06): a contained photo leaves glass uncovered above and below. That band used to
        // read as a solid dark teal stripe — the one thing the contract forbids for a low-coverage
        // catch. The band is now the same photo, cover-scaled and blurred, under a frost wash, so the
        // uncovered area melts into the frame instead of showing a colour block.
        // F05a: the band is a REAL pixel blur of the same photo, not an alpha-mask blur. A
        // BlurMaskFilter only blurs the draw's alpha, so the "blurred" band underneath used to be a
        // hard-edged copy of the photo hidden by a flat wash. The blurred bitmap is generated once
        // per (photo, crop, size) in AquaGlassBandBlurCache and upscaled with filtering.
        val cover = maxOf(d.dstWidthPx / srcW, d.dstHeightPx / srcH)
        val coverW = srcW * cover
        val coverH = srcH * cover
        val coverLeft = d.dstLeftPx + (d.dstWidthPx - coverW) / 2f
        val coverTop = d.dstTopPx + (d.dstHeightPx - coverH) / 2f
        val coverDst = Rect(
            coverLeft.roundToInt(),
            coverTop.roundToInt(),
            (coverLeft + coverW).roundToInt(),
            (coverTop + coverH).roundToInt(),
        )
        val backdrop = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
        canvas.save()
        canvas.clipRect(d.dstLeftPx, d.dstTopPx, d.dstLeftPx + d.dstWidthPx, d.dstTopPx + d.dstHeightPx)
        val blurred = AquaGlassBandBlurCache.obtain(bitmap, src, coverW.roundToInt(), coverH.roundToInt())
        var realBlurDrawn = false
        if (blurred != null && !blurred.isRecycled) {
            canvas.drawBitmap(blurred, null, coverDst, backdrop)
            realBlurDrawn = true
        } else {
            // F04: honest allocation-failure fallback — the same photo, cover-scaled and filtered.
            // We do NOT lay a flat light panel over the band and pretend it is frosted blur; the
            // frost wash below is therefore skipped on this path. The degradation is counted.
            AquaGlassMetrics.recordBandBlurFallback()
            canvas.drawBitmap(bitmap, src, coverDst, backdrop)
        }
        if (realBlurDrawn) {
            // frost wash only lifts a REAL blurred backdrop toward the glass tone so the seam
            // never reads as a second photo pasted behind the first.
            val wash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x44EAF6F4
            }
            canvas.drawRect(
                d.dstLeftPx, d.dstTopPx, d.dstLeftPx + d.dstWidthPx, d.dstTopPx + d.dstHeightPx, wash,
            )
        }
        canvas.restore()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
    var layer = -1
    return try {
        val seam = if (plan.fillMode == AquaGlassPhotoMode.FULL_BLEED.name) 0f else 5f * density
        layer = if (seam > 0f) canvas.saveLayer(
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
            // Fade only the seam into the same-source backdrop; never blur clear subject pixels.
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
            val left = dstLeft
            val top = dstTop
            val right = dstLeft + dstW
            val bottom = dstTop + dstH
            val sx = minOf(seam, dstW / 4f)
            val sy = minOf(seam, dstH / 4f)
            strip(left, top, left + sx, bottom, intArrayOf(0x00FFFFFF, -1), true)
            strip(right - sx, top, right, bottom, intArrayOf(-1, 0x00FFFFFF), true)
            strip(left, top, right, top + sy, intArrayOf(0x00FFFFFF, -1), false)
            strip(left, bottom - sy, right, bottom, intArrayOf(-1, 0x00FFFFFF), false)
            canvas.restoreToCount(layer)
            layer = -1
        }
        AquaGlassPlanDrawResult.Success
    } catch (failure: Throwable) {
        if (layer >= 0) runCatching { canvas.restoreToCount(layer) }
        AquaGlassPlanDrawResult.Rejected("CANVAS_DRAW_FAILED:${failure.javaClass.simpleName}")
    }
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
