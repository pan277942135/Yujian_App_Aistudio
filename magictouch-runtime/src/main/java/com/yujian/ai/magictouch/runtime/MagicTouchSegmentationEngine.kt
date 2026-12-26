package com.yujian.ai.magictouch.runtime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.framework.image.MPImage
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenterOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.Stroke
import com.yujian.ai.ai.subject.segmentation.AndroidBitmapSegmentationInput
import com.yujian.ai.ai.subject.segmentation.FishSegmentationEngine
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineCapabilities
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineDiagnostics
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineEvent
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineKind
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineState
import com.yujian.ai.ai.subject.segmentation.SegmentationMaskBuffer
import com.yujian.ai.ai.subject.segmentation.SegmentationPhaseTimings
import com.yujian.ai.ai.subject.segmentation.SegmentationPoint
import com.yujian.ai.ai.subject.segmentation.SegmentationPromptSource
import com.yujian.ai.ai.subject.segmentation.SegmentationPromptStroke
import com.yujian.ai.ai.subject.segmentation.SegmentationRequest
import com.yujian.ai.ai.subject.segmentation.SegmentationRequestIdentity
import com.yujian.ai.ai.subject.segmentation.SegmentationRequestLedger
import com.yujian.ai.ai.subject.segmentation.SegmentationResult
import com.yujian.ai.ai.subject.segmentation.SegmentationRuntimeResourceSnapshot
import com.yujian.ai.ai.subject.segmentation.SegmentationStrokeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.NonCancellable
import java.security.MessageDigest
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * API28+ isolated MediaPipe InteractiveSegmenter runtime, owned once per app process.
 */
class MagicTouchSegmentationEngine(context: Context) : FishSegmentationEngine {
    private val appContext = context.applicationContext
    private val stateLock = Any()
    private val lifecycleMutex = Mutex()
    private val operationMutex = Mutex()
    private val ledger = SegmentationRequestLedger()
    private val activeJobs = ConcurrentHashMap<String, ActiveRequest>()
    private val events = ArrayList<SegmentationEngineEvent>()
    private val releaseStarted = AtomicBoolean(false)
    private val releaseCompleted = CompletableDeferred<Unit>()

    @Volatile
    private var stateValue: SegmentationEngineState = SegmentationEngineState.NOT_STARTED
    @Volatile
    private var segmenter: InteractiveSegmenter? = null
    @Volatile
    private var lastError: String? = null
    @Volatile
    private var assetVerifyMs = 0L
    @Volatile
    private var modelLoadMs = 0L
    @Volatile
    private var runtimeInitializeMs = 0L

    private val runtimeInstancesCreated = AtomicInteger(0)
    private val runtimeInstancesReleased = AtomicInteger(0)
    private val internalBitmapsCreated = AtomicInteger(0)
    private val internalBitmapsReleased = AtomicInteger(0)
    private val inputMpImagesCreated = AtomicInteger(0)
    private val inputMpImagesReleased = AtomicInteger(0)
    private val maskMpImagesCreated = AtomicInteger(0)
    private val maskMpImagesReleased = AtomicInteger(0)
    private val maskBuffersCreated = AtomicInteger(0)
    private val maskBuffersReleased = AtomicInteger(0)
    private val activeNativeCalls = AtomicInteger(0)
    private val staleResultsDropped = AtomicInteger(0)
    private val cancelledRequests = AtomicInteger(0)
    private val warmUpGeneration = AtomicInteger(0)

    override val state: SegmentationEngineState get() = stateValue

    override val capabilities = SegmentationEngineCapabilities(
        kind = SegmentationEngineKind.MAGIC_TOUCH,
        minimumApi = MAGIC_TOUCH_MIN_API,
        acceptsInteractivePrompt = true,
        serializesNativeCalls = true,
        supportsNativeCancellation = false,
    )

