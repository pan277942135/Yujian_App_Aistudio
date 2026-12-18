package com.yujian.ai.visualdiagnostics

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure color-science pipeline: sRGB -> linear -> XYZ -> CIE Lab -> CIEDE2000, plus geometry
 * alignment and region aggregation. No Android Bitmap types here so it runs in JVM unit tests.
 *
 * All inputs are opaque 0xAARRGGBB sRGB code values, matching the frozen AGSL comment
 * "sRGB code-value artistic composite". Device color-management noise is reported separately
 * by the exporter; this class never mutates pixels to make delta E pass.
 */
object ColorMetrics {

    data class Lab(val l: Double, val a: Double, val b: Double)

    data class RegionStats(
        val id: String,
        val pixelCount: Int,
        val meanR: Double,
        val meanG: Double,
        val meanB: Double,
        val meanAbsRgb: Double,
        val deltaEMean: Double,
        val deltaEMedian: Double,
        val deltaEP95: Double,
        val deltaEMax: Double,
    )

    data class Comparison(
        val width: Int,
        val height: Int,
        val totalPixels: Int,
        val meanRgbDiff: DoubleArray,
        val maxRgbDiff: IntArray,
        val deltaEMean: Double,
        val deltaEMedian: Double,
        val deltaEP95: Double,
        val deltaEMax: Double,
        val regions: List<RegionStats>,
        val deltaEByPixel: DoubleArray,
        val masterCenterLocalGrad: Double = 0.0,
        val deviceCenterLocalGrad: Double = 0.0,
        val centerTextureGradRatio: Double = 1.0,
        val frostedTexturePreserved: Boolean = true,
    )

