package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.subject.FishContourGeometry
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.ImmutableMaskBytes
import com.yujian.ai.ai.subject.PixelBox

/** The half-open foreground lives on pixel edges. Its mass lies at pixel centres. */
internal data class MaskForeground(
    val gridWidth: Int,
    val gridHeight: Int,
    val box: PixelBox,
    val centroid: Offset,
    val count: Int,
    val edgeCut: Boolean,
) {
    val bounds = Rect(
        box.x1.toFloat() / gridWidth, box.y1.toFloat() / gridHeight,
        box.x2.toFloat() / gridWidth, box.y2.toFloat() / gridHeight,
    )
    val coverage = count.toFloat() / (box.width * box.height)

    /** Pad by the support of bilinear sampling. Round outwards once in photo space. */
    fun crop(width: Int, height: Int): PixelBox {
        fun start(x: Int, size: Int, grid: Int) =
            ((2L * x - 1).coerceAtLeast(0) * size / (2L * grid)).toInt()
        fun end(x: Int, size: Int, grid: Int) =
            (((2L * x + 1) * size + 2L * grid - 1) / (2L * grid)).coerceAtMost(size.toLong()).toInt()
        return PixelBox(
            start(box.x1, width, gridWidth), start(box.y1, height, gridHeight),
            end(box.x2, width, gridWidth), end(box.y2, height, gridHeight),
        )
    }
}

/** Compare like with like. A smoothed cubic's control hull is not the support of a raster mask. */
internal object MaskGuard {
    fun verify(
        pixels: IntArray,
        width: Int,
        height: Int,
        source: ImmutableMaskBytes,
        contour: FishSubjectContourGeometry,
        diagnostic: (String) -> Unit,
    ): MaskForeground? {
        fun reject(reason: String): MaskForeground? {
            diagnostic("A3 first=$reason")
            return null
        }
        if (width != contour.maskGridWidth || height != contour.maskGridHeight ||
            source.size != pixels.size || !contour.isComplete()) return reject("GRID_OR_CONTOUR")
        val bytes = source.copyToByteArray()
        try {
            if (ScanAssetLink.sha256(bytes) != contour.canonicalMaskContentSha256) return reject("BINARY_SHA")
            val shape = measure(pixels, width, height, bytes) ?: return reject("INVALID_FOREGROUND")
            // The producer gave us the immutable largest component, not the thresholded probability
            // plane. Row-major tracing uses exactly the same first foreground pixel as that producer.
            val trace = FishContourGeometry.extractBoundaryTrace(bytes, width, height)
            val regenerated = FishContourGeometry.buildTrustedContourGeometry(
                width, height, trace, contour.canonicalMaskContentSha256,
            )
            if (regenerated != contour) return reject("CONTOUR_CONTENT")
            diagnostic("A3 verified=true count=${shape.count} raw=${shape.box} edgeCut=${shape.edgeCut}")
            return shape
        } finally {
            bytes.fill(0)
        }
    }

    fun measure(px: IntArray, w: Int, h: Int, canonical: ByteArray? = null): MaskForeground? {
        if (w < 2 || h < 2 || w.toLong() * h != px.size.toLong() ||
            (canonical != null && canonical.size != px.size)) return null
        var l = w
        var t = h
        var r = 0
        var b = 0
        var count = 0
        var sumX = 0L
        var sumY = 0L
        for (i in px.indices) {
            val pixel = px[i]
            if (pixel != 0 && pixel != -1) return null
            if (canonical != null && canonical[i].toInt() != pixel) return null
            if (pixel == 0) continue
            val x = i % w
            val y = i / w
            l = minOf(l, x)
            t = minOf(t, y)
            r = maxOf(r, x + 1)
            b = maxOf(b, y + 1)
            sumX += x
            sumY += y
            count++
        }
        if (count < 4 || count >= (r - l) * (b - t)) return null
        val centroid = Offset(
            ((sumX.toDouble() / count + .5) / w).toFloat(),
            ((sumY.toDouble() / count + .5) / h).toFloat(),
        )
        val bounds = Rect(l.toFloat() / w, t.toFloat() / h, r.toFloat() / w, b.toFloat() / h)
        return MaskForeground(w, h, PixelBox(l, t, r, b), centroid, count, cutAcrossEdge(px, w, h, bounds))
    }

    /** Only accepts a same-grid foreground box; callers with a path must verify its provenance. */
    fun accepts(px: IntArray, w: Int, h: Int, bounds: Rect) = measure(px, w, h)?.bounds == bounds

    /** A tangent fin can touch a border. Reject an extended, flat cross-section at a source edge. */
    fun cutAcrossEdge(px: IntArray, w: Int, h: Int, bounds: Rect): Boolean {
        fun spans(offset: Int, stride: Int, size: Int, extent: Float): Boolean {
            var run = 0
            for (index in 0 until size) {
                run = if (px[offset + index * stride] == -1) run + 1 else 0
                if (run >= maxOf(4f, .22f * extent)) return true
            }
            return false
        }
        return spans(0, 1, w, w * bounds.width) || spans((h - 1) * w, 1, w, w * bounds.width) ||
            spans(0, w, h, h * bounds.height) || spans(w - 1, w, h, h * bounds.height)
    }
}
