package com.yujian.ai.ui.recognition

import android.graphics.Bitmap
import android.graphics.Color
import com.yujian.ai.ai.subject.BoundaryTerminationReason
import com.yujian.ai.ai.subject.SlimSamContourGeometry
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Builds a simplified body silhouette only from foreground pixels in the accepted SlimSAM mask. */
internal object RecognitionCoarseFishContourExtractor {
    data class Extraction(
        val segments: List<RecognitionContourSegment>,
        val sourceForegroundPixels: Int,
        val retainedForegroundPixels: Int,
        val openingRadiusPx: Int,
        val rawPointCount: Int,
        val simplifiedPointCount: Int,
        val traceClosed: Boolean,
        val terminationReason: BoundaryTerminationReason,
        val truncatedAtImageEdge: Boolean = false,
    ) {
        val validClosedPath: Boolean
            get() = !truncatedAtImageEdge && traceClosed && terminationReason == BoundaryTerminationReason.RETURNED_TO_START &&
                segments.size >= MIN_PATH_SEGMENTS && segments.firstOrNull()?.beginsContour == true &&
                segments.lastOrNull()?.closesContour == true && segments.count { it.beginsContour } == 1 &&
                segments.count { it.closesContour } == 1 && segments.all(::isNormalizedFinite)
    }

