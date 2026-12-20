package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * V3.1 02.1/02.2 contract assertions on a fake clock.
 * Times are absolute: T0=0, mask ready at 1500ms (soft-render emulator case), classifier at 4400ms.
 */
class FishScanRevealControllerTest {

    private fun controllerWithMaskAt(maskReadyMs: Long): FishScanRevealController {
        val controller = FishScanRevealController()
        controller.start(0L)
        controller.onMaskReady(maskReadyMs)
        return controller
    }

    @Test
    fun `S is the later of T0 plus 120 and the real mask`() {
        val quick = controllerWithMaskAt(900L)
        assertEquals(900L, quick.sAtMs) // mask at 900 → scan immediately, no extra 200+120

        val slow = controllerWithMaskAt(1_500L)
        assertEquals(1_500L, slow.sAtMs)
        assertEquals(0L, slow.frame(1_500L).sElapsedMs)
        assertEquals(100L, slow.frame(1_600L).sElapsedMs)
    }

    @Test
    fun `S never precedes T0 plus photo stable minimum`() {
        val controller = controllerWithMaskAt(60L)
        assertEquals(120L, controller.sAtMs)
    }

    @Test
    fun `scan sweep ends at 440ms and is exactly zero after`() {
        val controller = controllerWithMaskAt(0L)
        val s = controller.sAtMs
        assertEquals(0f, controller.frame(s).sweepGain, 0.0001f)
        assertTrue(controller.frame(s + 220L).sweepGain > 0.85f)
        val atEnd = controller.frame(s + 440L)
        assertEquals(0f, atEnd.sweepGain, 0.0001f)
        assertEquals(1f, atEnd.sweepPosition, 0.001f)
        assertEquals(0f, controller.frame(s + 1_100L).sweepGain, 0.0001f)
    }

    @Test
    fun `dissolve overlaps the sweep by exactly 140ms`() {
        val controller = controllerWithMaskAt(0L)
        val s = controller.sAtMs
        assertEquals(0f, controller.frame(s + 299L).dissolve, 0.0001f)
        assertTrue(controller.frame(s + 301L).dissolve > 0f)
        assertEquals(1f, controller.frame(s + 1_100L).dissolve, 0.001f)
        // Sweep still produces gain at 300ms (440-300 = 140ms of overlap).
        assertTrue(controller.frame(s + 301L).sweepGain > 0f)
        assertTrue(controller.frame(s + 439L).sweepGain > 0f)
    }

    @Test
    fun `particles ramp 400-540, peak 540-720, vanish at 1100`() {
        val controller = controllerWithMaskAt(0L)
        val s = controller.sAtMs
        assertEquals(0f, controller.frame(s + 399L).particleAmount, 0.0001f)
        val ramp = controller.frame(s + 470L).particleAmount
        assertTrue(ramp in 0.05f..0.95f)
        assertEquals(1f, controller.frame(s + 600L).particleAmount, 0.0001f)
        assertTrue(controller.frame(s + 900L).particleAmount in 0.05f..0.95f)
        assertEquals(0f, controller.frame(s + 1_100L).particleAmount, 0.0001f)
        assertEquals(1f, controller.frame(s + 1_100L).particleScatter, 0.001f)
    }

    @Test
    fun `clean hold 1240 then one bounce 1045 peak at 1400 and back at 1680`() {
        val controller = controllerWithMaskAt(0L)
        val s = controller.sAtMs
        assertEquals(1f, controller.frame(s + 1_239L).fishScale, 0.0001f)
        assertEquals(1.045f, controller.frame(s + 1_400L).fishScale, 0.0005f)
        assertEquals(1f, controller.frame(s + 1_680L).fishScale, 0.0001f)
        // Never a second overshoot.
        assertEquals(1f, controller.frame(s + 1_800L).fishScale, 0.0001f)
        assertEquals(1f, controller.frame(s + 3_000L).fishScale, 0.0001f)
        // Particles are already zero during the clean hold.
        assertEquals(0f, controller.frame(s + 1_240L).particleAmount, 0.0001f)
    }

    @Test
    fun `R never precedes bounce end and the trusted classifier`() {
        val controller = controllerWithMaskAt(0L)
        controller.onClassifierReady(4_400L)
        assertEquals(4_400L, controller.rAtMs)
        assertTrue(controller.rAtMs >= controller.sAtMs + 1_680L)

        val fast = controllerWithMaskAt(0L)
        fast.onClassifierReady(300L)
        assertEquals(fast.sAtMs + 1_680L, fast.rAtMs)
    }

    @Test
    fun `reveal is 120 warmup plus 240 entrance plus at least 800 name hold`() {
        val controller = controllerWithMaskAt(0L)
        controller.onClassifierReady(0L)
        val r = controller.rAtMs
        assertEquals(0f, controller.frame(r).nameAlpha, 0.0001f)
        assertEquals(0f, controller.frame(r + 119L).nameAlpha, 0.0001f)
        assertTrue(controller.frame(r + 240L).nameAlpha > 0f)
        assertEquals(1f, controller.frame(r + 360L).nameAlpha, 0.001f)
        assertTrue(controller.frame(r + 360L).nameVisible)
        assertTrue(controller.frame(r + 1_159L).nameVisible)
        controller.onNameFullyDrawn(r + 360L)
        controller.onResultPrepared(0L)
        assertEquals(r + 1_160L, controller.hAtMs) // 360+800 == 1160 exactly
        assertEquals(1_160L, controller.timeline.revealTotalMs)
    }

