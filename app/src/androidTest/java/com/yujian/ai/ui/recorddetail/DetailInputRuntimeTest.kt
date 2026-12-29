package com.yujian.ai.ui.recorddetail

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.yujian.ai.catches.BsideStatus
import com.yujian.ai.catches.CatchRecordEditDraft
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.theme.YujianTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DetailInputRuntimeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val item = RemoteCatch(id = "test", imageUrl = "one", speciesId = "grass_carp",
        speciesName = "草鱼", confidence = .92f, modelVersion = "test",
        capturedAt = "2026-09-25T08:05:42.678-05:00", createdAt = "2026-09-25T08:05:42.678-05:00",
        lengthCm = 12f, weightKg = 1.3f, bsideStatus = BsideStatus.NONE)
    private lateinit var current: RecordEditor
    private val calls = mutableListOf<CatchRecordEditDraft>()
    private var generation by mutableStateOf(0)
    private var success = false
    private var dismissed = false

    private fun bind() {
        rule.setContent {
            YujianTheme {
                key(generation) {
                    val editor = rememberRecordEditor(item.copy(imageUrl = "v$generation"), emptyList(),
                        { dismissed = true }, { calls.add(it); success })
                    SideEffect { current = editor }
                    Column {
                        FishRecordDetailTopBar(editor.close, {}, {}, null, null, false, item.id, editor, {})
                        FishRecordMetadata(editor.preview, 360, 1f, {}, editor, editor.choose)
                        editor.note()
                        if (editor.padOpen) DetailKeypad(editor, 1f)
                    }
                }
            }
        }
    }

    @Test fun selectionValidationAndIsolation() {
        bind()
        fun tap(tag: String) { rule.onNodeWithTag("detail_$tag").performClick() }
        tap("LENGTH")
        tap("key_2")
        tap("key_5")
        tap("WEIGHT")
        tap("key_1")
        tap("key_.")
        tap("key_7")
        rule.runOnIdle { assertEquals("25", current.length); assertEquals("1.7", current.weight) }
        tap("LENGTH")
        tap("key_0")
        rule.onNodeWithTag("fish_record_save_button").assertIsNotEnabled()
        tap("key_⌫")
        rule.runOnIdle { assertNull(current.preview.lengthCm); assertTrue(current.enabled) }
        val old = rule.runOnIdle { current.save.also { generation++ } }
        rule.runOnIdle {
            old()
            assertTrue(calls.isEmpty())
            assertEquals("12.0", current.length)
            assertFalse(dismissed)
        }
    }

    @Test fun boundedNoteAndFailedSubmission() {
        bind()
        val input = rule.onNodeWithTag("fish_record_story_input")
        val initial = "湖".repeat(298) + "\n"
        input.performTextReplacement(initial)
        rule.onNodeWithTag("detail_count").assertTextEquals("299 / 300")
        input.performTextReplacement(initial + "🐟")
        input.performTextReplacement(initial + "🐟湖")
        rule.onNodeWithTag("detail_count").assertTextEquals("300 / 300")
        input.performTextReplacement(initial)
        rule.runOnIdle { current.save(); current.save() }
        rule.onNodeWithText("保存失败，修改仍保留在这里，请重试。").assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, calls.size); assertFalse(dismissed); success = true }
        // A deliberate retry after the duplicate-tap window.
        android.os.SystemClock.sleep(350)
        rule.onNodeWithTag("fish_record_save_button").performClick()
        rule.runOnIdle {
            assertEquals(2, calls.size)
            assertTrue(dismissed)
            assertEquals(initial, calls.last().story)
            assertEquals(item.capturedAt, calls.last().capturedAt)
        }
    }
}
