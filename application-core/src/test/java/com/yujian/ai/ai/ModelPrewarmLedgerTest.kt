package com.yujian.ai.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DB R1 FINAL P1-01: honest Detector / Classifier prewarm state machine. */
class ModelPrewarmLedgerTest {

    private var clock = 100L
    private val ledger = ModelPrewarmLedger { clock }

    private fun advance(ms: Long) { clock += ms }

    @Test
    fun `dispatch queues both models with fresh attempt generations and no timing`() {
        ledger.dispatch()
        val detector = ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR)
        val classifier = ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER)
        assertEquals(FishRecognitionPipeline.PrewarmState.QUEUED, detector.state)
        assertEquals(FishRecognitionPipeline.PrewarmState.QUEUED, classifier.state)
        assertEquals(1L, detector.attemptGeneration)
        assertEquals(1L, classifier.attemptGeneration)
        assertNull(detector.loadStartedAtMs)
        assertNull(classifier.loadStartedAtMs)
        // QUEUED models cannot skip straight to WARM_READY.
        assertFalse(ledger.warmed(ModelPrewarmLedger.Model.DETECTOR))
        assertFalse(ledger.loaded(ModelPrewarmLedger.Model.CLASSIFIER))
    }

    @Test
    fun `serial detector then classifier records real load and warmup timings`() {
        ledger.dispatch()
        assertTrue(ledger.beginLoad(ModelPrewarmLedger.Model.DETECTOR))
        assertEquals(100L, ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).loadStartedAtMs)
        // Classifier is still QUEUED while the Detector really loads: its LOADING time
        // never pretends to have started before its serial slot.
        assertEquals(
            FishRecognitionPipeline.PrewarmState.QUEUED,
            ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER).state,
        )

        advance(40)
        assertTrue(ledger.loaded(ModelPrewarmLedger.Model.DETECTOR))
        assertEquals(140L, ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).loadCompletedAtMs)
        advance(10)
        assertTrue(ledger.beginWarmup(ModelPrewarmLedger.Model.DETECTOR))
        assertEquals(150L, ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).warmupStartedAtMs)
        advance(25)
        assertTrue(ledger.warmed(ModelPrewarmLedger.Model.DETECTOR))
        assertEquals(175L, ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).warmupCompletedAtMs)
        assertEquals(75L, ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).durationMs)

        advance(5)
        assertTrue(ledger.beginLoad(ModelPrewarmLedger.Model.CLASSIFIER))
        assertEquals(180L, ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER).loadStartedAtMs)
        advance(30)
        assertTrue(ledger.loaded(ModelPrewarmLedger.Model.CLASSIFIER))
        advance(10)
        assertTrue(ledger.beginWarmup(ModelPrewarmLedger.Model.CLASSIFIER))
        advance(20)
        assertTrue(ledger.warmed(ModelPrewarmLedger.Model.CLASSIFIER))
        val classifier = ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER)
        assertEquals(FishRecognitionPipeline.PrewarmState.WARM_READY, classifier.state)
        assertEquals(240L, classifier.warmupCompletedAtMs)
        assertEquals(60L, classifier.durationMs)
        assertTrue(ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).ready)
    }

    @Test
    fun `detector failure fails classifier with dependency code instead of leaving it loading`() {
        ledger.dispatch()
        assertTrue(ledger.beginLoad(ModelPrewarmLedger.Model.DETECTOR))
        advance(10)
        assertTrue(ledger.fail(ModelPrewarmLedger.Model.DETECTOR, "DETECTOR_MODEL_LOAD_FAILED"))
        val detector = ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR)
        val classifier = ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER)
        assertEquals(FishRecognitionPipeline.PrewarmState.FAILED, detector.state)
        assertEquals("DETECTOR_MODEL_LOAD_FAILED", detector.failureCode)
        assertEquals(10L, detector.durationMs)
        assertEquals(FishRecognitionPipeline.PrewarmState.FAILED, classifier.state)
        assertEquals("DETECTOR_DEPENDENCY_FAILED:DETECTOR_MODEL_LOAD_FAILED", classifier.failureCode)
        // A failed attempt never fabricates READY.
        assertFalse(detector.ready)
        assertFalse(classifier.ready)
    }

    @Test
    fun `classifier failure after detector ready only fails classifier`() {
        ledger.dispatch()
        ledger.beginLoad(ModelPrewarmLedger.Model.DETECTOR)
        ledger.loaded(ModelPrewarmLedger.Model.DETECTOR)
        ledger.beginWarmup(ModelPrewarmLedger.Model.DETECTOR)
        ledger.warmed(ModelPrewarmLedger.Model.DETECTOR)
        ledger.beginLoad(ModelPrewarmLedger.Model.CLASSIFIER)
        ledger.fail(ModelPrewarmLedger.Model.CLASSIFIER, "CLASSIFIER_WARMUP_FAILED")
        assertTrue(ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).ready)
        assertEquals(
            FishRecognitionPipeline.PrewarmState.FAILED,
            ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER).state,
        )
        assertEquals("CLASSIFIER_WARMUP_FAILED", ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER).failureCode)
    }

    @Test
    fun `release after ready then retry starts a clean attempt without inheriting old timing`() {
        ledger.dispatch()
        ledger.beginLoad(ModelPrewarmLedger.Model.DETECTOR)
        advance(50)
        ledger.loaded(ModelPrewarmLedger.Model.DETECTOR)
        ledger.beginWarmup(ModelPrewarmLedger.Model.DETECTOR)
        advance(25)
        ledger.warmed(ModelPrewarmLedger.Model.DETECTOR)
        ledger.beginLoad(ModelPrewarmLedger.Model.CLASSIFIER)
        advance(30)
        ledger.loaded(ModelPrewarmLedger.Model.CLASSIFIER)
        ledger.beginWarmup(ModelPrewarmLedger.Model.CLASSIFIER)
        advance(20)
        ledger.warmed(ModelPrewarmLedger.Model.CLASSIFIER)

        advance(500)
        assertTrue(ledger.release())
        assertEquals(
            FishRecognitionPipeline.PrewarmState.RELEASED,
            ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).state,
        )
        assertEquals(
            FishRecognitionPipeline.PrewarmState.RELEASED,
            ledger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER).state,
        )

        advance(10)
        ledger.dispatch()
        val retryDetector = ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR)
        assertEquals(FishRecognitionPipeline.PrewarmState.QUEUED, retryDetector.state)
        assertEquals(2L, retryDetector.attemptGeneration)
        assertNull(retryDetector.loadStartedAtMs)
        assertNull(retryDetector.warmupCompletedAtMs)
        assertNull(retryDetector.durationMs)
        assertNull(retryDetector.failureCode)

        ledger.beginLoad(ModelPrewarmLedger.Model.DETECTOR)
        advance(12)
        ledger.loaded(ModelPrewarmLedger.Model.DETECTOR)
        ledger.beginWarmup(ModelPrewarmLedger.Model.DETECTOR)
        advance(8)
        ledger.warmed(ModelPrewarmLedger.Model.DETECTOR)
        assertEquals(20L, ledger.snapshot(ModelPrewarmLedger.Model.DETECTOR).durationMs)
    }

    @Test
    fun `state flow publishes every transition for continuous subscribers`() {
        val observed = mutableListOf<String>()
        fun record() {
            val snap = ledger.snapshots.value
            observed += "${snap[ModelPrewarmLedger.Model.DETECTOR]!!.state}:" +
                "${snap[ModelPrewarmLedger.Model.CLASSIFIER]!!.state}"
        }
        ledger.dispatch(); record()
        ledger.beginLoad(ModelPrewarmLedger.Model.DETECTOR); record()
        ledger.loaded(ModelPrewarmLedger.Model.DETECTOR); record()
        ledger.beginWarmup(ModelPrewarmLedger.Model.DETECTOR); record()
        ledger.warmed(ModelPrewarmLedger.Model.DETECTOR); record()
        ledger.beginLoad(ModelPrewarmLedger.Model.CLASSIFIER); record()
        ledger.release(); record()
        assertEquals(
            listOf(
                "QUEUED:QUEUED",
                "LOADING:QUEUED",
                "MODEL_LOADED:QUEUED",
                "WARMING:QUEUED",
                "WARM_READY:QUEUED",
                "WARM_READY:LOADING",
                "RELEASED:RELEASED",
            ),
            observed,
        )
    }
}
