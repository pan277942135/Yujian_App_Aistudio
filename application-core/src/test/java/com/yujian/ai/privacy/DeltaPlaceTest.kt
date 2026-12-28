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
        fun decode(code: Int, data: Any) = com.yujian.ai.auth.checkedPayload(
            org.json.JSONObject().put("code", code).put("data", data))
        val actual = org.json.JSONObject().put("id", "fixture")
        assertSame(actual, decode(0, actual))
        assertSame(actual, com.yujian.ai.auth.checkedPayload(actual))
        for (body in listOf(actual, org.json.JSONObject.NULL, org.json.JSONArray())) {
            val rejected = runCatching { decode(409, body) }.exceptionOrNull()
            assertTrue(rejected is com.yujian.ai.auth.ApiException)
            assertEquals("409", (rejected as com.yujian.ai.auth.ApiException).businessCode)
        }
    }
}
