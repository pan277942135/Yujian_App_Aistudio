package com.yujian.ai.ui.recognition.v3

import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * V3.2 production timeline (single clock, overlapped channels).
 *
 * Contract: 《DB｜渔见 AI V3.2 R2》04 单时钟演出表. S/R/H/O are real events of one Attempt:
 *  - T0 is the first actually drawn frame of the selected photo (same composition);
 *  - S = max(T0 + photoStableMinimumMs, real trusted mask ready), drawing starts on the next frame;
 *  - R = max(S + 1680, trusted classifier ready) — the crystal shutter starts to come apart;
 *  - H = max(R + 1160, first fully drawn ink name + 800ms, Result data/layout prepared);
 *  - O = first interactive Result frame (reported by the host).
 *
 * Every visual channel is an absolute function of (now - S); there is no second animator and no
 * per-stage serial accumulation. The old V3.1 sweep / grain / flat-tint channels are gone: the
 * scan line, the outward water retreat, the fish bounce, the shutter break and the ink name are
 * the only things this clock drives.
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

/**
 * Frozen parameters (04). All offsets are relative to S:
 * K03 0–360 draw, K04 360–740 orbit 1, K05 740–1120 orbit 2, K06 960–1240 water retreat,
 * K07 1240–1400 scale to peak, K08 1400–1680 settle, K09 1680–1980 shutter break,
 * K10 1980–2040 ink completes then holds 2040–2840 (800ms readable), K11 2840–3280 handoff.
 */
data class FishScanTimeline(
    val photoStableMinimumMs: Long = 120L,
    val contourDrawMs: Long = 360L,
    val orbitOneStartMs: Long = 360L,
    val orbitOneEndMs: Long = 740L,
    val orbitTwoStartMs: Long = 740L,
    val orbitTwoEndMs: Long = 1120L,
    val waveStartMs: Long = 960L,
    val waveEndMs: Long = 1240L,
    val scaleUpStartMs: Long = 1240L,
    val scalePeakMs: Long = 1400L,
    val scaleDownEndMs: Long = 1680L,
    val shutterBreakStartMs: Long = 1680L,
    val shutterBreakEndMs: Long = 1980L,
    val inkFormStartMs: Long = 1980L,
    val inkFormEndMs: Long = 2040L,
    val inkHoldMs: Long = 800L,
    val confettiMs: Long = 750L,
    val resultTransitionMs: Long = 440L,
    /** Single bounce target. K07/K08 must not use a second value anywhere. */
    val scalePeak: Float = 1.06f,
) {
    /** S → R (shutter starts to disassemble at 1680). */
    val scanToBreakMs: Long = shutterBreakStartMs
    /** R → H: break + ink form + readable hold. */
    val revealTotalMs: Long = (shutterBreakEndMs - shutterBreakStartMs) +
        (inkFormEndMs - inkFormStartMs) +
        inkHoldMs
    /** S → O with no waiting and no dropped frame (3280ms). */
    val sToOrderBudgetMs: Long = scanToBreakMs + revealTotalMs + resultTransitionMs

    init {
        require(contourDrawMs > 0L) { "the contour draw must take a positive time" }
        require(orbitOneEndMs <= orbitTwoStartMs) { "the two orbits must be separate rounds" }
        require(waveStartMs < waveEndMs) { "the water retreat needs a positive window" }
        require(scaleUpStartMs < scalePeakMs && scalePeakMs < scaleDownEndMs) {
            "one bounce: up, peak, then settle"
        }
        require(shutterBreakStartMs <= shutterBreakEndMs) { "the break must not end before it starts" }
        require(inkFormStartMs <= inkFormEndMs) { "ink must not complete before it starts" }
    }
}

