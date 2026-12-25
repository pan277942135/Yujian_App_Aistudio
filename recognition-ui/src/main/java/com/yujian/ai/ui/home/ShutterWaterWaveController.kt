package com.yujian.ai.ui.home

import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import com.yujian.ai.ui.designsystem.components.R212CrystalSpec

/** Unified 3-state machine for the water wave beneath the global crystal shutter. */
enum class ShutterWaterWaveState {
    IDLE,
    ACTIVATED,
    DECAYING,
}

/** Source that initiated or continued the current shutter water wave cycle. */
enum class ShutterWaterWaveOrigin {
    NONE,
    EMPTY_HOME,
    NORMAL_HOME,
    CAMERA_SHUTTER,
    GALLERY_PICK,
    RETURN_HOME,
}

/** Immutable sample read by background water, camera shutter, and recognition overlays. */
data class ShutterWaterWaveSnapshot(
    val state: ShutterWaterWaveState,
    val origin: ShutterWaterWaveOrigin,
    val elapsedMs: Long,
    val phase: Float,
    val waveAlpha: Float,
    val reliefGain: Float,
    val waiting: Boolean,
    val reversing: Boolean,
)

/**
 * Frozen visual benchmark extracted from the approved Empty Home 540ms click water wave.
 * Both Empty Home, populated Home, real camera shutter clicks, gallery pick handoffs,
 * and recognition-wait decay share these exact timing and opacity constants.
 */
object ShutterWaterWaveSpec {
    const val TOTAL_DURATION_MS = 540L
    const val ACTIVATED_END_MS = 270L
    const val WAIT_RESIDUAL_GAIN = 0.08f
    const val ACTIVATED_RELIEF_PEAK = 0.42f
    const val REVEAL_HANDOFF_MS = 200f

    fun normalizedPhase(elapsedMs: Long): Float =
        (elapsedMs.toFloat() / TOTAL_DURATION_MS.toFloat()).coerceIn(0f, 1f)

    /** Reuses the exact frozen Empty Home wave opacity envelope byte-for-byte. */
    fun waveAlpha(phase: Float): Float = R212CrystalSpec.waveAlpha(phase)

    fun resolveState(elapsedMs: Long, reversing: Boolean = false): ShutterWaterWaveState = when {
        elapsedMs <= 0L || elapsedMs >= TOTAL_DURATION_MS -> ShutterWaterWaveState.IDLE
        reversing -> ShutterWaterWaveState.DECAYING
        elapsedMs < ACTIVATED_END_MS -> ShutterWaterWaveState.ACTIVATED
        else -> ShutterWaterWaveState.DECAYING
    }

    /**
     * Smooth WaterRelief gain for the crystal shutter rim & caustics.
     * - Primary wave (0..269ms) rises cleanly to [ACTIVATED_RELIEF_PEAK].
     * - Secondary decaying wave (270..539ms) attenuates naturally into [WAIT_RESIDUAL_GAIN]
     *   while waiting for recognition, or 0f on calm camera idle.
     */
    fun reliefGain(
        elapsedMs: Long,
        waiting: Boolean,
        reversing: Boolean = false,
    ): Float {
        val floor = if (waiting) WAIT_RESIDUAL_GAIN else 0f
        if (elapsedMs <= 0L || elapsedMs >= TOTAL_DURATION_MS) return floor
        val p = normalizedPhase(elapsedMs)
        val envelope = waveAlpha(p)
        if (reversing) {
            return maxOf(floor, envelope * ACTIVATED_RELIEF_PEAK * 0.55f)
        }
        val attack = R212CrystalSpec.ease(elapsedMs.toFloat(), 0f, 90f)
        val secondaryTaper = 1f - 0.45f * R212CrystalSpec.ease(elapsedMs.toFloat(), 180f, 320f)
        val dynamic = attack * secondaryTaper * envelope * ACTIVATED_RELIEF_PEAK
        return maxOf(floor, dynamic)
    }
}

/**
 * Single shared controller coordinating the global shutter water wave across Home,
 * Camera, Gallery pick, Recognition wait, and Formal reveal handoff.
 */
object ShutterWaterWaveController {
    val state = mutableStateOf(ShutterWaterWaveState.IDLE)
    val origin = mutableStateOf(ShutterWaterWaveOrigin.NONE)
    val elapsedMs = mutableLongStateOf(0L)
    val waitingMode = mutableStateOf(false)

