package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaitGlowTest {
    private val reference = WaitGlow(584.0, 1046.0, 58.0)

    @Test fun bothCentersAndIntensitiesMatchTheR1Landmarks() {
        val samples = listOf(
            listOf(0, 3628, 468, 23, 0),
            listOf(620, 4188, 1066, 226, 138),
            listOf(1280, 5171, 2073, 234, 102),
            listOf(2220, 6230, 3116, 252, 138),
            listOf(2760, 468, 3644, 244, 148),
            listOf(3300, 1027, 4168, 231, 105),
            listOf(4110, 2104, 5206, 230, 110),
            listOf(5100, 3069, 6178, 251, 139),
            listOf(5700, 3628, 448, 62, 17),
            listOf(6000, 3628, 468, 23, 0),
        )
        for ((ms, hot, cold, main, sub) in samples) {
            val sample = reference.lightAt(ms.toLong())
            assertEquals("R1 at $ms", listOf(hot, cold, main, sub),
                listOf(sample.hot, sample.cold, sample.hotAlpha, sample.coldAlpha))
        }
    }

    @Test fun stretchChangesTheArcButKeepsOneForwardLapAndAQuietTail() {
        for (ratio in listOf(.01, .1, .5, 1.0, 2.0, 10.0, 100.0)) {
            val track = WaitGlow(500.0, 500.0 * ratio, 48 * minOf(1.0, ratio))
            val start = track.lightAt(0)
            var previous = start.arcPx
            for (ms in 1L..6000L) {
                val sample = track.lightAt(ms)
                assertTrue("reversal at $ms, aspect $ratio", sample.arcPx >= previous - 1e-8)
                assertTrue(sample.coldAlpha < sample.hotAlpha)
                previous = sample.arcPx
            }
            assertEquals(WaitGlow.LENGTH, previous - start.arcPx, 1e-8)
            assertEquals(track.lightAt(6000), track.lightAt(59999))
            assertEquals(track.lightAt(5700).hot, start.hot)
            assertEquals(track.lightAt(2220).arcPx, WaitGlow.LENGTH - track.arc / 2, 1e-8)
        }
    }

    @Test fun photoFitsInsideProtectedCardWithoutChangingAspectOrMaskCoordinates() {
        val owner = ScanOwner("s", "a", "photo", "hash", 1)
        val view = ScanViewport(694f, 1536f)
        val referenceBox = WaitGlow.card(ScanProjection.create(owner, view, 584, 1046))
        assertEquals(55f, referenceBox.left, .001f)
        assertEquals(86f, referenceBox.top, .001f)
        assertEquals(58f, WaitGlow.radius(referenceBox), .001f)
        for (vp in listOf(view, ScanViewport(1536f, 694f, safeLeft = 32f, safeTop = 64f),
            ScanViewport(320f, 712f, safeRight = 36f, promptHalfHeight = 48f))) {
            for ((w, h) in listOf(100 to 3000, 4000 to 150, 600 to 600, 1300 to 1900)) {
                val stage = ScanProjection.create(owner, vp, w, h)
                val card = WaitGlow.card(stage)
                assertTrue(card.left >= vp.safeLeft && card.right <= vp.width - vp.safeRight)
                assertTrue(card.top >= vp.safeTop && card.bottom <= vp.protection.bottom + .001f)
                assertEquals(w.toFloat() / h, card.width / card.height, .001f)
                assertEquals(stage.owner, owner)
            }
        }
    }

    @Test fun showUsesRealReadinessAndReturnsToOriginalProjectionBeforePerimeter() {
        assertEquals(0f, WaitGlow.restore(null, false), 0f)
        assertEquals(0f, WaitGlow.restore(0, false), 0f)
        assertEquals(.5f, WaitGlow.restore(110, false), 0f)
        assertEquals(1f, WaitGlow.restore(220, false), 0f)
        assertEquals(1f, WaitGlow.restore(0, true), 0f)
        for (ready in listOf(150L, 620L, 3300L, 14000L)) {
            val controller = FishScanRevealController()
            controller.start(0)
            controller.onClassifierReady(ready)
            controller.onMaskReady(ready)
            controller.onResultPrepared(ready)
            assertEquals(ready, controller.sAtMs)
            assertEquals(1f, controller.frame(ready + 6200).transition, 0f)
        }
    }
}
