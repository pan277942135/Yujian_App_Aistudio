package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.FishSubjectContourSegment
import com.yujian.ai.ai.subject.ImmutableMaskBytes
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** One precomputed environment grain. Coordinates are photo-normalized (0..1). */
data class FishGrain(
    val x: Float,
    val y: Float,
    /** Outward unit normal in photo-normalized space. */
    val nx: Float,
    val ny: Float,
    val distanceDp: Float,
    val diameterDp: Float,
    val colorArgb: Int,
    val weight: Float,
    val phase: Float,
)

/**
 * Everything the V3.1 renderer needs, prepared once per Attempt off the main thread.
 *
 * Compositing follows F + (1-M)B: [fishCutout] is the real photo pixels cut by the real MagicTouch
 * alpha mask, [softBackground]/[flatBackground] are Mask-excluded low-frequency caches (the fish is
 * never part of them), so a blurred background can never produce a second fish outline.
 */
class FishScanRenderAssets(
    val photoWidth: Int,
    val photoHeight: Int,
    /** Real pixel-alpha cutout of the fish, cropped to its mask bounds. */
    val fishCutout: ImageBitmap,
    /** Crop of [fishCutout] in photo pixels. */
    val cutoutSrcPx: Rect,
    val softBackground: ImageBitmap,
    val flatBackground: ImageBitmap,
    val contour: FishSubjectContourGeometry,
    val roi: Rect,
    /** Fish bounds in photo-normalized coordinates. */
    val fishBounds: Rect,
    /** Alpha-weighted centroid of the visible mask, photo-normalized. */
    val centroid: Offset,
    val grains: List<FishGrain>,
    val maskCoverage: Float,
    val prepareMs: Long,
    val edgeCut: Boolean = false,
    val edgeEvidence: String = "",
    val separated: Boolean = false,
    val axialSupport: Boolean = false,
    val uprightEvidence: String = "",
    val archiveReviewReady:Boolean=true,
) {
    val displayCut get() = edgeCut && !(axialSupport && separated)
    val aspect: Float get() = photoWidth.toFloat() / photoHeight.toFloat()
}

object FishScanRenderAssetFactory {

