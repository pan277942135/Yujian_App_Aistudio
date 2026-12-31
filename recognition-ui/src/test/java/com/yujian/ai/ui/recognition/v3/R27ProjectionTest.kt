package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class R27ProjectionTest {
    private val key=ScanOwner("session","attempt","photo","digest",7)
    private val view=ScanViewport(720f,1600f,safeTop=36f,safeLeft=7f,safeRight=13f)

    @Test fun previewAndFullDecodeUseTheSameCappedRectangle() {
        for ((w,h) in listOf(1152 to 1536,1536 to 1152,300 to 300,3000 to 120,60 to 1800)) {
            val preview=ScanProjection.flow(key.copy(attempt=""),view,w/2,h/2)
            val full=ScanProjection.bind(key,w,h,preview.plane)
            assertEquals(ScanProjection.flow(key,view,w,h).plane,full.plane)
            val area=view.protection
            val cap = if (w==h) .90f else if (w<h) .89f else .92f
            assertEquals(minOf(cap*area.width/w,(area.height-.08f*minOf(area.width,area.height))/h),
                full.sourceToWindow.scale,.0001f)
            assertEquals(preview.plane,full.plane)
            assertEquals(full.radius,full.plane.clipRadius,0f)
            assertEquals(full.photo,full.plane.outer)
            assertTrue(full.radius>0f)
            for (uv in listOf(Offset.Zero,Offset(1f,0f),Offset(0f,1f),Offset(1f,1f),Offset(.23f,.41f))) {
                val screen=full.map(uv)
                assertTrue(screen.x in (area.left-.001f)..(area.right+.001f))
                assertTrue(screen.y in (area.top-.001f)..(area.bottom+.001f))
                assertTrue((full.windowToSource.map(screen)-Offset(w*uv.x,h*uv.y)).getDistance()<.01f)
                assertEquals(1f,full.opacity(screen.y),.001f)
            }
        }
    }

    @Test fun actualExposureIsSeparateFromTheGlowRadiusAndSubjectReceipt() {
        val full=Rect(0f,0f,1f,1f)
        val initial=ScanProjection.flow(key,view,1600,900)
        assertFalse(initial.retains(full))
        assertTrue(initial.shrink(0f).retains(full))
        assertFalse(initial.fillsWindow)
        assertFalse(initial.retains(Rect(-.01f,0f,1f,1f)))
        assertFalse(initial.retains(Rect.Zero))
        val expected=(initial.photo.width*initial.photo.height-(4f-Math.PI.toFloat())*initial.radius*initial.radius)/(view.protection.width*view.protection.height)
        assertEquals(expected,requireNotNull(initial.coverage),.0001f)
        assertEquals(0f,initial.sourceWindow.left,.001f)
        assertEquals(1600f,initial.sourceWindow.right,.001f)
        val resized=view.copy(safeTop=62f)
        val later=ScanProjection.flow(key,resized,1600,900)
        assertNotEquals(initial.plane,later.plane)
        assertFalse(later.retains(full))
        assertTrue(later.shrink(0f).retains(full))
        assertFalse(initial.accepts(key,resized))
    }

    @Test fun fillIsBasedOnFirstFrameProofOnly() {
        val base=ScanViewport(420f,935f)
        val vp=base.copy(promptHalfHeight=base.promptY-704f)
        val proof=ScanProtection(key,vp,Rect(.3f,.3f,.7f,.7f),0f)
        val initial=ScanProjection.flow(key,vp,696,928)
        assertEquals(373.8f,initial.photo.width,.001f)
        assertTrue(initial.radius>0f)
        assertEquals(0f,ScanProjection.flow(key,vp,420,704).radius,0f)
        assertEquals(initial.plane,ScanProjection.flow(key,vp,696,928,proof=proof).plane)
        assertTrue(ScanProjection.flow(key,vp,1080,1920,proof=proof).fillsWindow)
        for (bad in listOf(proof.copy(viewport=view),proof.copy(owner=key.copy(version=8)),
            proof.copy(owner=key.copy(attempt="stale")),proof.copy(union=Rect.Zero))) {
            assertEquals(initial.plane,ScanProjection.flow(key,vp,696,928,proof=bad).plane)
        }
    }
}
