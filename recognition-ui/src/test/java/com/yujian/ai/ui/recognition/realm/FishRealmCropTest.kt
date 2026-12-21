package com.yujian.ai.ui.recognition.realm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Cover-crop maths of §8.3: anchored, clamped, and never allowed to lose the sunlit surface. */
class FishRealmCropTest {

    @Test
    fun portraitTargetKeepsTheSourceWidth() {
        // 1122x1402 source into a 1080x1870 portrait window: the width is fully visible, height is not.
        val crop = FishRealmCrop.cover(1122, 1402, 1080f, 1870f, anchorX = 0.41f, anchorY = 0.46f)
        assertEquals(810f, crop.width, 2f)
        assertEquals(1402f, crop.height, 2f)
        assertTrue(crop.left in 0f..(1122f - crop.width))
        assertTrue(crop.top in 0f..(1402f - crop.height))
    }

    @Test
    fun anchorMovesTheWindowOnlyUntilItClamps() {
        val low = FishRealmCrop.cover(1122, 1402, 1080f, 1870f, anchorX = 0.05f, anchorY = 0.05f)
        assertEquals(0f, low.left, 0.01f)
        assertEquals(0f, low.top, 0.01f)
        val high = FishRealmCrop.cover(1122, 1402, 1080f, 1870f, anchorX = 0.99f, anchorY = 0.99f)
        assertEquals(1122f - high.width, high.left, 0.01f)
        assertEquals(1402f - high.height, high.top, 0.01f)
    }

    @Test
    fun aLandscapeTargetCropsHeightVeryLittle() {
        val crop = FishRealmCrop.cover(1122, 1402, 1080f, 760f, anchorX = 0.34f, anchorY = 0.46f)
        assertEquals(1122f, crop.width, 0.5f)
        assertTrue(crop.height < 1402f)
        assertEquals(1080f / 760f, crop.width / crop.height, 0.01f)
    }

    @Test
    fun surfaceBandIsPulledBackWhenTheAnchorWouldCropItOut() {
        val deepCrop = FishRealmCrop.cover(1122, 1402, 1080f, 760f, anchorX = 0.34f, anchorY = 0.90f)
        assertTrue(deepCrop.top > 1402f * 0.08f)
        val kept = FishRealmCrop.keepSurfaceBand(deepCrop, 1402)
        assertEquals(0f, kept.top, 0.01f)
        assertEquals(deepCrop.height, kept.height, 0.01f)
    }

    @Test
    fun aWindowAlreadyInsideTheBandIsUntouched() {
        val crop = FishRealmCrop.cover(1122, 1402, 1080f, 760f, anchorX = 0.41f, anchorY = 0.30f)
        assertTrue(crop.top <= 1402f * 0.08f)
        assertEquals(crop, FishRealmCrop.keepSurfaceBand(crop, 1402))
    }

    @Test
    fun degenerateInputStillReturnsAWindow() {
        val crop = FishRealmCrop.cover(0, 0, 1080f, 1870f, 0.5f, 0.5f)
        assertEquals(1f, crop.width, 0.01f)
        assertEquals(1f, crop.height, 0.01f)
    }
}