    fun centerTextureLocalGradient(pixels: IntArray, w: Int, h: Int): Double {
        if (w < 4 || h < 4 || pixels.size != w * h) return 0.0
        val x0 = (w * 0.18).toInt().coerceIn(0, w - 2)
        val x1 = (w * 0.82).toInt().coerceIn(x0 + 1, w - 1)
        val y0 = (h * 0.32).toInt().coerceIn(0, h - 2)
        val y1 = (h * 0.64).toInt().coerceIn(y0 + 1, h - 1)
        var sum = 0.0
        var count = 0
        fun luma(px: Int): Double {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val i = y * w + x
                val l0 = luma(pixels[i])
                val lx = luma(pixels[i + 1])
                val ly = luma(pixels[i + w])
                sum += abs(lx - l0) + abs(ly - l0)
                count++
            }
        }
        return if (count > 0) sum / count else 0.0
    }

    // ---- color conversion -------------------------------------------------

    fun srgbChannelToLinear(c: Int): Double {
        val s = c / 255.0
        return if (s <= 0.04045) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    fun argbToLab(pixel: Int): Lab {
        val r = srgbChannelToLinear((pixel shr 16) and 0xFF)
        val g = srgbChannelToLinear((pixel shr 8) and 0xFF)
        val b = srgbChannelToLinear(pixel and 0xFF)
        // sRGB D65
        val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047
        val y = (0.2126729 * r + 0.7151522 * g + 0.0721750 * b)
        val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883
        val fx = labF(x)
        val fy = labF(y)
        val fz = labF(z)
        return Lab(116.0 * fy - 16.0, 500.0 * (fx - fy), 200.0 * (fy - fz))
    }

    private fun labF(t: Double): Double =
        if (t > 0.008856) t.pow(1.0 / 3.0) else 7.787 * t + 16.0 / 116.0

    /** CIEDE2000 color difference (Sharma/Wu/Dalal formulation). */
    fun deltaE2000(l1: Lab, l2: Lab): Double {
        val c1 = sqrt(l1.a * l1.a + l1.b * l1.b)
        val c2 = sqrt(l2.a * l2.a + l2.b * l2.b)
        val cBar = (c1 + c2) / 2.0
        val g = 0.5 * (1.0 - sqrt(cBar.pow(7.0) / (cBar.pow(7.0) + 25.0.pow(7.0))))
        val a1p = (1.0 + g) * l1.a
        val a2p = (1.0 + g) * l2.a
        val c1p = sqrt(a1p * a1p + l1.b * l1.b)
        val c2p = sqrt(a2p * a2p + l2.b * l2.b)
        val h1p = hueDeg(a1p, l1.b)
        val h2p = hueDeg(a2p, l2.b)

        val dlp = l2.l - l1.l
        val dcp = c2p - c1p
        var dhp = 0.0
        if (c1p * c2p != 0.0) {
            dhp = h2p - h1p
            if (dhp > 180.0) dhp -= 360.0
            if (dhp < -180.0) dhp += 360.0
        }
        val dhpCap = 2.0 * sqrt(c1p * c2p) * sinDeg(dhp / 2.0)

        val lBarP = (l1.l + l2.l) / 2.0
        val cBarP = (c1p + c2p) / 2.0
        var hBarP = h1p + h2p
        if (c1p * c2p != 0.0) {
            hBarP = if (abs(h1p - h2p) > 180.0) {
                if (h1p + h2p < 360.0) hBarP + 360.0 else hBarP - 360.0
            } else {
                hBarP / 2.0
            }
        }
        val t = 1.0 -
            0.17 * cosDeg(hBarP - 30.0) +
            0.24 * cosDeg(2.0 * hBarP) +
            0.32 * cosDeg(3.0 * hBarP + 6.0) -
            0.20 * cosDeg(4.0 * hBarP - 63.0)
        val dTheta = 30.0 * expDeg(-(((hBarP - 275.0) / 25.0).pow(2.0)))
        val rc = 2.0 * sqrt(cBarP.pow(7.0) / (cBarP.pow(7.0) + 25.0.pow(7.0)))
        val sl = 1.0 + (0.015 * (lBarP - 50.0).pow(2.0)) /
            sqrt(20.0 + (lBarP - 50.0).pow(2.0))
        val sc = 1.0 + 0.045 * cBarP
        val sh = 1.0 + 0.015 * cBarP * t
        val rt = -sinDeg(2.0 * dTheta) * rc
        return sqrt(
            (dlp / sl).pow(2.0) +
                (dcp / sc).pow(2.0) +
                (dhpCap / sh).pow(2.0) +
                rt * (dcp / sc) * (dhpCap / sh),
        )
    }

    private fun hueDeg(a: Double, b: Double): Double {
        if (a == 0.0 && b == 0.0) return 0.0
        var h = Math.toDegrees(kotlin.math.atan2(b, a))
        if (h < 0) h += 360.0
        return h
    }

    private fun sinDeg(d: Double) = kotlin.math.sin(Math.toRadians(d))
    private fun cosDeg(d: Double) = kotlin.math.cos(Math.toRadians(d))
    private fun expDeg(d: Double) = kotlin.math.exp(d)

    // ---- geometry ---------------------------------------------------------

    /**
     * Center-crop [src] to [dw]:[dh] aspect then bilinear-resample to exactly dw×dh.
     * Returns an ARGB int array. Used to align a device screenshot to the 841×1870 master.
     */
    fun centerCropScale(
        src: IntArray,
        sw: Int,
        sh: Int,
        dw: Int,
        dh: Int,
    ): IntArray {
        require(src.size == sw * sh) { "src size ${src.size} != ${sw * sh}" }
        val targetAspect = dw.toDouble() / dh
        val srcAspect = sw.toDouble() / sh
        var cropW = sw
        var cropH = sh
        var cropX = 0
        var cropY = 0
        if (srcAspect > targetAspect) {
            cropW = (sh * targetAspect).toInt().coerceAtLeast(1)
            cropX = (sw - cropW) / 2
        } else {
            cropH = (sw / targetAspect).toInt().coerceAtLeast(1)
            cropY = (sh - cropH) / 2
        }
        val out = IntArray(dw * dh)
        for (y in 0 until dh) {
            val sy = cropY + (y + 0.5) * cropH / dh - 0.5
            val y0 = kotlin.math.floor(sy).toInt().coerceIn(cropY, cropY + cropH - 1)
            val y1 = (y0 + 1).coerceAtMost(cropY + cropH - 1)
            val fy = (sy - y0).coerceIn(0.0, 1.0)
            for (x in 0 until dw) {
                val sx = cropX + (x + 0.5) * cropW / dw - 0.5
                val x0 = kotlin.math.floor(sx).toInt().coerceIn(cropX, cropX + cropW - 1)
                val x1 = (x0 + 1).coerceAtMost(cropX + cropW - 1)
                val fx = (sx - x0).coerceIn(0.0, 1.0)
                val p00 = src[y0 * sw + x0]
                val p10 = src[y0 * sw + x1]
                val p01 = src[y1 * sw + x0]
                val p11 = src[y1 * sw + x1]
                out[y * dw + x] = bilinear(p00, p10, p01, p11, fx, fy)
            }
        }
        return out
    }

    private fun bilinear(p00: Int, p10: Int, p01: Int, p11: Int, fx: Double, fy: Double): Int {
        val a = 0xFF
        val r = lerpChannel((p00 shr 16) and 0xFF, (p10 shr 16) and 0xFF, (p01 shr 16) and 0xFF, (p11 shr 16) and 0xFF, fx, fy)
        val g = lerpChannel((p00 shr 8) and 0xFF, (p10 shr 8) and 0xFF, (p01 shr 8) and 0xFF, (p11 shr 8) and 0xFF, fx, fy)
        val b = lerpChannel(p00 and 0xFF, p10 and 0xFF, p01 and 0xFF, p11 and 0xFF, fx, fy)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun lerpChannel(
        c00: Int, c10: Int, c01: Int, c11: Int, fx: Double, fy: Double,
    ): Int {
        val top = c00 * (1 - fx) + c10 * fx
        val bottom = c01 * (1 - fx) + c11 * fx
        return (top * (1 - fy) + bottom * fy).toInt().coerceIn(0, 255)
    }

    // ---- comparison -------------------------------------------------------

    data class NormRect(val id: String, val x0: Double, val y0: Double, val x1: Double, val y1: Double)

    val REGION_TOP = NormRect("top_0_30", 0.0, 0.0, 1.0, 0.30)
    val REGION_MIDDLE = NormRect("middle_30_70", 0.0, 0.30, 1.0, 0.70)
    val REGION_BOTTOM = NormRect("bottom_70_100", 0.0, 0.70, 1.0, 1.0)

    /** Heuristic content ROIs in master normalized coordinates; reported as heuristic. */
    val ROI_SUN = NormRect("sun_area_heuristic", 0.52, 0.02, 1.0, 0.26)
    val ROI_WATER = NormRect("main_water_heuristic", 0.08, 0.28, 0.92, 0.66)
    val ROI_BOTTOM_FLOW = NormRect("bottom_flow_heuristic", 0.0, 0.70, 1.0, 1.0)

    fun compare(master: IntArray, deviceAligned: IntArray, w: Int, h: Int): Comparison {
        require(master.size == w * h && deviceAligned.size == w * h)
        val deltaE = DoubleArray(w * h)
        val rgbSum = DoubleArray(3)
        val rgbMax = IntArray(3)
        var deSum = 0.0
        for (i in 0 until w * h) {
            val m = master[i]
            val d = deviceAligned[i]
            rgbSum[0] += abs(((m shr 16) and 0xFF) - ((d shr 16) and 0xFF))
            rgbSum[1] += abs(((m shr 8) and 0xFF) - ((d shr 8) and 0xFF))
            rgbSum[2] += abs((m and 0xFF) - (d and 0xFF))
            rgbMax[0] = maxOf(rgbMax[0], abs(((m shr 16) and 0xFF) - ((d shr 16) and 0xFF)))
            rgbMax[1] = maxOf(rgbMax[1], abs(((m shr 8) and 0xFF) - ((d shr 8) and 0xFF)))
            rgbMax[2] = maxOf(rgbMax[2], abs((m and 0xFF) - (d and 0xFF)))
            val de = deltaE2000(argbToLab(m), argbToLab(d))
            deltaE[i] = de
            deSum += de
        }
        val n = w * h
        val sortedDe = deltaE.sorted()
        val regions = listOf(
            regionStats(REGION_TOP, master, deviceAligned, deltaE, w, h),
            regionStats(REGION_MIDDLE, master, deviceAligned, deltaE, w, h),
            regionStats(REGION_BOTTOM, master, deviceAligned, deltaE, w, h),
            regionStats(ROI_SUN, master, deviceAligned, deltaE, w, h),
            regionStats(ROI_WATER, master, deviceAligned, deltaE, w, h),
            regionStats(ROI_BOTTOM_FLOW, master, deviceAligned, deltaE, w, h),
        )
        val masterGrad = centerTextureLocalGradient(master, w, h)
        val deviceGrad = centerTextureLocalGradient(deviceAligned, w, h)
        val gradRatio = if (masterGrad > 1e-6) deviceGrad / masterGrad else 1.0
        return Comparison(
            width = w,
            height = h,
            totalPixels = n,
            meanRgbDiff = doubleArrayOf(rgbSum[0] / n, rgbSum[1] / n, rgbSum[2] / n),
            maxRgbDiff = rgbMax,
            deltaEMean = deSum / n,
            deltaEMedian = PerformanceMath.percentile(sortedDe, 0.50),
            deltaEP95 = PerformanceMath.percentile(sortedDe, 0.95),
            deltaEMax = sortedDe.last(),
            regions = regions,
            deltaEByPixel = deltaE,
            masterCenterLocalGrad = masterGrad,
            deviceCenterLocalGrad = deviceGrad,
            centerTextureGradRatio = gradRatio,
            frostedTexturePreserved = masterGrad < 0.05 || gradRatio >= 0.45,
        )
    }

    private fun regionStats(
        rect: NormRect,
        master: IntArray,
        device: IntArray,
        deltaE: DoubleArray,
        w: Int,
        h: Int,
    ): RegionStats {
        val x0 = (rect.x0 * w).toInt().coerceIn(0, w - 1)
        val x1 = (rect.x1 * w).toInt().coerceIn(x0 + 1, w)
        val y0 = (rect.y0 * h).toInt().coerceIn(0, h - 1)
        val y1 = (rect.y1 * h).toInt().coerceIn(y0 + 1, h)
        val des = ArrayList<Double>()
        var rSum = 0.0; var gSum = 0.0; var bSum = 0.0; var absSum = 0.0
        var count = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val i = y * w + x
                des += deltaE[i]
                val m = master[i]; val d = device[i]
                val dr = ((m shr 16) and 0xFF) - ((d shr 16) and 0xFF)
                val dg = ((m shr 8) and 0xFF) - ((d shr 8) and 0xFF)
                val db = (m and 0xFF) - (d and 0xFF)
                rSum += dr; gSum += dg; bSum += db
                absSum += (abs(dr) + abs(dg) + abs(db)) / 3.0
                count++
            }
        }
        val sorted = des.sorted()
        return RegionStats(
            id = rect.id,
            pixelCount = count,
            meanR = rSum / count,
            meanG = gSum / count,
            meanB = bSum / count,
            meanAbsRgb = absSum / count,
            deltaEMean = sorted.average(),
            deltaEMedian = PerformanceMath.percentile(sorted, 0.50),
            deltaEP95 = PerformanceMath.percentile(sorted, 0.95),
            deltaEMax = sorted.lastOrNull() ?: 0.0,
        )
    }

    // ---- visualization ----------------------------------------------------

    /** Amplified delta-E heat map: dark blue -> red as ΔE approaches [scale]. */
    fun deltaEHeatmap(deltaE: DoubleArray, scale: Double = 20.0): IntArray =
        IntArray(deltaE.size) { i ->
            val t = (deltaE[i] / scale).coerceIn(0.0, 1.0)
            val r = (255 * t).toInt()
            val g = (90 * (1 - abs(t - 0.5) * 2).coerceIn(0.0, 1.0)).toInt()
            val b = (255 * (1 - t)).toInt()
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

    fun rgbDifferenceMap(a: IntArray, b: IntArray): IntArray =
        IntArray(a.size) { i ->
            val p = a[i]; val q = b[i]
            val r = (abs(((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)) * 3).coerceAtMost(255)
            val g = (abs(((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)) * 3).coerceAtMost(255)
            val bl = (abs((p and 0xFF) - (q and 0xFF)) * 3).coerceAtMost(255)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        }

    fun overlay50(master: IntArray, device: IntArray): IntArray =
        IntArray(master.size) { i ->
            val m = master[i]; val d = device[i]
            val r = (((m shr 16) and 0xFF) + ((d shr 16) and 0xFF)) / 2
            val g = (((m shr 8) and 0xFF) + ((d shr 8) and 0xFF)) / 2
            val b = ((m and 0xFF) + (d and 0xFF)) / 2
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }

    fun sideBySide(left: IntArray, right: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * 2 * h)
        for (y in 0 until h) {
            System.arraycopy(left, y * w, out, y * w * 2, w)
            System.arraycopy(right, y * w, out, y * w * 2 + w, w)
        }
        return out
    }
}
