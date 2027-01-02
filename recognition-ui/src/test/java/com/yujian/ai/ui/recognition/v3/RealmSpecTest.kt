package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.io.File
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import kotlin.math.*

class RealmSpecTest {
    @Test fun enhancementBudgetIncludesQueueAndAcceptsUpToTwelveHundredMillis() {
        assertFalse(withinEnhancementBudget(-1L))
        assertTrue(withinEnhancementBudget(0L))
        assertTrue(withinEnhancementBudget(300_000_000L))
        assertTrue(withinEnhancementBudget(1_200_000_000L))
        assertFalse(withinEnhancementBudget(1_200_000_001L))
    }

    @get:Rule val temp=TemporaryFolder()
    private val identity=ScanOwner("s","attempt","image","a".repeat(64),2L)
    private val shape=Rect(15f,205f,365f,388f)
    private val spec=RealmSpec(identity,"e".repeat(64),"shallows",1,"b".repeat(64),420f,935f,
        Rect(30f,20f,870f,1890f),Rect(0f,0f,420f,560f),840,1120,Rect(30f,410f,730f,776f),
        shape,Offset(120f,300f),1)
    @Test fun lateSaveWaiterBelongsToOneDeliveryAndCannotReviveAfterRetirement() {
        val handoff=FishScanResultHandoff
        handoff.clearAttempt(identity.attempt)
        assertNull(handoff.pendingSave(identity))
        val ticket=handoff.register(identity)
        val first=requireNotNull(handoff.pendingSave(identity))
        assertSame(first,handoff.pendingSave(identity))
        assertNull(handoff.pendingSave(identity.copy(version=identity.version+1)))
        assertFalse(first.isCompleted)
        handoff.register(identity)
        assertTrue(first.isCompleted)
        assertFalse(handoff.isCurrent(identity,ticket))
        val next=requireNotNull(handoff.pendingSave(identity))
        assertFalse(next.isCompleted)
        handoff.clearAttempt(identity.attempt)
        assertTrue(next.isCompleted)
        assertNull(handoff.pendingSave(identity))
    }

    @Test fun committedWaiterSurvivesNavigationButCannotReopenPresentationOrFollowReplacement() {
        val handoff = FishScanResultHandoff
        val token = handoff.register(identity)
        val pending = requireNotNull(handoff.pendingSave(identity))
        handoff.clearAttempt(identity.attempt, saved = true)
        assertTrue(pending.isActive)
        assertTrue(handoff.isCurrent(identity,token))
        assertNull(handoff.pendingSave(identity))
        assertNull(handoff.asset(identity))
        assertNull(handoff.peekForAttempt(identity.attempt))
        handoff.register(identity)
        assertTrue(pending.isCompleted)
        assertFalse(handoff.isCurrent(identity,token))
        handoff.clearAttempt(identity.attempt)
    }

    @Test fun currentSelectionPrefersLatestSealedBodyAndRejectsMixedReceipts() {
        val key = FishScanResultHandoff.Selection(identity, spec.maskSha, spec.scene, spec.revision, spec.sceneSha)
        data class Asset(val spec: RealmSpec, val usable: Boolean)
        val early = Asset(spec, true)
        val late = Asset(spec.copy(material = "B"), true)
        fun choose(a: Asset?, b: Asset?) = key.choose(a, b, Asset::spec, Asset::usable)
        assertSame(late, choose(early.copy(usable = false), late))
        assertSame(late, choose(early, late))
        assertSame(early, choose(early, late.copy(usable = false)))
        assertNull(choose(null, late.copy(usable = false)))
        val foreign = listOf(identity.copy(session = "other"), identity.copy(attempt = "old"),
            identity.copy(image = "other"), identity.copy(sha = "0".repeat(64)), identity.copy(version = 3))
        for (other in foreign.map { spec.copy(owner = it) } + listOf(spec.copy(maskSha = "0".repeat(64)),
            spec.copy(revision = 7), spec.copy(scene = "old"), spec.copy(sceneSha = "0".repeat(64)))) {
            val wrong = Asset(other, true)
            assertSame(early, choose(early, wrong))
            assertNull(choose(wrong, null))
        }
    }

    private fun close(a:Float,b:Float)=assertEquals(a,b,.00025f)

    @Test fun lightSamplingUsesTwoNineByNineGridsAndTieGoesLeft() {
        val coords=mutableSetOf<Pair<Int,Int>>()
        assertEquals(1,RealmColor.side { x,y->coords+=x to y; 0x555555 })
        assertEquals(162,coords.size)
        assertTrue(72 to 150 in coords && 348 to 190 in coords)
        assertEquals(-1,RealmColor.side { x,_->if(x<200) 0xff0000 else 0x00ff00 })
        assertEquals(1,RealmColor.side { x,_->if(x<200) 0x00ff00 else 0x0000ff })
    }

