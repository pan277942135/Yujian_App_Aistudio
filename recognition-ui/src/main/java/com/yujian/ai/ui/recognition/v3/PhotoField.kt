package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.LinearGradient
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asAndroidBitmap
import kotlin.math.*

/** A small RGB summed-area table. Only exterior pixels are synthesized. */
internal class EdgeField(pixels: IntArray, val width: Int, val height: Int) {
    private val stride = width+1
    private val sum = Array(3) { IntArray(stride*(height+1)) }
    init {
        require(width*height == pixels.size && width > 0 && height > 0)
        val (b, g, r) = sum
        for (y in 0 until height) {
            var blue = 0
            var green = 0
            var red = 0
            var i = (y+1)*stride + 1
            for (x in 0 until width) {
                val pixel = pixels[y*width+x]
                blue += pixel and 255
                green += pixel ushr 8 and 255
                red += pixel ushr 16 and 255
                b[i] = b[i-stride] + blue
                g[i] = g[i-stride] + green
                r[i] = r[i-stride] + red
                i++
            }
        }
    }

    // A straight edge has exactly the same falloff and blur radii along its entire
    // length. Reuse these for the row or column. Only the four corners need hypot.
    private class Kernel {
        var rx = 0
        var ry = 0
        var detail = 1f
        var glow = 1f
    }

    private fun kernel(stage: PhotoPlane, d: Float, above: Boolean, out: Kernel): Kernel {
        val box = stage.photo
        out.rx = (min(205f,d*.84f)*width*stage.unit/box.width).roundToInt()
        out.ry = (min(121f,d*.55f)*height*stage.unit/box.height).roundToInt()
        val wide = box.height < stage.viewport.height*410/935
        fun ease(length: Float): Float {
            val t = (d/length).coerceIn(0f,1f)
            return t*t*(3-2*t)
        }
        out.detail = 1 - ease(if (wide) 104f else 156f)*(if (above) .78f else .87f)
        out.glow = 1 - ease(if (wide) 50f else 45f)*(if (wide) .28f else .16f)
        return out
    }

    private fun blend(x: Int, y: Int, k: Kernel, alpha: Float): Int {
        val rx = k.rx
        val ry = k.ry
        val l = max(0,x-rx)
        val r = min(width,x+rx+1)
        val t = max(0,y-ry)
        val b = min(height,y+ry+1)
        val l2 = max(0,x-rx*3/5)
        val r2 = min(width,x+rx*3/5+1)
        val t2 = max(0,y-ry*3/5)
        val b2 = min(height,y+ry*3/5+1)
        val n = ((r-l)*(b-t)).toFloat()
        val n2 = ((r2-l2)*(b2-t2)).toFloat()
        val top = t*stride
        val bottom = b*stride
        val top2 = t2*stride
        val bottom2 = b2*stride
        var color = (alpha*k.detail*k.glow).roundToInt() shl 24
        for (c in 0..2) {
            val s = sum[c]
            val a = s[bottom+r] - s[bottom+l] - s[top+r] + s[top+l]
            val fine = s[bottom2+r2] - s[bottom2+l2] - s[top2+r2] + s[top2+l2]
            val value = a/n*.54f + fine/n2*.46f
            color = color or (value.roundToInt().coerceIn(0,255) shl (8*c))
        }
        return color
    }

    private fun index(p: Float, start: Float, size: Float, count: Int) =
        ((p-start)/size*count).toInt().coerceIn(0,count-1)

    fun sample(stage: ScanProjection, x: Float, y: Float): Int {
        val box = stage.photo
        val margin = 3*stage.unit
        if (y >= stage.fadeEnd || (min(x-box.left,box.right-x) > margin &&
                min(y-box.top,box.bottom-y) > margin)) return 0
        val px = x.coerceIn(box.left,box.right)
        val py = y.coerceIn(box.top,box.bottom)
        return blend(index(px,box.left,box.width,width), index(py,box.top,box.height,height),
            kernel(stage.plane,hypot(x-px,y-py)/stage.unit,y < box.top,Kernel()),255*stage.opacity(y))
    }

    fun raster(stage: PhotoPlane, w: Int, h: Int): IntArray {
        val colors = IntArray(w*h)
        val box = stage.photo
        val unit = stage.unit
        val v = stage.viewport
        val margin = 3*unit
        val sourceX = IntArray(w)
        val dx = FloatArray(w)
        var skipStart = w
        var skipEnd = w
        val columns = Array(w) { i ->
            val x = (i+.5f)*v.width/w
            val px = x.coerceIn(box.left,box.right)
            if (min(x-box.left,box.right-x) > margin) {
                if (skipStart == w) skipStart = i
                skipEnd = i+1
            }
            sourceX[i] = index(px,box.left,box.width,width)
            dx[i] = x-px
            kernel(stage,abs(dx[i])/unit,false,Kernel())
        }
        val row = Kernel()
        val corner = Kernel()
        for (j in 0 until h) {
            val y = (j+.5f)*v.height/h
            if (y >= stage.fadeEnd) break
            val py = y.coerceIn(box.top,box.bottom)
            val sourceY = index(py,box.top,box.height,height)
            val dy = y-py
            val alpha = 255*stage.opacity(y)
            val above = y < box.top
            val skip = if (min(y-box.top,box.bottom-y) > margin) skipStart else w
            kernel(stage,abs(dy)/unit,above,row)
            var i = 0
            while (i < w) {
                if (i == skip) {
                    i = skipEnd
                    continue
                }
                val k = when {
                    dy == 0f -> columns[i]
                    dx[i] == 0f -> row
                    else -> kernel(stage,hypot(dx[i],dy)/unit,above,corner)
                }
                colors[j*w+i] = blend(sourceX[i],sourceY,k,alpha)
                i++
            }
        }
        return colors
    }
}

