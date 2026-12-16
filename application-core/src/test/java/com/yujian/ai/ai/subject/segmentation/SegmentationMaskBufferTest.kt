package com.yujian.ai.ai.subject.segmentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SegmentationMaskBufferTest {
    @Test
    fun ownsFloat32CopyAndClearsItExactlyOnceOnClose() {
        val source = floatArrayOf(.1f, .7f, .9f, .2f)
        var releaseCallbacks = 0
        val buffer = SegmentationMaskBuffer.validated(2, 2, source) { releaseCallbacks++ }
        source.fill(0f)

        assertEquals(.7f, buffer.probabilityAt(1), 0f)
        assertEquals(2, buffer.statistics.foregroundPixelCountAtPointFive)
        assertEquals(64, buffer.statistics.sha256.length)
        assertNotEquals("all-zero source must not replace the owned model mask", 0f, buffer.statistics.maximum)

        buffer.close()
        buffer.close()
        assertTrue(buffer.isClosed)
        assertEquals(1, releaseCallbacks)
        assertTrue(runCatching { buffer.copyValues() }.exceptionOrNull()?.message.orEmpty().contains("SEGMENTATION_MASK_CLOSED"))
    }

    @Test
    fun rejectsMalformedFloat32OutputsBeforeTheyCanBecomeTrustedMasks() {
        listOf(
            floatArrayOf(.1f, Float.NaN),
            floatArrayOf(.1f, Float.POSITIVE_INFINITY),
            floatArrayOf(-.01f, .8f),
            floatArrayOf(.1f, 1.01f),
            floatArrayOf(0f, 0f),
        ).forEach { values ->
            assertFalse(runCatching { SegmentationMaskBuffer.validated(2, 1, values) }.isSuccess)
        }
        assertFalse(runCatching { SegmentationMaskBuffer.validated(2, 2, floatArrayOf(.4f)) }.isSuccess)
    }
}
