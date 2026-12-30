package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class ImmersiveWindowTest {
    private val main = FishBox(.2,.4,.8,.6)
    private fun request(width: Float = 393f) = PhotoDisplayRequest(
        "photo",5,1600,900,stage = PhotoDisplayStage.RESULT_A,availableWidthPx = width,
        maxAvailableHeightPx = 356f)

    @Test fun replayPreservesBothMarginsAtAnotherWidth() {
        val a = ImmersiveWindow.auto(1600,900,main).project(request())
        assertEquals("L3",a.immersive?.level)
        assertEquals(-104.3333f,a.imageDrawRect.left,.001f)
        assertEquals(13.87855f,a.imageDrawRect.top,.001f)
        val b = PhotoDisplayPlanner.solveCanonical(request(786f),a.canonicalComposition())!!
        assertEquals(a.imageDrawRect.top*2,b.imageDrawRect.top,.001f)
        assertEquals(a.imageDrawRect.width*2,b.imageDrawRect.width,.001f)
        val p = Offset(.18f,.624f)
        assertTrue((b.sourceFraction(b.mapSourceNormToHero(p))-p).getDistance() < 1e-5)
    }

    @Test fun justBelowCoverageRetainsWholePhoto() {
        assertEquals("L3",ImmersiveWindow.auto(2256,900,main).level)
        assertEquals("L4",ImmersiveWindow.auto(2257,900,main).level)
        listOf(null,main.copy(left = Double.NaN),main.copy(right = .1),main.copy(bottom = 1.2)).forEach {
            val plan = ImmersiveWindow.auto(900,1600,it)
            assertEquals("L4",plan.level)
            assertEquals(FishBox(0.0,0.0,1.0,1.0),plan.crop)
        }
    }

    @Test fun separateProtectionDoesNotReplacePrimary() {
        val extra = FishBox(.01,.25,.18,.62)
        val window = ImmersiveWindow.auto(1000,900,main,extra)
        assertEquals(main,window.primary)
        assertEquals(1.0,window.keep!!,.0001)
        assertTrue(window.valid())
        assertTrue(window.protection.all { it.left >= 15.999 && it.right <= 377.001 })
        assertEquals(window,ImmersiveWindow.auto(1000,900,main,extra))
    }

    @Test fun rawMaskIsOrientedOnce() {
        val raw = Rect(.1f,.2f,.3f,.6f)
        val corners = listOf(.1 to .2,.7 to .2,.7 to .4,.1 to .4,.2 to .1,.4 to .1,.4 to .7,.2 to .7)
        corners.forEachIndexed { i, (x,y) ->
            val geometry = ProtectedSubjectGeometry(raw,ProtectedEnvelopeSource.REAL_MASK,boundsInRawExifSpace = true)
            val r = request().copy(exifOrientation = i+1,protectedSubject = geometry)
            val b = immersiveWindow(r).primary!!
            assertEquals(x,b.left,.0001)
            assertEquals(y,b.top,.0001)
            assertEquals(raw,immersiveWindow(r.copy(protectedSubject = geometry.copy(boundsInRawExifSpace = false))).primary!!.toRect())
        }
    }
}
