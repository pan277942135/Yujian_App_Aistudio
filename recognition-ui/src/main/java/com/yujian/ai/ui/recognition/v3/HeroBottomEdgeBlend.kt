package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.exifinterface.media.ExifInterface
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.PhotoExifOrientation
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 2D local subject protection contract for Result A and Detail A static water fusion.
 *
 * Ensures real fish mask pixels (head, body, tail, fins) stay strictly opaque (`alpha = 255`)
 * across the entire `WaterTextureAnchor` fusion band while the surrounding water/photo environment
 * dissolves progressively into the underlying static `r205_raised` water-fold backdrop.
 */
sealed class HeroSubjectProtection {
    abstract val hasTrustedProtection: Boolean

    data class MasterMaskBitmap(
        val bitmap: Bitmap,
        val dstRectHeroPx: Rect,
        val safetyCollarPx: Float,
    ) : HeroSubjectProtection() {
        override val hasTrustedProtection: Boolean get() = true
    }

    data class ContourMaskPath(
        val segmentsNorm: FloatArray,
        val imageDrawRectHeroPx: Rect,
        val safetyCollarPx: Float,
    ) : HeroSubjectProtection() {
        override val hasTrustedProtection: Boolean get() = true

        /** Flattens normalized cubic Bézier segments into Hero-space polygon `[x0,y0, x1,y1, ...]`. */
        fun flattenToPolygonHeroPx(subdivisionsPerSegment: Int = 8): FloatArray {
            val segs = segmentsNorm.size / 8
            if (segs <= 0) return FloatArray(0)
            val steps = subdivisionsPerSegment.coerceIn(2, 24)
            val out = FloatArray(segs * steps * 2)
            val ox = imageDrawRectHeroPx.left
            val oy = imageDrawRectHeroPx.top
            val sx = imageDrawRectHeroPx.width
            val sy = imageDrawRectHeroPx.height
            var k = 0
            for (i in 0 until segs) {
                val o = i * 8
                val x0 = ox + segmentsNorm[o] * sx
                val y0 = oy + segmentsNorm[o + 1] * sy
                val x1 = ox + segmentsNorm[o + 2] * sx
                val y1 = oy + segmentsNorm[o + 3] * sy
                val x2 = ox + segmentsNorm[o + 4] * sx
                val y2 = oy + segmentsNorm[o + 5] * sy
                val x3 = ox + segmentsNorm[o + 6] * sx
                val y3 = oy + segmentsNorm[o + 7] * sy
                for (step in 1..steps) {
                    val t = step.toFloat() / steps.toFloat()
                    val omt = 1f - t
                    val b0 = omt * omt * omt
                    val b1 = 3f * omt * omt * t
                    val b2 = 3f * omt * t * t
                    val b3 = t * t * t
                    out[k++] = b0 * x0 + b1 * x1 + b2 * x2 + b3 * x3
                    out[k++] = b0 * y0 + b1 * y1 + b2 * y2 + b3 * y3
                }
            }
            return out
        }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ContourMaskPath) return false
            return segmentsNorm.contentEquals(other.segmentsNorm) &&
                imageDrawRectHeroPx == other.imageDrawRectHeroPx &&
                safetyCollarPx == other.safetyCollarPx
        }

        override fun hashCode(): Int {
            var r = segmentsNorm.contentHashCode()
            r = 31 * r + imageDrawRectHeroPx.hashCode()
            r = 31 * r + safetyCollarPx.hashCode()
            return r
        }
    }

    data class TrustedBBoxes(
        val rectsHeroPx: List<Rect>,
        val collarPx: Float,
    ) : HeroSubjectProtection() {
        override val hasTrustedProtection: Boolean get() = rectsHeroPx.isNotEmpty()
    }

    data object None : HeroSubjectProtection() {
        override val hasTrustedProtection: Boolean get() = false
    }

    companion object {
        fun resolve(
            heroWidthPx: Float,
            heroHeightPx: Float,
            imageDrawRectHeroPx: Rect?,
            master: RealmMaster? = null,
            pathBytes: ByteArray? = null,
            contour: FishSubjectContourGeometry? = null,
            protectedSubject: ProtectedSubjectGeometry? = null,
            exifOrientation: Int = ExifInterface.ORIENTATION_NORMAL,
        ): HeroSubjectProtection {
            if (heroWidthPx <= 1f || heroHeightPx <= 1f || imageDrawRectHeroPx == null ||
                imageDrawRectHeroPx.width <= 1f || imageDrawRectHeroPx.height <= 1f
            ) {
                return None
            }
            val maskCollar = (heroWidthPx * 0.012f).coerceIn(3f, 12f)

            // 1. Real raster cutout mask (Debug RealmMaster when active).
            if (master != null && !master.raw.isRecycled && master.spec.photo.width > 1f) {
                val scale = imageDrawRectHeroPx.width / master.spec.photo.width.coerceAtLeast(1e-3f)
                val offset = imageDrawRectHeroPx.topLeft - master.spec.photo.topLeft * scale
                val fishHeroRect = RealmPlan(scale = scale, offset = offset).map(master.spec.fish)
                if (fishHeroRect.width > 1f && fishHeroRect.height > 1f) {
                    return MasterMaskBitmap(
                        bitmap = master.raw,
                        dstRectHeroPx = fishHeroRect,
                        safetyCollarPx = maskCollar,
                    )
                }
            }

            // 2. Real MagicTouch cubic Bézier contour pathBytes (available in both Debug & Release).
            if (pathBytes != null && FishVisualGeometrySnapshot.validatePathBytes(pathBytes)) {
                val floats = FishVisualGeometrySnapshot.decodeSegments(pathBytes)
                if (floats != null && floats.size >= 8) {
                    return ContourMaskPath(
                        segmentsNorm = floats,
                        imageDrawRectHeroPx = imageDrawRectHeroPx,
                        safetyCollarPx = maskCollar,
                    )
                }
            }

            // 3. Real MagicTouch FishSubjectContourGeometry segments directly from subject inference.
            val completeContour = contour?.takeIf { it.isComplete() }
            if (completeContour != null) {
                val segs = completeContour.segments
                val floats = FloatArray(segs.size * 8)
                for (i in segs.indices) {
                    val s = segs[i]
                    val o = i * 8
                    floats[o] = s.startX
                    floats[o + 1] = s.startY
                    floats[o + 2] = s.control1X
                    floats[o + 3] = s.control1Y
                    floats[o + 4] = s.control2X
                    floats[o + 5] = s.control2Y
                    floats[o + 6] = s.endX
                    floats[o + 7] = s.endY
                }
                return ContourMaskPath(
                    segmentsNorm = floats,
                    imageDrawRectHeroPx = imageDrawRectHeroPx,
                    safetyCollarPx = maskCollar,
                )
            }

            // 4. Trusted BBox (or real-mask envelope fallback): conservatively protect full box + outward collar.
            if (protectedSubject != null && protectedSubject.isTrusted) {
                val exifEnum = PhotoDisplayPlanner.exifToPlannerEnum(exifOrientation)
                val rawNorms = protectedSubject.memberBoundsNorm.ifEmpty {
                    listOfNotNull(protectedSubject.normalizedEnvelope)
                }
                val mappedRects = rawNorms.mapNotNull { norm ->
                    if (listOf(norm.left, norm.top, norm.right, norm.bottom).any { !it.isFinite() } ||
                        norm.width <= 0.005f || norm.height <= 0.005f
                    ) {
                        return@mapNotNull null
                    }
                    val oriented = orientNormRect(norm, exifEnum, protectedSubject.boundsInRawExifSpace)
                    val left = imageDrawRectHeroPx.left + oriented.left.coerceIn(0f, 1f) * imageDrawRectHeroPx.width
                    val top = imageDrawRectHeroPx.top + oriented.top.coerceIn(0f, 1f) * imageDrawRectHeroPx.height
                    val right = imageDrawRectHeroPx.left + oriented.right.coerceIn(0f, 1f) * imageDrawRectHeroPx.width
                    val bottom = imageDrawRectHeroPx.top + oriented.bottom.coerceIn(0f, 1f) * imageDrawRectHeroPx.height
                    if (right > left + 1f && bottom > top + 1f) Rect(left, top, right, bottom) else null
                }
                if (mappedRects.isNotEmpty()) {
                    val bboxCollar = (heroWidthPx * 0.032f).coerceIn(8f, 24f)
                    return TrustedBBoxes(rectsHeroPx = mappedRects, collarPx = bboxCollar)
                }
            }

            return None
        }

        private fun orientNormRect(
            norm: Rect,
            exifEnum: PhotoExifOrientation,
            boundsInRawExifSpace: Boolean,
        ): Rect {
            if (!boundsInRawExifSpace || exifEnum == PhotoExifOrientation.NORMAL) return norm
            val mapped = FishPhotoCropPlanner.mapBoxToDisplayedCoordinates(
                NormalizedFishBox(norm.left, norm.top, norm.right, norm.bottom),
                exifEnum,
            )
            return Rect(mapped.x1, mapped.y1, mapped.x2, mapped.y2)
        }
    }
}

