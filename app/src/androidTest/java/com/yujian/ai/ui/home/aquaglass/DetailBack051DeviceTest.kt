package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import androidx.activity.OnBackPressedDispatcher
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Negative paths deliberately omit the source overlay. No generated draw acknowledgements. */
@RunWith(AndroidJUnit4::class)
class DetailBack051DeviceTest {
    @get:Rule val compose = createComposeRule()
    private val controller = CatchDetailTransitionController()
    private val box = Rect(0f, 0f, 128f, 128f)
    private val source = CatchTransitionSource(
        "first", 0, "local", "v1", box, box, 0f,
        bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888),
        ownerScope = "guest:test",
    )
    private lateinit var scope: CoroutineScope

    @Test fun detailFeedbackReleasesOnCancelAndNeverStartsANavigationByItself() {
        val touch = DetailTouch()
        val waiting = androidx.compose.runtime.mutableStateOf(false)
        var opens = 0
        compose.setContent {
            GlassAction("鱼获详情", true, waiting = waiting.value, touch = touch) {
                opens++
                waiting.value = true
            }
        }
        val button = compose.onNodeWithContentDescription("鱼获详情")
        button.performTouchInput { down(center) }
        compose.runOnIdle {
            assertTrue(touch.held)
            assertEquals(0, opens)
        }
        button.performTouchInput { cancel() }
        compose.runOnIdle {
            assertFalse(touch.held)
            assertEquals(0, opens)
        }
        button.performTouchInput { click() }
        button.assertIsNotEnabled()
        button.performTouchInput { click() }
        compose.runOnIdle {
            assertFalse(touch.held)
            assertEquals(1, opens)
        }
    }

    @Test fun immediateBackCancelsOnlyItsOwnOpeningAndDropsLateTarget() {
        var navigations = 0
        var leakedBack = 0
        var pops = 0
        compose.setContent { scope = rememberCoroutineScope() }
        compose.runOnIdle {
            val dispatcher = OnBackPressedDispatcher { leakedBack++ }
            controller.beginOpen(source, false, scope) { navigations++ }
            val old = requireNotNull(controller.session).token
            controller.protectOpening(dispatcher, { true }, { false }) { pops++ }
            controller.beginOpen(source, false, scope) { navigations++ }
            assertEquals(old, controller.session?.token)
            dispatcher.onBackPressed()
            assertFalse(dispatcher.hasEnabledCallbacks())
            assertEquals(CatchDetailTransitionPhase.HOME, controller.phase)
            assertNull(controller.homeOriginRecordId)
            assertEquals(0, leakedBack)
            assertEquals(0, pops)

            val next = source.copy(recordId = "next", sourceVersion = "v2")
            controller.beginOpen(next, false, scope) { navigations++ }
            val fresh = requireNotNull(controller.session).token
            assertNotEquals(old, fresh)
            controller.onDetailTargetMeasured("next", box, 0f, scope, old, "v2")
            controller.onDetailFirstPhotoDrawn("first", "v1", old)
            controller.abandonDetail051("first", old)
            assertNull(controller.session?.targetRectPx)
            assertEquals(fresh, controller.session?.token)
            assertEquals(CatchDetailTransitionPhase.PREPARE, controller.phase)
            controller.abandonDetail051("next", fresh)
            assertNull(controller.session)
        }
        compose.mainClock.advanceTimeBy(CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS + 100L)
        compose.runOnIdle { assertEquals(0, navigations) }
    }

    @Test fun missingSourceTimesOutOnceAndLateCallbackCannotReopen() {
        var navigations = 0
        var pops = 0
        compose.setContent { scope = rememberCoroutineScope() }
        compose.runOnIdle {
            controller.beginOpen(source, false, scope) { navigations++ }
            assertEquals(0, navigations)
        }
        compose.mainClock.advanceTimeBy(CatchDetailTransitionTimings.PREPARE_TIMEOUT_MS + 100L)
        compose.waitUntil(8000L) { controller.phase == CatchDetailTransitionPhase.DETAIL_A }
        compose.runOnIdle {
            val timedOut = requireNotNull(controller.session)
            assertTrue(timedOut.fallbackFade)
            assertFalse(controller.isOverlayVisible)
            assertEquals(1, navigations)
            controller.onDetailTargetMeasured("first", box, 0f, scope, timedOut.token, "v1")
            assertNull(controller.session?.targetRectPx)
            repeat(2) { controller.commitReturn(false, scope) { pops++ } }
            assertEquals(1, pops)
            assertEquals(CatchDetailTransitionPhase.HOME, controller.phase)
        }
    }

    @Test fun reducedMotionDoesNotRequestAnOverlayOrWaitForAReceipt() {
        var navigations = 0
        var pops = 0
        compose.setContent { scope = rememberCoroutineScope() }
        compose.runOnIdle {
            controller.beginOpen(source, true, scope) { navigations++ }
            assertEquals(1, navigations)
            assertFalse(controller.isOverlayVisible)
            assertEquals(CatchDetailTransitionPhase.DETAIL_A, controller.phase)
            controller.commitReturn(true, scope) { pops++ }
            assertEquals(1, pops)
            assertNull(controller.session)
            assertNull(controller.landing)
        }
    }
}
