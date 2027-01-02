package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.ui.recognition.v3.savePressScale
import org.junit.Assert.*
import org.junit.Test

class LandingFeedbackTest {
    private fun close(a:Float,b:Float) = assertEquals(a,b,.0001f)
    @Test fun homeFieldCoversEveryGapWithoutChangingTheOriginalAspect() {
        val box=Rect(13f,42f,406f,42f+852f*HOME_PHOTO_EDGE)
        for (aspect in listOf(.25f,.75f,1f,1.6f,3f)) {
            val b=fieldBounds(box,aspect)
            close(aspect,b.width/b.height)
            close(box.center.x,b.center.x)
            close(42f+426f,b.center.y)
            assertTrue(b.left<=box.left && b.top<=box.top && b.right>=box.right && b.bottom>=box.bottom)
        }
    }

    @Test fun singlePaintRequiresTheMatchingAppliedPlane() {
        val key=SaveDestinationKey("trip","guest","id","v1",true)
        val r=ArrivalReceipt(key)
        val photo=PhotoEndpoint.fit(Rect(0f,0f,393f,540f),1.6f,0f)
        val stamp=CardStamp(0,"393")
        assertFalse(r.receive(key,photo,true,stamp,true))
        assertTrue(r.receive(key,photo,true,stamp,false))
        assertFalse(r.ready(1f))
        assertTrue(r.receive(key,photo,true,stamp,true))
        assertTrue(r.ready(1f))
        assertTrue(r.receive(key,photo,true,CardStamp(1,"393"),false))
        assertFalse(r.ready(1f))
        assertFalse(r.receive(key,photo,true,stamp,true))
    }

    @Test fun pressAndLinearPhotoTravelUseIndependentClocks() {
        close(1f,savePressScale(0f))
        close(.96f,savePressScale(50f))
        close(1f,savePressScale(100f))
        close(1f,savePressScale(200f))
        close(0f,SaveMotion.position(0f))
        close(1f,SaveMotion.position(1f))
        close(1f,SaveMotion.opacity(0f))
        close(0f,SaveMotion.opacity(1f))
        val a=PhotoEndpoint.fit(Rect(20f,35f,384f,310f),2f,24f)
        val b=PhotoEndpoint.fit(Rect(5f,100f,359f,496f),2f,20f)
        for(ms in 0..320) {
            val p=ms/320f
            val f=SaveMotion.position(p)
            val pose=a.toward(b,f)
            close(2f,pose.image.width/pose.image.height)
            if(ms>0) assertTrue(f>=SaveMotion.position((ms-1)/320f))
        }
    }

    @Test fun lateOrWrongTargetNeverReceivesTheSavedEvent() {
        val k=SaveDestinationKey("trip","guest:G","36","version1",true,"attempt","client")
        for(wrong in listOf(k.copy(token="next"),k.copy(owner="auth:G"),k.copy(record="35"),
            k.copy(home=false),k.copy(version="version2"),k.copy(attempt="A"),k.copy(client="B"))) {
            assertFalse(k.accepts(wrong,true))
        }
        assertFalse(k.accepts(k,false))
        assertTrue(k.accepts(k,true))
        assertNotEquals(CardStamp(12,"360"),CardStamp(4,"360"))
        assertNotEquals(CardStamp(12,"360"),CardStamp(12,"412"))
    }

    @Test fun geometryCannotReplaceActualDrawAndSlotReuseInvalidatesTheEvent() {
        val k=SaveDestinationKey("flight","guest","id","v1",true)
        val r=ArrivalReceipt(k)
        val box=PhotoEndpoint.fit(Rect(0f,0f,300f,260f),1.3f,19f)
        val stamp=CardStamp(7,"a")
        assertTrue(r.receive(k,box,true,stamp,false))
        for(t in 0..1000 step 10) {
            assertFalse(r.receive(k.copy(version="v0"),box,true,stamp,true))
            assertFalse(r.receive(k,box,false,CardStamp(8,"a"),true))
            assertFalse(r.ready((t/320f).coerceAtMost(1f)))
        }
        assertTrue(r.receive(k,box,true,stamp,true))
        assertFalse(r.ready(.99f))
        assertTrue(r.ready(1f))
        assertFalse(r.receive(k,box,true,CardStamp(7,"b"),true))
        assertFalse(r.ready(1f))
    }