    override suspend fun initialize() {
        lifecycleMutex.withLock {
            check(android.os.Build.VERSION.SDK_INT >= MAGIC_TOUCH_MIN_API) {
                "MAGICTOUCH_UNSUPPORTED_API_LEVEL:${android.os.Build.VERSION.SDK_INT}:requires=$MAGIC_TOUCH_MIN_API"
            }
            when (stateValue) {
                SegmentationEngineState.READY -> return
                SegmentationEngineState.FAILED -> error("MAGICTOUCH_INITIALIZATION_FAILED:${lastError.orEmpty()}")
                SegmentationEngineState.RELEASING,
                SegmentationEngineState.RELEASED -> error("MAGICTOUCH_RUNTIME_RELEASED")
                SegmentationEngineState.NOT_STARTED -> Unit
                SegmentationEngineState.INITIALIZING -> error("MAGICTOUCH_INITIALIZATION_REENTRANT")
            }
            setState(SegmentationEngineState.INITIALIZING)
            val totalStartNs = SystemClock.elapsedRealtimeNanos()
            try {
                val verifyStartNs = SystemClock.elapsedRealtimeNanos()
                val (assetBytes, assetSha) = withContext(Dispatchers.IO) { hashModelAsset() }
                assetVerifyMs = elapsedMs(verifyStartNs)
                check(assetBytes == MODEL_BYTES) { "MAGICTOUCH_MODEL_SIZE_MISMATCH:$assetBytes" }
                check(assetSha == MODEL_SHA256) { "MAGICTOUCH_MODEL_SHA256_MISMATCH:$assetSha" }
                record("MODEL_ASSET_VERIFY", "MODEL_ASSET_VERIFIED", verifyStartNs, SystemClock.elapsedRealtimeNanos(), detail = assetSha)

                val loadStartNs = SystemClock.elapsedRealtimeNanos()
                // MediaPipe extracts assets into a process-shared cache during native
                // creation. Instance-local lifecycle locks cannot serialize that step.
                // Keep the verified model path and never run two initializers at once.
                var pending: InteractiveSegmenter? = null
                val created = try {
                    withContext(Dispatchers.IO) {
                        nativeCreation.withLock {
                            val base = BaseOptions.builder().setModelAssetPath(verifiedModelFile().absolutePath).build()
                            val options = InteractiveSegmenterOptions.builder().setBaseOptions(base).build()
                            InteractiveSegmenter.createFromOptions(appContext, options).also {
                                pending = it
                                runtimeInstancesCreated.incrementAndGet()
                            }
                        }
                    }
                } catch (failure: Throwable) {
                    // Cancellation can win during dispatch back to the caller.
                    pending?.let { engine ->
                        try { engine.close() } finally { runtimeInstancesReleased.incrementAndGet() }
                    }
                    throw failure
                }
                modelLoadMs = elapsedMs(loadStartNs)
                val activated = synchronized(stateLock) {
                    if (stateValue != SegmentationEngineState.INITIALIZING) false
                    else {
                        segmenter = created
                        stateValue = SegmentationEngineState.READY
                        true
                    }
                }
                if (!activated) {
                    try {
                        created.close()
                    } finally {
                        runtimeInstancesReleased.incrementAndGet()
                    }
                    error("MAGICTOUCH_INITIALIZATION_SUPERSEDED_BY_RELEASE")
                }
                runtimeInitializeMs = elapsedMs(totalStartNs)
                record("MODEL_LOAD", "INTERACTIVE_SEGMENTER_READY", loadStartNs, SystemClock.elapsedRealtimeNanos(), detail = MODEL_SHA256)
                record("RUNTIME_INITIALIZATION", "RUNTIME_READY", totalStartNs, SystemClock.elapsedRealtimeNanos(), detail = "api_min=$MAGIC_TOUCH_MIN_API")
            } catch (error: Throwable) {
                lastError = error.message ?: error::class.java.simpleName
                synchronized(stateLock) {
                    if (stateValue == SegmentationEngineState.INITIALIZING) stateValue = SegmentationEngineState.FAILED
                }
                record("RUNTIME_INITIALIZATION", "RUNTIME_FAILED", totalStartNs, SystemClock.elapsedRealtimeNanos(), detail = lastError)
                throw error
            }
        }
    }

