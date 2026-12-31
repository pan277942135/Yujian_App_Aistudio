package com.yujian.ai

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.yujian.ai.ui.recognition.v3.ResultEdits
import com.yujian.ai.ui.recognition.v3.ResultFields
import com.yujian.ai.ui.recognition.v3.ResultSurface
import com.yujian.ai.ui.theme.YujianTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** R25.3-03/04 runtime contract on the production ResultSurface composable. */
@RunWith(AndroidJUnit4::class)
class ResultSurfaceR253RuntimeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun decimalEditingPreservesIntermediateTextSelectionAndSurvivesParentRecomposition() {
        var length by mutableStateOf("")
        var weight by mutableStateOf("")
        var tick by mutableStateOf(0)
        composeRule.setContent {
            YujianTheme {
                Box(Modifier.size(360.dp, 720.dp)) {
                    ResultSurface(
                        fields = ResultFields(
                            time = if (tick == 0) "20:47" else "20:48",
                            galleryDefault = false,
                            length = length,
                            weight = weight,
                            heightOverWidth = 1.2f,
                        ),
                        actions = ResultEdits(
                            back = {},
                            species = {},
                            place = {},
                            date = {},
                            length = { length = it },
                            weight = { weight = it },
                            story = {},
                            voice = {},
                            save = { _: Boolean -> },
                            error = null,
                        ),
                        h = 1f,
                        hero = { modifier -> Box(modifier.background(Color.DarkGray)) },
                    )
                }
            }
        }

        val lengthNode = composeRule.onNodeWithTag("result-length")
        lengthNode.assertIsDisplayed()
        lengthNode.performTextInput("12")
        lengthNode.performTextInput(".")
        lengthNode.performTextInput("5")
        composeRule.waitForIdle()

        assertEquals("12.5", length)
        assertEquals(
            "12.5",
            lengthNode.fetchSemanticsNode().config[SemanticsProperties.EditableText].text,
        )
        assertEquals(
            TextRange(4, 4),
            lengthNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )

        // Parent echo / unrelated recomposition must not reset text or cursor.
        composeRule.runOnIdle { tick = 1 }
        composeRule.waitForIdle()
        assertEquals("12.5", length)
        assertEquals(
            TextRange(4, 4),
            lengthNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )

        // Insert in the middle: selection is owned by the field and survives recomposition.
        lengthNode.performTextInputSelection(TextRange(2, 2))
        composeRule.waitForIdle()
        assertEquals(
            TextRange(2, 2),
            lengthNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )
        composeRule.runOnIdle { tick = 2 }
        composeRule.waitForIdle()
        assertEquals(
            TextRange(2, 2),
            lengthNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )
        lengthNode.performTextInput("9")
        composeRule.waitForIdle()
        assertEquals("129.5", length)
        assertEquals("129.5", lengthNode.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)

