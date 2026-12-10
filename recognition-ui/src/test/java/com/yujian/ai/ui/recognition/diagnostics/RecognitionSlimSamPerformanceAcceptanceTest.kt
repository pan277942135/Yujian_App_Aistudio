package com.yujian.ai.ui.recognition.diagnostics

import com.yujian.ai.ai.subject.SlimSamRuntimeEvent
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The acceptance report exists so R2.3 targets are checked by arithmetic, not by prose. The tests
 * below therefore focus on the honest-failure cases: an unmeasured target must never read as PASS.
 */
class RecognitionSlimSamPerformanceAcceptanceTest {

    private fun event(
        stage: String,
        name: String,
        durationMs: Double = 1.0,
        result: String = "READY",
    ) = SlimSamRuntimeEvent(
        recognitionSessionId = "s",
        recognitionAttemptId = "a",
        imageId = "i",
        photoSha256 = "sha",
        stageName = stage,
        eventName = name,
        startUptimeNs = 0L,
        endUptimeNs = (durationMs * 1_000_000).toLong(),
        durationMs = durationMs,
        threadName = "test",
        result = result,
    )

    private fun verdicts(report: JSONObject): Map<String, String> {
        val targets = report.getJSONArray("targets")
        return (0 until targets.length()).associate {
            val node = targets.getJSONObject(it)
            node.getString("target") to node.getString("verdict")
        }
    }

    @Test
    fun emptyCaptureReportsEveryTargetAsNotMeasured() {
        val report = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = emptyList(),
            maskDurationsMs = emptyList(),
            recognitionDurationsMs = emptyList(),
        )
        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_NO_DATA, report.getString("status"))
        assertTrue(verdicts(report).values.all { it == "NOT_MEASURED" })
        assertNotNull(report.getString("note"))
    }

    @Test
    fun maskLatencyWithinBudgetPasses() {
        val report = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = listOf(event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 4_000.0)),
            maskDurationsMs = listOf(8_000.0, 9_000.0, 9_500.0),
            recognitionDurationsMs = listOf(15_000L),
        )
        val verdict = verdicts(report)
        assertEquals("PASS", verdict["SLIMSAM_MASK_P50_MS"])
        assertEquals("PASS", verdict["SLIMSAM_MASK_P95_MS"])
    }

    @Test
    fun maskLatencyOverBudgetFailsInsteadOfBeingSoftened() {
        val report = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = listOf(event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 13_585.0)),
            maskDurationsMs = listOf(13_585.0, 14_312.0),
            recognitionDurationsMs = listOf(27_314L),
        )
        val verdict = verdicts(report)
        assertEquals("FAIL", verdict["SLIMSAM_MASK_P50_MS"])
        assertEquals("FAIL", verdict["SLIMSAM_MASK_P95_MS"])
        assertEquals(RecognitionSlimSamPerformanceReport.STATUS_PARTIAL, report.getString("status"))
        assertTrue(report.getInt("failedTargetCount") >= 2)
    }

    @Test
    fun duplicateEncoderRunIsCountedAgainstTheCacheMiss() {
        val report = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = listOf(
                event("EMBEDDING_CACHE", "EMBEDDING_CACHE_MISS"),
                event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 900.0),
                event("VISION_ENCODER", "VISION_ENCODER_TOTAL", 950.0),
            ),
            maskDurationsMs = listOf(5_000.0),
            recognitionDurationsMs = listOf(9_000L),
        )
        val duplicate = report.getJSONArray("targets")
            .let { arr ->
                (0 until arr.length()).map { arr.getJSONObject(it) }
                    .first { it.getString("target") == "SAME_ATTEMPT_DUPLICATE_ENCODER_RUNS" }
            }
        assertEquals(1, duplicate.getInt("measured"))
        assertEquals("FAIL", duplicate.getString("verdict"))
    }

    @Test
    fun pairedMutexWaitPassesAndUnpairedWaitFails() {
        val paired = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = listOf(
                event("RUNTIME_MUTEX", "MUTEX_WAIT_START", 0.0, "BYPASSED_STATELESS_ENTRY"),
                event("RUNTIME_MUTEX", "MUTEX_ACQUIRED", 0.0, "NO_OUTER_LOCK"),
            ),
            maskDurationsMs = listOf(5_000.0),
            recognitionDurationsMs = listOf(9_000L),
        )
        assertEquals("PASS", verdicts(paired)["UNEXPLAINED_MUTEX_WAITS"])

        val unpaired = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = listOf(
                event("RUNTIME_MUTEX", "MUTEX_WAIT_START", 0.0, "BYPASSED_STATELESS_ENTRY"),
            ),
            maskDurationsMs = listOf(5_000.0),
            recognitionDurationsMs = listOf(9_000L),
        )
        assertEquals("FAIL", verdicts(unpaired)["UNEXPLAINED_MUTEX_WAITS"])
    }

    @Test
    fun wrongIdentityCacheHitIsCounted() {
        val report = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = listOf(
                event("EMBEDDING_CACHE", "EMBEDDING_CACHE_HIT", 1.0, "IDENTITY_MISMATCH"),
            ),
            maskDurationsMs = listOf(5_000.0),
            recognitionDurationsMs = listOf(9_000L),
        )
        assertEquals("FAIL", verdicts(report)["WRONG_CACHE_IDENTITY_HITS"])
    }

    @Test
    fun percentileInterpolatesBetweenSamples() {
        val report = RecognitionSlimSamPerformanceReport.acceptanceTargets(
            events = emptyList(),
            maskDurationsMs = listOf(10_000.0, 12_000.0),
            recognitionDurationsMs = emptyList(),
        )
        val p50 = report.getJSONArray("targets").getJSONObject(0)
        assertEquals(11_000.0, p50.getDouble("measured"), 0.001)
    }
}
