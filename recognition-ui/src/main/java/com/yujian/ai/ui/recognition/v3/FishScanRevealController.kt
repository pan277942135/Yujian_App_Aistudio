package com.yujian.ai.ui.recognition.v3

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * V3.2 R4 production timeline (single clock, frozen R3.3 visual rhythm: S → O = 6200ms).
 *
 * Contract: 《Google AI Studio｜渔见 AI V3.2 R4 FINAL 完整执行合同》.
 *  - T0 is the first actually drawn frame of the selected photo (EXIF-upright Fit);
 *  - S = max(T0 + photoStableMinimumMs, real trusted mask ready);
 *  - K03 long-edge scan: 0..720ms (horizontal L->R or vertical B->T inside real Mask);
 *  - K04 slow contour loop 1: 720..1720ms (1000ms);
 *  - K05 fast contour loop 2: 1720..2220ms (500ms, 2x speed, strict 2-loop cap);
 *  - Glint (鳞光): 2220..2420ms (peak 2290ms, overlaps wave start by 120ms);
 *  - K06 belly-pivot wave + granular dissolve: 2300..3420ms (zero new realm before 2300ms);
 *  - K07/K08 bounce: 3420..3600..3860ms (1.00 -> safePeak(<=1.06) -> 1.00);
 *  - R = max(S + 3860, trusted classifier ready);
 *  - K09 parallel shutter disassembly + rank-driven ink forming: R..R+860 (3860..4720ms);
 *  - G = first actually drawn frame where ink coverage reaches 1.0 (planned S+4720);
 *  - K10 celebration (0..950ms, B08) + quiet reading tail (650..960ms) => 960ms total after G;
 *  - H = S+5680 after preparation is locked before S;
 *  - K11 single-pass photo return & real Result handoff: H..O (520ms, planned S+6200).
 */
enum class FishScanStage {
    CAPTURE_READY,
    PHOTO_STABLE,
    INFERENCE_PENDING,
    FISH_MASK_READY,
    CONTOUR_DRAWING,
    WATER_LIGHT_ORBIT,
    WATER_RETREAT,
    FISH_SCALING,
    FISH_SETTLED,
    SHUTTER_DISASSEMBLY,
    INK_FORMING,
    INK_HOLD,
    RESULT_TRANSITION,
    RESULT_READY,
}

data class FishScanTimeline(
    val photoStableMinimumMs: Long = 120L,
    /** K03 long-edge scan window (0..720ms). */
    val contourDrawMs: Long = 720L,
    /** K04 slow contour loop 1 (720..1720ms = 1000ms). */
    val orbitOneStartMs: Long = 720L,
    val orbitOneEndMs: Long = 1720L,
    /** K05 fast contour loop 2 (1720..2220ms = 500ms). */
    val orbitTwoStartMs: Long = 1720L,
    val orbitTwoEndMs: Long = 2220L,
    /** Glint (鳞光) peak at 2290ms, overlaps K06 by 120ms. */
    val glintStartMs: Long = 2220L,
    val glintPeakMs: Long = 2290L,
    val glintEndMs: Long = 2420L,
    /** K06 elliptical belly-pivot wave + granular dissolve (2300..3420ms = 1120ms). */
    val waveStartMs: Long = 2300L,
    val waveEndMs: Long = 3420L,
    /** K07/K08 single bounce around fish centroid (3420..3600..3860ms). */
    val scaleUpStartMs: Long = 3420L,
    val scalePeakMs: Long = 3600L,
    val scaleDownEndMs: Long = 3860L,
    /** K09 shutter disassembly and rank-driven ink run IN PARALLEL (R..R+860ms). */
    val shutterBreakStartMs: Long = 3860L,
    val shutterBreakEndMs: Long = 4720L,
    val inkFormStartMs: Long = 3860L,
    val inkFormEndMs: Long = 4720L,
    /** K10 hold after G: B08 950ms celebration window + 10ms quiet reading tail = 960ms. */
    val confettiMs: Long = 950L,
    val inkHoldMs: Long = 960L,
    /** K11 handoff H..O = 520ms real duration. */
    val resultTransitionMs: Long = 520L,
    /** Maximum allowed bounce peak. Clamped down by R4 safePeak when fish sits near viewport edge. */
    val scalePeak: Float = 1.06f,
) {
    /** S → R (3860ms). */
    val scanToBreakMs: Long = shutterBreakStartMs

    /** R → H with parallel K09 disassembly & ink: max(breakEnd, inkEnd) - R + hold = 860 + 960 = 1820ms. */
    val revealTotalMs: Long =
        max(shutterBreakEndMs - shutterBreakStartMs, inkFormEndMs - inkFormStartMs) + inkHoldMs

    /** S → O planned budget with zero waiting = 6200ms. */
    val sToOrderBudgetMs: Long = scanToBreakMs + revealTotalMs + resultTransitionMs

    val quietReadTailMs: Long = (inkHoldMs - confettiMs).coerceAtLeast(0L)

    init {
        require(contourDrawMs == 720L) { "R4 K03 long-edge scan is frozen at 720ms" }
        require(orbitOneEndMs <= orbitTwoStartMs) { "the two orbits must be separate rounds" }
        require(waveStartMs == 2300L && waveEndMs == 3420L) { "R4 K06 wave is frozen at 2300..3420ms" }
        require(scaleUpStartMs < scalePeakMs && scalePeakMs < scaleDownEndMs) {
            "one bounce: up, peak, then settle"
        }
        require(shutterBreakStartMs <= shutterBreakEndMs) { "break must not end before it starts" }
        require(inkFormStartMs <= inkFormEndMs) { "ink must not complete before it starts" }
        require(confettiMs < inkHoldMs) { "R4 requires a quiet reading tail after celebration" }
    }
}

