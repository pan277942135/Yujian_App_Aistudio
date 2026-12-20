package com.yujian.ai.ui.recognition.v3

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min

private val TINT_BASE = Color(0xFFC6DED8)
private val NAME_INK = Color(0xFF0E4F4C)

/**
 * V3.1 renderer (P02/P04/P05/P06/P07/P08).
 *
 * - photo and fish are composited as F + (1-M)B using the real MagicTouch alpha mask, never a
 *   Path-only cut-out, so fins and whiskers keep their own pixels;
 * - the environment loses detail first ([soft]/[flat] Mask-excluded caches + tint), then grains;
 * - the sweep is a true additive local gain clipped to the fish layer, zero outside it;
 * - one 104.5% bounce around the visible-mask centroid, then the name on the same picture.
 */
@Composable
fun FishScanRevealOverlay(
    photo: ImageBitmap,
    assets: FishScanRenderAssets?,
    frame: FishScanFrame,
    speciesName: String?,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val desatSoft = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.72f) }) }
    val desatFlat = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.42f) }) }

    Canvas(modifier = modifier) {
        val dst = photoDestination(photo.width, photo.height)
        if (assets == null) {
            drawImage(
                image = photo,
                dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                dstSize = IntSize(dst.width.toInt(), dst.height.toInt()),
                filterQuality = FilterQuality.Low,
            )
            drawName(textMeasurer, frame, speciesName, dst, null)
            return@Canvas
        }

        val dissolve = frame.dissolve.coerceIn(0f, 1f)
        val transition = frame.transition.coerceIn(0f, 1f)
        val fishPath = rememberPath(assets, dst)

        // 1. Uniform calm base (already the target tint, so no new wave field appears).
        drawRect(color = TINT_BASE)

        // 2. Environment: detail goes first, then contrast, and the layer ends on the calm tint.
        //    Weights are staged so no blurred copy of the catch survives at dissolve = 1.
        val envAlpha = (1f - transition).coerceIn(0f, 1f)
        val wOriginal = (1f - dissolve).coerceIn(0f, 1f)
        val wSoft = (1f - kotlin.math.abs(dissolve - 0.35f) / 0.35f).coerceIn(0f, 1f)
        val wFlat = (1f - kotlin.math.abs(dissolve - 0.70f) / 0.30f).coerceIn(0f, 1f)
        val tintAlpha = smoothStep(0.15f, 1f, dissolve) * 0.94f
        drawPhotoLayer(photo, dst, alpha = wOriginal * envAlpha, filterQuality = FilterQuality.Low)
        if (wSoft > 0f) {
            drawPhotoLayer(assets.softBackground, dst, alpha = wSoft * envAlpha,
                colorFilter = desatSoft, filterQuality = FilterQuality.Low,
            )
        }
        if (wFlat > 0f) {
            drawPhotoLayer(assets.flatBackground, dst, alpha = wFlat * envAlpha,
                colorFilter = desatFlat, filterQuality = FilterQuality.Low,
            )
        }
        if (tintAlpha > 0f) {
            drawRect(color = TINT_BASE.copy(alpha = tintAlpha * envAlpha))
        }
        // V3.1 contract 09: the transition must end on the same frame the Result hero adopts
        // (fish cutout over the calm tint with one name). Re-drawing the whole photo here used to
        // hand the Result route a different first frame, so the bridge is the cutout itself.

        // 3. Grains sit in the environment layer, outside the fish, then vanish at 1100ms.
        if (frame.particleAmount > 0f && transition <= 0f) {
            drawGrains(assets, frame, dst)
        }

        // 4. Warm champagne light only behind the fish (never over its scales).
        if (frame.revealGlow > 0f) {
            val pivot = centroidOnScreen(assets, dst)
            val radius = max(assets.fishBounds.width * dst.width, assets.fishBounds.height * dst.height) * 0.85f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE7C2).copy(alpha = 0.18f * frame.revealGlow),
                        Color(0xFFFFD9A8).copy(alpha = 0.07f * frame.revealGlow),
                        Color(0x00FFD9A8),
                    ),
                    center = pivot,
                    radius = radius,
                ),
                radius = radius,
                center = pivot,
            )
        }

        // 5. Fish layer: real pixels with real alpha, single bounce around the mask centroid.
        val pivot = centroidOnScreen(assets, dst)
        val limit = safeScaleLimit(assets, dst, size)
        val scale = min(frame.fishScale, limit)
        val cutDst = Rect(
            dst.left + assets.cutoutSrcPx.left / assets.photoWidth * dst.width,
            dst.top + assets.cutoutSrcPx.top / assets.photoHeight * dst.height,
            dst.left + assets.cutoutSrcPx.right / assets.photoWidth * dst.width,
            dst.top + assets.cutoutSrcPx.bottom / assets.photoHeight * dst.height,
        )
        withTransform({ if (scale != 1f) scale(scale, scale, pivot) }) {
            drawImage(
                image = assets.fishCutout,
                dstOffset = IntOffset(cutDst.left.toInt(), cutDst.top.toInt()),
                dstSize = IntSize(cutDst.width.toInt(), cutDst.height.toInt()),
                filterQuality = FilterQuality.Low,
            )

            // 6. Weak white reflective sweep: additive local gain inside the real fish only.
            if (frame.sweepGain > 0f && fishPath != null) {
                clipPath(fishPath) {
                    val fishH = assets.fishBounds.height * dst.height
                    val top = dst.top + assets.fishBounds.top * dst.height
                    val bottom = dst.top + assets.fishBounds.bottom * dst.height
                    val centerY = bottom + 0.10f * (bottom - top) -
                        frame.sweepPosition * 1.20f * (bottom - top)
                    // A silver catch is already near the top of the range, so a wide veil only
                    // reads as "the photo got brighter". Two layers instead: a narrow specular
                    // core that saturates to a true strip, inside a soft halo that keeps the
                    // beat from looking like a hard scan bar.
                    val coreHalf = (0.045f * fishH).coerceIn(4.dp.toPx(), 26.dp.toPx())
                    val haloHalf = (0.16f * fishH).coerceIn(coreHalf, 0.28f * fishH)
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color(0x00FFFFFF),
                            0.42f to Color(0x40FFFFFF),
                            0.5f to Color(0xB0FFFFFF),
                            0.58f to Color(0x40FFFFFF),
                            1.0f to Color(0x00FFFFFF),
                            startY = centerY - coreHalf,
                            endY = centerY + coreHalf,
                        ),
                        topLeft = Offset(0f, centerY - coreHalf),
                        size = Size(size.width, coreHalf * 2f),
                        alpha = frame.sweepGain,
                        blendMode = BlendMode.Plus,
                    )
                    drawRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color(0x00FFFFFF),
                            0.5f to Color(0x24FFFFFF),
                            1.0f to Color(0x00FFFFFF),
                            startY = centerY - haloHalf,
                            endY = centerY + haloHalf,
                        ),
                        topLeft = Offset(0f, centerY - haloHalf),
                        size = Size(size.width, haloHalf * 2f),
                        alpha = frame.sweepGain * 0.7f,
                        blendMode = BlendMode.Plus,
                    )
                }
            }
        }

        drawName(textMeasurer, frame, speciesName, dst, assets)
    }
}