    private var startedAtMs: Long = 0L
    private var reversing: Boolean = false
    private var reverseFromMs: Long = 0L
    private var active: Boolean = false

    fun trigger(
        source: ShutterWaterWaveOrigin,
        nowMs: Long = SystemClock.uptimeMillis(),
        reduceMotion: Boolean = false,
    ): ShutterWaterWaveSnapshot {
        if (reduceMotion) {
            reset()
            return sample(nowMs)
        }
        if (source == ShutterWaterWaveOrigin.NONE) {
            return sample(nowMs)
        }
        // Advance any active clock first so state checks reflect real monotonic progress.
        if (active) tick(nowMs)

        // Gallery pick continues an in-flight wave without restarting wave 1.
        if (source == ShutterWaterWaveOrigin.GALLERY_PICK && active && state.value != ShutterWaterWaveState.IDLE) {
            origin.value = source
            return sample(nowMs)
        }
        // Duplicate rapid navigation taps for the same origin do not stack or reset.
        if ((source == ShutterWaterWaveOrigin.EMPTY_HOME || source == ShutterWaterWaveOrigin.NORMAL_HOME) &&
            active && origin.value == source && state.value != ShutterWaterWaveState.IDLE
        ) {
            return sample(nowMs)
        }

        // Camera shutter clicks and fresh entries always activate immediately from 0ms.
        startedAtMs = nowMs
        reversing = false
        reverseFromMs = 0L
        active = true
        origin.value = source
        elapsedMs.longValue = 0L
        state.value = ShutterWaterWaveState.ACTIVATED
        return sample(nowMs)
    }

    fun triggerReturn(
        fromElapsedMs: Long,
        nowMs: Long = SystemClock.uptimeMillis(),
        reduceMotion: Boolean = false,
    ): ShutterWaterWaveSnapshot {
        if (reduceMotion) {
            reset()
            return sample(nowMs)
        }
        val clamped = fromElapsedMs.coerceIn(0L, ShutterWaterWaveSpec.TOTAL_DURATION_MS)
        if (clamped <= 0L) {
            reset()
            return sample(nowMs)
        }
        startedAtMs = nowMs
        reversing = true
        reverseFromMs = clamped
        active = true
        waitingMode.value = false
        origin.value = ShutterWaterWaveOrigin.RETURN_HOME
        elapsedMs.longValue = clamped
        state.value = ShutterWaterWaveSpec.resolveState(clamped, reversing = true)
        return sample(nowMs)
    }

    fun setWaiting(waiting: Boolean) {
        waitingMode.value = waiting
    }

    fun tick(nowMs: Long = SystemClock.uptimeMillis()): ShutterWaterWaveSnapshot {
        if (!active) {
            val waiting = waitingMode.value
            return ShutterWaterWaveSnapshot(
                state = ShutterWaterWaveState.IDLE,
                origin = ShutterWaterWaveOrigin.NONE,
                elapsedMs = 0L,
                phase = 0f,
                waveAlpha = 0f,
                reliefGain = if (waiting) ShutterWaterWaveSpec.WAIT_RESIDUAL_GAIN else 0f,
                waiting = waiting,
                reversing = false,
            )
        }
        val dt = (nowMs - startedAtMs).coerceAtLeast(0L)
        val currentElapsed = if (reversing) {
            (reverseFromMs - dt).coerceAtLeast(0L)
        } else {
            dt.coerceAtMost(ShutterWaterWaveSpec.TOTAL_DURATION_MS)
        }
        val resolved = ShutterWaterWaveSpec.resolveState(currentElapsed, reversing = reversing)
        elapsedMs.longValue = currentElapsed
        if (resolved == ShutterWaterWaveState.IDLE && (reversing || dt >= ShutterWaterWaveSpec.TOTAL_DURATION_MS)) {
            active = false
            reversing = false
            reverseFromMs = 0L
            origin.value = ShutterWaterWaveOrigin.NONE
            elapsedMs.longValue = 0L
            state.value = ShutterWaterWaveState.IDLE
        } else if (dt > 0L && currentElapsed > 0L) {
            state.value = resolved
        }
        val phase = ShutterWaterWaveSpec.normalizedPhase(elapsedMs.longValue)
        val waiting = waitingMode.value
        return ShutterWaterWaveSnapshot(
            state = state.value,
            origin = origin.value,
            elapsedMs = elapsedMs.longValue,
            phase = phase,
            waveAlpha = ShutterWaterWaveSpec.waveAlpha(phase),
            reliefGain = ShutterWaterWaveSpec.reliefGain(elapsedMs.longValue, waiting, reversing),
            waiting = waiting,
            reversing = reversing,
        )
    }

