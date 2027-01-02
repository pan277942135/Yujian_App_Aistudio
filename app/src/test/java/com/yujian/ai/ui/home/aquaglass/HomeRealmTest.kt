package com.yujian.ai.ui.home.aquaglass

import org.junit.Test
import com.yujian.ai.ui.recognition.v3.FishBox
import org.junit.Assert.*

class HomeRealmTest {
    @Test fun coldFrameProtectsBothSubjectsWithoutWaitingForASwimLease() {
        val edge = 873f * HOME_PHOTO_EDGE
        for ((w,h,box) in listOf(Triple(810,1080,FishBox(.14,.15,.68,.92)),
                                  Triple(941,1672,FishBox(.017,.46,1.0,.68)))) {
            val rect = requireNotNull(protectedPhotoFrame(w,h,edge,box,null))
            assertTrue(rect.left <= 0f && rect.top <= 0f)
            assertTrue(rect.right >= 392.99f && rect.bottom >= edge-.01f)
            assertEquals(w.toFloat()/h,rect.width/rect.height,.0001f)
            assertTrue(rect.left+rect.width*box.left >= 0 && rect.left+rect.width*box.right <= 393.001)
            assertTrue(rect.top+rect.height*box.top >= 0 && rect.top+rect.height*box.bottom <= edge-11.99f)
        }
        val fish = FishBox(.2,.2,.7,.6)
        assertNull(protectedPhotoFrame(800,600,edge,fish,FishBox(.0,.0,1.0,1.0)))
        assertNull(protectedPhotoFrame(192,256,edge,fish,null))
        assertNull(protectedPhotoFrame(1440,1920,edge,null,null))
    }

    @Test fun onlyPlayableFrontOwnsSchoolControl() {
        assertTrue(realmShowsSchoolSelector(true, false))
        assertFalse(realmShowsSchoolSelector(true, true))
        assertFalse(realmShowsSchoolSelector(false, true))
        assertFalse(realmShowsSchoolSelector(false, false))
    }

    @Test fun verifiedCommitDigestCannotTravelBetweenArchivesOrVersions() {
        val r = catch("one","key").copy(clientRecordId = "client")
        val k = SaveDestinationKey("t","guest:a",r.id,r.imageUrl,true,"attempt",r.clientRecordId)
        assertTrue(ownsCommittedPhoto(k,"guest:a",r))
        assertTrue(ownsCommittedPhoto(k.copy(home=false),"guest:a",r))
        assertFalse(ownsCommittedPhoto(k,"guest:b",r))
        assertFalse(ownsCommittedPhoto(k.copy(owner="remote"),"remote",r))
        assertFalse(ownsCommittedPhoto(k,"guest:a",r.copy(id="two")))
        assertFalse(ownsCommittedPhoto(k,"guest:a",r.copy(imageUrl=r.imageUrl+"2")))
        assertFalse(ownsCommittedPhoto(k,"guest:a",r.copy(clientRecordId=null)))
        assertFalse(ownsCommittedPhoto(k.copy(client=null),"guest:a",r.copy(clientRecordId=null)))
    }

    @Test fun missedTransferFrameStillStartsAtTheSubmittedFishAndKeepsTheJoinDeadline() {
        for (start in listOf(.36f, .373f, .52f, .83f)) {
            val clock = EntryHandoff()
            assertEquals(.35f, clock.time(.35f), 0f)
            assertEquals(.36f, clock.time(start), .00001f)
            assertEquals(.36f, clock.time(start), .00001f)
            var last = .36f
            for (i in 1..99) {
                val t = start + (1.68f - start) * i / 100
                val phase = clock.time(t)
                assertTrue(phase > last && phase <= t + .00001f)
                last = phase
            }
            assertEquals(1.68f, clock.time(1.68f), 0f)
            assertEquals(4.8f, clock.time(4.8f), 0f)
        }
        assertEquals(2f, EntryHandoff().time(2f), 0f)
    }

    @Test fun archiveGridAndPhotoPlaneUseAllScenesAndCountUnicodeNames() {
        assertEquals(setOf("溪谷天光", "雪峰蓝湖", "芦湾落金", "荷塘听雨", "月照石潭"),
            Lake.entries.map { it.caption }.toSet())
        assertEquals(57.38f, realmPhotoTitleSize("𩶘鱼石斑", false), .001f)
        assertEquals(42.05f, realmPhotoTitleSize("鳜鱼", true), .001f)
        assertEquals(31.44f, realmPhotoTitleSize("大口黑鲈鱼", false), .001f)
    }

    @Test fun statusBarFollowsRealmInkOnlyOnTheLightFront() {
        for (lake in Lake.values()) {
            assertEquals(lake == Lake.Valley, realmUsesDarkInk(lake, false))
            assertEquals(false, realmUsesDarkInk(lake, true))
        }
        assertEquals(false, realmUsesDarkInk(null, false))
    }

