package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class CrystalTimelineTest {
    @Test fun retryMayPreserveThePhotoAndWaterButNeverReusesACancelledAttempt() {
        val clock = CrystalTimeline(100)
        val first = ScanOwner("session", "original", "photo", "pixels", 4L)
        clock.owner = first
        assertNull(clock.preparedOwnerFor("other", "pixels", 4L))
        assertNull(clock.preparedOwnerFor("photo", "different", 4L))
        assertNull(clock.preparedOwnerFor("photo", "pixels", 5L))
        assertSame(first, clock.preparedOwnerFor("photo", "pixels", 4L))
        clock.claimed = true
        assertNull(clock.preparedOwnerFor("photo", "pixels", 4L))
        assertSame(first, clock.owner)
        assertEquals(200L, clock.age(300))
    }

    @Test fun allGalleryDelaysKeepWaterAliveAcrossPhotoAndShow() {
        for (prep in listOf(1000L, 3000L)) for (model in listOf(1000L, 3000L, 6000L, 12000L)) {
            val clock = CrystalTimeline(100)
            clock.mark("galleryCallback", 800)
            clock.mark("drawable", 810)
            val photo = 810 + prep
            val start = photo + model
            for (t in 810..start + 16 step 16) {
                if (t >= photo) clock.mark("firstPhotoDraw", t)
                if (t >= start) {
                    clock.mark("modelDone", t)
                    clock.mark("showStart", t)
                }
                clock.drawn(t)
                assertEquals(99.27f, clock.diameter(99.27f), 0f)
                assertEquals(t - 100, clock.age(t))
                assertNotEquals(clock.phase(t), clock.phase(t - 16))
            }
            val trace = clock.snapshot()
            assertTrue(trace.getValue("firstWaterDraw") < photo)
            assertEquals(16L, trace["maxWaitFrameGap"])
            assertTrue(trace.getValue("showStart") >= start)
        }
    }

    @Test fun realInferenceDelayDoesNotShortenOrRestartTheShow() {
        for (ready in listOf(800L, 2500L, 4500L, 5800L, 5801L, 6500L, 10000L, 12000L, 59999L)) {
            val c = FishScanRevealController()
            c.start(0)
            assertNull(c.frame(ready - 1).sElapsedMs)
            c.onClassifierReady(ready)
            c.onMaskReady(ready)
            c.onResultPrepared(ready)
            assertEquals(ready, c.sAtMs)
            assertEquals(ready + 5680, c.hAtMs)
            assertTrue(c.frame(ready + 6199).transition < 1f)
            assertEquals(1f, c.frame(ready + 6200).transition, 0f)
        }
    }

    @Test fun backgroundTimeIsExcludedFromShowButNotInference() {
        val clock = ForegroundClock()
        clock.start(1000)
        clock.visibility(false, 1200)
        clock.visibility(false, 1300)
        assertEquals(1200L, clock.time(2000))
        clock.visibility(true, 3200)
        assertEquals(1200L, clock.time(3200))
        assertEquals(7200L, clock.time(9200))
        clock.start(10000)
        assertEquals(10000L, clock.time(10000))
    }

    @Test fun messagingDependsOnlyOnStablePhotoAndReadyWinsTies() {
        assertNull(scanWait(799, false, false).message)
        assertEquals("鱼种识别中", scanWait(800, false, false).message)
        assertEquals("识别还需要一点时间", scanWait(5000, false, false).message)
        assertFalse(scanWait(9999, false, false).actions)
        assertTrue(scanWait(10000, false, false).actions)
        assertNull(scanWait(10000, true, false).message)
        assertTrue(scanWait(0, false, true).actions)
    }
}
