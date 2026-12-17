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
 * Draws [bitmap] through the plan: source rect = plan crop window, destination = media viewport.
 *  - FULL_BLEED: the crop covers the entire media viewport (cover scale, centred).
 *  - FIT_WITH_FROSTED_BANDS: the crop is contained inside the media viewport (fit scale, centred);
 *    the uncovered band belongs to the backdrop/edges, not to a second crop decision.
 */
internal fun drawAquaGlassPlan(
    canvas: Canvas,
    bitmap: Bitmap,
    plan: AquaGlassRenderPlan,
    density: Float,
) {
    val d = aquaGlassPlanDraw(plan, density) ?: return
    // F02: the plan crop lives in source pixels, the decoded bitmap is the sampled source. Mapping
    // replaces the old "clamp the crop into the bitmap" shortcut, which silently changed the visible
    // region and stretched FULL_BLEED photos whenever decode size != plan source size.
    val mapped = aquaGlassMapCrop(plan, bitmap.width, bitmap.height) ?: return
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
        val fit = minOf(d.dstWidthPx / srcW, d.dstHeightPx / srcH)
        dstW = srcW * fit
        dstH = srcH * fit
        dstLeft = d.dstLeftPx + (d.dstWidthPx - dstW) / 2f
        dstTop = d.dstTopPx + (d.dstHeightPx - dstH) / 2f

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
        if (blurred != null && !blurred.isRecycled) {
            canvas.drawBitmap(blurred, null, coverDst, backdrop)
        } else {
            // last resort on allocation failure: the same photo, cover-scaled, still filtered
            canvas.drawBitmap(bitmap, src, coverDst, backdrop)
        }
        // frost wash: lifts the blurred backdrop toward the glass tone so the seam never reads as a
        // second photo pasted behind the first (kept light — it must not hide a failed blur)
        val wash = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x44EAF6F4
        }
        canvas.drawRect(
            d.dstLeftPx, d.dstTopPx, d.dstLeftPx + d.dstWidthPx, d.dstTopPx + d.dstHeightPx, wash,
        )
        canvas.restore()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { isDither = true }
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
    onDrawn: (AquaGlassPlanDraw) -> Unit = {},
) {
    ComposeCanvas(modifier.fillMaxSize().testTag("aqua-home-hero-photo-plan")) {
        if (bitmap == null || plan == null) return@ComposeCanvas
        aquaGlassPlanDraw(plan, density)?.let(onDrawn)
        drawIntoCanvas { canvas ->
            drawAquaGlassPlan(canvas.nativeCanvas, bitmap, plan, density)
        }
    }
}
