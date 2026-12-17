package com.example.waterworld.host

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future

/** Versioned process-owned single-flight slot with bounded retry per independent consumer cycle. */
internal class ProcessPreloadSlot<T>(
    private val name: String,
    private val maxAttemptsPerCycle: Int = 2,
    private val isDeterministicFailure: (Throwable) -> Boolean = ::isKnownDeterministicPreloadFailure,
) {
    private var generation = 0L
    private var resourceVersion: String? = null
    private var cycleId: String? = null
    private var attemptsInCycle = 0
    private var activeFuture: Future<T>? = null
    private var lastFuture: Future<T>? = null
    private var cachedValue: T? = null
    private var hasCachedValue = false
    private var failure: Throwable? = null
    private var deterministicFailure = false

    @Synchronized
    fun request(
        version: String,
        requestCycleId: String,
        executor: ExecutorService,
        loader: () -> T,
    ): Future<T> {
        require(version.isNotBlank()) { "PRELOAD_RESOURCE_VERSION_EMPTY:$name" }
        require(requestCycleId.isNotBlank()) { "PRELOAD_CYCLE_ID_EMPTY:$name" }
        if (resourceVersion != version) {
            generation++
            resourceVersion = version
            cycleId = null
            attemptsInCycle = 0
            activeFuture = null
            lastFuture = null
            cachedValue = null
            hasCachedValue = false
            failure = null
            deterministicFailure = false
        }
        if (hasCachedValue) {
            @Suppress("UNCHECKED_CAST")
            return CompletableFuture.completedFuture(cachedValue as T)
        }
        activeFuture?.takeIf { !it.isDone }?.let { return it }
        failure?.takeIf { deterministicFailure }?.let { return failedFuture(it) }

        if (cycleId != requestCycleId) {
            cycleId = requestCycleId
            attemptsInCycle = 0
        }
        if (attemptsInCycle >= maxAttemptsPerCycle) {
            return failedFuture(failure ?: IllegalStateException("PRELOAD_ATTEMPTS_EXHAUSTED:$name"))
        }

        attemptsInCycle++
        val requestGeneration = generation
        val requestedVersion = version
        // Publish the shared handle before dispatch: a fast loader can finish before
        // dispatch returns, and concurrent consumers must still coalesce onto one handle.
        val future = CompletableFuture<T>()
        activeFuture = future
        lastFuture = future
        try {
            executor.execute {
                try {
                    val loaded = loader()
                    synchronized(this) {
                        if (generation == requestGeneration && resourceVersion == requestedVersion) {
                            cachedValue = loaded
                            hasCachedValue = true
                            failure = null
                            deterministicFailure = false
                            activeFuture = null
                        }
                    }
                    future.complete(loaded)
                } catch (caught: Throwable) {
                    synchronized(this) {
                        if (generation == requestGeneration && resourceVersion == requestedVersion) {
                            failure = caught
                            deterministicFailure = isDeterministicFailure(caught)
                            activeFuture = null
                        }
                    }
                    future.completeExceptionally(caught)
                }
            }
        } catch (rejected: Throwable) {
            synchronized(this) {
                if (generation == requestGeneration && resourceVersion == requestedVersion) {
                    activeFuture = null
                    lastFuture = null
                }
            }
            future.completeExceptionally(rejected)
        }
        return future
    }

    @Synchronized
    fun snapshot(): Snapshot = Snapshot(
        resourceVersion = resourceVersion,
        cycleId = cycleId,
        attemptsInCycle = attemptsInCycle,
        loading = activeFuture?.isDone == false,
        futureIdentity = lastFuture?.let { System.identityHashCode(it) } ?: 0,
        ready = hasCachedValue,
        deterministicFailure = deterministicFailure,
        failure = failure?.let { "${it.javaClass.name}:${it.message.orEmpty()}" },
    )

    data class Snapshot(
        val resourceVersion: String?,
        val cycleId: String?,
        val attemptsInCycle: Int,
        val loading: Boolean,
        val futureIdentity: Int,
        val ready: Boolean,
        val deterministicFailure: Boolean,
        val failure: String?,
    )

    private fun failedFuture(cause: Throwable): Future<T> = CompletableFuture<T>().also {
        it.completeExceptionally(cause)
    }
}

internal fun unwrapPreloadFailure(failure: Throwable): Throwable =
    if (failure is ExecutionException) failure.cause ?: failure else failure

internal fun isKnownDeterministicPreloadFailure(failure: Throwable): Boolean =
    generateSequence(failure as Throwable?) { it.cause }.any { cause ->
        cause is IllegalArgumentException ||
            listOf(
                "SHA_MISMATCH",
                "SIZE_MISMATCH",
                "SCHEMA_MISMATCH",
                "VERSION_MISMATCH",
                "SOURCE_COMMIT_MISMATCH",
                "TREE_SHA256_MISMATCH",
                "IDENTITY_CONTRACT",
                "CLASS_MAP_",
                "VISUAL_FIDELITY_CONTRACT",
                "COUNT_MISMATCH",
            ).any { marker -> cause.message.orEmpty().contains(marker) }
    }
