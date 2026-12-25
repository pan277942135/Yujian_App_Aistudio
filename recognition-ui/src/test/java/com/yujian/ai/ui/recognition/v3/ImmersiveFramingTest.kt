package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.realm.FishBodyIntegrityClassifier
import com.yujian.ai.ui.recognition.realm.FishBodyIntegrityStatus
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class ImmersiveFramingTest {
    private val key = ScanOwner("session","attempt","image","pixels",1)
    private val screen = ScanViewport(420f,935f)
    private fun close(a: Float,b: Float,epsilon: Float=.002f) = assertEquals(a,b,epsilon)

    @Test fun f01EveryEntryProtectsSixRatiosAndExtremeUprightSources() {
        val examples = listOf(
            floatArrayOf(9f,16f,16.5f,0f,387f,688f,688f),
            floatArrayOf(2f,3f,0f,29f,420f,630f,659f),
            floatArrayOf(3f,4f,0f,64f,420f,560f,640f),
            floatArrayOf(1f,1f,0f,134f,420f,420f,640f),
            floatArrayOf(4f,3f,0f,186.5f,420f,315f,640f),
            floatArrayOf(16f,9f,0f,225.875f,420f,236.25f,640f))
        for (entry in listOf("homeGallery","cameraGallery","capture","retry")) {
            val owner = key.copy(attempt=entry)
            for (row in examples) for (multiple in listOf(1,10000)) {
                val p = ScanProjection.create(owner,screen,row[0].toInt()*multiple,row[1].toInt()*multiple)
                close(row[2],p.photo.left)
                close(row[3],p.photo.top)
                close(row[4],p.photo.width)
                close(row[5],p.photo.height)
                close(row[6],p.fadeStart)
                close(724f,p.fadeEnd)
                close(row[0]/row[1],p.photo.width/p.photo.height)
                assertEquals(screen.shutter,p.viewport.shutter)
                assertTrue(p.photo.left >= screen.protection.left - .001f)
                assertTrue(p.photo.right <= screen.protection.right + .001f)
                assertTrue(p.photo.top >= screen.protection.top - .001f)
                assertTrue(p.photo.bottom <= 688.001f)
                assertTrue(p.fadeStart < p.fadeEnd)
                val field = EdgeField(IntArray(12){0xff123456.toInt()},3,4)
                for (x in listOf(0f,420f)) for (y in listOf(0f,320f,623f)) {
                    val color = field.sample(p,x,y)
                    assertTrue(color ushr 24 > 0)
                    assertEquals(0x123456,color and 0xffffff)
                }
                assertEquals(0,field.sample(p,210f,724f))
                for ((i,opacity) in listOf(1f,.84375f,.5f,.15625f,0f).withIndex())
                    close(opacity,p.opacity(p.fadeStart+(p.fadeEnd-p.fadeStart)*i/4))
            }
            for (orientation in 1..8) {
                val swapped = orientation >= 5
                val p = ScanProjection.create(owner,screen,if(swapped) 4000 else 3000,if(swapped) 3000 else 4000)
                close(0f,p.photo.left)
                close(420f,p.photo.width)
                assertTrue(p.photo.top >= 0f && p.photo.bottom <= 688.001f)
                for (point in listOf(Offset.Zero,Offset(3000f,3000f),Offset(30f,70f))) {
                    val result = p.windowToSource.map(p.sourceToWindow.map(point))
                    close(point.x,result.x)
                    close(point.y,result.y)
                }
            }
            val tall = ScanProjection.create(owner,screen,1,20000)
            close(688f,tall.photo.height)
            close(0f,tall.photo.top)
            close(688f/20000f,tall.photo.width)
            close((420f-tall.photo.width)/2f,tall.photo.left)
        }
    }

    @Test fun f02ProtectBottomAndBothEndsWithoutInventingMissingPixels() {
        val portrait = ScanProjection.create(key,screen,3,4)
        val bottom = portrait.map(Offset(.5f,1f))
        close(624f,bottom.y)
        close(1f,portrait.opacity(bottom.y))
        val landscape = ScanProjection.create(key,screen,16,9)
        close(0f,landscape.map(Offset(0f,.5f)).x)
        close(420f,landscape.map(Offset(1f,.5f)).x)
        val all = Rect(0f,0f,1f,1f)
        val group = ScanProtection(key,screen,all,-14f)
        assertNull(ScanProjection.create(key,screen,941,1672,group).protection)
        assertNull(ScanProjection.create(key,screen,941,1672,group.copy(union=Rect.Zero)).protection)
        val integrity = FishBodyIntegrityClassifier
        assertTrue(integrity.classify(all,.18f,edgeCut=false).allowsStandaloneBFace)
        assertEquals(FishBodyIntegrityStatus.CLIPPED,integrity.classify(all,.45f,edgeCut=true).status)
        assertEquals(FishBodyIntegrityStatus.UNUSABLE,integrity.classify(Rect.Zero,0f).status)
        assertFalse(MaskGuard.accepts(IntArray(100),10,10,all))
    }

    @Test fun f03LockedViewportRejectsStaleOwnersAndLateProtection() {
        val plan = ScanProjection.create(key,screen,941,1672)
        val before = plan.photo
        val roi = Rect(.1f,.2f,.9f,.6f)
        val mapped = plan.mapRoi(roi,Offset(.5f,.5f))
        val direct = plan.map(roi.center)
        close(direct.x,mapped.x)
        close(direct.y,mapped.y)
        val normalized = plan.normalizedPhoto
        close(mapped.x,420*(normalized.left+normalized.width*roi.center.x))
        close(mapped.y,935*(normalized.top+normalized.height*roi.center.y))
        for (other in listOf(key.copy(image="stale"),key.copy(session="old"),key.copy(sha="replaced"),
            key.copy(version=2),key.copy(attempt="second"))) {
            assertFalse(plan.accepts(other,screen))
            val stale = ScanProtection(other,screen,roi,-14f)
            assertEquals(before,ScanProjection.create(key,screen,941,1672,stale).photo)
        }
        assertFalse(plan.accepts(key,screen.copy(height=932f)))
        plan.bounce(roi,roi.center)
        assertEquals(before,plan.photo)
        val calibration = ScanProjection.create(key,screen,604,1037,ScanProtection(key,screen,roi,0f))
        close(721.09f,calibration.photo.height,.02f)
    }

    @Test fun f04FirstDrawAndClockStayIndependentOfBothDelays() {
        for (photo in listOf(1000L,3000L)) for(model in listOf(1000L,3000L,6000L,12000L)) {
            val t = CrystalTimeline(1L)
            t.mark("galleryCallback",100)
            t.drawn(101)
            assertFalse(t.snapshot().containsKey("firstWaterDraw"))
            t.mark("drawable",125)
            t.drawn(125)
            val t0 = photo + 125
            val s = t0 + model
            for (at in 141 until s step 16) {
                t.drawn(at)
                assertNotEquals(t.phase(at),t.phase(at-16))
                close(99.27f,t.diameter(99.27f))
            }
            assertEquals(125L,t.snapshot()["firstWaterDraw"])
            assertEquals(16L,t.snapshot()["maxWaitFrameGap"])
            assertNull(scanWait(799,false,false).message)
            assertNull(scanWait(model,true,false).message)
            val c = FishScanRevealController()
            c.start(t0)
            c.onClassifierReady(s)
            c.onMaskReady(s)
            c.onResultPrepared(s)
            assertTrue(c.frame(s+6199).transition < 1)
            close(1f,c.frame(s+6200).transition)
        }
    }

    @Test fun f05WaveBounceAndCardStayInsideTheirTimeWindows() {
        val c = FishScanRevealController()
        c.start(0)
        c.onClassifierReady(200)
        c.onMaskReady(200)
        c.onResultPrepared(200)
        c.setSafeScalePeak(1.02121f)
        fun frame(s: Long) = c.frame(200+s)
        assertFalse(frame(2299).sceneVisible)
        close(0f,frame(2300).wave)
        close(1f,frame(3420).wave)
        close(1f,frame(3420).fishScale)
        close(1.02121f,frame(3600).fishScale)
        close(1f,frame(3860).fishScale)
        for (ms in listOf(2299L,2300L,3420L,3600L,3860L,5679L,5680L)) {
            close(0f,frame(ms).transition)
            close(0f,FishScanHandoffTrack.ease(FishScanHandoffTrack.corner,frame(ms).h440Ms))
        }
        close(.5f,frame(5940).transition)
        close(440f/520,frame(6120).transition)
        close(1f,frame(6200).transition)
    }

    @Test fun f06MeasuredShutterAndInsetsOwnTheirSpace() {
        for (view in listOf(ScanViewport(1280f,2832f), ScanViewport(320f,540f,safeTop=44f,
            shutter=Offset(160f,430f),diameter=79f,promptHalfHeight=38f),
            ScanViewport(740f,412f,safeTop=32f,safeLeft=22f,safeRight=17f))) {
            val p = ScanProjection.create(key,view,3,4)
            // R25.4: safe-fit keeps the entire photo inside the protected safe area above prompt/shutter.
            assertTrue(p.photo.top >= view.safeTop - .001f)
            assertTrue(p.photo.left >= view.safeLeft - .001f)
            assertTrue(p.photo.right <= view.width - view.safeRight + .001f)
            assertTrue(p.photo.bottom <= p.fadeEnd - 36f * view.height / 935f + .02f)
            assertTrue(p.fadeEnd <= view.promptY-view.promptHalfHeight+.001f)
            assertTrue(p.fadeEnd > p.fadeStart && p.fadeStart >= 0f)
            assertEquals(p.viewport.shutter,view.shutter)
            close(view.diameter,p.viewport.diameter)
        }
        close(747.465f,screen.promptY)
        val p = ScanProjection.create(key,screen,420,688)
        assertEquals("LEFT",p.bounce(Rect(0f,.3f,.82f,.6f), Offset(.36f,.4f)).edge)
    }
}