/** Immutable per-frame render state. The overlay only consumes this; it owns no timer. */
data class FishScanFrame(
    val stage: FishScanStage,
    val stageProgress: Float,
    /** null while S is not yet determined (photo stable, mask not ready). */
    val sElapsedMs: Long? = null,
    /** 0..1 K03 long-edge scan progress (0..720ms). */
    val drawProgress: Float = 0f,
    /** 0..1 cyclic shutter ripple phase (K02). */
    val shutterPhase: Float = 0f,
    /** 0..2 continuous U curve (LongScanR33): 0.5@1220, 1.0@1720, 1.5@1970, 2.0@2220. */
    val orbitProgress: Float = 0f,
    /** 0 before 720ms, 1 during slow loop, 2 during fast loop (strictly capped at 2). */
    val orbitPass: Int = 0,
    /** 1.0 until 2175ms, fades smoothly to 0 at 2220ms. */
    val orbitFade: Float = 0f,
    /** 0..1 glint (鳞光) brightness over 2220..2420ms, peaking at 2290ms. */
    val glintAlpha: Float = 0f,
    /** 0..1 glint sweep position over 2220..2420ms. */
    val glintProgress: Float = 0f,
    /** 0..1 linear progress through K06 wave window (2300..3420ms). */
    val wave: Float = 0f,
    /** Nonlinear wave front p = 0.16*t + 0.84*t^2 (R33Track.front). */
    val waveFront: Float = 0f,
    /** Legacy/compatibility alias for crest progress. */
    val waveR: Float = 0f,
    /** Crest brightness envelope over K06 (0 before 2300ms and at 3420ms). */
    val waveGain: Float = 0f,
    /** Strictly false before S+2300ms: ZERO pixels of the new fish realm may leak before K06. */
    val sceneVisible: Boolean = false,
    /** 1.0 → safePeak (<=1.06) → 1.0. One bounce about fish centroid (K07/K08). */
    val fishScale: Float = 1f,
    /** 0..1 K09 crystal shutter disassembly (R..R+860ms). */
    val shutterBreak: Float = 0f,
    /** 0..1 K09 parallel ink progress (R..R+860ms). */
    val ink: Float = 0f,
    /** Scaled clock r = clamp((now - R) * 360 / 860, 0, 360) for InkRevealR32 & shard arcs. */
    val rScaledMs: Float = 0f,
    /** 0..1 single celebration burst (G..G+950ms). Returns 0 outside burst so 10ms stays quiet. */
    val confetti: Float = 0f,
    /** ms elapsed since G (first complete ink frame), or -1 before G. */
    val gElapsedMs: Float = -1f,
    /** 0..1 handoff progress over real 520ms (H..O). */
    val transition: Float = 0f,
    /** Scaled handoff clock h440 = clamp((now - H) * 440 / 520, 0, 440). */
    val h440Ms: Float = 0f,
    /** ms since the shutter activation (P). Water relief runs on continuous time, never restarts. */
    val shutterAgeMs: Long = 0L,
    /** True while this scene owns the single visible ink name. */
    val nameVisible: Boolean = false,
    val revealMs: Float? = null,
) {
    val shutterVisible: Boolean get() = revealMs?.let { it < 4410f } ?: (rScaledMs < 300f && shutterBreak < 0.999f)
}