/**
 * Pure-Kotlin static water-fold fusion contract for Result A and Detail A (R25.7).
 *
 * Anchors the wide environmental fade band to `WaterTextureAnchor` (`RAISED_FEATHER_START = 0.28f`
 * .. `RAISED_SEAM_ROW = 0.42f` when trusted subject protection is present, or `SAFE_FALLBACK_FEATHER_FRACTION`
 * when no reliable subject exists) so `r205_raised` emerges seamlessly from below while real fish
 * pixels stay locally protected at `alpha = 255` without compressing the global horizontal band.
 */
data class HeroEdgeBlendBand(
    /** Normalized `[0, 1]` Y where environmental alpha starts tapering downward from `1.0`. */
    val fadeStartNorm: Float,
    /** Normalized `[0, 1]` Y where environmental alpha reaches `0.0` at the bottom Hero seam. */
    val fadeEndNorm: Float,
    /** Vertical span in pixels of the fusion band. */
    val bandSpanPx: Float = 0f,
    /** True when backed by a real mask/contour or trusted BBox (`0.14 * texH` wide R24 anchor). */
    val hasTrustedProtection: Boolean = true,
    /** Kept at `false`: R25.7 never collapses the global horizontal fusion band by fish bottom Y. */
    val subjectClamped: Boolean = false,
    val pageEdge: Boolean = false,
) {
    val spanNorm: Float get() = (fadeEndNorm - fadeStartNorm).coerceAtLeast(0f)

    /** Smooth C1 R24 optical fade alpha at normalized Hero Y coordinate `yNorm ∈ [0, 1]`. */
    fun alphaAt(yNorm: Float): Float {
        if (fadeEndNorm <= fadeStartNorm) return if (yNorm < fadeStartNorm) 1f else 0f
        if (yNorm <= fadeStartNorm) return 1f
        if (yNorm >= fadeEndNorm) return 0f
        val t = ((yNorm - fadeStartNorm) / (fadeEndNorm - fadeStartNorm)).coerceIn(0f, 1f)
        return if (pageEdge) pageAlpha(t) else curveAlphaForNormalizedT(t)
    }

    /** Multi-stop ARGB alpha-mask array compatible with `LinearGradient` + `DST_IN`. */
    fun dstInMaskColors(stops: Int = 33): IntArray {
        val count = stops.coerceAtLeast(2)
        return IntArray(count) { i ->
            val t = i.toFloat() / (count - 1).toFloat()
            val a = ((if (pageEdge) pageAlpha(t) else curveAlphaForNormalizedT(t)) * 255f).roundToInt().coerceIn(0, 255)
            a shl 24
        }
    }

    companion object {
        // Same four stops as the single PageTransfer matte on the live page.
        private val pageStops = floatArrayOf(0f, .21f, .73f, 1f)
        private val pageColors = intArrayOf(-1, 0xedffffff.toInt(), 0x4cffffff, 0)
        private fun pageAlpha(t: Float): Float {
            val i = when { t < .21f -> 0; t < .73f -> 1; else -> 2 }
            val p = (t - pageStops[i]) / (pageStops[i+1] - pageStops[i])
            return ((pageColors[i] ushr 24) * (1f-p) + (pageColors[i+1] ushr 24) * p) / 255f
        }

        private const val WIDE_CURVE_GAMMA = 1.32f
        private const val MAX_TRUSTED_HERO_SPAN_RATIO = 0.68f
        private const val MAX_UNTRUSTED_HERO_SPAN_RATIO = 0.22f

        internal fun curveAlphaForNormalizedT(t: Float): Float {
            val clamped = t.coerceIn(0f, 1f)
            val u = clamped.pow(WIDE_CURVE_GAMMA)
            val smooth = u * u * (3f - 2f * u)
            return (1f - smooth).coerceIn(0f, 1f)
        }

        /**
         * Resolves the static water-fold fusion band using frozen `WaterTextureAnchor` coordinates
         * mapped onto the real viewport (`RAISED_FEATHER_START = 0.28f` .. `RAISED_SEAM_ROW = 0.42f`
         * with trusted 2D subject protection; conservative `SAFE_FALLBACK_FEATHER_FRACTION = 0.068f`
         * when no reliable subject data exists).
         */
        fun resolve(
            heroWidthPx: Float = 0f,
            heroHeightPx: Float,
            viewportWidthPx: Float = 0f,
            viewportHeightPx: Float = 0f,
            hasTrustedProtection: Boolean = true,
        ): HeroEdgeBlendBand {
            if (!heroHeightPx.isFinite() || heroHeightPx <= 1f) {
                return HeroEdgeBlendBand(1f, 1f, 0f, hasTrustedProtection, subjectClamped = false)
            }
            val effectiveTexH = if (viewportWidthPx > 1f && viewportHeightPx > 1f) {
                WaterTextureAnchor.referenceHeightPx(viewportWidthPx, viewportHeightPx)
            } else {
                val estW = if (heroWidthPx.isFinite() && heroWidthPx > 1f) heroWidthPx else heroHeightPx / 1.1f
                val estH = max(heroHeightPx * 1.9f, estW * WaterTextureAnchor.DESIGN_ASPECT_H_OVER_W)
                WaterTextureAnchor.referenceHeightPx(estW, estH)
            }
            val anchorFraction = if (hasTrustedProtection) {
                WaterTextureAnchor.RAISED_SEAM_ROW - WaterTextureAnchor.RAISED_FEATHER_START
            } else {
                WaterTextureAnchor.SAFE_FALLBACK_FEATHER_FRACTION
            }
            val rawSpanPx = anchorFraction * effectiveTexH
            val maxSafeSpanPx = heroHeightPx * if (hasTrustedProtection) {
                MAX_TRUSTED_HERO_SPAN_RATIO
            } else {
                MAX_UNTRUSTED_HERO_SPAN_RATIO
            }
            val spanPx = min(rawSpanPx, maxSafeSpanPx).coerceIn(0f, heroHeightPx)
            val fadeTopPx = (heroHeightPx - spanPx).coerceIn(0f, heroHeightPx)
            val startNorm = (fadeTopPx / heroHeightPx).coerceIn(0f, 1f)
            return HeroEdgeBlendBand(
                fadeStartNorm = startNorm,
                fadeEndNorm = 1f,
                bandSpanPx = spanPx,
                hasTrustedProtection = hasTrustedProtection,
                subjectClamped = false,
            )
        }

        /**
         * Renders [drawPhoto] into an isolated layer and applies the `DST_IN` continuous water-fold
         * environmental gradient plus 2D local subject protection (`alpha = 255` on protected subject).
         */
        fun drawWithBottomFade(
            canvas: Canvas,
            width: Float,
            height: Float,
            band: HeroEdgeBlendBand,
            protection: HeroSubjectProtection = HeroSubjectProtection.None,
            choiceEdge: Boolean = false,
            drawPhoto: (Canvas) -> Unit,
        ) {
            if (width <= 0f || height <= 0f) return
            if (band.fadeStartNorm >= 0.999f) {
                drawPhoto(canvas)
                return
            }
            val fullRect = RectF(0f, 0f, width, height)
            val fadeTop = if (choiceEdge) 0f else (band.fadeStartNorm * height).coerceIn(0f, height)
            val photoSave = canvas.saveLayer(fullRect, null)
            try {
                drawPhoto(canvas)
                val dstInPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                }
                val maskSave = canvas.saveLayer(fullRect, dstInPaint)
                try {
                    // 1. Continuous environmental vertical gradient G(y): opaque top -> smooth R24 fade.
                    if (fadeTop > 0.5f) {
                        val solidPaint = Paint().apply { color = Color.BLACK }
                        canvas.drawRect(0f, 0f, width, fadeTop + 0.5f, solidPaint)
                    }
                    if (height > fadeTop + 0.5f) {
                        val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            shader = LinearGradient(
                                0f, fadeTop, 0f, height,
                                if (choiceEdge) intArrayOf(-1,-1,0xEDFFFFFF.toInt(),0x91FFFFFF.toInt(),0x17FFFFFF,0) else if (band.pageEdge) pageColors else band.dstInMaskColors(33),
                            if (choiceEdge) floatArrayOf(0f,.70f,.81f,.89f,.97f,1f) else if (band.pageEdge) pageStops else null,
                                Shader.TileMode.CLAMP,
                            )
                        }
                        canvas.drawRect(0f, fadeTop, width, height, gradPaint)
                    }

                    // 2. Local 2D subject protection stamped over G(y) inside the DST_IN mask layer.
                    when (protection) {
                        is HeroSubjectProtection.MasterMaskBitmap -> {
                            drawMasterMaskProtection(canvas, protection)
                        }
                        is HeroSubjectProtection.ContourMaskPath -> {
                            drawContourMaskProtection(canvas, protection)
                        }
                        is HeroSubjectProtection.TrustedBBoxes -> {
                            drawTrustedBBoxProtection(canvas, protection)
                        }
                        HeroSubjectProtection.None -> Unit
                    }
                } finally {
                    canvas.restoreToCount(maskSave)
                }
            } finally {
                canvas.restoreToCount(photoSave)
            }
        }

        private fun drawMasterMaskProtection(
            canvas: Canvas,
            protection: HeroSubjectProtection.MasterMaskBitmap,
        ) {
            val bmp = protection.bitmap
            if (bmp.isRecycled) return
            val base = protection.dstRectHeroPx
            val c = protection.safetyCollarPx.coerceAtLeast(1f)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            fun stamp(dx: Float, dy: Float, alphaScale: Float) {
                paint.colorFilter = alphaBlackColorFilter(alphaScale)
                canvas.drawBitmap(
                    bmp,
                    null,
                    RectF(base.left + dx, base.top + dy, base.right + dx, base.bottom + dy),
                    paint,
                )
            }
            // Outward soft edge collar first, then solid interior core (alpha = 255).
            val outer = c
            stamp(-outer, -outer, 0.30f)
            stamp(outer, -outer, 0.30f)
            stamp(-outer, outer, 0.30f)
            stamp(outer, outer, 0.30f)
            val mid = c * 0.5f
            stamp(-mid, 0f, 0.62f)
            stamp(mid, 0f, 0.62f)
            stamp(0f, -mid, 0.62f)
            stamp(0f, mid, 0.62f)
            stamp(0f, 0f, 1.0f)
        }

        private fun drawContourMaskProtection(
            canvas: Canvas,
            protection: HeroSubjectProtection.ContourMaskPath,
        ) {
            val segs = protection.segmentsNorm.size / 8
            if (segs <= 0) return
            val floats = protection.segmentsNorm
            val dr = protection.imageDrawRectHeroPx
            val ox = dr.left
            val oy = dr.top
            val sx = dr.width
            val sy = dr.height
            val path = Path().apply {
                moveTo(ox + floats[0] * sx, oy + floats[1] * sy)
                for (i in 0 until segs) {
                    val o = i * 8
                    cubicTo(
                        ox + floats[o + 2] * sx,
                        oy + floats[o + 3] * sy,
                        ox + floats[o + 4] * sx,
                        oy + floats[o + 5] * sy,
                        ox + floats[o + 6] * sx,
                        oy + floats[o + 7] * sy,
                    )
                }
                close()
            }
            val c = protection.safetyCollarPx.coerceAtLeast(1f)
            val collarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                style = Paint.Style.STROKE
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            // Concentric outward soft feather strokes (half the stroke width lies outside the contour).
            collarPaint.strokeWidth = c * 2.0f
            collarPaint.alpha = 64
            canvas.drawPath(path, collarPaint)

            collarPaint.strokeWidth = c * 1.15f
            collarPaint.alpha = 148
            canvas.drawPath(path, collarPaint)

            collarPaint.strokeWidth = c * 0.45f
            collarPaint.alpha = 230
            canvas.drawPath(path, collarPaint)

            // Interior fish contour + boundary strictly 100% opaque (alpha = 255).
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                alpha = 255
                style = Paint.Style.FILL_AND_STROKE
                strokeWidth = 1f
                strokeJoin = Paint.Join.ROUND
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawPath(path, fillPaint)
        }

        private fun drawTrustedBBoxProtection(
            canvas: Canvas,
            protection: HeroSubjectProtection.TrustedBBoxes,
        ) {
            val c = protection.collarPx.coerceAtLeast(2f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            for (r in protection.rectsHeroPx) {
                val rr = (c * 0.6f).coerceAtLeast(4f)
                paint.color = Color.BLACK
                paint.alpha = 40
                canvas.drawRoundRect(
                    RectF(r.left - c, r.top - c, r.right + c, r.bottom + c),
                    rr,
                    rr,
                    paint,
                )
                paint.alpha = 96
                canvas.drawRoundRect(
                    RectF(r.left - c * 0.62f, r.top - c * 0.62f, r.right + c * 0.62f, r.bottom + c * 0.62f),
                    rr * 0.7f,
                    rr * 0.7f,
                    paint,
                )
                paint.alpha = 168
                canvas.drawRoundRect(
                    RectF(r.left - c * 0.28f, r.top - c * 0.28f, r.right + c * 0.28f, r.bottom + c * 0.28f),
                    rr * 0.4f,
                    rr * 0.4f,
                    paint,
                )
                // Full trusted BBox strictly 100% opaque (alpha = 255).
                paint.alpha = 255
                canvas.drawRect(r.left, r.top, r.right, r.bottom, paint)
            }
        }

        private fun alphaBlackColorFilter(alphaScale: Float): ColorMatrixColorFilter {
            val s = alphaScale.coerceIn(0f, 1f)
            return ColorMatrixColorFilter(
                floatArrayOf(
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, s, 0f,
                ),
            )
        }
    }
}

