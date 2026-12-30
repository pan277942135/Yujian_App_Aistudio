package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class ResultStoryLimitTest {
    @Test fun fullNoteDoesNotLoseItsTailOrCursorOnInsertion() {
        val original = "鱼".repeat(298) + "🙂尾"
        val before = TextFieldValue(original, TextRange(1))
        val proposed = TextFieldValue("鱼新" + original.drop(1), TextRange(2))
        assertEquals(before, limitStoryEdit(before, proposed))
    }

    @Test fun acceptsOnlyAvailableCodePointsAndMapsCursorBeforeSuffix() {
        val tail = "水".repeat(297) + "尾"
        val old = TextFieldValue("首" + tail, TextRange(1))
        val paste = TextFieldValue("首🙂鱼" + tail, TextRange(4))
        val accepted = limitStoryEdit(old, paste)
        assertEquals("首🙂" + tail, accepted.text)
        assertEquals(TextRange(3), accepted.selection)
    }

    @Test fun replacesOnlySelectedRangeEvenWithRepeatedText() {
        val tail = "鱼".repeat(298)
        val old = TextFieldValue("头鱼" + tail, TextRange(2, 1))
        val paste = TextFieldValue("头🙂鱼" + tail, TextRange(4))
        assertEquals(TextFieldValue("头🙂" + tail, TextRange(3)), limitStoryEdit(old, paste))
    }

    @Test fun preservesCompositionAndReversedSelectionBelowLimit() {
        val value = TextFieldValue("鱼\n🙂", TextRange(4, 2), TextRange(0, 1))
        assertSame(value, limitStoryEdit(TextFieldValue(), value))
    }

    @Test fun replacementAtEndDoesNotSplitSupplementaryCharacters() {
        val prefix = "鱼".repeat(299)
        assertEquals(prefix + "🙂", limitStoryText(prefix + "旧", prefix + "🙂多"))
        assertEquals(prefix + "尾", limitStoryText(prefix + "尾", prefix + "尾新尾"))
        assertEquals(prefix + "头", limitStoryText(prefix, prefix + "头多"))
    }
}
