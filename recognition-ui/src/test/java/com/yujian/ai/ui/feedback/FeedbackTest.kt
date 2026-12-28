package com.yujian.ai.ui.feedback

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

@RunWith(Parameterized::class)
class FeedbackMappingTest(private val id: Int) {
    companion object {
        @JvmStatic @Parameterized.Parameters(name="dispatch {0}")
        fun cases() = (1..162).map { arrayOf(it) }
    }

    @Test fun routingAndEffects() {
        val item = FeedbackScenes.all[id-1]
        assertEquals(id,item.number)
        val inactive = id in setOf(44,90,114,115) || (id >= 157 && id != 160)
        val risk = Risk.values().singleOrNull { it.number == id }
        assertEquals(!inactive,item.available)
        assertEquals(id in 25..28,item.pageOnly)
        assertEquals(risk != null,item.type == "confirm")
        if (risk != null || item.pageOnly || inactive || item.type in setOf("consent","sheet")) {
            assertTrue(runCatching { FeedbackScenes.inline(id) }.isFailure)
        } else {
            assertEquals(item,FeedbackScenes.inline(id))
        }
        if (item.available) {
            assertEquals(item.key,FeedbackScenes[id].key)
            if (risk != null) assertTrue(item.primary != 0 && item.secondary != 0 && item.primary != item.secondary)
        }
    }
}

class FeedbackTest {
    @Test fun manifest() {
        val scenes = FeedbackScenes.all
        assertEquals(162,scenes.size)
        assertEquals(162,scenes.distinctBy { it.key }.size)
        assertEquals(11,scenes.distinctBy { it.group }.size)
        assertEquals(20,scenes.distinctBy { it.type }.size)
        assertEquals(listOf("noFish","blurPhoto","guess","low"), scenes.filter { it.pageOnly }.map { it.key })
        assertEquals(listOf(1,3,4,40,48,49,65,91,105),Risk.values().map { it.number })
    }

    @Test fun safetyWinsUntilExplicitDestructiveDecision() {
        for (risk in Risk.values()) for (action in listOf("back","scrim","safe","discard")) {
            val decision = Decision()
            var discarded = 0
            var stayed = 0
            decision.resolve(action=="discard",{discarded++},{stayed++})
            decision.resolve(true,{discarded++},{stayed++})
            decision.resolve(false,{discarded++},{stayed++})
            assertEquals(risk.name, if(action=="discard") 1 else 0,discarded)
            assertEquals(1, stayed+discarded)
        }
        assertEquals(Risk.Preview,FeedbackPolicy.mediaRisk(true,true))
        assertEquals(Risk.Photo,FeedbackPolicy.mediaRisk(false,false))
        assertEquals(Risk.Video,FeedbackPolicy.mediaRisk(false,true))
        assertEquals(Risk.FailedDraft,FeedbackPolicy.saveRisk(false,true))
        assertEquals(Risk.Retake,FeedbackPolicy.saveRisk(true,true))
        assertEquals(Risk.Draft,FeedbackPolicy.saveRisk(false,false))
    }

    @Test fun outcomesAndPriorities() {
        assertNull(FeedbackPolicy.save(false,false,false))
        assertEquals(2,FeedbackPolicy.save(false,false,true))
        assertEquals(5,FeedbackPolicy.save(false,true,true))
        assertEquals(7,FeedbackPolicy.save(true,true,true))
        assertEquals(54,FeedbackPolicy.importIssue(2,0))
        assertEquals(53,FeedbackPolicy.importIssue(3,2))
        assertNull(FeedbackPolicy.importIssue(3,3))
        assertFalse(FeedbackPolicy.canShow(50,51))
        assertTrue(FeedbackPolicy.canShow(51,50))
        assertTrue(FeedbackPolicy.canShow(null,66))
        assertEquals(3,FeedbackScenes[1].priority)
        for (id in listOf(157,158,159,161,162)) assertTrue(runCatching { FeedbackScenes[id] }.isFailure)
    }

    @Test fun realCandidateOrderAndFallback() {
        val rows = listOf("b" to "A"," " to "X","a" to "A","b" to "B","c" to "C","d" to "D")
        assertEquals(listOf(rows[0],rows[2],rows[4]),validChoices(rows) { it.first })
        assertTrue(validChoices(listOf("","  ")) { it }.isEmpty())
        assertEquals(listOf("b"),validChoices(listOf("b","b")) { it })
        assertFalse(FeedbackPolicy.canConfirm("",true,false))
        assertFalse(FeedbackPolicy.canConfirm("a",false,false))
        assertFalse(FeedbackPolicy.canConfirm("a",true,true))
        assertTrue(FeedbackPolicy.canConfirm("a",true,false))
    }

    @Test fun staleAttemptsAndRepeatedClicks() {
        val gate = AttemptGate("session:attempt:image:version:hash")
        val first = "session:attempt:image:version:hash"
        for (field in first.split(":")) assertFalse(gate.begin(first.replace(field,"other")))
        assertTrue(gate.begin(first))
        assertFalse(gate.begin(first))
        gate.release()
        assertTrue(gate.begin(first))
        gate.close()
        gate.release()
        assertFalse(gate.begin(first))
    }

    @Test fun issueNeverGuessesQuality() {
        assertEquals(25,Issue.resolve(true,false,false,true,false).scene)
        assertEquals(26,Issue.resolve(true,true,false,false,true).scene)
        assertEquals(24,Issue.resolve(true,false,true,true,false).scene)
        assertEquals(24,Issue.resolve(true,false,false,false,false).scene)
        assertEquals(20,Issue.resolve(false,true,false,true,false).scene)
        assertEquals(19,Issue.resolve(false,false,true,false,true).scene)
    }

    @Test fun allFrameBoundaries() {
        for ((sheet,replace,end) in listOf(Triple(false,false,730),Triple(true,false,888),Triple(true,true,572))) {
            val start = if (replace) 158 else if (sheet) 330 else 172
            for (ms in 0..end+1) {
                val t = PickClock(sheet,replace,ms)
                assertEquals(sheet && ms<158,t.showSheet)
                assertEquals(!replace && ms<start,t.showPending)
                assertEquals(ms<end,t.locked)
                assertEquals(start,t.nameStart)
                if (ms<=start) assertEquals(0f,t.progress(start,415),0f)
                if (ms>=start+415) assertEquals(1f,t.progress(start,415),0f)
                for (i in 0..6) {
                    val expected = if (replace) 1f else ((ms-start-45-i*32)/308f).coerceIn(0f,1f)
                    assertEquals(expected,t.row(i),0f)
                }
            }
            assertFalse(PickClock(sheet,replace,end).locked)
        }
    }
}
