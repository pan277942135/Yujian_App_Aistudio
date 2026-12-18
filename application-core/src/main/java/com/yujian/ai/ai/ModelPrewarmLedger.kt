package com.yujian.ai.ai

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * DB R1 FINAL P1-01: per-model prewarm ledger for the serially scheduled Detector and
 * Classifier. The pipeline keeps its existing `modelUseMutex` serialization and native
 * runtime stays single-threaded; this ledger only makes the *reported* state honest:
 *
 *  dispatch()      DETECTOR = QUEUED, CLASSIFIER = QUEUED (new attempt generation, timings cleared)
 *  beginLoad(D)    DETECTOR = LOADING, loadStartedAtMs recorded at the real start
 *  loaded(D)       DETECTOR = MODEL_LOADED, loadCompletedAtMs recorded
 *  beginWarmup(D)  DETECTOR = WARMING, warmupStartedAtMs recorded
 *  warmed(D)       DETECTOR = WARM_READY, warmupCompletedAtMs + durationMs recorded
 *  beginLoad(C) ...only when the Classifier really starts after Detector reached WARM_READY
 *  fail(D, code)   DETECTOR = FAILED; CLASSIFIER = FAILED with DETECTOR_DEPENDENCY_FAILED
 *                  (the Classifier never stays QUEUED/LOADING forever on a Detector failure)
 *
 * Pure Kotlin (no Android types) so the state machine is JVM unit-testable.
 */
