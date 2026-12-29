package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Geometry/cadence only. No receipt is issued or substituted here. */
class PerimeterCadenceTest {
    private fun heads(times: List<Int>): List<Float> {
        val cadence = PerimeterCadence()
        return times.map {
            val ms = it.toFloat()
            val head = cadence.sample(ms)
            val trace = R13.Trace(ms, head)
            if (trace.coverage > 0 && trace.fade > .01f) cadence.drawn(ms, trace.head)
            trace.head
        }
    }

    @Test fun coarseFramesShowTheEndOfEachLapBeforeItDisappears() {
        val times = listOf(774, 870, 1150, 1262, 1388, 1605, 1784, 1880, 1986, 2084, 2186)
        val head = heads(times)
        for (lap in listOf(head.take(6), head.drop(6))) {
            assertTrue(lap.zipWithNext().all { (a,b) -> a <= b })
            assertTrue(lap.first() in .01f.. .35f)
            assertTrue(lap.any { it in .36f.. .79f })
            assertTrue("The last stroke only reached "+lap.last(), lap.last() >= .95f)
        }
        assertEquals(0f, R13.Trace(2220f).fade, 0f)
    }

    @Test fun irregularIntervalsStillRenderBothClosingStrokes() {
        // A 348 ms gap followed by only three distinct presentations of the warm lap.
        val rows = heads(listOf(751, 894, 1225, 1389, 1737, 2044, 2190))
        assertTrue(rows[3] >= .95f)
        assertTrue(rows[4] in .01f.. .35f)
        assertTrue(rows[5] in .36f.. .79f)
        assertTrue(rows[6] >= .95f)
    }

    @Test fun secondLapSurvivesTheFinalGapObservedOnTheThirdCatch() {
        // FULL_01 D3. The next frame was already outside the visible lap.
        val visible = heads(listOf(1743, 1873, 1961, 2006, 2084, 2118))
        assertTrue(visible.first() in .002f.. .35f)
        assertTrue(visible.any { it > .35f && it < .8f })
        assertTrue(visible.zipWithNext().all { (a,b) -> a <= b })
        assertTrue("last visible head was ${visible.last()}", visible.last() >= .95f)
    }

    @Test fun slowDisplayDoesNotJumpFromEarlyArcDirectlyToPeak() {
        val lap = heads(listOf(1633, 1809, 1891, 2050, 2104)).drop(1)
        assertTrue(lap[1] <= .35f)
        assertTrue(lap[2] > .35f && lap[2] < .8f)
        assertTrue(lap[3] >= .95f)
    }

    @Test fun shortBurstBeforeLastVisibleDrawDoesNotEraseSlowCadence() {
        // R205 FULL_01_CONT_R205_R2 D3. At 2100 the tip stopped at .877.
        val lap = heads(listOf(1665, 1752, 1873, 1991, 2051, 2100)).drop(1)
        assertTrue(lap.first() in .002f.. .35f)
        assertTrue(lap.any { it > .35f && it < .8f })
        assertTrue(lap.zipWithNext().all { (a,b) -> a <= b })
        assertTrue(lap.last() >= .95f)
        assertEquals(0f, R13.Trace(2220f).fade, 0f)
    }

    @Test fun smoothPlaybackStillUsesTheAuthoredLinearHeadAndFade() {
        for (hz in listOf(60, 90, 120)) {
            val ms = (0..(hz * 2)).map { 720 + it * 1000 / hz }.takeWhile { it < 2220 }
            val motion = heads(ms)
            ms.forEachIndexed { i, t -> assertEquals(R13.Trace(t.toFloat()).head, motion[i], .00001f) }
        }
    }

    @Test fun redrawsAreIdempotentAndUndrawnSamplesDoNotChangeThePath() {
        val cadence = PerimeterCadence()
        cadence.sample(900f)
        cadence.sample(1100f)
        val head = cadence.sample(1520f)
        assertTrue(head <= 1f / 3f)
        cadence.drawn(1520f, head)
        assertEquals(head, cadence.sample(1520f), 0f)
        assertTrue(cadence.sample(1740f) < head)
    }

    @Test fun viewportRebuildResumesTheSameAttemptAtTheLastDrawnPhase() {
        val timeline = CrystalTimeline(0L)
        val portrait = timeline.perimeter
        for (ms in listOf(800f, 1120f, 1420f, 1690f)) {
            portrait.drawn(ms, portrait.sample(ms))
        }
        val before = portrait.sample(1690f)
        assertEquals(.9988f, before, .0001f)
        // A re-created overlay sees the attempt timeline even if the old plate was discarded.
        val landscape = timeline.perimeter
        assertEquals(before, landscape.sample(1690f), 0f)
        assertTrue(landscape.sample(1700f) >= before)
        assertTrue(landscape.sample(1740f) < 1f / 3f)
        assertEquals(1f / 3f, CrystalTimeline(0L).perimeter.sample(1690f), 0f)
    }

    @Test fun oneVeryLateDrawCannotStandInForAnEntireLap() {
        val few = heads(listOf(950, 1830))
        assertEquals(2, few.size)
        assertFalse(few.any { it >= .95f })
    }
}
