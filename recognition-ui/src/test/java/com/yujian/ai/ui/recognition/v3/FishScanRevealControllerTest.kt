package com.yujian.ai.ui.recognition.v3

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FishScanRevealControllerTest {

    @Test
    fun `full narration advances only through real preconditions`() {
        val controller = FishScanRevealController()
        controller.start(0L)
        assertEquals(FishScanStage.PHOTO_STABLE, controller.stage)
        controller.tick(199L)
        assertEquals(FishScanStage.PHOTO_STABLE, controller.stage)
        controller.tick(200L)
        assertEquals(FishScanStage.INFERENCE_PENDING, controller.stage)

        // No trusted mask yet: the scene must stay on the stable photo.
        controller.onClassifierReady(500L)
        controller.tick(900L)
        assertEquals(FishScanStage.INFERENCE_PENDING, controller.stage)

        controller.onMaskReady(1_000L)
        controller.tick(1_000L)
        assertEquals(FishScanStage.FISH_MASK_READY, controller.stage)
        controller.tick(1_121L)
        assertEquals(FishScanStage.FISH_SCANNING, controller.stage)

        controller.tick(1_121L + 1_500L)
        assertEquals(FishScanStage.BACKGROUND_DISSOLVING, controller.stage)
        controller.tick(1_121L + 1_500L + 950L)
        assertEquals(FishScanStage.FISH_ISOLATED, controller.stage)
        controller.tick(1_121L + 1_500L + 950L + 240L)
        assertEquals(FishScanStage.FISH_SETTLING, controller.stage)
        controller.tick(1_121L + 1_500L + 950L + 240L + 500L)
        assertEquals(FishScanStage.SPECIES_REVEAL, controller.stage)
        controller.tick(1_121L + 1_500L + 950L + 240L + 500L + 680L)
        assertEquals(FishScanStage.RESULT_TRANSITION, controller.stage)
        controller.tick(1_121L + 4_890L)
        assertEquals(FishScanStage.RESULT_READY, controller.stage)
        assertTrue(controller.isTerminal())
    }

    @Test
    fun `species reveal never precedes classifier`() {
        val controller = FishScanRevealController()
        controller.start(0L)
        controller.onMaskReady(100L)
        var now = 0L
        // Advance in 50ms frames until the narration reaches FISH_SETTLING.
        while (controller.stage != FishScanStage.FISH_SETTLING && now < 10_000L) {
            now += 50L
            controller.tick(now)
        }
        assertEquals(FishScanStage.FISH_SETTLING, controller.stage)
        // Settle elapsed by a full second, but the real classifier is still missing.
        now += 1_000L
        controller.tick(now)
        assertEquals(FishScanStage.FISH_SETTLING, controller.stage)
        controller.onClassifierReady(now + 10L)
        controller.tick(now + 10L)
        assertEquals(FishScanStage.SPECIES_REVEAL, controller.stage)
    }

    @Test
    fun `visual budget stays inside six second contract`() {
        val timings = FishScanTimings()
        assertEquals(4_510L, timings.visualTotalMs)
        assertTrue(timings.visualTotalMs < 6_000L)
    }

    @Test
    fun `progress is bounded and monotonic inside a stage`() {
        val controller = FishScanRevealController()
        controller.start(0L)
        controller.onMaskReady(0L)
        controller.tick(200L)
        controller.tick(200L)
        controller.tick(320L)
        assertEquals(FishScanStage.FISH_SCANNING, controller.stage)
        assertEquals(0f, controller.stageProgress(320L), 0.001f)
        assertTrue(controller.stageProgress(1_000L) > 0.4f)
        assertEquals(1f, controller.stageProgress(5_000L), 0.001f)
    }

    @Test
    fun `not started controller ignores ticks`() {
        val controller = FishScanRevealController()
        assertFalse(controller.tick(1_000L))
        assertEquals(FishScanStage.CAPTURE_READY, controller.stage)
    }
}
