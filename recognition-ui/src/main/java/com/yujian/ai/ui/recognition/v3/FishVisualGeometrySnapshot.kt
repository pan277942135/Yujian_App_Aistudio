package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Immutable side-channel visual geometry snapshot carried from R4 Reveal → Result Handoff → Save.
 *
 * Contains NO `Bitmap`, NO `Activity`, NO raw mask PNG, and NO personal data: only a compact
 * deep-copied cubic Bézier contour (`<= 128 KiB`, Float32 LE, 32 B/segment), identity hashes,
 * upright dimensions, EXIF orientation, and the sealed two-loop draw receipt.
 */
data class FishVisualGeometrySnapshot(
    val schema: Int = SCHEMA_VERSION,
    val attemptId: String,
    val imageId: String,
    val sourceVersion: String,
    val uprightWidthPx: Int,
    val uprightHeightPx: Int,
    val exifOrientation: Int,
    val roiLeft: Float,
    val roiTop: Float,
    val roiRight: Float,
    val roiBottom: Float,
    /** Normalized Float32 LE encoded cubic segments (`sx,sy,c1x,c1y,c2x,c2y,ex,ey` per 32 bytes). */
    val pathBytes: ByteArray,
    val segmentCount: Int,
    val pathSha256: String,
    val contourSha256: String,
    val closed: Boolean,
    val positiveArea: Float,
    val centroidX: Float,
    val centroidY: Float,
    val isVerticalFish: Boolean,
    val receipt: FishDrawReceiptCollector.TwoLoopReceipt?,
    val algorithmVersion: String = ALGORITHM_VERSION,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FishVisualGeometrySnapshot) return false
        return contourSha256 == other.contourSha256 &&
            attemptId == other.attemptId &&
            imageId == other.imageId &&
            sourceVersion == other.sourceVersion &&
            receipt == other.receipt
    }

    override fun hashCode(): Int {
        var h = contourSha256.hashCode()
        h = 31 * h + attemptId.hashCode()
        h = 31 * h + imageId.hashCode()
        return h
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val ALGORITHM_VERSION = "r4_contour_v1"
        const val BYTES_PER_SEGMENT = 32
        const val MAX_SEGMENTS = 4096
        const val MAX_PATH_BYTES = MAX_SEGMENTS * BYTES_PER_SEGMENT
        const val SEAM_TOLERANCE = 1e-4f
        const val HANDLE_MARGIN = 0.05f
        const val MIN_ABS_AREA = 1e-4f

        /**
         * Deep-copies and strictly validates a [FishSubjectContourGeometry] in normalized `[0,1]`
         * upright image space. Returns `null` if any segment is non-finite, out of bounds, open,
         * empty, degenerate, or exceeds `128 KiB`.
         */
        fun capture(
            contour: FishSubjectContourGeometry,
            attemptId: String,
            imageId: String,
            sourceVersion: String,
            uprightWidthPx: Int,
            uprightHeightPx: Int,
            exifOrientation: Int,
            roiLeft: Float,
            roiTop: Float,
            roiRight: Float,
            roiBottom: Float,
        ): FishVisualGeometrySnapshot? {
            if (attemptId.isBlank() || imageId.isBlank()) return null
            if (uprightWidthPx <= 0 || uprightHeightPx <= 0) return null
            val segs = contour.segments
            if (segs.isEmpty() || segs.size > MAX_SEGMENTS) return null

            val buf = ByteBuffer.allocate(segs.size * BYTES_PER_SEGMENT).order(ByteOrder.LITTLE_ENDIAN)
            var minX = Float.POSITIVE_INFINITY
            var maxX = Float.NEGATIVE_INFINITY
            var minY = Float.POSITIVE_INFINITY
            var maxY = Float.NEGATIVE_INFINITY
            var signedArea = 0.0
            var cxAcc = 0.0
            var cyAcc = 0.0

            for (s in segs) {
                val vals = floatArrayOf(
                    s.startX, s.startY,
                    s.control1X, s.control1Y,
                    s.control2X, s.control2Y,
                    s.endX, s.endY,
                )
                for (v in vals) {
                    if (!v.isFinite()) return null
                }
                if (s.startX !in -0.001f..1.001f || s.startY !in -0.001f..1.001f) return null
                if (s.endX !in -0.001f..1.001f || s.endY !in -0.001f..1.001f) return null
                if (s.control1X !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN) ||
                    s.control1Y !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN) ||
                    s.control2X !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN) ||
                    s.control2Y !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN)
                ) return null

                for (v in vals) buf.putFloat(v)

                val x0 = s.startX.toDouble()
                val y0 = s.startY.toDouble()
                val x1 = s.endX.toDouble()
                val y1 = s.endY.toDouble()
                val cross = x0 * y1 - x1 * y0
                signedArea += cross
                cxAcc += (x0 + x1) * cross
                cyAcc += (y0 + y1) * cross

                if (s.startX < minX) minX = s.startX
                if (s.startX > maxX) maxX = s.startX
                if (s.startY < minY) minY = s.startY
                if (s.startY > maxY) maxY = s.startY
                if (s.endX < minX) minX = s.endX
                if (s.endX > maxX) maxX = s.endX
                if (s.endY < minY) minY = s.endY
                if (s.endY > maxY) maxY = s.endY
            }

            val first = segs.first()
            val last = segs.last()
            val closed = abs(first.startX - last.endX) <= SEAM_TOLERANCE &&
                abs(first.startY - last.endY) <= SEAM_TOLERANCE
            if (!closed) return null

            val area = abs(signedArea * 0.5).toFloat()
            if (!area.isFinite() || area < MIN_ABS_AREA) return null

            val normArea = signedArea * 0.5
            val cx = if (abs(normArea) > 1e-7) (cxAcc / (6.0 * normArea)).toFloat().coerceIn(0f, 1f) else (minX + maxX) * 0.5f
            val cy = if (abs(normArea) > 1e-7) (cyAcc / (6.0 * normArea)).toFloat().coerceIn(0f, 1f) else (minY + maxY) * 0.5f
            val spanW = (maxX - minX) * uprightWidthPx
            val spanH = (maxY - minY) * uprightHeightPx
            val isVertical = spanH > spanW * 1.12f

            val bytes = buf.array()
            val pathSha = sha256Hex(bytes)
            val contourMeta = "$SCHEMA_VERSION|$ALGORITHM_VERSION|$uprightWidthPx|$uprightHeightPx|$exifOrientation|$pathSha"
            val contourSha = sha256Hex(contourMeta.toByteArray(Charsets.UTF_8))

            return FishVisualGeometrySnapshot(
                schema = SCHEMA_VERSION,
                attemptId = attemptId,
                imageId = imageId,
                sourceVersion = sourceVersion,
                uprightWidthPx = uprightWidthPx,
                uprightHeightPx = uprightHeightPx,
                exifOrientation = exifOrientation.coerceIn(1, 8),
                roiLeft = roiLeft,
                roiTop = roiTop,
                roiRight = roiRight,
                roiBottom = roiBottom,
                pathBytes = bytes,
                segmentCount = segs.size,
                pathSha256 = pathSha,
                contourSha256 = contourSha,
                closed = true,
                positiveArea = area,
                centroidX = cx,
                centroidY = cy,
                isVerticalFish = isVertical,
                receipt = null,
            )
        }

        /** Decodes validated Float32 LE path bytes back into cubic segment float tuples (`8` floats each). */
        fun decodeSegments(pathBytes: ByteArray): FloatArray? {
            if (pathBytes.isEmpty() || pathBytes.size > MAX_PATH_BYTES || pathBytes.size % BYTES_PER_SEGMENT != 0) {
                return null
            }
            val count = pathBytes.size / 4
            val out = FloatArray(count)
            val buf = ByteBuffer.wrap(pathBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until count) {
                val v = buf.getFloat()
                if (!v.isFinite()) return null
                out[i] = v
            }
            return out
        }

        /** Validates decoded path bytes integrity (length, bounds, seam closure, positive area). */
        fun validatePathBytes(pathBytes: ByteArray): Boolean {
            val floats = decodeSegments(pathBytes) ?: return false
            val segs = floats.size / 8
            if (segs !in 1..MAX_SEGMENTS) return false
            var area = 0.0
            for (i in 0 until segs) {
                val o = i * 8
                val sx = floats[o]
                val sy = floats[o + 1]
                val c1x = floats[o + 2]
                val c1y = floats[o + 3]
                val c2x = floats[o + 4]
                val c2y = floats[o + 5]
                val ex = floats[o + 6]
                val ey = floats[o + 7]
                if (sx !in -0.001f..1.001f || sy !in -0.001f..1.001f) return false
                if (ex !in -0.001f..1.001f || ey !in -0.001f..1.001f) return false
                if (c1x !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN) ||
                    c1y !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN) ||
                    c2x !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN) ||
                    c2y !in -HANDLE_MARGIN..(1f + HANDLE_MARGIN)
                ) return false
                area += (sx.toDouble() * ey.toDouble() - ex.toDouble() * sy.toDouble())
            }
            val firstX = floats[0]
            val firstY = floats[1]
            val lastX = floats[(segs - 1) * 8 + 6]
            val lastY = floats[(segs - 1) * 8 + 7]
            if (abs(firstX - lastX) > SEAM_TOLERANCE || abs(firstY - lastY) > SEAM_TOLERANCE) return false
            return abs(area * 0.5) >= MIN_ABS_AREA.toDouble()
        }

        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            val chars = CharArray(digest.size * 2)
            val hex = "0123456789abcdef"
            for (i in digest.indices) {
                val b = digest[i].toInt() and 0xFF
                chars[i * 2] = hex[b ushr 4]
                chars[i * 2 + 1] = hex[b and 0x0F]
            }
            return String(chars)
        }
    }
}
