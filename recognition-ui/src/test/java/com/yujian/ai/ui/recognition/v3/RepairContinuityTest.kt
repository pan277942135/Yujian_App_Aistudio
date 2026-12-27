package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class RepairContinuityTest {
    private val original = IntArray(200*80) { i ->
        if (i/200 in 10 until (if (i%200 in 92..107) 60 else 70)) -1 else 0
    }
    private val gaps = BodyProfile(200,80,original).gaps()
    @Test fun incompleteStillBlocksInspection() {
        assertTrue(gaps.single().safe)
        assertFalse(safeToInspect(false, gaps))
    }
    @Test fun afterVerifiedRepairOriginalGapIsHistory() {
        assertTrue(gaps.single().safe)
        assertTrue("verified repair must reach direction review",safeToInspect(true,gaps))
    }
    @Test fun originalOrDonorCanCloseButMissingDonorNeverCan() {
        val fish=0xff968348.toInt()
        for (real in listOf(false,true)) for (donor in listOf(false,true)) {
            val raw = IntArray(original.size) { if (original[it]<0) fish else 0 }
            val out = raw.clone()
            val photo = IntArray(raw.size) {
                if (raw[it]!=0 || real && it/200 in 10..69) fish
                else if (it%200 in 92..107) 0xffc33a21.toInt() else 0xff152638.toInt()
            }
            val p=BodyProfile(200,80,raw)
            val changes=BodyRepair.correct(p,photo,out,donor)
            val review=RepairReview.check(p,raw,photo,out,changes)
            val full=BodyProfile(200,80,out)
            val incremental=requireNotNull(review.profile)
            assertEquals(full.area,incremental.area)
            assertEquals(full.thickness,incremental.thickness)
            assertArrayEquals(full.low,incremental.low)
            assertArrayEquals(full.high,incremental.high)
            assertEquals(full.gaps(),incremental.gaps())
            assertEquals(full.area-review.texture,review.m1)
            assertEquals(real || donor,review.safe)
            assertEquals(if (real) 160 else 0,review.source)
            assertEquals(if (!real && donor) 160 else 0,review.texture)
            if (!real && donor) {
                out[62*200+100]=0
                val rolled=RepairReview.check(p,raw,photo,out,changes)
                assertFalse(rolled.safe)
                assertEquals(0,rolled.texture)
                assertArrayEquals(raw,out)
            }
        }
    }

    @Test fun sparseUprightRecheckMatchesEveryStation() {
        for (turn in listOf(false,true)) {
            val w=if (turn) 80 else 200
            val h=if (turn) 200 else 80
            val pixels=IntArray(w*h) { if (turn) original[it/80+200*(it%80)] else original[it] }
            val p=BodyProfile(w,h,pixels)
            val dirty=BooleanArray(p.length)
            for (x in 16 until p.length step 9) {
                dirty[x]=true
                pixels[p.index(x,15)]=0
                pixels[p.index(x,9)]=-1
            }
            val full=BodyProfile(w,h,pixels)
            val part=BodyProfile(w,h,pixels,p,dirty)
            assertEquals(full.area,part.area)
            assertArrayEquals(full.low,part.low)
            assertArrayEquals(full.high,part.high)
            assertEquals(full.gaps(),part.gaps())
            for (i in dirty.indices) assertEquals(full.protected(i),part.protected(i))
        }
    }

    @Test fun sameStaticVersionOnlyBeforeUse() {
        assertTrue(acceptStatic(0,null,false,false))
        assertTrue(acceptStatic(1200000000,1000,false,false))
        assertFalse(acceptStatic(1200000001,1000,false,false))
        assertFalse(acceptStatic(1,0,true,false))
        assertFalse(acceptStatic(1,0,false,true))
        assertFalse(acceptStatic(1,2150000000,false,false))
    }
}