    /** Executes a real discarded MediaPipe inference on a private PREWARM_ONLY input. */
    override suspend fun warmUp(runtimeGeneration: Long): Long {
        check(runtimeGeneration >= 0L) { "MAGICTOUCH_PREWARM_RUNTIME_GENERATION_INVALID" }
        check(stateValue == SegmentationEngineState.READY) { "MAGICTOUCH_RUNTIME_NOT_READY:$stateValue" }
        val startedAtMs = SystemClock.uptimeMillis()
        val inputBitmap = Bitmap.createBitmap(PREWARM_EDGE, PREWARM_EDGE, Bitmap.Config.ARGB_8888)
        try {
            val pixels = IntArray(PREWARM_EDGE * PREWARM_EDGE) { index ->
                val x = index % PREWARM_EDGE
                val y = index / PREWARM_EDGE
                val light = 84 + ((x * 3 + y * 5) % 72)
                Color.rgb(light / 2, light, (light + x) % 180 + 40)
            }
            inputBitmap.setPixels(pixels, 0, PREWARM_EDGE, 0, 0, PREWARM_EDGE, PREWARM_EDGE)
            val encodedPixels = ByteBuffer.allocate(pixels.size * Int.SIZE_BYTES).order(ByteOrder.BIG_ENDIAN)
            pixels.forEach(encodedPixels::putInt)
            val inputHash = MessageDigest.getInstance("SHA-256").digest(encodedPixels.array())
                .joinToString("") { "%02x".format(it) }
            val sequence = warmUpGeneration.incrementAndGet()
            val sessionId = "PREWARM_ONLY:$runtimeGeneration"
            val attemptId = "PREWARM_ONLY:$runtimeGeneration:$sequence"
            val request = SegmentationRequest(
                identity = SegmentationRequestIdentity(
                    photoId = "PREWARM_IMAGE:$sequence",
                    sessionId = sessionId,
                    attemptId = attemptId,
                    generation = sequence.toLong(),
                    requestId = "PREWARM_ONLY:$runtimeGeneration:$sequence",
                    runtimeGeneration = runtimeGeneration,
                ),
                input = AndroidBitmapSegmentationInput(inputBitmap),
                photoSha256 = inputHash,
                promptStrokes = listOf(
                    SegmentationPromptStroke(
                        mode = SegmentationStrokeMode.POSITIVE,
                        points = listOf(SegmentationPoint(0.5f, 0.5f)),
                        source = SegmentationPromptSource.TEST_ONLY,
                    ),
                ),
                timeoutMs = PREWARM_TIMEOUT_MS,
            )
            val discarded = segment(request)
            try {
                check(discarded.identity == request.identity) { "MAGICTOUCH_PREWARM_IDENTITY_MISMATCH" }
                check(discarded.mask.width > 0 && discarded.mask.height > 0) { "MAGICTOUCH_PREWARM_MASK_INVALID" }
            } finally {
                discarded.close()
            }
            return (SystemClock.uptimeMillis() - startedAtMs).coerceAtLeast(0L)
        } finally {
            if (!inputBitmap.isRecycled) inputBitmap.recycle()
        }
    }

