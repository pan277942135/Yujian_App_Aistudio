package com.example.waterworld.host

import java.util.EnumMap

/**
 * Process-wide receipt hub for production GPU resource lifecycle (P0 contract §03/§06).
 *
 * This object is intentionally free of Android/EGL types so the state machine is unit
 * testable. The production GL owner ([WaterWorldProductionTextureView]) must call it
 * only from its EGL render thread:
 *
 *  1. [onContextCreated] immediately after `eglMakeCurrent` succeeds and GL strings load.
 *  2. [onCompositeFramePresented] only after the real render graph passes AND
 *     `eglSwapBuffers` succeeds — object construction / FBO creation alone is not READY.
 *  3. [onContextReleased] on EGL teardown, surface destruction or EGL_CONTEXT_LOST so a
 *     stale READY receipt is reset and the next context generation must re-prove upload.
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

    data class GpuReceipt(
        val engine: Engine,
        val state: GpuState,
        val contextGeneration: Long,
        val glRenderer: String? = null,
        val frameSequence: Long? = null,
        val proof: Map<String, String> = emptyMap(),
        val reason: String? = null,
        val updatedAtMs: Long,
    )

    private val lock = Any()
    private val receipts = EnumMap<Engine, GpuReceipt>(Engine::class.java)
    private val violations = mutableListOf<String>()

    private var glThreadId: Long = -1L
    private var activeGeneration: Long = 0L
    private var contextActive: Boolean = false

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
        }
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
            Engine.entries.forEach { engine ->
                receipts[engine] = GpuReceipt(
                    engine = engine,
                    state = GpuState.NO_CONTEXT,
                    contextGeneration = contextGeneration,
                    glRenderer = glRenderer,
                    updatedAtMs = atMs,
                )
            }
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
                            frameSequence = frameSequence,
                            proof = proof,
                            reason = rejection,
                            updatedAtMs = atMs,
                        )
                    }
                }
                return false
            }

            listOf(Engine.ORB, Engine.WATERLIGHT).forEach { engine ->
                receipts[engine] = GpuReceipt(
                    engine = engine,
                    state = GpuState.READY,
                    contextGeneration = contextGeneration,
                    glRenderer = glRenderer,
                    frameSequence = frameSequence,
                    proof = proof,
                    updatedAtMs = atMs,
                )
            }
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
                    updatedAtMs = atMs,
                )
            }
            contextActive = false
            glThreadId = -1L
        }
    }

    fun receipt(engine: Engine): GpuReceipt = synchronized(lock) {
        receipts.getValue(engine)
    }

    fun snapshot(): Map<Engine, GpuReceipt> = synchronized(lock) { EnumMap(receipts) }

    fun protocolViolations(): List<String> = synchronized(lock) { violations.toList() }

    private fun currentThreadId(): Long = Thread.currentThread().id

    private const val REQUIRED_RENDER_PASS_COUNT = 11
    private const val REQUIRED_FISH_COUNT = 4
    private const val REQUIRED_RESIDENT_GROUP_COUNT = 5
}
