package com.yujian.ai.ui.home.aquaglass

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.screens.HomeScreen
import com.yujian.ai.ui.theme.YujianTheme
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Controlled repository rows, bundled test photos and the production Home / pager / photo draw. */
@RunWith(AndroidJUnit4::class)
class SavedHomeArrivalTest {
    @get:Rule val compose = createComposeRule()

    private fun record(id: String, date: String, asset: String): RemoteCatch {
        val inst = InstrumentationRegistry.getInstrumentation()
        val file = File(inst.targetContext.cacheDir, "arrival-test-$id.jpg")
        inst.context.assets.open(asset).use { src -> file.outputStream().use { src.copyTo(it) } }
        return RemoteCatch(
            id, file.absolutePath, "", "待确认", 0f, "home-draw-test",
            date, date, lengthCm = 12.5f, weightKg = 2.6f,
        )
    }

    @Test fun firstCard() = show(1, 0)
    @Test fun secondSaveWithAnotherCard() = show(2, 0)
    @Test fun existingPageWithLateFlight() = show(3, 1, attachLate = true)
    @Test fun historicCatchIsNotTheNewest() = show(4, 3)
    @Test fun wrongOwnerCannotClaimTheRealPhoto() = show(1, 0, wrongOwner = true)

    private fun show(size: Int, index: Int, attachLate: Boolean = false, wrongOwner: Boolean = false) {
        val owner = "guest:arrival-test"
        val rows = List(size) { n ->
            record(
                "arrival-$n", "2025-06-${20-n}T12:00:00Z",
                if (n % 2 == 0) "recognition_real_catch_fixture.jpg" else "kf00/f02_landscape.jpg",
            )
        }
        val row = rows[index]
        val photo = requireNotNull(BitmapFactory.decodeFile(row.imageUrl))
        val key = SaveDestinationKey(
            "arrival-$size", if (wrongOwner) "guest:other" else owner, row.id, row.imageUrl, true,
        )
        val flight = SavedPhotoFlight(
            key, PhotoEndpoint.fit(Rect(0f, 0f, 260f, 180f), photo.width.toFloat() / photo.height, 8f),
            photo, false,
        )
        val firstDraw = AtomicReference<String?>(null)
        val landed = AtomicBoolean()
        val current = mutableStateOf(if (attachLate) null else flight)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            YujianTheme {
                val request = current.value
                CompositionLocalProvider(LocalSaveFlight provides request) {
                    HomeScreen(
                        nickname = "访客", statistics = CatchStatistics(totalCatches = size, speciesCount = 0),
                        recentCatches = rows, resolveImageUrl = { it }, accessToken = "",
                        isLoggedIn = false, avatarUrl = null, showEmptyState = false, onIdentify = {},
                        onAlbumClick = {}, onLoginClick = {}, onSpeciesClick = {}, onCatchesClick = {},
                        onProfileClick = {}, onCatchClick = {}, initialSelectedCatchId = row.id,
                        ownerScope = owner, onFirstPhotoDrawn = { firstDraw.set(it) },
                    )
                }
                LaunchedEffect(request) {
                    if (request != null) landed.set(request.land(reduceMotion = false))
                }
            }
        }
        fun advanceUntil(label: String, condition: () -> Boolean) {
            val end = SystemClock.uptimeMillis() + 25_000
            while (!condition() && SystemClock.uptimeMillis() < end) {
                compose.mainClock.advanceTimeByFrame()
                SystemClock.sleep(22)
            }
            assertTrue("$label for index $index of $size. First real draw = ${firstDraw.get()}", condition())
        }
        if (attachLate || wrongOwner) {
            advanceUntil("existing real photo") { firstDraw.get() == row.id }
            if (wrongOwner) {
                repeat(4) { compose.mainClock.advanceTimeByFrame() }
                assertFalse(flight.targetReady.isCompleted)
                assertFalse(flight.targetDrawn.isCompleted)
                assertFalse(landed.get())
                return
            }
            compose.runOnUiThread { current.value = flight }
        }
        advanceUntil("geometry") { flight.targetReady.isCompleted }
        advanceUntil("painted and landed") { landed.get() }
        assertTrue(flight.targetDrawn.isCompleted)
        assertTrue("the accepted draw must use this flight's own bitmap", flight.paintedFromFlight)
        assertNotNull(flight.target)
        val stamp = requireNotNull(flight.stamp)
        assertTrue(stamp.page >= 0)
        assertEquals(index, stamp.page % size)
        assertTrue(stamp.layout.isNotBlank())
        assertEquals(row.id, firstDraw.get())
    }
}
