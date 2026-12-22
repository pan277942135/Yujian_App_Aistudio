package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V3.2 R4 timeline contract tests.
 *
 * Pins the frozen R3.3 visual rhythm (`S → O = 6200ms`) defined in
 * 《Google AI Studio｜渔见 AI V3.2 R4 FINAL 完整执行合同》:
 * - K03 long-edge scan: 0..720ms
 * - K04 slow contour loop 1: 720..1720ms (1000ms)
 * - K05 fast contour loop 2: 1720..2220ms (500ms, strict 2-loop cap)
 * - Glint (鳞光): 2220..2420ms (peak 2290ms)
 * - K06 belly-pivot wave: 2300..3420ms (strict zero leak before 2300ms)
 * - K07/K08 bounce: 3420..3600..3860ms (1.0 -> safePeak<=1.06 -> 1.0)
 * - R = max(S+3860, classifierReady); parallel K09 shutter break + ink = 860ms (rScaledMs 0..360)
 * - G = first frame at full ink (planned S+4720); B08 celebration = 650ms + 180ms quiet tail = 960ms
 * - H = max(R+1820, G+960, resultPrepared) (planned S+5680)
 * - K11 handoff = real 520ms mapped once to 440ms authoring track (O planned S+6200)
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
    fun budget_is_6200ms_from_s_to_o() {
        val timeline = FishScanTimeline()
        assertEquals(3_860L, timeline.scanToBreakMs)
        assertEquals(1_820L, timeline.revealTotalMs)
        assertEquals(520L, timeline.resultTransitionMs)
        assertEquals(6_200L, timeline.sToOrderBudgetMs)
        assertEquals(310L, timeline.quietReadTailMs)
    }

    @Test
    fun mask_late_binding_moves_s_but_not_the_beats() {
        val late = FishScanRevealController()
        late.start(t0)
        late.onClassifierReady(t0 + 400L)
        late.onMaskReady(t0 + 1_500L)
        assertEquals(t0 + 1_500L, late.sAtMs)
        assertEquals(3_860L, late.rAtMs - late.sAtMs)
    }

    @Test
    fun nothing_is_drawn_and_no_scene_leaks_before_s() {
        val controller = started()
        val before = controller.frame(t0 + 100L)
        assertEquals(FishScanStage.PHOTO_STABLE, before.stage)
        assertEquals(0f, before.drawProgress, 0.0001f)
        assertEquals(0f, before.shutterBreak, 0.0001f)
        assertFalse(before.sceneVisible)
    }

    @Test
    fun k03_long_edge_scan_runs_0_to_720ms_then_stops() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin).drawProgress, 0.0001f)
        assertEquals(0.5f, c.frame(begin + 360L).drawProgress, 0.01f)
        assertEquals(1f, c.frame(begin + 720L).drawProgress, 0.0001f)
        assertEquals(1f, c.frame(begin + 1_200L).drawProgress, 0.0001f)
        assertEquals(FishScanStage.CONTOUR_DRAWING, c.frame(begin + 719L).stage)
        assertEquals(FishScanStage.WATER_LIGHT_ORBIT, c.frame(begin + 720L).stage)
    }

    @Test
    fun k04_k05_strict_two_loops_1000ms_slow_then_500ms_fast() {
        val c = started()
        val begin = s(c)
        assertEquals(0, c.frame(begin + 719L).orbitPass)
        val one = c.frame(begin + 1_220L)
        assertEquals(1, one.orbitPass)
        assertEquals(0.5f, one.orbitProgress, 0.01f)
        val loop1End = c.frame(begin + 1_719L)
        assertEquals(1, loop1End.orbitPass)
        assertEquals(1f, loop1End.orbitProgress, 0.01f)
        val two = c.frame(begin + 1_970L)
        assertEquals(2, two.orbitPass)
        assertEquals(1.5f, two.orbitProgress, 0.01f)
        assertEquals(1f, two.orbitFade, 0.001f)
        val fading = c.frame(begin + 2_200L)
        assertTrue(fading.orbitFade in 0.05f..0.95f)
        val end = c.frame(begin + 2_220L)
        assertEquals(2f, end.orbitProgress, 0.001f)
        assertEquals(0f, end.orbitFade, 0.001f)
        assertEquals(2f, c.frame(begin + 2_800L).orbitProgress, 0.001f)
    }

    @Test
    fun glint_peaks_at_2290_and_scene_is_strictly_hidden_before_2300ms() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin + 2_219L).glintAlpha, 0.0001f)
        assertTrue(c.frame(begin + 2_290L).glintAlpha > 0.99f)
        assertEquals(0f, c.frame(begin + 2_420L).glintAlpha, 0.0001f)

        assertFalse(c.frame(begin + 0L).sceneVisible)
        assertFalse(c.frame(begin + 2_299L).sceneVisible)
        assertEquals(0f, c.frame(begin + 2_299L).wave, 0.0001f)
        assertEquals(0f, c.frame(begin + 2_299L).waveGain, 0.0001f)
        assertTrue(c.frame(begin + 2_300L).sceneVisible)
    }

    @Test
    fun k06_wave_runs_2300_to_3420ms() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin + 2_300L).wave, 0.0001f)
        val mid = c.frame(begin + 2_860L)
        assertTrue(mid.wave in 0.49f..0.51f)
        assertTrue(mid.waveGain > 0.5f)
        assertTrue(mid.waveFront in 0.2f..0.4f)
        val done = c.frame(begin + 3_420L)
        assertEquals(1f, done.wave, 0.0001f)
        assertEquals(1f, done.waveFront, 0.0001f)
        assertEquals(0f, done.waveGain, 0.0001f)
    }

    @Test
    fun k07_k08_single_bounce_to_safe_peak_then_settles_at_3860ms() {
        val c = started()
        val begin = s(c)
        assertEquals(1f, c.frame(begin + 3_420L).fishScale, 0.0001f)
        assertEquals(1.06f, c.frame(begin + 3_600L).fishScale, 0.0005f)
        assertEquals(1f, c.frame(begin + 3_860L).fishScale, 0.0001f)
        assertEquals(1f, c.frame(begin + 4_500L).fishScale, 0.0001f)
        assertEquals(1f, c.frame(begin + 5_370L).fishScale, 0.0001f)

        var peak = 0f
        var peakAt = 0L
        var t = 3_420L
        while (t <= 3_860L) {
            val v = c.frame(begin + t).fishScale
            if (v > peak) {
                peak = v
                peakAt = t
            }
            t += 10L
        }
        assertEquals(1.06f, peak, 0.001f)
        assertTrue("peak must sit at 3600ms, was $peakAt", peakAt in 3_590L..3_610L)

        // Safe peak clamp when fish is close to viewport edge.
        c.setSafeScalePeak(1.032f)
        assertEquals(1.032f, c.frame(begin + 3_600L).fishScale, 0.0005f)
        c.setSafeScalePeak(1.25f)
        assertEquals(1.06f, c.safeScalePeak, 0.0001f)
        c.setSafeScalePeak(0.8f)
        assertEquals(1f, c.safeScalePeak, 0.0001f)
    }

    @Test
    fun k09_shutter_break_and_ink_run_in_parallel_over_860ms() {
        val c = started()
        val begin = s(c)
        assertEquals(begin + 3_860L, c.rAtMs)
        assertEquals(0f, c.frame(begin + 3_859L).shutterBreak, 0.0001f)
        assertEquals(0f, c.frame(begin + 3_859L).rScaledMs, 0.0001f)

        val mid = c.frame(begin + 4_290L)
        assertEquals(0.5f, mid.shutterBreak, 0.01f)
        assertEquals(0.5f, mid.ink, 0.01f)
        assertEquals(180f, mid.rScaledMs, 1f)
        assertTrue(mid.nameVisible)
        assertTrue(mid.shutterVisible)

        val end = c.frame(begin + 4_720L)
        assertEquals(1f, end.shutterBreak, 0.0001f)
        assertEquals(1f, end.ink, 0.0001f)
        assertEquals(360f, end.rScaledMs, 0.01f)
        assertFalse(end.shutterVisible)
        assertEquals(FishScanStage.INK_HOLD, end.stage)
    }

    @Test
    fun celebration_runs_650ms_leaving_310ms_quiet_read_before_handoff() {
        val c = started()
        val begin = s(c)
        assertEquals(0f, c.frame(begin + 4_719L).confetti, 0.0001f)
        val launch = c.frame(begin + 4_720L)
        assertEquals(0f, launch.gElapsedMs, 0.01f)
        assertTrue(launch.confetti in 0f..0.01f)
        val active = c.frame(begin + 5_100L)
        assertTrue(active.confetti in 0.4f..0.8f)
        // B08: pieces must still be emitted at G+550ms under the 650ms window.
        val lateActive = c.frame(begin + 5_270L)
        assertTrue(lateActive.confetti > 0f)
        val quietStart = c.frame(begin + 5_370L)
        assertEquals(0f, quietStart.confetti, 0.0001f)
        assertEquals(FishScanStage.INK_HOLD, quietStart.stage)
        val quietEnd = c.frame(begin + 5_679L)
        assertEquals(0f, quietEnd.confetti, 0.0001f)
    }

    @Test
    fun hold_and_520ms_handoff_respect_960ms_hold_and_440ms_track_mapping() {
        val c = started()
        val begin = s(c)
        c.onNameFullyDrawn(begin + 4_720L)
        c.onResultPrepared(begin + 4_720L)
        assertEquals(begin + 5_680L, c.hAtMs)

        val mid = c.frame(begin + 5_940L)
        assertEquals(0.5f, mid.transition, 0.01f)
        assertEquals(220f, mid.h440Ms, 1f)
        assertEquals(FishScanStage.RESULT_TRANSITION, mid.stage)

        val done = c.frame(begin + 6_200L)
        assertEquals(1f, done.transition, 0.0001f)
        assertEquals(440f, done.h440Ms, 0.01f)
        assertFalse(done.nameVisible)
        assertEquals(FishScanStage.RESULT_READY, done.stage)
    }

    @Test
    fun late_classifier_freezes_at_settled_frame_and_never_replays() {
        val c = FishScanRevealController()
        c.start(t0)
        c.onMaskReady(t0 + 200L)
        val begin = c.sAtMs
        c.onClassifierReady(begin + 5_200L)
        assertEquals(begin + 5_200L, c.rAtMs)
        assertEquals(1f, c.frame(begin + 4_200L).fishScale, 0.0001f)
        assertEquals(0f, c.frame(begin + 4_200L).shutterBreak, 0.0001f)
    }

    @Test
    fun render_scale_slows_render_and_schedule_together() {
        val real = started()
        val slow = FishScanRevealController(renderTimeScale = 0.5f)
        slow.start(t0)
        slow.onMaskReady(t0 + 200L)
        slow.onClassifierReady(t0 + 900L)
        assertEquals(t0 + 240L, slow.sAtMs)
        assertEquals(slow.sAtMs + 7_720L, slow.rAtMs)
        val realFrame = real.frame(real.sAtMs + 1_220L)
        val slowFrame = slow.frame(slow.sAtMs + 2_440L)
        assertEquals(realFrame.orbitProgress, slowFrame.orbitProgress, 0.01f)
        assertEquals(1f, slow.frame(slow.sAtMs + 8_000L).fishScale, 0.0001f)
    }
}
