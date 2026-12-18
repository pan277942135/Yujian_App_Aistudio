package com.example.waterworld.host

import java.util.EnumMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide receipt hub for production GPU resource lifecycle (P0 contract §03/§06).
 *
 * This object is intentionally free of Android/EGL types so the state machine is unit
 * testable. The production GL owner ([WaterWorldProductionOrb]) must call it only from
 * its EGL render thread:
 *
 *  1. [onContextCreated] immediately after `eglMakeCurrent` succeeds and GL strings load.
 *  2. [onCompositeFramePresented] only after the real render graph passes AND
 *     `eglSwapBuffers` succeeds — object construction / FBO creation alone is not READY.
 *  3. [onGlyphGpuResourcesUploaded] only after the Glyph prewarm really uploaded its
 *     atlas / curve LUT / stroke geometry on the GL thread.
 *  4. [onContextReleased] on EGL teardown, surface destruction or EGL_CONTEXT_LOST so a
 *     stale READY receipt is reset and the next context generation must re-prove upload.
 *
 * Every state transition is published through [snapshots] (StateFlow). Application
 * subscribes to that flow instead of polling this object on a timer (P1-03).
 *
 * A report from a different thread than the one that owned the current EGL context is
 * rejected and recorded as a protocol violation; GPU resources must never be touched
 * from the Application main thread.
 *
 * GLYPH is deliberately not completed by an Orb composite frame: glyph atlas/runtime
 * upload has its own readiness path and must report separately.
 */
object ProductionGpuReadiness {

    enum class Engine { ORB, WATERLIGHT, GLYPH }

    enum class GpuState {
        /** No active EGL context generation for this engine yet. */
        NO_CONTEXT,

        /** Real GPU work presented successfully on the GL thread. */
        READY,

        /** EGL context/surface was lost or released; GPU resources must be re-uploaded. */
        LOST,

        /** A completion report was rejected (wrong thread / stale generation / bad proof). */
        REJECTED,
    }

    /** Unified EGL lifecycle event names (contract §03.3). */
    object EglEvent {
        const val CONTEXT_CREATED = "EGL_CONTEXT_CREATED"
        const val RESOURCES_UPLOADING = "EGL_RESOURCES_UPLOADING"
        const val FIRST_VALID_FRAME = "EGL_FIRST_VALID_FRAME"
        const val CONTEXT_LOST = "EGL_CONTEXT_LOST"
        const val CONTEXT_RECREATED = "EGL_CONTEXT_RECREATED"
    }

    data class GpuReceipt(
        val engine: Engine,
        val state: GpuState,
        val contextGeneration: Long,
        val glRenderer: String? = null,
        val glThreadId: Long = -1L,
        val frameSequence: Long? = null,
        val resourceVersion: String? = null,
        val proof: Map<String, String> = emptyMap(),
        val reason: String? = null,
        val lifecycleEvent: String? = null,
        val updatedAtMs: Long,
    )

    private val lock = Any()
    private val receipts = EnumMap<Engine, GpuReceipt>(Engine::class.java)
    private val violations = mutableListOf<String>()

    private var glThreadId: Long = -1L
    private var activeGeneration: Long = 0L
    private var contextActive: Boolean = false
    private var contextGenerationCount: Long = 0L

    private val _snapshots = MutableStateFlow<Map<Engine, GpuReceipt>>(emptyMap())

    /** Event-driven view of every GPU receipt; emits on each state transition. */
    val snapshots: StateFlow<Map<Engine, GpuReceipt>> = _snapshots.asStateFlow()

