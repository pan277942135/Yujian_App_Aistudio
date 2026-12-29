package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class HomeC0FramesTest {
    private val key = HomeC0Key("owner", "record", "a".repeat(64), 1200, 960, 547, 635,
        2f, "plan", 1L, 2L)

    @Test fun pagedBackToSameReceiptReusesOnlyExactPixels() {
        val pages = HomeC0Frames<String,Any>()
        val image = Any()
        pages.store(key, image, 547*635*4)
        assertSame(image, pages[key.copy()])
        listOf(key.copy(owner = "other"), key.copy(record = "other"),
            key.copy(digest = "b".repeat(64)), key.copy(sourceWidth = 600),
            key.copy(sourceHeight = 480), key.copy(width = 548), key.copy(height = 621),
            key.copy(density = 2.00001f), key.copy(plan = "different"),
            key.copy(generation = 2), key.copy(session = 3)).forEach { assertNull(pages[it]) }
        assertNull(HomeC0Frames<String,Any>()[key])
    }

    @Test fun boundedPagerEvictsLeastUsedAndRejectsOversizedPixels() {
        val frames = HomeC0Frames<String,Any>()
        val image = Any()
        frames.store(key, image, 1)
        for (i in 1..3) frames.store(key.copy(record = "$i"), Any(), 1)
        assertSame(image, frames[key])
        frames.store(key.copy(record = "4"), Any(), 1)
        assertNull(frames[key.copy(record = "1")])
        assertSame(image, frames[key])
        val huge = key.copy(record = "huge")
        frames.store(huge, image, 2*1024*1024+1)
        assertNull(frames[huge])
    }
}
