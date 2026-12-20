package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * KF02..KF07 pure 2D renderer. No Orb, no GL, no Glyph: the real photo is the only
 * visual subject, and every mask-driven layer uses the trusted MagicTouch contour.
 */
@Composable
fun FishScanRevealOverlay(
    bitmap: Bitmap,
    stage: FishScanStage,
    stageProgress: Float,
    contour: FishSubjectContourGeometry?,
    roi: Rect,
    speciesName: String?,
    modifier: Modifier = Modifier,
) {
    val image: ImageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val textMeasurer = rememberTextMeasurer()
    val particles = remember(contour, roi) { buildParticles(contour, roi) }

    Canvas(modifier = modifier) {
        val dst = photoDestination(image.width, image.height)
        val fishPath = contour?.let { buildContourPath(it.segments, roi, dst) }
        val restoring = stage == FishScanStage.RESULT_TRANSITION || stage == FishScanStage.RESULT_READY
        val dissolve = when (stage) {
            FishScanStage.BACKGROUND_DISSOLVING -> stageProgress
            FishScanStage.FISH_ISOLATED, FishScanStage.FISH_SETTLING,
            FishScanStage.SPECIES_REVEAL -> 1f
            else -> 0f
        }
        val scan = when (stage) {
            FishScanStage.FISH_SCANNING -> stageProgress
            FishScanStage.FISH_MASK_READY -> 0f
            else -> if (stage.ordinal > FishScanStage.FISH_SCANNING.ordinal) 1f else 0f
        }
        val settle = when (stage) {
            FishScanStage.FISH_SETTLING -> stageProgress
            else -> if (stage.ordinal > FishScanStage.FISH_SETTLING.ordinal) 1f else 0f
        }
        val reveal = when (stage) {
            FishScanStage.SPECIES_REVEAL -> stageProgress
            FishScanStage.RESULT_TRANSITION, FishScanStage.RESULT_READY -> 1f
            else -> 0f
        }
        val bounceScale = 1f + 0.055f * sin(settle * Math.PI.toFloat())

        // Aqua Glass水境 base (only visible once the photo background dissolves).
        drawRect(
            brush = Brush.verticalGradient(
                listOf(Color(0xFFE8FBFA), Color(0xFFD4F3F2), Color(0xFFBFE9EA)),
            ),
        )

        // Background photo: fades out from the inverse-mask region.
        if (restoring) {
            val restoreProgress = when (stage) {
                FishScanStage.RESULT_TRANSITION -> stageProgress
                else -> 1f
            }
            drawImage(
                image = image,
                dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                dstSize = IntSize(dst.width.toInt(), dst.height.toInt()),
                alpha = restoreProgress,
            )
        } else if (fishPath != null && dissolve > 0f) {
            clipPath(fishPath, ClipOp.Difference) {
                drawImage(
                    image = image,
                    dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                    dstSize = IntSize(dst.width.toInt(), dst.height.toInt()),
                    alpha = (1f - dissolve).coerceIn(0f, 1f),
                )
            }
            drawParticles(particles, dissolve, dst)
        } else {
            drawImage(
                image = image,
                dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                dstSize = IntSize(dst.width.toInt(), dst.height.toInt()),
            )
        }

        if (fishPath == null) {
            drawIdentityCaption(textMeasurer, reveal, speciesName, dst)
            return@Canvas
        }

        val fishBounds = fishPath.getBounds()
        val pivot = Offset(fishBounds.center.x, fishBounds.center.y)

        // KF06 暖金光场 sits behind the fish, never over its scales.
        if (reveal > 0f) {
            val glowRadius = (max(fishBounds.width, fishBounds.height) * 0.72f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE7B8).copy(alpha = 0.55f * reveal),
                        Color(0xFFFFD98F).copy(alpha = 0.22f * reveal),
                        Color(0x00FFD98F),
                    ),
                    center = pivot,
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = pivot,
            )
        }

        withTransform({ scale(bounceScale, bounceScale, pivot) }) {
            clipPath(fishPath) {
                drawImage(
                    image = image,
                    dstOffset = IntOffset(dst.left.toInt(), dst.top.toInt()),
                    dstSize = IntSize(dst.width.toInt(), dst.height.toInt()),
                )
                // KF03 柔光扫描：轻薄水光带，随真实 Mask 由下向上推进。
                if (scan in 0f..1f && stage.ordinal in
                    FishScanStage.FISH_MASK_READY.ordinal..FishScanStage.BACKGROUND_DISSOLVING.ordinal
                ) {
                    val bandY = fishBounds.top + fishBounds.height * (1f - scan) - 12.dp.toPx()
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFFFFFFFF).copy(alpha = 0.12f),
                                Color(0xFFFFFFFF).copy(alpha = 0.30f),
                                Color(0xFFFFFFFF).copy(alpha = 0.12f),
                                Color.Transparent,
                            ),
                            startY = bandY - 22.dp.toPx(),
                            endY = bandY + 22.dp.toPx(),
                        ),
                        topLeft = Offset(fishBounds.left, bandY - 22.dp.toPx()),
                        size = Size(fishBounds.width, 44.dp.toPx()),
                    )
                }
            }
            // 轮廓微光：贴合真实 FishPath。
            if (scan > 0f || dissolve > 0f) {
                drawPath(
                    path = fishPath,
                    color = Color(0xFFB9F4F1).copy(alpha = 0.35f * scan.coerceIn(0f, 1f)),
                    style = Stroke(width = 1.2.dp.toPx()),
                )
            }
        }

        if (reveal > 0f) {
            drawSpeciesPill(textMeasurer, reveal, speciesName, fishBounds)
        }
    }
}