/**
 * Shared Compose modifier applying [HeroEdgeBlendBand.drawWithBottomFade] around any Hero visual
 * content (`RemoteImage` or `Canvas`) in a single offscreen pass.
 */
fun Modifier.heroBottomEdgeBlend(
    enabled: Boolean,
    resolveInputs: (widthPx: Float, heightPx: Float) -> Pair<HeroEdgeBlendBand, HeroSubjectProtection>,
): Modifier = drawWithContent {
    if (!enabled) {
        drawContent()
        return@drawWithContent
    }
    val (band, protection) = resolveInputs(size.width, size.height)
    HeroEdgeBlendBand.drawWithBottomFade(
        canvas = drawContext.canvas.nativeCanvas,
        width = size.width,
        height = size.height,
        band = band,
        protection = protection,
    ) {
        drawContent()
    }
}

/**
 * Pure-Kotlin 2D pixel compositor mirroring [HeroEdgeBlendBand.drawWithBottomFade] identically
 * for deterministic JVM pixel-buffer verification (alpha fidelity, textured backdrop visibility,
 * contour collar smoothness, BBox vs Mask vs None modes).
 */
object HeroBottomEdgeBlendKernel {
    data class PixelMaskOverlay(
        val alphaValues: IntArray,
        val maskWidth: Int,
        val maskHeight: Int,
        val dstRectHeroPx: Rect,
        val safetyCollarPx: Float,
    )

