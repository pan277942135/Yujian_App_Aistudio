package com.yujian.ai.ui.home

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.yujian.ai.ui.recognition.v3.OriginalPhotoViewerMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R24FineRippleTest {

    @Test
    fun captureLaunchesTwiceWithin540msAndSettlesToRefraction() {
        val early = R24FineRipple.sample(ms = 120f, sMs = -1f, kind = "capture")
        val earlyActive = early.rings.filter { it.active }
        assertEquals("Only first launch should be active at 120ms", 1, earlyActive.size)
        assertTrue(earlyActive[0].radius > 69f)

        val overlap = R24FineRipple.sample(ms = 300f, sMs = -1f, kind = "capture")
        val overlapActive = overlap.rings.filter { it.active }
        assertEquals("Both launches should be active at 300ms", 2, overlapActive.size)
        assertTrue(overlapActive[0].radius > overlapActive[1].radius)

        val settled = R24FineRipple.sample(ms = 540f, sMs = -1f, kind = "capture")
        assertTrue("Active launches must be finished by 540ms", settled.rings.none { it.active })
        assertTrue("Rest rings remain calm at 540ms", settled.rings.size >= 2)

        val waitRefraction = R24FineRipple.sample(ms = 1500f, sMs = -1f, kind = "capture")
        assertTrue("Wait refraction emits gentle non-active rings", waitRefraction.rings.none { it.active })
        assertTrue(waitRefraction.rings.size >= 3)
    }

    @Test
    fun revealHandoffAndIssueStatesMatchFrozenR24() {
        val issue = R24FineRipple.sample(ms = 200f, sMs = -1f, kind = "issue")
        assertTrue(issue.rings.isEmpty())

        val pastEnd = R24FineRipple.sample(ms = 200f, sMs = 3860f, kind = "capture")
        assertTrue(pastEnd.rings.isEmpty())

        val earlyReveal = R24FineRipple.sample(ms = 200f, sMs = 100f, kind = "capture")
        assertEquals(2, earlyReveal.rings.size)
        assertTrue(earlyReveal.rings.none { it.active })

        val lateReveal = R24FineRipple.sample(ms = 200f, sMs = 2400f, kind = "capture")
        assertEquals(1, lateReveal.rings.size)
    }

    @Test
    fun routeFadeAttenuatesBaseRingsWhileKeepingActiveCrestsBright() {
        val raw = R24FineRipple.sample(ms = 220f, sMs = -1f, kind = "capture")
        val atStart = R24FineRipple.withRouteFade(raw, 0f)
        assertTrue(atStart.rings.filter { !it.active }.all { it.light == 0f })
        assertTrue(atStart.rings.filter { it.active }.all { it.light > 0f })

        val atMid = R24FineRipple.withRouteFade(raw, 0.5f)
        assertEquals(raw.rings.size, atMid.rings.size)
        raw.rings.zip(atMid.rings).forEach { (r, m) ->
            assertEquals(r.light, m.light, 0.0001f)
        }
    }

    @Test
    fun originalPhotoViewerMathClampsScaleAndOffsetSafely() {
        assertEquals(1f, OriginalPhotoViewerMath.clampScale(0.2f), 0.0001f)
        assertEquals(4f, OriginalPhotoViewerMath.clampScale(9f), 0.0001f)
        assertEquals(1f, OriginalPhotoViewerMath.clampScale(Float.NaN), 0.0001f)

        val vp = IntSize(1000, 2000)
        assertEquals(Offset.Zero, OriginalPhotoViewerMath.clampOffset(Offset(500f, -500f), 1f, vp))
        val clamped = OriginalPhotoViewerMath.clampOffset(Offset(900f, -2000f), 2f, vp)
        assertEquals(500f, clamped.x, 0.0001f)
        assertEquals(-1000f, clamped.y, 0.0001f)

        assertEquals(2.2f, OriginalPhotoViewerMath.nextDoubleTapScale(1f), 0.0001f)
        assertEquals(1f, OriginalPhotoViewerMath.nextDoubleTapScale(2.2f), 0.0001f)
    }
}
