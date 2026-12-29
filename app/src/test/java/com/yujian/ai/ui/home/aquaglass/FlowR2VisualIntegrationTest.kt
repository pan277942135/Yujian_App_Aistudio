package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.yujian.ai.ui.p1.*
import com.yujian.ai.ui.recorddetail.FlowR2VisualAnchor
import com.yujian.ai.ui.recognition.v3.HeroEdgeBlendBand
import org.junit.Assert.*
import org.junit.Test

class FlowR2VisualIntegrationTest {
    @Test fun measuredWidthsRatherThanClampedFitSelectLayout() {
        assertEquals(.85f, AquaGlassTextFit.solveFit(100f) { 200f * it }, .001f)
        assertTrue(AquaGlassTextFit.needsStack(100f, 98f, 42f))
        assertTrue(AquaGlassTextFit.needsStack(100f, 42f, 98f))
        assertFalse(AquaGlassTextFit.needsStack(100f, 97f, 97f))
        assertFalse(AquaGlassTextFit.needsStack(100f, 145f, null))
        assertFalse(AquaGlassTextFit.needsStack(100f, null, 145f))
        assertFalse(AquaGlassTextFit.needsStack(100f, null, null))
    }

    @Test fun compactHomeRetainsFrozenPageAndFooterProportions() {
        for ((width,height) in listOf(844f to 1864f, 393f to 872f, 411.43f to 914.29f, 320f to 710f)) {
            val layout = solveAquaGlassLayout(width,height,24f,20f).homeComposition(1f)
            val card = layout.heroHeightDp - layout.heroWidthDp * 18f / 278f
            val footer = homePanelHeight(card,layout.heroWidthDp / 620f,22f,null,false)
            assertEquals(.76f,layout.heroWidthDp / width,.01f)
            assertEquals(.47f,card / height,.01f)
            assertEquals(.15f,footer / card,.01f)
        }
    }

    @Test fun flightUsesPageMatteEvenWhenProtectionIsLate() {
        val view = Size(694f,1536f)
        for (h in listOf(270f,650f,1120f)) {
            val r = Rect(0f,0f,694f,h)
            val start = SaveMotion.fadeStart(r,view,true,1f)
            assertEquals(start, SaveMotion.fadeStart(r,view,false,1f))
            assertEquals((h*.18f).coerceIn(68f,146f), h*(1f-start), .001f)
            val band = HeroEdgeBlendBand(start,1f,pageEdge=true)
            for ((p,a) in listOf(0f to 255, .21f to 237, .73f to 76, 1f to 0)) {
                assertEquals(a.toFloat(),255 * band.alphaAt(start+(1-start)*p), .001f)
            }
        }
    }

    @Test fun detailKeepsFirstAnchorAndFollowsImeBothWays() {
        val anchor = FlowR2VisualAnchor()
        anchor.capture(1,40)
        anchor.capture(0,112)
        assertNull(anchor.take(0))
        assertEquals(1 to 40, anchor.take(3))
        assertNull(anchor.take(3))
        anchor.capture(2,36)
        assertEquals(1 to 0,anchor.take(2))
        assertEquals(1f, FlowR2VisualAnchor.imeScale(0,450,0))
        assertEquals(.84f, FlowR2VisualAnchor.imeScale(225,450,0), .001f)
        assertEquals(.84f, FlowR2VisualAnchor.imeScale(225,0,450), .001f)
        assertEquals(.68f, FlowR2VisualAnchor.imeScale(450,0,450), .001f)
    }

    @Test fun verifiedLegalAndBothServicesAreNecessary() {
        for (r in FlowR2VisualState.entries) for (s in FlowR2VisualState.entries) {
            val services = FlowR2VisualServices(FlowR2VisualService(r,true),FlowR2VisualService(s,true))
            assertFalse(services.registerAndSync(false))
            assertEquals(r == FlowR2VisualState.VERIFIED && s == r, services.registerAndSync(true))
            assertFalse(services.copy(sync = FlowR2VisualService(s,false)).registerAndSync(true))
        }
    }

    @Test fun unconfirmedIsNotProofOfLocalOnly() {
        val summary = CatchSyncSummary(CatchSyncStatus.PARTIAL_RETRY,pendingCount=3)
        val service = FlowR2VisualServices(sync=FlowR2VisualService(FlowR2VisualState.PARTIAL,true),
            checkSync={})
        assertEquals("暂时查不到同步结果" to "重新检查", service.syncCopy(summary))
        assertEquals("重新检查",service.copy(confirmedLocalOnly=1).syncCopy(summary).second)
        assertEquals("重试同步",service.copy(confirmedLocalOnly=3).syncCopy(summary).second)
        assertNull(FlowR2VisualServices().syncCopy(summary).second)
    }

    @Test fun uncertainNeverOffersAnotherUpload() {
        val both = ProfileSaveOutcome(nicknameAttempted=true,avatarAttempted=true)
        assertEquals("修改还没保存" to "重试保存",both.visualCopy())
        assertEquals("昵称已保存，头像上传失败" to "重试上传头像",both.copy(nicknameSaved=true).visualCopy())
        assertEquals("头像已保存，昵称修改失败" to "重试保存昵称",both.copy(avatarSaved=true).visualCopy())
        assertEquals("重新检查",both.copy(uncertain=true,nicknameSaved=true).visualCopy().second)
        assertNull(both.copy(authExpired=true,uncertain=true).visualCopy().second)
        assertNull(both.copy(nicknameSaved=true,avatarSaved=true).visualCopy().second)
    }
}
