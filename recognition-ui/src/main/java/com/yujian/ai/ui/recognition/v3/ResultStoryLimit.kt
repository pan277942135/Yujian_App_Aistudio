package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

private const val STORY_LIMIT = 300

// Clip the insertion, not the tail of the existing note. A collapsed IME cursor
// marks the end of the replacement even when inserted text repeats the suffix.
internal fun limitStoryEdit(before: TextFieldValue, proposed: TextFieldValue): TextFieldValue {
    val next = proposed.text
    val overflow = next.codePointCount(0, next.length) - STORY_LIMIT
    if (overflow <= 0) return proposed
    val old = before.text
    var end = next.length
    var previousEnd = old.length
    val cursor = if (proposed.selection.collapsed) proposed.selection.end else 0
    while (end > cursor && previousEnd > 0) {
        val cp = next.codePointBefore(end)
        if (cp != old.codePointBefore(previousEnd)) break
        val units = Character.charCount(cp)
        end -= units
        previousEnd -= units
    }
    // A host reset or a non-IME edit may leave the selection before the edit.
    // Fall back to the previous value if there are too few changed code points.
    if (next.codePointCount(0, end) < overflow) return before
    val cut = next.offsetByCodePoints(end, -overflow)
    val accepted = next.removeRange(cut, end)
    if (accepted == old) return before
    fun map(position: Int) = when {
        position <= cut -> position
        position >= end -> position - (end - cut)
        else -> cut
    }
    val selection = TextRange(map(proposed.selection.start), map(proposed.selection.end))
    val composing = proposed.composition?.let {
        TextRange(map(it.start), map(it.end)).takeUnless { range -> range.collapsed }
    }
    return TextFieldValue(accepted, selection, composing)
}

fun limitStoryText(previous: String, proposed: String): String =
    when {
        proposed.codePointCount(0, proposed.length) <= STORY_LIMIT -> proposed
        proposed.startsWith(previous) -> proposed.substring(0, proposed.offsetByCodePoints(0, STORY_LIMIT))
        else -> limitStoryEdit(TextFieldValue(previous), TextFieldValue(proposed)).text
    }