    fun extract(bitmap: Bitmap, threshold: Int = MASK_ALPHA_THRESHOLD): Extraction {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 1 || height <= 1) return invalid()
        val pixels = Math.multiplyExact(width, height)
        val alpha = ByteArray(pixels)
        val row = IntArray(width)
        for (y in 0 until height) {
            bitmap.getPixels(row, 0, width, 0, y, width, 1)
            val offset = y * width
            for (x in 0 until width) alpha[offset + x] = Color.alpha(row[x]).toByte()
        }
        return extract(width, height, alpha, threshold)
    }

    fun extract(width: Int, height: Int, alpha: ByteArray, threshold: Int = MASK_ALPHA_THRESHOLD): Extraction {
        if (width <= 1 || height <= 1 || alpha.size != width * height) return invalid()
        val thresholdValue = threshold.coerceIn(1, 254)
        val binaryMask = ByteArray(alpha.size) { index ->
            if ((alpha[index].toInt() and 0xff) >= thresholdValue) 0xff.toByte() else 0
        }
        val sourceComponent = SlimSamContourGeometry.getLargestConnectedComponent(binaryMask, width, height)
        binaryMask.fill(0)
        if (sourceComponent.pixelCount < MIN_COMPONENT_PIXELS) {
            sourceComponent.cleanMask.fill(0)
            return invalid(sourcePixels = sourceComponent.pixelCount)
        }
        if (touchesTruncationMargin(sourceComponent.cleanMask, width, height)) {
            sourceComponent.cleanMask.fill(0)
            return invalid(sourcePixels = sourceComponent.pixelCount, truncatedAtImageEdge = true)
        }

        // A small cross-shaped opening prunes narrow fin rays and isolated mask whiskers while
        // keeping every resulting foreground pixel inside the original connected Mask component.
        val radius = openingRadius(width, height)
        val opened = openCross(sourceComponent.cleanMask, width, height, radius)
        sourceComponent.cleanMask.fill(0)
        val bodyComponent = SlimSamContourGeometry.getLargestConnectedComponent(opened, width, height)
        opened.fill(0)
        val minimumRetained = max(MIN_COMPONENT_PIXELS, (sourceComponent.pixelCount * MIN_RETAINED_AREA_RATIO).roundToInt())
        if (bodyComponent.pixelCount < minimumRetained) {
            bodyComponent.cleanMask.fill(0)
            return invalid(sourcePixels = sourceComponent.pixelCount, retainedPixels = bodyComponent.pixelCount, radius = radius)
        }

        val trace = SlimSamContourGeometry.extractBoundaryTrace(
            bodyComponent.cleanMask,
            width,
            height,
            bodyComponent.startX,
            bodyComponent.startY,
        )
        val tolerance = max(BASE_SIMPLIFICATION_TOLERANCE_PX, minOf(width, height) * SIMPLIFICATION_SCALE)
        val contour = trace.takeIf { it.traceClosed && it.terminationReason == BoundaryTerminationReason.RETURNED_TO_START }
            ?.let { SlimSamContourGeometry.contourFromBoundaryTrace(it, tolerance, COARSE_SMOOTHING_PASSES) }
        bodyComponent.cleanMask.fill(0)
        if (trace.points.size < MIN_TRACE_POINTS || contour == null) {
            return Extraction(
                segments = emptyList(),
                sourceForegroundPixels = sourceComponent.pixelCount,
                retainedForegroundPixels = bodyComponent.pixelCount,
                openingRadiusPx = radius,
                rawPointCount = trace.points.size,
                simplifiedPointCount = contour?.simplifiedPointCount ?: 0,
                traceClosed = trace.traceClosed,
                terminationReason = trace.terminationReason,
            )
        }

        val points = contour.simplifiedPoints
        val segments = contour.bezierSegments.mapIndexed { index, bezier ->
            val start = points[index]
            val end = points[(index + 1) % points.size]
            fun normalized(value: Float, dimension: Int) = (value / dimension).coerceIn(0f, 1f)
            RecognitionContourSegment(
                startX = normalized(start.x, width),
                startY = normalized(start.y, height),
                endX = normalized(end.x, width),
                endY = normalized(end.y, height),
                control1X = normalized(bezier.control1X, width),
                control1Y = normalized(bezier.control1Y, height),
                control2X = normalized(bezier.control2X, width),
                control2Y = normalized(bezier.control2Y, height),
                beginsContour = index == 0,
                closesContour = index == contour.bezierSegments.lastIndex,
            )
        }
        return Extraction(
            segments = segments,
            sourceForegroundPixels = sourceComponent.pixelCount,
            retainedForegroundPixels = bodyComponent.pixelCount,
            openingRadiusPx = radius,
            rawPointCount = contour.rawPointCount,
            simplifiedPointCount = contour.simplifiedPointCount,
            traceClosed = trace.traceClosed,
            terminationReason = trace.terminationReason,
        )
    }

    private fun openCross(mask: ByteArray, width: Int, height: Int, radius: Int): ByteArray {
        var eroded = mask.copyOf()
        repeat(radius) { eroded = erodeCrossOnce(eroded, width, height) }
        var dilated = eroded
        repeat(radius) { dilated = dilateCrossOnce(dilated, width, height) }
        return dilated
    }

    /** Refuse to present a closed body when the accepted Mask runs into the photo boundary. */
    private fun touchesTruncationMargin(mask: ByteArray, width: Int, height: Int): Boolean {
        val margin = max(MIN_EDGE_CLEARANCE_PX, ceil(minOf(width, height) * EDGE_CLEARANCE_SCALE).toInt())
        for (y in 0 until margin.coerceAtMost(height)) {
            for (x in 0 until width) {
                if (mask[y * width + x].toInt() != 0 || mask[(height - 1 - y) * width + x].toInt() != 0) return true
            }
        }
        for (x in 0 until margin.coerceAtMost(width)) {
            for (y in 0 until height) {
                if (mask[y * width + x].toInt() != 0 || mask[y * width + width - 1 - x].toInt() != 0) return true
            }
        }
        return false
    }

    private fun erodeCrossOnce(source: ByteArray, width: Int, height: Int): ByteArray {
        val output = ByteArray(source.size)
        for (y in 1 until height - 1) {
            for (x in 1 until width - 1) {
                val index = y * width + x
                if (source[index].toInt() != 0 && source[index - 1].toInt() != 0 &&
                    source[index + 1].toInt() != 0 && source[index - width].toInt() != 0 &&
                    source[index + width].toInt() != 0
                ) output[index] = 0xff.toByte()
            }
        }
        return output
    }

    private fun dilateCrossOnce(source: ByteArray, width: Int, height: Int): ByteArray {
        val output = ByteArray(source.size)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val index = y * width + x
                val present = source[index].toInt() != 0 ||
                    (x > 0 && source[index - 1].toInt() != 0) ||
                    (x < width - 1 && source[index + 1].toInt() != 0) ||
                    (y > 0 && source[index - width].toInt() != 0) ||
                    (y < height - 1 && source[index + width].toInt() != 0)
                if (present) output[index] = 0xff.toByte()
            }
        }
        return output
    }

    private fun openingRadius(width: Int, height: Int): Int =
        ceil(minOf(width, height) * OPENING_RADIUS_SCALE).roundToInt().coerceIn(1, MAX_OPENING_RADIUS_PX)

    private fun isNormalizedFinite(segment: RecognitionContourSegment): Boolean = listOf(
        segment.startX, segment.startY, segment.endX, segment.endY,
        segment.control1X, segment.control1Y, segment.control2X, segment.control2Y,
    ).all { it.isFinite() && it in 0f..1f }

    private fun invalid(
        sourcePixels: Int = 0,
        retainedPixels: Int = 0,
        radius: Int = 0,
        rawPoints: Int = 0,
        reason: BoundaryTerminationReason = BoundaryTerminationReason.INVALID_INPUT,
        truncatedAtImageEdge: Boolean = false,
    ) = Extraction(
        segments = emptyList(),
        sourceForegroundPixels = sourcePixels,
        retainedForegroundPixels = retainedPixels,
        openingRadiusPx = radius,
        rawPointCount = rawPoints,
        simplifiedPointCount = 0,
        traceClosed = false,
        terminationReason = reason,
        truncatedAtImageEdge = truncatedAtImageEdge,
    )

    private const val MASK_ALPHA_THRESHOLD = 128
    private const val MIN_COMPONENT_PIXELS = 60
    private const val MIN_TRACE_POINTS = 8
    private const val MIN_PATH_SEGMENTS = 3
    private const val MAX_OPENING_RADIUS_PX = 6
    private const val MIN_EDGE_CLEARANCE_PX = 2
    private const val EDGE_CLEARANCE_SCALE = .015f
    private const val OPENING_RADIUS_SCALE = .01f
    private const val MIN_RETAINED_AREA_RATIO = .25f
    private const val BASE_SIMPLIFICATION_TOLERANCE_PX = 2.2f
    private const val SIMPLIFICATION_SCALE = .012f
    private const val COARSE_SMOOTHING_PASSES = 2
}