    @Test fun pickerRequiresTheExactVisibleRecordAndRevision() {
        val record = catch("other", "mandarin")
        val request = RealmPick(record, 4L)
        assertTrue(request.matches(record, 4L))
        assertFalse(request.matches(record, 5L))
        assertFalse(request.matches(record.copy(imageUrl = "new"), 4L))
        assertFalse(request.matches(catch("old", "mandarin"), 4L))
        assertFalse(request.matches(null, 4L))
    }

    @Test fun footerFollowsSafeInsetWithoutChangingShutterDiameter() {
        assertEquals(41.4f, realmShutterInset(850f, 24f, 1f), .001f)
        assertEquals(51f, realmShutterInset(740f, 48f, 1f), .001f)
        assertEquals(82.8f, realmShutterInset(1700f, 48f, 2f), .001f)
    }

    @Test fun counterClearsBothShutterAndBackSeparatorAtLargeFont() {
        for (bottom in listOf(24f, 48f)) {
            val footer = realmFooter(740f, bottom, .916f, 19.2f, 27.2f)
            assertTrue(footer.back >= 740f * .695f + .916f * 63)
            assertTrue(footer.front < footer.back)
            assertTrue(footer.inset >= bottom + 3f * .916f)
            assertTrue(footer.lens >= 48f)
            assertTrue(footer.back + 19.2f + 6f <=
                740f - footer.inset - footer.lens - 740f * .009f - 27.2f)
        }
    }

    @Test fun fivePageDotsKeepReferenceAndFullCamera() {
        val footer = realmFooter(850f, 24f, 1f, 3.93f, 22.83f)
        assertEquals(850f * .782f, footer.front, .01f)
        assertEquals(850f * .79f, footer.back, .01f)
        assertEquals(86.46f, footer.lens, .01f)
        assertEquals(41.4f, footer.inset, .01f)
    }

    @Test fun labelsAndPlanesUseTheSameReadyDragSample() {
        for (direction in listOf(-1, 1)) {
            for (permille in listOf(450, 499, 500, 501, 550, 500, 450, 0, 1000)) {
                val dx = -direction * 393f * permille / 1000
                val slide = RealmSlide(dx, true)
                assertEquals(permille >= 500, slide.incoming)
                assertEquals(dx, slide.outgoingX, .001f)
                assertEquals(393f, kotlin.math.abs(slide.incomingX - slide.outgoingX), .001f)
                val waiting = RealmSlide(dx, false)
                assertEquals(0f, waiting.fraction, 0f)
                assertFalse(waiting.incoming)
            }
        }
    }

    @Test fun reorderReversalAndSingleton(){
        assertEquals(1,RealmPaging.index(listOf("b","a"),"a",0))
        assertEquals(0,RealmPaging.index(listOf("b"),"a",1))
        assertEquals(1,RealmPaging.next(0,-1,2))
        assertEquals(0,RealmPaging.next(0,-1,1))
        assertFalse(RealmPaging.advance(21f,22))
        assertTrue(RealmPaging.advance(-30f,55))
        assertTrue(RealmPaging.advance(100f,800))
        assertEquals(390f,RealmPaging.duration(.5f,1f,true),.01f)
    }
    @Test fun lateArrivalCannotTakeOver(){
        val anchor=HomeAnchor()
        val ticket=anchor.begin()
        anchor.save("new","b")
        val ids=listOf("a","b")
        assertFalse(anchor.publish(ticket,ids,"a",true))
        assertEquals("b",anchor.resolve(ids,true))
        assertTrue(anchor.publish(anchor.begin(),ids,"b",false))
        anchor.save("new","a")
        assertEquals("b",anchor.resolve(ids,true))
        assertEquals("a",anchor.resolve(listOf("a"),true))
    }
    private fun catch(id:String,key:String,name:String="")=
        com.yujian.ai.catches.RemoteCatch(id,"file://$id",key,name,1f,"","","")

    @Test fun distinctValidatedAttachmentsOnly(){
        val slots=SchoolSlots(catch("lead","grass_carp"))
        assertNull(slots.candidate(catch("lead","snakehead")))
        assertNull(slots.candidate(catch("same","","草鱼")))
        assertNull(slots.candidate(catch("bad","pending","鳜鱼")))
        assertNull(slots.candidate(catch("conflict","snakehead","草鱼")))
        assertNull(slots.candidate(catch("manual","manual_unknown","鲤鱼")))
        // Missing mask does not consume a species slot.
        assertEquals("mandarin_fish",slots.candidate(catch("missing","","鳜鱼")))
        listOf("mandarin_fish","common_carp","yellow_catfish","crucian_carp").forEachIndexed { i,k ->
            val valid=catch("next$i",k)
            assertEquals(k,slots.candidate(valid))
            slots.accept(k)
            assertNull(slots.candidate(catch("duplicate$i",k)))
        }
        assertTrue(slots.full)
        assertNull(slots.candidate(catch("over","snakehead")))
    }