    @Test fun immutableMaskConsumesFirstSolidNeighborAndPreservesThinFin() {
        val pixels=intArrayOf(0,0,0,0xffff0000.toInt(),0x80646464.toInt(),0xff00ff00.toInt(),0,0x01000000,0)
        val original=pixels.copyOf()
        assertEquals(0,RealmColor.wet(pixels,3,0,0f,0f,-1))
        val edge=RealmColor.wet(pixels,3,4,0f,0f,0)
        assertEquals(100,edge ushr 24)
        assertEquals(113,edge ushr 16 and 255)
        assertEquals(84,edge ushr 8 and 255)
        assertEquals(1,RealmColor.wet(pixels,3,7,0f,0f,-1) ushr 24)
        assertArrayEquals(original,pixels)
        val solid=IntArray(9){0xff404040.toInt()}
        for(i in 0..934) {
            val c=RealmColor.wet(solid,3,4,34f,i.toFloat(),0x404040)
            assertTrue(c and 255 in 64..76)
        }
    }

    @Test fun wetAndDryHaveIndependentIntervals() {
        for(t in listOf(0,2300,2500,6070,6200)) close(0f,RealmSpec.wet(t.toFloat()))
        close(.5f,RealmSpec.wet(3050f))
        close(.928433f,RealmSpec.wet(3420f))
        for(t in listOf(3600,3860,4720,5680,5780)) close(1f,RealmSpec.wet(t.toFloat()))
        close(1f,RealmSpec.worldAlpha(30f))
        close(.5f,RealmSpec.worldAlpha(275f))
        close(0f,RealmSpec.worldAlpha(335f))
        close(0f,RealmSpec.worldAlpha(440f))
    }

    @Test fun sourceCentroidAndTightBoundsHaveDifferentJobs() {
        assertEquals(shape,spec.fish)
        val p=spec.source(334f,330f)
        assertEquals(p.map(spec.centroid),p.bounce(spec.centroid,1.06f).map(spec.centroid))
        for (box in listOf(shape,Rect(40f,0f,82f,410f),Rect(0f,335f,407f,342f),Rect(50f,2f,57f,473f))) {
            val s=spec.copy(bounds=box,centroid=box.center)
            for ((w,h) in listOf(364f to 275f,334f to 276f,334f to 330f)) {
                val k=s.card(w,h,21f)
                val b=k.map(box)
                close(w/2,b.center.x)
                close(h/2,b.center.y)
                close(1/1.18f,max(b.width/w,b.height/h))
                assertEquals(k,s.flip(w,h,620f,21f))
                assertEquals(s.source(w,h),s.flip(w,h,0f,21f))
                for(t in 0..620) {
                    val at=s.flip(w,h,t.toFloat(),21f).map(box)
                    assertTrue(at.left>=-.001 && at.right<=w+.001 && at.top>=-.001 && at.bottom<=h+.001)
                }
            }
        }
    }

    @Test fun edgesOnlyExtendNarrowLitBandAndGuardRoundedCorners() {
        close(8f,RealmSpec.band(-40f,420f,40f,1f))
        close(33f,RealmSpec.band(33f,420f,40f,1f))
        close(412f,RealmSpec.band(480f,420f,40f,1f))
        val square=spec.copy(bounds=Rect(0f,100f,350f,450f))
        assertTrue(square.card(320f,320f,160f).roundedSafety)
        assertFalse(square.card(320f,320f,12f).roundedSafety)
    }

    @Test fun crashAfterWriteAndTwoVersionsSurviveColdReadsAndMigration() {
        val root=temp.newFolder()
        fun store()=RealmArchive(root)
        val data=byteArrayOf(1,2,3)
        val deep=spec.copy(owner=identity.copy(attempt="fresh"),scene="deep",side=-1,maskSha="f".repeat(64))
        store().prepare("guest","a",identity,spec,data)
        store().prepare("guest","b",deep.owner,deep,data)
        assertNull(store().resolve("other","one","a","img"))
        assertNull(store().resolve("guest","one",null,"img"))
        val one=store().resolve("guest","one","a","img")!!
        assertEquals(spec,one.spec)
        assertArrayEquals(data,one.png)
        assertEquals(deep,store().resolve("guest","two","b","img")!!.spec)
        assertEquals(spec,store().resolve("guest","one","a","img")!!.spec)
        repeat(2) { store().migrate("guest","one","img","auth","123","server","a","one") }
        assertNull(store().resolve("guest","one","a","img"))
        assertEquals(spec,store().resolve("auth","123","one","server")!!.spec)
        store().remove("auth","123","one")
        assertNull(store().resolve("auth","123","one","server"))
        assertEquals(deep,store().resolve("guest","two","b","img")!!.spec)
    }

