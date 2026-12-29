package com.yujian.ai.ui.recognition.v3

import java.util.BitSet
import org.junit.Assert.*
import org.junit.Test

class WaveIsolationTest {
    @Test fun noRemovalPreservesFrozenPhotoAndOriginalWaterSampling() {
        assertNull(WaveIsolation.project(BitSet(),4,4,20,20,2f,2f,12f,12f))
        assertEquals(8,WaveIsolation.source(null,2,8))
    }

    @Test fun clippedRunAndSubpixelFilamentRetireAtTheirProjectedLocation() {
        val bits=BitSet().apply { set(4*100+59);set(8*100+96,9*100+3) }
        val original=bits.clone()
        val cells=requireNotNull(WaveIsolation.project(bits,100,10,24,30,-2f,3f,18f,23f))
        assertTrue(cells[12*24+9])
        assertTrue(cells[20*24+17])
        assertFalse(cells[21*24+9])
        assertFalse(cells[0])
        assertEquals(original,bits)
    }

    @Test fun displacedSamplingCannotImportOrExportExcludedPhotoPixels() {
        val cells=booleanArrayOf(false,true,false,false)
        assertEquals(1,WaveIsolation.source(cells,1,0))
        assertEquals(0,WaveIsolation.source(cells,0,1))
        assertEquals(3,WaveIsolation.source(cells,2,3))
    }
}
