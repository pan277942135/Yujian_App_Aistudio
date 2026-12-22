package com.yujian.ai.catches

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*

class CatchFeedbackTest {
    private val row=RemoteCatch("id","photo","pike","fish",.8f,"model",
        "2025-01-02T12:00:00Z","2025-01-02T12:00:00Z",clientRecordId="one")

    @Test fun repeatedGesturesCannotCrossDestinations() {
        var busy=false
        val accepted=mutableListOf<String>()
        for (destination in listOf("home","detail","home")) {
            if (canSubmitCatch(busy,false,false)) { busy=true; accepted+=destination }
        }
        assertEquals(listOf("home"),accepted)
        assertFalse(canSubmitCatch(false,false,true))
        assertFalse(canSubmitCatch(false,true,false))
        assertTrue(canSubmitCatch(false,false,false))
    }

    @Test fun unknownResponseQueriesOnceButNeverReposts() = runBlocking {
        var writes=0
        var lookups=0
        suspend fun failed(found:Boolean,definite:Boolean) = confirmCatchWrite(
            submit={writes++;throw IOException("transport")},
            rejected={definite},
            recover={lookups++;if(found) row else null})
        assertEquals(row,failed(true,false))
        assertTrue(runCatching {failed(false,false)}.isFailure)
        assertTrue(runCatching {failed(true,true)}.isFailure)
        assertEquals(3,writes)
        assertEquals(2,lookups)
    }

    @Test fun stableIdentityPendingAndLocalDayAcrossMigration() {
        val hits=archiveStatistics(listOf(row,row.copy(id="migrated"),
            row.copy(id="2",clientRecordId="two",speciesId="pending"),
            row.copy(id="3",clientRecordId="three",capturedAt="2025-01-04T12:00:00Z"),
            row.copy(id="4",clientRecordId="four",speciesId="carp")))
        assertEquals(4,hits.totalCatches)
        assertEquals(2,hits.speciesCount)
        assertEquals(2,hits.recordDays)
        assertEquals(2,hits.topSpecies.first().count)
    }
}
