package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ui.recognition.reveal.PhotoRevealReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import org.junit.Assert.*
import org.junit.Test

class NaturalCaptureTest {
    @Test fun selectedFishIsNotRecounted() {
        for(c in listOf(.449f,.450f,.499f,.500f)) {
            val primary=FishDetection(c,NormalizedFishBox(.1f,.2f,.6f,.8f))
            val far=FishDetection(.86f,NormalizedFishBox(.7f,.2f,.8f,.8f))
            val mix=FishDetection(.62f,NormalizedFishBox(.35f,.2f,.8f,.8f))
            assertFalse(NaturalCapture.overlap(primary,listOf(primary,primary.copy(confidence=.8f),far)))
            assertTrue(NaturalCapture.overlap(primary,listOf(primary,mix)))
        }
    }
    @Test fun onlyOnTimeReceiptsAndRealMissingContours() {
        val limit=RecognitionAttemptDeadline(0)
        assertTrue(NaturalCapture.onTime(limit,59900))
        assertFalse(NaturalCapture.onTime(limit,60100))
        val valid=PhotoRevealReceipt(RecognitionRevealKey("s","a"),"i","3".repeat(64),4,"a","鳜鱼",
            "MASK_UNTRUSTED",23,77,88,80)
        assertTrue(valid.valid())
        assertFalse(valid.copy(name="").valid())
        assertFalse(valid.copy(photoSha="false").valid())
        assertFalse(valid.copy(inkDraw=100).valid())
        for(f in listOf("MODEL_LOAD_FAILED","STALE_ATTEMPT","MASK_ASSET_FAILURE","CANCELLED","MAGIC_TOUCH_TIMEOUT"))
            assertFalse(valid.copy(terminal=f).valid())
    }
    @Test fun naturalFramingSolvesTranslatedWindowAndRejectsFishLoss() {
        val view=ScanViewport(420f,935f)
        val initial=ScanProjection.flow(ScanOwner("s","a","i","sha",1),view,696,928)
        for(box in listOf(Rect(.01f,.12f,.54f,.87f), Rect(.42f,.2f,.99f,.8f),Rect(.03f,.1f,.97f,.9f))) {
            val a=NaturalFraming.select(initial,box)
            val inside=a.map(box)
            assertTrue(inside.left>=-.001f && inside.right<=420.001f)
            assertTrue(inside.top>=-.001f && inside.bottom<=view.protection.bottom+.001f)
            assertEquals(a.photo.width/696,a.photo.height/928,.0001f)
            assertEquals(box.width<.75f,a.radius==0f)
            assertTrue((a.windowToSource.map(inside.topLeft)-Offset(box.left*696,box.top*928)).getDistance()<.001f)
        }
        assertSame(initial,NaturalFraming.select(initial,Rect.Zero))
    }
    @Test fun noFlipWithoutOrientation() {
        val path=Swim.originalPose(Rect(120f,240f,470f,350f),694f,1230f,7280f,Offset(1f,0f),4f).first!!
        assertEquals("DRIFT",path.route)
        assertNull(Swim.originalPose(Rect(120f,240f,470f,350f),694f,1230f,7280f,Offset.Zero,4f).first)
    }
    @Test fun incompleteProjectionDoesNotShrinkTheBeamOrigin() {
        val p=FlowR2MainLight(floatArrayOf(0f,0f, .1f,.7f, .5f,.1f, 1f,1f),null,null)
        assertNull(p.center { if(it.x==1f) Offset.Unspecified else it })
        val start=p.resolve(5048f,5048f,420f,935f,null) { it*160f }
        assertEquals(Offset(80f,80f),start)
        assertEquals(start,p.resolve(5049f,5048f,420f,935f,null) { error("locked") })
        assertEquals(1,p.locks)
    }
    @Test fun displayBudgetDoesNotAddAllowances() {
        assertTrue(BodyRepair.displayBudget(800,200,120,false))
        assertFalse(BodyRepair.displayBudget(800,200,121,false))
        assertTrue(BodyRepair.displayBudget(750,250,150,true))
        assertFalse(BodyRepair.displayBudget(749,251,150,true))
        assertFalse(BodyRepair.displayBudget(750,250,151,true))
        assertFalse(BodyRepair.displayBudget(900,100,101,true))
    }
    @Test fun boundedLaunchAndNoLateAdoption() {
        val gate=FlowLaunch(1100L)
        assertEquals(1L,gate.remaining(31099L))
        assertEquals(0L,gate.remaining(31100L))
        for (at in listOf(1199,1200,1201,1601,3500,5000)) {
            val window=LayerWindow()
            var n=0
            assertTrue(window.stage(at*1000000L,true) { n++ })
            window.start(true)
            window.start(true)
            assertFalse(window.stage(at*1000000L,true) { n++ })
            assertEquals(1,n)
        }
        for(t in 1499L..1501L) assertEquals(maxOf(0L,1500L-t),NaturalCapture.transferRemaining(700L,700+t))
    }

