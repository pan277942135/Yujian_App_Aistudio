package com.yujian.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ui.screens.AvatarCropSourceRect
import com.yujian.ai.ui.screens.deletePendingAvatar
import com.yujian.ai.ui.screens.writeAvatarCrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** R25.3-01: full-range and scaled crops must never recycle caller-owned source bitmaps. */
@RunWith(AndroidJUnit4::class)
class AvatarBitmapOwnershipR253RuntimeTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun fullRangeCropUnder1024KeepsSourceUsable() {
        val source = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(24, 120, 128))
        }
        val uri = writeAvatarCrop(context, source, AvatarCropSourceRect(left = 0, top = 0, side = 600))
        try {
            assertFalse("source bitmap was recycled by writeAvatarCrop", source.isRecycled)
            assertTrue("source pixels remain readable", source.getPixel(10, 10) != 0)
            val decoded = BitmapFactory.decodeFile(requireNotNull(uri.path))
            try {
                assertEquals(600, decoded.width)
                assertEquals(600, decoded.height)
            } finally {
                decoded.recycle()
            }
        } finally {
            deletePendingAvatar(uri)
            source.recycle()
        }
    }

    @Test
    fun fullRangeCropOver1024ScalesOutputAndKeepsSourceUsable() {
        val source = Bitmap.createBitmap(1400, 1400, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(40, 130, 140))
        }
        val uri = writeAvatarCrop(context, source, AvatarCropSourceRect(left = 0, top = 0, side = 1400))
        try {
            assertFalse("source bitmap was recycled by writeAvatarCrop", source.isRecycled)
            assertTrue("source pixels remain readable", source.getPixel(20, 20) != 0)
            val decoded = BitmapFactory.decodeFile(requireNotNull(uri.path))
            try {
                assertEquals(1024, decoded.width)
                assertEquals(1024, decoded.height)
            } finally {
                decoded.recycle()
            }
        } finally {
            deletePendingAvatar(uri)
            source.recycle()
        }
    }

    @Test
    fun partialCropDoesNotRecycleSourceAndProducesSquareOutput() {
        val source = Bitmap.createBitmap(1400, 900, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(70, 140, 150))
        }
        val uri = writeAvatarCrop(context, source, AvatarCropSourceRect(left = 200, top = 100, side = 700))
        try {
            assertFalse(source.isRecycled)
            val decoded = BitmapFactory.decodeFile(requireNotNull(uri.path))
            try {
                assertEquals(700, decoded.width)
                assertEquals(700, decoded.height)
            } finally {
                decoded.recycle()
            }
        } finally {
            deletePendingAvatar(uri)
            source.recycle()
        }
    }
}