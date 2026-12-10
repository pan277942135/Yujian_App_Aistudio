package com.yujian.ai.ai.subject

import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal enum class SlimSamNativeRunState {
    CREATED,
    RUNNING,
    TERMINATE_REQUESTED,
    TERMINATION_UNCONFIRMED,
    NATIVE_NOT_STARTED,
    NATIVE_RETURNED,
    CLEANUP_COMPLETED,
    CLEANUP_FAILED,
}

internal data class SlimSamNativeRunSnapshot(
    val runOptionsId: String,
    val state: SlimSamNativeRunState,
    val terminateRequested: Boolean,
    val nativeStarted: Boolean,
    val nativeReturned: Boolean,
    val terminationUnconfirmed: Boolean,
    val cleanupCompleted: Boolean,
    val failure: String?,
)

/** Tracks one synchronous ORT run while cancellation is delivered from a separate control thread. */
internal class SlimSamNativeRunController(
    private val runOptionsId: String,
    private val terminationExecutor: Executor,
    private val watchdogScheduler: ScheduledExecutorService,
    private val terminationWaitMs: Long = DEFAULT_TERMINATION_WAIT_MS,
    private val setTerminate: () -> Unit,
    private val onEvent: (event: String, detail: String?) -> Unit = { _, _ -> },
    private val onTerminationUnconfirmed: (reason: String) -> Unit = {},
) {
    private val lock = Any()
    private val terminateRequested = AtomicBoolean(false)
    private val nativeStarted = AtomicBoolean(false)
    private val nativeReturned = AtomicBoolean(false)
    private val nativeNotStarted = AtomicBoolean(false)
    private val terminationUnconfirmed = AtomicBoolean(false)
    private val cleanupCompleted = AtomicBoolean(false)
    private val cleanupSignal = CountDownLatch(1)
    @Volatile private var state = SlimSamNativeRunState.CREATED
    @Volatile private var failure: String? = null
    @Volatile private var watchdog: ScheduledFuture<*>? = null
    private var terminateCallFinished = true
    private var deferredResourceCleanup: (() -> Unit)? = null
    private var cleanupRegistered = false

    init {
        require(runOptionsId.isNotBlank())
        require(terminationWaitMs > 0)
    }

    /** Returns false after the first request or if the Native call already returned. */
    fun requestTermination(): Boolean {
        val accepted = synchronized(lock) {
            if (nativeReturned.get() || nativeNotStarted.get() || !terminateRequested.compareAndSet(false, true)) {
                false
            } else {
                terminateCallFinished = false
                state = SlimSamNativeRunState.TERMINATE_REQUESTED
                true
            }
        }
        if (!accepted) return false
        emitEvent("NATIVE_CANCEL_REQUESTED", null)
        emitEvent("NATIVE_TERMINATE_REQUESTED", null)

        try {
            watchdog = watchdogScheduler.schedule(
                {
                    if (!nativeReturned.get() && !nativeNotStarted.get()) {
                        markTerminationUnconfirmed("ORT Session.run did not return within ${terminationWaitMs}ms")
                    } else if (!terminationActionHasFinished()) {
                        markTerminationUnconfirmed("RunOptions.setTerminate did not return within ${terminationWaitMs}ms")
                    }
                },
                terminationWaitMs,
                TimeUnit.MILLISECONDS,
            )
            if ((nativeReturned.get() || nativeNotStarted.get()) && terminationActionHasFinished()) {
                watchdog?.cancel(false)
            }
        } catch (error: Throwable) {
            markTerminationUnconfirmed("termination watchdog unavailable: ${error.javaClass.simpleName}: ${error.message.orEmpty()}")
        }

        try {
            terminationExecutor.execute {
                if (nativeReturned.get() || nativeNotStarted.get()) {
                    onTerminationCallFinished()
                    return@execute
                }
                try {
                    setTerminate()
                    emitEvent("NATIVE_TERMINATE_CALL_RETURNED", null)
                } catch (error: Throwable) {
                    markTerminationUnconfirmed("RunOptions.setTerminate failed: ${error.javaClass.simpleName}: ${error.message.orEmpty()}")
                } finally {
                    onTerminationCallFinished()
                }
            }
        } catch (error: Throwable) {
            markTerminationUnconfirmed("termination control thread unavailable: ${error.javaClass.simpleName}: ${error.message.orEmpty()}")
            onTerminationCallFinished()
        }
        return true
    }

    fun tryNativeStarted(): Boolean {
        val accepted = synchronized(lock) {
            if (terminateRequested.get() || nativeReturned.get() || nativeNotStarted.get() || nativeStarted.get()) {
                false
            } else {
                nativeStarted.set(true)
                state = SlimSamNativeRunState.RUNNING
                true
            }
        }
        if (accepted) emitEvent("NATIVE_RUN_STARTED", null)
        return accepted
    }

    fun nativeStarted() {
        check(tryNativeStarted()) { "Native inference could not start for RunOptions $runOptionsId" }
    }

    /** Called only after the synchronous Session.run call has returned or thrown. */
    fun nativeReturned() {
        val accepted = synchronized(lock) {
            !nativeNotStarted.get() && nativeStarted.get() && nativeReturned.compareAndSet(false, true)
        }
        if (!accepted) return
        if (terminationActionHasFinished()) watchdog?.cancel(false)
        state = SlimSamNativeRunState.NATIVE_RETURNED
        emitEvent("NATIVE_RUN_RETURNED", null)
        runDeferredCleanupIfReady()
    }

    /** Settles a RunOptions object when cancellation wins before Session.run starts. */
    fun nativeNotStarted() {
        val accepted = synchronized(lock) {
            !nativeStarted.get() && nativeNotStarted.compareAndSet(false, true)
        }
        if (!accepted) return
        if (terminationActionHasFinished()) watchdog?.cancel(false)
        state = SlimSamNativeRunState.NATIVE_NOT_STARTED
        emitEvent("NATIVE_RUN_NOT_STARTED", null)
        runDeferredCleanupIfReady()
    }

    /** Registers cleanup; if Native is still running, the owner executes it after both calls settle. */
    fun finishResourceCleanup(releaseResources: () -> Unit) {
        val runNow = synchronized(lock) {
            check(!cleanupRegistered) { "Native run cleanup registered more than once" }
            cleanupRegistered = true
            if ((nativeReturned.get() || nativeNotStarted.get()) && terminateCallFinished) true else {
                deferredResourceCleanup = releaseResources
                false
            }
        }
        if (runNow) releaseResources()
    }

    /** Called after Ort.Result, tensors and RunOptions have been closed. */
    fun cleanupCompleted() {
        check(nativeReturned.get() || nativeNotStarted.get()) { "Native resources cannot be released before Session.run returns" }
        check(terminationActionHasFinished()) { "RunOptions cannot close before setTerminate returns" }
        if (!cleanupCompleted.compareAndSet(false, true)) return
        watchdog?.cancel(false)
        state = SlimSamNativeRunState.CLEANUP_COMPLETED
        emitEvent("RESOURCE_CLEANUP_END", null)
        cleanupSignal.countDown()
    }

    fun cleanupFailed(reason: String) {
        if (cleanupCompleted.get()) return
        failure = reason
        state = SlimSamNativeRunState.CLEANUP_FAILED
        emitEvent("RESOURCE_CLEANUP_FAILED", reason)
        cleanupSignal.countDown()
    }

    fun awaitCleanup(timeoutMs: Long): Boolean = cleanupSignal.await(timeoutMs, TimeUnit.MILLISECONDS) && cleanupCompleted.get()

    fun snapshot() = SlimSamNativeRunSnapshot(
        runOptionsId = runOptionsId,
        state = state,
        terminateRequested = terminateRequested.get(),
        nativeStarted = nativeStarted.get(),
        nativeReturned = nativeReturned.get(),
        terminationUnconfirmed = terminationUnconfirmed.get(),
        cleanupCompleted = cleanupCompleted.get(),
        failure = failure,
    )

    private fun markTerminationUnconfirmed(reason: String) {
        val nativeSettledAndControlFinished =
            (nativeReturned.get() || nativeNotStarted.get()) && terminationActionHasFinished()
        if (nativeSettledAndControlFinished || !terminationUnconfirmed.compareAndSet(false, true)) return
        failure = reason
        state = SlimSamNativeRunState.TERMINATION_UNCONFIRMED
        emitEvent("NATIVE_TERMINATION_UNCONFIRMED", reason)
        runCatching { onTerminationUnconfirmed(reason) }
    }

    private fun emitEvent(event: String, detail: String?) {
        runCatching { onEvent(event, detail) }
    }

    private fun onTerminationCallFinished() {
        val cleanup = synchronized(lock) {
            terminateCallFinished = true
            takeDeferredCleanupLocked()
        }
        if (nativeReturned.get() || nativeNotStarted.get()) watchdog?.cancel(false)
        cleanup?.invoke()
    }

    private fun runDeferredCleanupIfReady() {
        val cleanup = synchronized(lock) { takeDeferredCleanupLocked() }
        cleanup?.invoke()
    }

    private fun takeDeferredCleanupLocked(): (() -> Unit)? {
        if (!terminateCallFinished || (!nativeReturned.get() && !nativeNotStarted.get())) return null
        return deferredResourceCleanup.also { deferredResourceCleanup = null }
    }

    private fun terminationActionHasFinished(): Boolean = synchronized(lock) { terminateCallFinished }

    companion object {
        const val DEFAULT_TERMINATION_WAIT_MS = 5_000L
    }
}