    data class CompositeResult(
        val argbPixels: IntArray,
        val effectiveAlpha255: IntArray,
    )

    fun compositeOverBackdrop(
        photoArgb: IntArray,
        backdropArgb: IntArray,
        width: Int,
        height: Int,
        band: HeroEdgeBlendBand,
        protection: HeroSubjectProtection = HeroSubjectProtection.None,
        pixelMaskOverlay: PixelMaskOverlay? = null,
    ): CompositeResult {
        require(width > 0 && height > 0)
        require(photoArgb.size == width * height && backdropArgb.size == width * height)
        val out = IntArray(width * height)
        val alphas = IntArray(width * height)

        val contourPoly = (protection as? HeroSubjectProtection.ContourMaskPath)?.flattenToPolygonHeroPx(8)
        val contourCollar = (protection as? HeroSubjectProtection.ContourMaskPath)?.safetyCollarPx ?: 0f
        val bboxProtection = protection as? HeroSubjectProtection.TrustedBBoxes

        for (y in 0 until height) {
            val yNorm = (y + 0.5f) / height.toFloat()
            val envAlpha = band.alphaAt(yNorm)
            val rowOff = y * width
            for (x in 0 until width) {
                val px = x + 0.5f
                val py = y + 0.5f
                val protAlpha = when {
                    pixelMaskOverlay != null -> samplePixelMaskAlpha(pixelMaskOverlay, px, py)
                    contourPoly != null && contourPoly.size >= 6 ->
                        samplePolygonProtectionAlpha(contourPoly, px, py, contourCollar)
                    bboxProtection != null ->
                        sampleBBoxProtectionAlpha(bboxProtection, px, py)
                    else -> 0f
                }
                val combinedAlpha = max(envAlpha, protAlpha).coerceIn(0f, 1f)
                val a255 = (combinedAlpha * 255f).roundToInt().coerceIn(0, 255)
                val idx = rowOff + x
                alphas[idx] = a255
                out[idx] = blendOverOpaque(photoArgb[idx], backdropArgb[idx], a255)
            }
        }
        return CompositeResult(argbPixels = out, effectiveAlpha255 = alphas)
    }