/**
 * FIT destination: the whole catch stays inside the frame. Cover-cropping would cut the
 * fish head/tail, which KF05 forbids ("不旋转不漂移不裁切"), so the photo is letterboxed
 * over the Aqua Glass base instead.
 */
private fun DrawScope.photoDestination(imageWidth: Int, imageHeight: Int): Rect {
    if (imageWidth <= 0 || imageHeight <= 0) return Rect(0f, 0f, size.width, size.height)
    val scale = min(size.width / imageWidth.toFloat(), size.height / imageHeight.toFloat())
    val drawW = imageWidth * scale
    val drawH = imageHeight * scale
    val left = (size.width - drawW) / 2f
    val top = (size.height - drawH) / 2f
    return Rect(left, top, left + drawW, top + drawH)
}

/** Contour is normalized to the mask ROI; ROI is normalized to the photo. */
private fun buildContourPath(
    segments: List<com.yujian.ai.ai.subject.FishSubjectContourSegment>,
    roi: Rect,
    dst: Rect,
): Path? {
    if (segments.size < 3) return null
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

private data class DustPoint(val x: Float, val y: Float, val radiusDp: Float, val phase: Float, val drift: Float)

private fun buildParticles(
    contour: FishSubjectContourGeometry?,
    roi: Rect,
): List<DustPoint> {
    val random = java.util.Random((contour?.canonicalMaskContentSha256 ?: "v3").hashCode().toLong())
    return List(96) {
        DustPoint(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radiusDp = 0.6f + random.nextFloat() * 1.3f,
            phase = random.nextFloat(),
            drift = 0.6f + random.nextFloat() * 0.8f,
        )
    }
}

private fun DrawScope.drawParticles(particles: List<DustPoint>, dissolve: Float, dst: Rect) {
    val alpha = (1f - dissolve).coerceIn(0f, 1f) * 0.55f
    if (alpha <= 0f) return
    for (particle in particles) {
        val x = dst.left + (particle.x + 0.012f * sin((dissolve + particle.phase) * 6.28f)) * dst.width
        val y = dst.top + (particle.y - particle.drift * dissolve * 0.05f) * dst.height
        drawCircle(
            color = Color(0xFFE6FBF9).copy(alpha = alpha),
            radius = particle.radiusDp.dp.toPx() * 2f,
            center = Offset(x, y),
        )
    }
}

private fun DrawScope.drawIdentityCaption(
    textMeasurer: TextMeasurer,
    reveal: Float,
    speciesName: String?,
    dst: Rect,
) {
    if (speciesName.isNullOrBlank() || reveal <= 0f) return
    drawSpeciesPill(textMeasurer, reveal, speciesName, dst)
}

private fun DrawScope.drawSpeciesPill(
    textMeasurer: TextMeasurer,
    reveal: Float,
    speciesName: String?,
    fishBounds: Rect,
) {
    if (speciesName.isNullOrBlank() || reveal <= 0f) return
    val alpha = reveal.coerceIn(0f, 1f)
    val fontSize = 30.sp
    val layout = textMeasurer.measure(
        text = speciesName,
        style = TextStyle(fontSize = fontSize, fontWeight = FontWeight.SemiBold, color = Color(0xFF0E4F4C)),
    )
    val pillWidth = layout.size.width + 56.dp.toPx()
    val pillHeight = max(48.dp.toPx(), layout.size.height + 18.dp.toPx())
    val centerX = size.width / 2f
    // KF06: the capsule belongs under the isolated fish, never on top of its scales.
    val pillTop = (fishBounds.bottom + 18.dp.toPx()).coerceIn(
        48.dp.toPx(),
        (size.height - pillHeight - 48.dp.toPx()).coerceAtLeast(48.dp.toPx()),
    )
    val rise = (1f - alpha) * 10.dp.toPx()
    drawRoundRect(
        color = Color(0xFFF7FFFD).copy(alpha = 0.86f * alpha),
        topLeft = Offset(centerX - pillWidth / 2f, pillTop + rise),
        size = Size(pillWidth, pillHeight),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillHeight / 2f, pillHeight / 2f),
    )
    drawRoundRect(
        color = Color(0xFFD9C48A).copy(alpha = 0.55f * alpha),
        topLeft = Offset(centerX - pillWidth / 2f, pillTop + rise),
        size = Size(pillWidth, pillHeight),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillHeight / 2f, pillHeight / 2f),
        style = Stroke(width = 1.dp.toPx()),
    )
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(centerX - layout.size.width / 2f, pillTop + rise + (pillHeight - layout.size.height) / 2f),
        alpha = alpha,
    )
}
