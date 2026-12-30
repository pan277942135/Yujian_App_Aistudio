package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.*
import org.junit.Test

class RealmAssetTest {
    @Test fun independentMotionBaseSurvivesLockBeforeEnhancement() {
        // F3/F4 both produced an independently isolated fish, priority 4, with no completed edit.
        assertTrue(RealmEligibility(verified=true,complete=false,archiveAllowed=true).display)
        assertTrue(RealmEligibility(verified=true,complete=false,archiveAllowed=false).display)
        assertFalse(RealmEligibility(verified=false,complete=true,archiveAllowed=true).display)
    }

    @Test fun nativeFenceAndComponentsAreIndependentOfAppearance() {
        val fence = java.util.BitSet().apply { set(0) }
        val pixels = IntArray(32) { if (it % 8 in 1..5) 0xff336699.toInt() else 0 }
        fun read() = RealmBase.inspectRows(8,4,fence) { y,row -> pixels.copyInto(row,0,y*8,y*8+8) }
        val digest = read()
        assertArrayEquals(digest,read())
        pixels[0] = 0x01010101
        assertTrue(runCatching { read() }.isFailure)
        pixels[0] = 0
        pixels[7] = -1
        assertTrue(runCatching { read() }.isFailure)
        pixels.fill(0)
        assertTrue(runCatching { read() }.isFailure)
        pixels[3] = 0x00012345
        assertTrue(runCatching { read() }.isFailure)
    }

    @Test fun uncertainPoseNeverAcquiresAHeadingFromAColdRead() {
        val axis = androidx.compose.ui.geometry.Offset(1f,0f)
        val base = RealmBase(axis,null,null,"AMBIGUOUS",java.util.BitSet().apply { set(110) },ByteArray(32))
        val copy = RealmBase.decode(base.encode())
        assertArrayEquals(base.encode(),copy.encode())
        assertNull(copy.head)
        assertNull(copy.turn)
        assertEquals(axis,copy.line)
        assertTrue(runCatching { RealmBase.decode(base.encode().copyOf(8)) }.isFailure)
        val values = (10..80).map { RealmDrift.bend(it/30f,.9f,false) }
        assertTrue(values.min() < -.55f && values.max() > .55f)
        assertEquals(RealmDrift.bend(1f,.9f,false),RealmDrift.bend(1f,-.9f,false))
        assertNotEquals(RealmDrift.bend(1f,.9f,false),RealmDrift.bend(1f,0f,false))
    }

    @Test fun deletionRevokesPendingAndDelayedWriter() {
        val directory = java.nio.file.Files.createTempDirectory("asset").toFile()
        val key = ScanOwner("s","attempt","image","a".repeat(64),2L)
        val shape = androidx.compose.ui.geometry.Rect(15f,205f,365f,388f)
        val spec = RealmSpec(key,"e".repeat(64),"shallows",1,"b".repeat(64),420f,935f,
            androidx.compose.ui.geometry.Rect(30f,20f,870f,1890f),androidx.compose.ui.geometry.Rect(0f,0f,420f,560f),
            840,1120,androidx.compose.ui.geometry.Rect(30f,410f,730f,776f),shape,androidx.compose.ui.geometry.Offset(120f,300f),1)
        fun write(owner:String) = RealmArchive(directory).prepare(owner,"client",key,spec,byteArrayOf(8))
        try {
            write("one")
            val db=RealmArchive(directory)
            assertNull(db.resolve("two","same","client","media"))
            assertNotNull(db.resolve("one","same","client","media"))
            assertTrue(runCatching { db.resolve("one","same","changed","media") }.isFailure)
            assertTrue(runCatching { db.resolve("one","same","client","wrong") }.isFailure)
            db.remove("one","same","client")
            assertTrue(runCatching { write("one") }.isFailure)
            assertNull(db.resolve("one","same","client","media"))
            write("two")
            assertNotNull(db.resolve("two","same","client","media"))
        } finally { directory.deleteRecursively() }
    }
}
