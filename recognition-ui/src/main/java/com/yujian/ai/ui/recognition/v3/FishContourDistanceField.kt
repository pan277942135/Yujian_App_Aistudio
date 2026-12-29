package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * KF00 V2.3 B05 — True outer-contour Euclidean distance field (`d`) for K06 wave reveal.
 *
 * Replaces the old single-point `bellyPivot` elliptical hard clip so the new fish realm peels back
 * organically outward from the **actual fish contour** while strictly keeping:
 *  - zero new realm pixels before `S + 2300ms`
 *  - zero new realm pixels inside the fish silhouette (`inside == true -> alpha = 0`)
 *  - smooth feathered front (`b = 8..14dp`) along `u = radius - d + eta`, `reveal = smoothstep(-b, b, u)`
 *
 * Uses a fast 2-pass exact squared Euclidean distance transform (Felzenszwalb-Huttenlocher) at
 * bounded resolution, computed once per attempt off the main thread.
 */
class FishContourDistanceField(
    val width: Int,
    val height: Int,
    /** Euclidean distance outside the contour in normalized field-diagonal units (0 inside fish). */
    val distanceNorm: FloatArray,
    /** Inside-fish mask (true = inside real contour, strictly excluded from background reveal). */
    val inside: BooleanArray,
    /** Precomputed max distance to viewport corner for `radius = -1.2b + (dMax + 2.4b)*q`. */
    val maxDistNorm: Float,
    /** Subtle low-frequency angular field centered on contour centroid for organic ripple edge `eta`. */
    val angleRad: FloatArray,
    /** Stage rect in viewport-normalized coords where the contour was rasterized. */
    val stageNormRect: Rect,
    /** Photo pixels denied independent movement. Null on legacy and untouched subjects. */
    internal val photoOnlyCells: BooleanArray? = null,
) {
    /** Reusable pixel buffer for updating the alpha mask bitmap without per-frame allocations. */
    private val maskPixels = IntArray(width * height)
    private val maskBitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

    /**
     * Updates and returns the cached reveal mask bitmap for the current K06 frame.
     *
     * Formula (V2.3 B05):
     *   `p = clamp((sMs - 2300) / 1120, 0, 1)`
     *   `q = 0.16 * p + 0.84 * p^2`
     *   `radius = -1.20 * b + (dMax + 2.40 * b) * q`
     *   `u = radius - d + eta`
     *   `reveal = smoothstep(-b, b, u)`
     */
    fun renderRevealMask(
        sMs: Float,
        bandWidthNorm: Float,
        etaAmpNorm: Float = bandWidthNorm * 0.45f,
    ): Bitmap {
        val p = ((sMs - FishScanWaveProfile.R4_WAVE_START_MS) / FishScanWaveProfile.R4_WAVE_MS)
            .coerceIn(0f, 1f)
        if (p <= 0f) {
            maskPixels.fill(0)
            maskBitmap.setPixels(maskPixels, 0, width, 0, 0, width, height)
            return maskBitmap
        }
        val b = bandWidthNorm.coerceIn(0.012f, 0.06f)
        val q = waveCurveQ(p)
        val radius = -1.20f * b + (maxDistNorm + 2.40f * b) * q
        val n = width * height
        for (i in 0 until n) {
            if (inside[i]) {
                maskPixels[i] = 0
                continue
            }
            val a = angleRad[i]
            val d = distanceNorm[i]
            val eta = etaAmpNorm * (
                0.55f * sin(5f * a + d * 18f) +
                    0.30f * cos(9f * a - d * 24f) +
                    0.15f * sin(14f * a + p * 3.2f)
                )
            val u = radius - d + eta
            val reveal = smooth(-b, b, u)
            val alpha = (reveal * 255f).roundToInt().coerceIn(0, 255)
            // White RGB with computed alpha for DST_IN masking against the fish-realm plate.
            maskPixels[i] = (alpha shl 24) or 0x00FFFFFF
        }
        maskBitmap.setPixels(maskPixels, 0, width, 0, 0, width, height)
        return maskBitmap
    }

    companion object {
        // A low-memory fallback for decorative water only. The verified foreground
        // and all subject, edge and optical decisions remain at native resolution.
        private fun localDistances(inside:BooleanArray,w:Int,h:Int):FloatArray {
            val d=FloatArray(inside.size) { if (inside[it]) 0f else (w+h).toFloat() }
            for (i in d.indices) {
                if (i%w>0) d[i]=minOf(d[i],d[i-1]+1f)
                if (i>=w) d[i]=minOf(d[i],d[i-w]+1f)
                if (i>=w && i%w>0) d[i]=minOf(d[i],d[i-w-1]+1.4142f)
                if (i>=w && i%w<w-1) d[i]=minOf(d[i],d[i-w+1]+1.4142f)
            }
            for (i in d.lastIndex downTo 0) {
                if (i%w<w-1) d[i]=minOf(d[i],d[i+1]+1f)
                if (i+w<d.size) d[i]=minOf(d[i],d[i+w]+1f)
                if (i+w<d.size && i%w>0) d[i]=minOf(d[i],d[i+w-1]+1.4142f)
                if (i+w<d.size && i%w<w-1) d[i]=minOf(d[i],d[i+w+1]+1.4142f)
            }
            return d
        }

        /** Exact B05 nonlinear wave progression `q = 0.16 * p + 0.84 * p^2`. */
        fun waveCurveQ(p: Float): Float {
            val x = p.coerceIn(0f, 1f)
            return 0.16f * x + 0.84f * x * x
        }

        /** Pure B05 smooth reveal weight at normalized contour distance `d`. */
        fun revealAt(
            sMs: Float,
            dNorm: Float,
            maxDistNorm: Float,
            bandNorm: Float,
            isInsideFish: Boolean,
            etaNorm: Float = 0f,
        ): Float {
            if (isInsideFish || sMs < FishScanWaveProfile.R4_WAVE_START_MS) return 0f
            val p = ((sMs - FishScanWaveProfile.R4_WAVE_START_MS) / FishScanWaveProfile.R4_WAVE_MS)
                .coerceIn(0f, 1f)
            val q = waveCurveQ(p)
            val radius = -1.20f * bandNorm + (maxDistNorm + 2.40f * bandNorm) * q
            return smooth(-bandNorm, bandNorm, radius - dNorm + etaNorm)
        }

        private fun smooth(e0: Float, e1: Float, x: Float): Float {
            if (e1 <= e0) return if (x >= e1) 1f else 0f
            val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        /**
         * Builds the field for [assets] placed inside [stageNormRect] on a unit viewport.
         * Call from `Dispatchers.Default` (takes ~3-8ms at 160px max dim).
         */
        fun build(
            assets: FishScanRenderAssets,
            viewportWidth: Float,
            viewportHeight: Float,
            stageNormRect: Rect,
            maxDim: Int = 160,
            compact:Boolean=false,
            exclusions:((Int,Int,RectF)->BooleanArray?)?=null,
        ): FishContourDistanceField? {
            if (!assets.contour.isComplete() || viewportWidth <= 1f || viewportHeight <= 1f) return null
            val aspect = viewportWidth / viewportHeight
            val fw: Int
            val fh: Int
            if (aspect >= 1f) {
                fw = maxDim
                fh = (maxDim / aspect).roundToInt().coerceIn(32, maxDim)
            } else {
                fh = maxDim
                fw = (maxDim * aspect).roundToInt().coerceIn(32, maxDim)
            }

            // The cubic path can lie inside a fin or outside a notch. Use the very same
            // measured alpha that the renderer draws, projected with the locked photo matrix.
            val crop = assets.cutoutSrcPx
            val sx = stageNormRect.width * fw / assets.photoWidth
            val sy = stageNormRect.height * fh / assets.photoHeight
            val ox = stageNormRect.left * fw
            val oy = stageNormRect.top * fh
            val target = RectF(
                ox + crop.left * sx, oy + crop.top * sy,
                ox + crop.right * sx, oy + crop.bottom * sy,
            )
            val photoOnlyCells=exclusions?.invoke(fw,fh,target)
            require(photoOnlyCells==null || photoOnlyCells.size==fw*fh)
            val px = IntArray(fw * fh)
            val bmp = Bitmap.createBitmap(fw, fh, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bmp).drawBitmap(assets.fishCutout.asAndroidBitmap(), null, target, Paint(Paint.FILTER_BITMAP_FLAG))
                bmp.getPixels(px, 0, fw, 0, 0, fw, fh)
            } finally {
                bmp.recycle()
            }

            val n = fw * fh
            val inside = BooleanArray(n)
            var sumX = 0f
            var sumY = 0f
            var count = 0
            for (i in 0 until n) {
                // A retired cell reveals water beneath the isolated, full-resolution
                // subject. Never protect raw M0 where the motion layer rejected it.
                val isIn = ((px[i] ushr 24) and 0xFF) > 96 && photoOnlyCells?.get(i)!=true
                inside[i] = isIn
                if (isIn) {
                    sumX += (i % fw).toFloat()
                    sumY += (i / fw).toFloat()
                    count++
                }
            }
            if (count == 0) return null
            val cx = sumX / count
            val cy = sumY / count

            val distPx = if (compact) localDistances(inside,fw,fh) else computeExactDistanceTransform(inside, fw, fh)
            val diag = sqrt((fw * fw + fh * fh).toFloat()).coerceAtLeast(1f)
            val distNorm = FloatArray(n)
            val angles = FloatArray(n)
            var maxD = 0.05f
            for (y in 0 until fh) {
                for (x in 0 until fw) {
                    val i = y * fw + x
                    val d = if (inside[i]) 0f else distPx[i] / diag
                    distNorm[i] = d
                    if (d > maxD) maxD = d
                    angles[i] = atan2((y - cy).toDouble(), (x - cx).toDouble()).toFloat()
                }
            }
            return FishContourDistanceField(
                width = fw,
                height = fh,
                distanceNorm = distNorm,
                inside = inside,
                maxDistNorm = maxD,
                angleRad = angles,
                stageNormRect = stageNormRect,
                photoOnlyCells = photoOnlyCells,
            )
        }

        /**
         * Two-pass exact squared Euclidean distance transform (Felzenszwalb & Huttenlocher, 2012)
         * computing distance in grid pixels to the nearest `inside == true` pixel.
         */
        internal fun computeExactDistanceTransform(inside: BooleanArray, w: Int, h: Int): FloatArray {
            val inf = 1e12f
            val n = w * h
            val grid = FloatArray(n) { i -> if (inside[i]) 0f else inf }
            val maxSide = max(w, h)
            val f = FloatArray(maxSide)
            val d = FloatArray(maxSide)
            val v = IntArray(maxSide)
            val z = FloatArray(maxSide + 1)

            // Transform along columns
            for (x in 0 until w) {
                for (y in 0 until h) f[y] = grid[y * w + x]
                edt1d(f, h, d, v, z)
                for (y in 0 until h) grid[y * w + x] = d[y]
            }
            // Transform along rows
            for (y in 0 until h) {
                val off = y * w
                for (x in 0 until w) f[x] = grid[off + x]
                edt1d(f, w, d, v, z)
                for (x in 0 until w) grid[off + x] = sqrt(max(0f, d[x]))
            }
            return grid
        }

        private fun edt1d(f: FloatArray, n: Int, d: FloatArray, v: IntArray, z: FloatArray) {
            var k = 0
            v[0] = 0
            z[0] = Float.NEGATIVE_INFINITY
            z[1] = Float.POSITIVE_INFINITY
            for (q in 1 until n) {
                var s = intersection(f, q, v[k])
                while (s <= z[k]) {
                    k--
                    s = intersection(f, q, v[k])
                }
                k++
                v[k] = q
                z[k] = s
                z[k + 1] = Float.POSITIVE_INFINITY
            }
            k = 0
            for (q in 0 until n) {
                while (z[k + 1] < q) k++
                val dx = q - v[k]
                d[q] = dx * dx + f[v[k]]
            }
        }

        private fun intersection(f: FloatArray, q: Int, vk: Int): Float {
            val num = (f[q] + q * q) - (f[vk] + vk * vk)
            val den = 2f * (q - vk)
            return if (den == 0f) Float.POSITIVE_INFINITY else num / den
        }
    }
}