private fun smoothStep(edge0: Float, edge1: Float, value: Float): Float {
    if (edge1 <= edge0) return if (value >= edge1) 1f else 0f
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** V3.1 keeps the whole catch inside the viewport; crop changes are forbidden before Result. */
private fun DrawScope.photoDestination(imageWidth: Int, imageHeight: Int): Rect {
    if (imageWidth <= 0 || imageHeight <= 0) return Rect(0f, 0f, size.width, size.height)
    val scale = min(size.width / imageWidth.toFloat(), size.height / imageHeight.toFloat())
    val drawW = imageWidth * scale
    val drawH = imageHeight * scale
    val left = (size.width - drawW) / 2f
    val top = (size.height - drawH) / 2f
    return Rect(left, top, left + drawW, top + drawH)
}

private fun DrawScope.drawPhotoLayer(
    image: ImageBitmap,
    dst: Rect,
    alpha: Float = 1f,
    colorFilter: ColorFilter? = null,
    filterQuality: FilterQuality = FilterQuality.Low,
) {
    if (alpha <= 0f) return
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
        dstSize = IntSize(dst.width.toInt(), dst.height.toInt()),
        alpha = alpha.coerceIn(0f, 1f),
        colorFilter = colorFilter,
        filterQuality = filterQuality,
    )
}

private fun rememberPath(assets: FishScanRenderAssets, dst: Rect): Path? {
    val segments = assets.contour.segments
    if (segments.size < 3) return null
    val roi = assets.roi
    val roiLeft = dst.left + dst.width * roi.left
    val roiTop = dst.top + dst.height * roi.top
    val roiWidth = dst.width * (roi.right - roi.left)
    val roiHeight = dst.height * (roi.bottom - roi.top)
    val path = Path()
    fun px(x: Float) = roiLeft + x * roiWidth
    fun py(y: Float) = roiTop + y * roiHeight
    var started = false
    for (segment in segments) {
        if (!started || segment.beginsContour) {
            path.moveTo(px(segment.startX), py(segment.startY))
            started = true
        }
        path.cubicTo(
            px(segment.control1X), py(segment.control1Y),
            px(segment.control2X), py(segment.control2Y),
            px(segment.endX), py(segment.endY),
        )
    }
    path.close()
    return path.takeIf { it.getBounds().width > 1f && it.getBounds().height > 1f }
}

private fun centroidOnScreen(assets: FishScanRenderAssets, dst: Rect): Offset =
    Offset(dst.left + assets.centroid.x * dst.width, dst.top + assets.centroid.y * dst.height)

/**
 * Largest bounce that still keeps every visible side of the fish inside the viewport. Edge-safe:
 * a fish already touching the frame simply keeps scale 1.0 instead of being cropped.
 */
