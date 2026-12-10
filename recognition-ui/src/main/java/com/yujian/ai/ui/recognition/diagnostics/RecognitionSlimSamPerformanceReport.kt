package com.yujian.ai.ui.recognition.diagnostics

import com.yujian.ai.ai.subject.SlimSamRuntimeEvent
import org.json.JSONArray
import org.json.JSONObject

/**
 * Derives the R2.3 performance reports from the *real* SlimSAM timing events.
 *
 * Everything here is arithmetic over captured rows — nothing is synthesised. When an event family is
 * absent the report says so explicitly (`status = "NO_DATA"` plus the missing reason) instead of
 * emitting a zero-filled PASS, because a fabricated zero would silently hide a broken capture chain.
 */
object RecognitionSlimSamPerformanceReport {

    const val STATUS_COMPLETE = "COMPLETE"
    const val STATUS_PARTIAL = "PARTIAL"
    const val STATUS_NO_DATA = "NO_DATA"

    /** Family prefixes recorded by `SlimSamSegmenter.recordTiming`. */
    private const val FAMILY_ENCODER = "VISION_ENCODER"
    private const val FAMILY_DECODER = "MASK_DECODER"
    private const val FAMILY_PREPROCESS = "PHOTO_PREPROCESS"
    private const val FAMILY_MUTEX = "RUNTIME_MUTEX"
    private const val FAMILY_CACHE = "EMBEDDING_CACHE"
    private const val FAMILY_PHOTO_EMBEDDING = "PHOTO_EMBEDDING"

    /**
     * Splits the captured timings into per-stage numbers.
     *
     * `TOTAL` rows are preferred for stage duration when present, because they bracket the stage as
     * the runtime sees it; overlapping sub-steps are reported separately and never summed into the
     * total (which would double-count nesting).
     */
    fun stageBreakdown(events: List<SlimSamRuntimeEvent>): JSONObject {
        val byStage = events.groupBy { it.stageName }
        val stages = JSONArray()
        byStage.toSortedMap().forEach { (stage, rows) ->
            val node = JSONObject()
                .put("stage", stage)
                .put("eventCount", rows.size)
                .put("totalDurationMs", rows.filter { it.eventName.endsWith("_TOTAL") }.sumOf { it.durationMs })
                .put("maxDurationMs", rows.maxOfOrNull { it.durationMs } ?: 0.0)
                .put("sumDurationMs", rows.sumOf { it.durationMs })
            val events = JSONArray()
            rows.sortedBy { it.startUptimeNs }.forEach { row ->
                events.put(
                    JSONObject()
                        .put("eventName", row.eventName)
                        .put("durationMs", row.durationMs)
                        .put("result", row.result)
                        .put("threadName", row.threadName),
                )
            }
            node.put("events", events)
            stages.put(node)
        }
        return JSONObject()
            .put("schemaVersion", 1)
            .put("reportKind", "STAGE_BREAKDOWN")
            .put("status", if (events.isEmpty()) STATUS_NO_DATA else STATUS_COMPLETE)
            .put("note", if (events.isEmpty()) "No SlimSAM timing events captured for this Attempt" else JSONObject.NULL)
            .put("eventCount", events.size)
            .put("stageCount", byStage.size)
            .put("stages", stages)
    }

    /**
     * Separates Vision Encoder from Mask Decoder cost.
     *
     * The R2.2 baseline collapsed both into one opaque number, which made "13.6s" unusable for
     * deciding where to optimise. A Q8-quantised model file is not evidence of an INT8 execution
     * path, so the sub-steps of each stage are reported individually.
     */
    fun encoderDecoderAnalysis(events: List<SlimSamRuntimeEvent>): JSONObject {
        val encoder = events.filter { it.stageName == FAMILY_ENCODER }
        val decoder = events.filter { it.stageName == FAMILY_DECODER }
        val preprocess = events.filter { it.stageName == FAMILY_PREPROCESS }
        return JSONObject()
            .put("schemaVersion", 1)
            .put("reportKind", "ENCODER_DECODER_ANALYSIS")
            .put("status", when {
                encoder.isEmpty() && decoder.isEmpty() -> STATUS_NO_DATA
                encoder.isEmpty() || decoder.isEmpty() -> STATUS_PARTIAL
                else -> STATUS_COMPLETE
            })
            .put("encoder", stageSummary(encoder))
            .put("decoder", stageSummary(decoder))
            .put("preprocess", stageSummary(preprocess))
            .put(
                "encoderRunTotalMs",
                encoder.filter { it.eventName.endsWith("_TOTAL") }.sumOf { it.durationMs },
            )
            .put(
                "decoderRunTotalMs",
                decoder.filter { it.eventName.endsWith("_TOTAL") }.sumOf { it.durationMs },
            )
    }