/** Immutable per-frame render state. The overlay only consumes this; it owns no timer. */
data class FishScanFrame(
    val stage: FishScanStage,
    val stageProgress: Float,
    /** null while S is not yet determined (photo stable, mask not ready). */
    val sElapsedMs: Long? = null,
    /** 0..1 along the real contour path; 1.0 = the ring is closed (K03). */
    val drawProgress: Float = 0f,
    /** 0..1 cyclic ring phase, always running while the shutter exists (K02, ~1.2s). */
    val shutterPhase: Float = 0f,
    /** 0..2: 0 no orbit yet, 1 after the first round, 2 after the second round. */
    val orbitProgress: Float = 0f,
    /** 1 while the first water-light round is travelling the contour, 2 during the second. */
    val orbitPass: Int = 0,
    /** 0..1 outward water retreat (K06). 1 = the real environment is fully gone. */
    val wave: Float = 0f,
    /**
     * K06 propagation coordinate R from the authored node table (V1.1 §2). Negative at the very
     * start, >0.34 once the front has left the viewport. This is what the overlay grows the ring with.
     */
    val waveR: Float = 0f,
    /** Crest brightness envelope over the same window; 0 before S+960 and after S+1220. */
    val waveGain: Float = 0f,
    /** 1.0 → scalePeak → 1.0. One bounce, never repeated (K07/K08). */
    val fishScale: Float = 1f,
    /** 0..1 crystal shutter disassembly (K09); 1 = gone, the ink takes over. */
    val shutterBreak: Float = 0f,
    /** 0..1 ink glyph fill (K10). 1 = the whole name is actually painted. */
    val ink: Float = 0f,
    /** 0..1 single celebration burst, fired once when the ink completes. */
    val confetti: Float = 0f,
    /** 0..1 handoff progress (K11). */
    val transition: Float = 0f,
    /** ms since the shutter activation (P). Water relief runs on continuous time, never restarts. */
    val shutterAgeMs: Long = 0L,
    /** True only while this scene owns the single visible name. */
    val nameVisible: Boolean = false,
) {
    val shutterVisible: Boolean get() = shutterBreak < 0.999f
}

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

    /**
     * Render-ms → real-ms for the S/R/H schedule. At scale 1 this is the identity; at 0.1 a
     * 1680ms beat waits 16800ms of wall clock, so a dilated capture run keeps the same order
     * (contour → orbit → wave → scale → break → ink → hold) instead of tearing early.
     */
    private fun scheduleReal(ms: Long): Long =
        if (renderTimeScale == 1f || ms <= 0L) ms else (ms / renderTimeScale).toLong()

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
    /** First frame where the ink was actually complete; drives the single confetti burst. */
    private var confettiAnchorAtMs: Long = -1L

    val maskReady: Boolean get() = maskReadyAtMs >= 0L
    val classifierReady: Boolean get() = classifierReadyAtMs >= 0L

    /** S is late-bound: a mask that arrives at T0+1500ms starts drawing on the next frame. */
    private fun ensureSchedule() {
        if (t0AtMs < 0L || maskReadyAtMs < 0L) return
        if (sAtMs < 0L) sAtMs = max(t0AtMs + scheduleReal(timeline.photoStableMinimumMs), maskReadyAtMs)
        if (sAtMs >= 0L && classifierReadyAtMs >= 0L && rAtMs < 0L) {
            rAtMs = max(sAtMs + scheduleReal(timeline.scanToBreakMs), classifierReadyAtMs)
        }
        if (rAtMs >= 0L && resultPreparedAtMs >= 0L && nameStableAtMs >= 0L && hAtMs < 0L) {
            hAtMs = maxOf(
                rAtMs + scheduleReal(timeline.revealTotalMs),
                nameStableAtMs + scheduleReal(timeline.inkHoldMs),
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

    /** The frame where the species name was actually painted in full for the first time. */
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

    /** Continuous time since the shutter activation, in ms; the water model never restarts. */
    private fun shutterAge(nowMs: Long): Long =
        if (t0AtMs < 0L) 0L else render((nowMs - t0AtMs).coerceAtLeast(0L))

    fun frame(nowMs: Long): FishScanFrame {
        ensureSchedule()
        val s = sAtMs
        if (s < 0L) {
            return FishScanFrame(
                stage = if (t0AtMs < 0L) FishScanStage.CAPTURE_READY else FishScanStage.PHOTO_STABLE,
                stageProgress = 0f,
                // The shutter must already be idling while inference runs (K02).
                shutterPhase = if (t0AtMs < 0L) 0f
                else ((render((nowMs - t0AtMs).coerceAtLeast(0L)) % 1200L) / 1200f),
                shutterAgeMs = shutterAge(nowMs),
            )
        }
        // Nothing is painted one frame before S: the photo is simply held.
        if (nowMs < s) {
            return FishScanFrame(
                stage = FishScanStage.PHOTO_STABLE,
                stageProgress = 0f,
                shutterPhase = ((render((nowMs - t0AtMs).coerceAtLeast(0L)) % 1200L) / 1200f),
                shutterAgeMs = shutterAge(nowMs),
            )
        }
        val t = render((nowMs - s).coerceAtLeast(0L))

        val drawProgress = (t.toFloat() / timeline.contourDrawMs).coerceIn(0f, 1f)

        val orbitPass = when {
            t < timeline.orbitOneStartMs -> 0
            t < timeline.orbitOneEndMs -> 1
            t < timeline.orbitTwoStartMs -> 1
            t < timeline.orbitTwoEndMs -> 2
            else -> 2
        }
        val orbitProgress = when {
            t < timeline.orbitOneStartMs -> 0f
            t < timeline.orbitOneEndMs ->
                ((t - timeline.orbitOneStartMs).toFloat() / (timeline.orbitOneEndMs - timeline.orbitOneStartMs))
            t < timeline.orbitTwoStartMs -> 1f
            t < timeline.orbitTwoEndMs ->
                1f + ((t - timeline.orbitTwoStartMs).toFloat() / (timeline.orbitTwoEndMs - timeline.orbitTwoStartMs))
            else -> 2f
        }.coerceIn(0f, 2f)

        val wave = ((t - timeline.waveStartMs).toFloat() / (timeline.waveEndMs - timeline.waveStartMs))
            .coerceIn(0f, 1f)
        // K06: the ring grows on the authored R curve, not on a linear 0..1 slide, so 1130ms and the
        // last 40ms both land where the design lab puts them.
        val waveElapsed = t.toFloat() - timeline.waveStartMs
        val waveR = FishScanWaveProfile.phaseR(waveElapsed)
        val waveGain = FishScanWaveProfile.crestGain(t.toFloat())

        val peak = timeline.scalePeak
        val fishScale = when {
            t < timeline.scaleUpStartMs -> 1f
            t < timeline.scalePeakMs -> 1f + (peak - 1f) *
                timelineOutCubic((t - timeline.scaleUpStartMs).toFloat() / (timeline.scalePeakMs - timeline.scaleUpStartMs))
            t < timeline.scaleDownEndMs -> {
                val p = (t - timeline.scalePeakMs).toFloat() / (timeline.scaleDownEndMs - timeline.scalePeakMs)
                1f + (peak - 1f) * (1f - timelineInOutSine(p))
            }
            else -> 1f
        }

        // K09–K10 run on R, not on S: a late classifier waits at the settled 100% frame instead of
        // tearing the shutter apart while the species is still unknown, and then plays exactly once.
        val breakElapsed = rAtMs.let { if (it < 0L) -1L else render((nowMs - it).coerceAtLeast(0L)) }
        val breakMs = timeline.shutterBreakEndMs - timeline.shutterBreakStartMs
        val inkMs = (timeline.inkFormEndMs - timeline.inkFormStartMs).coerceAtLeast(1L)
        val shutterBreak = if (breakElapsed < 0L) 0f
        else (breakElapsed.toFloat() / breakMs.toFloat()).coerceIn(0f, 1f)
        val ink = if (breakElapsed < 0L) 0f
        else ((breakElapsed - breakMs).toFloat() / inkMs.toFloat()).coerceIn(0f, 1f)
        // The celebration is anchored to the frame where the ink actually finished, so a slow frame
        // budget can never skip the burst entirely: the burst is driven by frames, not by wall maths.
        if (breakElapsed >= breakMs + inkMs && confettiAnchorAtMs < 0L) confettiAnchorAtMs = nowMs
        val confetti = if (confettiAnchorAtMs < 0L) 0f
        else ((render((nowMs - confettiAnchorAtMs).coerceAtLeast(0L)).toFloat() + 16f) / timeline.confettiMs)
            .coerceIn(0f, 1f)
            .let { if (it >= 1f) 0f else it }

        val h = hAtMs
        val transition = if (h < 0L) 0f
        else (render((nowMs - h).coerceAtLeast(0L)).toFloat() / timeline.resultTransitionMs).coerceIn(0f, 1f)

        val stage = when {
            t < timeline.contourDrawMs -> FishScanStage.CONTOUR_DRAWING
            t < timeline.orbitTwoEndMs -> FishScanStage.WATER_LIGHT_ORBIT
            t < timeline.waveEndMs -> FishScanStage.WATER_RETREAT
            t < timeline.scalePeakMs -> FishScanStage.FISH_SCALING
            t < timeline.scaleDownEndMs -> FishScanStage.FISH_SETTLED
            breakElapsed < 0L -> FishScanStage.FISH_SETTLED
            breakElapsed < breakMs -> FishScanStage.SHUTTER_DISASSEMBLY
            breakElapsed < breakMs + inkMs -> FishScanStage.INK_FORMING
            transition <= 0f -> FishScanStage.INK_HOLD
            transition < 1f -> FishScanStage.RESULT_TRANSITION
            else -> FishScanStage.RESULT_READY
        }

        val stageProgress = when (stage) {
            FishScanStage.CONTOUR_DRAWING -> drawProgress
            FishScanStage.WATER_LIGHT_ORBIT -> orbitProgress / 2f
            FishScanStage.WATER_RETREAT -> wave
            FishScanStage.FISH_SCALING ->
                ((t - timeline.scaleUpStartMs).toFloat() / (timeline.scalePeakMs - timeline.scaleUpStartMs)).coerceIn(0f, 1f)
            FishScanStage.FISH_SETTLED ->
                ((t - timeline.scalePeakMs).toFloat() / (timeline.scaleDownEndMs - timeline.scalePeakMs)).coerceIn(0f, 1f)
            FishScanStage.SHUTTER_DISASSEMBLY -> shutterBreak
            FishScanStage.INK_FORMING -> ink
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
            wave = wave,
            waveR = waveR,
            waveGain = waveGain,
            fishScale = fishScale,
            shutterBreak = shutterBreak,
            ink = ink,
            confetti = confetti,
            transition = transition,
            nameVisible = ink >= 1f && transition < 0.35f,
            shutterAgeMs = shutterAge(nowMs),
        )
    }
}

private fun timelineOutCubic(p: Float): Float {
    val x = p.coerceIn(0f, 1f)
    val inv = 1f - x
    return 1f - inv * inv * inv
}

private fun timelineInOutSine(p: Float): Float {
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

@Suppress("unused")
private fun unusedSin(x: Float): Float = sin(x)
