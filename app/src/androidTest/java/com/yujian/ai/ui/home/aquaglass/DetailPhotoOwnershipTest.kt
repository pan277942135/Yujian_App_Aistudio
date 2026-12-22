package com.yujian.ai.ui.home.aquaglass

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import android.os.SystemClock
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercise the real overlay, including a delayed detail layout and a stale draw callback. */
@RunWith(AndroidJUnit4::class)
class DetailPhotoOwnershipTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rootPaintsSourceBeforeNavigationAndHoldsUntilMatchingDetailDraw() {
        val controller = CatchDetailTransitionController()
        val photo = InstrumentationRegistry.getInstrumentation().context.assets
            .open("recognition_real_catch_fixture.jpg").use { requireNotNull(BitmapFactory.decodeStream(it)) }
        val rect = Rect(24f, 90f, 275f, 411f)
        val source = CatchTransitionSource(
            "one", 0, "photo", "version", rect, rect, 15f, bitmap = photo,
            ownerScope = "guest:local",
        )
        lateinit var scope: CoroutineScope
        val targetVisible = mutableStateOf(false)
        val target = Rect(10f, 58f, 340f, 452f)
        var navCount = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            scope = rememberCoroutineScope()
            if (targetVisible.value) {
                Canvas(Modifier.fillMaxSize()) {
                    val pose = PhotoEndpoint.fit(target, photo.width.toFloat() / photo.height, 22f)
                    if (drawSharedSource(photo, pose)) {
                        controller.onDetailFirstPhotoDrawn("one", "version", controller.session?.token)
                    }
                }
            }
            CatchSharedPhotoOverlay(controller)
        }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread {
            controller.beginOpen(source, false, scope) { navCount++ }
            assertEquals(0, navCount)
            assertTrue(controller.isOverlayVisible)
            assertEquals(CatchDetailTransitionPhase.PREPARE, controller.phase)
        }
        fun progress(done: () -> Boolean) {
            val until = SystemClock.uptimeMillis() + 12_000L
            while (!compose.runOnUiThread(done) && SystemClock.uptimeMillis() < until) {
                compose.mainClock.advanceTimeByFrame()
                SystemClock.sleep(12)
            }
            assertTrue(compose.runOnUiThread(done))
        }
        progress { navCount == 1 }
        compose.runOnUiThread {
            assertTrue(controller.isOverlayVisible)
            assertFalse(controller.suppressesHomePhoto("other"))
            val token = requireNotNull(controller.session).token
            val box = target
            controller.onDetailTargetMeasured("one", box, 22f, scope, "old", "version")
            assertEquals(CatchDetailTransitionPhase.PREPARE, controller.phase)
            controller.onDetailTargetMeasured("one", box, 22f, scope, token, "version")
            assertEquals(CatchDetailTransitionPhase.SHARED, controller.phase)
        }
        progress { controller.progress == 1f }
        compose.runOnUiThread {
            val token = requireNotNull(controller.session).token
            controller.onDetailFirstPhotoDrawn("one", "wrong", token)
            controller.onDetailFirstPhotoDrawn("one", "version", "old")
            assertTrue(controller.isOverlayVisible)
            targetVisible.value = true
        }
        progress { controller.phase == CatchDetailTransitionPhase.DETAIL_A }
        compose.runOnUiThread {
            assertFalse(controller.isOverlayVisible)
            assertEquals(CatchDetailTransitionPhase.DETAIL_A, controller.phase)
            controller.releaseToHome()
            assertEquals(1, navCount)
        }
    }
}
