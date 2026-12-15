package com.yujian.ai.magictouch.runtime

import android.content.Context
import android.os.Build
import com.yujian.ai.ai.subject.segmentation.FishSegmentationEngine
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class MagicTouchModelReadiness {
    NOT_STARTED,
    LOADING,
    MODEL_LOADED,
    WARMING,
    WARM_READY,
    FAILED,
    RELEASING,
    RELEASED,
}

data class MagicTouchRuntimeSnapshot(
    val state: SegmentationEngineState = SegmentationEngineState.NOT_STARTED,
    val error: String? = null,
    val modelSha256: String? = null,
    val runtimeInstancesCreated: Int = 0,
    val runtimeInstancesReleased: Int = 0,
    val runtimeGeneration: Long = 0L,
    val readiness: MagicTouchModelReadiness = MagicTouchModelReadiness.NOT_STARTED,
    val warmUpMs: Long? = null,
)

/** Process-owned, single-flight owner for the one InteractiveSegmenter instance. */
class MagicTouchRuntimeManager private constructor(
    private val appContext: Context?,
    private val injectedEngineFactory: (() -> FishSegmentationEngine)?,
    private val apiLevelProvider: () -> Int,
    private val scope: CoroutineScope,
) {
    constructor(context: Context) : this(
        appContext = context.applicationContext,
        injectedEngineFactory = null,
        apiLevelProvider = { Build.VERSION.SDK_INT },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    internal constructor(
        apiLevelProvider: () -> Int,
        scope: CoroutineScope,
        engineFactory: () -> FishSegmentationEngine,
    ) : this(
        appContext = null,
        injectedEngineFactory = engineFactory,
        apiLevelProvider = apiLevelProvider,
        scope = scope,
    )

    private val initMutex = Mutex()
    private val engineLock = Any()
    private var nativeEngine: FishSegmentationEngine? = null
    private var preloadJob: Job? = null
    private var releaseJob: Job? = null
    private val generationCounter = AtomicLong(0L)
    private val mutableState = MutableStateFlow(MagicTouchRuntimeSnapshot())
    val state: StateFlow<MagicTouchRuntimeSnapshot> = mutableState.asStateFlow()

    fun startPreload() {
        synchronized(engineLock) {
            if (mutableState.value.readiness in setOf(
                    MagicTouchModelReadiness.LOADING,
                    MagicTouchModelReadiness.WARMING,
                    MagicTouchModelReadiness.WARM_READY,
                    MagicTouchModelReadiness.FAILED,
                    MagicTouchModelReadiness.RELEASING,
                ) || preloadJob?.isActive == true
            ) return
            preloadJob = scope.launch {
                var expectedGeneration = mutableState.value.runtimeGeneration
                try {
                    val engine = initialize()
                    expectedGeneration = mutableState.value.runtimeGeneration
                    mutableState.value = mutableState.value.copy(readiness = MagicTouchModelReadiness.WARMING)
                    val warmUpMs = engine.warmUp(expectedGeneration)
                    markWarmReady(expectedGeneration, warmUpMs)
                } catch (cancelled: CancellationException) {
                    synchronized(engineLock) {
                        val current = mutableState.value
                        if (current.runtimeGeneration == expectedGeneration &&
                            current.state == SegmentationEngineState.READY &&
                            current.readiness !in setOf(MagicTouchModelReadiness.RELEASING, MagicTouchModelReadiness.RELEASED)
                        ) mutableState.value = current.copy(readiness = MagicTouchModelReadiness.MODEL_LOADED)
                    }
                    throw cancelled
                } catch (failure: Throwable) {
                    synchronized(engineLock) {
                        val current = mutableState.value
                        if (current.state !in setOf(SegmentationEngineState.RELEASING, SegmentationEngineState.RELEASED)) {
                            mutableState.value = current.copy(
                                readiness = MagicTouchModelReadiness.FAILED,
                                error = failure.message ?: failure::class.java.simpleName,
                            )
                        }
                    }
                }
            }
        }
    }

    suspend fun initialize(): FishSegmentationEngine {
        val pendingRelease = synchronized(engineLock) { releaseJob?.takeIf(Job::isActive) }
        pendingRelease?.join()
        return initMutex.withLock {
            val apiLevel = apiLevelProvider()
            if (apiLevel < MagicTouchModelSpec.MINIMUM_API) {
                val unsupported = "MAGICTOUCH_UNSUPPORTED_API_LEVEL:$apiLevel:requires=${MagicTouchModelSpec.MINIMUM_API}"
                mutableState.value = mutableState.value.copy(
                    state = SegmentationEngineState.FAILED,
                    error = unsupported,
                    runtimeGeneration = generationCounter.get(),
                    readiness = MagicTouchModelReadiness.FAILED,
                )
                error(unsupported)
            }
            var lastFailure: Throwable? = null
            repeat(MAX_INITIALIZATION_ATTEMPTS) { attempt ->
                val oldFailed = synchronized(engineLock) {
                    val old = nativeEngine
                    if (old?.state in setOf(SegmentationEngineState.FAILED, SegmentationEngineState.RELEASED)) {
                        nativeEngine = null
                        old
                    } else null
                }
                if (oldFailed != null) {
                    runCatching { oldFailed.release() }
                    generationCounter.incrementAndGet()
                }

                val engine = synchronized(engineLock) {
                    nativeEngine ?: createEngine().also {
                        nativeEngine = it
                        generationCounter.incrementAndGet()
                    }
                }
                if (engine.state == SegmentationEngineState.READY) return@withLock engine
                mutableState.value = mutableState.value.copy(
                    state = SegmentationEngineState.INITIALIZING,
                    error = null,
                    runtimeGeneration = generationCounter.get(),
                    readiness = MagicTouchModelReadiness.LOADING,
                )
                try {
                    engine.initialize()
                    val diagnostics = engine.diagnosticsSnapshot()
                    mutableState.value = MagicTouchRuntimeSnapshot(
                        state = SegmentationEngineState.READY,
                        modelSha256 = MagicTouchModelSpec.MODEL_SHA256,
                        runtimeInstancesCreated = diagnostics.resources.runtimeInstancesCreated,
                        runtimeInstancesReleased = diagnostics.resources.runtimeInstancesReleased,
                        runtimeGeneration = generationCounter.get(),
                        readiness = MagicTouchModelReadiness.MODEL_LOADED,
                    )
                    return@withLock engine
                } catch (failure: Throwable) {
                    lastFailure = failure
                    mutableState.value = mutableState.value.copy(
                        state = SegmentationEngineState.FAILED,
                        error = failure.message ?: failure::class.java.simpleName,
                        runtimeGeneration = generationCounter.get(),
                        readiness = MagicTouchModelReadiness.FAILED,
                    )
                    if (attempt + 1 < MAX_INITIALIZATION_ATTEMPTS) {
                        runCatching { engine.release() }
                        synchronized(engineLock) { if (nativeEngine === engine) nativeEngine = null }
                        generationCounter.incrementAndGet()
                    }
                }
            }
            throw IllegalStateException("MAGICTOUCH_INITIALIZATION_RETRIES_EXHAUSTED", lastFailure)
        }
    }

    suspend fun engine(): FishSegmentationEngine {
        val pendingPrewarm = synchronized(engineLock) { preloadJob?.takeIf(Job::isActive) }
        if (pendingPrewarm != null && pendingPrewarm !== kotlinx.coroutines.currentCoroutineContext()[Job]) {
            val readiness = mutableState.value.readiness
            if (readiness in setOf(
                    MagicTouchModelReadiness.NOT_STARTED,
                    MagicTouchModelReadiness.MODEL_LOADED,
                    MagicTouchModelReadiness.WARMING,
                )
            ) pendingPrewarm.cancel(CancellationException("USER_RECOGNITION_PREEMPTS_MAGICTOUCH_PREWARM"))
            // LOADING may be inside a non-interruptible MediaPipe native call. Join it safely and
            // reuse its single instance instead of cancelling an allocation mid-flight.
            pendingPrewarm.join()
        }
        return initialize()
    }

    fun markWarmReady(runtimeGeneration: Long, warmUpMs: Long? = null): Boolean = synchronized(engineLock) {
        val current = mutableState.value
        if (current.state != SegmentationEngineState.READY || current.runtimeGeneration != runtimeGeneration) return@synchronized false
        mutableState.value = current.copy(
            readiness = MagicTouchModelReadiness.WARM_READY,
            warmUpMs = warmUpMs?.coerceAtLeast(0L) ?: current.warmUpMs,
            error = null,
        )
        true
    }

    fun markWarming(runtimeGeneration: Long): Boolean = synchronized(engineLock) {
        val current = mutableState.value
        if (current.state != SegmentationEngineState.READY || current.runtimeGeneration != runtimeGeneration) return@synchronized false
        mutableState.value = current.copy(readiness = MagicTouchModelReadiness.WARMING)
        true
    }

    fun markWarmupFailed(runtimeGeneration: Long, failureCode: String): Boolean = synchronized(engineLock) {
        val current = mutableState.value
        if (current.runtimeGeneration != runtimeGeneration ||
            current.readiness !in setOf(MagicTouchModelReadiness.MODEL_LOADED, MagicTouchModelReadiness.WARMING)
        ) return@synchronized false
        mutableState.value = current.copy(
            readiness = MagicTouchModelReadiness.FAILED,
            error = failureCode.ifBlank { "MAGICTOUCH_PREWARM_FAILED" },
        )
        true
    }

    fun cancel(sessionId: String, attemptId: String): Boolean =
        synchronized(engineLock) { nativeEngine }?.cancel(sessionId, attemptId) ?: false

    /** Best effort only; the OS still owns the final process teardown. */
    fun releaseBestEffort() {
        synchronized(engineLock) {
            val engine = nativeEngine ?: return
            if (releaseJob?.isActive == true) return
            mutableState.value = mutableState.value.copy(
                state = SegmentationEngineState.RELEASING,
                runtimeGeneration = generationCounter.get(),
                readiness = MagicTouchModelReadiness.RELEASING,
            )
            releaseJob = scope.launch {
                initMutex.withLock {
                    if (synchronized(engineLock) { nativeEngine !== engine }) return@withLock
                    val releaseResult = runCatching { engine.release() }
                    val diagnostics = engine.diagnosticsSnapshot()
                    synchronized(engineLock) {
                        if (nativeEngine === engine) nativeEngine = null
                        generationCounter.incrementAndGet()
                    }
                    mutableState.value = MagicTouchRuntimeSnapshot(
                        state = if (releaseResult.isSuccess) SegmentationEngineState.RELEASED else SegmentationEngineState.FAILED,
                        error = releaseResult.exceptionOrNull()?.message,
                        runtimeInstancesCreated = diagnostics.resources.runtimeInstancesCreated,
                        runtimeInstancesReleased = diagnostics.resources.runtimeInstancesReleased,
                        runtimeGeneration = generationCounter.get(),
                        readiness = if (releaseResult.isSuccess) MagicTouchModelReadiness.RELEASED else MagicTouchModelReadiness.FAILED,
                    )
                }
            }
        }
    }

    private fun createEngine(): FishSegmentationEngine {
        injectedEngineFactory?.let { return it() }
        val context = requireNotNull(appContext) { "MAGICTOUCH_APPLICATION_CONTEXT_MISSING" }
        // Keep MediaPipe classes out of the API 24 verifier path. This string is resolved only
        // after the API gate above has accepted API 28 or newer.
        val runtimeClass = Class.forName(MagicTouchModelSpec.ENGINE_CLASS_NAME)
        return runtimeClass.getConstructor(Context::class.java).newInstance(context) as FishSegmentationEngine
    }

    private companion object {
        const val MAX_INITIALIZATION_ATTEMPTS = 2
    }
}