        // Select a range (and keep it across recomposition) then overwrite it.
        lengthNode.performTextInputSelection(TextRange(1, 3))
        composeRule.waitForIdle()
        assertEquals(
            TextRange(1, 3),
            lengthNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )
        composeRule.runOnIdle { tick = 3 }
        composeRule.waitForIdle()
        assertEquals(
            TextRange(1, 3),
            lengthNode.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange],
        )
        lengthNode.performTextInput("7")
        composeRule.waitForIdle()
        assertEquals("17.5", length)
        assertEquals("17.5", lengthNode.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)

        // Clear and re-enter, then switch to weight without corrupting length.
        lengthNode.performTextClearance()
        composeRule.waitForIdle()
        assertEquals("", length)
        lengthNode.performTextInput("12.5")
        composeRule.waitForIdle()
        assertEquals("12.5", length)

        val weightNode = composeRule.onNodeWithTag("result-weight")
        weightNode.performTextInput("1.28")
        composeRule.waitForIdle()
        assertEquals("1.28", weight)
        assertEquals("12.5", length)
        assertEquals("1.28", weightNode.fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        assertFalse(lengthNode.fetchSemanticsNode().config[SemanticsProperties.EditableText].text.isEmpty())
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun storyInsertAtLimitPreservesTailSelectionAndOverflowNotice() {
        val tail = "鱼".repeat(297) + "尾"
        var note by mutableStateOf("首" + tail)
        var notices = 0
        var tick by mutableStateOf(0)
        composeRule.setContent {
            YujianTheme {
                Box(Modifier.size(360.dp, 720.dp)) {
                    ResultSurface(
                        fields = ResultFields(time = "20:4$tick", galleryDefault = false, story = note),
                        actions = ResultEdits(
                            back = {}, species = {}, place = {}, date = {}, length = {}, weight = {},
                            story = { note = it }, voice = {}, save = {}, error = null,
                            storyOverflow = { notices++ },
                        ),
                        h = 1f, hero = { Box(it.background(Color.DarkGray)) },
                    )
                }
            }
        }
        val editor = composeRule.onNodeWithTag("result-story")
        editor.performScrollTo().performTextInputSelection(TextRange(1))
        editor.performTextInput("🙂新")
        composeRule.runOnIdle {
            assertEquals("首🙂" + tail, note)
            assertEquals(1, notices)
            tick++
        }
        assertEquals(TextRange(3), editor.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
        editor.performTextInput("再")
        composeRule.runOnIdle {
            assertEquals("首🙂" + tail, note)
            assertEquals(2, notices)
        }
        editor.performTextInputSelection(TextRange(1, 3))
        editor.performTextInput("浪")
        composeRule.runOnIdle { assertEquals("首浪" + tail, note) }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun immersiveMetricKeysSelectionAndNewDraft() {
        var length by mutableStateOf("")
        var weight by mutableStateOf("")
        var tick by mutableStateOf(0)
        var draft by mutableStateOf("first")
        var immersive = false
        composeRule.setContent {
            YujianTheme {
                Box(Modifier.size(360.dp, 720.dp)) {
                    ResultSurface(
                        fields = ResultFields(
                            time = "20:4$tick", galleryDefault = true, length = length, weight = weight,
                            uprightWidthPx = 900, uprightHeightPx = 1200, immersive = true, metricDraft = draft,
                        ),
                        actions = ResultEdits(
                            back = {}, species = {}, place = {}, date = {}, length = { length = it },
                            weight = { weight = it }, story = {}, voice = {}, save = {}, error = null,
                        ),
                        h = 1f, hero = { Box(it.background(Color.DarkGray)) },
                        onHeroPlanResolved = { immersive = it.immersive != null },
                    )
                }
            }
        }
        val l = composeRule.onNodeWithTag("result-length", useUnmergedTree = true)
        val w = composeRule.onNodeWithTag("result-weight", useUnmergedTree = true)
        fun check(first: Boolean, text: String, range: TextRange = TextRange(text.length)) {
            composeRule.waitForIdle()
            val config = (if (first) l else w).fetchSemanticsNode().config
            assertEquals(text, config[SemanticsProperties.EditableText].text)
            assertEquals(range, config[SemanticsProperties.TextSelectionRange])
            composeRule.runOnIdle { assertEquals(text, if (first) length else weight) }
        }
        fun type(first: Boolean, keys: String) {
            keys.forEachIndexed { index, digit ->
                (if (first) l else w).performTextInput(digit.toString())
                check(first, keys.take(index + 1))
            }
        }
        l.assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(true, immersive) }
        type(true, "18")
        type(false, "1.6")
        l.performTextClearance()
        type(true, "12.5")
        l.performTextInputSelection(TextRange(2))
        composeRule.runOnIdle { tick++ }
        check(true, "12.5", TextRange(2))
        l.performTextInput("9")
        check(true, "129.5", TextRange(3))
        l.performTextInputSelection(TextRange(1, 3))
        check(true, "129.5", TextRange(1, 3))
        l.performTextInput("7")
        check(true, "17.5", TextRange(2))
        l.performTextClearance()
        check(true, "")
        type(true, "18")
        check(false, "1.6")
        composeRule.runOnIdle { draft = "second"; length = ""; weight = "" }
        check(true, "")
        check(false, "")
    }
}
