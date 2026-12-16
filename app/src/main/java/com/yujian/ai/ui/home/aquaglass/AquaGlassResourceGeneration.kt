package com.yujian.ai.ui.home.aquaglass

import java.util.concurrent.atomic.AtomicLong

/**
 * R3-01 — process-wide resource generations for the Aqua Glass home.
 *
 * The recycled-bitmap crash was never a "catch the exception" problem: the page kept publishing a
 * bitmap to Compose/shaders and then let another owner free it. R3-01 therefore gives every shared
 * graphical resource an explicit lifecycle instead of a best-effort one:
 *
 *  - **generation** changes whenever the caches drop their references (low memory, explicit
 *    release). Anything computed against an older generation is stale and must not be committed.
 *  - **sessionEpoch** changes when the account/session changes, so a slow request from the previous
 *    account can never paint over the new one.
 *  - **requestId** is a monotonic identity for one async job, so a slow request A that resolves
 *    after a fast request B can be recognised and dropped.
 *
 * Nothing here recycles a bitmap. Callers stop *publishing* stale results; Android reclaims the
 * pixels when the last consumer lets go.
 */
internal object AquaGlassResourceGeneration {
    private val generation = AtomicLong(1)
    private val sessionEpoch = AtomicLong(1)
    private val requestIds = AtomicLong(0)
    private val reasons = ArrayList<String>()

    /** Current cache generation. A render key that captured an older value is stale. */
    fun current(): Long = generation.get()

    /** Current account/session epoch. */
    fun session(): Long = sessionEpoch.get()

    fun nextRequestId(): Long = requestIds.incrementAndGet()

    /** Drops every cache generation: all previously computed keys become misses. */
    @Synchronized
    fun bump(reason: String): Long {
        val next = generation.incrementAndGet()
        reasons.add("$next:$reason")
        while (reasons.size > MAX_REASONS) reasons.removeAt(0)
        return next
    }

    /** New account/session: both the epoch and the generation move forward. */
    @Synchronized
    fun newSession(reason: String): Long {
        val next = sessionEpoch.incrementAndGet()
        bump("session:$reason")
        return next
    }

    fun isCurrentGeneration(token: Long): Boolean = token == generation.get()

    fun isCurrentSession(token: Long): Boolean = token == sessionEpoch.get()

    /** Human-readable trail for the evidence dump (oldest first). */
    @Synchronized
    fun trail(): List<String> = reasons.toList()

    @Synchronized
    fun resetForTest() {
        generation.set(1)
        sessionEpoch.set(1)
        requestIds.set(0)
        reasons.clear()
    }

    private const val MAX_REASONS = 32
}

/**
 * R3-01: identity of one async render job. `isStale` is the single predicate an async body must
 * check before committing its result to Compose state or to a cache.
 */
internal data class AquaGlassRenderToken(
    val requestId: Long,
    val generation: Long,
    val sessionEpoch: Long,
) {
    val isStale: Boolean
        get() = !AquaGlassResourceGeneration.isCurrentGeneration(generation) ||
            !AquaGlassResourceGeneration.isCurrentSession(sessionEpoch)

    override fun toString(): String = "token#$requestId@g$generation/e$sessionEpoch"
}

internal fun newAquaGlassRenderToken(): AquaGlassRenderToken = AquaGlassRenderToken(
    requestId = AquaGlassResourceGeneration.nextRequestId(),
    generation = AquaGlassResourceGeneration.current(),
    sessionEpoch = AquaGlassResourceGeneration.session(),
)