    private fun samplePixelMaskAlpha(mask: PixelMaskOverlay, px: Float, py: Float): Float {
        val dr = mask.dstRectHeroPx
        if (dr.width <= 0f || dr.height <= 0f) return 0f
        val collar = mask.safetyCollarPx.coerceAtLeast(1f)
        if (px < dr.left - collar || px > dr.right + collar || py < dr.top - collar || py > dr.bottom + collar) {
            return 0f
        }
        fun sampleAt(hx: Float, hy: Float): Float {
            val u = ((hx - dr.left) / dr.width * mask.maskWidth).toInt()
            val v = ((hy - dr.top) / dr.height * mask.maskHeight).toInt()
            if (u !in 0 until mask.maskWidth || v !in 0 until mask.maskHeight) return 0f
            return (mask.alphaValues[v * mask.maskWidth + u].coerceIn(0, 255)) / 255f
        }
        val center = sampleAt(px, py)
        if (center >= 0.99f) return 1f
        val mid = collar * 0.5f
        var best = center
        best = max(best, sampleAt(px - mid, py) * 0.62f)
        best = max(best, sampleAt(px + mid, py) * 0.62f)
        best = max(best, sampleAt(px, py - mid) * 0.62f)
        best = max(best, sampleAt(px, py + mid) * 0.62f)
        best = max(best, sampleAt(px - collar, py - collar) * 0.30f)
        best = max(best, sampleAt(px + collar, py - collar) * 0.30f)
        best = max(best, sampleAt(px - collar, py + collar) * 0.30f)
        best = max(best, sampleAt(px + collar, py + collar) * 0.30f)
        return best.coerceIn(0f, 1f)
    }

