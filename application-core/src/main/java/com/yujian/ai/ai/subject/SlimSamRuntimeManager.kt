package com.yujian.ai.ai.subject

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.model.SelectedImage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class SlimSamRuntimeState {
    NOT_STARTED,
    ASSETS_VERIFYING,
    ORT_INITIALIZING,
    VISION_LOADING,
    DECODER_LOADING,
    READY,
    DEGRADED,
    DEGRADED_POISONED,
    REINITIALIZING,
    CLOSED,
    FAILED,
}

data class SlimSamRuntimeSnapshot(
    val state: SlimSamRuntimeState = SlimSamRuntimeState.NOT_STARTED,
    val attempt: Int = 0,
    val stage: String = "NOT_STARTED",
    val visionSessionReady: Boolean = false,
    val decoderSessionReady: Boolean = false,
    val visionModelSha256: String? = null,
    val decoderModelSha256: String? = null,
    val visionTensorMetadata: String? = null,
    val decoderTensorMetadata: String? = null,
    val intraOpThreads: Int? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val exceptionClass: String? = null,
    val rootCause: String? = null,
    val tensorMetadata: String? = null,
    val decoderSmokeStatus: String? = null,
    val encoderWarmupStatus: String? = null,
    val nativeSessionPoisoned: Boolean = false,
    val poisonReason: String? = null,
    val poisonRunId: String? = null,
    val sessionGeneration: Long = 1L,
    val generationInvalidated: Boolean = false,
    val activeNativeRunLeaseCount: Int = 0,
    val nativeRunId: String? = null,
    val nativeRunStarted: Boolean = false,
    val nativeRunReturned: Boolean = false,
    val terminationRequested: Boolean = false,
    val terminationConfirmed: Boolean = false,
    val cleanupCompleted: Boolean = false,
    val sessionResourcesClosed: Boolean = false,
    val sessionCloseFailure: String? = null,
    val updatedUptimeNs: Long = 0L,
)

data class SlimSamRuntimeEvent(
    val recognitionSessionId: String = "",
    val recognitionAttemptId: String = "",
    val imageId: String = "",
    val photoSha256: String = "",
    val modelVersion: String = SlimSamSegmenter.MODEL_VERSION,
    val modelSha256: String? = null,
    val ortVersion: String = SlimSamSegmenter.observedRuntimeVersion,
    val runOptionsId: String? = null,
    val activeNativeRunCount: Int? = null,
    val nodeName: String? = null,
    val executionBoundary: String? = null,
    val knownTensorInputBytes: Long? = null,
    val androidNativeHeapAllocatedBytes: Long? = null,
    val androidNativeHeapSizeBytes: Long? = null,
    val androidNativeHeapFreeBytes: Long? = null,
    val androidProcessPssKb: Long? = null,
    val androidProcessRssKb: Long? = null,
    val androidProcessVmHwmKb: Long? = null,
    val androidProcessRssAnonKb: Long? = null,
    val androidProcessVmSwapKb: Long? = null,
    val androidSystemMemAvailableKb: Long? = null,
    val androidSystemSwapFreeKb: Long? = null,
    val androidMemoryPsiSome: String? = null,
    val androidMemoryPsiFull: String? = null,
    val androidJavaHeapUsedBytes: Long? = null,
    val androidJavaHeapMaxBytes: Long? = null,
    val ortArenaReservedBytes: Long? = null,
    val memorySampleUptimeNs: Long? = null,
    /** ORT Session generation that produced the event. */
    val sessionGeneration: Long? = null,
    val stageName: String,
    val eventName: String,
    val startUptimeNs: Long,
    val endUptimeNs: Long,
    val durationMs: Double,
    val threadName: String,
    val result: String,
    val errorCode: String = "",
    val errorMessage: String? = null,
    val exceptionClass: String? = null,
    val rootCause: String? = null,
    val tensorMetadata: String? = null,
)

/**
 * Application-process owner for the two SlimSAM ONNX Sessions and the single active photo embedding.
 * Construction is cheap; all model I/O and ONNX initialization starts only from [startPreload].
 */