    override suspend fun segment(request: SegmentationRequest): SegmentationResult {
        check(stateValue == SegmentationEngineState.READY) { "MAGICTOUCH_RUNTIME_NOT_READY:$stateValue" }
        val bitmapInput = request.input as? AndroidBitmapSegmentationInput
            ?: throw IllegalArgumentException("MAGICTOUCH_BITMAP_INPUT_REQUIRED")
        require(request.promptStrokes.isNotEmpty()) { "MAGICTOUCH_TEST_OR_USER_PROMPT_REQUIRED" }
        require(!bitmapInput.bitmap.isRecycled) { "MAGICTOUCH_CALLER_BITMAP_RECYCLED" }
        require(bitmapInput.width == request.input.metadata.inputWidth && bitmapInput.height == request.input.metadata.inputHeight) {
            "MAGICTOUCH_INPUT_METADATA_DIMENSION_MISMATCH"
        }
        if (!ledger.begin(request.identity)) throw CancellationException("MAGICTOUCH_REQUEST_STALE_OR_CANCELLED")

        val job = currentCoroutineContext()[Job]
        activeJobs[request.identity.requestId] = ActiveRequest(request.identity, job)
        val pendingResult = AtomicReference<SegmentationResult?>(null)
        var delivered = false
        try {
            val result = withTimeout(request.timeoutMs) {
                operationMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    if (stateValue != SegmentationEngineState.READY) throw CancellationException("MAGICTOUCH_RUNTIME_CLOSING")
                    withContext(Dispatchers.IO) { runSerialized(request, bitmapInput, pendingResult) }
                }
            }
            val publicationClaimed = synchronized(stateLock) {
                stateValue == SegmentationEngineState.READY && ledger.claimPublication(request.identity)
            }
            if (!publicationClaimed) {
                throw CancellationException("MAGICTOUCH_RESULT_STALE_OR_CANCELLED_AFTER_DISPATCH")
            }
            check(pendingResult.compareAndSet(result, null)) { "MAGICTOUCH_RESULT_OWNERSHIP_MISMATCH" }
            delivered = true
            return result
        } catch (error: Throwable) {
            if (error !is CancellationException) lastError = error.message ?: error::class.java.simpleName
            throw error
        } finally {
            if (!delivered) pendingResult.getAndSet(null)?.close()
            activeJobs.remove(request.identity.requestId)
            ledger.finish(request.identity)
        }
    }

    private suspend fun runSerialized(
        request: SegmentationRequest,
        bitmapInput: AndroidBitmapSegmentationInput,
        pendingResult: AtomicReference<SegmentationResult?>,
    ): SegmentationResult {
        val totalStartNs = SystemClock.elapsedRealtimeNanos()
        var normalizeMs = 0L
        var buildMs = 0L
        var setImageMs = 0L
        var segmentMs = 0L
        var extractMs = 0L
        var validateMs = 0L
        var releaseMs = 0L
        var ownedBitmap: Bitmap? = null
        var inputImage: MPImage? = null
        var maskImage: MPImage? = null
        var maskBuffer: SegmentationMaskBuffer? = null
        activeNativeCalls.incrementAndGet()
        try {
            if (!ledger.canPublish(request.identity)) throw CancellationException("MAGICTOUCH_REQUEST_SUPERSEDED")
            check(stateValue == SegmentationEngineState.READY) { "MAGICTOUCH_RUNTIME_CLOSING" }
            val normalizeStartNs = SystemClock.elapsedRealtimeNanos()
            ownedBitmap = requireNotNull(bitmapInput.bitmap.copy(Bitmap.Config.ARGB_8888, false)) {
                "MAGICTOUCH_BITMAP_COPY_FAILED"
            }
            internalBitmapsCreated.incrementAndGet()
            check(ownedBitmap.width == bitmapInput.width && ownedBitmap.height == bitmapInput.height) {
                "MAGICTOUCH_BITMAP_COPY_CHANGED_GEOMETRY"
            }
            normalizeMs = elapsedMs(normalizeStartNs)
            record("INPUT_NORMALIZE", "CALLER_BITMAP_COPIED", normalizeStartNs, SystemClock.elapsedRealtimeNanos(), request.identity.requestId,
                detail = "${bitmapInput.width}x${bitmapInput.height}:${bitmapInput.metadata.pixelFormat}->ARGB_8888")

            val buildStartNs = SystemClock.elapsedRealtimeNanos()
            inputImage = BitmapImageBuilder(requireNotNull(ownedBitmap)).build()
            inputMpImagesCreated.incrementAndGet()
            buildMs = elapsedMs(buildStartNs)
            record("MPIMAGE_BUILD", "INPUT_MPIMAGE_CREATED", buildStartNs, SystemClock.elapsedRealtimeNanos(), request.identity.requestId,
                detail = "${inputImage.width}x${inputImage.height}:format=${inputImage.containedImageProperties.map { it.imageFormat }}")

            val nativeSegmenter = synchronized(stateLock) { segmenter }
                ?: throw IllegalStateException("MAGICTOUCH_SEGMENTER_MISSING")
            val setImageStartNs = SystemClock.elapsedRealtimeNanos()
            nativeSegmenter.setImage(requireNotNull(inputImage))
            setImageMs = elapsedMs(setImageStartNs)
            record("SET_IMAGE", "IMAGE_CONTEXT_READY", setImageStartNs, SystemClock.elapsedRealtimeNanos(), request.identity.requestId)
            currentCoroutineContext().ensureActive()
            if (!ledger.canPublish(request.identity)) throw CancellationException("MAGICTOUCH_REQUEST_SUPERSEDED_AFTER_SET_IMAGE")

            val segmentStartNs = SystemClock.elapsedRealtimeNanos()
            record("SEGMENT", "REAL_MODEL_SEGMENT_STARTED", segmentStartNs, segmentStartNs, request.identity.requestId,
                detail = "${request.identity.photoId}:${request.identity.sessionId}:${request.identity.attemptId}:${request.identity.generation}")
            maskImage = nativeSegmenter.segment(request.promptStrokes.map(::toMediaPipeStroke))
            maskMpImagesCreated.incrementAndGet()
            segmentMs = elapsedMs(segmentStartNs)
            record("SEGMENT", "REAL_MODEL_SEGMENT_COMPLETED", segmentStartNs, SystemClock.elapsedRealtimeNanos(), request.identity.requestId,
                detail = "model_sha256=$MODEL_SHA256")

            val extractStartNs = SystemClock.elapsedRealtimeNanos()
            val output = requireNotNull(maskImage)
            require(output.containedImageProperties.any { it.imageFormat == MPImage.IMAGE_FORMAT_VEC32F1 }) {
                "MAGICTOUCH_MASK_FORMAT_MISMATCH:${output.containedImageProperties.map { it.imageFormat }}"
            }
            val expected = output.width.toLong() * output.height.toLong()
            require(output.width > 0 && output.height > 0 && expected <= Int.MAX_VALUE) {
                "MAGICTOUCH_MASK_DIMENSIONS_INVALID:${output.width}x${output.height}"
            }
            val bytes = ByteBufferExtractor.extract(output, MPImage.IMAGE_FORMAT_VEC32F1)
                .order(java.nio.ByteOrder.nativeOrder())
            require(bytes.remaining().toLong() == expected * Float.SIZE_BYTES) {
                "MAGICTOUCH_MASK_BUFFER_LENGTH_MISMATCH:expected=${expected * Float.SIZE_BYTES}:actual=${bytes.remaining()}"
            }
            val floatBuffer = bytes.asFloatBuffer()
            val copiedValues = FloatArray(expected.toInt())
            require(floatBuffer.remaining() == copiedValues.size) { "MAGICTOUCH_MASK_FLOAT_COUNT_MISMATCH" }
            floatBuffer.get(copiedValues)
            extractMs = elapsedMs(extractStartNs)
            record("MASK_EXTRACT", "FLOAT32_MASK_COPIED", extractStartNs, SystemClock.elapsedRealtimeNanos(), request.identity.requestId,
                detail = "${output.width}x${output.height}:count=${copiedValues.size}")

            val validateStartNs = SystemClock.elapsedRealtimeNanos()
            maskBuffersCreated.incrementAndGet()
            maskBuffer = try {
                SegmentationMaskBuffer.validated(output.width, output.height, copiedValues) {
                    maskBuffersReleased.incrementAndGet()
                }
            } catch (error: Throwable) {
                maskBuffersCreated.decrementAndGet()
                throw error
            }
            validateMs = elapsedMs(validateStartNs)
            record("MASK_VALIDATE", "FLOAT32_MASK_VALIDATED", validateStartNs, SystemClock.elapsedRealtimeNanos(), request.identity.requestId,
                detail = "sha256=${requireNotNull(maskBuffer).statistics.sha256}:min=${maskBuffer.statistics.minimum}:max=${maskBuffer.statistics.maximum}")
            currentCoroutineContext().ensureActive()
            if (!ledger.canPublish(request.identity)) {
                staleResultsDropped.incrementAndGet()
                throw CancellationException("MAGICTOUCH_RESULT_STALE_OR_CANCELLED")
            }
        } catch (error: Throwable) {
            maskBuffer?.close()
            throw error
        } finally {
            val releaseStartNs = SystemClock.elapsedRealtimeNanos()
            try {
                maskImage?.close()
            } finally {
                if (maskImage != null) maskMpImagesReleased.incrementAndGet()
                try {
                    inputImage?.close()
                } finally {
                    if (inputImage != null) inputMpImagesReleased.incrementAndGet()
                    try {
                        ownedBitmap?.let { if (!it.isRecycled) it.recycle() }
                    } finally {
                        if (ownedBitmap != null) internalBitmapsReleased.incrementAndGet()
                        releaseMs = elapsedMs(releaseStartNs)
                        activeNativeCalls.decrementAndGet()
                        record("RESOURCE_RELEASE", "REQUEST_RESOURCES_RELEASED", releaseStartNs, SystemClock.elapsedRealtimeNanos(), request.identity.requestId)
                    }
                }
            }
        }

        val completedMask = requireNotNull(maskBuffer)
        if (!ledger.canPublish(request.identity) || stateValue != SegmentationEngineState.READY) {
            staleResultsDropped.incrementAndGet()
            completedMask.close()
            throw CancellationException("MAGICTOUCH_RESULT_STALE_AFTER_RESOURCE_RELEASE")
        }
        val endedNs = SystemClock.elapsedRealtimeNanos()
        val result = SegmentationResult(
            identity = request.identity,
            engine = SegmentationEngineKind.MAGIC_TOUCH,
            modelSha256 = MODEL_SHA256,
            inputMetadata = bitmapInput.metadata.copy(
                normalizationMs = bitmapInput.metadata.normalizationMs + normalizeMs,
            ),
            timings = SegmentationPhaseTimings(
                runtimeInitializeMs = runtimeInitializeMs,
                modelLoadMs = modelLoadMs,
                inputNormalizeMs = normalizeMs + bitmapInput.metadata.normalizationMs,
                mpImageBuildMs = buildMs,
                setImageMs = setImageMs,
                segmentMs = segmentMs,
                maskExtractMs = extractMs,
                maskValidateMs = validateMs,
                resourceReleaseMs = releaseMs,
                totalMs = elapsedMs(totalStartNs, endedNs),
            ),
            mask = completedMask,
        )
        check(pendingResult.compareAndSet(null, result)) { "MAGICTOUCH_RESULT_OWNERSHIP_SLOT_OCCUPIED" }
        return result
    }

    override fun cancel(sessionId: String, attemptId: String): Boolean {
        val cancelled = ledger.cancel(sessionId, attemptId)
        if (!cancelled) return false
        cancelledRequests.incrementAndGet()
        activeJobs.values
            .filter { it.identity.sessionId == sessionId && it.identity.attemptId == attemptId }
            .forEach { it.job?.cancel(CancellationException("MAGICTOUCH_REQUEST_CANCELLED")) }
        record("CANCELLATION", "ATTEMPT_CANCELLED", SystemClock.elapsedRealtimeNanos(), SystemClock.elapsedRealtimeNanos(), detail = "$sessionId/$attemptId")
        return true
    }

    override suspend fun release(): Unit = withContext(NonCancellable) {
        if (!releaseStarted.compareAndSet(false, true)) {
            releaseCompleted.await()
            return@withContext
        }
        synchronized(stateLock) {
            if (stateValue != SegmentationEngineState.RELEASED) stateValue = SegmentationEngineState.RELEASING
        }
        ledger.release()
        activeJobs.values.forEach { it.job?.cancel(CancellationException("MAGICTOUCH_RUNTIME_RELEASED")) }
        try {
            operationMutex.withLock {
                lifecycleMutex.withLock {
                    val existing = segmenter
                    segmenter = null
                    try {
                        existing?.close()
                    } finally {
                        if (existing != null) runtimeInstancesReleased.incrementAndGet()
                        synchronized(stateLock) { stateValue = SegmentationEngineState.RELEASED }
                        record("RUNTIME_RELEASE", "NATIVE_SEGMENTER_CLOSED", SystemClock.elapsedRealtimeNanos(), SystemClock.elapsedRealtimeNanos())
                    }
                }
            }
        } finally {
            releaseCompleted.complete(Unit)
        }
    }

    override fun diagnosticsSnapshot(): SegmentationEngineDiagnostics = SegmentationEngineDiagnostics(
        state = stateValue,
        assetVerifyMs = assetVerifyMs,
        modelLoadMs = modelLoadMs,
        runtimeInitializeMs = runtimeInitializeMs,
        lastError = lastError,
        staleResultsDropped = staleResultsDropped.get(),
        cancelledRequests = cancelledRequests.get(),
        resources = SegmentationRuntimeResourceSnapshot(
            runtimeInstancesCreated = runtimeInstancesCreated.get(),
            runtimeInstancesReleased = runtimeInstancesReleased.get(),
            internalBitmapsCreated = internalBitmapsCreated.get(),
            internalBitmapsReleased = internalBitmapsReleased.get(),
            inputMpImagesCreated = inputMpImagesCreated.get(),
            inputMpImagesReleased = inputMpImagesReleased.get(),
            maskMpImagesCreated = maskMpImagesCreated.get(),
            maskMpImagesReleased = maskMpImagesReleased.get(),
            maskBuffersCreated = maskBuffersCreated.get(),
            maskBuffersReleased = maskBuffersReleased.get(),
            activeNativeCalls = activeNativeCalls.get(),
        ),
        events = synchronized(events) { events.toList() },
    )

    // A native worker can still be reading the model after createFromOptions
    // returns. Another asset extraction must never truncate its mapped inode.
    // Publish a verified, immutable file by rename, including across processes.
    private fun verifiedModelFile(): File {
        val dir = appContext.noBackupFilesDir
        val model = File(dir, "magic-touch-$MODEL_SHA256.task")
        fun valid(file: File): Boolean = file.length() == MODEL_BYTES &&
            hashModelAsset(file.inputStream()) == (MODEL_BYTES to MODEL_SHA256)
        if (valid(model)) return model
        val temp = File.createTempFile("magic-touch-", ".tmp", dir)
        try {
            appContext.assets.open(MODEL_ASSET_PATH).use { input ->
                temp.outputStream().use { out -> input.copyTo(out, 64 * 1024) }
            }
            check(valid(temp)) { "MAGICTOUCH_CACHE_VERIFY_FAILED" }
            check(temp.setReadOnly() && temp.renameTo(model)) { "MAGICTOUCH_CACHE_PUBLISH_FAILED" }
            return model
        } finally {
            temp.delete()
        }
    }

    private fun hashModelAsset(
        stream: InputStream = appContext.assets.open(MODEL_ASSET_PATH),
    ): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        var count = 0L
        stream.use { raw ->
            BufferedInputStream(raw).use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    count += read
                }
            }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        return count to hash
    }

    private fun toMediaPipeStroke(stroke: SegmentationPromptStroke): Stroke {
        val mode = when (stroke.mode) {
            SegmentationStrokeMode.POSITIVE -> Stroke.BrushMode.POSITIVE
            SegmentationStrokeMode.NEGATIVE -> Stroke.BrushMode.NEGATIVE
            SegmentationStrokeMode.LASSO -> Stroke.BrushMode.LASSO
        }
        return Stroke.builder()
            .setBrushMode(mode)
            .setPoints(stroke.points.map { NormalizedKeypoint.create(it.x, it.y) })
            .setCompleted(stroke.completed)
            .build()
    }

    private fun setState(next: SegmentationEngineState) = synchronized(stateLock) { stateValue = next }

    private fun record(
        stage: String,
        event: String,
        startNs: Long,
        endNs: Long,
        requestId: String? = null,
        detail: String? = null,
    ) {
        synchronized(events) {
            events += SegmentationEngineEvent(
                stage = stage,
                event = event,
                startUptimeNs = startNs,
                endUptimeNs = endNs,
                durationMs = elapsedMs(startNs, endNs),
                requestId = requestId,
                detail = detail,
            )
        }
    }

    private fun elapsedMs(startNs: Long, endNs: Long = SystemClock.elapsedRealtimeNanos()) =
        ((endNs - startNs) / NANOS_PER_MILLISECOND).coerceAtLeast(0L)

    private data class ActiveRequest(val identity: SegmentationRequestIdentity, val job: Job?)

    companion object {
        private val nativeCreation = Mutex()
        const val MODEL_ASSET_PATH = MagicTouchModelSpec.MODEL_ASSET_PATH
        const val MODEL_VERSION = MagicTouchModelSpec.MODEL_VERSION
        const val MODEL_SHA256 = MagicTouchModelSpec.MODEL_SHA256
        const val MODEL_BYTES = MagicTouchModelSpec.MODEL_BYTES
        const val MAGIC_TOUCH_MIN_API = MagicTouchModelSpec.MINIMUM_API
        private const val PREWARM_EDGE = 256
        private const val PREWARM_TIMEOUT_MS = 30_000L
        private const val NANOS_PER_MILLISECOND = 1_000_000L
    }
}
