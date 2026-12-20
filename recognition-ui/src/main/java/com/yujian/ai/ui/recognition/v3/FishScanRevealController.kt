package com.yujian.ai.ui.recognition.v3

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * V3.1 production timeline (single clock, overlapped channels).
 *
 * Contract: 《DB｜渔见 AI V3.1 FINAL》02.1/02.2. S, R, H and O are real events of one Attempt:
 *  - T0 is the first actually drawn frame of the selected photo (same composition);
 *  - S = max(T0 + photoStableMinimumMs, real trusted mask ready), scanning starts on the next frame;
 *  - R = max(S + 1680, trusted classifier ready);
 *  - H = max(R + 1160, first fully drawn name + 800ms, Result data/layout prepared);
 *  - O = first interactive Result frame (reported by the host).
 * All visual channels are absolute functions of (now - S); there is no second animator and no
 * per-stage serial accumulation. A late classifier freezes the picture at scale 1.0, no replay.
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

/**
 * Frozen first-round parameters (02.2). Names are the contract names, not tuning guesses:
 * scanSweep 440ms, dissolve 300→1100ms, particles 400→1100ms (peak 540–720), 140ms clean hold,
 * 160ms up / 280ms down bounce, 120+240+800ms reveal, 440ms handoff.
 */
data class FishScanTimeline(
    val photoStableMinimumMs: Long = 120L,
    val scanSweepMs: Long = 440L,
    val dissolveStartMs: Long = 300L,
    val dissolveEndMs: Long = 1100L,
    val particleStartMs: Long = 400L,
    val particlePeakStartMs: Long = 540L,
    val particlePeakEndMs: Long = 720L,
    val particleEndMs: Long = 1100L,
    val isolateHoldMs: Long = 140L,
    val scaleUpStartMs: Long = 1240L,
    val scaleUpMs: Long = 160L,
    val scaleDownMs: Long = 280L,
    val revealWarmupMs: Long = 120L,
    val revealNameEntranceMs: Long = 240L,
    val revealNameHoldMs: Long = 800L,
    val resultTransitionMs: Long = 440L,
) {
    /** S → bounce end (02.2). */
    val scanToBounceEndMs: Long = scaleUpStartMs + scaleUpMs + scaleDownMs
    /** R → reveal end. */
    val revealTotalMs: Long = revealWarmupMs + revealNameEntranceMs + revealNameHoldMs
    /** S → O with no waiting and no dropped frame (3280ms). */
    val sToOrderBudgetMs: Long = scanToBounceEndMs + revealTotalMs + resultTransitionMs

    init {
        require(scanSweepMs > 0L && dissolveStartMs > 0L) { "visual channels must be positive" }
        require(dissolveStartMs < dissolveEndMs) { "dissolve must have a positive window" }
        require(scanSweepMs <= dissolveEndMs) { "sweep must finish inside the environment envelope" }
    }
}

/** Immutable per-frame render state. The overlay only consumes this; it owns no timer. */
data class FishScanFrame(
    val stage: FishScanStage,
    val stageProgress: Float,
    /** null while S is not yet determined (photo stable, mask not ready). */
    val sElapsedMs: Long? = null,
    /** 0 (below fish) .. 1 (above fish). */
    val sweepPosition: Float = 0f,
    /** 0..1 soft-light gain amplitude; exactly 0 after scanSweepMs. */
    val sweepGain: Float = 0f,
    /** 0 original photo .. 1 uniform tint. */
    val dissolve: Float = 0f,
    /** 0..1 particle amount. */
    val particleAmount: Float = 0f,
    /** 0..1 outward scatter of particles. */
    val particleScatter: Float = 0f,
    /** 1.0 or 1.0..safePeak (1.045). Single bounce, never repeated. */
    val fishScale: Float = 1f,
    /** 0..1 warm champagne glow behind the fish. */
    val revealGlow: Float = 0f,
    /** 0..1 species name alpha. */
    val nameAlpha: Float = 0f,
    /** 0..1 name entrance progress (4dp rise, 98%→100%). */
    val nameEntrance: Float = 1f,
    /** 0..1 handoff progress. */
    val transition: Float = 0f,
    /** True only while the overlay owns the single visible name. */
    val nameVisible: Boolean = false,
)

