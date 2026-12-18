package com.yujian.ai.ai.startup

import java.util.EnumMap

/**
 * P0 supplementary contract (cold-start parallel initialization) gate identities.
 *
 * The first 11 are exactly the gates required by section 06; [YUJIAN_ENGINE_READY] is
 * their conjunction. [RESULT_RESOURCES_READY] and [EVIDENCE_WRITER_READY] are tracked
 * because section 01 lists them as startup resources, but they are not part of the
 * section-06 aggregate until their production owners expose real completion receipts.
 */
enum class EngineGate(val contractName: String, val resourceClass: StartupResourceClass, val requiredForAggregate: Boolean) {
    APP_READY("APP_READY", StartupResourceClass.MAIN, true),
    DETECTOR_READY("DETECTOR_READY", StartupResourceClass.CPU_INFERENCE, true),
    CLASSIFIER_READY("CLASSIFIER_READY", StartupResourceClass.CPU_INFERENCE, true),
    MAGICTOUCH_READY("MAGICTOUCH_READY", StartupResourceClass.CPU_INFERENCE, true),
    ORB_CPU_READY("ORB_CPU_READY", StartupResourceClass.CPU_ASSET, true),
    ORB_GPU_READY("ORB_GPU_READY", StartupResourceClass.GPU_GL, true),
    WATERLIGHT_CPU_READY("WATERLIGHT_CPU_READY", StartupResourceClass.CPU_ASSET, true),
    WATERLIGHT_GPU_READY("WATERLIGHT_GPU_READY", StartupResourceClass.GPU_GL, true),
    GLYPH_CPU_READY("GLYPH_CPU_READY", StartupResourceClass.CPU_ASSET, true),
    GLYPH_GPU_READY("GLYPH_GPU_READY", StartupResourceClass.GPU_GL, true),
    SCENE_ENGINE_READY("SCENE_ENGINE_READY", StartupResourceClass.STATE_MACHINE, true),

    RESULT_RESOURCES_READY("RESULT_RESOURCES_READY", StartupResourceClass.CPU_ASSET, false),
    EVIDENCE_WRITER_READY("EVIDENCE_WRITER_READY", StartupResourceClass.BACKGROUND_IO, false),
    ;

    companion object {
        val REQUIRED: List<EngineGate> = entries.filter { it.requiredForAggregate }
    }
}

enum class StartupResourceClass {
    /** Application main-thread initialization; must stay bounded and non-blocking. */
    MAIN,

    /** Model file verification, interpreter/session creation, CPU warm-up inference. */
    CPU_INFERENCE,

    /** CPU-side meshes, fonts, bitmaps, JSON contracts and other staged assets. */
    CPU_ASSET,

    /** Shader compile/link, texture/mesh/FBO/buffer upload; must run on the GL thread. */
    GPU_GL,

    /** Recognition state machine / stage controller construction. */
    STATE_MACHINE,

    /** Background evidence encoding and disk writes. */
    BACKGROUND_IO,
}

enum class StartupGatePhase {
    /** No start request observed yet. */
    NOT_REQUESTED,

    /** Dispatch requested and waiting for a bounded executor permit. */
    QUEUED,

    /** Real load/initialization is in progress. */
    LOADING,

    /** Real completion receipt accepted (warm inference / GPU upload / etc.). */
    READY,

    /** Initialization failed terminally; the feature must degrade, not fake ready. */
    FAILED,

    /** Released under memory pressure or explicitly degraded; not READY. */
    DEGRADED,
}

/**
 * Immutable receipt for one gate. [startedAtMs]/[completedAtMs] use a monotonic
 * process-local clock (nanoTime derived) and are not wall-clock timestamps.
 */
data class StartupGateReceipt(
    val gate: EngineGate,
    val phase: StartupGatePhase = StartupGatePhase.NOT_REQUESTED,
    val resourceVersion: String? = null,
    val startedAtMs: Long? = null,
    val completedAtMs: Long? = null,
    val elapsedMs: Long? = null,
    val error: String? = null,
    /**
     * Measured proof, e.g. warmUpMs, modelSha256, glContextGeneration, textureBytes,
     * drawPassSequence. A READY transition must carry at least one proof entry OR a
     * non-blank resource version from a real loader callback.
     */
    val proof: Map<String, String> = emptyMap(),
    val updatedAtMs: Long? = null,
) {
    val isReady: Boolean get() = phase == StartupGatePhase.READY
}

