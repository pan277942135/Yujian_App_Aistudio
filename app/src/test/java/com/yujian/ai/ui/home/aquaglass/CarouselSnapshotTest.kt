package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarouselSnapshotTest {
    @Test fun movingPageReusesOnlyValidRefractionSnapshot() {
        val activity = CarouselSnapshotActivity()
        var scrolling = false
        val first = { scrolling }
        activity.attach(first)
        assertTrue(activity.refresh(hasViewportSnapshot = true))
        scrolling = true
        assertFalse(activity.refresh(hasViewportSnapshot = true))
        assertTrue(activity.refresh(hasViewportSnapshot = false))
        scrolling = false
        assertTrue(activity.refresh(hasViewportSnapshot = true))
    }

    @Test fun replacingPagerDoesNotLeaveStaleScrollOwner() {
        val activity = CarouselSnapshotActivity()
        val first = { false }
        val next = { true }
        activity.attach(first)
        activity.attach(next)
        activity.detach(first)
        assertFalse(activity.refresh(true))
        activity.detach(next)
        assertTrue(activity.refresh(true))
    }
}
