package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.recognition.reveal.PhotoRevealReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import org.junit.Assert.*
import org.junit.Test

class R27CodeReviewTest {
    @Test fun compareMaskSupportBeforeVetoingAnotherDetection() {
        val selected=FishDetection(.9f,NormalizedFishBox(.1f,.1f,.65f,.85f))
        val mask=ByteArray(10000) { if (it%100 in 20..54 && it/100 in 30..65) -1 else 0 }
        fun blocked(other:NormalizedFishBox)=NaturalCapture.ownership(selected,
            listOf(selected,FishDetection(.7f,other)),mask,100,100).blocked
        assertFalse(blocked(selected.box))
        assertFalse(blocked(selected.box.copy(x1=.12f,x2=.64f)))
        assertFalse(blocked(NormalizedFishBox(.57f,.25f,.85f,.65f)))
        assertTrue(blocked(NormalizedFishBox(.49f,.25f,.85f,.65f)))
        mask[3011]=-1
        assertTrue(blocked(selected.box.copy(x1=.12f)))
        assertTrue(NaturalCapture.ownership(selected,listOf(selected),mask,99,100).blocked)
        mask.fill(0)
        assertTrue(blocked(selected.box))
    }

    @Test fun unsafeAmplitudeIsReducedWithoutRewindingTheCruise() {
        val state=PoseRecovery()
        fun pose(x:Float)=Swim.Frame(Offset(x,130f),.9f,0f,4f,1f)
        val axis=Offset(1f,0f)
        val before=pose(150f)
        val reduced=requireNotNull(state.choose(4800f,1000,pose(152f),before,axis) { it.wave<=2f })
        assertEquals(152f,reduced.center.x,0f)
        assertEquals(2f,reduced.wave,0f)
        assertEquals("ATTENUATED",state.mode)
        assertSame(reduced,state.choose(4816f,1016,pose(153f),reduced,axis) { it===reduced })
        assertEquals("REUSE",state.mode)
        val next=requireNotNull(state.choose(4832f,1032,pose(154f),reduced,axis) { true })
        assertEquals(154f,next.center.x,0f)
        assertFalse(state.static)
        for (dt in 0..120 step 10) {
            assertSame(next,state.choose(4850f+dt,1050L+dt,pose(155f),next,axis) { it===next })
        }
        assertTrue(state.static)
        val held=requireNotNull(state.choose(5010f,1210,pose(165f),next,axis) { true })
        assertTrue(state.inPlace)
        assertEquals(next.center,held.center)
        assertEquals(next.angle,held.angle,0f)
        assertNotEquals(next.phase,held.phase)
        assertTrue(held.wave>0f)
        assertEquals(120f,state.longestHold,0f)
    }

    @Test fun resizingDuringFlightKeepsOriginAndUsesMeasuredShutter() {
        val flight=FlowR2MainFlight()
        val ray=FlowR2MainFlight.Beam(Offset(150f,200f),Offset(350f,820f),80f)
        assertSame(ray,flight.sample(3448f,700f,1000f) { ray })
        val goal=Offset(700f,501f)
        val reprojected=requireNotNull(flight.sample(3640f,1400f,600f,goal) { error("second launch") })
        assertEquals(300f,reprojected.origin.x,.001f)
        assertEquals(120f,reprojected.origin.y,.001f)
        assertEquals(goal,reprojected.goal)
        assertEquals(160f,reprojected.bend,.001f)
        assertEquals(1,flight.launches)
    }

    @Test fun photoReceiptRequiresActualBusinessOwnerAndRecognizedTerminal() {
        val receipt=PhotoRevealReceipt(RecognitionRevealKey("s","a"),"i","c".repeat(64),1L,
            "key","鱼名","MASK_UNTRUSTED",10,27,49,42)
        assertTrue(receipt.valid())
        assertFalse(receipt.copy(key=RecognitionRevealKey("","a")).valid())
        assertFalse(receipt.copy(key=RecognitionRevealKey("s","")).valid())
        assertFalse(receipt.copy(terminal="MASK_ASSET_FAILURE").valid())
        assertFalse(receipt.copy(terminal="RESOURCE_MEMORY").valid())
        assertFalse(receipt.copy(finalDraw=22).valid())
    }

    @Test fun sameDenominatorAtBothBounds() {
        assertTrue(BodyRepair.displayBudget(800,200,120,false))
        assertFalse(BodyRepair.displayBudget(799,201,120,false))
        assertFalse(BodyRepair.displayBudget(800,200,121,false))
        assertTrue(BodyRepair.displayBudget(750,250,150,true))
        assertFalse(BodyRepair.displayBudget(749,251,150,true))
        assertFalse(BodyRepair.displayBudget(750,250,151,true))
    }
}