    private fun samplePolygonProtectionAlpha(
        poly: FloatArray,
        px: Float,
        py: Float,
        collarPx: Float,
    ): Float {
        if (isPointInPolygon(poly, px, py)) return 1f
        val collar = collarPx.coerceAtLeast(1f)
        val minDist = minDistanceToPolygonEdges(poly, px, py)
        if (minDist >= collar) return 0f
        val t = (minDist / collar).coerceIn(0f, 1f)
        val smooth = t * t * (3f - 2f * t)
        return (1f - smooth).coerceIn(0f, 1f)
    }

    private fun sampleBBoxProtectionAlpha(
        bbox: HeroSubjectProtection.TrustedBBoxes,
        px: Float,
        py: Float,
    ): Float {
        val collar = bbox.collarPx.coerceAtLeast(2f)
        var best = 0f
        for (r in bbox.rectsHeroPx) {
            if (px >= r.left && px <= r.right && py >= r.top && py <= r.bottom) return 1f
            val dx = when {
                px < r.left -> r.left - px
                px > r.right -> px - r.right
                else -> 0f
            }
            val dy = when {
                py < r.top -> r.top - py
                py > r.bottom -> py - r.bottom
                else -> 0f
            }
            val dist = hypot(dx, dy)
            if (dist < collar) {
                val t = (dist / collar).coerceIn(0f, 1f)
                val smooth = t * t * (3f - 2f * t)
                best = max(best, 1f - smooth)
            }
        }
        return best.coerceIn(0f, 1f)
    }

