package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class DualFrameTest {
    private val owner = ScanOwner("s","a","i","digest",1)
    private fun viewport(w: Float,h: Float,x: Float=0f,y: Float=0f): ScanViewport {
        val base = ScanViewport(w+x,h+y+190f, safeTop=y,safeLeft=x)
        return base.copy(promptHalfHeight=base.promptY-y-h)
    }

    @Test fun ordinaryPortraitLeavesTwoVisibleMarginsAtT0() {
        val first = pendingPhotoPlane(viewport(420f,704f),696,928)
        assertEquals(373.8f, first.photo.width,.001f)
        assertEquals(23.1f,first.photo.left,.001f)
    }

    @Test fun frozenWindowsAndProtectedExposure() {
        fun check(id: String, w: Int, h: Int, x: Float, y: Float, width: Float, height: Float,
                  kind: String, mode: ScanMode, left: Float, top: Float, dw: Float, dh: Float) {
            val view = viewport(width,height,x,y)
            val all = Rect(0f,0f,1f,1f)
            val safe = Rect(.25f,.25f,.75f,.75f)
            val proof = ScanProtection(owner,view,if (kind=="edges") all else safe,0f)
            val candidate = when (kind) {
                "none","late" -> null
                "stale" -> proof.copy(owner=owner.copy(attempt="previous"))
                else -> proof
            }
            val p = ScanProjection.flow(owner,view,w,h,proof=candidate)
            assertEquals(id,mode,p.fit?.mode)
            assertEquals(id,left,p.photo.left,.01f)
            assertEquals(id,top,p.photo.top,.01f)
            assertEquals(id,left+dw,p.photo.right,.01f)
            assertEquals(id,top+dh,p.photo.bottom,.01f)
            assertTrue(id,p.shrink(0f).retains(if (kind=="safe") safe else all))
            assertEquals(id,p.radius,p.plane.clipRadius,0f)
            if (mode == ScanMode.FRAME) {
                assertTrue(id,(p.radius > 0 || kind=="edges") && p.plane.outer.left > view.protection.left)
                assertTrue(id,p.plane.outer.right < view.protection.right)
                assertEquals(id,p.photo,p.plane.outer)
                assertEquals(id,p.radius==0f,p.retains(all))
            } else assertEquals(id,0f,p.radius,0f)
            for (u in listOf(0f,.5f,1f)) for (v in listOf(0f,.5f,1f)) {
                val uv = Offset(u,v)
                assertTrue(id,(p.windowToSource.map(p.map(uv))-Offset(u*w,v*h)).getDistance()<.01f)
            }
            if (kind=="late") assertEquals(p.plane,ScanProjection.bind(owner,w,h,p.plane).plane)
        }
        check("portrait",696,928,0f,0f,420f,704f,"none",ScanMode.FRAME,23.10000f,102.80000f,373.80000f,498.40000f)
        check("exif6_after_rotation",696,928,0f,0f,420f,704f,"none",ScanMode.FRAME,23.10000f,102.80000f,373.80000f,498.40000f)
        check("exif8_after_rotation",696,928,0f,0f,420f,704f,"none",ScanMode.FRAME,23.10000f,102.80000f,373.80000f,498.40000f)
        check("portrait_wide_screen",3000,4000,0f,100f,1280f,2100f,"none",ScanMode.FRAME,70.40000f,390.53333f,1139.20000f,1518.93333f)
        check("portrait_asymmetric",960,1280,31f,53f,414f,720f,"none",ScanMode.FRAME,53.77000f,167.36000f,368.46000f,491.28000f)
        check("square",803,803,0f,0f,420f,704f,"none",ScanMode.FRAME,21.00000f,163.00000f,378.00000f,378.00000f)
        check("landscape",1600,1200,0f,0f,420f,704f,"none",ScanMode.FRAME,16.80000f,207.10000f,386.40000f,289.80000f)
        check("wide",1920,1080,0f,0f,420f,704f,"none",ScanMode.FRAME,16.80000f,243.32500f,386.40000f,217.35000f)
        check("extreme_wide",6000,1000,0f,0f,420f,704f,"none",ScanMode.FRAME,16.80000f,319.80000f,386.40000f,64.40000f)
        check("extreme_tall",900,5400,0f,0f,420f,704f,"none",ScanMode.FRAME,154.13333f,16.80000f,111.73333f,670.40000f)
        check("short_display",3000,4000,89f,42f,1304f,620f,"none",ScanMode.FRAME,527.10000f,66.80000f,427.80000f,570.40000f)
        check("mid_portrait",900,1000,0f,0f,420f,704f,"none",ScanMode.FRAME,21.84000f,142.93333f,376.32000f,418.13333f)
        check("mid_landscape",1200,1000,0f,0f,420f,704f,"none",ScanMode.FRAME,18.48000f,192.40000f,383.04000f,319.20000f)
        check("exact",420,704,0f,0f,420f,704f,"none",ScanMode.FILL,0.00000f,0.00000f,420.00000f,704.00000f)
        check("exact_inset",840,1408,20f,42f,420f,704f,"none",ScanMode.FILL,20.00000f,42.00000f,420.00000f,704.00000f)
        check("too_small",210,352,0f,0f,420f,704f,"none",ScanMode.FRAME,23.10000f,38.72000f,373.80000f,626.56000f)
        check("near_unproved",1080,1920,0f,0f,420f,704f,"none",ScanMode.FRAME,23.10000f,19.73333f,373.80000f,664.53333f)
        check("near_safe",1080,1920,0f,0f,420f,704f,"safe",ScanMode.FILL,0.00000f,-21.33333f,420.00000f,746.66667f)
        check("near_edges",1080,1920,0f,0f,420f,704f,"edges",ScanMode.FRAME,23.10000f,19.73333f,373.80000f,664.53333f)
        check("stale",1080,1920,0f,0f,420f,704f,"stale",ScanMode.FRAME,23.10000f,19.73333f,373.80000f,664.53333f)
        check("late",1080,1920,0f,0f,420f,704f,"late",ScanMode.FRAME,23.10000f,19.73333f,373.80000f,664.53333f)
        check("portrait_proof",696,928,0f,0f,420f,704f,"safe",ScanMode.FRAME,23.10000f,102.80000f,373.80000f,498.40000f)
        check("compact_exact_portrait",900,1200,0f,0f,420f,560f,"safe",ScanMode.FRAME,23.10000f,30.80000f,373.80000f,498.40000f)
        check("q_below",554,1000,0f,0f,420f,700f,"safe",ScanMode.FRAME,25.40720f,16.80000f,369.18560f,666.40000f)
        check("q_equal",555,1000,0f,0f,420f,700f,"safe",ScanMode.FILL,0.00000f,-28.37838f,420.00000f,756.75676f)
        check("q_above",556,1000,0f,0f,420f,700f,"safe",ScanMode.FILL,0.00000f,-27.69784f,420.00000f,755.39568f)
        check("fractional_ok",840,1408,0f,0f,420f,704.25f,"none",ScanMode.FILL,0.00000f,0.12500f,420.00000f,704.00000f)
        check("fractional_misses_row",840,1408,0f,0.35f,420f,704.25f,"none",ScanMode.FRAME,23.10000f,39.19500f,373.80000f,626.56000f)
        check("short_by_row",840,1404,0f,0f,420f,704f,"none",ScanMode.FRAME,23.10000f,39.61000f,373.80000f,624.78000f)
        check("tall_by_row",840,1412,0f,0f,420f,704f,"none",ScanMode.FRAME,23.10000f,37.83000f,373.80000f,628.34000f)
        check("just_short",840,1407,0f,0f,420f,704f,"none",ScanMode.FILL,0.00000f,0.25000f,420.00000f,703.50000f)
        check("just_tall",840,1409,0f,0f,420f,704f,"none",ScanMode.FILL,0.14904f,0.00000f,419.70192f,704.00000f)

    }

    @Test fun rejectInvalidAndForeignCropProofs() {
        val view = viewport(420f,704f)
        val proof = ScanProtection(owner,view,Rect(.25f,.01f,.75f,.5f),0f)
        fun pick(p: ScanProtection) = ScanProjection.flow(owner,view,1080,1920,proof=p)
        assertTrue(pick(proof).fillsWindow)
        assertTrue(pick(proof).photo.top > -21f)
        for (other in listOf(proof.copy(owner=owner.copy(sha="old")),proof.copy(owner=owner.copy(session="old")),
            proof.copy(viewport=view.copy(safeTop=4f)),proof.copy(union=Rect.Zero),
            proof.copy(union=Rect(-.1f,0f,1f,1f)),proof.copy(union=Rect(0f,0f,1f,1f)))) {
            assertEquals(ScanMode.FRAME,pick(other).fit?.mode)
        }
        assertTrue(runCatching { pendingPhotoPlane(view,0,20) }.isFailure)
        assertTrue(runCatching { pendingPhotoPlane(view.copy(safeLeft=420f),600,800) }.isFailure)
        val fractional = ScanProjection.flow(owner,viewport(420f,704.25f),840,1408)
        assertEquals(ScanFit.PIXEL_EQUIVALENT,fractional.fit)
        assertFalse(fractional.fillsWindow)
        assertTrue(fractional.coverage!! < 1f)
    }
}
