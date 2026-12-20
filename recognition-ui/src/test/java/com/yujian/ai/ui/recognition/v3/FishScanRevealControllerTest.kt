package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V3.2 timeline contract tests.
 *
 * These pin the frozen 04 beat sheet of 《DB｜渔见 AI V3.2 R2》 — the exact offsets a later edit would
 * otherwise "tune" by accident: one outline in 360ms, two separate water-light rounds, the retreat
 * window, exactly one 106% bounce, the 300ms shutter break, the 60ms ink fill, the 800ms readable
 * hold and the 3280ms S→O budget.
 */
class FishScanRevealControllerTest {

    private val t0 = 1_000L

    private fun started(): FishScanRevealController {
        val controller = FishScanRevealController()
        controller.start(t0)
        controller.onMaskReady(t0 + 200L)
        controller.onClassifierReady(t0 + 900L)
        return controller
    }

    private fun s(c: FishScanRevealController) = c.sAtMs

    @Test
    fun budget_is_3280ms_from_s_to_o() {
        val timeline = FishScanTimeline()
        assertEquals(1_680L, timeline.scanToBreakMs)
        assertEquals(1_160L, timeline.revealTotalMs)
        assertEquals(440L, timeline.resultTransitionMs)
        assertEquals(3_280L, timeline.sToOrderBudgetMs)
    }

    @Test
    fun mask_late_binding_moves_s_but_not_the_beats() {
        val late = FishScanRevealController()
        late.start(t0)
        late.onClassifierReady(t0 + 400L)
        late.onMaskReady(t0 + 1_500L)
        assertEquals(t0 + 1_500L, late.sAtMs)
        assertEquals(1_680L, late.rAtMs - late.sAtMs)
    }

    @Test
    fun nothing_is_drawn_before_s() {
        val controller = started()
        val before = controller.frame(t0 + 100L)
        assertEquals(FishScanStage.PHOTO_STABLE, before.stage)
        assertEquals(0f, before.drawProgress, 0.0001f)
        assertEquals(0f, before.shutterBreak, 0.0001f)
    }