/**
 * R25.4 subject-aware ambient photo extension for recognition framing.
 *
 * Samples narrow inner strips along all four edges, excludes real fish mask pixels (plus a 1px
 * halo) when provided, suppresses unmasked high-gradient/high-contrast foreground outliers
 * (people, rods, clothing, edge-touching fins), bridges low-confidence spans conservatively from
 * neighboring ambient tones (never mirroring foreground subjects), propagates clamped gentle
 * luminance/color-temperature drift with progressive outward smoothing, applies a 3-unit inward
 * feather under the crisp unmodified photo, fades smoothly across `fadeStart..fadeEnd`, and adds
 * subtle deterministic dithering to eliminate banding.
 */
internal class AmbientPhotoExtension(
    pixels: IntArray,
    val width: Int,
    val height: Int,
    subjectMask: ByteArray? = null,
    maskWidth: Int = 0,
    maskHeight: Int = 0,
) {
    private class EdgeProfile(
        val length: Int,
        val r: FloatArray,
        val g: FloatArray,
        val b: FloatArray,
        val slopeR: FloatArray,
        val slopeG: FloatArray,
        val slopeB: FloatArray,
        val sumR: FloatArray,
        val sumG: FloatArray,
        val sumB: FloatArray,
        val meanR: Float,
        val meanG: Float,
        val meanB: Float,
    ) {
        fun sampleSmoothed(u: Int, radius: Int, out: FloatArray) {
            val l = max(0, u - radius)
            val ri = min(length, u + radius + 1)
            val n = (ri - l).coerceAtLeast(1).toFloat()
            out[0] = (sumR[ri] - sumR[l]) / n
            out[1] = (sumG[ri] - sumG[l]) / n
            out[2] = (sumB[ri] - sumB[l]) / n
        }

        fun sampleSlope(u: Int, radius: Int, out: FloatArray) {
            val l = max(0, u - radius)
            val ri = min(length, u + radius + 1)
            var sr = 0f
            var sg = 0f
            var sb = 0f
            var cnt = 0
            var i = l
            while (i < ri) {
                sr += slopeR[i]
                sg += slopeG[i]
                sb += slopeB[i]
                cnt++
                i++
            }
            val inv = 1f / cnt.coerceAtLeast(1)
            out[0] = sr * inv
            out[1] = sg * inv
            out[2] = sb * inv
        }
    }

    private val stripDepth: Int
    private val maskBlocked: BooleanArray?
    private val globalMedR: Float
    private val globalMedG: Float
    private val globalMedB: Float
    private val globalMadC: Float
    private val globalMadG: Float

    private val leftEdge: EdgeProfile
    private val rightEdge: EdgeProfile
    private val topEdge: EdgeProfile
    private val bottomEdge: EdgeProfile

    init {
        require(width * height == pixels.size && width > 0 && height > 0)
        stripDepth = max(2, min(14, (min(width, height) * 0.06f).roundToInt())).coerceAtMost(min(width, height))
        maskBlocked = buildDilatedMask(subjectMask, maskWidth, maskHeight, width, height)

        // Gather unmasked border strip statistics for robust ambient anchor & outlier rejection.
        val sampleCap = 2 * (width + height) * stripDepth
        val rs = FloatArray(sampleCap)
        val gs = FloatArray(sampleCap)
        val bs = FloatArray(sampleCap)
        val grads = FloatArray(sampleCap)
        var count = 0

        fun addStat(x: Int, y: Int) {
            val idx = y * width + x
            if (maskBlocked != null && maskBlocked[idx]) return
            val p = pixels[idx]
            rs[count] = ((p ushr 16) and 255).toFloat()
            gs[count] = ((p ushr 8) and 255).toFloat()
            bs[count] = (p and 255).toFloat()
            grads[count] = localGrad(pixels, width, height, x, y)
            count++
        }

        for (y in 0 until height) {
            for (s in 0 until stripDepth) {
                addStat(s, y)
                if (width - 1 - s != s) addStat(width - 1 - s, y)
            }
        }
        for (x in stripDepth until (width - stripDepth).coerceAtLeast(stripDepth)) {
            for (s in 0 until stripDepth) {
                addStat(x, s)
                if (height - 1 - s != s) addStat(x, height - 1 - s)
            }
        }

        if (count == 0) {
            // Extreme fallback if an entire frame border is masked: sample unmasked interior or cool aqua anchor.
            for (i in pixels.indices step max(1, pixels.size / 256)) {
                if (maskBlocked == null || !maskBlocked[i]) {
                    val p = pixels[i]
                    rs[count] = ((p ushr 16) and 255).toFloat()
                    gs[count] = ((p ushr 8) and 255).toFloat()
                    bs[count] = (p and 255).toFloat()
                    grads[count] = 0f
                    count++
                    if (count >= sampleCap) break
                }
            }
        }

        if (count > 0) {
            // Prefer lower-gradient pixels when computing the ambient anchor median.
            val medGAll = medianOf(grads, count)
            val gradKeep = max(14f, medGAll * 1.8f)
            var cleanCount = 0
            val cr = FloatArray(count)
            val cg = FloatArray(count)
            val cb = FloatArray(count)
            for (i in 0 until count) {
                if (grads[i] <= gradKeep) {
                    cr[cleanCount] = rs[i]
                    cg[cleanCount] = gs[i]
                    cb[cleanCount] = bs[i]
                    cleanCount++
                }
            }
            if (cleanCount >= max(4, count / 10)) {
                globalMedR = medianOf(cr, cleanCount)
                globalMedG = medianOf(cg, cleanCount)
                globalMedB = medianOf(cb, cleanCount)
            } else {
                globalMedR = medianOf(rs, count)
                globalMedG = medianOf(gs, count)
                globalMedB = medianOf(bs, count)
            }
            val dists = FloatArray(count)
            for (i in 0 until count) {
                val dr = rs[i] - globalMedR
                val dg = gs[i] - globalMedG
                val db = bs[i] - globalMedB
                dists[i] = sqrt(dr * dr + dg * dg + db * db)
            }
            globalMadC = medianOf(dists, count).coerceAtLeast(18f)
            globalMadG = medGAll.coerceAtLeast(8f)
        } else {
            globalMedR = 138f
            globalMedG = 198f
            globalMedB = 206f
            globalMadC = 28f
            globalMadG = 12f
        }

        leftEdge = buildProfile(pixels, vertical = true, atEnd = false)
        rightEdge = buildProfile(pixels, vertical = true, atEnd = true)
        topEdge = buildProfile(pixels, vertical = false, atEnd = false)
        bottomEdge = buildProfile(pixels, vertical = false, atEnd = true)
    }

    private fun buildProfile(pixels: IntArray, vertical: Boolean, atEnd: Boolean): EdgeProfile {
        val len = if (vertical) height else width
        val rawR = FloatArray(len)
        val rawG = FloatArray(len)
        val rawB = FloatArray(len)
        val conf = FloatArray(len)
        val slR = FloatArray(len)
        val slG = FloatArray(len)
        val slB = FloatArray(len)

        val depthScale = max(1.5f, stripDepth * 0.45f)
        val gradThresh = max(12f, globalMadG * 2.5f)
        val colorThresh = max(32f, globalMadC * 2.4f)
        val half = max(1, stripDepth / 2)

        for (u in 0 until len) {
            var sumW = 0f
            var accR = 0f
            var accG = 0f
            var accB = 0f
            var maxW = 0f
            var outerR = 0f
            var outerG = 0f
            var outerB = 0f
            var outerW = 0f
            var innerR = 0f
            var innerG = 0f
            var innerB = 0f
            var innerW = 0f

            for (s in 0 until stripDepth) {
                val x = if (vertical) (if (atEnd) width - 1 - s else s) else u
                val y = if (vertical) u else (if (atEnd) height - 1 - s else s)
                val idx = y * width + x
                if (maskBlocked != null && maskBlocked[idx]) continue

                val p = pixels[idx]
                val pr = ((p ushr 16) and 255).toFloat()
                val pg = ((p ushr 8) and 255).toFloat()
                val pb = (p and 255).toFloat()
                val grad = localGrad(pixels, width, height, x, y)
                val dr = pr - globalMedR
                val dg = pg - globalMedG
                val db = pb - globalMedB
                val cDist = sqrt(dr * dr + dg * dg + db * db)

                val wDepth = exp(-s / depthScale)
                val gRatio = grad / gradThresh
                val wGrad = 1f / (1f + gRatio * gRatio)
                val cRatio = cDist / colorThresh
                val wOutlier = 1f / (1f + cRatio * cRatio * cRatio * cRatio)
                val w = wDepth * wGrad * wOutlier

                if (w > 1e-4f) {
                    accR += pr * w
                    accG += pg * w
                    accB += pb * w
                    sumW += w
                    if (w > maxW) maxW = w
                    if (s < half) {
                        outerR += pr * w
                        outerG += pg * w
                        outerB += pb * w
                        outerW += w
                    } else {
                        innerR += pr * w
                        innerG += pg * w
                        innerB += pb * w
                        innerW += w
                    }
                }
            }

            if (sumW > 1e-3f) {
                rawR[u] = accR / sumW
                rawG[u] = accG / sumW
                rawB[u] = accB / sumW
                // High confidence only when multiple ambient samples agree cleanly with border tone.
                conf[u] = (sumW / 1.1f).coerceIn(0f, 1f) * maxW.coerceIn(0f, 1f)
                if (outerW > 0.08f && innerW > 0.08f && conf[u] > 0.25f) {
                    // Gently propagate only subtle luminance/chroma continuity outward; strictly clamped.
                    val span = max(1f, (stripDepth - half).toFloat())
                    slR[u] = (((outerR / outerW) - (innerR / innerW)) / span).coerceIn(-0.9f, 0.9f)
                    slG[u] = (((outerG / outerW) - (innerG / innerW)) / span).coerceIn(-0.9f, 0.9f)
                    slB[u] = (((outerB / outerW) - (innerB / innerW)) / span).coerceIn(-0.9f, 0.9f)
                }
            }
        }

        // Fill low-confidence / occluded spans via bidirectional geodesic interpolation from
        // clean ambient neighbors, softly anchored to globalMed when an entire edge is occluded.
        val fillR = FloatArray(len)
        val fillG = FloatArray(len)
        val fillB = FloatArray(len)
        val leftIdx = IntArray(len) { -1 }
        val rightIdx = IntArray(len) { -1 }
        val minConf = 0.14f

        var lastGood = -1
        for (u in 0 until len) {
            if (conf[u] >= minConf) lastGood = u
            leftIdx[u] = lastGood
        }
        lastGood = -1
        for (u in len - 1 downTo 0) {
            if (conf[u] >= minConf) lastGood = u
            rightIdx[u] = lastGood
        }

        var wMeanSum = 0f
        var meanR = 0f
        var meanG = 0f
        var meanB = 0f

        for (u in 0 until len) {
            val l = leftIdx[u]
            val r = rightIdx[u]
            val interpR: Float
            val interpG: Float
            val interpB: Float
            val gapDist: Float
            if (l >= 0 && r >= 0 && l != r) {
                val t = (u - l).toFloat() / (r - l).toFloat()
                interpR = rawR[l] + (rawR[r] - rawR[l]) * t
                interpG = rawG[l] + (rawG[r] - rawG[l]) * t
                interpB = rawB[l] + (rawB[r] - rawB[l]) * t
                gapDist = min(u - l, r - u).toFloat()
            } else if (l >= 0) {
                interpR = rawR[l]; interpG = rawG[l]; interpB = rawB[l]
                gapDist = (u - l).toFloat()
            } else if (r >= 0) {
                interpR = rawR[r]; interpG = rawG[r]; interpB = rawB[r]
                gapDist = (r - u).toFloat()
            } else {
                interpR = globalMedR; interpG = globalMedG; interpB = globalMedB
                gapDist = len.toFloat()
            }
            val selfW = (conf[u] / 0.35f).coerceIn(0f, 1f)
            val fallbackPull = if (selfW < 1f) (1f - exp(-gapDist / max(8f, len * 0.2f))) * 0.55f else 0f
            val baseR = interpR * (1f - fallbackPull) + globalMedR * fallbackPull
            val baseG = interpG * (1f - fallbackPull) + globalMedG * fallbackPull
            val baseB = interpB * (1f - fallbackPull) + globalMedB * fallbackPull
            fillR[u] = rawR[u] * selfW + baseR * (1f - selfW)
            fillG[u] = rawG[u] * selfW + baseG * (1f - selfW)
            fillB[u] = rawB[u] * selfW + baseB * (1f - selfW)
            val mw = 0.05f + conf[u]
            meanR += fillR[u] * mw
            meanG += fillG[u] * mw
            meanB += fillB[u] * mw
            wMeanSum += mw
        }
        if (wMeanSum > 0f) {
            meanR /= wMeanSum
            meanG /= wMeanSum
            meanB /= wMeanSum
        } else {
            meanR = globalMedR
            meanG = globalMedG
            meanB = globalMedB
        }

        // Smooth edge profiles lightly so single-pixel texture never creates streaks outward.
        val smoothR = boxSmooth1D(fillR, max(1, len / 64))
        val smoothG = boxSmooth1D(fillG, max(1, len / 64))
        val smoothB = boxSmooth1D(fillB, max(1, len / 64))
        val smoothSlR = boxSmooth1D(slR, max(2, len / 24))
        val smoothSlG = boxSmooth1D(slG, max(2, len / 24))
        val smoothSlB = boxSmooth1D(slB, max(2, len / 24))

        val sumR = FloatArray(len + 1)
        val sumG = FloatArray(len + 1)
        val sumB = FloatArray(len + 1)
        for (u in 0 until len) {
            sumR[u + 1] = sumR[u] + smoothR[u]
            sumG[u + 1] = sumG[u] + smoothG[u]
            sumB[u + 1] = sumB[u] + smoothB[u]
        }
        return EdgeProfile(
            len, smoothR, smoothG, smoothB,
            smoothSlR, smoothSlG, smoothSlB,
            sumR, sumG, sumB,
            meanR, meanG, meanB,
        )
    }

    private fun evalEdge(
        edge: EdgeProfile,
        u: Int,
        dDp: Float,
        edgePxSpan: Float,
        out: FloatArray,
        scratchA: FloatArray,
        scratchB: FloatArray,
        scratchS: FloatArray,
    ) {
        val ratio = edge.length / edgePxSpan.coerceAtLeast(1f)
        val rWide = (2f + dDp * 0.62f).times(ratio).roundToInt().coerceIn(0, edge.length)
        val rMid = (1f + dDp * 0.28f).times(ratio).roundToInt().coerceIn(0, edge.length)
        val rSlope = (3f + dDp * 0.35f).times(ratio).roundToInt().coerceIn(0, edge.length)

        edge.sampleSmoothed(u, rWide, scratchA)
        edge.sampleSmoothed(u, rMid, scratchB)
        edge.sampleSlope(u, rSlope, scratchS)

        // RC-03 3-zone continuous transition:
        // Zone 1 (near 0..18dp): preserve calm local edge tone from mid-scale smoothing.
        // Zone 2 (mid 18..56dp): widen spatial blend progressively to dissolve blur bands.
        // Zone 3 (far 56..175dp): converge gently toward clean ambient mean (zero hard outer border).
        val wideT = smoothstep(4f, 52f, dDp) * 0.72f
        val baseR = scratchB[0] + (scratchA[0] - scratchB[0]) * wideT
        val baseG = scratchB[1] + (scratchA[1] - scratchB[1]) * wideT
        val baseB = scratchB[2] + (scratchA[2] - scratchB[2]) * wideT

        // Damped directional slope (clamped continuation of ambient luminance/color temperature).
        val tau = 36f
        val drift = tau * (1f - exp(-dDp / tau)) * 0.12f
        val contR = baseR + (scratchS[0] * drift).coerceIn(-10f, 10f)
        val contG = baseG + (scratchS[1] * drift).coerceIn(-10f, 10f)
        val contB = baseB + (scratchS[2] * drift).coerceIn(-10f, 10f)

        val calm = smoothstep(26f, 165f, dDp) * 0.44f
        out[0] = (contR + (edge.meanR - contR) * calm).coerceIn(0f, 255f)
        out[1] = (contG + (edge.meanG - contG) * calm).coerceIn(0f, 255f)
        out[2] = (contB + (edge.meanB - contB) * calm).coerceIn(0f, 255f)
    }

    private fun index(p: Float, start: Float, size: Float, count: Int) =
        ((p - start) / size * count).toInt().coerceIn(0, count - 1)

    fun sample(stage: PhotoPlane, x: Float, y: Float): Int {
        val out = FloatArray(3)
        val sa = FloatArray(3)
        val sb = FloatArray(3)
        val ss = FloatArray(3)
        val alt = FloatArray(3)
        return sampleInternal(stage, x, y, 0, 0, out, alt, sa, sb, ss)
    }

    private fun sampleInternal(
        stage: PhotoPlane,
        x: Float,
        y: Float,
        ix: Int,
        iy: Int,
        out: FloatArray,
        alt: FloatArray,
        sa: FloatArray,
        sb: FloatArray,
        ss: FloatArray,
    ): Int {
        val box = stage.photo
        val unit = stage.unit.coerceAtLeast(1e-3f)
        val margin = 3f * unit
        if (y >= stage.fadeEnd ||
            (min(x - box.left, box.right - x) > margin && min(y - box.top, box.bottom - y) > margin)
        ) return 0

        val px = x.coerceIn(box.left, box.right)
        val py = y.coerceIn(box.top, box.bottom)
        val dx = if (x < box.left) box.left - x else if (x > box.right) x - box.right else 0f
        val dy = if (y < box.top) box.top - y else if (y > box.bottom) y - box.bottom else 0f
        val ux = index(px, box.left, box.width, width)
        val uy = index(py, box.top, box.height, height)

        val dDp = hypot(dx, dy) / unit
        val hasX = dx > 0f || (min(x - box.left, box.right - x) <= margin && x <= box.left + margin || x >= box.right - margin)
        val hasY = dy > 0f || (min(y - box.top, box.bottom - y) <= margin && y <= box.top + margin || y >= box.bottom - margin)

        if (dx > 0f && dy > 0f) {
            val hEdge = if (x < box.left) leftEdge else rightEdge
            val vEdge = if (y < box.top) topEdge else bottomEdge
            evalEdge(hEdge, uy, dDp, box.height, out, sa, sb, ss)
            evalEdge(vEdge, ux, dDp, box.width, alt, sa, sb, ss)
            val wx = dx * dx
            val wy = dy * dy
            val t = wy / (wx + wy).coerceAtLeast(1e-5f)
            out[0] += (alt[0] - out[0]) * t
            out[1] += (alt[1] - out[1]) * t
            out[2] += (alt[2] - out[2]) * t
        } else if (dx > 0f) {
            val hEdge = if (x < box.left) leftEdge else rightEdge
            evalEdge(hEdge, uy, dDp, box.height, out, sa, sb, ss)
        } else if (dy > 0f) {
            val vEdge = if (y < box.top) topEdge else bottomEdge
            evalEdge(vEdge, ux, dDp, box.width, out, sa, sb, ss)
        } else if (hasX && !hasY) {
            val hEdge = if (x - box.left < box.right - x) leftEdge else rightEdge
            evalEdge(hEdge, uy, 0f, box.height, out, sa, sb, ss)
        } else if (hasY && !hasX) {
            val vEdge = if (y - box.top < box.bottom - y) topEdge else bottomEdge
            evalEdge(vEdge, ux, 0f, box.width, out, sa, sb, ss)
        } else {
            // Smooth continuous 2D corner weight inside the margin (eliminates hard 50/50 corner seam).
            val hEdge = if (x - box.left < box.right - x) leftEdge else rightEdge
            val vEdge = if (y - box.top < box.bottom - y) topEdge else bottomEdge
            evalEdge(hEdge, uy, 0f, box.height, out, sa, sb, ss)
            evalEdge(vEdge, ux, 0f, box.width, alt, sa, sb, ss)
            val distH = min(x - box.left, box.right - x).coerceAtLeast(0f)
            val distV = min(y - box.top, box.bottom - y).coerceAtLeast(0f)
            val penH = (margin - distH).coerceAtLeast(0f)
            val penV = (margin - distV).coerceAtLeast(0f)
            val wH = penH * penH
            val wV = penV * penV
            val t = if (wH + wV > 1e-6f) wV / (wH + wV) else 0.5f
            out[0] += (alt[0] - out[0]) * t
            out[1] += (alt[1] - out[1]) * t
            out[2] += (alt[2] - out[2]) * t
        }

        // Smooth continuous 2D inward edge alpha + fadeStart..fadeEnd bottom dissolve.
        val inwardFade = if (dx == 0f && dy == 0f) {
            val distH = min(x - box.left, box.right - x).coerceIn(0f, margin)
            val distV = min(y - box.top, box.bottom - y).coerceIn(0f, margin)
            val cornerD = hypot((margin - distH).coerceAtLeast(0f), (margin - distV).coerceAtLeast(0f))
            smoothstep(0f, margin, cornerD)
        } else {
            1f
        }
        val alpha = (255f * stage.opacity(y) * inwardFade).roundToInt().coerceIn(0, 255)
        if (alpha == 0) return 0

        // Subtle deterministic hash dither (±0.6 LSB) prevents 8-bit gradient banding.
        val hash = ((ix * 374761393 + iy * 668265263) xor 0x5bf03635)
        val dither = (((hash and 0xFF) / 255f) - 0.5f) * 1.2f
        val r = (out[0] + dither).roundToInt().coerceIn(0, 255)
        val g = (out[1] + dither).roundToInt().coerceIn(0, 255)
        val b = (out[2] + dither).roundToInt().coerceIn(0, 255)
        return (alpha shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun raster(stage: PhotoPlane, w: Int, h: Int): IntArray {
        val colors = IntArray(w * h)
        val v = stage.viewport
        val box = stage.photo
        val margin = 3f * stage.unit
        val out = FloatArray(3)
        val alt = FloatArray(3)
        val sa = FloatArray(3)
        val sb = FloatArray(3)
        val ss = FloatArray(3)

        val xs = FloatArray(w) { (it + 0.5f) * v.width / w }
        var skipStart = w
        var skipEnd = w
        for (i in 0 until w) {
            if (min(xs[i] - box.left, box.right - xs[i]) > margin) {
                if (skipStart == w) skipStart = i
                skipEnd = i + 1
            }
        }

        for (j in 0 until h) {
            val y = (j + 0.5f) * v.height / h
            if (y >= stage.fadeEnd) break
            val skip = if (min(y - box.top, box.bottom - y) > margin) skipStart else w
            val rowOff = j * w
            var i = 0
            while (i < w) {
                if (i == skip) {
                    i = skipEnd
                    continue
                }
                colors[rowOff + i] = sampleInternal(stage, xs[i], y, i, j, out, alt, sa, sb, ss)
                i++
            }
        }
        return colors
    }

    companion object {
        private fun smoothstep(a: Float, b: Float, x: Float): Float {
            if (b <= a) return if (x >= b) 1f else 0f
            val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun boxSmooth1D(src: FloatArray, radius: Int): FloatArray {
            val n = src.size
            if (n <= 1 || radius <= 0) return src.copyOf()
            val prefix = FloatArray(n + 1)
            for (i in 0 until n) prefix[i + 1] = prefix[i] + src[i]
            return FloatArray(n) { i ->
                val l = max(0, i - radius)
                val r = min(n, i + radius + 1)
                (prefix[r] - prefix[l]) / (r - l).coerceAtLeast(1)
            }
        }

        private fun medianOf(values: FloatArray, count: Int): Float {
            if (count <= 0) return 0f
            val copy = values.copyOf(count)
            copy.sort()
            val mid = count / 2
            return if (count % 2 == 1) copy[mid] else (copy[mid - 1] + copy[mid]) * 0.5f
        }

        private fun localGrad(pixels: IntArray, w: Int, h: Int, x: Int, y: Int): Float {
            val x0 = max(0, x - 1)
            val x1 = min(w - 1, x + 1)
            val y0 = max(0, y - 1)
            val y1 = min(h - 1, y + 1)
            val lumX = luma(pixels[y * w + x1]) - luma(pixels[y * w + x0])
            val lumY = luma(pixels[y1 * w + x]) - luma(pixels[y0 * w + x])
            return abs(lumX) + abs(lumY)
        }

        private fun luma(p: Int): Float {
            val r = (p ushr 16) and 255
            val g = (p ushr 8) and 255
            val b = p and 255
            return 0.299f * r + 0.587f * g + 0.114f * b
        }

        private fun buildDilatedMask(
            subjectMask: ByteArray?,
            maskW: Int,
            maskH: Int,
            w: Int,
            h: Int,
        ): BooleanArray? {
            if (subjectMask == null || maskW <= 0 || maskH <= 0 || subjectMask.size < maskW * maskH) {
                return null
            }
            val raw = BooleanArray(w * h)
            var any = false
            for (y in 0 until h) {
                val my = (y * maskH / h).coerceIn(0, maskH - 1)
                val rowOff = my * maskW
                val outOff = y * w
                for (x in 0 until w) {
                    val mx = (x * maskW / w).coerceIn(0, maskW - 1)
                    if ((subjectMask[rowOff + mx].toInt() and 0xFF) != 0) {
                        raw[outOff + x] = true
                        any = true
                    }
                }
            }
            if (!any) return null
            // 1px dilation protects against anti-aliased fish outline bleed in ambient samples.
            val dilated = BooleanArray(w * h)
            for (y in 0 until h) {
                val y0 = max(0, y - 1)
                val y1 = min(h - 1, y + 1)
                for (x in 0 until w) {
                    val x0 = max(0, x - 1)
                    val x1 = min(w - 1, x + 1)
                    var hit = false
                    outer@ for (ny in y0..y1) {
                        val o = ny * w
                        for (nx in x0..x1) {
                            if (raw[o + nx]) {
                                hit = true
                                break@outer
                            }
                        }
                    }
                    dilated[y * w + x] = hit
                }
            }
            return dilated
        }
    }
}

/**
 * Temporary edge pixels for one exact, unmodified, upright bitmap.
 * The early border is never eligible for the scene, inference or a draw receipt.
 */
internal class GalleryBorder private constructor(
    val source: Bitmap,
    val plane: PhotoPlane,
    val edges: Bitmap,
    private val generation: Int,
    private val early: Boolean,
    val maskVersion: Long,
    val display: CaptureBackdrop,
) {
    val surround=FlowR2MainSurround(source,plane.viewport,display.prepare(GalleryLight.assets,plane.fit?.mode==ScanMode.FRAME))
    val glass=ScanGlass(plane)
    fun matches(bitmap: Bitmap, layout: PhotoPlane, expectedMaskVersion: Long = 0L): Boolean =
        !early && source === bitmap && !source.isRecycled &&
            generation == source.generationId && plane == layout && maskVersion == expectedMaskVersion

    companion object {
        fun computeMaskVersion(subjectMask: ByteArray?, maskWidth: Int, maskHeight: Int): Long {
            if (subjectMask == null || maskWidth <= 0 || maskHeight <= 0) return 0L
            var h = 1469598103934665603L
            h = (h xor maskWidth.toLong()) * 1099511628211L
            h = (h xor maskHeight.toLong()) * 1099511628211L
            val step = (subjectMask.size / 128).coerceAtLeast(1)
            var i = 0
            while (i < subjectMask.size) {
                h = (h xor (subjectMask[i].toLong() and 0xFFL)) * 1099511628211L
                i += step
            }
            return if (h == 0L) 1L else h
        }

        fun make(
            bitmap: Bitmap,
            stage: PhotoPlane,
            early: Boolean = false,
            subjectMask: ByteArray? = null,
            maskWidth: Int = 0,
            maskHeight: Int = 0,
            display:CaptureBackdrop=CaptureBackdrop(),
        ): GalleryBorder {
            val id = bitmap.generationId
            val maskVer = computeMaskVersion(subjectMask, maskWidth, maskHeight)
            if (stage.fit!=null) return GalleryBorder(bitmap,stage,bitmap,id,early,maskVer,display)
            // R25.4/RC-03: smooth low-frequency ambient extension runs at compact resolution while
            // the foreground photograph preserves sharp interior pixels with feathered outer edges.
            val limit = if (early) 224f else 512f
            val v = stage.viewport
            val ratio = min(1f, limit / max(v.width, v.height))
            val w = (v.width * ratio).roundToInt().coerceAtLeast(1)
            val h = (v.height * ratio).roundToInt().coerceAtLeast(1)
            val sw = (stage.photo.width * ratio).roundToInt().coerceIn(1, w)
            val sh = (stage.photo.height * ratio).roundToInt().coerceIn(1, h)
            val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
            val pixels = IntArray(sw * sh)
            small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
            if (small !== bitmap) small.recycle()
            val colors = AmbientPhotoExtension(pixels, sw, sh, subjectMask, maskWidth, maskHeight)
                .raster(stage, w, h)
            val edges = Bitmap.createBitmap(colors, w, h, Bitmap.Config.ARGB_8888)
            check(id == bitmap.generationId)
            return GalleryBorder(bitmap, stage, edges, id, early, maskVer,display)
        }
    }
}

/**
 * Pure helper computing smooth photo-edge feather alpha for [ScanPlate] and [GalleryPreview]
 * so the real opaque bitmap never hides the ambient extension's inward feather zone (RC-03).
 */
internal object PhotoEdgeFeather {
    fun alphaAt(
        x: Float,
        y: Float,
        photoLeft: Float,
        photoTop: Float,
        photoRight: Float,
        photoBottom: Float,
        featherPx: Float,
        fadeOpacity: Float,
    ): Float {
        if (featherPx <= 0.1f) return fadeOpacity.coerceIn(0f, 1f)
        val fL = smooth01((x - photoLeft) / featherPx)
        val fR = smooth01((photoRight - x) / featherPx)
        val fT = smooth01((y - photoTop) / featherPx)
        val sideMask = fL * fR * fT
        return (sideMask * fadeOpacity).coerceIn(0f, 1f)
    }

    private fun smooth01(raw: Float): Float {
        val t = raw.coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * Draws [bitmap] into [rect] with smooth left/right/top edge alpha feathering where the
     * photo meets the surrounding ambient extension (`edges`), plus optional vertical bottom fade.
     * Leaves the photo interior strictly 100% opaque.
     */
    fun drawFeatheredPhoto(
        canvas: Canvas,
        bitmap: Bitmap,
        rect: RectF,
        featherPx: Float,
        hasLeftEdge: Boolean,
        hasRightEdge: Boolean,
        hasTopEdge: Boolean,
        bottomFadeStart: Float?,
        bottomFadeEnd: Float?,
        bottomAlphaStops: IntArray?,
    ) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val needsSideFeather = featherPx > 0.5f && (hasLeftEdge || hasRightEdge || hasTopEdge)
        val needsBottomFade = bottomFadeStart != null && bottomFadeEnd != null &&
            bottomAlphaStops != null && rect.bottom > bottomFadeStart
        if (!needsSideFeather && !needsBottomFade) {
            canvas.drawBitmap(bitmap, null, rect, paint)
            return
        }
        val save = canvas.saveLayer(rect, null)
        try {
            canvas.drawBitmap(bitmap, null, rect, paint)
            val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            if (needsSideFeather) {
                val f = featherPx.coerceAtMost(min(rect.width(), rect.height()) * 0.25f)
                val fadeStops = intArrayOf(0x00000000, 0x47000000, 0xB8000000.toInt(), 0xFF000000.toInt())
                val pos = floatArrayOf(0f, 0.33f, 0.67f, 1f)
                if (hasLeftEdge) {
                    maskPaint.shader = LinearGradient(rect.left, 0f, rect.left + f, 0f, fadeStops, pos, Shader.TileMode.CLAMP)
                    canvas.drawRect(rect.left, rect.top, rect.left + f, rect.bottom, maskPaint)
                }
                if (hasRightEdge) {
                    maskPaint.shader = LinearGradient(rect.right, 0f, rect.right - f, 0f, fadeStops, pos, Shader.TileMode.CLAMP)
                    canvas.drawRect(rect.right - f, rect.top, rect.right, rect.bottom, maskPaint)
                }
                if (hasTopEdge) {
                    maskPaint.shader = LinearGradient(0f, rect.top, 0f, rect.top + f, fadeStops, pos, Shader.TileMode.CLAMP)
                    canvas.drawRect(rect.left, rect.top, rect.right, rect.top + f, maskPaint)
                }
            }
            if (needsBottomFade && bottomFadeStart != null && bottomFadeEnd != null && bottomAlphaStops != null) {
                maskPaint.shader = LinearGradient(
                    0f,
                    bottomFadeStart,
                    0f,
                    bottomFadeEnd,
                    bottomAlphaStops,
                    null,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(rect, maskPaint)
            }
        } finally {
            canvas.restoreToCount(save)
        }
    }
}

/** The same frozen scene is used for preview, wait, refraction, wave and fleck colors. */
internal class ScanPlate private constructor(
    val stage: ScanProjection, private val edges: Bitmap, val frozen: Bitmap,
    private val surround:FlowR2MainSurround?, val display:CaptureBackdrop, val lightField:FloatArray,
) {
    private val glass = if (stage.fit != null || stage.radius > 0f) ScanGlass(stage.plane) else null

    fun draw(canvas: Canvas, bitmap: Bitmap, dst: Rect = stage.photo) {
        if (glass != null) {
            glass.draw(canvas,bitmap,requireNotNull(surround),dst)
            return
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val rect = RectF(dst.left, dst.top, dst.right, dst.bottom)
        val v = stage.viewport
        val hasEdges = edges.width > 1 && edges.height > 1 && !edges.isRecycled
        val featherPx = if (hasEdges && !stage.fillsWindow) (6f * stage.unit * (dst.width / stage.photo.width.coerceAtLeast(1f))).coerceAtLeast(1f) else 0f
        if (hasEdges) {
            val edgesDst = if (dst == stage.photo) {
                RectF(0f, 0f, v.width, v.height)
            } else {
                val sx = dst.width / stage.photo.width.coerceAtLeast(1f)
                val sy = dst.height / stage.photo.height.coerceAtLeast(1f)
                val el = dst.left - stage.photo.left * sx
                val et = dst.top - stage.photo.top * sy
                RectF(el, et, el + v.width * sx, et + v.height * sy)
            }
            canvas.drawBitmap(edges, null, edgesDst, paint)
        }
        val bottomStops = if (dst.bottom > stage.fadeStart) {
            IntArray(33) {
                (255 * stage.opacity(stage.fadeStart + (stage.fadeEnd - stage.fadeStart) * it / 32))
                    .roundToInt() shl 24
            }
        } else null
        PhotoEdgeFeather.drawFeatheredPhoto(
            canvas = canvas,
            bitmap = bitmap,
            rect = rect,
            featherPx = featherPx,
            hasLeftEdge = hasEdges && dst.left > 1f,
            hasRightEdge = hasEdges && dst.right < v.width - 1f,
            hasTopEdge = hasEdges && dst.top > 1f,
            bottomFadeStart = if (bottomStops != null) stage.fadeStart else null,
            bottomFadeEnd = if (bottomStops != null) stage.fadeEnd else null,
            bottomAlphaStops = bottomStops,
        )
    }

    /** Rebuild the entire plate before revealing the cutout. A coarse detection box
     * alone cannot remove a corner. Only opaque samples in the source mask count. */
    fun protect(bitmap:Bitmap, cut:Bitmap, bounds:Rect):ScanPlate {
        if (!stage.framed || stage.radius<=0f || stage.safeRadius(bounds.left,bounds.top,bounds.right,bounds.bottom)>=stage.radius)
            return this
        val row=IntArray(cut.width)
        var r=stage.radius
        for (y in 0 until cut.height) {
            val top=bounds.top+y
            if (minOf(top,stage.sourceHeight-top-1)*stage.sourceToWindow.scale>=r) continue
            cut.getPixels(row,0,cut.width,0,y,cut.width,1)
            val l=row.indexOfFirst { (it ushr 24)!=0 }
            if (l<0) continue
            val right=row.indexOfLast { (it ushr 24)!=0 }+1
            r=minOf(r,stage.safeRadius(bounds.left+l,top,bounds.left+right,top+1))
            if (r==0f) break
        }
        return if (r>=stage.radius) this else prepare(stage.shrink(r),bitmap,display=display)
    }

    // A retry may rebind only the immutable pre-inference pixels. Never carry a mask, ROI or wave.
    fun retry(owner: ScanOwner): ScanPlate? {
        val prior = stage.owner
        if (prior.image != owner.image || prior.sha != owner.sha || prior.version != owner.version ||
            stage.protection != null) return null
        val next = ScanProjection.bind(owner,stage.sourceWidth,stage.sourceHeight,stage.plane)
        if(next.framed && surround==null || next.plane!=stage.plane) return null
        return ScanPlate(next, edges, frozen,surround,display,lightField)
    }

    companion object {
        fun prepare(stage: ScanProjection, bitmap: Bitmap, ready: GalleryBorder? = null, display:CaptureBackdrop=ready?.display ?: CaptureBackdrop()): ScanPlate {
            val v = stage.viewport
            val edges = if (stage.fit!=null) bitmap else if (ready != null && ready.matches(bitmap, stage.plane)) {
                ready.edges
            } else {
                val limit = 512f
                val ratio = min(1f, limit / max(v.width, v.height))
                val ew = (v.width * ratio).roundToInt().coerceAtLeast(1)
                val eh = (v.height * ratio).roundToInt().coerceAtLeast(1)
                val sw = (stage.photo.width * ratio).roundToInt().coerceIn(1, ew)
                val sh = (stage.photo.height * ratio).roundToInt().coerceIn(1, eh)
                val small = Bitmap.createScaledBitmap(bitmap, sw, sh, true)
                val pixels = IntArray(sw * sh)
                small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
                if (small !== bitmap) small.recycle()
                val colors = AmbientPhotoExtension(pixels, sw, sh).raster(stage.plane, ew, eh)
                Bitmap.createBitmap(colors, ew, eh, Bitmap.Config.ARGB_8888)
            }
            val w = (v.width * minOf(1f, 896f / max(v.width, v.height))).toInt().coerceAtLeast(1)
            val h = (v.height * minOf(1f, 896f / max(v.width, v.height))).toInt().coerceAtLeast(1)
            val surface = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val surround=if(stage.fit==null && stage.radius<=0f) null else ready?.takeIf { it.display===display && it.matches(bitmap,stage.plane) }?.surround
                ?: FlowR2MainSurround(bitmap,v,display.prepare(GalleryLight.assets,stage.framed))
            val values=if (stage.framed) {
                val tiny=Bitmap.createScaledBitmap(bitmap,16,16,true)
                FloatArray(256) {
                    val c=tiny.getPixel(it%16,it/16)
                    (((c shr 16) and 255)+2*((c shr 8) and 255)+(c and 255))/1020f
                }.also { if (tiny!==bitmap) tiny.recycle() }
            } else FloatArray(0)
            val plate = ScanPlate(stage, edges, surface,surround,display,values)
            val canvas = Canvas(surface)
            val bg = SharedAquaGlassPlate.current()?.asAndroidBitmap()
            if (bg != null) {
                val scale = max(w.toFloat() / bg.width, h.toFloat() / bg.height)
                val x = (w - bg.width * scale) / 2
                val y = (h - bg.height * scale) / 2
                canvas.drawBitmap(bg, null, RectF(x, y, w - x, h - y), Paint(Paint.FILTER_BITMAP_FLAG))
            } else {
                val fallback = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h.toFloat(),
                        intArrayOf(0xFF9EE6EA.toInt(), 0xFF6FD3DD.toInt(), 0xFF2FA4B6.toInt()),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fallback)
            }
            canvas.scale(w / v.width, h / v.height)
            plate.draw(canvas, bitmap)
            if (com.yujian.ai.recognition.ui.BuildConfig.DEBUG)
                android.util.Log.d("Capture03","frozen token=${display.token} key=${display.effective} radius=${stage.radius}")
            return plate
        }
    }
}
