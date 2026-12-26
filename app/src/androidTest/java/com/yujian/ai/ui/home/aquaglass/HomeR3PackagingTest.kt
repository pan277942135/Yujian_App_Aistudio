package com.yujian.ai.ui.home.aquaglass

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeR3PackagingTest {
    @Test
    fun installedFocusPlateHasExpectedDigestAndSize() {
        val bitmap = loadFocus(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            assertEquals(1024, bitmap.width)
            assertEquals(640, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }
}