    init {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            Engine.entries.forEach { engine ->
                receipts[engine] = GpuReceipt(
                    engine = engine,
                    state = GpuState.NO_CONTEXT,
                    contextGeneration = 0L,
                    updatedAtMs = now,
                )
            }
            publishLocked()
        }
    }

    private fun publishLocked() {
        _snapshots.value = EnumMap(receipts)
    }

    /**
     * A new EGL context became current on [threadId]. Starting a new generation resets
     * every engine receipt: GPU uploads from an old context cannot survive it.
     */
    fun onContextCreated(
        contextGeneration: Long,
        glRenderer: String?,
        threadId: Long = currentThreadId(),
        atMs: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            activeGeneration = contextGeneration
            glThreadId = threadId
            contextActive = true
            contextGenerationCount += 1L
            val event = if (contextGenerationCount <= 1L) {
                EglEvent.CONTEXT_CREATED
            } else {
                EglEvent.CONTEXT_RECREATED
            }
            Engine.entries.forEach { engine ->
                receipts[engine] = GpuReceipt(
                    engine = engine,
                    state = GpuState.NO_CONTEXT,
                    contextGeneration = contextGeneration,
                    glRenderer = glRenderer,
                    glThreadId = threadId,
                    lifecycleEvent = event,
                    updatedAtMs = atMs,
                )
            }
            publishLocked()
        }
    }

    /**
     * Record a successfully presented Orb/WaterLight composite frame.
     *
     * Proof requirements mirror the production frame loop: [renderPassCount] must be the
     * full 11-pass water-world graph, [frameSequence] positive, and the call must originate
     * on the GL thread of [contextGeneration]. Returns false and records a violation
     * without marking READY when any requirement fails.
     */
    fun onCompositeFramePresented(
        contextGeneration: Long,
        glRenderer: String?,
        frameSequence: Long,
        renderPassCount: Int,
        fishObjectCount: Int,
        residentGroupCount: Int,
        threadId: Long = currentThreadId(),
        atMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val proof = linkedMapOf(
            "source" to "WaterWorldProductionTextureView.frameLoop",
            "framePresented" to "true",
            "renderPassCount" to renderPassCount.toString(),
            "fishObjectCount" to fishObjectCount.toString(),
            "residentGroupCount" to residentGroupCount.toString(),
            "glRenderer" to (glRenderer ?: "unknown"),
            "contextGeneration" to contextGeneration.toString(),
            "frameSequence" to frameSequence.toString(),
        )
        synchronized(lock) {
            val rejection = when {
                !contextActive -> "NO_ACTIVE_EGL_CONTEXT"
                contextGeneration != activeGeneration ->
                    "STALE_GENERATION expected=$activeGeneration actual=$contextGeneration"
                glThreadId != threadId ->
                    "WRONG_THREAD glThreadId=$glThreadId callerThreadId=$threadId"
                frameSequence <= 0L -> "INVALID_FRAME_SEQUENCE=$frameSequence"
                renderPassCount != REQUIRED_RENDER_PASS_COUNT ->
                    "RENDER_PASS_CONTRACT expected=$REQUIRED_RENDER_PASS_COUNT actual=$renderPassCount"
                fishObjectCount != REQUIRED_FISH_COUNT ->
                    "FOUR_FISH_CONTRACT expected=$REQUIRED_FISH_COUNT actual=$fishObjectCount"
                residentGroupCount != REQUIRED_RESIDENT_GROUP_COUNT ->
                    "FIVE_RESIDENT_CONTRACT expected=$REQUIRED_RESIDENT_GROUP_COUNT actual=$residentGroupCount"
                else -> null
            }
            if (rejection != null) {
                violations += "GPU_READY_REJECTED engines=ORB,WATERLIGHT $rejection"
                // Wrong-thread / stale-generation reports are caller errors and must not
                // mutate the active generation's lifecycle receipt (a valid READY from
                // the real GL thread is preserved). Invalid frame proof on the correct
                // context is a real GPU rejection and is surfaced as REJECTED.
                val callerError = rejection.startsWith("WRONG_THREAD") ||
                    rejection.startsWith("STALE_GENERATION") ||
                    rejection == "NO_ACTIVE_EGL_CONTEXT"
                if (!callerError) {
                    listOf(Engine.ORB, Engine.WATERLIGHT).forEach { engine ->
                        receipts[engine] = GpuReceipt(
                            engine = engine,
                            state = GpuState.REJECTED,
                            contextGeneration = contextGeneration,
                            glRenderer = glRenderer,
                            glThreadId = glThreadId,
                            frameSequence = frameSequence,
                            proof = proof,
                            reason = rejection,
                            lifecycleEvent = EglEvent.RESOURCES_UPLOADING,
                            updatedAtMs = atMs,
                        )
                    }
                    publishLocked()
                }
                return false
            }

            listOf(Engine.ORB, Engine.WATERLIGHT).forEach { engine ->
                receipts[engine] = GpuReceipt(
                    engine = engine,
                    state = GpuState.READY,
                    contextGeneration = contextGeneration,
                    glRenderer = glRenderer,
                    glThreadId = glThreadId,
                    frameSequence = frameSequence,
                    resourceVersion = "waterworld-gl-gen-$contextGeneration",
                    proof = proof,
                    lifecycleEvent = EglEvent.FIRST_VALID_FRAME,
                    updatedAtMs = atMs,
                )
            }
            publishLocked()
            return true
        }
    }

    /**
     * Record that the Glyph prewarm completed its real GPU upload on the GL thread:
     * object-mask atlas uploaded and verified (`hasUploadedAtlas`), RG8 curve LUT
     * uploaded (`hasUploadedCurveLut`), stroke geometry prepared, GL error clean and the
     * prewarm identity committed. This is the only path that may mark GLYPH GPU READY.
     *
     * Required [proof] keys (all must be present and non-blank):
     * `glyphAtlasReady`, `shaderReady`, `textureUploadReady`, `presentationOrUploadProof`.
     */
    fun onGlyphGpuResourcesUploaded(
        contextGeneration: Long,
        glRenderer: String?,
        resourceVersion: String,
        proof: Map<String, String>,
        threadId: Long = currentThreadId(),
        atMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val merged = linkedMapOf<String, String>().apply {
            putAll(proof)
            put("engine", Engine.GLYPH.name)
            put("contextGeneration", contextGeneration.toString())
            put("glThreadId", threadId.toString())
            put("gate", EglEvent.RESOURCES_UPLOADING)
        }
        synchronized(lock) {
            val missing = REQUIRED_GLYPH_PROOF_KEYS.filter { key ->
                val value = proof[key]
                value.isNullOrBlank() || value.equals("false", ignoreCase = true)
            }
            val rejection = when {
                !contextActive -> "NO_ACTIVE_EGL_CONTEXT"
                contextGeneration != activeGeneration ->
                    "STALE_GENERATION expected=$activeGeneration actual=$contextGeneration"
                glThreadId != threadId ->
                    "WRONG_THREAD glThreadId=$glThreadId callerThreadId=$threadId"
                resourceVersion.isBlank() -> "GLYPH_RESOURCE_VERSION_BLANK"
                missing.isNotEmpty() -> "GLYPH_PROOF_INCOMPLETE missing=$missing"
                else -> null
            }
            if (rejection != null) {
                violations += "GPU_READY_REJECTED engine=GLYPH $rejection"
                val callerError = rejection.startsWith("WRONG_THREAD") ||
                    rejection.startsWith("STALE_GENERATION") ||
                    rejection == "NO_ACTIVE_EGL_CONTEXT"
                if (!callerError) {
                    receipts[Engine.GLYPH] = GpuReceipt(
                        engine = Engine.GLYPH,
                        state = GpuState.REJECTED,
                        contextGeneration = contextGeneration,
                        glRenderer = glRenderer,
                        glThreadId = glThreadId,
                        resourceVersion = resourceVersion,
                        proof = merged,
                        reason = rejection,
                        updatedAtMs = atMs,
                    )
                    publishLocked()
                }
                return false
            }
            receipts[Engine.GLYPH] = GpuReceipt(
                engine = Engine.GLYPH,
                state = GpuState.READY,
                contextGeneration = contextGeneration,
                glRenderer = glRenderer,
                glThreadId = glThreadId,
                resourceVersion = resourceVersion,
                proof = merged,
                lifecycleEvent = EglEvent.RESOURCES_UPLOADING,
                updatedAtMs = atMs,
            )
            publishLocked()
            return true
        }
    }

    /**
     * Mark the current generation's GPU resources lost on EGL teardown / context loss.
     * A release for a stale generation is ignored so it cannot reset a newer context.
     */
    fun onContextReleased(
        reason: String,
        contextGeneration: Long,
        threadId: Long = currentThreadId(),
        atMs: Long = System.currentTimeMillis(),
    ) {
        synchronized(lock) {
            if (contextGeneration != activeGeneration) return
            violations += "GPU_CONTEXT_RELEASED generation=$contextGeneration reason=$reason threadId=$threadId"
            Engine.entries.forEach { engine ->
                val previous = receipts.getValue(engine)
                // GLYPH that never uploaded in this generation stays NO_CONTEXT rather
                // than being reported as LOST.
                val nextState = if (previous.state == GpuState.READY) GpuState.LOST else GpuState.NO_CONTEXT
                receipts[engine] = previous.copy(
                    state = nextState,
                    reason = reason,
                    proof = emptyMap(),
                    frameSequence = null,
                    resourceVersion = null,
                    lifecycleEvent = EglEvent.CONTEXT_LOST,
                    updatedAtMs = atMs,
                )
            }
            contextActive = false
            glThreadId = -1L
            publishLocked()
        }
    }

    fun receipt(engine: Engine): GpuReceipt = synchronized(lock) {
        receipts.getValue(engine)
    }

    fun snapshot(): Map<Engine, GpuReceipt> = synchronized(lock) { EnumMap(receipts) }

    fun protocolViolations(): List<String> = synchronized(lock) { violations.toList() }

    private fun currentThreadId(): Long = Thread.currentThread().id

    /** Test-only process reset so unit tests do not depend on execution order. */
    internal fun resetForTests(atMs: Long = 0L) {
        synchronized(lock) {
            glThreadId = -1L
            activeGeneration = 0L
            contextActive = false
            contextGenerationCount = 0L
            violations.clear()
            Engine.entries.forEach { engine ->
                receipts[engine] = GpuReceipt(
                    engine = engine,
                    state = GpuState.NO_CONTEXT,
                    contextGeneration = 0L,
                    updatedAtMs = atMs,
                )
            }
            publishLocked()
        }
    }

    private const val REQUIRED_RENDER_PASS_COUNT = 11
    private const val REQUIRED_FISH_COUNT = 4
    private const val REQUIRED_RESIDENT_GROUP_COUNT = 5

    /** Proof keys a GLYPH GPU receipt must carry (contract §03.1). */
    val REQUIRED_GLYPH_PROOF_KEYS: List<String> = listOf(
        "glyphAtlasReady",
        "shaderReady",
        "textureUploadReady",
        "presentationOrUploadProof",
    )
}