    /** Non-mutating read safe to invoke inside Compose DrawScope / Canvas. */
    fun sample(nowMs: Long = SystemClock.uptimeMillis()): ShutterWaterWaveSnapshot {
        val currentState = state.value
        val currentOrigin = origin.value
        val waiting = waitingMode.value
        val storedElapsed = elapsedMs.longValue
        if (!active && currentState == ShutterWaterWaveState.IDLE) {
            return ShutterWaterWaveSnapshot(
                state = ShutterWaterWaveState.IDLE,
                origin = ShutterWaterWaveOrigin.NONE,
                elapsedMs = 0L,
                phase = 0f,
                waveAlpha = 0f,
                reliefGain = if (waiting) ShutterWaterWaveSpec.WAIT_RESIDUAL_GAIN else 0f,
                waiting = waiting,
                reversing = false,
            )
        }
        val dt = (nowMs - startedAtMs).coerceAtLeast(0L)
        val computedElapsed = if (reversing) {
            (reverseFromMs - dt).coerceAtLeast(0L)
        } else {
            dt.coerceAtMost(ShutterWaterWaveSpec.TOTAL_DURATION_MS)
        }.takeIf { active } ?: storedElapsed
        val resolved = if (dt == 0L && !reversing && active) {
            ShutterWaterWaveState.ACTIVATED
        } else {
            ShutterWaterWaveSpec.resolveState(computedElapsed, reversing = reversing)
        }
        val phase = ShutterWaterWaveSpec.normalizedPhase(computedElapsed)
        return ShutterWaterWaveSnapshot(
            state = resolved,
            origin = if (resolved == ShutterWaterWaveState.IDLE) ShutterWaterWaveOrigin.NONE else currentOrigin,
            elapsedMs = computedElapsed,
            phase = phase,
            waveAlpha = ShutterWaterWaveSpec.waveAlpha(phase),
            reliefGain = ShutterWaterWaveSpec.reliefGain(computedElapsed, waiting, reversing),
            waiting = waiting,
            reversing = reversing,
        )
    }

    /** Non-mutating read of the exact frozen R24 fine ripple family for the current wave state. */
    fun fineRippleSample(
        nowMs: Long = SystemClock.uptimeMillis(),
        sMs: Float = -1f,
        idleWhenCalm: Boolean = false,
    ): R24FineRipple.Sample {
        val snap = sample(nowMs)
        return when {
            sMs >= 0f -> R24FineRipple.sample(ms = snap.elapsedMs.toFloat(), sMs = sMs, kind = "capture")
            snap.state == ShutterWaterWaveState.IDLE && !snap.waiting -> {
                if (idleWhenCalm) R24FineRipple.sample(ms = (nowMs % 60_000L).toFloat(), kind = "idle")
                else R24FineRipple.Sample(emptyList(), 0f)
            }
            snap.waiting && snap.state == ShutterWaterWaveState.IDLE -> {
                val waitMs = ShutterWaterWaveSpec.TOTAL_DURATION_MS + ((nowMs - startedAtMs).coerceAtLeast(0L))
                R24FineRipple.sample(ms = waitMs.toFloat(), sMs = -1f, kind = "capture")
            }
            else -> R24FineRipple.sample(ms = snap.elapsedMs.toFloat(), sMs = -1f, kind = "capture")
        }
    }

    /** Called when navigation finishes; preserves active camera shutter / gallery waves. */
    fun endNavigationWave() {
        when (origin.value) {
            ShutterWaterWaveOrigin.EMPTY_HOME,
            ShutterWaterWaveOrigin.NORMAL_HOME,
            ShutterWaterWaveOrigin.RETURN_HOME,
            -> reset(preserveWaiting = true)
            ShutterWaterWaveOrigin.CAMERA_SHUTTER,
            ShutterWaterWaveOrigin.GALLERY_PICK,
            ShutterWaterWaveOrigin.NONE,
            -> Unit
        }
    }

    fun reset(preserveWaiting: Boolean = false) {
        active = false
        reversing = false
        reverseFromMs = 0L
        startedAtMs = 0L
        elapsedMs.longValue = 0L
        origin.value = ShutterWaterWaveOrigin.NONE
        state.value = ShutterWaterWaveState.IDLE
        if (!preserveWaiting) {
            waitingMode.value = false
        }
    }
}