    /**
     * Quantifies queue time that the R2.3 lock removal was meant to eliminate.
     *
     * `prepareMutexWaitMs` / `generateMutexWaitMs` are read from the `MUTEX_WAIT_START` →
     * `MUTEX_ACQUIRED` pair. Rows tagged `NO_OUTER_LOCK` / `BYPASSED_STATELESS_ENTRY` are reported
     * separately so a zero wait can never be mistaken for a silently missing measurement.
     */
    fun mutexWaitAnalysis(events: List<SlimSamRuntimeEvent>): JSONObject {
        val mutexRows = events.filter { it.stageName == FAMILY_MUTEX }
        val waits = mutexRows.filter { it.eventName.contains("WAIT") }
        val acquired = mutexRows.filter { it.eventName.contains("ACQUIRED") }
        val outerLockBypassed = mutexRows.count {
            it.result == "NO_OUTER_LOCK" || it.result == "BYPASSED_STATELESS_ENTRY"
        }
        val unpaired = (waits.size - acquired.size).coerceAtLeast(0)
        return JSONObject()
            .put("schemaVersion", 1)
            .put("reportKind", "MUTEX_WAIT_ANALYSIS")
            .put("status", when {
                mutexRows.isEmpty() -> STATUS_NO_DATA
                unpaired > 0 -> STATUS_PARTIAL
                else -> STATUS_COMPLETE
            })
            .put("policy", "OUTER_OPERATION_MUTEX_REMOVED_NATIVE_GATE_SERIALIZES_RUNS")
            .put("mutexWaitEventCount", waits.size)
            .put("mutexAcquiredEventCount", acquired.size)
            .put("unpairedWaitCount", unpaired)
            .put("outerLockBypassedRowCount", outerLockBypassed)
            .put("maxObservedWaitMs", acquired.maxOfOrNull { it.durationMs } ?: 0.0)
            .put("sumObservedWaitMs", acquired.sumOf { it.durationMs })
            .put(
                "note",
                if (mutexRows.isEmpty()) {
                    "No RUNTIME_MUTEX rows captured; wait time is unknown, not zero"
                } else JSONObject.NULL,
            )
    }

    /**
     * Proves the "same photo encoded at most once" contract from captured cache rows.
     *
     * `HIT + MISS` is bounded by the encoder execution count: one MISS per real Encoder run.
     */
    fun cacheAnalysis(events: List<SlimSamRuntimeEvent>): JSONObject {
        val cacheRows = events.filter { it.stageName == FAMILY_CACHE }
        val hits = cacheRows.count { it.eventName.contains("HIT") }
        val misses = cacheRows.count { it.eventName.contains("MISS") }
        val evictions = cacheRows.count { it.eventName.contains("EVICT") }
        val embeddingReady = events.count {
            it.stageName == FAMILY_PHOTO_EMBEDDING && it.eventName.contains("EMBEDDING_READY")
        }
        val encoderRuns = events.count {
            it.stageName == FAMILY_ENCODER && it.eventName.endsWith("_TOTAL")
        }
        return JSONObject()
            .put("schemaVersion", 1)
            .put("reportKind", "CACHE_ANALYSIS")
            .put("status", if (cacheRows.isEmpty() && encoderRuns == 0) STATUS_NO_DATA else STATUS_COMPLETE)
            .put("cacheHitCount", hits)
            .put("cacheMissCount", misses)
            .put("cacheEvictCount", evictions)
            .put("photoEmbeddingReadyCount", embeddingReady)
            .put("encoderRunCount", encoderRuns)
            .put(
                "duplicateEncoderRunCount",
                (encoderRuns - misses).coerceAtLeast(0),
            )
            .put("identityRuleKept", "CACHE_KEY_RETAINS_SESSION_AND_ATTEMPT")
    }