    @Test fun pendingGuestMappingRetainsBothBindingsAcrossReadbackAndRetry() {
        val root=temp.newFolder()
        RealmArchive(root).prepare("guest","client",identity,spec,byteArrayOf(1,2))
        repeat(2) {
            val archive=RealmArchive(root)
            archive.migrate("guest","old","image","account","fresh","server","client","old",retainSource=true)
            assertEquals(spec,archive.resolve("guest","old","client","image")?.spec)
            assertEquals(spec,archive.resolve("account","fresh","old","server")?.spec)
            assertNull(archive.resolve("another","fresh","old","server"))
        }
    }

    @Test fun failureCompensationWrongOwnerVersionCorruptionAndRetry() {
        val path=temp.newFile()
        val store=RealmArchive(path)
        fun stage()=store.prepare("owner","nonce",identity,spec,byteArrayOf(2))
        assertTrue(runCatching { stage() }.isFailure)
        assertTrue(path.delete())
        assertTrue(runCatching { store.prepare("owner","nonce",identity.copy(version=0),spec,byteArrayOf(1)) }.isFailure)
        stage()
        store.discard("owner","nonce")
        assertNull(store.resolve("owner","ok","nonce","img"))
        repeat(2){stage()}
        assertTrue(runCatching { store.prepare("owner","nonce",identity,spec.copy(side=-1),byteArrayOf(1)) }.isFailure)
        assertNotNull(store.resolve("owner","ok","nonce","img"))
        assertTrue(runCatching {store.resolve("owner","ok","nonce","wrong")}.isFailure)
        assertTrue(runCatching {store.resolve("owner","ok","wrong","img")}.isFailure)
        val file=path.listFiles()!!.single()
        file.appendBytes(byteArrayOf(0))
        assertTrue(runCatching {store.resolve("owner","ok","nonce","img")}.isFailure)
    }

    @Test fun guestPhotosWithSamePathAndLengthCannotBorrowAnotherMask() {
        val file=temp.newFile().apply {writeBytes(byteArrayOf(1,2,3))}
        val archive=RealmArchive(temp.newFolder())
        val key="guest:user"
        val version=archive.mediaVersion(key,file.absolutePath).substringAfterLast("#")
        archive.prepare(key,"c",identity,spec,byteArrayOf(6),version)
        fun read()=archive.resolve(key,"catch","c",file.absolutePath)
        file.writeBytes(byteArrayOf(3,2,1))
        assertTrue(runCatching { read() }.isFailure)
        file.writeBytes(byteArrayOf(1,2,3))
        assertEquals(spec,read()?.spec)
        file.writeBytes(byteArrayOf(3,2,1))
        assertTrue(runCatching { read() }.isFailure)
        assertTrue(file.delete())
        assertTrue(runCatching { read() }.isFailure)
    }

    @Test fun rejectMissingSourceEmptyMaskAndInvalidGeometry() {
        for (bad in listOf<()->RealmSpec>({ spec.copy(owner=identity.copy(sha="")) },
            { spec.copy(maskSha="") }, { spec.copy(centroid=Offset.Zero) }, { spec.copy(side=0) },
            { spec.copy(cut=Rect.Zero) }, { spec.copy(photo=Rect(0f,0f,12f,44f)) })) {
            assertTrue(runCatching(bad).isFailure)
        }
    }

    @Test fun optionalRepairIsBoundToRecordAndFailsIndependently() {
        val root=temp.newFolder()
        val store=RealmArchive(root)
        val raw=byteArrayOf(7,8)
        val layer=byteArrayOf(1,2,3)
        store.prepare("guest","a",identity,spec,raw)
        store.attach("guest","a",spec,7,layer)
        val record=store.resolve("guest","one","a","img")!!
        if (com.yujian.ai.recognition.ui.BuildConfig.R22) {
            assertArrayEquals(layer,store.layer(record,7))
            assertNull(store.layer(record,6))
            store.migrate("guest","one","img","auth","two","server","a","b")
            val moved=store.resolve("auth","two","b","server")!!
            assertArrayEquals(layer,store.layer(moved,7))
            assertNull(store.layer(record,7))
            root.listFiles()!!.single { it.name.endsWith(".wet") }.appendBytes(byteArrayOf(5))
            assertNull(store.layer(moved,7))
            assertArrayEquals(raw,store.resolve("auth","two","b","server")!!.png)
            store.remove("auth","two","b")
            assertTrue(root.listFiles()!!.isEmpty())
        } else {
            assertNull(store.layer(record,7))
            assertArrayEquals(raw,record.png)
        }
    }
}