private fun safeScaleLimit(assets: FishScanRenderAssets, dst: Rect, size: Size): Float {
    val peak = 1.045f
    val bounds = assets.fishBounds
    val centroid = assets.centroid
    val cx = dst.left + centroid.x * dst.width
    val cy = dst.top + centroid.y * dst.height
    val left = dst.left + bounds.left * dst.width
    val right = dst.left + bounds.right * dst.width
    val top = dst.top + bounds.top * dst.height
    val bottom = dst.top + bounds.bottom * dst.height

    // For scale s around (cx, cy): x(s) = cx + (x - cx) * s, so each side bounds s.
    val limits = ArrayList<Float>(4)
    if (cx - left > 1f) limits += cx / (cx - left) else if (left <= 0.5f) limits += 1f
    if (right - cx > 1f) limits += (size.width - cx) / (right - cx) else if (right >= size.width - 0.5f) limits += 1f
    if (cy - top > 1f) limits += cy / (cy - top) else if (top <= 0.5f) limits += 1f
    if (bottom - cy > 1f) limits += (size.height - cy) / (bottom - cy) else if (bottom >= size.height - 0.5f) limits += 1f

    val limit = if (limits.isEmpty()) 1f else limits.min()
    return limit.coerceIn(1f, peak)
}

private fun DrawScope.drawGrains(assets: FishScanRenderAssets, frame: FishScanFrame, dst: Rect) {
    val amount = frame.particleAmount
    if (amount <= 0f) return
    val scatterDp = frame.particleScatter * 10f
    val densityPx = density
    for (grain in assets.grains) {
        val outwardDp = grain.distanceDp + scatterDp * grain.weight
        val nx = grain.nx
        val ny = grain.ny
        // Outward drift in dp on screen, so the scatter distance stays physically 3–10dp.
        val x = dst.left + grain.x * dst.width + nx * outwardDp * densityPx
        val y = dst.top + grain.y * dst.height + ny * outwardDp * densityPx
        if (x < 0f || y < 0f || x > size.width || y > size.height) continue
        val alpha = (amount * (0.65f + 0.35f * grain.weight) * 0.80f).coerceIn(0f, 1f)
        drawCircle(
            // By the time the cloud peaks the plate is already a near-white #C6DED8 field, so a
            // pale grain reads as nothing. Use a deep sea-green instead: it keeps the "debris
            // lifted off the water" reading while staying inside the reveal's own palette.
            color = Color(0xFF2F6E62).copy(alpha = alpha),
            radius = grain.diameterDp / 2f * densityPx * 1.7f,
            center = Offset(x, y),
        )
    }
}

private fun DrawScope.drawName(
    textMeasurer: TextMeasurer,
    frame: FishScanFrame,
    speciesName: String?,
    dst: Rect,
    assets: FishScanRenderAssets?,
) {
    if (!frame.nameVisible) return
    val name = speciesName?.takeIf { it.isNotBlank() } ?: return
    val alpha = frame.nameAlpha.coerceIn(0f, 1f)
    if (alpha <= 0f) return

    var fontSize = 32.sp
    var layout = textMeasurer.measure(
        text = name,
        style = TextStyle(fontSize = fontSize, fontWeight = FontWeight.SemiBold, color = NAME_INK),
    )
    val maxWidth = size.width * 0.8f
    if (layout.size.width > maxWidth) {
        fontSize = 28.sp
        layout = textMeasurer.measure(
            text = name,
            style = TextStyle(fontSize = fontSize, fontWeight = FontWeight.SemiBold, color = NAME_INK),
        )
    }

    val centerX = size.width / 2f
    val textHeight = layout.size.height.toFloat()
    val bounds = assets?.fishBounds
    val fishBottom = if (bounds != null) dst.top + bounds.bottom * dst.height else dst.bottom
    val fishTop = if (bounds != null) dst.top + bounds.top * dst.height else dst.top
    val bottomSafe = size.height - 48.dp.toPx() - textHeight
    val below = fishBottom + 16.dp.toPx()
    val above = fishTop - 16.dp.toPx() - textHeight
    val top = when {
        below <= bottomSafe -> below
        above >= 40.dp.toPx() -> above
        else -> below.coerceAtMost(bottomSafe).coerceAtLeast(40.dp.toPx())
    }
    val rise = (1f - frame.nameEntrance) * 4.dp.toPx()
    val scaled = 0.98f + 0.02f * frame.nameEntrance
    val scaledWidth = layout.size.width * scaled
    val scaledHeight = layout.size.height * scaled
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(centerX - scaledWidth / 2f, top + rise + (scaledHeight - layout.size.height) / 2f),
        alpha = alpha,
    )
}

@Suppress("unused")
private fun DrawScope.debugPill() {
    drawRoundRect(
        color = Color.Transparent,
        size = Size(1f, 1f),
        cornerRadius = CornerRadius(1f, 1f),
    )
}