/**
 * Process-owned, thread-safe single source of truth for cold-start readiness.
 *
 * The registry deliberately refuses to turn a gate READY unless [begin] (or [queue] +
 * [begin]) observed a real start and the completion carries a version/proof. Merely
 * constructing a manager/engine object must not produce a READY receipt (contract §06).
 *
 * It does not schedule work itself: production owners call [queue]/[begin]/[succeed]/
 * [fail] from their own threads. GPU gates must only be completed from the GL-owned
 * thread after actual upload/presentation receipts.
 */
class EngineStartupRegistry(
    private val nowMs: () -> Long = { System.nanoTime() / NANOS_PER_MS },
) {
    private val lock = Any()
    private val receipts = EnumMap<EngineGate, StartupGateReceipt>(EngineGate::class.java)
    private val violations = mutableListOf<String>()

    init {
        synchronized(lock) {
            EngineGate.entries.forEach { gate ->
                receipts[gate] = StartupGateReceipt(gate = gate, updatedAtMs = nowMs())
            }
        }
    }

    fun receipt(gate: EngineGate): StartupGateReceipt = synchronized(lock) {
        receipts.getValue(gate)
    }

    fun snapshot(): Map<EngineGate, StartupGateReceipt> = synchronized(lock) {
        EnumMap(receipts)
    }

    fun protocolViolations(): List<String> = synchronized(lock) { violations.toList() }

    /** Record that work was accepted by a bounded scheduler but has not started. */
    fun queue(gate: EngineGate, resourceVersion: String? = null): Boolean = synchronized(lock) {
        val current = receipts.getValue(gate)
        if (current.phase in TERMINAL_OR_ACTIVE) return false
        val t = nowMs()
        receipts[gate] = current.copy(
            phase = StartupGatePhase.QUEUED,
            resourceVersion = resourceVersion ?: current.resourceVersion,
            startedAtMs = current.startedAtMs,
            updatedAtMs = t,
        )
        true
    }

    /**
     * Mark the real load as started. Single-flight: an active/terminal gate is not
     * restarted, so duplicate start calls cannot reset timing or create instances.
     * Retry from FAILED/DEGRADED is allowed and records a new attempt start.
     */
    fun begin(gate: EngineGate, resourceVersion: String? = null): Boolean = synchronized(lock) {
        val current = receipts.getValue(gate)
        // QUEUED means dispatch was accepted but real work has not started; the owner's
        // actual start callback must transition it to LOADING and set startedAtMs.
        if (current.phase in setOf(
                StartupGatePhase.LOADING,
                StartupGatePhase.READY,
            )
        ) {
            return false
        }
        val t = nowMs()
        receipts[gate] = StartupGateReceipt(
            gate = gate,
            phase = StartupGatePhase.LOADING,
            resourceVersion = resourceVersion ?: current.resourceVersion,
            startedAtMs = t,
            updatedAtMs = t,
        )
        true
    }

    /**
     * Complete a gate as READY. Returns false (and records a protocol violation) when
     * no start was observed or when there is no completion proof/version, preventing
     * "object constructed => READY" and fabricated readiness.
     */
    fun succeed(
        gate: EngineGate,
        resourceVersion: String? = null,
        proof: Map<String, String> = emptyMap(),
    ): Boolean = synchronized(lock) {
        val current = receipts.getValue(gate)
        val t = nowMs()
        val hasStart = current.startedAtMs != null &&
            current.phase in setOf(StartupGatePhase.QUEUED, StartupGatePhase.LOADING)
        val version = resourceVersion ?: current.resourceVersion
        val hasProof = proof.isNotEmpty() || !version.isNullOrBlank()
        if (!hasStart || !hasProof) {
            violations += buildString {
                append("READY_REJECTED gate=").append(gate.contractName)
                append(" hasStart=").append(hasStart)
                append(" phase=").append(current.phase)
                append(" hasProofOrVersion=").append(hasProof)
            }
            return false
        }
        val started = current.startedAtMs ?: t
        receipts[gate] = current.copy(
            phase = StartupGatePhase.READY,
            resourceVersion = version,
            completedAtMs = t,
            elapsedMs = (t - started).coerceAtLeast(0L),
            error = null,
            proof = proof,
            updatedAtMs = t,
        )
        true
    }

    fun fail(gate: EngineGate, error: String, resourceVersion: String? = null): Boolean = synchronized(lock) {
        val current = receipts.getValue(gate)
        if (current.phase == StartupGatePhase.READY) return false
        val t = nowMs()
        val started = current.startedAtMs
        receipts[gate] = current.copy(
            phase = StartupGatePhase.FAILED,
            resourceVersion = resourceVersion ?: current.resourceVersion,
            completedAtMs = t,
            elapsedMs = started?.let { (t - it).coerceAtLeast(0L) },
            error = error,
            updatedAtMs = t,
        )
        true
    }

    fun degrade(gate: EngineGate, reason: String): Boolean = synchronized(lock) {
        val current = receipts.getValue(gate)
        if (current.phase == StartupGatePhase.READY) return false
        val t = nowMs()
        receipts[gate] = current.copy(
            phase = StartupGatePhase.DEGRADED,
            completedAtMs = t,
            elapsedMs = current.startedAtMs?.let { (t - it).coerceAtLeast(0L) },
            error = reason,
            updatedAtMs = t,
        )
        true
    }

    /**
     * Invalidate a gate whose GPU/EGL context was lost after it had reached READY
     * (or while loading). Unlike [degrade], this is allowed to leave READY: a lost
     * EGL context / destroyed surface means previously uploaded GPU resources no
     * longer exist and the gate must not keep advertising READY. Recovery is a new
     * [begin] + [succeed] cycle carrying the new context generation.
     */
    fun invalidate(gate: EngineGate, reason: String): Boolean = synchronized(lock) {
        val current = receipts.getValue(gate)
        if (current.phase in setOf(StartupGatePhase.NOT_REQUESTED, StartupGatePhase.DEGRADED)) {
            return false
        }
        val t = nowMs()
        receipts[gate] = current.copy(
            phase = StartupGatePhase.DEGRADED,
            completedAtMs = t,
            elapsedMs = current.startedAtMs?.let { (t - it).coerceAtLeast(0L) },
            error = reason,
            updatedAtMs = t,
        )
        true
    }

    /** All section-06 required gates are genuinely READY. DEGRADED/FAILED do not count. */
    fun isEngineReady(): Boolean = synchronized(lock) {
        EngineGate.REQUIRED.all { receipts.getValue(it).isReady }
    }

    fun blockingGates(): List<EngineGate> = synchronized(lock) {
        EngineGate.REQUIRED.filterNot { receipts.getValue(it).isReady }
    }

    /** Stable key=value lines suitable for logcat and Evidence text artifacts. */
    fun toLogLines(): List<String> = synchronized(lock) {
        val t = nowMs()
        EngineGate.entries.map { gate ->
            val r = receipts.getValue(gate)
            buildString {
                append(gate.contractName).append('=').append(r.phase.name)
                append(" class=").append(gate.resourceClass.name)
                r.elapsedMs?.let { append(" elapsed_ms=").append(it) }
                r.resourceVersion?.let { append(" version=").append(it) }
                if (r.proof.isNotEmpty()) {
                    append(" proof=")
                    append(r.proof.entries.joinToString(",") { "${it.key}=${it.value}" })
                }
                r.error?.let { append(" error=").append(it) }
                append(" age_ms=").append((t - (r.updatedAtMs ?: t)).coerceAtLeast(0L))
            }
        } + listOf("YUJIAN_ENGINE_READY=" + isEngineReady())
    }

    companion object {
        private const val NANOS_PER_MS = 1_000_000L

        private val TERMINAL_OR_ACTIVE = setOf(
            StartupGatePhase.QUEUED,
            StartupGatePhase.LOADING,
            StartupGatePhase.READY,
        )
    }
}