class SlimSamRuntimeManager(
    context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val segmenterFactory: ((Context, (SlimSamRuntimeEvent) -> Unit) -> SlimSamSegmenter)? = null,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val operationMutex = Mutex()
    private val recoveryMutex = Mutex()
    private val activeOperations = AtomicInteger(0)
    private val runtimeGeneration = AtomicLong(1L)
    private val preloadLock = Any()
    private var preloadJob: Job? = null
    @Volatile private var segmenter: SlimSamSegmenter? = null
    @Volatile private var applicationCreateStartedUptimeNs: Long? = null
    private val appFirstFrameRecorded = AtomicBoolean(false)
    private val eventJournal = SlimSamRuntimeEventJournal(MAX_RETAINED_EVENTS)
    private val mutableState = MutableStateFlow(SlimSamRuntimeSnapshot())
    val state: StateFlow<SlimSamRuntimeSnapshot> = mutableState.asStateFlow()

    private var initializationGate = newInitializationGate()

    /** Safe to call repeatedly from Application startup and an early recognition request. */
    fun startPreload(applicationCreateStartUptimeNs: Long? = null) {
        applicationCreateStartUptimeNs?.let { started ->
            this.applicationCreateStartedUptimeNs = started
            val ended = SystemClock.elapsedRealtimeNanos()
            record("APP_STARTUP", "APP_CREATE_START", started, started, "STARTED")
            record("APP_STARTUP", "APP_CREATE_END", started, ended, "PRELOAD_SCHEDULED")
        }
        synchronized(preloadLock) {
            if (mutableState.value.state == SlimSamRuntimeState.READY ||
                mutableState.value.state == SlimSamRuntimeState.CLOSED || preloadJob?.isActive == true
            ) return
            if (mutableState.value.state == SlimSamRuntimeState.DEGRADED_POISONED) return
            if (mutableState.value.state == SlimSamRuntimeState.FAILED) return
            val gate = initializationGate
            preloadJob = scope.launch(dispatcher) {
                try {
                    gate.ensureReady()
                    check(mutableState.value.state == SlimSamRuntimeState.READY) {
                        "Initialization gate returned without the production runtime reaching READY"
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    if (mutableState.value.state == SlimSamRuntimeState.DEGRADED_POISONED) return@launch
                    val attempts = gate.attemptCount
                    val failure = error.slimSamFailureDetails()
                    updateState(
                        state = SlimSamRuntimeState.FAILED,
                        stage = failure.stage,
                        attempt = attempts,
                        errorCode = failure.errorCode,
                        errorMessage = error.message ?: error::class.java.simpleName,
                        exceptionClass = failure.exceptionClass,
                        rootCause = failure.rootCause,
                        tensorMetadata = failure.tensorMetadata,
                    )
                    record(
                        stage = failure.stage,
                        event = "SLIMSAM_RUNTIME_FAILED",
                        startNs = mutableState.value.updatedUptimeNs,
                        endNs = SystemClock.elapsedRealtimeNanos(),
                        result = "FAILED",
                        errorCode = failure.errorCode,
                        errorMessage = error.message ?: error::class.java.simpleName,
                        exceptionClass = failure.exceptionClass,
                        rootCause = failure.rootCause,
                        tensorMetadata = failure.tensorMetadata,
                    )
                }
            }
        }
    }

    /** Called by MainActivity's first pre-draw; records app-start-to-first-frame on a monotonic clock. */
    fun recordAppFirstFrame() {
        if (!appFirstFrameRecorded.compareAndSet(false, true)) return
        val start = applicationCreateStartedUptimeNs ?: return
        val end = SystemClock.elapsedRealtimeNanos()
        record("APP_STARTUP", "APP_FIRST_FRAME", start, end, "DRAWN")
    }

    suspend fun awaitReady() {
        for (readinessPass in 0..1) {
            if (mutableState.value.state == SlimSamRuntimeState.DEGRADED_POISONED) {
                recoverPoisonedRuntime()
            }
            startPreload()
            val job = synchronized(preloadLock) { preloadJob }
            job?.join()
            val snapshot = mutableState.value
            if (snapshot.state == SlimSamRuntimeState.READY) return
            if (snapshot.state == SlimSamRuntimeState.DEGRADED_POISONED && readinessPass == 0) continue
            throw SlimSamModelException(
                snapshot.errorCode ?: if (snapshot.state == SlimSamRuntimeState.DEGRADED_POISONED)
                    "NATIVE_SESSION_POISONED" else "SLIMSAM_RUNTIME_NOT_READY",
                snapshot.errorMessage ?: snapshot.poisonReason ?: "SlimSAM ONNX Sessions are not ready (${snapshot.state})",
                snapshot.stage,
            )
        }
        throw SlimSamModelException("SLIMSAM_RUNTIME_NOT_READY", "SlimSAM runtime did not reach READY", mutableState.value.stage)
    }

    /**
     * Computes (or reuses) the photo Vision Embedding ahead of the Detector BBox.
     *
     * This deliberately does NOT take [operationMutex]. Native execution is already serialized
     * inside the Segmenter by `SlimSamNativeSessionGate.acquireQueued()`, which fairly queues Native
     * runs while keeping `activeRunCount` at one. The outer mutex only added queueing on top of an already serial
     * resource: whichever entry lost the race waited for the *entire* other operation, including
     * its preprocess, PNG encode, SHA-256 and contour tracing. Field Evidence (c644662f) showed
     * PATH_TO_FISH blocked 12.86s with 13 consecutive `WAITING_FOR_SLIMSAM_TERMINAL` heartbeats
     * because warm-up and decode could never overlap.
     *
     * The mutex is still used for lifecycle transitions (release / recovery / clear) where a
     * Session swap must not interleave with an in-flight operation.
     */
    suspend fun prepare(selected: SelectedImage, identity: RecognitionModelIdentity? = null) {
        awaitReady()
        activeOperations.incrementAndGet()
        val waitStartedNs = SystemClock.elapsedRealtimeNanos()
        recordPhoto(identity, "EMBEDDING_TASK_WAIT", "EMBEDDING_TASK_WAIT_START", waitStartedNs, waitStartedNs, "STARTED")
        // Kept for continuity with the pre-R2.3 row shape. The wait is now a zero-duration
        // scheduler hand-off instead of a real second-level queue behind `generate()`.
        recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_WAIT_START", waitStartedNs, waitStartedNs, "BYPASSED_STATELESS_ENTRY")
        var admissionNs = waitStartedNs
        try {
            val admittedNs = SystemClock.elapsedRealtimeNanos()
            admittedNs.let { admissionNs = it }
            recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_ACQUIRED", waitStartedNs, admittedNs, "NO_OUTER_LOCK")
            recordPhoto(identity, "EMBEDDING_TASK_WAIT", "EMBEDDING_TASK_WAIT_END", waitStartedNs, admittedNs, "READY_TO_RUN")
            recordPhoto(identity, "PHOTO_SELECTED", "PHOTO_SELECTED", admittedNs, admittedNs, "STABLE")
            withContext(Dispatchers.Default) {
                requireNotNull(segmenter).prepareImageEmbedding(
                    source = selected.bitmap,
                    photoSha256 = selected.photoSha256,
                    identity = identity,
                )
            }
        } finally {
            val releasedNs = SystemClock.elapsedRealtimeNanos()
            recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_RELEASED", admissionNs, releasedNs, "NO_OUTER_LOCK")
            activeOperations.decrementAndGet()
        }
    }

    suspend fun generate(
        selected: SelectedImage,
        detectorBbox: NormalizedFishBox,
        identity: RecognitionModelIdentity? = null,
        detectorConfidence: Float? = null,
    ): FishSubjectResult {
        awaitReady()
        activeOperations.incrementAndGet()
        val bboxWaitStartedNs = SystemClock.elapsedRealtimeNanos()
        var mutexAcquired = false
        recordPhoto(identity, "BBOX_WAIT", "BBOX_WAIT_START", bboxWaitStartedNs, bboxWaitStartedNs, "WAITING_FOR_EMBEDDING_SLOT")
        recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_WAIT_START", bboxWaitStartedNs, bboxWaitStartedNs, "BYPASSED_STATELESS_ENTRY")
        try {
            // No outer lock: the Segmenter's Native Session gate fairly queues requests and admits
            // exactly one Native run at a time, so correctness never depended on this mutex.
            // Holding it here serialized preprocess + PNG + SHA-256 + contour with the warm-up run.
            val bboxReadyNs = SystemClock.elapsedRealtimeNanos()
            mutexAcquired = true
            recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_ACQUIRED", bboxWaitStartedNs, bboxReadyNs, "NO_OUTER_LOCK")
            recordPhoto(identity, "BBOX_WAIT", "BBOX_WAIT_END", bboxWaitStartedNs, bboxReadyNs, "EMBEDDING_SLOT_READY")
            return withContext(Dispatchers.Default) {
                requireNotNull(segmenter).segment(
                    source = selected.bitmap,
                    detectorBbox = detectorBbox,
                    sessionId = identity?.sessionId.orEmpty(),
                    attemptId = identity?.attemptId.orEmpty(),
                    imageId = selected.imageId,
                    photoSha256 = selected.photoSha256,
                    identity = identity,
                    detectorConfidence = detectorConfidence,
                )
            }
        } finally {
            val releasedNs = SystemClock.elapsedRealtimeNanos()
            recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_RELEASED", bboxWaitStartedNs, releasedNs,
                if (mutexAcquired) "NO_OUTER_LOCK" else "CANCELLED_BEFORE_ACQUIRE")
            activeOperations.decrementAndGet()
        }
    }

    suspend fun generate(
        source: android.graphics.Bitmap,
        detectorBbox: NormalizedFishBox,
        photoSha256: String = "",
        identity: RecognitionModelIdentity? = null,
    ): FishSubjectResult {
        awaitReady()
        activeOperations.incrementAndGet()
        var admitted = false
        val waitStartedNs = SystemClock.elapsedRealtimeNanos()
        try {
            val acquiredNs = SystemClock.elapsedRealtimeNanos()
            admitted = true
            recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_ACQUIRED", waitStartedNs, acquiredNs, "NO_OUTER_LOCK")
            return withContext(Dispatchers.Default) {
                requireNotNull(segmenter).segment(
                    source = source,
                    detectorBbox = detectorBbox,
                    photoSha256 = photoSha256,
                    identity = identity,
                )
            }
        } finally {
            val releasedNs = SystemClock.elapsedRealtimeNanos()
            recordPhoto(identity, "RUNTIME_MUTEX", "MUTEX_RELEASED", waitStartedNs, releasedNs,
                if (admitted) "NO_OUTER_LOCK" else "CANCELLED_BEFORE_ACQUIRE")
            activeOperations.decrementAndGet()
        }
    }

    fun metricsSnapshot(): SlimSamRuntimeMetrics {
        val stats = segmenter?.runtimeStats()
        return SlimSamRuntimeMetrics(
            visionSessionCount = if (stats?.visionSessionReady == true) 1 else 0,
            decoderSessionCount = if (stats?.decoderSessionReady == true) 1 else 0,
            activeOperationCount = activeOperations.get(),
            embeddingBufferBytes = stats?.embeddingBufferBytes ?: 0L,
            cachedPhotoCount = stats?.cachedPhotoCount ?: 0,
            intraOpThreads = stats?.intraOpThreads,
            activeNativeRunCount = stats?.activeNativeRunCount ?: 0,
            nativeSessionPoisoned = stats?.nativeSessionPoisoned ?: false,
        )
    }

    fun recordPhotoStage(
        identity: RecognitionModelIdentity,
        stage: String,
        event: String,
        startUptimeNs: Long,
        endUptimeNs: Long,
        result: String = "PASS",
        errorCode: String = "",
    ) {
        recordPhoto(identity, stage, event, startUptimeNs, endUptimeNs, result, errorCode)
    }

    /** Drops only the inactive photo embedding; process Sessions remain resident. */
    fun onTrimMemory(level: Int) {
        if (level != android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL &&
            level != android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        ) return
        scope.launch(dispatcher) {
            operationMutex.withLock { segmenter?.clearEmbedding("MEMORY_PRESSURE") }
        }
    }

    fun snapshotEvents(): List<SlimSamRuntimeEvent> = eventJournal.snapshot()

    /** Attaches an Attempt-owned evidence recorder to events as the producer emits them. */
    fun observeTimingEvents(observer: (SlimSamRuntimeEvent) -> Unit): AutoCloseable =
        eventJournal.observe(observer)

    suspend fun closeForProcessTermination() {
        val job = synchronized(preloadLock) { preloadJob }
        job?.cancel()
        job?.join()
        operationMutex.withLock {
            segmenter?.close()
            segmenter = null
            mutableState.value = mutableState.value.copy(
                state = SlimSamRuntimeState.CLOSED,
                stage = "PROCESS_RUNTIME_CLOSED",
                visionSessionReady = false,
                decoderSessionReady = false,
                updatedUptimeNs = SystemClock.elapsedRealtimeNanos(),
            )
        }
        scope.cancel()
    }

    /** Rebuilds the process Sessions only after the poisoned Native run and old resource close are confirmed. */
    suspend fun recoverPoisonedRuntime() = recoveryMutex.withLock {
        if (mutableState.value.state == SlimSamRuntimeState.READY) return@withLock
        val poisonedState = mutableState.value
        check(poisonedState.state == SlimSamRuntimeState.DEGRADED_POISONED) {
            "SlimSAM runtime recovery is only valid after Native Session poison"
        }
        check(activeOperations.get() == 0) { "Active SlimSAM operations must settle before Session recovery" }
        val oldWorker = requireNotNull(segmenter) { "Poisoned SlimSAM Segmenter is missing" }
        val oldStats = oldWorker.runtimeStats()
        check(SlimSamSessionRecoveryReadiness.isSafe(
            poisoned = oldStats.nativeSessionPoisoned,
            generationInvalidated = oldStats.generationInvalidated,
            nativeRunStarted = oldStats.nativeRunStarted,
            nativeRunReturned = oldStats.nativeRunReturned,
            activeRunLeaseCount = oldStats.activeNativeRunCount,
            oldSessionCloseConfirmed = oldStats.sessionResourcesClosed,
            closeFailure = oldStats.sessionCloseFailure,
        )) { "NATIVE_SESSION_RECOVERY_NOT_SAFE:${oldStats.sessionCloseFailure ?: oldStats.nativeRunId}" }

        operationMutex.withLock {
            val latest = oldWorker.runtimeStats()
            check(latest.activeNativeRunCount == 0 && latest.sessionResourcesClosed && latest.nativeRunReturned) {
                "Poisoned Session changed while recovery was being prepared"
            }
            oldWorker.close()
            segmenter = null
        }
        runtimeGeneration.set(oldStats.sessionGeneration)
        synchronized(preloadLock) {
            check(preloadJob?.isActive != true) { "Poisoned runtime initialization is still active" }
            initializationGate = newInitializationGate()
            preloadJob = null
            mutableState.value = mutableState.value.copy(
                state = SlimSamRuntimeState.REINITIALIZING,
                stage = "SAFE_SESSION_REINITIALIZATION",
                errorCode = null,
                errorMessage = null,
                exceptionClass = null,
                rootCause = null,
                tensorMetadata = null,
                nativeSessionPoisoned = false,
                poisonReason = null,
                poisonRunId = null,
                generationInvalidated = false,
                sessionResourcesClosed = false,
                sessionCloseFailure = null,
                decoderSmokeStatus = null,
                encoderWarmupStatus = null,
                updatedUptimeNs = SystemClock.elapsedRealtimeNanos(),
            )
        }
        startPreload()
        val job = synchronized(preloadLock) { preloadJob }
        job?.join()
        check(mutableState.value.state == SlimSamRuntimeState.READY) {
            "SlimSAM Session reinitialization did not reach READY: ${mutableState.value.errorCode ?: mutableState.value.state}"
        }
    }

    private suspend fun initialize(attempt: Int) {
        var currentStage = "MODEL_VERIFY"
        updateState(SlimSamRuntimeState.ASSETS_VERIFYING, currentStage, attempt)
        try {
            val worker = segmenter ?: createSegmenter().also { segmenter = it }
            timedStage("MODEL_VERIFY", attempt) { worker.verifyModelAssets() }

            currentStage = "ORT_INITIALIZATION"
            updateState(SlimSamRuntimeState.ORT_INITIALIZING, "ORT_INITIALIZATION", attempt)
            timedStage("ORT_INITIALIZATION", attempt) { worker.initializeOrtEnvironment() }

            currentStage = "VISION_SESSION_CREATE"
            updateState(SlimSamRuntimeState.VISION_LOADING, "VISION_SESSION_CREATE", attempt)
            timedStage("VISION_SESSION_CREATE", attempt) { worker.preloadVisionSession() }

            currentStage = "DECODER_SESSION_CREATE"
            updateState(SlimSamRuntimeState.DECODER_LOADING, "DECODER_SESSION_CREATE", attempt)
            timedStage("DECODER_SESSION_CREATE", attempt) { worker.preloadDecoderSession() }

            currentStage = "DECODER_REAL_SMOKE_CHECK"
            updateState(SlimSamRuntimeState.DECODER_LOADING, currentStage, attempt)
            val decoderSmoke = timedStage(
                stage = currentStage,
                attempt = attempt,
                resultStatus = { it.status },
            ) { worker.runDecoderSmokeCheck() }
            check(decoderSmoke.status == "PASS") {
                "Decoder real Session.run smoke check did not pass: ${decoderSmoke.status} ${decoderSmoke.detail.orEmpty()}"
            }
            updateState(mutableState.value.state, currentStage, attempt, decoderSmokeStatus = decoderSmoke.status)

            // Session creation and metadata validation preload the model. A full 1024x1024
            // Synthetic Encoder Run is diagnostic work and must never occupy a production
            // photo's shared Attempt deadline or the only Native Run lease during startup.
            val encoderWarmupStatus = ENCODER_WARMUP_DEFERRED_STATUS
            val readinessStartedNs = SystemClock.elapsedRealtimeNanos()
            updateState(
                state = SlimSamRuntimeState.DECODER_LOADING,
                stage = "ENCODER_SYNTHETIC_WARMUP_DEFERRED",
                attempt = attempt,
                encoderWarmupStatus = encoderWarmupStatus,
            )
            record(
                stage = "RUNTIME_INITIALIZATION",
                event = "ENCODER_SYNTHETIC_WARMUP_DEFERRED",
                startNs = readinessStartedNs,
                endNs = readinessStartedNs,
                result = encoderWarmupStatus,
            )

            currentStage = "RUNTIME_READINESS"
            val stats = worker.runtimeStats()
            val readinessCheckNs = SystemClock.elapsedRealtimeNanos()
            record("RUNTIME_INITIALIZATION", "PROCESSOR_ASSETS_READY", readinessCheckNs, readinessCheckNs,
                if (stats.processorReady) "PASS" else "FAIL")
            record("RUNTIME_INITIALIZATION", "NATIVE_SESSION_GATE_HEALTHY", readinessCheckNs, readinessCheckNs,
                if (stats.sessionGateHealthy && !stats.nativeSessionPoisoned) "PASS" else "FAIL")
            record("RUNTIME_INITIALIZATION", "SESSION_GENERATION_VALID", readinessCheckNs, readinessCheckNs,
                if (stats.sessionGeneration > 0L) "PASS" else "FAIL")
            check(SlimSamSessionReadiness.isReady(
                visionReady = stats.visionSessionReady,
                decoderReady = stats.decoderSessionReady,
                decoderSmokePassed = decoderSmoke.status == "PASS",
                processorReady = stats.processorReady,
                sessionGateHealthy = stats.sessionGateHealthy && !stats.nativeSessionPoisoned,
                sessionGenerationValid = stats.sessionGeneration > 0L,
            )) {
                "Runtime readiness requires both validated Sessions, Decoder Smoke PASS, processor assets, and a healthy generation"
            }
            updateState(
                state = SlimSamRuntimeState.READY,
                stage = "RUNTIME_READY",
                attempt = attempt,
                visionSessionReady = stats.visionSessionReady,
                decoderSessionReady = stats.decoderSessionReady,
                visionModelSha256 = stats.visionModelSha256,
                decoderModelSha256 = stats.decoderModelSha256,
                visionTensorMetadata = stats.visionTensorMetadata,
                decoderTensorMetadata = stats.decoderTensorMetadata,
                intraOpThreads = stats.intraOpThreads,
                decoderSmokeStatus = decoderSmoke.status,
                encoderWarmupStatus = encoderWarmupStatus,
                nativeSessionPoisoned = stats.nativeSessionPoisoned,
                sessionGeneration = stats.sessionGeneration,
                activeNativeRunLeaseCount = stats.activeNativeRunCount,
            )
            record(
                "RUNTIME_INITIALIZATION",
                "SLIMSAM_RUNTIME_READY",
                mutableState.value.updatedUptimeNs,
                SystemClock.elapsedRealtimeNanos(),
                "READY",
                tensorMetadata = "vision=${stats.visionTensorMetadata.orEmpty()}; decoder=${stats.decoderTensorMetadata.orEmpty()}",
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            val failure = error.slimSamFailureDetails()
            val errorStage = failure.stage.takeUnless { it == "UNKNOWN" } ?: currentStage
            updateState(
                state = SlimSamRuntimeState.DEGRADED,
                stage = errorStage,
                attempt = attempt,
                visionSessionReady = segmenter?.runtimeStats()?.visionSessionReady == true,
                decoderSessionReady = segmenter?.runtimeStats()?.decoderSessionReady == true,
                errorCode = failure.errorCode,
                errorMessage = error.message ?: error::class.java.simpleName,
                exceptionClass = failure.exceptionClass,
                rootCause = failure.rootCause,
                tensorMetadata = failure.tensorMetadata,
            )
            record(
                stage = errorStage,
                event = "SLIMSAM_INITIALIZATION_ATTEMPT_FAILED",
                startNs = mutableState.value.updatedUptimeNs,
                endNs = SystemClock.elapsedRealtimeNanos(),
                result = "FAILED",
                errorCode = failure.errorCode,
                errorMessage = error.message ?: error::class.java.simpleName,
                exceptionClass = failure.exceptionClass,
                rootCause = failure.rootCause,
                tensorMetadata = failure.tensorMetadata,
            )
            throw error
        }
    }

    private suspend fun <T> timedStage(
        stage: String,
        attempt: Int,
        resultStatus: (T) -> String = { "PASS" },
        block: suspend () -> T,
    ): T {
        val start = SystemClock.elapsedRealtimeNanos()
        record(stage, "${stage}_START", start, start, "STARTED")
        val result: T
        try {
            result = operationMutex.withLock { block() }
            val end = SystemClock.elapsedRealtimeNanos()
            record(stage, "${stage}_END", start, end, resultStatus(result))
        } catch (error: Throwable) {
            val end = SystemClock.elapsedRealtimeNanos()
            val failure = error.slimSamFailureDetails()
            record(
                stage,
                "${stage}_FAIL",
                start,
                end,
                "FAILED",
                errorCode = failure.errorCode,
                errorMessage = error.message ?: error::class.java.simpleName,
                exceptionClass = failure.exceptionClass,
                rootCause = failure.rootCause,
                tensorMetadata = failure.tensorMetadata,
            )
            throw error
        }
        updateState(mutableState.value.state, stage, attempt)
        return result
    }

    private fun newInitializationGate() = SlimSamInitializationGate { attempt -> initialize(attempt) }

    private fun createSegmenter(): SlimSamSegmenter {
        val worker = (segmenterFactory ?: { app, sink -> SlimSamSegmenter(app, eventSink = sink) })
            .invoke(appContext, ::recordEvent)
        worker.setSessionGeneration(runtimeGeneration.get())
        worker.setNativeSessionStateListener(::onNativeSessionStateChanged)
        return worker
    }

    private fun onNativeSessionStateChanged(native: SlimSamNativeSessionSnapshot) {
        val current = mutableState.value
        val poisoned = native.poisoned
        mutableState.value = current.copy(
            state = if (poisoned) SlimSamRuntimeState.DEGRADED_POISONED else current.state,
            stage = if (poisoned) "NATIVE_SESSION_POISONED" else current.stage,
            visionSessionReady = if (poisoned) false else current.visionSessionReady,
            decoderSessionReady = if (poisoned) false else current.decoderSessionReady,
            errorCode = if (poisoned) "NATIVE_TERMINATION_UNCONFIRMED" else current.errorCode,
            errorMessage = if (poisoned) native.poisonReason else current.errorMessage,
            poisonReason = native.poisonReason,
            poisonRunId = native.poisonRunId,
            nativeSessionPoisoned = poisoned,
            sessionGeneration = native.sessionGeneration,
            generationInvalidated = native.generationInvalidated,
            activeNativeRunLeaseCount = native.activeRunCount,
            nativeRunId = native.nativeRunId,
            nativeRunStarted = native.nativeRunStarted,
            nativeRunReturned = native.nativeRunReturned,
            terminationRequested = native.terminationRequested,
            terminationConfirmed = native.terminationConfirmed,
            cleanupCompleted = native.cleanupCompleted,
            sessionResourcesClosed = native.resourcesClosed,
            sessionCloseFailure = native.resourceCloseFailure,
            updatedUptimeNs = SystemClock.elapsedRealtimeNanos(),
        )
        if (poisoned) {
            segmenter?.clearEmbedding("NATIVE_SESSION_POISONED")
            record(
                stage = "NATIVE_SESSION_POISONED",
                event = "NATIVE_SESSION_POISONED",
                startNs = SystemClock.elapsedRealtimeNanos(),
                endNs = SystemClock.elapsedRealtimeNanos(),
                result = "DEGRADED_POISONED",
                errorCode = "NATIVE_TERMINATION_UNCONFIRMED",
                errorMessage = native.poisonReason,
            )
            synchronized(preloadLock) {
                preloadJob?.takeIf { it.isActive }?.cancel(
                    CancellationException("SlimSAM Native Session poisoned: ${native.poisonReason}"),
                )
            }
        }
    }

    private fun updateState(
        state: SlimSamRuntimeState,
        stage: String,
        attempt: Int = mutableState.value.attempt,
        visionSessionReady: Boolean = mutableState.value.visionSessionReady,
        decoderSessionReady: Boolean = mutableState.value.decoderSessionReady,
        visionModelSha256: String? = mutableState.value.visionModelSha256,
        decoderModelSha256: String? = mutableState.value.decoderModelSha256,
        visionTensorMetadata: String? = mutableState.value.visionTensorMetadata,
        decoderTensorMetadata: String? = mutableState.value.decoderTensorMetadata,
        intraOpThreads: Int? = mutableState.value.intraOpThreads,
        decoderSmokeStatus: String? = mutableState.value.decoderSmokeStatus,
        encoderWarmupStatus: String? = mutableState.value.encoderWarmupStatus,
        nativeSessionPoisoned: Boolean = mutableState.value.nativeSessionPoisoned,
        poisonReason: String? = mutableState.value.poisonReason,
        poisonRunId: String? = mutableState.value.poisonRunId,
        sessionGeneration: Long = mutableState.value.sessionGeneration,
        generationInvalidated: Boolean = mutableState.value.generationInvalidated,
        activeNativeRunLeaseCount: Int = mutableState.value.activeNativeRunLeaseCount,
        nativeRunId: String? = mutableState.value.nativeRunId,
        nativeRunStarted: Boolean = mutableState.value.nativeRunStarted,
        nativeRunReturned: Boolean = mutableState.value.nativeRunReturned,
        terminationRequested: Boolean = mutableState.value.terminationRequested,
        terminationConfirmed: Boolean = mutableState.value.terminationConfirmed,
        cleanupCompleted: Boolean = mutableState.value.cleanupCompleted,
        sessionResourcesClosed: Boolean = mutableState.value.sessionResourcesClosed,
        sessionCloseFailure: String? = mutableState.value.sessionCloseFailure,
        errorCode: String? = null,
        errorMessage: String? = null,
        exceptionClass: String? = null,
        rootCause: String? = null,
        tensorMetadata: String? = null,
    ) {
        mutableState.value = SlimSamRuntimeSnapshot(
            state = state,
            attempt = attempt,
            stage = stage,
            visionSessionReady = visionSessionReady,
            decoderSessionReady = decoderSessionReady,
            visionModelSha256 = visionModelSha256,
            decoderModelSha256 = decoderModelSha256,
            visionTensorMetadata = visionTensorMetadata,
            decoderTensorMetadata = decoderTensorMetadata,
            intraOpThreads = intraOpThreads,
            errorCode = errorCode,
            errorMessage = errorMessage,
            exceptionClass = exceptionClass,
            rootCause = rootCause,
            tensorMetadata = tensorMetadata,
            decoderSmokeStatus = decoderSmokeStatus,
            encoderWarmupStatus = encoderWarmupStatus,
            nativeSessionPoisoned = nativeSessionPoisoned,
            poisonReason = poisonReason,
            poisonRunId = poisonRunId,
            sessionGeneration = sessionGeneration,
            generationInvalidated = generationInvalidated,
            activeNativeRunLeaseCount = activeNativeRunLeaseCount,
            nativeRunId = nativeRunId,
            nativeRunStarted = nativeRunStarted,
            nativeRunReturned = nativeRunReturned,
            terminationRequested = terminationRequested,
            terminationConfirmed = terminationConfirmed,
            cleanupCompleted = cleanupCompleted,
            sessionResourcesClosed = sessionResourcesClosed,
            sessionCloseFailure = sessionCloseFailure,
            updatedUptimeNs = SystemClock.elapsedRealtimeNanos(),
        )
    }

    private fun recordEvent(event: SlimSamRuntimeEvent) {
        eventJournal.record(event)
        Log.i("SlimSamTiming", event.toLogLine())
    }

    private fun recordPhoto(
        identity: RecognitionModelIdentity?,
        stage: String,
        event: String,
        startNs: Long,
        endNs: Long,
        result: String,
        errorCode: String = "",
    ) = recordEvent(
        SlimSamRuntimeEvent(
            recognitionSessionId = identity?.sessionId.orEmpty(),
            recognitionAttemptId = identity?.attemptId.orEmpty(),
            imageId = identity?.imageId.orEmpty(),
            photoSha256 = identity?.photoSha256.orEmpty(),
            sessionGeneration = runtimeGeneration.get(),
            stageName = stage,
            eventName = event,
            startUptimeNs = startNs,
            endUptimeNs = endNs,
            durationMs = (endNs - startNs).coerceAtLeast(0L) / 1_000_000.0,
            threadName = Thread.currentThread().name,
            result = result,
            errorCode = errorCode,
        ),
    )

    private fun record(
        stage: String,
        event: String,
        startNs: Long,
        endNs: Long,
        result: String,
        errorCode: String = "",
        errorMessage: String? = null,
        exceptionClass: String? = null,
        rootCause: String? = null,
        tensorMetadata: String? = null,
    ) = recordEvent(
        SlimSamRuntimeEvent(
            sessionGeneration = runtimeGeneration.get(),
            stageName = stage,
            eventName = event,
            startUptimeNs = startNs,
            endUptimeNs = endNs,
            durationMs = ((endNs - startNs).coerceAtLeast(0L)) / 1_000_000.0,
            threadName = Thread.currentThread().name,
            result = result,
            errorCode = errorCode,
            errorMessage = errorMessage,
            exceptionClass = exceptionClass,
            rootCause = rootCause,
            tensorMetadata = tensorMetadata,
        ),
    )

    private fun SlimSamRuntimeEvent.toLogLine(): String = buildString {
        append("event=$eventName stage=$stageName model=$modelVersion sessionGeneration=${sessionGeneration ?: "unknown"}")
        append(" modelSha256=$modelSha256 ortVersion=$ortVersion runOptionsId=$runOptionsId")
        append(" recognitionSessionId=$recognitionSessionId recognitionAttemptId=$recognitionAttemptId")
        append(" imageId=$imageId photoSha256=$photoSha256")
        append(" startUptimeNs=$startUptimeNs endUptimeNs=$endUptimeNs durationMs=$durationMs")
        append(" activeNativeRunCount=$activeNativeRunCount")
        append(" nativeHeapAllocatedBytes=$androidNativeHeapAllocatedBytes nativeHeapSizeBytes=$androidNativeHeapSizeBytes")
        append(" nativeHeapFreeBytes=$androidNativeHeapFreeBytes processPssKb=$androidProcessPssKb processRssKb=$androidProcessRssKb")
        append(" processVmHwmKb=$androidProcessVmHwmKb processRssAnonKb=$androidProcessRssAnonKb processVmSwapKb=$androidProcessVmSwapKb")
        append(" systemMemAvailableKb=$androidSystemMemAvailableKb systemSwapFreeKb=$androidSystemSwapFreeKb")
        append(" javaHeapUsedBytes=$androidJavaHeapUsedBytes javaHeapMaxBytes=$androidJavaHeapMaxBytes")
        append(" memoryPsiSome=$androidMemoryPsiSome memoryPsiFull=$androidMemoryPsiFull")
        append(" ortArenaReservedBytes=$ortArenaReservedBytes nodeName=$nodeName executionBoundary=$executionBoundary knownTensorInputBytes=$knownTensorInputBytes")
        append(" memorySampleUptimeNs=$memorySampleUptimeNs")
        append(" threadName=$threadName result=$result errorCode=$errorCode")
        errorMessage?.let { append(" errorMessage=${it.take(512)}") }
        exceptionClass?.let { append(" exceptionClass=$it") }
        rootCause?.let { append(" rootCause=${it.take(1024)}") }
        tensorMetadata?.let { append(" tensorMetadata=${it.take(1024)}") }
    }

    private companion object {
        const val MAX_RETAINED_EVENTS = 4096
        const val ENCODER_WARMUP_DEFERRED_STATUS = "DEFERRED_TO_FIRST_PRODUCTION_INFERENCE"
    }
}

internal data class SlimSamRuntimeStats(
    val visionSessionReady: Boolean,
    val decoderSessionReady: Boolean,
    val visionModelSha256: String?,
    val decoderModelSha256: String?,
    val visionTensorMetadata: String?,
    val decoderTensorMetadata: String?,
    val intraOpThreads: Int,
    val embeddingBufferBytes: Long,
    val cachedPhotoCount: Int,
    val activeNativeRunCount: Int,
    val nativeSessionPoisoned: Boolean,
    val processorReady: Boolean,
    val sessionGeneration: Long,
    val sessionGateHealthy: Boolean,
    val generationInvalidated: Boolean,
    val nativeRunId: String?,
    val nativeRunStarted: Boolean,
    val nativeRunReturned: Boolean,
    val terminationRequested: Boolean,
    val terminationConfirmed: Boolean,
    val cleanupCompleted: Boolean,
    val sessionResourcesClosed: Boolean,
    val sessionCloseFailure: String?,
)

data class SlimSamRuntimeMetrics(
    val visionSessionCount: Int,
    val decoderSessionCount: Int,
    val activeOperationCount: Int,
    val embeddingBufferBytes: Long,
    val cachedPhotoCount: Int,
    val intraOpThreads: Int?,
    val activeNativeRunCount: Int,
    val nativeSessionPoisoned: Boolean,
)

class SlimSamModelException(
    val errorCode: String,
    message: String,
    val stage: String,
    cause: Throwable? = null,
    val tensorMetadata: String? = null,
) : IllegalStateException(message, cause)
