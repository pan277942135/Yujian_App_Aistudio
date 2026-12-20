package com.yujian.ai.ui.recognition.realm

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * §10: the only thing that may stop a standalone fish from being shown on B. A cut head must not be
 * presented as a complete fish, and a thin fragment must not be presented at all.
 */
class FishBodyIntegrityTest {

    @Test
    fun aBodyInsideTheFrameIsFull() {
        val result = FishBodyIntegrityClassifier.classify(
            bounds = Rect(0.10f, 0.20f, 0.90f, 0.80f),
            coverage = 0.42f,
        )
        assertEquals(FishBodyIntegrityStatus.FULL, result.status)
        assertTrue(result.allowsStandaloneBFace)
    }

    @Test
    fun aHeadOrTailCutByTheDetectionBoxIsClipped() {
        val topCut = FishBodyIntegrityClassifier.classify(Rect(0.10f, 0.004f, 0.90f, 0.80f), 0.40f)
        assertEquals(FishBodyIntegrityStatus.CLIPPED, topCut.status)
        assertFalse(topCut.reason.isBlank())
        val bottomCut = FishBodyIntegrityClassifier.classify(Rect(0.10f, 0.20f, 0.90f, 0.996f), 0.40f)
        assertEquals(FishBodyIntegrityStatus.CLIPPED, bottomCut.status)
    }

    @Test
    fun aThinBodyIsPartialAndStillVisible() {
        val result = FishBodyIntegrityClassifier.classify(Rect(0.2f, 0.3f, 0.8f, 0.7f), 0.12f)
        assertEquals(FishBodyIntegrityStatus.PARTIAL, result.status)
        assertTrue("a real visible body may still be shown on B", result.allowsStandaloneBFace)
    }

    @Test
    fun aFragmentOrEmptyMaskIsUnusable() {
        assertEquals(
            FishBodyIntegrityStatus.UNUSABLE,
            FishBodyIntegrityClassifier.classify(Rect(0.3f, 0.3f, 0.4f, 0.4f), 0.01f).status,
        )
        assertEquals(
            FishBodyIntegrityStatus.UNUSABLE,
            FishBodyIntegrityClassifier.classify(Rect(0f, 0f, 0f, 0f), 0.5f).status,
        )
        assertFalse(FishBodyIntegrityClassifier.classify(Rect(0f, 0f, 0f, 0f), 0.5f).allowsStandaloneBFace)
    }

    @Test
    fun aWideFishTouchingLeftAndRightIsPartialNotClipped() {
        // A horizontal catch normally reaches both side edges; that is not a truncated body.
        val result = FishBodyIntegrityClassifier.classify(Rect(0.002f, 0.30f, 0.998f, 0.70f), 0.36f)
        assertEquals(FishBodyIntegrityStatus.PARTIAL, result.status)
        assertTrue(result.allowsStandaloneBFace)
    }

    @Test
    fun theEnhancementSeamRefusesInsteadOfInventingFins() {
        val result = kotlinx.coroutines.runBlocking {
            UnavailableFishBodyEnhancer.enhance(
                FishBodyEnhancementRequest(
                    originalPhotoRef = "photo.jpg",
                    maskRef = "mask.png",
                    roi = Rect(0f, 0f, 1f, 1f),
                    integrity = FishBodyIntegrity(FishBodyIntegrityStatus.CLIPPED, "FRAME_TOUCH_TOP"),
                ),
            )
        }
        assertTrue(result is FishBodyEnhancementResult.Rejected)
    }
}