    private fun isPointInPolygon(poly: FloatArray, px: Float, py: Float): Boolean {
        val count = poly.size / 2
        var inside = false
        var j = count - 1
        for (i in 0 until count) {
            val xi = poly[i * 2]
            val yi = poly[i * 2 + 1]
            val xj = poly[j * 2]
            val yj = poly[j * 2 + 1]
            val intersects = ((yi > py) != (yj > py)) &&
                (px < (xj - xi) * (py - yi) / ((yj - yi).let { if (abs(it) < 1e-6f) 1e-6f else it }) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    private fun minDistanceToPolygonEdges(poly: FloatArray, px: Float, py: Float): Float {
        val count = poly.size / 2
        var minDistSq = Float.POSITIVE_INFINITY
        var j = count - 1
        for (i in 0 until count) {
            val ax = poly[j * 2]
            val ay = poly[j * 2 + 1]
            val bx = poly[i * 2]
            val by = poly[i * 2 + 1]
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val proj = if (lenSq > 1e-6f) (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f) else 0f
            val cx = ax + proj * dx
            val cy = ay + proj * dy
            val dSq = (px - cx) * (px - cx) + (py - cy) * (py - cy)
            if (dSq < minDistSq) minDistSq = dSq
            j = i
        }
        return kotlin.math.sqrt(minDistSq)
    }

    private fun blendOverOpaque(fgArgb: Int, bgArgb: Int, alpha255: Int): Int {
        if (alpha255 >= 255) return fgArgb or (0xFF shl 24)
        if (alpha255 <= 0) return bgArgb or (0xFF shl 24)
        val fgR = (fgArgb ushr 16) and 0xFF
        val fgG = (fgArgb ushr 8) and 0xFF
        val fgB = fgArgb and 0xFF
        val bgR = (bgArgb ushr 16) and 0xFF
        val bgG = (bgArgb ushr 8) and 0xFF
        val bgB = bgArgb and 0xFF
        val inv = 255 - alpha255
        val r = (fgR * alpha255 + bgR * inv + 127) / 255
        val g = (fgG * alpha255 + bgG * inv + 127) / 255
        val b = (fgB * alpha255 + bgB * inv + 127) / 255
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
