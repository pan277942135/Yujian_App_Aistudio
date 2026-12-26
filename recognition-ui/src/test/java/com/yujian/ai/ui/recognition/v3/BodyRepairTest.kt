package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class BodyRepairTest {
    private val fish=0xff968348.toInt()
    private val outside=0xff152638.toInt()
    private fun notched() = IntArray(200*80) { i ->
        if (i/200 in 10 until 70 - (if (i%200 in 92..107) 10 else 0)) fish else 0
    }

    @Test fun visiblePixelsAlwaysWinAndDoNotChangePhoto() {
        val display=notched()
        val photo=IntArray(display.size) { if (it/200 in 10..69) fish else outside }
        val before=photo.copyOf()
        val report=BodyRepair.correct(BodyProfile(200,80,display),photo,display,true)
        assertEquals(160,report.source)
        assertEquals(0,report.texture)
        assertArrayEquals(before,photo)
        assertEquals(fish,display[69*200+100])
    }

    @Test fun sameBodyOnlyAndSwitchOffLeavesTheGap() {
        for (texture in listOf(false,true)) {
            val display=notched()
            val photo=IntArray(display.size) { if(display[it]!=0) fish else if(it%200 in 92..107) 0xffc33a21.toInt() else outside }
            val report=BodyRepair.correct(BodyProfile(200,80,display),photo,display,texture)
            assertEquals(160,report.unknown)
            assertEquals(if(texture)160 else 0,report.texture)
            if(!texture) assertArrayEquals(notched(),display)
            else assertEquals(fish,display[69*200+100])
        }
    }

    @Test fun rejectsAmbiguousAndOverexposedDonors() {
        val display=notched()
        val photo=IntArray(display.size) { if(display[it]==0) outside else -1 }
        val report=BodyRepair.correct(BodyProfile(200,80,display),photo,display,true)
        assertEquals(0,report.texture)
        assertArrayEquals(notched(),display)
    }

    @Test fun combinedCapsAndLinearLight() {
        assertTrue(BodyRepair.withinBudget(850,150,80))
        assertFalse(BodyRepair.withinBudget(850,150,81))
        assertFalse(BodyRepair.withinBudget(849,151,50))
        assertFalse(BodyRepair.withinBudget(0,0,0))
        assertFalse(BodyRepair.withinBudget(1000,4,5))
        assertEquals(0xffbcbcbc.toInt(),BodyRepair.mix(0xff000000.toInt(),-1,.5f))
    }

    @Test fun missingExteriorIsNotClampedToPhotoEdge() {
        val raw = notched().copyOf(200*70)
        val profile = BodyProfile(200,70,raw)
        val photo = IntArray(raw.size) { fish }
        val gap = profile.gaps().single()
        assertEquals(BodyRepair.Action.PROTECT, BodyRepair.inspect(profile,photo,gap).action)
        var reads = 0
        val extended = BodyRepair.inspect(profile,photo,gap) { x,y ->
            assertTrue(x in 0..199 && y>=70)
            reads++
            outside
        }
        assertTrue(reads>0)
        assertEquals(BodyRepair.Action.SOURCE,extended.action)
    }

    @Test fun textureCannotUseTransparentDonorSupport() {
        val display = notched()
        val photo = IntArray(display.size) {
            if(display[it]!=0) fish else if(it%200 in 92..107) 0xffc33a21.toInt() else outside
        }
        val profile = BodyProfile(200,80,display)
        for (x in 0 until 200) if (x !in 90..109) for (y in 56..67) display[y*200+x]=0
        val before = display.copyOf()
        val report = BodyRepair.correct(profile,photo,display,true)
        assertEquals(0,report.texture)
        assertArrayEquals(before,display)
    }

    @Test fun highlightMustIntersectCertifiedForeignStripAndEndOnFish() {
        val shine = 0xfff9f2ed.toInt()
        fun sample(d: Int) = if (d in 3..4) shine else fish
        assertEquals(5,BodyRepair.specularDepth(::sample,3,8))
        assertEquals(0,BodyRepair.specularDepth(::sample,0,8))
        assertEquals(3,BodyRepair.specularDepth({ shine },3,8))
        assertEquals(3,BodyRepair.specularDepth({ if (it==3) 0xffff9922.toInt() else fish },3,8))
    }
}