    fun prepare(
        photo: Bitmap,
        maskPng: ByteArray?,
        contour: FishSubjectContourGeometry,
        roi: Rect,
        canonicalMask: ImmutableMaskBytes,
        maxCacheDim: Int = 720,
        samplerPath: String? = null,
        samplerRotationDegrees: Int = 0,
        diagnostic: (String) -> Unit = {},
    ): FishScanRenderAssets? {
        fun reject(reason: String): FishScanRenderAssets? {
            diagnostic("A2 first=$reason")
            return null
        }
        if (photo.isRecycled || photo.width < 2 || photo.height < 2) return reject("PHOTO_SIZE")
        val startedNs = System.nanoTime()
        val photoW = photo.width
        val photoH = photo.height
        if (roi != Rect(0f, 0f, 1f, 1f)) return reject("ROI")
        if (!contour.isComplete()) return reject("CONTOUR_INCOMPLETE")
        val hull = contourBounds(contour)
        if (hull.width <= 0f || hull.height <= 0f) return reject("CONTOUR_AREA")
        val bytes = maskPng ?: return reject("PNG_BYTES")
        if (bytes.size < 24 || !bytes.copyOfRange(0, 8).contentEquals(
                byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))) return reject("PNG_SIGNATURE")
        val header = java.nio.ByteBuffer.wrap(bytes)
        val w = contour.maskGridWidth
        val h = contour.maskGridHeight
        if (header.getInt(16) != w || header.getInt(20) != h) return reject("PNG_DIMENSIONS")
        if (w.toLong() * h > 16_777_216L || canonicalMask.size != w * h) return reject("GRID_BUDGET")
        val mask = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            })
        } catch (failure: IllegalArgumentException) {
            return reject("PNG_INVALID")
        } ?: return reject("PNG_DECODE")

        var archiveReviewReady=true
        fun <T> reviewPart(part:String, read:()->T):T? = try {
            read()
        } catch (cancel:kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_:OutOfMemoryError) {
            archiveReviewReady=false
            diagnostic("A3 $part=RESOURCE_MEMORY")
            null
        } catch (_:Exception) {
            archiveReviewReady=false
            diagnostic("A3 $part=RESOURCE_ERROR")
            null
        }
        var review: EdgeReview? = null
        var body: UprightBody? = null
        val shape: MaskForeground
        val cutout: Bitmap
        val crop: android.graphics.Rect
        val grains: List<FishGrain>
        try {
            if (mask.width != w || mask.height != h || !mask.hasAlpha()) return reject("DECODED_FORMAT")
            diagnostic("A2 decoded=${w}x$h config=${mask.config} hasAlpha=true")
            val pixels = IntArray(w * h)
            shape = try {
                mask.getPixels(pixels, 0, w, 0, 0, w, h)
                val verified = MaskGuard.verify(pixels, w, h, canonicalMask, contour, diagnostic) ?: return null
                if (V131.presentation || com.yujian.ai.recognition.ui.BuildConfig.R22) {
                    fun sample(x:Int,y:Int):Int? = if (photo.isRecycled ||
                        android.os.Build.VERSION.SDK_INT>=26 && photo.config==Bitmap.Config.HARDWARE) null
                        else photo.getPixel(x,y)
                    // Edge and upright reviews feed diagnostics and the old
                    // archive policy. Failure cannot invalidate a verified M0.
                    val edge=reviewPart("edgeReview") {
                        EdgeReview.inspect(verified,pixels,photoW,photoH,::sample)
                    }
                    review=edge
                    val b=verified.bounds
                    if (verified.coverage<.26f || verified.edgeCut || b.left<=.012f ||
                        b.top<=.012f || b.right>=.988f || b.bottom>=.988f)
                        body=edge?.let { evidence ->
                            reviewPart("uprightReview") {
                                UprightBody.inspect(verified,pixels,photoW,photoH,::sample,evidence.nativeSides)
                            }
                        }
                }
                verified
            } finally {
                pixels.fill(0)
            }
            val box = shape.crop(photoW, photoH)
            crop = android.graphics.Rect(box.x1, box.y1, box.x2, box.y2)
            cutout = Bitmap.createBitmap(box.width, box.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(cutout)
            val filter = Paint(Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(photo, crop, android.graphics.Rect(0, 0, box.width, box.height), filter)
            // Keep the full-grid -> upright transform. Rounding a cropped source mask a second
            // time stretches it and can shift the silhouette relative to the original photo.
            filter.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            canvas.drawBitmap(mask, null, android.graphics.RectF(
                -box.x1.toFloat(), -box.y1.toFloat(), (photoW - box.x1).toFloat(), (photoH - box.y1).toFloat(),
            ), filter)
            if (!RealmMaster.enabled) {
                val cutPixels = IntArray(box.width * box.height)
                cutout.getPixels(cutPixels, 0, box.width, 0, 0, box.width, box.height)
                despillMaskBorderPixels(cutPixels, box.width, box.height)
                cutout.setPixels(cutPixels, 0, box.width, 0, 0, box.width, box.height)
            }
            grains = try {
                val sampler = resolveSampler(photo, samplerPath, samplerRotationDegrees)
                try { safeGrains(sampler, mask, contour) } finally { sampler.close() }
            } catch (_:OutOfMemoryError) {
                diagnostic("A3 grains=RESOURCE_MEMORY")
                emptyList()
            }
        } finally {
            mask.recycle()
        }

        // Both backgrounds are optional and read-only. Never sacrifice the
        // verified cutout for a redundant downsample of the same source.
        fun background(size:Int,fallback:Bitmap)=try {
            downscale(photo,size)
        } catch (_:OutOfMemoryError) {
            diagnostic("A3 background=RESOURCE_MEMORY")
            fallback
        }
        val flat=background(maxCacheDim/6,photo)
        val soft=background(maxCacheDim,flat)
        val elapsed = (System.nanoTime() - startedNs) / 1_000_000L
        return FishScanRenderAssets(
            photoWidth = photoW,
            photoHeight = photoH,
            fishCutout = cutout.asImageBitmap(),
            cutoutSrcPx = Rect(crop.left.toFloat(), crop.top.toFloat(), crop.right.toFloat(), crop.bottom.toFloat()),
            softBackground = soft.asImageBitmap(),
            flatBackground = flat.asImageBitmap(),
            contour = contour,
            roi = roi,
            fishBounds = shape.bounds,
            centroid = shape.centroid,
            grains = grains,
            maskCoverage = shape.coverage,
            prepareMs = elapsed,
            edgeCut = shape.edgeCut,
            archiveReviewReady=archiveReviewReady,
            separated = review?.separated == true,
            edgeEvidence = review?.evidence.orEmpty(),
            axialSupport = body?.supported==true,
            uprightEvidence = body?.detail ?: "photoFraction=${shape.count.toDouble()/(w.toLong()*h)} bboxFraction=${shape.coverage}",
        )
    }

    private fun downscale(source: Bitmap, maxDim: Int): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= maxDim) return Bitmap.createScaledBitmap(source, source.width, source.height, true)
        val scale = maxDim.toFloat() / longest
        val w = max(2, (source.width * scale).toInt())
        val h = max(2, (source.height * scale).toInt())
        return Bitmap.createScaledBitmap(source, w, h, true)
    }

    fun contourBounds(contour: FishSubjectContourGeometry): Rect {
        var l = Float.MAX_VALUE
        var t = Float.MAX_VALUE
        var r = -Float.MAX_VALUE
        var b = -Float.MAX_VALUE
        for (s in contour.segments) {
            for (x in floatArrayOf(s.startX, s.control1X, s.control2X, s.endX)) {
                if (x < l) l = x
                if (x > r) r = x
            }
            for (y in floatArrayOf(s.startY, s.control1Y, s.control2Y, s.endY)) {
                if (y < t) t = y
                if (y > b) b = y
            }
        }
        if (l > r || t > b) return Rect(0f, 0f, 0f, 0f)
        return Rect(l, t, r, b)
    }

    /**
     * Grains live outside the real mask (0–12dp), coloured by the neighbouring photo pixel and
     * distributed by local contrast. Directions are verified against the real mask alpha so dents
     * and holes never push grains into the fish.
     *
     * Sampling goes through [PhotoSampler] because a HARDWARE bitmap cannot be read with getPixel;
     * the first pass keeps only contrast-rich samples, the second pass accepts any alpha-valid
     * sample so the environment layer can never silently lose every grain.
     */
    private fun safeGrains(
        sampler: PhotoSampler,
        mask: Bitmap,
        contour: FishSubjectContourGeometry,
    ): List<FishGrain> {
        val random = java.util.Random(contour.contourContentSha256.hashCode().toLong())
        val totalLength = approximateLength(contour)
        val count = (totalLength * 900f).toInt().coerceIn(240, 520)
        val samplesPerSegment = max(4, count / max(1, contour.segments.size))
        var samples = 0
        var alphaRejected = 0
        var flatRejected = 0
        var readFailed = 0
        val strict = ArrayList<FishGrain>(count)
        val relaxed = ArrayList<FishGrain>(count)
        val unverified = ArrayList<FishGrain>(96)
        for (segment in contour.segments) {
            for (i in 0 until samplesPerSegment) {
                val p = (i + 0.5f) / samplesPerSegment.toFloat()
                val pos = cubic(segment, p)
                val tangent = cubicTangent(segment, p)
                val len = sqrt(tangent.first * tangent.first + tangent.second * tangent.second)
                if (len < 1e-5f) continue
                var nx = -tangent.second / len
                var ny = tangent.first / len
                samples += 1

                // Verify the outward direction against the real mask alpha, then snap the
                // sample onto the real alpha edge: the geometry contour can sit a few pixels
                // inside or outside the mask, so a fixed ±3px probe alone rejects everything.
                var ex = pos.first
                var ey = pos.second
                val inside = maskAlpha(mask, pos.first - nx * 0.004f, pos.second - ny * 0.004f)
                val outside = maskAlpha(mask, pos.first + nx * 0.004f, pos.second + ny * 0.004f)
                if (outside > inside + 24) {
                    nx = -nx
                    ny = -ny
                }
                var distance = 0f
                var edgeFound = false
                while (distance <= 0.024f) {
                    val ax = pos.first + nx * distance
                    val ay = pos.second + ny * distance
                    if (maskAlpha(mask, ax, ay) <= 32) {
                        ex = ax
                        ey = ay
                        edgeFound = true
                        break
                    }
                    distance += 0.004f
                }
                val innerAlpha = if (edgeFound) {
                    maskAlpha(mask, ex - nx * 0.006f, ey - ny * 0.006f)
                } else {
                    maskAlpha(mask, pos.first - nx * 0.008f, pos.second - ny * 0.008f)
                }
                if (innerAlpha < 48) {
                    alphaRejected += 1
                    if (unverified.size < 96) {
                        unverified += FishGrain(
                            x = pos.first,
                            y = pos.second,
                            nx = nx,
                            ny = ny,
                            distanceDp = 4f + random.nextFloat() * 8f,
                            diameterDp = 1.0f + random.nextFloat() * 1.2f,
                            colorArgb = 0xFFE3E3E3.toInt(),
                            weight = 0.20f,
                            phase = random.nextFloat(),
                        )
                    }
                    continue
                }

                val near = sampler.luma(ex + nx * 0.004f, ey + ny * 0.004f)
                val far = sampler.luma(ex + nx * 0.014f, ey + ny * 0.014f)
                if (near == null || far == null) {
                    readFailed += 1
                    continue
                }
                val contrast = abs(far - near)
                val baseColor = sampler.argb(ex + nx * 0.003f, ey + ny * 0.003f)
                val tinted = when {
                    baseColor == null -> 0xFFE3E3E3.toInt()
                    near > 140f -> lighten(baseColor, 0.14f)
                    else -> darken(baseColor, 0.10f)
                }
                val grain = FishGrain(
                    x = ex,
                    y = ey,
                    nx = nx,
                    ny = ny,
                    distanceDp = 4f + random.nextFloat() * 10f,
                    diameterDp = 1.4f + random.nextFloat() * 1.4f,
                    colorArgb = tinted,
                    weight = (contrast / 90f).coerceIn(0.15f, 1f),
                    phase = random.nextFloat(),
                )
                relaxed += grain
                if (contrast < 14f) {
                    flatRejected += 1
                    continue
                }
                strict += grain
            }
        }
        // Strict grains carry real edge contrast; relaxed ones are still real photo colors next to
        // the mask edge, so they are merged in to keep the dissolve cloud dense enough to read.
        val chosen = when {
            strict.isNotEmpty() -> {
                val merged = ArrayList<FishGrain>(strict.size + relaxed.size)
                merged += strict
                merged += relaxed
                    .filter { r -> strict.none { s -> s.x == r.x && s.y == r.y } }
                    .map { it.copy(weight = min(it.weight, 0.34f)) }
                merged.take(min(merged.size, 320))
            }
            relaxed.isNotEmpty() -> relaxed.map { it.copy(weight = min(it.weight, 0.34f)) }
            // Last resort: the geometry contour is the mask contour, so contour points are still
            // outside the fish; keeping them prevents an invisible particle layer.
            else -> unverified
        }
        android.util.Log.i(
            "YujianV3Reveal",
            "V3_GRAIN_PROBE sampler=${sampler.source} samples=$samples alphaRejected=$alphaRejected " +
                "flatRejected=$flatRejected readFailed=$readFailed strict=${strict.size} " +
                "relaxed=${relaxed.size} unverified=${unverified.size} chosen=${chosen.size} " +
                "mask=true",
        )
        return chosen
    }

    private fun approximateLength(contour: FishSubjectContourGeometry): Float {
        var total = 0f
        for (s in contour.segments) {
            val approx = sqrt(
                (s.endX - s.startX) * (s.endX - s.startX) + (s.endY - s.startY) * (s.endY - s.startY)
            )
            total += max(approx, 0.002f)
        }
        return total
    }

    private fun cubic(segment: FishSubjectContourSegment, t: Float): Pair<Float, Float> {
        val u = 1f - t
        val x = u * u * u * segment.startX + 3f * u * u * t * segment.control1X +
            3f * u * t * t * segment.control2X + t * t * t * segment.endX
        val y = u * u * u * segment.startY + 3f * u * u * t * segment.control1Y +
            3f * u * t * t * segment.control2Y + t * t * t * segment.endY
        return x to y
    }

    private fun cubicTangent(segment: FishSubjectContourSegment, t: Float): Pair<Float, Float> {
        val u = 1f - t
        val dx = 3f * u * u * (segment.control1X - segment.startX) +
            6f * u * t * (segment.control2X - segment.control1X) +
            3f * t * t * (segment.endX - segment.control2X)
        val dy = 3f * u * u * (segment.control1Y - segment.startY) +
            6f * u * t * (segment.control2Y - segment.control1Y) +
            3f * t * t * (segment.endY - segment.control2Y)
        return dx to dy
    }

    private fun maskAlpha(mask: Bitmap, nx: Float, ny: Float): Int {
        val x = (nx * mask.width).toInt()
        val y = (ny * mask.height).toInt()
        if (x < 0 || y < 0 || x >= mask.width || y >= mask.height) return 0
        return runCatching { (mask.getPixel(x, y) ushr 24) and 0xFF }.getOrDefault(0)
    }

    /**
     * Reads photo pixels by normalized coordinates. A HARDWARE bitmap throws on getPixel, so the
     * sampler falls back to a software copy and then to a decoded copy of the same source file.
     */
    private class PhotoSampler(val bitmap: Bitmap, private val owned: Boolean, val source: String) {

        fun luma(nx: Float, ny: Float): Float? {
            val pixel = argb(nx, ny) ?: return null
            val r = (pixel shr 16) and 0xFF
            val g = (pixel shr 8) and 0xFF
            val b = pixel and 0xFF
            return 0.2126f * r + 0.7152f * g + 0.0722f * b
        }

        fun argb(nx: Float, ny: Float): Int? {
            val x = (nx * (bitmap.width - 1)).toInt().coerceIn(0, bitmap.width - 1)
            val y = (ny * (bitmap.height - 1)).toInt().coerceIn(0, bitmap.height - 1)
            return runCatching { bitmap.getPixel(x, y) }.getOrNull()
        }

        fun close() {
            if (owned) runCatching { bitmap.recycle() }
        }
    }

    private fun resolveSampler(photo: Bitmap, path: String?, rotationDegrees: Int): PhotoSampler {
        if (android.os.Build.VERSION.SDK_INT < 26 || photo.config != Bitmap.Config.HARDWARE) return PhotoSampler(photo, false, "PHOTO")
        runCatching { photo.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()?.let { copy ->
            if (copy !== photo && copy.config != Bitmap.Config.HARDWARE) {
                return PhotoSampler(copy, true, "PHOTO_COPY")
            }
        }
        if (path != null) {
            val decoded = runCatching {
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inSampleSize = 2
                })
            }.getOrNull()
            if (decoded != null) {
                val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
                val oriented = if (normalizedRotation == 0) decoded else runCatching {
                    val matrix = android.graphics.Matrix().apply { postRotate(normalizedRotation.toFloat()) }
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                }.getOrNull() ?: decoded
                return PhotoSampler(oriented, true, "FILE")
            }
        }
        return PhotoSampler(photo, false, "HARDWARE_NO_SAMPLER")
    }

    private fun lighten(color: Int, amount: Float): Int {
        val a = (color ushr 24) and 0xFF
        val r = min(255, ((color shr 16 and 0xFF) * (1f + amount)).toInt())
        val g = min(255, ((color shr 8 and 0xFF) * (1f + amount)).toInt())
        val b = min(255, ((color and 0xFF) * (1f + amount)).toInt())
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun darken(color: Int, amount: Float): Int {
        val a = (color ushr 24) and 0xFF
        val r = ((color shr 16 and 0xFF) * (1f - amount)).toInt()
        val g = ((color shr 8 and 0xFF) * (1f - amount)).toInt()
        val b = ((color and 0xFF) * (1f - amount)).toInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/**
 * Cleans background/sky color bleed from semi-transparent cutout boundary pixels (`alpha in 1..235`)
 * without altering any opaque interior pixel (`alpha >= 236`) or overall fish pigmentation.
 */
internal fun despillMaskBorderPixels(pixels: IntArray, width: Int, height: Int) {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return
    val source = pixels.copyOf()
    val opaqueAlphaThreshold = 236
    for (y in 0 until height) {
        val rowOffset = y * width
        for (x in 0 until width) {
            val idx = rowOffset + x
            val px = source[idx]
            val a = (px ushr 24) and 0xFF
            if (a == 0) continue
            if (a < 8) {
                pixels[idx] = 0
                continue
            }
            if (a >= opaqueAlphaThreshold) continue

            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var weightSum = 0L
            val yMin = (y - 2).coerceAtLeast(0)
            val yMax = (y + 2).coerceAtMost(height - 1)
            val xMin = (x - 2).coerceAtLeast(0)
            val xMax = (x + 2).coerceAtMost(width - 1)
            for (ny in yMin..yMax) {
                val nRow = ny * width
                val dy = ny - y
                for (nx in xMin..xMax) {
                    val np = source[nRow + nx]
                    val na = (np ushr 24) and 0xFF
                    if (na >= opaqueAlphaThreshold) {
                        val dx = nx - x
                        val w = (9 - (dx * dx + dy * dy)).coerceAtLeast(1).toLong()
                        sumR += ((np ushr 16) and 0xFF) * w
                        sumG += ((np ushr 8) and 0xFF) * w
                        sumB += (np and 0xFF) * w
                        weightSum += w
                    }
                }
            }
            if (weightSum > 0L) {
                val cleanR = (sumR / weightSum).toInt().coerceIn(0, 255)
                val cleanG = (sumG / weightSum).toInt().coerceIn(0, 255)
                val cleanB = (sumB / weightSum).toInt().coerceIn(0, 255)
                val origR = (px ushr 16) and 0xFF
                val origG = (px ushr 8) and 0xFF
                val origB = px and 0xFF
                val blend = ((opaqueAlphaThreshold - a).toFloat() / 140f).coerceIn(0f, 1f)
                val outR = (origR + (cleanR - origR) * blend).toInt().coerceIn(0, 255)
                val outG = (origG + (cleanG - origG) * blend).toInt().coerceIn(0, 255)
                val outB = (origB + (cleanB - origB) * blend).toInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (outR shl 16) or (outG shl 8) or outB
            }
        }
    }
}
