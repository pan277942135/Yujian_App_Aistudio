package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Regression coverage for bitmaps that Compose or a shader may still hold after cache changes. */
@RunWith(AndroidJUnit4::class)
class AquaGlassBitmapOwnershipRegressionTest {
    @Test
    fun composeSnapshotSurvivesHitEvictionResizeClearAndTrim() {
        AquaGlassCardLayerCache.clear()
        val source = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }
        val destination = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888)
        try {
            val originalKey = key(card = "card-original", width = 3, height = 3)
            AquaGlassCardLayerCache.put(originalKey, source, true, "SHADER", true)
            val displayedSnapshot = requireNotNull(AquaGlassCardLayerCache.get(originalKey)).c1
            assertNotSame(source, displayedSnapshot)

            // Scroll through enough cards to evict the displayed snapshot from the bounded LRU.
            (1..AquaGlassCardLayerCache.MAX_ENTRIES).forEach { index ->
                val next = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply {
                    eraseColor(Color.BLUE + index)
                }
                try {
                    AquaGlassCardLayerCache.put(key("card-$index", 2, 2), next, true, "SHADER", true)
                } finally {
                    next.recycle()
                }
            }
            assertNull(AquaGlassCardLayerCache.get(originalKey))
            drawAndAssert(displayedSnapshot, destination)

            // A new size is a distinct identity. Keep the old Compose reference across resize.
            val resized = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.CYAN)
            }
            try {
                AquaGlassCardLayerCache.put(key("card-original", 4, 4), resized, true, "SHADER", true)
            } finally {
                resized.recycle()
            }
            drawAndAssert(displayedSnapshot, destination)

            // Explicit clear and the Application UI_HIDDEN trim hook both drop cache references.
            AquaGlassCardLayerCache.clear()
            drawAndAssert(displayedSnapshot, destination)
            AquaGlassCardLayerCache.put(originalKey, source, true, "SHADER", true)
            val retainedForTrim = requireNotNull(AquaGlassCardLayerCache.get(originalKey)).c1
            AquaGlassFrozenStore.releaseForLowMemory()
            drawAndAssert(retainedForTrim, destination)
        } finally {
            AquaGlassCardLayerCache.clear()
            destination.recycle()
            source.recycle()
        }
    }

    @Test
    fun frozenMapSnapshotSurvivesLowMemoryStoreRelease() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val maps = AquaGlassFrozenStore.getOrLoad(context)
        val retained = requireNotNull(maps.cleanPlate)
        val expected = retained.getPixel(0, 0)
        AquaGlassFrozenStore.releaseForLowMemory()

        assertFalse("Compose may still hold a map snapshot after UI_HIDDEN", retained.isRecycled)
        val destination = Bitmap.createBitmap(retained.width, retained.height, Bitmap.Config.ARGB_8888)
        try {
            Canvas(destination).drawBitmap(retained, 0f, 0f, Paint())
            assertEquals(expected, destination.getPixel(0, 0))
        } finally {
            destination.recycle()
        }
    }

    @Test
    fun backgroundSnapshotSurvivesSizeChange() {
        assumeTrue("RuntimeShader is available from API 33", Build.VERSION.SDK_INT >= 33)
        val program = AquaGlassBackgroundProgram(
            "half4 main(float2 p) { return half4(1.0, 0.0, 0.0, 1.0); }",
        )
        val previous = assertNotNullAndReturn(program.ensureB0(2, 2))
        previous.eraseColor(Color.GREEN)
        val resized = assertNotNullAndReturn(program.ensureB0(3, 3))
        assertNotSame(previous, resized)
        assertFalse("the previous frame may still be held by a bubble shader", previous.isRecycled)

        val destination = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        try {
            Canvas(destination).drawBitmap(previous, 0f, 0f, Paint())
            assertEquals(Color.GREEN, destination.getPixel(0, 0))
        } finally {
            destination.recycle()
        }
    }

    private fun key(card: String, width: Int, height: Int) = AquaGlassCardLayerCache.keyFor(
        accountKey = "aqua-glass-test",
        cardId = card,
        photoKey = "a".repeat(64),
        sourceWidthPx = 100,
        sourceHeightPx = 100,
        cropPlanHash = "plan",
        density = 1f,
        cardWidthPx = width,
        cardHeightPx = height,
    )

    // ---- R3-01: stale async results may not be committed ----------------------

    @Test
    fun slowRequestCannotPublishOverFastRequest() {
        AquaGlassCardLayerCache.clear()
        AquaGlassResourceGeneration.resetForTest()
        val slowToken = newAquaGlassRenderToken()
        val fastToken = newAquaGlassRenderToken()
        val stale = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val fresh = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        try {
            // B (fast) commits first.
            assertTrue(
                AquaGlassCardLayerCache.putIfCurrent(
                    fastToken, key("card-race", 3, 3), fresh, true, "SHADER", true,
                ),
            )
            // A (slow) resolves afterwards. A is older than B, so it must be dropped.
            val slowAccepted = AquaGlassCardLayerCache.putIfCurrent(
                slowToken, key("card-race", 3, 3), stale, true, "SHADER", true,
            )
            assertFalse("an older request must not overwrite a newer frame", slowAccepted)
            val stored = requireNotNull(AquaGlassCardLayerCache.get(key("card-race", 3, 3))).c1
            val destination = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888)
            try {
                Canvas(destination).drawBitmap(stored, 0f, 0f, Paint())
                assertEquals("the fast frame must survive", Color.GREEN, destination.getPixel(1, 1))
            } finally {
                destination.recycle()
            }
        } finally {
            AquaGlassCardLayerCache.clear()
            stale.recycle()
            fresh.recycle()
        }
    }

    @Test
    fun lateCallbackAfterPageDestroyCannotPublish() {
        AquaGlassCardLayerCache.clear()
        AquaGlassResourceGeneration.resetForTest()
        val token = newAquaGlassRenderToken()
        val late = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        try {
            // The page is destroyed and the low-memory hook fires while the job is still running.
            AquaGlassFrozenStore.releaseForLowMemory()
            val accepted = AquaGlassCardLayerCache.putIfCurrent(
                token, key("card-late", 2, 2), late, true, "SHADER", true,
            )
            assertFalse("a callback that outlived its page must not publish", accepted)
            assertNull(AquaGlassCardLayerCache.get(key("card-late", 2, 2)))
        } finally {
            AquaGlassCardLayerCache.clear()
            late.recycle()
        }
    }

    @Test
    fun accountSwitchDropsThePreviousAccountsFrame() {
        AquaGlassCardLayerCache.clear()
        AquaGlassResourceGeneration.resetForTest()
        val firstAccountKey = key("card-a", 3, 3)
        val previous = Bitmap.createBitmap(3, 3, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }
        try {
            AquaGlassCardLayerCache.put(firstAccountKey, previous, true, "SHADER", true)
            assertNotNull(AquaGlassCardLayerCache.get(firstAccountKey))
            AquaGlassResourceGeneration.newSession("account_switch")
            assertNull(
                "the previous account's cached layer must not be reused",
                AquaGlassCardLayerCache.get(firstAccountKey),
            )
        } finally {
            AquaGlassCardLayerCache.clear()
            previous.recycle()
        }
    }

    private fun drawAndAssert(source: Bitmap, destination: Bitmap) {
        assertFalse("retained Compose bitmap must stay valid", source.isRecycled)
        destination.eraseColor(Color.TRANSPARENT)
        Canvas(destination).drawBitmap(source, null, android.graphics.Rect(0, 0, 3, 3), Paint())
        assertEquals(Color.MAGENTA, destination.getPixel(1, 1))
    }

    private fun assertNotNullAndReturn(bitmap: Bitmap?): Bitmap = requireNotNull(bitmap)
}
