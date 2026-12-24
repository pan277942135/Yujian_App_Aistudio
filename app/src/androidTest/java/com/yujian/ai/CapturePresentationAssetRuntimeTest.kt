package com.yujian.ai

import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import com.yujian.ai.ui.designsystem.components.YuJianCaptureButtonAssets
import com.yujian.ai.recognition.ui.R as RecognitionUiR

/** Runs against the exact installed APK, so a valid filename cannot mask corrupt bytes. */
class CapturePresentationAssetRuntimeTest {
    @Test fun homeIdleAndHandoffBindTheGlassWaterRing() {
        assertEquals(RecognitionUiR.drawable.r212_crystal, YuJianCaptureButtonAssets.HOME_IDLE)
        assertNotEquals(RecognitionUiR.drawable.capture_button_main_v1, YuJianCaptureButtonAssets.HOME_IDLE)
        assertEquals(1f, YuJianCaptureButtonAssets.GlassTextureScale, 0.0001f)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = BitmapFactory.decodeResource(context.resources, YuJianCaptureButtonAssets.HOME_IDLE, options)
        requireNotNull(bitmap)
        assertEquals(240, bitmap.width)
        assertEquals(240, bitmap.height)
        assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
        var left = bitmap.width
        var right = -1
        var top = bitmap.height
        var bottom = -1
        val row = IntArray(bitmap.width)
        for (y in 0 until bitmap.height) {
            bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
            for (x in row.indices) if (Color.alpha(row[x]) > 128) {
                left = minOf(left, x)
                right = maxOf(right, x)
                top = minOf(top, y)
                bottom = maxOf(bottom, y)
            }
        }
        assertEquals(1, left)
        assertEquals(238, right)
        assertEquals(1, top)
        assertEquals(238, bottom)
        val scale = YuJianCaptureButtonAssets.GlassTextureScale
        assertEquals(238f / 240f, scale * (right - left + 1) / bitmap.width, 0.001f)
        assertEquals(238f / 240f, scale * (bottom - top + 1) / bitmap.height, 0.001f)
        bitmap.recycle()
    }

    @Test fun androidDecodesCaptureAndRecognitionResourcesFromInstalledApk() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val canonical = BitmapFactory.decodeResource(context.resources, RecognitionUiR.drawable.capture_button_main_v1)
        requireNotNull(canonical)
        assertEquals(208, canonical.width)
        assertEquals(208, canonical.height)
        val activated = BitmapFactory.decodeResource(context.resources, RecognitionUiR.drawable.ai_orb_camera_activated_v1)
        requireNotNull(activated)
        assertEquals(384, activated.width)
        assertEquals(384, activated.height)
        val assets = listOf(
            Triple(RecognitionUiR.drawable.capture_button_main_v1, true, 192),
            Triple(RecognitionUiR.drawable.ai_orb_camera_activated_v1, true, 256),
            Triple(R.drawable.camera_mint_background_v2, false, 256),
            Triple(R.drawable.processing_mint_background_v1, false, 256),
        )
        for ((id, alpha, minDimension) in assets) {
            val bitmap = BitmapFactory.decodeResource(context.resources, id)
            assertNotNull("Android cannot decode resource $id", bitmap)
            requireNotNull(bitmap)
            assertTrue(bitmap.width >= minDimension && bitmap.height >= minDimension)
            if (alpha) assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            bitmap.recycle()
        }
    }
}
