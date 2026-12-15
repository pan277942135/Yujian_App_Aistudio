package com.yujian.ai.magictouch.runtime

import android.content.Context
import android.os.Build
import com.yujian.ai.ai.subject.segmentation.FishSegmentationEngine
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class MagicTouchRuntimeSnapshot(
    val state: SegmentationEngineState = SegmentationEngineState.NOT_STARTED,
    val error: String? = null,
    val modelSha256: String? = null,
    val runtimeInstancesCreated: Int = 0,
    val runtimeInstancesReleased: Int = 0,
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
    private var releaseRequested = false
    private val mutableState = MutableStateFlow(MagicTouchRuntimeSnapshot())
    val state: StateFlow<MagicTouchRuntimeSnapshot> = mutableState.asStateFlow()

    fun startPreload() {
        synchronized(engineLock) {
            if (mutableState.value.state in setOf(
                    SegmentationEngineState.READY,
                    SegmentationEngineState.FAILED,
                    SegmentationEngineState.RELEASING,
                    SegmentationEngineState.RELEASED,
                ) || preloadJob?.isActive == true
            ) return
            preloadJob = scope.launch { runCatching { initialize() } }
        }
    }

    suspend fun initialize(): FishSegmentationEngine = initMutex.withLock {
        val apiLevel = apiLevelProvider()
        if (apiLevel < MagicTouchModelSpec.MINIMUM_API) {
            val unsupported = "MAGICTOUCH_UNSUPPORTED_API_LEVEL:$apiLevel:requires=${MagicTouchModelSpec.MINIMUM_API}"
            mutableState.value = mutableState.value.copy(state = SegmentationEngineState.FAILED, error = unsupported)
            error(unsupported)
        }
        val engine = synchronized(engineLock) {
            nativeEngine ?: createEngine().also { nativeEngine = it }
        }
        when (engine.state) {
            SegmentationEngineState.READY -> return@withLock engine
            SegmentationEngineState.FAILED -> error(mutableState.value.error ?: "MAGICTOUCH_INITIALIZATION_FAILED")
            SegmentationEngineState.RELEASING,
            SegmentationEngineState.RELEASED -> error("MAGICTOUCH_RUNTIME_RELEASED")
            else -> Unit
        }
        mutableState.value = mutableState.value.copy(state = SegmentationEngineState.INITIALIZING, error = null)
        try {
            engine.initialize()
            val diagnostics = engine.diagnosticsSnapshot()
            mutableState.value = MagicTouchRuntimeSnapshot(
                state = SegmentationEngineState.READY,
                modelSha256 = MagicTouchModelSpec.MODEL_SHA256,
                runtimeInstancesCreated = diagnostics.resources.runtimeInstancesCreated,
                runtimeInstancesReleased = diagnostics.resources.runtimeInstancesReleased,
            )
            engine
        } catch (error: Throwable) {
            mutableState.value = mutableState.value.copy(
                state = SegmentationEngineState.FAILED,
                error = error.message ?: error::class.java.simpleName,
            )
            throw error
        }
    }

    suspend fun engine(): FishSegmentationEngine = initialize()

    fun cancel(sessionId: String, attemptId: String): Boolean =
        synchronized(engineLock) { nativeEngine }?.cancel(sessionId, attemptId) ?: false

    /** Best effort only; the OS still owns the final process teardown. */
    fun releaseBestEffort() {
        synchronized(engineLock) {
            if (releaseRequested) return
            val engine = nativeEngine ?: return
            releaseRequested = true
            scope.launch {
                mutableState.value = mutableState.value.copy(state = SegmentationEngineState.RELEASING)
                runCatching { engine.release() }
                val diagnostics = engine.diagnosticsSnapshot()
                mutableState.value = mutableState.value.copy(
                    state = engine.state,
                    runtimeInstancesCreated = diagnostics.resources.runtimeInstancesCreated,
                    runtimeInstancesReleased = diagnostics.resources.runtimeInstancesReleased,
                )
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
}
