package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.*
import org.junit.Test

class ResultImmersive04Test {
    private val box=FishBox(.15,.16,.68,.91)
    private val window=ImmersiveWindow.auto(1440,1920,box)
    private val owner=ScanOwner("session","attempt","image","a".repeat(64),4)

    @Test fun previewFollowsProtectedSurfaceBeforeFullSheetArrives() {
        val heights=(0..393 step 16).map { surface04(window,it.toDouble()) }
        assertTrue(heights.max()-heights.min()>1.0)
        for (top in heights) {
            val opacities=(-60..30).map { previewDepth04(top,top+it) }
            assertEquals(0.0,opacities.first(),0.0)
            assertEquals(1.0,opacities.last(),0.0)
            assertTrue(opacities.zipWithNext().all { (a,b) -> b>=a && b-a<.03 })
        }
    }

    @Test fun onlyMatchingUprightRoiIsAcceptedAfterRotation() {
        val scope=Rect(0f,0f,720f,1600f)
        val cut=Rect(220f,300f,930f,1730f)
        val spec=RealmSpec(owner,"b".repeat(64),"water",1,"c".repeat(64),720f,1600f,
            scope,Rect(0f,0f,720f,960f),1440,1920,cut,scope,scope.center,1)
        for (orientation in listOf(1,2,6,8)) {
            val plan=window.project(PhotoDisplayRequest("image",4,1440,1920,orientation,
                PhotoDisplayStage.RESULT_A,720f,1600f))
            val b=requireNotNull(resultMaskRect(plan,owner,spec))
            assertEquals(220f/1440,plan.sourceFraction(b.topLeft).x,.0001f)
            assertEquals(1730f/1920,plan.sourceFraction(b.bottomRight).y,.0001f)
            assertNull(resultMaskRect(plan,owner.copy(attempt="stale"),spec))
            assertNull(resultMaskRect(plan,owner.copy(session="stale"),spec))
            assertNull(resultMaskRect(plan.copy(photoVersion=3),owner,spec))
            assertNull(resultMaskRect(plan,owner,null))
        }
    }

    @Test fun fallbackLeavesWaterBetweenSubjectsAndSoftCorners() {
        val a=FishBox(10.0,401.0,127.0,482.0)
        val b=FishBox(251.0,421.0,388.0,485.0)
        assertTrue(softGuard04(50.0,445.0,a)>.8)
        assertTrue(softGuard04(a.left,a.top,a)<.2)
        assertEquals(0.0,maxOf(softGuard04(191.0,450.0,a),softGuard04(191.0,450.0,b)),.001)
        assertEquals(0.0,smooth04(-1.0),0.0)
        assertEquals(1.0,smooth04(2.0),0.0)
    }

    @Test fun crestIsContinuousOnLongAndSquareImages() {
        for ((w,h) in listOf(1300 to 48,240 to 2600,941 to 1672,600 to 600)) {
            val view=ImmersiveWindow.auto(w,h,null)
            val points=(0..393).map { surface04(view,it.toDouble()) }
            assertTrue(points.first()>points.last())
            assertTrue(points.zipWithNext().all { kotlin.math.abs(it.second-it.first)<2 })
        }
    }

    @Test fun footerNeverOverlapsTheMeasuredForm() {
        assertEquals(239,buttonY04(176,61,336,1f))
        assertEquals(215,buttonY04(215,61,249,1f))
        assertEquals(188,buttonY04(180,61,249,1f))
    }
}