class FishScanRevealController(
    val timeline: FishScanTimeline = FishScanTimeline(),
    /**
     * Debug-only visual clock dilation (1.0 everywhere in production). It stretches the render
     * channels only; S/R/H/O and every receipt stay real time, so a dilated run can never be
     * mistaken for a faster run. Used solely to capture sub-500ms beats as still frames.
     */
    val renderTimeScale: Float = 1f,
) {
    /** Real elapsed → render elapsed. Identity unless a debug capture run asked for slow motion. */
    private fun render(ms: Long): Long =
        if (renderTimeScale == 1f || ms <= 0L) ms else (ms * renderTimeScale).toLong()
    var t0AtMs: Long = -1L
        private set
    var maskReadyAtMs: Long = -1L
        private set
    var classifierReadyAtMs: Long = -1L
        private set
    var resultPreparedAtMs: Long = -1L
        private set
    var nameStableAtMs: Long = -1L
        private set
    var handedOffAtMs: Long = -1L
        private set

    var sAtMs: Long = -1L
        private set
    var rAtMs: Long = -1L
        private set
    var hAtMs: Long = -1L
        private set
    var oAtMs: Long = -1L
        private set

    val maskReady: Boolean get() = maskReadyAtMs >= 0L
    val classifierReady: Boolean get() = classifierReadyAtMs >= 0L

    /** S is late-bound: a mask that arrives at T0+1500ms starts scanning on the next frame. */
    private fun ensureSchedule() {
        if (t0AtMs < 0L || maskReadyAtMs < 0L) return
        if (sAtMs < 0L) sAtMs = max(t0AtMs + timeline.photoStableMinimumMs, maskReadyAtMs)
        if (sAtMs >= 0L && classifierReadyAtMs >= 0L && rAtMs < 0L) {
            rAtMs = max(sAtMs + timeline.scanToBounceEndMs, classifierReadyAtMs)
        }
        if (rAtMs >= 0L && resultPreparedAtMs >= 0L && nameStableAtMs >= 0L && hAtMs < 0L) {
            hAtMs = maxOf(
                rAtMs + timeline.revealTotalMs,
                nameStableAtMs + timeline.revealNameHoldMs,
                resultPreparedAtMs,
            )
        }
    }

    fun start(nowMs: Long) {
        if (t0AtMs < 0L) t0AtMs = nowMs
    }

    fun onMaskReady(nowMs: Long) {
        if (maskReadyAtMs < 0L) maskReadyAtMs = nowMs
        ensureSchedule()
    }

    fun onClassifierReady(nowMs: Long) {
        if (classifierReadyAtMs < 0L) classifierReadyAtMs = nowMs
        ensureSchedule()
    }

    fun onResultPrepared(nowMs: Long) {
        if (resultPreparedAtMs < 0L) resultPreparedAtMs = nowMs
        ensureSchedule()
    }

    /** The frame where the species name was actually drawn complete for the first time. */
    fun onNameFullyDrawn(nowMs: Long) {
        if (nameStableAtMs < 0L) nameStableAtMs = nowMs
        ensureSchedule()
    }

    /** Host reports the first interactive Result frame. */
    fun onResultOperable(nowMs: Long) {
        if (oAtMs < 0L) oAtMs = nowMs
    }

    fun onHandedOff(nowMs: Long) {
        if (handedOffAtMs < 0L) handedOffAtMs = nowMs
    }

    fun isTerminal(): Boolean = oAtMs >= 0L

    /** 0..1 diagnostics only. */
    fun narrationProgress(nowMs: Long): Float {
        if (sAtMs < 0L) return 0f
        if (oAtMs >= 0L) return 1f
        val elapsed = (nowMs - sAtMs).coerceAtLeast(0L)
        return (elapsed.toFloat() / timeline.sToOrderBudgetMs.toFloat()).coerceIn(0f, 1f)
    }

    fun frame(nowMs: Long): FishScanFrame {
        ensureSchedule()
        val s = sAtMs
        if (s < 0L) {
            return FishScanFrame(
                stage = if (t0AtMs < 0L) FishScanStage.CAPTURE_READY else FishScanStage.PHOTO_STABLE,
                stageProgress = 0f,
            )
        }
        val t = render((nowMs - s).coerceAtLeast(0L))

        val sweepPosition = (t.toFloat() / timeline.scanSweepMs).coerceIn(0f, 1f)
        // Weak-white soft light: fade in from below, peak at the middle, exactly zero at 440ms.
        val sweepGain = if (t <= 0L || t >= timeline.scanSweepMs) 0f
        else sin(Math.PI.toFloat() * (t.toFloat() / timeline.scanSweepMs.toFloat())).coerceIn(0f, 1f)

        val dissolve = lerp(
            from = timeline.dissolveStartMs.toFloat(),
            to = timeline.dissolveEndMs.toFloat(),
            value = t.toFloat(),
        )

        val particleAmount = when {
            t < timeline.particleStartMs -> 0f
            t < timeline.particlePeakStartMs -> smoothStep(
                lerp(timeline.particleStartMs.toFloat(), timeline.particlePeakStartMs.toFloat(), t.toFloat())
            )
            t <= timeline.particlePeakEndMs -> 1f
            t < timeline.particleEndMs -> 1f - smoothStep(
                lerp(timeline.particlePeakEndMs.toFloat(), timeline.particleEndMs.toFloat(), t.toFloat())
            ) * 1f
            else -> 0f
        }.coerceIn(0f, 1f)
        val particleScatter = if (t <= timeline.particlePeakEndMs) 0f
        else easeOutCubic(
            lerp(timeline.particlePeakEndMs.toFloat(), timeline.particleEndMs.toFloat(), t.toFloat())
        )

        val peakScale = 1.045f
        val fishScale = when {
            t < timeline.scaleUpStartMs -> 1f
            t < timeline.scaleUpStartMs + timeline.scaleUpMs -> 1f + (peakScale - 1f) *
                easeOutCubic((t - timeline.scaleUpStartMs).toFloat() / timeline.scaleUpMs.toFloat())
            t < timeline.scaleUpStartMs + timeline.scaleUpMs + timeline.scaleDownMs -> {
                val p = (t - timeline.scaleUpStartMs - timeline.scaleUpMs).toFloat() / timeline.scaleDownMs.toFloat()
                1f + (peakScale - 1f) * (1f - easeInOutSine(p))
            }
            else -> 1f
        }

        val reveal = rAtMs
        val revealElapsed = if (reveal >= 0L) render((nowMs - reveal).coerceAtLeast(0L)) else -1L
        val glow = if (revealElapsed < 0L) 0f else
            easeOutCubic(lerp(0f, (timeline.revealWarmupMs + timeline.revealNameEntranceMs).toFloat(), revealElapsed.toFloat()))
        val nameAlpha = if (revealElapsed < 0L || revealElapsed <= timeline.revealWarmupMs) 0f else
            smoothStep(
                lerp(timeline.revealWarmupMs.toFloat(), (timeline.revealWarmupMs + timeline.revealNameEntranceMs).toFloat(), revealElapsed.toFloat())
            )
        val nameEntrance = if (revealElapsed < 0L || revealElapsed <= timeline.revealWarmupMs) 0f else {
            val p = ((revealElapsed - timeline.revealWarmupMs).toFloat() / timeline.revealNameEntranceMs)
                .coerceIn(0f, 1f)
            easeOutCubic(p)
        }

        val h = hAtMs
        val transition = if (h < 0L) 0f else (render((nowMs - h).coerceAtLeast(0L)).toFloat() / timeline.resultTransitionMs).coerceIn(0f, 1f)

        val stage = when {
            t < timeline.scanSweepMs -> FishScanStage.FISH_SCANNING
            t < timeline.dissolveEndMs -> FishScanStage.BACKGROUND_DISSOLVING
            t < timeline.scaleUpStartMs -> FishScanStage.FISH_ISOLATED
            t < timeline.scanToBounceEndMs -> FishScanStage.FISH_SETTLING
            revealElapsed < 0L -> FishScanStage.FISH_SETTLING
            transition <= 0f -> FishScanStage.SPECIES_REVEAL
            transition < 1f -> FishScanStage.RESULT_TRANSITION
            else -> FishScanStage.RESULT_READY
        }

        val stageProgress = when (stage) {
            FishScanStage.FISH_SCANNING -> sweepPosition
            FishScanStage.BACKGROUND_DISSOLVING ->
                ((t - timeline.scanSweepMs).toFloat() / (timeline.dissolveEndMs - timeline.scanSweepMs).toFloat())
                    .coerceIn(0f, 1f)
            FishScanStage.FISH_ISOLATED ->
                ((t - timeline.dissolveEndMs).toFloat() / (timeline.scaleUpStartMs - timeline.dissolveEndMs).toFloat())
                    .coerceIn(0f, 1f)
            FishScanStage.FISH_SETTLING ->
                if (revealElapsed < 0L) 1f
                else ((t - timeline.scaleUpStartMs).toFloat() / timeline.scaleDownMs.toFloat()).coerceIn(0f, 1f)
            FishScanStage.SPECIES_REVEAL ->
                ((revealElapsed).toFloat() / timeline.revealTotalMs.toFloat()).coerceIn(0f, 1f)
            FishScanStage.RESULT_TRANSITION -> transition
            else -> 0f
        }

        return FishScanFrame(
            stage = stage,
            stageProgress = stageProgress,
            sElapsedMs = t,
            sweepPosition = sweepPosition,
            sweepGain = sweepGain,
            dissolve = dissolve,
            particleAmount = particleAmount,
            particleScatter = particleScatter,
            fishScale = fishScale,
            revealGlow = glow,
            nameAlpha = nameAlpha,
            nameEntrance = nameEntrance,
            transition = transition,
            nameVisible = nameAlpha > 0f && transition < 0.35f,
        )
    }
}

private fun lerp(from: Float, to: Float, value: Float): Float {
    if (to <= from) return if (value >= to) 1f else 0f
    return ((value - from) / (to - from)).coerceIn(0f, 1f)
}

private fun smoothStep(p: Float): Float {
    val x = p.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

private fun easeOutCubic(p: Float): Float {
    val x = p.coerceIn(0f, 1f)
    val inv = 1f - x
    return 1f - inv * inv * inv
}

private fun easeInOutSine(p: Float): Float {
    val x = p.coerceIn(0f, 1f)
    return (-(cos(Math.PI * x) - 1.0) / 2.0).toFloat()
}

/** Kept for diagnostics: how many ms remain until the 6s O deadline (T0 + 6000). */
fun FishScanRevealController.oDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else t0AtMs + 6000L

fun FishScanRevealController.sDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else t0AtMs + 2720L

fun FishScanRevealController.rDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else t0AtMs + 4400L

fun FishScanRevealController.hDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else t0AtMs + 5560L

@Suppress("unused")
private fun clamp(v: Float, lo: Float, hi: Float): Float = min(max(v, lo), hi)
