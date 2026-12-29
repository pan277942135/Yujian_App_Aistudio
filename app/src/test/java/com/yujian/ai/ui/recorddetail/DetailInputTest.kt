package com.yujian.ai.ui.recorddetail

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test

class DetailInputTest {
    @Test fun viewportUsesTheOuterFrameAndCountsNavigationOnce() {
        for ((width, height, expected) in listOf(
            Triple(393, 872, listOf(356, 373, 326, 248)),
            Triple(347, 768, listOf(313, 328, 287, 218)),
            Triple(360, 740, listOf(267, 283, 257, 210)),
        )) {
            val v = DetailLayout(width.toFloat(), height.toFloat(), 0f)
            listOf(v.browse, v.edit, v.numeric, v.keypad).forEachIndexed { i, f ->
                assertEquals(expected[i].toFloat(), f, 1f)
            }
        }
        val v = DetailLayout(393f, 872f, 24f)
        assertEquals(262f, v.keypad)
        assertEquals(263f, v.hero(1f, 0f, 299f, true))
        assertEquals(248f, v.hero(1f, 0f, 395f, true))
    }

    @Test fun rangeEditAndBackspace() {
        fun edit(s: String, a: Int, b: Int, key: String) = DeltaEdit.replace(TextFieldValue(s, TextRange(a,b)), key)
        assertEquals("2", edit("12.0",0,4,"2").text)
        assertEquals("0.", edit("1.3",3,0,".").text)
        assertEquals("12.04", edit("12.34",3,4,"0").text)
        assertEquals("1.34", edit("12.34",2,2,"⌫").text)
        assertEquals("", edit("12.34",5,0,"⌫").text)
        assertEquals("1234.56", edit("1234.56",7,7,"7").text)
        assertEquals("1234.56", edit("1234.56",1,1,"9").text)
    }

    @Test fun preserveHistoryAndValidate() {
        for (s in listOf("", "1000", "0.01", "1.", "12.00")) assertFalse(DeltaEdit.invalid(s,null))
        for (s in listOf("0","1000.01","NaN","0.")) assertTrue(DeltaEdit.invalid(s,null))
        assertFalse(DeltaEdit.invalid("1000.01",1000.01f))
    }

    @Test fun ownerLifetimeAndDoubleSave() {
        val old = EditLifetime()
        assertTrue(old.begin(1))
        assertFalse(old.begin(2))
        assertTrue(old.begin(999))
        old.dispose()
        assertFalse(old.begin(1500))
    }

    @Test fun anchorFollowsStableKey() {
        val anchor = FlowR2VisualAnchor()
        anchor.capture(2, 41, "memory")
        anchor.capture(0, 0, "hero")
        assertEquals(1 to 41, anchor.take(2,listOf("hero","memory")))
    }

    @Test fun noteDoesNotSplitSurrogatesOrDuplicateDictation() {
        val s = "湖".repeat(298) + "\n"
        val full = DeltaEdit.dictate(s, "🐟")
        assertEquals(300, full.codePointCount(0,full.length))
        assertEquals(full, DeltaEdit.story(full, full + "鱼"))
        assertEquals(full, DeltaEdit.dictate(full, "🐟"))
        assertEquals(s, DeltaEdit.story(full, s))
    }
}
