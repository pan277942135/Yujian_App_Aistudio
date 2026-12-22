package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class ScanProjectionTest {
    @Test fun measuredProjectionHasRoomForOneBounce() {
        fun check(box: Rect, pivot: Offset, expected: Float) {
            val peak = R4WaveMath.safeBouncePeak(box,pivot,420f,935f,1f)
            assertEquals(expected,peak,.00002f)
            assertTrue(peak > 1f)
            assertTrue(pivot.x + (box.right-pivot.x)*peak <= 419.001f)
        }
        check(Rect(6.116f,341.533f,414.621f,486.047f),Offset(208.167f,401.616f),1.02121f)
        check(Rect(17.766f,335.217f,402.928f,471.473f),Offset(208.486f,391.867f),1.06f)
        check(Rect(60f,320f,360f,490f),Offset(210f,405f),1.06f)
        check(Rect(5f,320f,415f,490f),Offset(210f,405f),209f/205)
        assertEquals(1f,R4WaveMath.safeBouncePeak(Rect.Zero,Offset.Zero,420f,935f,1f),0f)
        assertEquals(1f,R4WaveMath.safeBouncePeak(Rect(1f,320f,415f,490f),Offset(210f,405f),420f,935f,1f),0f)
        val camera = ScanProjection.create(420f,935f,941f/1672,true)
        val album = ScanProjection.create(420f,935f,941f/1672,false)
        assertEquals(-14f,camera.photo.top,0f)
        assertEquals(396f,album.photo.width,0f)
        assertEquals(12f,album.photo.left,0f)
    }

    @Test fun maskMustBeBinaryNonRectangularAndMatchItsBounds() {
        val b = Rect(0f,0f,1f,1f)
        for (v in listOf(0,-1,0xff999999.toInt())) assertFalse(MaskGuard.accepts(IntArray(100){v},10,10,b))
        val shape = IntArray(100){if (it%10 == 5 || it/10 == 5) -1 else 0}
        assertTrue(MaskGuard.accepts(shape,10,10,b))
        assertFalse(MaskGuard.accepts(shape,10,10,Rect.Zero))
        assertFalse(MaskGuard.accepts(shape,9,10,b))
    }

    @Test fun aFinTouchingTheEdgeIsNotAFlatTruncation() {
        val box = Rect(0f,0f,1f,1f)
        for ((start,step) in listOf(0 to 1, 0 to 20, 380 to 1, 19 to 20)) {
            val pixels = IntArray(400)
            pixels[start + 10*step] = -1
            assertFalse(MaskGuard.cutAcrossEdge(pixels,20,20,box))
            for (i in 5..12) pixels[start + i*step] = -1
            assertTrue(MaskGuard.cutAcrossEdge(pixels,20,20,box))
        }
    }

    @Test fun allTiersAndHandoffSamples() {
        assertEquals(listOf(14,26,34,0), FishScanCelebrationTier.entries.map { it.pieceCount })
        with(FishScanHandoffTrack) {
            val t = toTrackMs(440f)
            assertEquals(.880f,ease(metrics,t),.002f)
            assertEquals(.604f,ease(note,t),.002f)
            assertEquals(.221f,ease(buttons,t),.002f)
            val pose = inkPose(toTrackMs(260f),210f,816.1f,90f,404f,112f/249)
            assertEquals(138.53f,pose.centerX,.02f)
            assertEquals(570.64f,pose.centerY,.02f)
            assertEquals(155.06f,pose.scale*249,.02f)
        }
    }
}
