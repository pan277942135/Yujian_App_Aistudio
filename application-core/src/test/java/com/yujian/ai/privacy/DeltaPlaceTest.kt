package com.yujian.ai.privacy

import org.junit.Assert.*
import org.junit.Test

class DeltaPlaceTest {
    @Test fun explicitEmptyWinsOverHistoricalFallback() {
        assertNull(DeltaPlace.display(true,null,"old"))
        assertNull(DeltaPlace.display(true,"","old"))
        assertEquals("old",DeltaPlace.display(false,null,"old"))
        assertEquals("fresh",DeltaPlace.display(true,"fresh","old"))
    }
    @Test fun unicodeAndOfflineManual() {
        assertFalse(DeltaPlace.valid("  "))
        assertEquals("东 湖",DeltaPlace.clean(" 东\n湖 "))
        assertTrue(DeltaPlace.valid("𩸽".repeat(39)))
        assertTrue(DeltaPlace.valid("𩸽".repeat(40)))
        assertFalse(DeltaPlace.valid("𩸽".repeat(41)))
    }
    @Test fun singleRequestMonotonicClock() {
        val fixes = listOf(999L,1000L,1090L,1101L)
        assertEquals(listOf(1000L,1090L),fixes.filter { DeltaPlace.fresh(1000L,it,1100L) })
        assertFalse(DeltaPlace.fresh(1100L,1090L,1110L))
    }
    @Test fun legacyEnvelopeIsNotBusinessConfirmation() {
        // Characterization only. The two wire responses are indistinguishable after
        // the legacy unwrap, so neither a migration nor a retry may rely on this as proof.
        val repo = com.yujian.ai.catches.CatchRepository("https://example.invalid")
        val unwrap = repo.javaClass.getDeclaredMethod("unwrapEnvelope", org.json.JSONObject::class.java)
        unwrap.isAccessible = true
        fun decode(code: Int) = unwrap.invoke(repo, org.json.JSONObject().put("code",code)
            .put("data",org.json.JSONObject().put("id","fixture"))) as org.json.JSONObject
        assertEquals(decode(0).getString("id"),decode(409).getString("id"))
        val flat = org.json.JSONObject().put("id","old")
        assertSame(flat,unwrap.invoke(repo,flat))
        val empty = org.json.JSONObject().put("code",409).put("data",org.json.JSONObject.NULL)
        assertFalse((unwrap.invoke(repo,empty) as org.json.JSONObject).has("id"))
    }
}
