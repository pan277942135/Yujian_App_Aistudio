package com.yujian.ai.ui.recognition.diagnostics

import com.yujian.ai.ai.subject.SlimSamRuntimeEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2.3 performance report derivation.
 *
 * These reports replaced the single opaque "SlimSAM 13.6s" figure with an Encoder/Decoder/lock/cache
 * split. The tests below pin the two properties that matter for trustworthiness:
 *  1. Numbers are pure arithmetic over captured rows.
 *  2. Absent data is reported as NO_DATA, never as a fabricated zero PASS.
 */
class RecognitionSlimSamPerformanceReportTest {

    @Test
    fun encoderAndDecoderAreReportedSeparatelyFromCapturedRows() {
        val events = listOf(
            event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 9_000.0),
            event("VISION_ENCODER", "ONNX_INPUT_TENSOR_CREATE", 120.0),
            event("MASK_DECODER", "MASK_DECODER_TOTAL", 420.0),
            event("MASK_DECODER", "MASK_DECODER_OUTPUT_READ", 30.0),
            event("PHOTO_PREPROCESS", "PHOTO_PREPROCESS_END", 85.0),
        )

        val report = RecognitionSlimSamPerformanceReport.encoderDecoderAnalysis(events)

        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_COMPLETE, report.getString("status"))
        assertEquals(9_000.0, report.getDouble("encoderRunTotalMs"), 0.001)
        assertEquals(420.0, report.getDouble("decoderRunTotalMs"), 0.001)
        // The encoder must not be silently folded into the decoder figure.
        assertTrue(
            report.getJSONObject("encoder").getDouble("totalRowMs") !=
                report.getJSONObject("decoder").getDouble("totalRowMs"),
        )
    }

    @Test
    fun missingDecoderRowsAreReportedAsPartialNotAsPass() {
        val report = RecognitionSlimSamPerformanceReport.encoderDecoderAnalysis(
            listOf(event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 9_000.0)),
        )
        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_PARTIAL, report.getString("status"))
        assertEquals(0, report.getJSONObject("decoder").getInt("eventCount"))
    }

    @Test
    fun emptyTimingSetIsDeclaredNoDataInsteadOfZeroPass() {
        val encoder = RecognitionSlimSamPerformanceReport.encoderDecoderAnalysis(emptyList())
        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_NO_DATA, encoder.getString("status"))

        val stage = RecognitionSlimSamPerformanceReport.stageBreakdown(emptyList())
        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_NO_DATA, stage.getString("status"))
        assertTrue(stage.getString("note").contains("No SlimSAM timing events"))

        val mutex = RecognitionSlimSamPerformanceReport.mutexWaitAnalysis(emptyList())
        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_NO_DATA, mutex.getString("status"))
        assertTrue(mutex.getString("note").contains("unknown, not zero"))
    }

    @Test
    fun mutexReportDistinguishesBypassedLockFromMissingMeasurement() {
        val events = listOf(
            event("RUNTIME_MUTEX", "MUTEX_WAIT_START", 0.0, result = "BYPASSED_STATELESS_ENTRY"),
            event("RUNTIME_MUTEX", "MUTEX_ACQUIRED", 0.4, result = "NO_OUTER_LOCK"),
            event("RUNTIME_MUTEX", "MUTEX_RELEASED", 9_000.0, result = "NO_OUTER_LOCK"),
        )
        val report = RecognitionSlimSamPerformanceReport.mutexWaitAnalysis(events)

        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_COMPLETE, report.getString("status"))
        // WAIT_START is tagged BYPASSED_STATELESS_ENTRY; ACQUIRED and RELEASED are tagged
        // NO_OUTER_LOCK. All three are post-R2.3 rows, so all three count as bypassed.
        assertEquals(3, report.getInt("outerLockBypassedRowCount"))
        assertEquals(1, report.getInt("mutexWaitEventCount"))
        assertEquals(0, report.getInt("unpairedWaitCount"))
        // Sub-second queueing is the post-R2.3 expectation; a multi-second value would mean the
        // outer mutex came back.
        assertTrue(report.getDouble("maxObservedWaitMs") < 1_000.0)
    }

    @Test
    fun unpairedMutexRowsAreFlaggedAsPartial() {
        val report = RecognitionSlimSamPerformanceReport.mutexWaitAnalysis(
            listOf(
                event("RUNTIME_MUTEX", "MUTEX_WAIT_START", 0.0),
                event("RUNTIME_MUTEX", "MUTEX_WAIT_START", 0.0),
                event("RUNTIME_MUTEX", "MUTEX_ACQUIRED", 5.0),
            ),
        )
        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_PARTIAL, report.getString("status"))
        assertEquals(1, report.getInt("unpairedWaitCount"))
    }

    @Test
    fun cacheReportProvesOneEncoderRunPerMissAndRetainsIdentityRule() {
        val events = listOf(
            event("EMBEDDING_CACHE", "EMBEDDING_CACHE_MISS", 0.0, result = "MISS"),
            event("PHOTO_EMBEDDING", "VISION_EMBEDDING_READY", 9_000.0),
            event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 9_000.0),
            event("EMBEDDING_CACHE", "EMBEDDING_CACHE_HIT", 0.2, result = "HIT"),
        )
        val report = RecognitionSlimSamPerformanceReport.cacheAnalysis(events)

        assertEquals(1, report.getInt("cacheHitCount"))
        assertEquals(1, report.getInt("cacheMissCount"))
        assertEquals(1, report.getInt("encoderRunCount"))
        assertEquals("no duplicate Encoder run", 0, report.getInt("duplicateEncoderRunCount"))
        // Removing session/attempt from the key would fabricate HITs across photos; the rule is
        // asserted so a future "optimization" cannot quietly break it.
        assertEquals("CACHE_KEY_RETAINS_SESSION_AND_ATTEMPT", report.getString("identityRuleKept"))
    }

    @Test
    fun beforeAfterComparisonLabelsBaselineAsHistorical() {
        val report = RecognitionSlimSamPerformanceReport.beforeAfterComparison(
            events = listOf(event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 9_000.0)),
            currentMaskTotalMs = 9_420.0,
            currentRecognitionDurationMs = 14_100L,
        )
        val baseline = report.getJSONObject("baseline")
        val current = report.getJSONObject("current")

        assertTrue(baseline.getBoolean("isHistorical"))
        assertEquals(13_585.0, baseline.getDouble("slimSamMaskDurationMs"), 0.001)
        assertEquals(27_314.0, baseline.getDouble("recognitionDurationMs"), 0.001)
        assertTrue(!current.getBoolean("isHistorical"))
        assertEquals(9_420.0, current.getDouble("maskTotalMs"), 0.001)
        assertEquals(14_100L, current.getLong("recognitionDurationMs"))
    }

    @Test
    fun stageBreakdownDoesNotDoubleCountNestedEvents() {
        val events = listOf(
            event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 9_000.0),
            event("VISION_ENCODER", "ONNX_INPUT_TENSOR_CREATE", 100.0),
            event("VISION_ENCODER", "INPUT_TENSOR_SHA256", 50.0),
        )
        val report = RecognitionSlimSamPerformanceReport.stageBreakdown(events)
        val stage = report.getJSONArray("stages").getJSONObject(0)

        // The stage total must stay the bracketed duration, not the sum of nested sub-steps.
        assertEquals(9_000.0, stage.getDouble("totalDurationMs"), 0.001)
        assertEquals(9_150.0, stage.getDouble("sumDurationMs"), 0.001)
    }

    private fun event(
        stageName: String,
        eventName: String,
        durationMs: Double,
        result: String = "PASS",
    ) = SlimSamRuntimeEvent(
        recognitionSessionId = "session",
        recognitionAttemptId = "attempt",
        imageId = "image",
        photoSha256 = "photo",
        modelSha256 = "model",
        stageName = stageName,
        eventName = eventName,
        startUptimeNs = 1_000_000L,
        endUptimeNs = 2_000_000L,
        durationMs = durationMs,
        threadName = "test",
        result = result,
    )
}
