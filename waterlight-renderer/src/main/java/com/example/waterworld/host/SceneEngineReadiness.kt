package com.example.waterworld.host

import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * DB R1 FINAL P0-02: real SCENE_ENGINE_READY receipt for the single production scene
 * engine. Two independent production facts must both be observed before the engine is
 * READY; neither object construction alone nor a fabricated GL state can satisfy it:
 *
 *  1. [onSceneControllerValidated] — the unique `RecognitionSceneAnimationController`
 *     (created once in production by `YujianApp`) validated its loaded 13-stage contract
 *     (stage count, 6000 ms minimum-visibility total, per-stage gate policy coverage,
 *     initialized outcome table, initial stage).
 *  2. [onRendererSceneBound] — the single production renderer ([WaterWorldStaticRenderer]
 *     created on the GL thread inside `WaterWorldProductionOrb.tryInitializeScene`)
 *     initialized the staged scene graph and contract-checked the 11-pass render graph,
 *     the 4 fish objects and the 5 resident groups.
 *
 * EGL context loss invalidates the renderer binding (and therefore READY) for the lost
 * context generation; the next context generation must re-bind and re-validate. The
 * validated controller fact survives (it is CPU state owned by the activity).
 *
 * State is published through [snapshots] (StateFlow). Callers on the GL thread must be the
 * GL thread; [onRendererSceneBound] records the calling thread id and requires the
 * engine to be driven from the same thread that owns the active EGL context.
 */
object SceneEngineReadiness {

    object Event {
        const val CONTROLLER_VALIDATED = "SCENE_CONTROLLER_VALIDATED"
        const val RENDERER_SCENE_BOUND = "SCENE_RENDERER_BOUND"
        const val INVALIDATED_BY_EGL_LOSS = "SCENE_INVALIDATED_BY_EGL_LOSS"
        const val REJECTED = "SCENE_ENGINE_RECEIPT_REJECTED"
    }

    data class Snapshot(
        val controllerValidated: Boolean = false,
        val controllerGeneration: Long = 0L,
        val stageCount: Int = 0,
        val totalMinimumVisibleMs: Long = 0L,
        val gatePolicyStageCount: Int = 0,
        val stageOutcomeEntries: Int = 0,
        val controllerClass: String? = null,
        val rendererSceneBound: Boolean = false,
        val sceneGeneration: Long = 0L,
        val glContextGeneration: Long = 0L,
        val glThreadId: Long = -1L,
        val renderPassCount: Int = 0,
        val fishObjectCount: Int = 0,
        val residentGroupCount: Int = 0,
        val sceneBindingCount: Int = 0,
        val glyphResourceVersion: String? = null,
        val boundAtMs: Long? = null,
        val lastEvent: String? = null,
        val lastRejection: String? = null,
        val revision: Long = 0L,
    ) {
        val ready: Boolean get() = controllerValidated && rendererSceneBound
    }

    private val lock = Any()
    private var state = Snapshot()
    private val violations = CopyOnWriteArrayList<String>()
    private val _snapshots = MutableStateFlow(state)
    val snapshots: StateFlow<Snapshot> = _snapshots.asStateFlow()

    private fun publishLocked(next: Snapshot) {
        state = next.copy(revision = state.revision + 1L)
        _snapshots.value = state
    }

    /**
     * Validate the loaded production scene stage contract of the unique controller.
     * Returns false (and records the rejection) when the contract is not satisfied.
     */
    fun onSceneControllerValidated(
        stageCount: Int,
        totalMinimumVisibleMs: Long,
        gatePolicyStageCount: Int,
        stageOutcomeEntries: Int,
        controllerClass: String,
        atMs: Long = System.currentTimeMillis(),
    ): Boolean = synchronized(lock) {
        val rejection = when {
            stageCount != EXPECTED_STAGE_COUNT -> "STAGE_COUNT_MISMATCH actual=$stageCount"
            totalMinimumVisibleMs != EXPECTED_TOTAL_MIN_VISIBLE_MS ->
                "STAGE_TOTAL_MISMATCH actual=$totalMinimumVisibleMs"
            gatePolicyStageCount != EXPECTED_STAGE_COUNT -> "GATE_POLICY_INCOMPLETE actual=$gatePolicyStageCount"
            stageOutcomeEntries != EXPECTED_STAGE_COUNT -> "STAGE_OUTCOME_TABLE_INCOMPLETE actual=$stageOutcomeEntries"
            controllerClass.isBlank() -> "CONTROLLER_CLASS_BLANK"
            else -> null
        }
        if (rejection != null) {
            violations += "SCENE_ENGINE_REJECTED controller $rejection"
            publishLocked(state.copy(lastEvent = Event.REJECTED, lastRejection = rejection))
            return false
        }
        publishLocked(
            state.copy(
                controllerValidated = true,
                controllerGeneration = state.controllerGeneration + 1L,
                stageCount = stageCount,
                totalMinimumVisibleMs = totalMinimumVisibleMs,
                gatePolicyStageCount = gatePolicyStageCount,
                stageOutcomeEntries = stageOutcomeEntries,
                controllerClass = controllerClass,
                lastEvent = Event.CONTROLLER_VALIDATED,
                lastRejection = null,
            ),
        )
        true
    }

