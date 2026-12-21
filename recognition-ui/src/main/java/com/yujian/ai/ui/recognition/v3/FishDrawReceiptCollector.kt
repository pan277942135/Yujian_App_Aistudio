package com.yujian.ai.ui.recognition.v3

/**
 * Single-thread, single-attempt two-loop draw receipt collector (`KF00 V2.2` §01.2–§01.3).
 *
 * Call [issued] ONLY after a real, non-empty, visible advancing `headSeg` stroke is actually
 * issued by `FishScanRevealOverlay.drawR4TwoLoopPerimeter`. Never call for synthetic replay,
 * pass-2 dimmed base stroke, off-screen/zero-alpha draws, or forced closure.
 *
 * Conservative pass criteria:
 * - Each pass (1 and 2) must record >= 3 distinct ordered frames hitting:
 *   early `(0.002, 0.35]`, mid `(0.35, 0.80)`, late `[0.95, 1.0]`.
 * - Monotonic frame序号, monotonic pass (1 -> 2), monotonic progress `p >= peak`.
 * - Pass 2's first frame must be strictly after Pass 1's last frame.
 * - Any invalid value, regression, mismatched key, or cancel permanently invalidates this attempt.
 */
class FishDrawReceiptCollector(private val binding: String) {

    data class PassReceipt(
        val firstFrame: Long,
        val earlyFrame: Long,
        val midFrame: Long,
        val lateFrame: Long,
        val lastFrame: Long,
        val frameCount: Int,
        val peakProgress: Float,
        val earlyAlpha: Float,
        val midAlpha: Float,
        val lateAlpha: Float,
    ) {
        fun isValid(): Boolean =
            frameCount >= 3 &&
                firstFrame >= 0L &&
                earlyFrame >= 0L &&
                earlyFrame < midFrame &&
                midFrame < lateFrame &&
                lastFrame >= lateFrame &&
                peakProgress.isFinite() &&
                peakProgress >= MIN_PEAK_PROGRESS &&
                earlyAlpha.isFinite() && earlyAlpha > MIN_EFFECTIVE_ALPHA &&
                midAlpha.isFinite() && midAlpha > MIN_EFFECTIVE_ALPHA &&
                lateAlpha.isFinite() && lateAlpha > MIN_EFFECTIVE_ALPHA
    }

    data class TwoLoopReceipt(
        val bindingKey: String,
        val pass1: PassReceipt,
        val pass2: PassReceipt,
        val submittedAtMs: Long,
    ) {
        fun isValid(): Boolean =
            bindingKey.isNotBlank() &&
                pass1.isValid() &&
                pass2.isValid() &&
                pass1.lastFrame < pass2.firstFrame
    }

    private class Bucket {
        var first = -1L
        var last = -1L
        var frames = 0
        var early = -1L
        var mid = -1L
        var late = -1L
        var ea = 0f
        var ma = 0f
        var la = 0f
        var peak = 0f

        fun snapshot() = PassReceipt(first, early, mid, late, last, frames, peak, ea, ma, la)

        fun ok(): Boolean =
            frames >= 3 &&
                early >= 0L &&
                early < mid &&
                mid < late &&
                peak >= MIN_PEAK_PROGRESS &&
                ea > MIN_EFFECTIVE_ALPHA &&
                ma > MIN_EFFECTIVE_ALPHA &&
                la > MIN_EFFECTIVE_ALPHA
    }

    private val buckets = arrayOf(Bucket(), Bucket())
    private var invalid = binding.isBlank()
    private var sealed = false
    private var currentPass = 0
    private var lastFrame = -1L
    private var rejectReason: String? = if (binding.isBlank()) "BLANK_BINDING" else null

    val isInvalid: Boolean get() = invalid
    val lastRejectReason: String? get() = rejectReason

    fun cancel(reason: String = "CANCELLED") {
        if (!invalid) rejectReason = reason
        invalid = true
    }

    fun issued(
        key: String,
        frameSeq: Long,
        pass: Int,
        p: Float,
        alpha: Float,
        visible: Boolean,
    ) {
        if (sealed || invalid) return
        if (key != binding || pass !in 1..2 || frameSeq < 0L ||
            !p.isFinite() || !alpha.isFinite() ||
            p !in 0f..1f || alpha !in 0f..1f
        ) {
            cancel("INVALID_INPUT")
            return
        }
        if (!visible || alpha <= MIN_EFFECTIVE_ALPHA || p <= MIN_PROGRESS_FLOOR) return
        if (frameSeq < lastFrame || pass < currentPass || pass > currentPass + 1) {
            cancel("OUT_OF_ORDER")
            return
        }
        if (frameSeq == lastFrame) {
            // Multiple strokes within the same frame collapse to one; changing pass on the same frame fails.
            if (currentPass != pass) cancel("SAME_FRAME_PASS_JUMP")
            return
        }
        val b = buckets[pass - 1]
        if (p < b.peak) {
            cancel("PROGRESS_REGRESSION")
            return
        }
        lastFrame = frameSeq
        currentPass = pass
        if (b.frames == 0) b.first = frameSeq
        b.last = frameSeq
        b.frames++
        b.peak = p
        when {
            p <= EARLY_MAX_PROGRESS && b.early < 0L -> {
                b.early = frameSeq
                b.ea = alpha
            }
            p > EARLY_MAX_PROGRESS && p < MID_MAX_PROGRESS && b.mid < 0L -> {
                b.mid = frameSeq
                b.ma = alpha
            }
            p >= MIN_PEAK_PROGRESS && b.late < 0L -> {
                b.late = frameSeq
                b.la = alpha
            }
        }
    }

    /** Seals the collector once. Returns an immutable [TwoLoopReceipt] only if both loops passed. */
    fun seal(key: String, submittedAtMs: Long): TwoLoopReceipt? {
        if (sealed) return null
        sealed = true
        if (key != binding) {
            rejectReason = "KEY_MISMATCH"
            return null
        }
        if (invalid) return null
        val p1 = buckets[0]
        val p2 = buckets[1]
        if (!p1.ok()) {
            rejectReason = "PASS1_MISSING"
            return null
        }
        if (!p2.ok()) {
            rejectReason = "PASS2_MISSING"
            return null
        }
        if (p1.last >= p2.first) {
            rejectReason = "PASS_OVERLAP"
            return null
        }
        return TwoLoopReceipt(
            bindingKey = binding,
            pass1 = p1.snapshot(),
            pass2 = p2.snapshot(),
            submittedAtMs = submittedAtMs,
        )
    }

    companion object {
        const val MIN_EFFECTIVE_ALPHA = 0.01f
        const val MIN_PROGRESS_FLOOR = 0.002f
        const val EARLY_MAX_PROGRESS = 0.35f
        const val MID_MAX_PROGRESS = 0.80f
        const val MIN_PEAK_PROGRESS = 0.95f
    }
}
