package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class CaptureLight03Test {
    private val owner=ScanOwner("test","attempt","image","identity",1)

    @Test fun exposureSurvivesRebindAndRecreation() {
        var draws=0
        val sequence=intArrayOf(0,0,2,1)
        val tokens=mutableSetOf<Long>()
        val keys=List(4) {
            val display=CaptureBackdrop(WaterLight.entries[sequence[draws++]])
            assertTrue(tokens.add(display.token))
            val first=display.resolve { it }
            repeat(8) {
                assertEquals(first,display.resolve { it })
                val restored=CaptureBackdrop.restore(display.save())
                assertEquals(first,restored.resolve { it })
                assertEquals(display.token,restored.token)
            }
            first
        }
        assertEquals(4,draws)
        assertEquals(listOf(WaterLight.A,WaterLight.A,WaterLight.C,WaterLight.B),keys)
    }

    @Test fun corruptionBeforeAndAfterFirstDraw() {
        val display=CaptureBackdrop(WaterLight.C)
        assertEquals(WaterLight.A,display.resolve { it.takeUnless { it==WaterLight.C } })
        assertNull(display.resolve { it.takeUnless { it==WaterLight.A } })
        assertEquals(WaterLight.A,display.effective)
        val bad=CaptureBackdrop(WaterLight.B)
        assertNull(bad.resolve<String>{ null })
        assertNull(bad.resolve { it })
    }

    @Test fun fitsAndCornerProtection() {
        for(view in listOf(ScanViewport(694f,1536f),ScanViewport(720f,1280f),
            ScanViewport(720f,1600f,safeTop=42f,safeLeft=7f,safeRight=13f))) {
            for ((w,h) in listOf(696 to 928,928 to 696,1080 to 1080,240 to 320,1080 to 1920,
                1920 to 1080,3000 to 120,60 to 1800,1440 to 1920,941 to 1672,1 to 1)) {
                val stage=ScanProjection.flow(owner,view,w,h)
                val bind=ScanProjection.bind(owner,w,h,stage.plane)
                assertEquals(stage.plane,bind.plane)
                assertEquals(stage.photo,stage.plane.outer)
                assertEquals(stage.radius,stage.plane.clipRadius,0f)
                val reduced=stage.shrink(stage.safeRadius(0f,0f,1f,1f))
                assertEquals(0f,reduced.radius,0f)
                assertEquals(stage.sourceToWindow,reduced.sourceToWindow)
                assertEquals(stage.fit,reduced.fit)
                assertSame(reduced,reduced.shrink(stage.radius))
                assertTrue(reduced.retains(Rect(0f,0f,1f,1f)))
            }
        }
    }
}