class FishScanRevealController(
    timeline: FishScanTimeline = FishScanTimeline(),
    val renderTimeScale: Float = 1f,
) {
    var timeline = timeline
        private set

    internal var useNativeReveal = false
    internal fun lockComparisonClock(duration: Int) {
        require(sAtMs < 0 && duration in setOf(6200,7000,7800,8600))
        useNativeReveal = true
        timeline = timeline.copy(inkHoldMs = 960L + duration - 6200)
    }

    private fun render(ms: Long): Long =
        if (renderTimeScale == 1f || ms <= 0L) ms else (ms * renderTimeScale).toLong()

    private fun scheduleReal(ms: Long): Long =
        if (renderTimeScale == 1f || ms <= 0L) ms else (ms / renderTimeScale).toLong()

    var safeScalePeak: Float = timeline.scalePeak
        private set

    fun setSafeScalePeak(peak: Float) {
        safeScalePeak = if (peak.isFinite()) peak.coerceIn(1f, timeline.scalePeak) else 1f
    }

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

    private fun ensureSchedule() {
        if (t0AtMs < 0L || maskReadyAtMs < 0L) return
        if (sAtMs < 0L) sAtMs = max(t0AtMs + scheduleReal(timeline.photoStableMinimumMs), maskReadyAtMs)
        if (sAtMs >= 0L && classifierReadyAtMs >= 0L && rAtMs < 0L) {
            rAtMs = max(sAtMs + scheduleReal(timeline.scanToBreakMs), classifierReadyAtMs)
        }
        if (rAtMs >= 0L && resultPreparedAtMs >= 0L && hAtMs < 0L) {
            hAtMs = rAtMs + scheduleReal(timeline.revealTotalMs)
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

    /** Called ONLY after a rendered frame with full ink coverage has been submitted. */
    fun onNameFullyDrawn(nowMs: Long) {
        if (useNativeReveal && (hAtMs < 0L || nowMs < hAtMs - scheduleReal(250L))) return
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

    fun narrationProgress(nowMs: Long): Float {
        if (sAtMs < 0L) return 0f
        if (oAtMs >= 0L) return 1f
        val elapsed = (nowMs - sAtMs).coerceAtLeast(0L)
        return (elapsed.toFloat() / timeline.sToOrderBudgetMs.toFloat()).coerceIn(0f, 1f)
    }

    private fun shutterAge(nowMs: Long): Long =
        if (t0AtMs < 0L) 0L else render((nowMs - t0AtMs).coerceAtLeast(0L))

    fun frame(nowMs: Long): FishScanFrame {
        ensureSchedule()
        val s = sAtMs
        if (s < 0L || nowMs < s) {
            return FishScanFrame(
                stage = if (t0AtMs < 0L) FishScanStage.CAPTURE_READY else FishScanStage.PHOTO_STABLE,
                stageProgress = 0f,
                shutterPhase = if (t0AtMs < 0L) 0f
                else ((render((nowMs - t0AtMs).coerceAtLeast(0L)) % 1200L) / 1200f),
                shutterAgeMs = shutterAge(nowMs),
            )
        }
        val t = render((nowMs - s).coerceAtLeast(0L))
        val sMs = t.toFloat()

        // K03: 0..720ms directional long-edge scan.
        val drawProgress = (sMs / timeline.contourDrawMs.toFloat()).coerceIn(0f, 1f)

        // K04/K05: strict 2-loop arc-length perimeter (720..1720 slow, 1720..2220 fast @ 2x).
        val orbitPass = when {
            t < timeline.orbitOneStartMs -> 0
            t < timeline.orbitTwoStartMs -> 1
            else -> 2
        }
        val orbitProgress = when {
            t < timeline.orbitOneStartMs -> 0f
            t < timeline.orbitTwoStartMs ->
                ((sMs - timeline.orbitOneStartMs) / (timeline.orbitOneEndMs - timeline.orbitOneStartMs)).coerceIn(0f, 1f)
            else ->
                1f + ((sMs - timeline.orbitTwoStartMs) / (timeline.orbitTwoEndMs - timeline.orbitTwoStartMs)).coerceIn(0f, 1f)
        }.coerceIn(0f, 2f)
        val orbitFade = if (t < timeline.orbitOneStartMs || t >= timeline.orbitTwoEndMs) {
            0f
        } else {
            1f - FishScanWaveProfile.smoothstep(2175f, 2220f, sMs)
        }

        // Glint (鳞光): 2220..2420ms, peak at 2290ms.
        val glintProgress = ((sMs - timeline.glintStartMs) / (timeline.glintEndMs - timeline.glintStartMs))
            .coerceIn(0f, 1f)
        val glintAlpha = R13.glint(sMs)

        // K06: 2300..3420ms elliptical wave + granular dissolve. STRICT zero leak before 2300ms.
        val sceneVisible = t >= timeline.waveStartMs
        val wave = ((sMs - timeline.waveStartMs) / (timeline.waveEndMs - timeline.waveStartMs))
            .coerceIn(0f, 1f)
        val waveFront = FishScanWaveProfile.r4Front(sMs)
        val waveGain = if (sceneVisible && t < timeline.waveEndMs) FishScanWaveProfile.r4Gain(wave) else 0f

        // K07/K08: 3420..3600..3860ms single bounce clamped to safeScalePeak (<= 1.06).
        val peak = safeScalePeak
        val fishScale = when {
            t < timeline.scaleUpStartMs -> 1f
            t < timeline.scalePeakMs -> 1f + (peak - 1f) *
                FishScanWaveProfile.smoothstep(timeline.scaleUpStartMs.toFloat(), timeline.scalePeakMs.toFloat(), sMs)
            t < timeline.scaleDownEndMs -> 1f + (peak - 1f) *
                (1f - FishScanWaveProfile.smoothstep(timeline.scalePeakMs.toFloat(), timeline.scaleDownEndMs.toFloat(), sMs))
            else -> 1f
        }

        // K09: R..R+860ms — shutter disassembly AND ink deposition run IN PARALLEL on rScaledMs (0..360).
        val breakElapsed = rAtMs.let { if (it < 0L) -1L else render((nowMs - it).coerceAtLeast(0L)) }
        val k09DurationMs = (timeline.shutterBreakEndMs - timeline.shutterBreakStartMs).coerceAtLeast(1L)
        val rScaledMs = if (breakElapsed < 0L) 0f
        else (360f * breakElapsed.toFloat() / k09DurationMs.toFloat()).coerceIn(0f, 360f)
        val shutterBreak = if (breakElapsed < 0L) 0f
        else (breakElapsed.toFloat() / k09DurationMs.toFloat()).coerceIn(0f, 1f)
        val ink = shutterBreak

        val gElapsedMs = if (breakElapsed < k09DurationMs) -1f else (breakElapsed - k09DurationMs).toFloat()
        val confetti = if (gElapsedMs < 0f || gElapsedMs >= timeline.confettiMs) {
            0f
        } else {
            (gElapsedMs / timeline.confettiMs.toFloat()).coerceIn(0f, 0.9999f)
        }

        // K11: real 520ms handoff mapped once to 440ms authoring clock.
        val h = hAtMs
        val realHMs = if (h < 0L) 0f else render((nowMs - h).coerceAtLeast(0L)).toFloat()
        val transition = if (h < 0L) 0f
        else (realHMs / timeline.resultTransitionMs.toFloat()).coerceIn(0f, 1f)
        val h440Ms = if (h < 0L) 0f else FishScanHandoffTrack.toTrackMs(realHMs)

        val local = if (useNativeReveal) sMs - (timeline.inkHoldMs - 960L).toFloat() else null
        val inkTime = local?.let { if (it < 4850f) 0f else minOf(360f, 114f + 246f * (it - 4850f) / 580f) } ?: rScaledMs
        val fracture = local?.let { ((it - 4410f) / 5f).coerceIn(0f,1f) } ?: shutterBreak
        val lettering = local?.let { ((it - 4850f) / 580f).coerceIn(0f,1f) } ?: ink
        val stage = when {
            t < timeline.contourDrawMs -> FishScanStage.CONTOUR_DRAWING
            t < timeline.orbitTwoEndMs -> FishScanStage.WATER_LIGHT_ORBIT
            t < timeline.waveEndMs -> FishScanStage.WATER_RETREAT
            t < timeline.scalePeakMs -> FishScanStage.FISH_SCALING
            t < timeline.scaleDownEndMs -> FishScanStage.FISH_SETTLED
            breakElapsed < 0L -> FishScanStage.FISH_SETTLED
            local != null && local < 4090f -> FishScanStage.FISH_SETTLED
            local != null && local < 4850f -> FishScanStage.SHUTTER_DISASSEMBLY
            local != null && local < 5430f -> FishScanStage.INK_FORMING
            local == null && rScaledMs < 114f -> FishScanStage.SHUTTER_DISASSEMBLY
            breakElapsed < k09DurationMs -> FishScanStage.INK_FORMING
            transition <= 0f -> FishScanStage.INK_HOLD
            transition < 1f -> FishScanStage.RESULT_TRANSITION
            else -> FishScanStage.RESULT_READY
        }

        val stageProgress = when (stage) {
            FishScanStage.CONTOUR_DRAWING -> drawProgress
            FishScanStage.WATER_LIGHT_ORBIT -> orbitProgress / 2f
            FishScanStage.WATER_RETREAT -> wave
            FishScanStage.FISH_SCALING ->
                ((sMs - timeline.scaleUpStartMs) / (timeline.scalePeakMs - timeline.scaleUpStartMs)).coerceIn(0f, 1f)
            FishScanStage.FISH_SETTLED ->
                ((sMs - timeline.scalePeakMs) / (timeline.scaleDownEndMs - timeline.scalePeakMs)).coerceIn(0f, 1f)
            FishScanStage.SHUTTER_DISASSEMBLY -> fracture
            FishScanStage.INK_FORMING -> lettering
            FishScanStage.INK_HOLD -> 1f
            FishScanStage.RESULT_TRANSITION -> transition
            else -> 0f
        }

        return FishScanFrame(
            stage = stage,
            stageProgress = stageProgress,
            sElapsedMs = t,
            drawProgress = drawProgress,
            shutterPhase = (t % 1200L) / 1200f,
            orbitProgress = orbitProgress,
            orbitPass = orbitPass,
            orbitFade = orbitFade,
            glintAlpha = glintAlpha,
            glintProgress = glintProgress,
            wave = wave,
            waveFront = waveFront,
            waveR = waveFront,
            waveGain = waveGain,
            sceneVisible = sceneVisible,
            fishScale = fishScale,
            shutterBreak = fracture,
            ink = lettering,
            rScaledMs = inkTime,
            revealMs = local,
            confetti = if (local == null) confetti else 0f,
            gElapsedMs = if (local == null) gElapsedMs else -1f,
            transition = transition,
            h440Ms = h440Ms,
            nameVisible = (local?.let { it >= 4850f } ?: (rScaledMs >= 114f)) && transition < 1f,
            shutterAgeMs = shutterAge(nowMs),
        )
    }
}

/** Diagnostic deadlines include the locked hold only after R. Inference deadlines remain unchanged. */
fun FishScanRevealController.oDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else sDeadlineAtMs() + timeline.sToOrderBudgetMs

fun FishScanRevealController.sDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else t0AtMs + 2720L

fun FishScanRevealController.rDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else t0AtMs + 6580L

fun FishScanRevealController.hDeadlineAtMs(): Long = if (t0AtMs < 0L) -1L else oDeadlineAtMs() - timeline.resultTransitionMs

@Suppress("unused")
private fun clamp(v: Float, lo: Float, hi: Float): Float = min(max(v, lo), hi)

@Suppress("unused")
private fun unusedSin(x: Float): Float = sin(x)
