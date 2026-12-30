package com.yujian.ai.catches

import org.junit.Assert.*
import org.junit.Test

class ManualCatchIdentityTest {
    @Test fun manualLabelsNeverCreateAStandardSpecies() {
        val row = RemoteCatch("id","source","manual_unknown","未定鱼种",.7f,"v","now","now")
        for (name in listOf("未定鱼种","手动记录","当地名称","草鱼")) {
            assertNull(row.copy(speciesName=name).confirmedSpecies)
        }
        assertEquals("old_id",row.copy(speciesId="old_id").confirmedSpecies)
    }
}
