package com.yujian.ai.ai.subject

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FastFishSubjectSegmenterTest {
    @Test
    fun absentModelFailsClosedWithoutProducingMaskOrQualityEvidence() {
        val segmenter = FastFishSubjectSegmenter()
        val result = fishSegmentationModelUnavailableResult()

        assertFalse(segmenter.modelAvailable)
        assertEquals(SubjectStatus.FAILED, result.status)
        assertEquals(com.yujian.ai.ai.RecognitionAttemptFailureCode.FAST_MODEL_UNAVAILABLE, result.errorCode)
        assertEquals(FishSubjectQuality.INVALID, result.quality)
        assertNull(result.bitmapPath)
        assertNull(result.geometry)
        assertTrue(result.maskSha256.isBlank())
        assertNull(result.maskIouScore)
        assertEquals(0, result.maskSize)
    }
}