class ModelPrewarmLedger(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    enum class Model { DETECTOR, CLASSIFIER }

    data class Snapshot(
        val model: Model,
        val state: FishRecognitionPipeline.PrewarmState = FishRecognitionPipeline.PrewarmState.NOT_STARTED,
        val attemptGeneration: Long = 0L,
        val resourceVersion: String? = null,
        val loadStartedAtMs: Long? = null,
        val loadCompletedAtMs: Long? = null,
        val warmupStartedAtMs: Long? = null,
        val warmupCompletedAtMs: Long? = null,
        val durationMs: Long? = null,
        val failureCode: String? = null,
    ) {
        val ready: Boolean get() = state == FishRecognitionPipeline.PrewarmState.WARM_READY
    }

    private val lock = Any()
    private var detector = Snapshot(Model.DETECTOR, resourceVersion = "detector-tflite-ort")
    private var classifier = Snapshot(Model.CLASSIFIER, resourceVersion = "classifier-tflite-ort")
    private val _snapshots = MutableStateFlow(mapOf(Model.DETECTOR to detector, Model.CLASSIFIER to classifier))

    /** Continuous state feed for Application observers (P1-04: no terminal-exit polling). */
    val snapshots: StateFlow<Map<Model, Snapshot>> = _snapshots.asStateFlow()

    fun snapshot(model: Model): Snapshot = synchronized(lock) { get(model) }

    fun snapshotMap(): Map<Model, Snapshot> = synchronized(lock) {
        mapOf(Model.DETECTOR to detector, Model.CLASSIFIER to classifier)
    }

    private fun get(model: Model): Snapshot = if (model == Model.DETECTOR) detector else classifier

    private fun set(model: Model, value: Snapshot) {
        if (model == Model.DETECTOR) detector = value else classifier = value
        _snapshots.value = mapOf(Model.DETECTOR to detector, Model.CLASSIFIER to classifier)
    }

    /** Both models are queued for a new attempt; previous attempt timing/proof is cleared. */
    fun dispatch(
        resourceVersion: Map<Model, String> = emptyMap(),
    ): Long = synchronized(lock) {
        val t = nowMs()
        val detectorGeneration = detector.attemptGeneration + 1L
        val classifierGeneration = classifier.attemptGeneration + 1L
        detector = Snapshot(
            model = Model.DETECTOR,
            state = FishRecognitionPipeline.PrewarmState.QUEUED,
            attemptGeneration = detectorGeneration,
            resourceVersion = resourceVersion[Model.DETECTOR] ?: detector.resourceVersion,
        )
        classifier = Snapshot(
            model = Model.CLASSIFIER,
            state = FishRecognitionPipeline.PrewarmState.QUEUED,
            attemptGeneration = classifierGeneration,
            resourceVersion = resourceVersion[Model.CLASSIFIER] ?: classifier.resourceVersion,
        )
        _snapshots.value = mapOf(Model.DETECTOR to detector, Model.CLASSIFIER to classifier)
        t
        detectorGeneration
    }

    /** QUEUED -> LOADING at the real start of the model load. */
    fun beginLoad(model: Model, atMs: Long = nowMs()): Boolean = synchronized(lock) {
        val current = get(model)
        if (current.state != FishRecognitionPipeline.PrewarmState.QUEUED) return false
        set(model, current.copy(
            state = FishRecognitionPipeline.PrewarmState.LOADING,
            loadStartedAtMs = atMs,
            loadCompletedAtMs = null,
            warmupStartedAtMs = null,
            warmupCompletedAtMs = null,
            durationMs = null,
            failureCode = null,
        ))
        true
    }

    /** LOADING -> MODEL_LOADED at the real completion of the model/session creation. */
    fun loaded(model: Model, atMs: Long = nowMs()): Boolean = synchronized(lock) {
        val current = get(model)
        if (current.state != FishRecognitionPipeline.PrewarmState.LOADING) return false
        set(model, current.copy(
            state = FishRecognitionPipeline.PrewarmState.MODEL_LOADED,
            loadCompletedAtMs = atMs,
        ))
        true
    }

    /** MODEL_LOADED -> WARMING at the real start of the warm-up inference. */
    fun beginWarmup(model: Model, atMs: Long = nowMs()): Boolean = synchronized(lock) {
        val current = get(model)
        if (current.state != FishRecognitionPipeline.PrewarmState.MODEL_LOADED) return false
        set(model, current.copy(
            state = FishRecognitionPipeline.PrewarmState.WARMING,
            warmupStartedAtMs = atMs,
        ))
        true
    }

    /** WARMING -> WARM_READY only after the warm-up inference returned successfully. */
    fun warmed(model: Model, atMs: Long = nowMs()): Boolean = synchronized(lock) {
        val current = get(model)
        if (current.state != FishRecognitionPipeline.PrewarmState.WARMING) return false
        val loadStarted = current.loadStartedAtMs
        set(model, current.copy(
            state = FishRecognitionPipeline.PrewarmState.WARM_READY,
            warmupCompletedAtMs = atMs,
            durationMs = loadStarted?.let { (atMs - it).coerceAtLeast(0L) },
            failureCode = null,
        ))
        true
    }

    /**
     * Mark [model] FAILED. A Detector failure also fails the Classifier with
     * `DETECTOR_DEPENDENCY_FAILED` so it can never stay QUEUED/LOADING forever.
     */
    fun fail(model: Model, failureCode: String, atMs: Long = nowMs()): Boolean = synchronized(lock) {
        val current = get(model)
        if (current.state == FishRecognitionPipeline.PrewarmState.WARM_READY) return false
        val loadStarted = current.loadStartedAtMs
        set(model, current.copy(
            state = FishRecognitionPipeline.PrewarmState.FAILED,
            warmupCompletedAtMs = null,
            durationMs = loadStarted?.let { (atMs - it).coerceAtLeast(0L) },
            failureCode = failureCode,
        ))
        if (model == Model.DETECTOR && classifier.state != FishRecognitionPipeline.PrewarmState.FAILED &&
            classifier.state != FishRecognitionPipeline.PrewarmState.WARM_READY
        ) {
            classifier = Snapshot(
                model = Model.CLASSIFIER,
                state = FishRecognitionPipeline.PrewarmState.FAILED,
                attemptGeneration = classifier.attemptGeneration,
                resourceVersion = classifier.resourceVersion,
                failureCode = "DETECTOR_DEPENDENCY_FAILED:$failureCode",
                durationMs = 0L,
            )
            _snapshots.value = mapOf(Model.DETECTOR to detector, Model.CLASSIFIER to classifier)
        }
        true
    }

    /** Memory-pressure release / close: both models become RELEASED (READY -> RELEASED). */
    fun release(atMs: Long = nowMs()): Boolean = synchronized(lock) {
        var changed = false
        listOf(Model.DETECTOR, Model.CLASSIFIER).forEach { model ->
            val current = get(model)
            if (current.state == FishRecognitionPipeline.PrewarmState.NOT_STARTED) return@forEach
            if (current.state == FishRecognitionPipeline.PrewarmState.RELEASED) return@forEach
            changed = true
            val loadStarted = current.loadStartedAtMs
            set(model, current.copy(
                state = FishRecognitionPipeline.PrewarmState.RELEASED,
                durationMs = current.durationMs ?: loadStarted?.let { (atMs - it).coerceAtLeast(0L) },
            ))
        }
        changed
    }
}
