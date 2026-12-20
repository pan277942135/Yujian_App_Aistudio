package com.yujian.ai.ui.recognition.v3

/**
 * V3 production recognition state machine (single owner, single timeline).
 *
 * Contract: 《DB｜渔见 AI V3.0 真实鱼体识别视觉重构 FINAL》 13.
 * The stage can only advance when its real precondition is met:
 *  - scanning requires a real, trusted fish mask;
 *  - species reveal requires a real classifier result.
 * Timeouts are handled by the caller by handing the real result to Result,
 * never by faking a stage completion.
 */
enum class FishScanStage {
    CAPTURE_READY,
    PHOTO_STABLE,
    INFERENCE_PENDING,
    FISH_MASK_READY,
    FISH_SCANNING,
    BACKGROUND_DISSOLVING,
    FISH_ISOLATED,
    FISH_SETTLING,
    SPECIES_REVEAL,
    RESULT_TRANSITION,
    RESULT_READY,
}

data class FishScanTimings(
    val photoStableHoldMs: Long = 200L,
    val maskReadyHoldMs: Long = 120L,
    val scanMs: Long = 1500L,
    val dissolveMs: Long = 950L,
    val isolateHoldMs: Long = 240L,
    val settleMs: Long = 500L,
    val revealMs: Long = 680L,
    val transitionMs: Long = 520L,
) {
    /** Visual narration budget (KF03..KF07). Model time is reported separately. */
    val visualTotalMs: Long
        get() = maskReadyHoldMs + scanMs + dissolveMs + isolateHoldMs + settleMs + revealMs + transitionMs
}

class FishScanRevealController(
    val timings: FishScanTimings = FishScanTimings(),
) {
    var stage: FishScanStage = FishScanStage.CAPTURE_READY
        private set

    var stageStartedAtMs: Long = 0L
        private set

    var photoStableAtMs: Long = -1L
        private set
    var maskReadyAtMs: Long = -1L
        private set
    var classifierReadyAtMs: Long = -1L
        private set
    var resultReadyAtMs: Long = -1L
        private set

    val maskReady: Boolean get() = maskReadyAtMs >= 0L
    val classifierReady: Boolean get() = classifierReadyAtMs >= 0L

    private var stageEnteredCount = 0
    val enteredStageCount: Int get() = stageEnteredCount

    fun start(nowMs: Long) {
        if (stage != FishScanStage.CAPTURE_READY) return
        photoStableAtMs = nowMs
        enter(FishScanStage.PHOTO_STABLE, nowMs)
    }

    fun onMaskReady(nowMs: Long) {
        if (maskReadyAtMs < 0L) maskReadyAtMs = nowMs
    }

    fun onClassifierReady(nowMs: Long) {
        if (classifierReadyAtMs < 0L) classifierReadyAtMs = nowMs
    }

    fun stageElapsedMs(nowMs: Long): Long = (nowMs - stageStartedAtMs).coerceAtLeast(0L)

    /** 0..1 progress inside the currently playing visual stage. */
    fun stageProgress(nowMs: Long): Float {
        val elapsed = stageElapsedMs(nowMs)
        val duration = when (stage) {
            FishScanStage.PHOTO_STABLE -> timings.photoStableHoldMs
            FishScanStage.FISH_MASK_READY -> timings.maskReadyHoldMs
            FishScanStage.FISH_SCANNING -> timings.scanMs
            FishScanStage.BACKGROUND_DISSOLVING -> timings.dissolveMs
            FishScanStage.FISH_ISOLATED -> timings.isolateHoldMs
            FishScanStage.FISH_SETTLING -> timings.settleMs
            FishScanStage.SPECIES_REVEAL -> timings.revealMs
            FishScanStage.RESULT_TRANSITION -> timings.transitionMs
            else -> 0L
        }
        if (duration <= 0L) return 1f
        return (elapsed.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    }

    /** @return true when the stage changed on this tick. */
    fun tick(nowMs: Long): Boolean = when (stage) {
        FishScanStage.CAPTURE_READY -> false
        FishScanStage.PHOTO_STABLE ->
            if (stageElapsedMs(nowMs) >= timings.photoStableHoldMs) {
                enter(FishScanStage.INFERENCE_PENDING, nowMs)
            } else false
        FishScanStage.INFERENCE_PENDING ->
            if (maskReady) {
                enter(FishScanStage.FISH_MASK_READY, nowMs)
            } else false
        FishScanStage.FISH_MASK_READY ->
            if (stageElapsedMs(nowMs) >= timings.maskReadyHoldMs && maskReady) {
                enter(FishScanStage.FISH_SCANNING, nowMs)
            } else false
        FishScanStage.FISH_SCANNING ->
            if (stageElapsedMs(nowMs) >= timings.scanMs) {
                enter(FishScanStage.BACKGROUND_DISSOLVING, nowMs)
            } else false
        FishScanStage.BACKGROUND_DISSOLVING ->
            if (stageElapsedMs(nowMs) >= timings.dissolveMs) {
                enter(FishScanStage.FISH_ISOLATED, nowMs)
            } else false
        FishScanStage.FISH_ISOLATED ->
            if (stageElapsedMs(nowMs) >= timings.isolateHoldMs) {
                enter(FishScanStage.FISH_SETTLING, nowMs)
            } else false
        FishScanStage.FISH_SETTLING ->
            // Species reveal never precedes the real classifier completion.
            if (stageElapsedMs(nowMs) >= timings.settleMs && classifierReady) {
                enter(FishScanStage.SPECIES_REVEAL, nowMs)
            } else false
        FishScanStage.SPECIES_REVEAL ->
            if (stageElapsedMs(nowMs) >= timings.revealMs) {
                enter(FishScanStage.RESULT_TRANSITION, nowMs)
            } else false
        FishScanStage.RESULT_TRANSITION ->
            if (stageElapsedMs(nowMs) >= timings.transitionMs) {
                enter(FishScanStage.RESULT_READY, nowMs)
            } else false
        FishScanStage.RESULT_READY -> false
    }

    fun isTerminal(): Boolean = stage == FishScanStage.RESULT_READY

    /** Progress of the whole KF03..KF07 narration, used only for diagnostics. */
    fun narrationProgress(nowMs: Long): Float {
        if (stage.ordinal < FishScanStage.FISH_MASK_READY.ordinal) return 0f
        if (isTerminal()) return 1f
        var consumed = 0L
        val order = listOf(
            FishScanStage.FISH_MASK_READY to timings.maskReadyHoldMs,
            FishScanStage.FISH_SCANNING to timings.scanMs,
            FishScanStage.BACKGROUND_DISSOLVING to timings.dissolveMs,
            FishScanStage.FISH_ISOLATED to timings.isolateHoldMs,
            FishScanStage.FISH_SETTLING to timings.settleMs,
            FishScanStage.SPECIES_REVEAL to timings.revealMs,
            FishScanStage.RESULT_TRANSITION to timings.transitionMs,
        )
        for ((candidate, duration) in order) {
            if (stage == candidate) {
                consumed += stageElapsedMs(nowMs).coerceIn(0L, duration)
                break
            }
            if (stage.ordinal > candidate.ordinal) consumed += duration
        }
        return (consumed.toFloat() / timings.visualTotalMs.toFloat()).coerceIn(0f, 1f)
    }

    private fun enter(next: FishScanStage, nowMs: Long): Boolean {
        stage = next
        stageStartedAtMs = nowMs
        stageEnteredCount += 1
        if (next == FishScanStage.RESULT_READY) resultReadyAtMs = nowMs
        return true
    }
}
