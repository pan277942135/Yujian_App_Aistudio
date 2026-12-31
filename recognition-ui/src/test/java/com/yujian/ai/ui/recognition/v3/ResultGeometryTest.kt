package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class ResultGeometryTest {
    @Test fun raisedMetricsKeepTheHeadingAndReserveFeedbackOnce() {
        val before = ResultGeometry.metricBottom(1160, false, 42)
        val after = ResultGeometry.metricBottom(1202, true, 42)
        assertEquals(before, after)
        val lift = ResultGeometry.lift(1018, after, 1131, 140, 14)
        assertEquals(85, lift)
        assertEquals(-lift, ResultGeometry.headingOffset(lift, 812, 140))
        assertEquals(-12, ResultGeometry.headingOffset(lift, 152, 140))
        assertEquals(0, ResultGeometry.headingOffset(0, 812, 140))
    }

    @Test fun keyboardOverlapAccountsForResizeAndNeverAccumulatesAcrossMetrics() {
        val anchor = 37
        for (current in listOf(900, 740, 560)) {
            val visible = current - ResultGeometry.overlap(900, current, 340)
            assertEquals(560, visible)
            val dy = ResultGeometry.lift(565 - anchor, 637 - anchor, visible, 24, 8)
            assertEquals(48, dy)
            // Both focus requests start from the same unshifted row.
            assertEquals(dy, ResultGeometry.lift(565 - anchor, 637 - anchor, visible, 24, 8))
        }
        val frames = (340 downTo 0).map { keyboard ->
            anchor + ResultGeometry.lift(710 - anchor, 814 - anchor,
                900 - ResultGeometry.overlap(900, 900, keyboard), 24, 8)
        }
        assertTrue(frames.zipWithNext().all { (a,b) -> a - b in 0..1 })
        assertEquals(anchor, frames.last())
        assertEquals(0, ResultGeometry.lift(25, 220, 140, 24, 8))
    }

    @Test fun shortScreenKeepsLastLineAboveKeyboardInsideTheEditor() {
        val available = 360 - ResultGeometry.overlap(360, 360, 182)
        val internal = ResultGeometry.noteViewport(available, 24, 8, 12)
        assertEquals(114, internal)
        assertEquals(available, 24 + 8 + 12 + internal + 12 + 8)
        assertEquals(1, ResultGeometry.noteViewport(48, 24, 8, 12))
    }

    @Test fun stableAddressReservationKeepsButtonsAndLeavesShortScreensScrollable() {
        val full = "测试区示例湖东岸水生植物观景台第二段外侧示例钓位"
        assertEquals("待补充", ResultGeometry.placeLabel(""))
        assertEquals("测试湖", ResultGeometry.placeLabel("测试湖"))
        assertEquals(full.removePrefix("测试区"), ResultGeometry.placeLabel(full))
        val form = 410 + 2 * 20 + 24
        assertEquals(426f, ResultGeometry.heroLimit(900f, form, 176f, false), 0f)
        assertEquals(176f, ResultGeometry.heroLimit(440f, form, 176f, false), 0f)
        assertEquals(ResultGeometry.heroLimit(900f, 380, 176f, true),
            ResultGeometry.heroLimit(900f, form, 176f, true), 0f)
    }

    @Test fun paddedBitmapAndMovingInkMeetAtTheSameEndpoint() {
        val slot = Rect(24f, 400f, 156f, 466f)
        val ink = ResultInkGeometry(244, 142, Rect(11f, 22f, 211f, 122f), 108f)
        val target = ink.destination(slot)
        val start = Offset(200f, 820f)
        val aspect = 244f / 142
        val frame = FlowR2VisualFrame("photo", 2L, 3L, Rect.Zero, 0f, Rect(0f,0f,400f,900f), 1f, true)
        for (ms in listOf(465f, 519f, 520f)) {
            val destination = inkDestination(1f, aspect, start, target.center, target.width, ms)
            val projected = frame.project(Rect(0f,0f,244f,142f), ink.strokes, ink.baseline, destination)!!
            assertEquals(132f, projected.ink.width, .001f)
            assertEquals(slot.top, projected.ink.top, .001f)
            assertEquals(slot.left, projected.ink.left, .001f)
            assertEquals(400 + 86 * .66f, projected.baseline, .001f)
        }
        val wide = ResultInkGeometry(900, 100, Rect(8f, 8f, 892f, 92f), 82f)
        assertTrue(wide.destination(slot).height < slot.height)
        val row = Rect(24f,480f,376f,552f)
        assertEquals(0f, FlowR2VisualClearance.opacity(row, Rect(31f,470f,120f,510f), 1f), 0f)
        assertEquals(1f, FlowR2VisualClearance.opacity(row, slot, 1f), 0f)
    }

    @Test fun headerAvoidanceOnlyMovesFullyRetainedTrustedResultSubject() {
        val request = PhotoDisplayRequest("p", 7, 400, 1000, stage = PhotoDisplayStage.RESULT_A,
            availableWidthPx = 400f, maxAvailableHeightPx = 300f,
            protectedSubject = ProtectedSubjectGeometry(Rect(.2f,.42f,.8f,.58f), ProtectedEnvelopeSource.REAL_MASK))
        val original = PhotoDisplayPlanner.solve(request)
        val adjusted = PhotoDisplayPlanner.solve(request.copy(resultHeaderPx = 100f))
        assertTrue(adjusted.sourceCropRect.top < original.sourceCropRect.top)
        assertEquals(original.subjectRetention, adjusted.subjectRetention, .001f)
        assertEquals("p", adjusted.photoIdentity)
        assertEquals(7L, adjusted.photoVersion)
        assertEquals(original.sourceCropRect, PhotoDisplayPlanner.solve(
            request.copy(stage = PhotoDisplayStage.DETAIL_A, resultHeaderPx = 100f)).sourceCropRect)
        assertEquals(350f, PhotoDisplayPlanner.solve(request.copy(resultHeaderPx = 120f,
            protectedSubject = ProtectedSubjectGeometry())).sourceCropRect.top, .001f)
    }
}