    @Test
    fun `late name frame extends H so the name really stays 800ms`() {
        val controller = controllerWithMaskAt(0L)
        controller.onClassifierReady(0L)
        val r = controller.rAtMs
        controller.onNameFullyDrawn(r + 900L)
        controller.onResultPrepared(0L)
        assertEquals(r + 900L + 800L, controller.hAtMs)
    }

    @Test
    fun `H waits for prepared Result and O ends the Attempt`() {
        val controller = controllerWithMaskAt(0L)
        controller.onClassifierReady(0L)
        controller.onNameFullyDrawn(controller.rAtMs + 360L)
        assertTrue(controller.hAtMs < 0L)
        controller.onResultPrepared(controller.rAtMs + 5_000L)
        assertEquals(controller.rAtMs + 5_000L, controller.hAtMs)
        val h = controller.hAtMs
        assertTrue(controller.frame(h + 439L).transition < 1f)
        assertEquals(1f, controller.frame(h + 440L).transition, 0.001f)
        assertFalse(controller.isTerminal())
        controller.onResultOperable(h + 452L)
        assertTrue(controller.isTerminal())
    }

    @Test
    fun `no-second-owner zero-wait envelope is 3280ms`() {
        val controller = controllerWithMaskAt(0L)
        controller.onClassifierReady(1_000L)
        controller.onNameFullyDrawn(controller.rAtMs + 360L)
        controller.onResultPrepared(0L)
        val h = controller.hAtMs
        assertEquals(3_280L, h + 440L - controller.sAtMs)
        assertEquals(3_280L, controller.timeline.sToOrderBudgetMs)
    }

    @Test
    fun `late classifier freezes at scale one and does not replay`() {
        val controller = controllerWithMaskAt(0L)
        val s = controller.sAtMs
        // 10 seconds pass with no classifier: picture is frozen, no scan, no particles, no bounce.
        var now = s + 1_680L
        repeat(200) {
            now += 50L
            val frame = controller.frame(now)
            assertEquals(1f, frame.fishScale, 0.0001f)
            assertEquals(0f, frame.sweepGain, 0.0001f)
            assertEquals(0f, frame.particleAmount, 0.0001f)
            assertEquals(1f, frame.dissolve, 0.001f)
            assertEquals(0f, frame.nameAlpha, 0.0001f)
        }
        controller.onClassifierReady(now)
        // Reveal starts immediately, scale stays 1.0 (never replays the bounce).
        assertEquals(now, controller.rAtMs)
        assertEquals(1f, controller.frame(now + 100L).fishScale, 0.0001f)
        assertTrue(controller.frame(now + 400L).nameAlpha > 0.9f)
    }

    @Test
    fun `unstarted controller reports capture ready and never scans`() {
        val controller = FishScanRevealController()
        assertEquals(FishScanStage.CAPTURE_READY, controller.frame(1_000L).stage)
        assertNull(controller.frame(1_000L).sElapsedMs)
        controller.start(10L)
        controller.onMaskReady(20L)
        assertNotNull(controller.frame(1_000L).sElapsedMs)
        assertEquals(FishScanStage.FISH_SCANNING, controller.frame(130L).stage)
    }

    @Test
    fun `stage sequence never regresses`() {
        val controller = controllerWithMaskAt(0L)
        controller.onClassifierReady(0L)
        controller.onNameFullyDrawn(controller.rAtMs + 360L)
        controller.onResultPrepared(0L)
        var previous = -1
        var now = 0L
        while (now <= 6_000L) {
            val stage = controller.frame(now).stage
            assertTrue("stage regressed at $now", stage.ordinal >= previous)
            previous = stage.ordinal
            now += 20L
        }
        assertEquals(FishScanStage.RESULT_READY, controller.frame(6_000L).stage)
    }

    @Test
    fun `debug render dilation stretches visuals but never moves a receipt`() {
        val real = controllerWithMaskAt(0L).also { it.onClassifierReady(0L) }
        val dilated = FishScanRevealController(
            timeline = FishScanTimeline(),
            renderTimeScale = 0.25f,
        )
        dilated.start(0L)
        dilated.onMaskReady(0L)
        dilated.onClassifierReady(0L)

        // Receipts are identical: S/R are real events, not render positions.
        assertEquals(real.sAtMs, dilated.sAtMs)
        assertEquals(real.rAtMs, dilated.rAtMs)

        // A 440ms sweep becomes 1760ms on screen: half progress at 4x the old midpoint.
        val mid = dilated.frame(dilated.sAtMs + 880L)
        assertEquals(FishScanStage.FISH_SCANNING, mid.stage)
        assertEquals(0.5f, mid.sweepPosition, 0.001f)
        assertTrue(mid.sweepGain > 0.99f)

        // Undilated production is long past the sweep by the same real elapsed time.
        assertEquals(0f, real.frame(real.sAtMs + 880L).sweepGain, 0.0001f)
    }
}