    @Test
    fun k03_draws_one_ring_in_360ms_and_then_stops() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin).drawProgress, 0.0001f)
        assertEquals(0.5f, c.frame(begin + 180L).drawProgress, 0.02f)
        assertEquals(1f, c.frame(begin + 360L).drawProgress, 0.0001f)
        assertEquals(1f, c.frame(begin + 700L).drawProgress, 0.0001f)
        assertEquals(FishScanStage.CONTOUR_DRAWING, c.frame(begin + 179L).stage)
        assertEquals(FishScanStage.WATER_LIGHT_ORBIT, c.frame(begin + 400L).stage)
    }

    @Test
    fun k04_k05_two_rounds_never_restart_the_first() {
        val c = started()
        val begin = s(c)
        val one = c.frame(begin + 540L)
        assertEquals(1, one.orbitPass)
        assertEquals(0.5f, one.orbitProgress, 0.03f)
        val gap = c.frame(begin + 739L)
        assertEquals(1, gap.orbitPass)
        assertEquals(1f, gap.orbitProgress, 0.01f)
        val two = c.frame(begin + 930L)
        assertEquals(2, two.orbitPass)
        assertEquals(1.5f, two.orbitProgress, 0.03f)
        val end = c.frame(begin + 1_120L)
        assertEquals(2f, end.orbitProgress, 0.001f)
        assertEquals(2f, c.frame(begin + 1_400L).orbitProgress, 0.001f)
    }

    @Test
    fun k06_retreat_opens_at_960_and_is_whole_at_1240() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin + 959L).wave, 0.0001f)
        assertTrue(c.frame(begin + 1_100L).wave in 0.1f..0.9f)
        assertEquals(1f, c.frame(begin + 1_240L).wave, 0.0001f)
        assertEquals(1f, c.frame(begin + 1_600L).wave, 0.0001f)
    }

    @Test
    fun k07_k08_exactly_one_bounce_to_106_then_back_to_100() {
        val c = started()
        val begin = s(c)
        assertEquals(1f, c.frame(begin + 1_240L).fishScale, 0.0001f)
        assertEquals(1.06f, c.frame(begin + 1_400L).fishScale, 0.0005f)
        assertEquals(1f, c.frame(begin + 1_680L).fishScale, 0.0001f)
        // And it never rises again: the second half of the reveal is flat.
        assertEquals(1f, c.frame(begin + 2_000L).fishScale, 0.0001f)
        assertEquals(1f, c.frame(begin + 2_800L).fishScale, 0.0001f)
        var peak = 0f
        var peakAt = 0L
        var t = 1_240L
        while (t <= 1_700L) {
            val v = c.frame(begin + t).fishScale
            if (v > peak) {
                peak = v
                peakAt = t
            }
            t += 10L
        }
        assertEquals(1.06f, peak, 0.0015f)
        assertTrue("peak must sit at 1400ms, was $peakAt", peakAt in 1_390L..1_420L)
    }

    @Test
    fun k09_shutter_break_is_300ms_and_really_disappears() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin + 1_679L).shutterBreak, 0.0001f)
        assertEquals(0.5f, c.frame(begin + 1_830L).shutterBreak, 0.03f)
        assertEquals(1f, c.frame(begin + 1_980L).shutterBreak, 0.0001f)
        assertTrue(c.frame(begin + 1_980L).shutterVisible.not())
        // The idle shutter keeps running while inference is pending (K02).
        assertTrue(c.frame(t0 + 300L).shutterPhase in 0f..1f)
    }

    @Test
    fun k10_ink_completes_at_2040_and_holds_800ms() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin + 1_979L).ink, 0.0001f)
        val mid = c.frame(begin + 2_010L).ink
        assertTrue("ink must be mid-flight at 2010ms, was $mid", mid in 0.05f..0.95f)
        assertEquals(1f, c.frame(begin + 2_040L).ink, 0.0001f)
        assertEquals(FishScanStage.INK_HOLD, c.frame(begin + 2_600L).stage)
    }

    @Test
    fun confetti_fires_once_and_is_gone_before_handoff() {
        val c = started()
        val begin = s(c)
        // V1.1 §6.1: G is the frame where the ink completes (S+2040 here), the pieces launch at
        // G+0 and the last of 120 leaves by G+750 — still clear before H at S+2840.
        assertEquals(0f, c.frame(begin + 2_030L).confetti, 0.0001f)
        // The burst anchors on the first rendered frame at or after ink-complete (S+2040 here).
        assertTrue(c.frame(begin + 2_040L).confetti in 0f..1f)
        assertTrue(c.frame(begin + 2_500L).confetti in 0f..1f)
        assertEquals(0f, c.frame(begin + 2_790L).confetti, 0.0001f)
    }

    @Test
    fun hold_and_handoff_respect_the_800ms_readable_rule() {
        val c = started()
        val begin = s(c)
        c.onNameFullyDrawn(begin + 2_040L)
        c.onResultPrepared(begin + 2_040L)
        // R + 1160 == ink done + 800 == 2840; the readable hold is real, not decorative.
        assertEquals(begin + 2_840L, c.hAtMs)
        assertEquals(1f, c.frame(begin + 3_280L).transition, 0.0001f)
        assertTrue(c.frame(begin + 3_000L).transition > 0f)
    }

    @Test
    fun a_late_classifier_freezes_at_the_settle_frame_and_never_replays() {
        val c = FishScanRevealController()
        c.start(t0)
        c.onMaskReady(t0 + 200L)
        val begin = c.sAtMs
        // Classifier arrives long after the bounce: the picture holds at 106% -> 100%, no replay.
        c.onClassifierReady(begin + 3_000L)
        assertEquals(begin + 3_000L, c.rAtMs)
        assertEquals(1f, c.frame(begin + 1_900L).fishScale, 0.0001f)
        assertEquals(0f, c.frame(begin + 1_900L).shutterBreak, 0.0001f)
    }

    @Test
    fun render_scale_slows_render_and_schedule_together() {
        val real = started()
        val slow = FishScanRevealController(renderTimeScale = 0.1f)
        slow.start(t0)
        slow.onMaskReady(t0 + 200L)
        slow.onClassifierReady(t0 + 900L)
        // 0.1x: the 120ms photo hold becomes 1200ms of wall clock, so S lands later than on a real run.
        assertEquals(t0 + 1_200L, slow.sAtMs)
        // The 1680ms S→R beat must also stretch to 16800ms of wall clock: no early shutter tear.
        assertEquals(slow.sAtMs + 16_800L, slow.rAtMs)
        // 540ms of wall time on the slow run is the same 54ms of render time as 54ms on a real run.
        val realEarly = real.frame(real.sAtMs + 54L)
        val slowLate = slow.frame(slow.sAtMs + 540L)
        assertEquals(realEarly.orbitProgress, slowLate.orbitProgress, 0.02f)
        assertEquals(1f, slow.frame(slow.sAtMs + 24_000L).fishScale, 0.0001f)
    }
}
