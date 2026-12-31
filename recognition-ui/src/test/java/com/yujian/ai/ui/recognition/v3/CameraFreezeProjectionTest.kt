package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraFreezeProjectionTest {
    private val owner = ScanOwner("session","attempt","image","sha",1)
    private val probes = listOf(
        Offset.Zero, Offset(1f,0f), Offset(1f,1f), Offset(0f,1f),
        Offset(.2f,.6f), Offset(.5f,.5f), Offset(.87f,.19f),
    )

    private fun assertLocked(preview: Rect, upright: ScanProjection) {
        for (uv in probes) {
            val frozen = preview.topLeft + Offset(uv.x*preview.width, uv.y*preview.height)
            assertTrue("drift at $uv", (frozen-upright.map(uv)).getDistance() <= 1f)
        }
    }

    @Test fun shutterUsesProtectedFrameBeforeExifSixJpegArrives() {
        // R1 back camera. CameraX mapped the entire upright JPEG to a 720 x 1232 PreviewView.
        val base = ScanViewport(720f,1600f,safeTop=42f)
        val view = base.copy(promptHalfHeight=base.promptY-1224.3f)
        val upright = ScanProjection.flow(owner,view,748,1280)
        assertTrue((upright.photo.topLeft - Offset.Zero).getDistance() > 44f)
        assertLocked(pendingPhotoPlane(view,720,1232).photo,upright)
    }

    @Test fun reprojectOnceForNewWindowWithInsetsAndAlreadyOrientedPreview() {
        for (view in listOf(ScanViewport(1440f,900f,safeLeft=89f,safeRight=47f),
            ScanViewport(480f,960f,safeTop=53f,safeRight=18f))) {
            for ((w,h) in listOf(420 to 640,640 to 420,420 to 420)) {
                val frozen = pendingPhotoPlane(view,w,h)
                val upright = ScanProjection.flow(owner,view,w*3,h*3)
                assertLocked(frozen.photo,upright)
                assertTrue(frozen.clipRadius==upright.radius)
                assertTrue(upright.shrink(0f).retains(Rect(0f,0f,1f,1f)))
            }
        }
    }
}
