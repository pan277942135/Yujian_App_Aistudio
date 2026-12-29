package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class FlowR2VisualFrameTest {
    @Test fun onlyIntersectingRunsWaitAndClearanceIsContinuous() {
        val left = Rect(43f, 925f, 186f, 982f)
        val unit = Rect(289f, 945f, 320f, 984f)
        val right = Rect(375f, 925f, 490f, 982f)
        val ink = Rect(72f, 866f, 220f, 936f)
        fun alpha(box: Rect, glyph: Rect) = FlowR2VisualClearance.opacity(box, glyph, 1.75f)
        assertEquals(0f, alpha(left, ink))
        assertEquals(1f, alpha(unit, ink))
        assertEquals(1f, alpha(right, ink))
        assertEquals(0f, alpha(unit, ink.translate(130f, 30f)))
        assertTrue(alpha(left, ink.translate(0f, -17f)) in .01f.. .99f)
        assertEquals(1f, alpha(left, Rect.Zero))
    }

    @Test fun inheritedTrackClearsFieldsAtAllSizesWithoutShiftingEndpoint() {
        for ((w,h,d) in listOf(Triple(720f,1600f,1.75f), Triple(1179f,2616f,3f), Triple(320f,552f,1f))) {
            val screen = Rect(0f,0f,w,h)
            val slot = Rect(24*d,h*.47f,w-114*d,h*.47f+48*d)
            val text = Rect(slot.left,slot.bottom+12*d,w/2,slot.bottom+38*d)
            var blocked = false
            for (t in 0..520) {
                val track = FishScanHandoffTrack.toTrackMs(t.toFloat())
                val moving = FlowR2VisualClearance.envelope(track,screen,slot)
                val a = FlowR2VisualClearance.opacity(text,moving,d)
                if (moving.overlaps(text)) {
                    assertEquals(0f,a)
                    if (track > 224f) blocked = true
                }
                if (t >= 465) assertEquals(1f,a)
            }
            assertTrue(blocked)
        }
    }

    @Test fun samePhotoDifferentVersionAndFontOverflow() {
        val rect = Rect(0f,0f,320f,540f)
        val frame = FlowR2VisualFrame("a", 3, 4, Rect.Zero, 90f, rect, 1f, true)
        val fields = ResultFields("", false, photoIdentity = "a", photoVersion = 3)
        assertTrue(frame.matches(fields, 1f))
        assertFalse(frame.matches(fields.copy(photoVersion = 4), 1f))
        assertFalse(frame.matches(fields.copy(photoIdentity = "b"), 1f))
        assertFalse(frame.matches(fields, 2f))
        for (width in listOf(64f,120f,225f)) {
            assertTrue(FlowR2VisualClearance.fit(100f,width) * width <= 98.01f)
        }
    }

    @Test fun projectionUsesTheActualBitmapPaddingAndBaseline() {
        val src = Rect(0f,0f,300f,120f)
        val dest = Rect(60f,425f,210f,485f)
        val visual = FlowR2VisualFrame("a",1,2,src,0f,Rect(0f,0f,411f,912f),1f,true)
        val projected = requireNotNull(visual.project(src,Rect(8f,4f,294f,112f),108f,dest))
        assertEquals(Rect(64f,427f,207f,481f),projected.ink)
        assertEquals(479f,projected.baseline)
        assertEquals(visual.epoch,projected.epoch)
        assertNull(visual.project(src,Rect.Zero,0f,dest))
        assertNull(visual.project(src,src,Float.NaN,dest))
    }
}
