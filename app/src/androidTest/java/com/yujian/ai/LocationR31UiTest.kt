package com.yujian.ai

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.privacy.OwnerLocationPreferences
import com.yujian.ai.ui.screens.LocationFirstUseDialog
import com.yujian.ai.ui.screens.ResultLocationPickerSheet
import com.yujian.ai.ui.theme.YujianTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Controlled UI only. No SDK fixtures, permission grants or preference writes. */
class LocationR31UiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val selected = mutableListOf<String>()

    private fun open(history: Boolean) {
        val owner = OwnerLocationPreferences(rule.activity).currentOwnerKey()
        rule.setContent {
            YujianTheme {
                ResultLocationPickerSheet(
                    value = if (history) "原钓点" else "", resolving = false, currentLocationError = null,
                    onDismiss = {}, onSelectPlace = { selected.add(it.name) },
                    onClearLocation = {}, ownerKey = owner, editingHistory = history, fromGallery = !history,
                )
            }
        }
    }

    @Test fun manualCountsUnicodeAndRequiresExplicitSelection() {
        open(false)
        rule.onNodeWithTag("location-recenter").assertDoesNotExist()
        rule.onNodeWithText("重试").assertDoesNotExist()
        rule.onNodeWithTag("location-current").assertExists()
        rule.onNodeWithText("拍摄地可能和当前位置不同").assertExists()
        rule.onNodeWithTag("location-write").performScrollTo().performClick()
        val field = rule.onNodeWithTag("recognition-location-search")
        val submit = rule.onNodeWithTag("recognition-location-manual")
        val valid = "鱼".repeat(39) + "🐟"
        field.performTextReplacement(valid + "岸")
        submit.assertIsNotEnabled()
        field.performTextReplacement("  ")
        submit.assertIsNotEnabled()
        field.performTextReplacement(valid)
        rule.runOnIdle { assertEquals(emptyList<String>(), selected) }
        submit.assertIsEnabled().performScrollTo().performClick()
        rule.runOnIdle { assertEquals(listOf(valid), selected) }
    }

    @Test fun historyNeverOffersCurrentOrDefault() {
        open(true)
        listOf("location-current", "location-recenter", "location-first-use").forEach {
            rule.onNodeWithTag(it).assertDoesNotExist()
        }
        rule.onNodeWithTag("location-write").performScrollTo().performClick()
        rule.onNodeWithTag("recognition-location-search").assertTextContains("原钓点")
        rule.onNodeWithTag("location-close").performClick()
        rule.runOnIdle { assertEquals(emptyList<String>(), selected) }
    }

    @Test fun firstUseChoicesAreDistinct() {
        val choices = mutableListOf<Boolean>()
        rule.setContent { YujianTheme { LocationFirstUseDialog("测试湖岸") { choices.add(it) } } }
        rule.onNodeWithTag("location-first-use").assertIsDisplayed()
        rule.waitForIdle()
        if (InstrumentationRegistry.getArguments().getString("loc31Capture") == "yes") {
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            rule.waitUntil(5000) {
                val frame = automation.takeScreenshot()
                val shown = android.graphics.Color.green(frame.getPixel(frame.width / 4, frame.height / 2)) > 190
                frame.recycle()
                shown
            }
            rule.waitForIdle()
            val node = rule.onNodeWithTag("location-first-use").fetchSemanticsNode()
            val center = node.boundsInWindow.center.y
            val root = node.layoutInfo.coordinates
            val pos = root.localToScreen(androidx.compose.ui.geometry.Offset.Zero)
            android.util.Log.i("LocationCard", "window=$center screenOrigin=$pos bounds=" + node.boundsInWindow)
            val image = automation.takeScreenshot()
            File(rule.activity.cacheDir, "loc31-03.png").outputStream().use {
                check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
            image.recycle()
        }
        rule.onNodeWithText("仅这一次").performClick()
        rule.onNodeWithText("默认填入").performClick()
        rule.runOnIdle { assertEquals(listOf(false, true), choices) }
    }
}
