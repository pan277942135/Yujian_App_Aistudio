package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class BodyProfileTest {
    private fun mask(depth: Int) = IntArray(200*80) { i ->
        if (i/200 in 10 until 70 - (if (i%200 in 92..107) depth else 0)) -1 else 0
    }
    @Test fun smoothAndEmptyHaveNoGaps() {
        assertTrue(BodyProfile(200,80,mask(0)).gaps().isEmpty())
        assertTrue(BodyProfile(200,80,IntArray(16000)).gaps().isEmpty())
    }
    @Test fun detectsLocalGapAndRejectsDeepCut() {
        val pixels = mask(10)
        val profile = BodyProfile(200,80,pixels)
        assertTrue(profile.gaps().single().safe)
        assertEquals(10,profile.gaps().single().depth)
        assertFalse(BodyProfile(200,80,mask(28)).gaps().any { it.safe })
        assertArrayEquals(mask(10),pixels)
        val transpose = IntArray(pixels.size) { pixels[it%80*200+it/80] }
        val v = BodyProfile(80,200,transpose)
        assertEquals(profile.gaps(),v.gaps())
        for (i in transpose.indices) assertEquals(i,v.index(i/80,i%80))
    }
}