    @Test fun attachmentIdentityScopesAndVersions(){
        val r=catch("id","grass_carp")
        val first=identity("one",r,"photo",null,1)
        assertNotEquals(first,identity("two",r,"photo",null,1))
        assertNotEquals(first,identity("one",r,"replacement",null,1))
        assertNotEquals(first,identity("one",r,"photo",null,2))
        assertNotEquals(first,identity("one",r.copy(clientRecordId="new"),"photo",null,1))
    }

    @Test fun consecutiveSecondSaveOverridesStaleRestoredCard(){
        // T1-2: B-side save F2 with same minute must override stale restored F1 and open fish realm.
        val afterB=resolvePendingHomeSelection(
            ids=listOf("F2","F1"),
            savedId="F1",
            savedPreferBack=true,
            appliedSaveToken="save-1",
            appliedReturnToken=null,
            tripToken="save-2",
            tripRecordId="F2",
            tripHasPlayableEntry=true,
            anchorRequest="save-2",
            anchorPendingId="F2",
            returningToken=null,
            returningRecordId=null,
            focusId="F2",
        )
        assertEquals("F2",afterB.id)
        assertFalse(afterB.preferBack)
        assertEquals("save-2",afterB.consumedSaveToken)

        // T2-2: A-side save F4 with older capturedAt must override stale restored F3 and show A-side.
        val afterA=resolvePendingHomeSelection(
            ids=listOf("F3","F4"),
            savedId="F3",
            savedPreferBack=false,
            appliedSaveToken="save-3",
            appliedReturnToken=null,
            tripToken="save-4",
            tripRecordId="F4",
            tripHasPlayableEntry=false,
            anchorRequest="save-4",
            anchorPendingId="F4",
            returningToken=null,
            returningRecordId=null,
            focusId="F4",
        )
        assertEquals("F4",afterA.id)
        assertTrue(afterA.preferBack)
        assertEquals("save-4",afterA.consumedSaveToken)

        // Once consumed, manual swipe to F1 must not snap back to F2.
        val afterSwipe=resolvePendingHomeSelection(
            ids=listOf("F2","F1"),
            savedId="F1",
            savedPreferBack=false,
            appliedSaveToken="save-2",
            appliedReturnToken=null,
            tripToken="save-2",
            tripRecordId="F2",
            tripHasPlayableEntry=true,
            anchorRequest="save-2",
            anchorPendingId="F2",
            returningToken=null,
            returningRecordId=null,
            focusId="F2",
        )
        assertEquals("F1",afterSwipe.id)
        assertEquals("save-2",afterSwipe.consumedSaveToken)
    }

    @Test fun pendingSaveWaitsForRecordListAndDetailReturnSelectsASide(){
        val waiting=resolvePendingHomeSelection(
            ids=listOf("F1"),
            savedId="F1",
            savedPreferBack=false,
            appliedSaveToken="save-1",
            appliedReturnToken=null,
            tripToken="save-2",
            tripRecordId="F2",
            tripHasPlayableEntry=true,
            anchorRequest="save-2",
            anchorPendingId="F2",
            returningToken=null,
            returningRecordId=null,
            focusId="F1",
        )
        assertEquals("F1",waiting.id)
        assertEquals("save-1",waiting.consumedSaveToken)

        val returned=resolvePendingHomeSelection(
            ids=listOf("F2","F1"),
            savedId="F2",
            savedPreferBack=false,
            appliedSaveToken="save-2",
            appliedReturnToken=null,
            tripToken="save-2",
            tripRecordId="F2",
            tripHasPlayableEntry=true,
            anchorRequest="save-2",
            anchorPendingId="F2",
            returningToken="ret-1",
            returningRecordId="F1",
            focusId="F2",
        )
        assertEquals("F1",returned.id)
        assertTrue(returned.preferBack)
        assertEquals("ret-1",returned.consumedReturnToken)

        val anchor=HomeAnchor()
        assertNull(anchor.pendingId)
        anchor.save("tok","F2")
        assertEquals("F2",anchor.pendingId)
        assertEquals("F2",anchor.resolve(listOf("F2","F1"),true))
        assertEquals("F2",anchor.pendingId)
        assertTrue(anchor.publish(anchor.begin(),listOf("F2","F1"),"F2",false))
        assertNull(anchor.pendingId)
    }
}
