package com.yujian.ai

import androidx.activity.ComponentActivity
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.yujian.ai.ui.screens.CatchMinute
import com.yujian.ai.ui.screens.CatchTimeSheet
import com.yujian.ai.ui.theme.YujianTheme
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.recorddetail.CatchEditTarget
import com.yujian.ai.ui.recorddetail.RecordEditor
import com.yujian.ai.ui.recorddetail.rememberRecordEditor
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.TimeZone

/** Fixed clocks are scoped to this component host only. */
class CatchTimeUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val zone = TimeZone.getTimeZone("Asia/Shanghai")
    private val photo = CatchMinute(2026,12,23,10,10).instant(zone)!!
    private var now = CatchMinute(2026,12,30,14,21).instant(zone)!!
    private val output = mutableListOf<Long>()
    private var dismissed = 0
    private var owner by mutableStateOf("first")

    private fun open(reduced: Boolean = true, trusted: Boolean = true) {
        rule.setContent {
            YujianTheme {
                CatchTimeSheet(owner, photo, photo.takeIf { trusted }, zone,
                    { dismissed++ }, { output.add(it) }, { now }, reduced)
            }
        }
    }
    private fun tag(id: String) = rule.onNodeWithTag("time-$id")
    private fun click(id: String) = tag(id).performClick()
    private fun expect(value: CatchMinute) {
        rule.runOnIdle { assertEquals(listOf(value.instant(zone)), output) }
    }

    @Test fun confirmMonthDoesNotWriteAndUnselectedMonthStaysOpen() {
        open()
        click("month-toggle")
        rule.onNodeWithContentDescription("上个月").performClick()
        click("confirm")
        rule.onNodeWithText("请在当前月选择日期").assertExists()
        click("month-toggle")
        tag("year").assertExists()
        click("confirm")
        tag("date-2026-11-23").assertIsSelected()
        click("date-2026-11-18")
        rule.runOnIdle { assertTrue(output.isEmpty()) }
        click("confirm")
        expect(CatchMinute(2026,11,18,10,10))
    }
    @Test fun shortcutsStayInTheirCurrentPane() {
        open()
        for (mode in listOf("minute", "calendar", "month")) {
            if (mode != "minute") click("month-toggle")
            for ((shortcut, day) in listOf("现在" to 30, "昨天" to 29, "拍摄时间" to 23)) {
                rule.onNodeWithText(shortcut).performClick()
                if (mode == "calendar") tag("date-2026-12-$day").assertIsSelected()
                else tag(mode).assertExists()
                rule.runOnIdle { assertTrue(output.isEmpty()) }
            }
        }
        click("confirm")
        rule.runOnIdle { assertTrue(output.isEmpty()) }
        click("confirm")
        expect(CatchMinute(2026,12,23,10,10))
    }
    @Test fun noPhotoRollbackAndCancelDoNotCommit() {
        open(trusted = false)
        rule.onNodeWithText("拍摄时间").assertIsNotEnabled()
        rule.onNodeWithText("现在").performClick()
        now -= 60000
        click("confirm")
        rule.onNodeWithText("不能选择未来时间，请重新选择").assertExists()
        click("dismiss")
        rule.runOnIdle { assertTrue(output.isEmpty()); assertEquals(1,dismissed) }
    }
    @Test fun changingIdentityDropsPendingDraft() {
        open(false)
        rule.onNodeWithText("现在").performClick()
        rule.runOnIdle { owner = "second" }
        click("confirm")
        expect(CatchMinute(2026,12,23,10,10))
    }
    @Test fun accessibilityAdjustsOneMinute() {
        open()
        val action = tag("minute").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].first()
        rule.runOnIdle { assertTrue(action.action()) }
        click("confirm")
        expect(CatchMinute(2026,12,23,10,11))
    }

    @Test fun failedParentSaveKeepsTheExactEditedInstantForRetry() {
        val original = "2025-11-18T10:12:42.123+08:00"
        val record = RemoteCatch("fixture", "", "", "", 1f, "", original, original)
        lateinit var editor: RecordEditor
        val attempts = mutableListOf<String>()
        rule.setContent {
            YujianTheme {
                editor = rememberRecordEditor(record, emptyList(), { dismissed++ }, {
                    attempts.add(it.capturedAt)
                    attempts.size == 2
                }, initialTarget = CatchEditTarget.TIME)
            }
        }
        val action = tag("minute").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.CustomActions].first()
        rule.runOnIdle { assertTrue(action.action()) }
        click("confirm")
        val expected = "2025-11-18T10:13:42.123+08:00"
        var retryAt = 0L
        rule.runOnIdle {
            assertEquals(expected, editor.preview.capturedAt)
            editor.save()
            editor.save()
            retryAt = android.os.SystemClock.uptimeMillis() + 251
        }
        rule.runOnIdle {
            assertEquals(listOf(expected), attempts)
            assertEquals(0, dismissed)
            assertEquals(expected, editor.preview.capturedAt)
            assertNotNull(editor.error)
        }
        rule.waitUntil { android.os.SystemClock.uptimeMillis() >= retryAt }
        rule.runOnIdle {
            editor.save()
            assertEquals(listOf(expected, expected), attempts)
            assertEquals(1, dismissed)
            assertEquals(original, record.capturedAt)
        }
    }
}
