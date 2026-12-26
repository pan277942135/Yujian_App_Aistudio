package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ui.designsystem.components.dismissWaterSheet
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterSheetGestureTest {
    @Test fun shortPullRestoresAndLongOrFastDownwardDragCancels() {
        assertFalse(dismissWaterSheet(.22f, 100f))
        assertFalse(dismissWaterSheet(.15f, -1100f))
        assertFalse(dismissWaterSheet(.01f, 1600f))
        assertTrue(dismissWaterSheet(.34f, 0f))
        assertTrue(dismissWaterSheet(.12f, 1100f))
    }
}