/** Runs one synchronous ORT call off the cancellable coroutine thread and returns its result handle. */
@OptIn(InternalCoroutinesApi::class)
internal suspend fun <T : AutoCloseable> awaitSlimSamNativeRun(
    controller: SlimSamNativeRunController,
    nativeExecutor: Executor,
    onNativeRunFinished: (Throwable?) -> Unit = {},
    onResultCreated: (T) -> Unit = {},
    invoke: () -> T,
): T = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { controller.requestTermination() }
    val task = Runnable {
        if (!continuation.isActive || !controller.tryNativeStarted()) {
            controller.nativeNotStarted()
            if (continuation.isActive) {
                val token = continuation.tryResumeWithException(
                    IllegalStateException("Native run was prevented after its Attempt was cancelled or expired"),
                )
                if (token != null) continuation.completeResume(token)
            }
            return@Runnable
        }
        var result: T? = null
        var failure: Throwable? = null
        try {
            val produced = invoke()
            result = produced
            onResultCreated(produced)
        } catch (error: Throwable) {
            failure = error
        } finally {
            runCatching { onNativeRunFinished(failure) }
            controller.nativeReturned()
        }
        val error = failure
        if (error != null) {
            val token = continuation.tryResumeWithException(error)
            if (token != null) continuation.completeResume(token)
        } else {
            val value = requireNotNull(result)
            val token = continuation.tryResume(value)
            if (token != null) continuation.completeResume(token)
        }
    }
    try {
        nativeExecutor.execute(task)
    } catch (error: Throwable) {
        controller.nativeNotStarted()
        val token = continuation.tryResumeWithException(error)
        if (token != null) continuation.completeResume(token)
    }
}