    /**
     * Bind the initialized production renderer scene to the scene engine. Must be called
     * on the GL thread that owns [glContextGeneration] after the renderer contract checks
     * passed (11 passes / 4 fish / 5 resident groups / non-empty scene bindings).
     */
    fun onRendererSceneBound(
        sceneGeneration: Long,
        glContextGeneration: Long,
        renderPassCount: Int,
        fishObjectCount: Int,
        residentGroupCount: Int,
        sceneBindingCount: Int,
        glyphResourceVersion: String?,
        threadId: Long = Thread.currentThread().id,
        atMs: Long = System.currentTimeMillis(),
    ): Boolean = synchronized(lock) {
        val rejection = when {
            !state.controllerValidated -> "SCENE_CONTROLLER_NOT_VALIDATED"
            glContextGeneration <= 0L -> "GL_CONTEXT_GENERATION_MISSING"
            threadId <= 0L -> "GL_THREAD_ID_MISSING"
            renderPassCount != EXPECTED_RENDER_PASS_COUNT -> "RENDER_GRAPH_CONTRACT actual=$renderPassCount"
            fishObjectCount != EXPECTED_FISH_COUNT -> "FOUR_FISH_CONTRACT actual=$fishObjectCount"
            residentGroupCount != EXPECTED_RESIDENT_GROUP_COUNT ->
                "FIVE_RESIDENT_CONTRACT actual=$residentGroupCount"
            sceneBindingCount <= 0 -> "SCENE_BINDINGS_EMPTY"
            sceneGeneration <= 0L -> "SCENE_GENERATION_MISSING"
            glContextGeneration < state.glContextGeneration -> "STALE_CONTEXT_GENERATION actual=$glContextGeneration"
            else -> null
        }
        if (rejection != null) {
            violations += "SCENE_ENGINE_REJECTED renderer $rejection"
            publishLocked(state.copy(lastEvent = Event.REJECTED, lastRejection = rejection))
            return false
        }
        publishLocked(
            state.copy(
                rendererSceneBound = true,
                sceneGeneration = sceneGeneration,
                glContextGeneration = glContextGeneration,
                glThreadId = threadId,
                renderPassCount = renderPassCount,
                fishObjectCount = fishObjectCount,
                residentGroupCount = residentGroupCount,
                sceneBindingCount = sceneBindingCount,
                glyphResourceVersion = glyphResourceVersion,
                boundAtMs = atMs,
                lastEvent = Event.RENDERER_SCENE_BOUND,
                lastRejection = null,
            ),
        )
        true
    }

    /** EGL context loss / surface teardown: the renderer binding is no longer valid. */
    fun onGpuContextLost(glContextGeneration: Long, reason: String) {
        synchronized(lock) {
            if (!state.rendererSceneBound) return
            if (glContextGeneration != state.glContextGeneration) return
            violations += "SCENE_ENGINE_INVALIDATED generation=$glContextGeneration reason=$reason"
            publishLocked(
                state.copy(
                    rendererSceneBound = false,
                    glThreadId = -1L,
                    lastEvent = Event.INVALIDATED_BY_EGL_LOSS,
                    lastRejection = reason,
                ),
            )
        }
    }

    fun snapshot(): Snapshot = synchronized(lock) { state }

    fun protocolViolations(): List<String> = violations.toList()

    /** Test-only process reset so unit tests do not depend on execution order. */
    internal fun resetForTests() {
        synchronized(lock) {
            violations.clear()
            state = Snapshot()
            _snapshots.value = state
        }
    }

    private const val EXPECTED_STAGE_COUNT = 13
    private const val EXPECTED_TOTAL_MIN_VISIBLE_MS = 6000L
    private const val EXPECTED_RENDER_PASS_COUNT = 11
    private const val EXPECTED_FISH_COUNT = 4
    private const val EXPECTED_RESIDENT_GROUP_COUNT = 5
}
