package com.yujian.ai.ui.recorddetail

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ui.recognition.v3.realmGestures
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yujian.ai.ui.theme.YujianTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DetailImmersive051DeviceTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun dragBackToOriginIsNotAPhotoTap() {
        var turns = 0
        var expands = 0
        ui.setContent {
            Box(Modifier.size(300.dp).realmGestures(true, false, { turns++ }, { expands++ }, rejectDrags = true))
        }
        val photo = ui.onNodeWithContentDescription("鱼获原照")
        for (fraction in listOf(.25f, .65f)) {
            photo.performTouchInput {
                val origin = Offset(4f, centerY)
                down(origin)
                moveTo(Offset(width * fraction, centerY))
                moveTo(origin)
                up()
            }
            ui.mainClock.advanceTimeBy(350L)
            ui.runOnIdle { assertEquals(0, turns + expands) }
        }
        photo.performTouchInput { click() }
        ui.waitUntil(2000L) { turns == 1 }
        ui.runOnIdle { assertEquals(0, expands) }
    }

    @Test fun measuredTimeAndIndependentActions() {
        val stamp = "2026-12-31 23:59"
        val longName = "东岸临水观景台测试地点西侧入口"
        var state by mutableIntStateOf(0)
        val calls = mutableListOf<CatchEditTarget>()
        ui.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                YujianTheme {
                    Box(Modifier.width(360.dp).background(Color.White)) {
                        DetailFacts05(if (state and 1 == 0) "16.0" else null,
                            if (state and 2 == 0) "1.6" else null,
                            if (state == 3) "" else longName, stamp, Modifier) { calls.add(it) }
                    }
                }
            }
        }
        for (i in 0..3) {
            ui.runOnIdle { state = i }
            ui.waitForIdle()
            val time = ui.onNodeWithTag("detail-clock").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            val place = ui.onNodeWithTag("detail-place").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
            assertFalse(time.fetchSemanticsNode().boundsInRoot.overlaps(place.fetchSemanticsNode().boundsInRoot))
            val layout = mutableListOf<TextLayoutResult>()
            ui.onNodeWithText(stamp, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layout) }
            val line = layout.single()
            assertFalse(line.hasVisualOverflow)
            assertFalse(line.isLineEllipsized(0))
            assertEquals(stamp.length, line.getLineEnd(0, visibleEnd = true))
            if (i != 3) ui.onNodeWithText(longName).assertExists()
            for ((bit, unit) in listOf(1 to "cm", 2 to "kg")) {
                if (i and bit == 0) ui.onNodeWithText(unit).assertIsDisplayed()
                else ui.onNodeWithText(unit).assertDoesNotExist()
            }
            place.performTouchInput { click() }
            time.performTouchInput { click() }
            ui.runOnIdle {
                assertEquals(listOf(CatchEditTarget.LOCATION, CatchEditTarget.TIME), calls)
                calls.clear()
            }
        }
    }
}