@OptIn(InternalCoroutinesApi::class)
internal fun installSlimSamCancellationHandler(
    job: Job,
    controller: SlimSamNativeRunController,
): DisposableHandle = job.invokeOnCompletion(onCancelling = true, invokeImmediately = true) { cause ->
    if (cause != null) controller.requestTermination()
}

internal data class SlimSamNativeSessionSnapshot(
    val activeRunCount: Int,
    val acceptingRuns: Boolean,
    val poisoned: Boolean,
    val closeRequested: Boolean,
    val resourcesClosed: Boolean,
    val sessionGeneration: Long,
    val generationInvalidated: Boolean,
    val poisonReason: String?,
    val poisonRunId: String?,
    val nativeRunId: String?,
    val nativeRunStarted: Boolean,
    val nativeRunReturned: Boolean,
    val terminationRequested: Boolean,
    val terminationConfirmed: Boolean,
    val cleanupCompleted: Boolean,
    val resourceCloseFailure: String?,
)

/** Defers closing ORT Sessions and their shared SessionOptions until every Native run lease is released. */
internal class SlimSamNativeSessionGate(
    private val closeResources: () -> Unit,
) {
    private val lock = Any()
    /** One ORT Session is shared by encoder and decoder; every Native run owns this permit. */
    private val admissionMutex = Mutex()
    private var queuedAcquisitionCount = 0
    private var activeRunCount = 0
    private var acceptingRuns = true
    private var poisoned = false
    private var closeRequested = false
    private var resourcesClosed = false
    private var resourcesCloseStarted = false
    private var sessionGeneration = 1L
    private var generationInvalidated = false
    private var poisonReason: String? = null
    private var poisonRunId: String? = null
    private var nativeRunId: String? = null
    private var nativeRunStarted = false
    private var nativeRunReturned = false
    private var terminationRequested = false
    private var terminationConfirmed = false
    private var cleanupCompleted = false
    private var resourceCloseFailure: String? = null
    @Volatile private var stateListener: ((SlimSamNativeSessionSnapshot) -> Unit)? = null

    fun setStateListener(listener: ((SlimSamNativeSessionSnapshot) -> Unit)?) {
        stateListener = listener
        listener?.invoke(snapshot())
    }

    fun setSessionGeneration(generation: Long) {
        require(generation > 0L)
        val current = synchronized(lock) {
            check(activeRunCount == 0 && !closeRequested && !poisoned && !resourcesCloseStarted) {
                "Session generation can only be assigned before Native Sessions are used"
            }
            sessionGeneration = generation
            snapshotLocked()
        }
        stateListener?.invoke(current)
    }

    fun observeNativeRunEvent(runId: String, event: String) {
        val current = synchronized(lock) {
            if (nativeRunId == null || event == "NATIVE_RUN_STARTED") {
                nativeRunId = runId
                if (event == "NATIVE_RUN_STARTED") {
                    nativeRunStarted = true
                    nativeRunReturned = false
                    terminationRequested = false
                    terminationConfirmed = false
                    cleanupCompleted = false
                }
            }
            if (nativeRunId == runId) {
                when (event) {
                    "NATIVE_TERMINATE_REQUESTED" -> terminationRequested = true
                    "NATIVE_RUN_RETURNED" -> {
                        nativeRunReturned = true
                        terminationConfirmed = terminationRequested
                    }
                    "RESOURCE_CLEANUP_END" -> cleanupCompleted = true
                }
            }
            snapshotLocked()
        }
        stateListener?.invoke(current)
    }

    /**
     * Non-blocking compatibility API for synchronous lifecycle tests and callers. Production
     * inference uses [acquireQueued] so legal overlapping requests wait instead of failing BUSY.
     */
    fun acquire(): Lease? = synchronized(lock) {
        if (!acceptingRuns || closeRequested || resourcesClosed || queuedAcquisitionCount != 0 ||
            !admissionMutex.tryLock()
        ) return@synchronized null
        activeRunCount += 1
        Lease()
    }

    /** Fair, cancellable Native admission. Cancellation while queued never acquires a lease. */
    suspend fun acquireQueued(): Lease? {
        synchronized(lock) { queuedAcquisitionCount += 1 }
        var queueEntryPending = true
        var ownsAdmissionLock = false
        var leaseTransferred = false
        try {
            admissionMutex.lock()
            ownsAdmissionLock = true
            currentCoroutineContext().ensureActive()
            val lease = synchronized(lock) {
                queuedAcquisitionCount -= 1
                queueEntryPending = false
                if (!acceptingRuns || closeRequested || resourcesClosed) {
                    null
                } else {
                    check(activeRunCount == 0) { "Native admission mutex and active lease count diverged" }
                    activeRunCount += 1
                    Lease()
                }
            }
            if (lease != null) leaseTransferred = true
            return lease
        } finally {
            if (queueEntryPending) {
                synchronized(lock) { queuedAcquisitionCount -= 1 }
            }
            if (ownsAdmissionLock && !leaseTransferred) admissionMutex.unlock()
        }
    }

    fun requestClose() {
        val shouldClose = synchronized(lock) {
            acceptingRuns = false
            closeRequested = true
            takeCloseOwnershipLocked()
        }
        if (shouldClose) closeResourcesSafely()
        else stateListener?.invoke(snapshot())
    }

    /** A run exceeding the bounded termination wait makes its Sessions permanently non-reusable. */
    fun poison(reason: String = "NATIVE_TERMINATION_UNCONFIRMED", runId: String? = null) {
        val shouldClose = synchronized(lock) {
            acceptingRuns = false
            if (!poisoned) {
                poisoned = true
                poisonReason = reason
                poisonRunId = runId ?: nativeRunId
                sessionGeneration += 1L
                generationInvalidated = true
            }
            closeRequested = true
            takeCloseOwnershipLocked()
        }
        stateListener?.invoke(snapshot())
        if (shouldClose) closeResourcesSafely()
    }

    fun snapshot() = synchronized(lock) { snapshotLocked() }

    private fun snapshotLocked() =
        SlimSamNativeSessionSnapshot(
            activeRunCount = activeRunCount,
            acceptingRuns = acceptingRuns && !closeRequested && !resourcesClosed,
            poisoned = poisoned,
            closeRequested = closeRequested,
            resourcesClosed = resourcesClosed,
            sessionGeneration = sessionGeneration,
            generationInvalidated = generationInvalidated,
            poisonReason = poisonReason,
            poisonRunId = poisonRunId,
            nativeRunId = nativeRunId,
            nativeRunStarted = nativeRunStarted,
            nativeRunReturned = nativeRunReturned,
            terminationRequested = terminationRequested,
            terminationConfirmed = terminationConfirmed,
            cleanupCompleted = cleanupCompleted,
            resourceCloseFailure = resourceCloseFailure,
        )

    private fun release() {
        val shouldClose = synchronized(lock) {
            check(activeRunCount > 0) { "Native run lease released more than once" }
            activeRunCount -= 1
            takeCloseOwnershipLocked()
        }
        try {
            if (shouldClose) closeResourcesSafely() else stateListener?.invoke(snapshot())
        } finally {
            admissionMutex.unlock()
        }
    }

    private fun takeCloseOwnershipLocked(): Boolean {
        if (!closeRequested || activeRunCount != 0 || resourcesCloseStarted || resourcesClosed) return false
        resourcesCloseStarted = true
        return true
    }

    private fun closeResourcesSafely() {
        val failure = runCatching { closeResources() }.exceptionOrNull()
        val current = synchronized(lock) {
            resourcesClosed = failure == null
            resourceCloseFailure = failure?.let { "${it.javaClass.simpleName}:${it.message.orEmpty()}" }
            snapshotLocked()
        }
        stateListener?.invoke(current)
    }

    inner class Lease internal constructor() : AutoCloseable {
        private val released = AtomicBoolean(false)

        override fun close() {
            if (released.compareAndSet(false, true)) release()
        }
    }
}

internal object SlimSamSessionRecoveryReadiness {
    fun isSafe(
        poisoned: Boolean,
        generationInvalidated: Boolean,
        nativeRunStarted: Boolean,
        nativeRunReturned: Boolean,
        activeRunLeaseCount: Int,
        oldSessionCloseConfirmed: Boolean,
        closeFailure: String?,
    ): Boolean = poisoned && generationInvalidated && nativeRunStarted && nativeRunReturned &&
        activeRunLeaseCount == 0 && oldSessionCloseConfirmed && closeFailure == null
}

internal object SlimSamNativeRunExecutors {
    private val daemonFactory = ThreadFactory { task ->
        Thread(task, "slimsam-native-control").apply { isDaemon = true }
    }

    val termination = Executors.newCachedThreadPool(daemonFactory)
    val nativeRuns = Executors.newFixedThreadPool(2) { task ->
        Thread(task, "slimsam-native-run").apply { isDaemon = true }
    }
    val watchdog: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor(daemonFactory)
    val memorySampling: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "slimsam-memory-sampler").apply { isDaemon = true }
    }
    val eventLogging: Executor = Executors.newSingleThreadExecutor { task ->
        Thread(task, "slimsam-native-events").apply { isDaemon = true }
    }
}