    @Test fun aFreshCenteredMeasurementRetiresTheOldSlotAndRequiresNewPaint() {
        val key = SaveDestinationKey("trip", "guest:1", "id", "v1", true)
        val receipt = ArrivalReceipt(key)
        val first = PhotoEndpoint.fit(Rect(0f, 0f, 300f, 260f), 1.3f, 19f)
        val shifted = PhotoEndpoint.fit(Rect(0f, 12f, 300f, 272f), 1.3f, 19f)
        val old = CardStamp(7, "a")
        val updated = CardStamp(7, "b")
        assertTrue(receipt.receive(key, first, true, old, false))
        assertTrue(receipt.receive(key, first, true, old, true))
        for (stale in listOf(key.copy(owner = "guest:2"), key.copy(owner = "user:1"),
            key.copy(token = "other"), key.copy(version = "v2"), key.copy(record = "another"))) {
            assertFalse(receipt.receive(stale, shifted, true, updated, false))
        }
        assertFalse(receipt.receive(key, shifted, false, updated, false))
        assertTrue(receipt.ready(1f))
        assertTrue(receipt.receive(key, shifted, true, updated, false))
        assertFalse(receipt.ready(1f))
        assertFalse(receipt.receive(key, first, true, old, true))
        assertFalse(receipt.ready(1f))
        assertTrue(receipt.receive(key, shifted, true, updated, true))
        assertTrue(receipt.ready(1f))
        assertFalse(receipt.receive(key, first, true, old, true))
        assertTrue(receipt.ready(1f))
    }

    @Test fun paintWithoutLayoutAndInvalidSlotDoNotAcquireGeometry() {
        val key = SaveDestinationKey("trip", "guest:1", "id", "v1", true)
        val receipt = ArrivalReceipt(key)
        val endpoint = PhotoEndpoint.fit(Rect(0f, 0f, 300f, 260f), 1.3f, 19f)
        val stamp = CardStamp(0, "a")
        assertFalse(receipt.receive(key, endpoint, true, stamp, true))
        assertFalse(receipt.receive(key, endpoint.copy(image = Rect(301f, 0f, 302f, 30f)), true, stamp, false))
        assertFalse(receipt.receive(key, endpoint.copy(box = Rect(0f, 0f, Float.NaN, 260f)), true, stamp, false))
        assertFalse(receipt.ready(1f))
    }

    @Test fun edgeHasOneRevolutionAndOneEnvelope() {
        for((d,alpha) in listOf(-1L to 0f,0L to 0f,70L to .5f,140L to 1f,320L to 1f,450L to .5f,
            580L to 0f,1200L to 0f)) close(alpha,ArrivalMotion.light(d))
        close(0f,ArrivalMotion.offset(0))
        close(-.5f,ArrivalMotion.offset(290))
        close(-1f,ArrivalMotion.offset(580))
    }

    @Test fun independentPulsesOnlyForConfirmedChanges() {
        for(s in 0..1) for(day in 0..1) {
            val pre=CatchStatistics(totalCatches=99,speciesCount=9,recordDays=9)
            val post=pre.copy(totalCatches=100,speciesCount=9+s,recordDays=9+day)
            val change=StatChange.verified(pre,post,true)!!
            for(i in 0..2) for(t in listOf(319L,339L,340L,440L,539L,540L,670L,855L,1040L)) {
                val d=t-320
                assertEquals(change.updated[i], change.value(i))
                val different=change.prior[i]!=change.updated[i]
                if (!different || d<=20 || d>=720) close(1f,change.scale(i,d))
                else if (d in 220..350) close(1.2f,change.scale(i,d))
                else if (d==120L || d==535L) close(1.1f,change.scale(i,d))
            }
        }
    }

    @Test fun firstRecordPendingSpeciesAndConcurrentTotals() {
        val start=CatchStatistics()
        val pending=CatchStatistics(totalCatches=1,recordDays=1)
        val change=StatChange.verified(start,pending,false)!!
        close(1f,change.scale(0,250))
        close(1.2f,change.scale(1,250))
        close(1.2f,change.scale(2,250))
        assertNull(StatChange.verified(start,pending.copy(speciesCount=1),false))
        assertNull(StatChange.verified(start,pending.copy(totalCatches=2),true))
        assertNull(StatChange.verified(null,pending,true))
        assertNull(StatChange.verified(pending,pending,true))
        assertNull(StatChange.verified(start,null,true))
    }
}