    /**
     * Before/after comparison against the R2.2 field baseline.
     *
     * The "after" side is this Attempt's measured numbers. The "before" side is the historical field
     * evidence and is labelled as historical so it can never be reported as a live measurement.
     */
    fun beforeAfterComparison(
        events: List<SlimSamRuntimeEvent>,
        currentMaskTotalMs: Double?,
        currentRecognitionDurationMs: Long?,
    ): JSONObject {
        val encoderTotal = events.filter {
            it.stageName == FAMILY_ENCODER && it.eventName.endsWith("_TOTAL")
        }.sumOf { it.durationMs }
        val decoderTotal = events.filter {
            it.stageName == FAMILY_DECODER && it.eventName.endsWith("_TOTAL")
        }.sumOf { it.durationMs }
        val measuredMask = currentMaskTotalMs ?: encoderTotal.takeIf { it > 0.0 }
        return JSONObject()
            .put("schemaVersion", 1)
            .put("reportKind", "BEFORE_AFTER_COMPARISON")
            .put("status", if (measuredMask == null) STATUS_NO_DATA else STATUS_PARTIAL)
            .put(
                "baseline",
                JSONObject()
                    .put("source", "R2.2_FIELD_EVIDENCE_c644662f")
                    .put("isHistorical", true)
                    .put("slimSamMaskDurationMs", 13_585.0)
                    .put("slimSamStartMs", 727.0)
                    .put("maskReadyMs", 14_312.0)
                    .put("pathToFishWaitMs", 12_858.0)
                    .put("recognitionDurationMs", 27_314.0),
            )
            .put(
                "current",
                JSONObject()
                    .put("source", "THIS_ATTEMPT_MEASURED")
                    .put("isHistorical", false)
                    .put("encoderRunTotalMs", encoderTotal)
                    .put("decoderRunTotalMs", decoderTotal)
                    .put("maskTotalMs", measuredMask ?: JSONObject.NULL)
                    .put("recognitionDurationMs", currentRecognitionDurationMs ?: JSONObject.NULL),
            )
            .put(
                "note",
                "Encoder/Decoder split only exists from R2.3 onward; the R2.2 baseline has a single " +
                    "combined figure, so the split cannot be back-filled.",
            )
    }