    @Test fun loseBeforeDuringOrAfterLock() {
        for (loss in 5047..5049) for (tail in listOf(false,true)) {
            val tip=Offset(.9f,.4f).takeIf { tail }
            val light=FlowR2MainLight(floatArrayOf(.1f,.2f,.9f,.4f,.2f,.8f),tip,null)
            val flight=FlowR2MainFlight()
            for (s in listOf(5032,5047,5048,5049,5066)) {
                val p=light.resolve(s.toFloat(),5048f,420f,935f,tip?.takeIf { s<loss }?.times(100f)) { it*100f }
                val beam=flight.sample(s-1600f,420f,935f) { FlowR2MainFlight.Beam(p!!,Offset(210f,800f),6f) }
                assertNotNull(beam)
            }
            assertEquals(if (tail && loss>5048) LightSource.TAIL else LightSource.BBOX,light.source)
            val rotated=flight.sample(3500f,840f,935f) { error("relaunch") }
            assertEquals(light.lockedPoint()!!.x*2,rotated!!.origin.x,.001f)
            assertEquals(1,flight.launches)
            assertEquals(1,light.locks)
        }
    }
    @Test fun coverRequiresActualCoverageAndUncutSubject() {
        val owner=ScanOwner("s","a","i","sha",1)
        val frame=ScanViewport(420f,935f)
        val view=frame.copy(promptHalfHeight=frame.promptY-704f)
        fun check(w:Int,h:Int,left:Int,top:Int,right:Int,bottom:Int,cover:Boolean) {
            val initial=ScanProjection.flow(owner,view,w,h)
            val interest=Rect(left/w.toFloat(),top/h.toFloat(),right/w.toFloat(),bottom/h.toFloat())
            val shot=NaturalFraming.select(initial,interest)
            assertEquals("$w x $h at $left",cover,shot.radius==0f)
            if (cover) {
                val b=shot.map(interest)
                assertTrue(b.left>=-.001f && b.top>=-.001f && b.right<=420.001f && b.bottom<=704.001f)
                assertTrue(shot.photo.width>=419.999f && shot.photo.height>=703.999f)
            }
        }
        check(696,928,135,10,560,904,true)
        check(696,928,16,14,680,901,false)
        check(696,928,0,0,500,928,true)
        check(696,928,148,0,696,928,true)
        check(1080,1080,221,0,859,1080,true)
        check(1080,1080,11,316,1050,828,false)
        check(1800,600,40,60,1700,535,false)
        check(240,320,60,0,172,320,false)
        check(419,703,3,3,415,700,true)
        check(1080,1920,80,120,900,1840,true)
        check(1080,1920,80,1,900,1919,false)
    }
    @Test fun outgoingPhotoIsAlignedBeforeReplacementBecomesVisible() {
        val old=Rect(46f,233f,674f,933f)
        val target=Rect(-64f,-130f,784f,840f)
        assertEquals(old,NaturalFraming.returnBox(old,target,0f))
        val midway=NaturalFraming.returnBox(old,target,124f)
        assertTrue(midway.top in target.top..old.top && midway!=old && midway!=target)
        for (ms in 248..520) assertSame(target,NaturalFraming.returnBox(old,target,ms.toFloat()))
    }
}
