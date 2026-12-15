package com.yujian.ai.ai.subject.segmentation

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

data class SegmentationMaskStatistics(
    val width: Int,
    val height: Int,
    val minimum: Float,
    val maximum: Float,
    val mean: Double,
    val nonZeroPixelCount: Int,
    val foregroundPixelCountAtPointFive: Int,
    val sha256: String,
)

/** Owns a copied Float32 confidence mask. Closing clears its backing array exactly once. */
class SegmentationMaskBuffer private constructor(
    val width: Int,
    val height: Int,
    data: FloatArray,
    private val onClosed: (() -> Unit)?,
) : AutoCloseable {
    private val closed = AtomicBoolean(false)
    private var values: FloatArray? = data
    val statistics: SegmentationMaskStatistics = computeStatistics(width, height, data)

    fun copyValues(): FloatArray = synchronized(this) {
        check(!closed.get()) { "SEGMENTATION_MASK_CLOSED" }
        requireNotNull(values).copyOf()
    }

    fun probabilityAt(index: Int): Float = synchronized(this) {
        check(!closed.get()) { "SEGMENTATION_MASK_CLOSED" }
        requireNotNull(values)[index]
    }

    val isClosed: Boolean get() = closed.get()

    override fun close() {
        var callback: (() -> Unit)? = null
        synchronized(this) {
            if (!closed.compareAndSet(false, true)) return
            values?.fill(0f)
            values = null
            callback = onClosed
        }
        callback?.invoke()
    }

    companion object {
        fun validated(
            width: Int,
            height: Int,
            values: FloatArray,
            onClosed: (() -> Unit)? = null,
        ): SegmentationMaskBuffer {
            require(width > 0 && height > 0) { "SEGMENTATION_MASK_DIMENSIONS_INVALID" }
            val expected = width.toLong() * height.toLong()
            require(expected <= Int.MAX_VALUE && values.size.toLong() == expected) {
                "SEGMENTATION_MASK_LENGTH_MISMATCH:expected=$expected:actual=${values.size}"
            }
            require(values.all { it.isFinite() }) { "SEGMENTATION_MASK_NON_FINITE_VALUE" }
            require(values.all { it in 0f..1f }) { "SEGMENTATION_MASK_VALUE_OUT_OF_RANGE" }
            require(values.any { it > 0f }) { "SEGMENTATION_MASK_EMPTY" }
            return SegmentationMaskBuffer(width, height, values.copyOf(), onClosed)
        }

        private fun computeStatistics(width: Int, height: Int, values: FloatArray): SegmentationMaskStatistics {
            var min = Float.POSITIVE_INFINITY
            var max = Float.NEGATIVE_INFINITY
            var sum = 0.0
            var nonZero = 0
            var foreground = 0
            val digest = MessageDigest.getInstance("SHA-256")
            val chunk = ByteBuffer.allocate(64 * 1024).order(ByteOrder.LITTLE_ENDIAN)
            values.forEach { value ->
                if (chunk.remaining() < Float.SIZE_BYTES) {
                    digest.update(chunk.array(), 0, chunk.position())
                    chunk.clear()
                }
                chunk.putFloat(value)
                min = minOf(min, value)
                max = maxOf(max, value)
                sum += value.toDouble()
                if (value > 0f) nonZero++
                if (value >= 0.5f) foreground++
            }
            if (chunk.position() > 0) digest.update(chunk.array(), 0, chunk.position())
            val sha = digest.digest().joinToString("") { "%02x".format(it) }
            return SegmentationMaskStatistics(
                width = width,
                height = height,
                minimum = min,
                maximum = max,
                mean = sum / values.size,
                nonZeroPixelCount = nonZero,
                foregroundPixelCountAtPointFive = foreground,
                sha256 = sha,
            )
        }
    }
}

data class SegmentationResult(
    val identity: SegmentationRequestIdentity,
    val engine: SegmentationEngineKind,
    val modelSha256: String?,
    val inputMetadata: SegmentationInputMetadata,
    val timings: SegmentationPhaseTimings,
    val mask: SegmentationMaskBuffer,
) : AutoCloseable {
    override fun close() = mask.close()
}
