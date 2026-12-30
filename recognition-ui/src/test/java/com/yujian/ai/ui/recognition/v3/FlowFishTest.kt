package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class FlowFishTest {
    @Test fun levelFishReservesTravelWithoutBackingUpInEitherDirection() {
        val body = Rect(160f, 350f, 560f, 450f)
        for (sign in listOf(-1f, 1f)) {
            val path = requireNotNull(Swim.orient(body, 720f, 1190f, "center", 7280f,
                Offset(sign, 0f), 28f, 0f).first)
            val departure = path.frame(body, 4720f, 0f)
            assertEquals(body.center.x, departure.center.x, .001f)
            assertEquals(1f, departure.scale, .001f)
            assertTrue(sign * (path.frame(body, 7280f, 0f).center.x - body.center.x) >= .05f * 720f)
        }
    }

    @Test fun chooseLargestCommonGridAndRoundTripPixelCenters() {
        val edge=requireNotNull(FishWorkGrid.choose(1000,380,24f))
        assertFalse(edge.scaled)
        assertEquals(380000,edge.width*edge.height)
        for((w,h,pad) in listOf(Triple(1000,381,24f),Triple(400,1000,24f),
            Triple(1000,380,180f),Triple(2000,1000,120f),Triple(1157,1851,87f))) {
            val grid=requireNotNull(FishWorkGrid.choose(w,h,pad))
            assertTrue(grid.scaled)
            assertTrue(grid.width.toLong()*grid.height<=380000L)
            assertTrue((grid.width+grid.blur.toLong())*(grid.height+grid.blur.toLong())<=600000L)
            val next=min((grid.width+1.0)/w,(grid.height+1.0)/h)
            val x=floor(next*w+1e-8).toLong()
            val y=floor(next*h+1e-8).toLong()
            val b=ceil(pad*max(x.toDouble()/w,y.toDouble()/h)).toInt()
            assertTrue(x*y>380000 || (x+b)*(y+b)>600000)
            for(i in 0 until grid.width) assertEquals(i,grid.workX(grid.sourceX(i)))
            for(i in 0 until grid.height) assertEquals(i,grid.workY(grid.sourceY(i)))
            val mask=IntArray(grid.width*grid.height){-1}
            val axis=if(w>=h) Offset(1f,0f) else Offset(0f,1f)
            assertNotNull(TailWater.tail(mask,mask,grid.width,grid.height,axis))
            if(w==400) assertNull(TailWater.tail(mask,mask,grid.width,grid.height,Offset(1f,0f)))
        }
        assertNull(FishWorkGrid.choose(Int.MAX_VALUE,2,100f))
        assertNull(FishWorkGrid.choose(1000,20,24f))
        assertNull(FishWorkGrid.choose(240,240,Float.POSITIVE_INFINITY))
    }

    @Test fun nativeEdgesOutsideApprovedEditsRemainByteIdentical() {
        val grid=requireNotNull(FishWorkGrid.choose(2000,800,35f))
        val original=IntArray(grid.width*grid.height){-1}
        val after=original.copyOf()
        val y=grid.height/2
        after[y*grid.width+20]=0
        after[y*grid.width+36]=0xff336699.toInt()
        val row=IntArray(2000) { 0x73330000+it }
        val before=row.copyOf()
        grid.applyRow(row,grid.sourceY(y),original,after)
        assertEquals(0,row[grid.sourceX(20)])
        assertEquals(0xff336699.toInt(),row[grid.sourceX(36)])
        for(i in row.indices) if(grid.workX(i) !in listOf(20,36)) assertEquals(before[i],row[i])
        assertTrue(original.all { it == -1 })
    }

    @Test fun largeTurnsRespectRateVisibleMeshAndTravelAtEveryTenMillis() {
        val rect=Rect(270f,450f,450f,780f)
        for(degrees in listOf(0,90,91,95,110,120)) for(sign in listOf(1,-1)) {
            val turn=Math.toRadians(degrees.toDouble()).toFloat()*sign
            val axis=Offset(cos(turn),-sin(turn))
            val path=requireNotNull(Swim.orient(rect,720f,1190f,"right",7280f,axis,28f,turn).first)
            val duration=path.turnDurationMs
            assertTrue(duration>=ceil(abs(turn)*15/.0371f))
            if (degrees>=91) assertTrue(duration>640)
            val grid=path.Grid(28f/rect.width,28f/rect.height)
            val vertices=FloatArray((path.columns+1)*(path.rows+1)*2)
            var last=path.frame(rect,3860f,0f)
            var moved=false
            val tip=Offset(.12f,.82f)
            for(ms in 3860..7280+duration-640 step 10) {
                val time=Swim.logicalTime(ms.toFloat(),duration)
                val pose=path.frame(rect,time,0f)
                assertTrue(abs(pose.angle-last.angle)<=.0371f)
                grid.write(pose,vertices)
                assertTrue(path.safeMesh(vertices,720f,1190f))
                if(time>=4720f) {
                    val head=Offset(axis.x*pose.c-axis.y*pose.s,axis.x*pose.s+axis.y*pose.c)
                    assertTrue(abs(head.y)<sin(PI/15))
                    val drift=pose.center-last.center
                    if(drift.getDistance()>.001f) {
                        moved=true
                        assertTrue(Swim.forward(drift,head))
                    }
                }
                last=pose
            }
            assertTrue(moved)
            val home=path.point(tip,rect,7540f,220f)
            assertTrue((home-(rect.topLeft+Offset(rect.width*tip.x,rect.height*tip.y))).getDistance()<=2)
            vertices[0]=-.1f
            assertFalse(path.safeMesh(vertices,720f,1190f))
        }
        assertNull(Swim.orient(rect,720f,1190f,"center",7280f,Offset(1f,0f),28f,1f).first)
    }

    @Test fun explicitClockMapsOnlyOnceAndPondWaitsForPreparation() {
        for(duration in listOf(6200,7000,7800,8600)) {
            val lock=TailWater.lockAt(duration-520f)
            assertEquals(3448f,lock-(duration-6200),0f)
            assertEquals(1f,TailWater.progress(lock+565-(duration-6200)),0f)
        }
        val gate=PondRequest(false)
        var elapsed=0
        var start=-1
        gate.request { start=elapsed }
        for(ms in listOf(0,110,111,3500)) {
            elapsed=ms
            gate.dispatch(true)
            assertEquals(-1,start)
        }
        gate.complete()
        gate.dispatch(false)
        assertEquals(-1,start)
        gate.dispatch(true)
        elapsed=4000
        gate.dispatch(true)
        assertEquals(3500,start)
        val cancelled=PondRequest(false)
        cancelled.request { fail("old page") }
        cancelled.cancel()
        cancelled.complete()
        cancelled.dispatch(true)
        cancelled.request { start=elapsed }
        assertEquals(4000,start)
    }

    @Test fun interiorContactRequiresBothShouldersAndVerifiedDonor() {
        val w=200
        val h=80
        val fish=0xff668b61.toInt()
        val photo=IntArray(w*h) { i ->
            when {
                i%w in 92..107 && i/w>=60 -> 0xffc33a21.toInt()
                i/w in 10..69 -> fish
                else -> 0xff152638.toInt()
            }
        }
        val m0=IntArray(w*h) { i -> if(i/w in 10..69) photo[i] else 0 }
        val original=m0.copyOf()
        val profile=BodyProfile(w,h,m0,robust=true)
        val pixels=m0.copyOf()
        val isolated=Contact.inspect(profile,photo,emptyList()) { _,_->false }
        assertEquals(0,isolated.clean(profile,photo,pixels))
        val hand=Contact.inspect(profile,photo,listOf(65*w+100)) { _,y->y==79 }
        assertTrue(hand.promptHit)
        assertEquals(160,hand.clean(profile,photo,pixels))
        val m1=pixels.copyOf()
        val shape=BodyProfile(w,h,m1,robust=true)
        val changes=BodyRepair.correct(shape,photo,pixels,true,hand)
        val review=RepairReview.check(shape,m1,photo,pixels,changes)
        assertTrue(review.blocks.toString(),review.safe)
        assertEquals(160,review.texture)
        assertEquals(0,hand.residual(m0,pixels))
        assertArrayEquals(original,m0)
        val support=requireNotNull(changes.support)
        assertTrue(support.any { it })
        assertTrue(support.indices.none { support[it] && (hand.mask[it] || m0[it]!=pixels[it]) })
    }

    @Test fun archiveRevisionOnlyWakesSameAccountRecordAndClient() {
        val dir=kotlin.io.path.createTempDirectory().toFile()
        try {
            val archive=RealmArchive(dir)
            val ready=RealmArchive.attachmentRevision("fishOwner","id","client")
            val unknownClient=RealmArchive.attachmentRevision("fishOwner","id",null)
            val others=listOf(RealmArchive.attachmentRevision("fishOther","id","client"),
                RealmArchive.attachmentRevision("fishOwner","id","other"),
                RealmArchive.attachmentRevision("fishOwner","other","client"))
            val before=ready.value
            val knownBefore=unknownClient.value
            val old=others.map { it.value }
            val owner=ScanOwner("s","a","i","e".repeat(64),2)
            val rect=Rect(0f,0f,420f,935f)
            val spec=RealmSpec(owner,"f".repeat(64),"test",1,"b".repeat(64),420f,935f,
                rect,rect,420,935,rect,rect,rect.center,1)
            archive.prepare("fishOwner","client",owner,spec,byteArrayOf(1))
            assertEquals(before,ready.value)
            archive.resolve("fishOwner","id","client","version")
            assertEquals(before+1,ready.value)
            assertEquals(knownBefore+1,unknownClient.value)
            assertEquals(old,others.map { it.value })
            assertTrue(runCatching { archive.resolve("fishOwner","id","client","newImage") }.isFailure)
            assertEquals(before+1,ready.value)
        } finally { dir.deleteRecursively() }
    }

    @Test fun pupilBetweenStationsStillRequiresConcordantDorsalEvidence() {
        for(sign in listOf(1,-1)) {
            val pixels=IntArray(400*100) { i ->
                val x=i%400
                val y=i/400-50
                val half=when {
                    x<54 -> 32-x/3
                    x<70 -> 14
                    x<123 -> 14+(x-70)/2
                    x<365 -> 40
                    else -> 40-(x-365)
                }
                when {
                    abs(y)>half -> 0
                    (x-356)*(x-356)+(y+11)*(y+11)<10 -> 0xff000000.toInt()
                    y*sign<0 -> 0xff787878.toInt()
                    else -> 0xffbfbfbf.toInt()
                }
            }
            val shape=BodyProfile(400,100,pixels,robust=true)
            val head=requireNotNull(SwimEvidence.inspect(shape,pixels).axis)
            val decision=DorsalVote.check(shape,pixels,head)
            if(sign<0) {
                assertNull(decision.turn)
            } else {
                assertEquals(0f,requireNotNull(decision.turn),.001f)
                assertTrue(shape.gaps().isEmpty())
                val body=Rect(160f,350f,560f,450f)
                val path=requireNotNull(Swim.orient(body,720f,1190f,"center",7280f,head,28f,
                    requireNotNull(decision.turn)).first)
                val tip=requireNotNull(TailWater.tail(pixels,pixels,400,100,head))
                val lock=path.point(tip,body,TailWater.LOCK,0f)
                assertTrue(lock.x>body.left)
                assertTrue(path.frame(body,5600f,0f).center.x>body.center.x)
            }
        }
    }
}