    /**
     * Machine-checks the R2.3 acceptance targets instead of asserting them in prose.
     *
     * Each target is reported with the value that was actually measured and an explicit verdict.
     * A target whose input family was never captured is `NOT_MEASURED`, never `PASS` — a fabricated
     * pass is worse than an honest gap because it hides a broken capture chain.
     */
    fun acceptanceTargets(
        events: List<SlimSamRuntimeEvent>,
        maskDurationsMs: List<Double>,
        recognitionDurationsMs: List<Long>,
    ): JSONObject {
        fun percentile(values: List<Double>, p: Double): Double? {
            if (values.isEmpty()) return null
            val sorted = values.sorted()
            if (sorted.size == 1) return sorted.first()
            val rank = (p / 100.0) * (sorted.size - 1)
            val low = rank.toInt().coerceIn(0, sorted.size - 1)
            val high = (low + 1).coerceAtMost(sorted.size - 1)
            return sorted[low] + (sorted[high] - sorted[low]) * (rank - low)
        }

        val encoderRuns = events.count { it.stageName == FAMILY_ENCODER && it.eventName.endsWith("_TOTAL") }
        val cacheMisses = events.count {
            it.stageName == FAMILY_CACHE && it.eventName.contains("MISS")
        }
        val duplicateEncoderRuns = (encoderRuns - cacheMisses).coerceAtLeast(0)
        val wrongIdentityHits = events.count {
            it.stageName == FAMILY_CACHE && it.eventName.contains("HIT") && it.result == "IDENTITY_MISMATCH"
        }
        val unpairedMutex = (
            events.count { it.stageName == FAMILY_MUTEX && it.eventName.contains("WAIT") } -
                events.count { it.stageName == FAMILY_MUTEX && it.eventName.contains("ACQUIRED") }
            ).coerceAtLeast(0)

        val p50 = percentile(maskDurationsMs, 50.0)
        val p95 = percentile(maskDurationsMs, 95.0)
        val targets = JSONArray()
        fun target(name: String, budget: String, measured: Any?, pass: Boolean?) {
            targets.put(
                JSONObject()
                    .put("target", name)
                    .put("budget", budget)
                    .put("measured", measured ?: JSONObject.NULL)
                    .put("verdict", when (pass) {
                        null -> "NOT_MEASURED"
                        true -> "PASS"
                        false -> "FAIL"
                    }),
            )
        }
        target("SLIMSAM_MASK_P50_MS", "<= 10000", p50, p50?.let { it <= 10_000.0 })
        target("SLIMSAM_MASK_P95_MS", "<= 12000", p95, p95?.let { it <= 12_000.0 })
        target(
            "SAME_ATTEMPT_DUPLICATE_ENCODER_RUNS", "== 0", duplicateEncoderRuns,
            if (encoderRuns == 0 && cacheMisses == 0) null else duplicateEncoderRuns == 0,
        )
        target(
            "WRONG_CACHE_IDENTITY_HITS", "== 0", wrongIdentityHits,
            if (events.none { it.stageName == FAMILY_CACHE }) null else wrongIdentityHits == 0,
        )
        target(
            "UNEXPLAINED_MUTEX_WAITS", "== 0", unpairedMutex,
            if (events.none { it.stageName == FAMILY_MUTEX }) null else unpairedMutex == 0,
        )
        val measuredCount = (0 until targets.length())
            .count { targets.getJSONObject(it).getString("verdict") != "NOT_MEASURED" }
        val failedCount = (0 until targets.length())
            .count { targets.getJSONObject(it).getString("verdict") == "FAIL" }
        return JSONObject()
            .put("schemaVersion", 1)
            .put("reportKind", "ACCEPTANCE_TARGETS")
            .put("status", when {
                measuredCount == 0 -> STATUS_NO_DATA
                failedCount > 0 -> STATUS_PARTIAL
                measuredCount < targets.length() -> STATUS_PARTIAL
                else -> STATUS_COMPLETE
            })
            .put("sampleCount", maskDurationsMs.size)
            .put("recognitionSampleCount", recognitionDurationsMs.size)
            .put("failedTargetCount", failedCount)
            .put("notMeasuredTargetCount", targets.length() - measuredCount)
            .put("targets", targets)
            .put(
                "note",
                "Device runtime data is required for P50/P95; JVM tests can only prove the " +
                    "duplicate-encoder, cache-identity and mutex-pairing invariants.",
            )
    }

    private fun stageSummary(rows: List<SlimSamRuntimeEvent>): JSONObject {
        val events = JSONArray()
        rows.sortedBy { it.startUptimeNs }.forEach { row ->
            events.put(
                JSONObject()
                    .put("eventName", row.eventName)
                    .put("durationMs", row.durationMs)
                    .put("result", row.result)
                    .put("threadName", row.threadName)
                    .put("startUptimeNs", row.startUptimeNs)
                    .put("endUptimeNs", row.endUptimeNs),
            )
        }
        return JSONObject()
            .put("eventCount", rows.size)
            .put("sumDurationMs", rows.sumOf { it.durationMs })
            .put("maxDurationMs", rows.maxOfOrNull { it.durationMs } ?: 0.0)
            .put("totalRowMs", rows.filter { it.eventName.endsWith("_TOTAL") }.sumOf { it.durationMs })
            .put("events", events)
    }
}
