package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class SavedPhotoFlightTest {
    @Test fun memoryPreviewRequiresExactActorPhotoClientAndAttachmentGeneration() {
        val key = SaveDestinationKey("token", "guest:a", "fish", "v1", true, "attempt", "client")
        fun accepts(candidate: SaveDestinationKey, revision: Long = 7) =
            SaveMotion.ownsMemoryPhoto(candidate, "guest:a", "fish", "client", "v1", 7, revision)
        assertTrue(accepts(key))
        assertFalse(accepts(key.copy(owner = "guest:b")))
        assertFalse(accepts(key.copy(record = "new")))
        assertFalse(accepts(key.copy(version = "v2")))
        assertFalse(accepts(key.copy(client = null)))
        assertFalse(accepts(key, 8))
    }

    @Test fun onlyTheSameInboundMemoryFlightCanDeferBack() {
        val key = SaveDestinationKey("token", "guest:a", "fish", "v1", false, "attempt", "client")
        assertTrue(SaveMotion.isMemoryArrival(key, key.copy()))
        assertFalse(SaveMotion.isMemoryArrival(null, null))
        assertFalse(SaveMotion.isMemoryArrival(key, null))
        assertFalse(SaveMotion.isMemoryArrival(null, key))
        val home = key.copy(home = true)
        assertFalse(SaveMotion.isMemoryArrival(home, home))
        for (other in listOf(home, key.copy(owner = "guest:b"), key.copy(token = "next"),
                key.copy(record = "other"), key.copy(version = "v2"), key.copy(attempt = "retry"),
                key.copy(client = "new"))) {
            assertFalse(SaveMotion.isMemoryArrival(key, other))
        }
    }

    @Test fun fastSecondBackOrStaleDestinationNeverStartsAnotherPop() {
        assertTrue(SaveMotion.canReturn(true, false))
        assertFalse(SaveMotion.canReturn(true, true))
        assertFalse(SaveMotion.canReturn(false, false))
        assertFalse(SaveMotion.canReturn(false, true))
    }

    @Test fun poppedMemoryPageNeedsRetainedPixelsOtherwiseUseTheMeasuredPhoto() {
        assertFalse(SaveMotion.canHoldSource(0f, true, true, false))
        assertTrue(SaveMotion.canHoldSource(0f, true, true, true))
        assertTrue(SaveMotion.canHoldSource(0f, true, false, false))
        assertFalse(SaveMotion.canHoldSource(0f, false, true, true))
        assertFalse(SaveMotion.canHoldSource(.01f, true, true, true))
    }

    @Test fun directDetailKeepsTheFeatherWhenItsOwnWaterIsVisible() {
        val viewport = androidx.compose.ui.geometry.Size(720f, 1600f)
        val box = Rect(0f, 0f, 720f, 959f)
        val target = PhotoEndpoint(box, box, 0f, 0f, membraneAlpha = 0f)
        assertEquals(.98f, SaveMotion.arrivalFade(target, viewport, true, home = true), .001f)
        assertTrue(SaveMotion.arrivalFade(target, viewport, true, home = false) in .80f.. .86f)
    }

    @Test fun delayedFirstDrawDoesNotResetTheFlightClock() {
        assertEquals(.5f, SaveMotion.elapsedProgress(160), 0f)
        assertTrue(SaveMotion.position(SaveMotion.elapsedProgress(306)) < 1f)
        assertTrue(SaveMotion.elapsedProgress(319)<1f)
        assertEquals(1f, SaveMotion.elapsedProgress(320), 0f)
        assertEquals(1f, SaveMotion.elapsedProgress(539), 0f)
    }

    @Test fun onlyCurrentCenteredRecordCanTakeOwnership() {
        val key = SaveDestinationKey("token","guest","one","v1",true)
        for (wrong in listOf(key.copy(token="old"),key.copy(owner="other"),key.copy(record="two"),
            key.copy(version="v2"),key.copy(home=false))) assertFalse(key.accepts(wrong,true))
        assertFalse(key.accepts(key,false))
        assertTrue(key.accepts(key,true))
        val detail = key.copy(home=false)
        assertTrue(detail.accepts(detail,false))
    }

    @Test fun directSaveNeverExposesTheBackdropBelowTheFlyingPhoto() {
        for (ms in 0..320) {
            val p = SaveMotion.elapsedProgress(ms.toLong())
            val outgoing = SaveMotion.sheetOpacity(p, home = false)
            assertEquals(if (ms == 0) 1f else 0f, outgoing, 0f)
            assertEquals(SaveMotion.opacity(p), SaveMotion.sheetOpacity(p, home = true), 0f)
            val detail = SaveMotion.pageOpacity(p, home = false)
            assertEquals("gap at $ms ms", 1f, outgoing + (1f - outgoing) * detail, 1e-6f)
            assertEquals(SaveMotion.destinationOpacity(p), SaveMotion.pageOpacity(p, home = true), 0f)
        }
    }

    @Test fun departureAndDestinationUseIndependentWindows() {
        for (ms in 0..320) {
            val p = ms/320f
            assertEquals(1f, SaveMotion.seam(p, 1f, 0f)+SaveMotion.seam(p, 0f, 1f), 1e-6f)
            assertEquals(1f, SaveMotion.seam(p, 1f, 1f), 0f)
            if (p <= .66f) assertEquals(1f, SaveMotion.seam(p, 1f, 0f), 0f)
            if (p >= .32f) assertEquals(0f, SaveMotion.opacity(p), 0f)
            if (p <= .16f) assertEquals(0f, SaveMotion.destinationOpacity(p), 0f)
            if (p >= .81f) assertEquals(1f, SaveMotion.destinationOpacity(p), 0f)
        }
        assertEquals(.5f, SaveMotion.opacity(.16f), 1e-5f)
        assertEquals(0f, SaveMotion.destinationOpacity(0f), 0f)
        assertEquals(1f, SaveMotion.destinationOpacity(1f), 0f)
    }

    @Test fun flightInterpolatesInnerAndOuterGeometry() {
        val a = PhotoEndpoint.fit(Rect(28f,94f,392f,369f),.6f,24f)
        val b = PhotoEndpoint.fit(Rect(48f,218f,318f,546f),.6f,22f).copy(bottom=0f)
        assertEquals(a,a.toward(b,SaveMotion.position(0f)))
        assertEquals(b,a.toward(b,SaveMotion.position(1f)))
        for (i in 0..320) {
            val at = i/320f
            val pose = a.toward(b,SaveMotion.position(at))
            assertEquals(.6f,pose.image.width/pose.image.height,.0001f)
            assertTrue(pose.bottom <= pose.top)
            assertTrue(SaveMotion.opacity(at) in 0f..1f)
        }
    }
}
