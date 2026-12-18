package com.yujian.ai.ai

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.yujian.ai.model.RecognitionPrediction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class RecognitionProgress(
    val phase: RecognitionPhase,
    val assessment: FishInputAssessment? = null,
)

/** Detector-first production pipeline shared by the Android UI. */
data class ProductionRecognitionResult(
    val status: FishInputStatus,
    val detectorRun: FishDetectorEngine.DetectorRun,
    val assessment: FishInputAssessment,
    val prediction: RecognitionPrediction?,
    val cropPixels: IntArray?,
    val failureCode: RecognitionFailureCode? = null,
    val failureCause: Throwable? = null,
) {
    val ready: Boolean get() = assessment.isClassifierEligible && prediction != null
    val totalLatencyMs: Long get() = detectorRun.latencyMs + (prediction?.latencyMs ?: 0L)
}

class FishRecognitionPipeline(context: Context) : AutoCloseable {
    /**
     * WARM_READY requires a private inference run; object construction alone is MODEL_LOADED.
     * QUEUED (P1-01) means the model was dispatched but its serial load has not started yet
     * (e.g. Classifier while the Detector is still loading under modelUseMutex).
     */
    enum class PrewarmState { NOT_STARTED, QUEUED, LOADING, MODEL_LOADED, WARMING, WARM_READY, FAILED, RELEASING, RELEASED }

    private val appContext = context.applicationContext
    @Volatile private var detector = FishDetectorEngine(appContext)
    private val classifierRunMutex = Mutex()
    @Volatile private var classifierSessions = newClassifierSlot()
    private val modelUseMutex = Mutex()
    /** P1-01: per-model honest prewarm ledger (attempt generation + real load/warmup timing). */
    private val modelLedger = ModelPrewarmLedger()
    val modelPrewarmFlow: StateFlow<Map<ModelPrewarmLedger.Model, ModelPrewarmLedger.Snapshot>> =
        modelLedger.snapshots
    private fun newClassifierSlot() = RecognitionTfliteSessionSlot(
        create = { FishRecognitionEngine(appContext) },
        safeToReplace = FishRecognitionEngine::isSafeToReplaceSession,
    )
    @Volatile private var closed = false
    private val prewarmLock = Any()
    @Volatile private var prewarmStatus = PrewarmState.NOT_STARTED
    private val mutablePrewarmState = MutableStateFlow(PrewarmState.NOT_STARTED)
    val prewarmStateFlow: StateFlow<PrewarmState> = mutablePrewarmState.asStateFlow()
    @Volatile private var prewarmJob: Job? = null
    @Volatile private var prewarmScope: CoroutineScope? = null

    fun prewarmState(): PrewarmState = if (closed) PrewarmState.RELEASED else prewarmStatus

    private fun setPrewarmState(state: PrewarmState) {
        prewarmStatus = state
        mutablePrewarmState.value = state
    }

    fun modelPrewarmStates(): Map<String, PrewarmState> =
        modelLedger.snapshotMap().entries.associate { (model, snapshot) -> model.name to snapshot.state }

    fun modelPrewarmSnapshots(): Map<String, ModelPrewarmLedger.Snapshot> =
        modelLedger.snapshotMap().entries.associate { (model, snapshot) -> model.name to snapshot }

    /**
     * Creates the Detector OrtSession and the Classifier TFLite interpreter ahead of the first
     * photo. Both were previously built lazily on the first recognition, so the first photo paid
     * asset verification plus interpreter construction.
     *
     * Must be invoked from a background dispatcher; this method itself never blocks the caller.
     * Calling it again while LOADING returns the in-flight job rather than starting a second one,
     * which is what keeps prewarm and a real recognition from competing for the same models.
     */
    fun startPrewarm(scope: CoroutineScope): Job? = synchronized(prewarmLock) {
        if (closed) return@synchronized null
        prewarmScope = scope
        when (prewarmStatus) {
            PrewarmState.WARM_READY, PrewarmState.QUEUED, PrewarmState.LOADING, PrewarmState.MODEL_LOADED, PrewarmState.WARMING -> return@synchronized prewarmJob
            PrewarmState.FAILED -> return@synchronized null
            PrewarmState.NOT_STARTED, PrewarmState.RELEASED, PrewarmState.RELEASING -> Unit
        }
        setPrewarmState(PrewarmState.LOADING)
        // P1-01: both models are QUEUED at dispatch; each becomes LOADING only when its
        // own serial load really starts under modelUseMutex (Classifier waits for Detector).
        modelLedger.dispatch()
        val startedAtMs = android.os.SystemClock.uptimeMillis()
        Log.i(TAG, "PREWARM_START thread=${Thread.currentThread().name}")
        val job = scope.launch(Dispatchers.IO) {
            var detectorMs = -1L
            var classifierMs = -1L
            var failure: Throwable? = null
            var wasCancelled = false
            try {
                modelUseMutex.withLock {
                    modelLedger.beginLoad(ModelPrewarmLedger.Model.DETECTOR)
                    detectorMs = detector.warmUpSession()
                    check(detectorMs >= 0L) { "DETECTOR_MODEL_LOAD_FAILED" }
                    modelLedger.loaded(ModelPrewarmLedger.Model.DETECTOR)
                    setPrewarmState(PrewarmState.MODEL_LOADED)
                    modelLedger.beginWarmup(ModelPrewarmLedger.Model.DETECTOR)
                    setPrewarmState(PrewarmState.WARMING)
                    detector.warmUpInference()
                    modelLedger.warmed(ModelPrewarmLedger.Model.DETECTOR)

                    modelLedger.beginLoad(ModelPrewarmLedger.Model.CLASSIFIER)
                    val classifier = classifierRunMutex.withLock { classifierSessions.current() }
                    classifier.warmUpSession()
                    modelLedger.loaded(ModelPrewarmLedger.Model.CLASSIFIER)
                    modelLedger.beginWarmup(ModelPrewarmLedger.Model.CLASSIFIER)
                    classifierMs = classifier.warmUpInference()
                    modelLedger.warmed(ModelPrewarmLedger.Model.CLASSIFIER)
                }
            } catch (cancelled: CancellationException) {
                wasCancelled = true
                throw cancelled
            } catch (error: Throwable) {
                failure = error
                val detectorState = modelLedger.snapshot(ModelPrewarmLedger.Model.DETECTOR).state
                if (detectorState != PrewarmState.WARM_READY) {
                    modelLedger.fail(ModelPrewarmLedger.Model.DETECTOR, failureCodeOf(error))
                } else {
                    modelLedger.fail(ModelPrewarmLedger.Model.CLASSIFIER, failureCodeOf(error))
                }
            } finally {
                synchronized(prewarmLock) {
                    setPrewarmState(when {
                        closed -> PrewarmState.RELEASED
                        wasCancelled && modelLedger.snapshot(ModelPrewarmLedger.Model.DETECTOR).ready &&
                            modelLedger.snapshot(ModelPrewarmLedger.Model.CLASSIFIER).ready -> PrewarmState.WARM_READY
                        wasCancelled -> PrewarmState.NOT_STARTED
                        failure == null -> PrewarmState.WARM_READY
                        else -> PrewarmState.FAILED
                    })
                }
                val totalMs = android.os.SystemClock.uptimeMillis() - startedAtMs
                val snapshots = modelLedger.snapshotMap()
                if (failure == null) {
                    Log.i(
                        TAG,
                        "PREWARM_END status=WARM_READY detector_ms=$detectorMs classifier_ms=$classifierMs " +
                            "total_ms=$totalMs thread=${Thread.currentThread().name} " +
                            "detector=${snapshots[ModelPrewarmLedger.Model.DETECTOR]} " +
                            "classifier=${snapshots[ModelPrewarmLedger.Model.CLASSIFIER]}",
                    )
                } else {
                    Log.w(
                        TAG,
                        "PREWARM_END status=${prewarmStatus.name} detector_state=" +
                            "${snapshots[ModelPrewarmLedger.Model.DETECTOR]?.state} " +
                            "classifier_state=${snapshots[ModelPrewarmLedger.Model.CLASSIFIER]?.state} " +
                            "detector_ms=$detectorMs classifier_ms=$classifierMs " +
                            "total_ms=$totalMs error=${failure?.message}",
                        failure,
                    )
                }
            }
        }
        prewarmJob = job
        job
    }

    suspend fun recognize(bitmap: Bitmap): ProductionRecognitionResult =
        recognize(bitmap, onProgress = {})

    suspend fun recognize(
        bitmap: Bitmap,
        onProgress: (RecognitionProgress) -> Unit,
    ): ProductionRecognitionResult = recognize(bitmap, onProgress, modelIdentity = null)

    suspend fun recognize(
        bitmap: Bitmap,
        onProgress: (RecognitionProgress) -> Unit,
        modelIdentity: RecognitionModelIdentity?,
        onDiagnostic: (String, String, String, Map<String, Any?>, Throwable?) -> Unit = { _, _, _, _, _ -> },
    ): ProductionRecognitionResult = withContext(Dispatchers.Default) {
        prewarmJob?.takeIf { it.isActive }?.let { pending ->
            pending.cancel(CancellationException("USER_RECOGNITION_PREEMPTS_PREWARM"))
            pending.join()
        }
        try {
            modelUseMutex.withLock {
                recognizeInternal(bitmap, onProgress, modelIdentity, onDiagnostic)
            }
        } finally {
            if (!closed && prewarmStatus == PrewarmState.NOT_STARTED) {
                prewarmScope?.let(::startPrewarm)
            }
        }
    }

    private suspend fun recognizeInternal(
        bitmap: Bitmap,
        onProgress: (RecognitionProgress) -> Unit,
        modelIdentity: RecognitionModelIdentity?,
        onDiagnostic: (String, String, String, Map<String, Any?>, Throwable?) -> Unit,
    ): ProductionRecognitionResult {
        check(!closed) { "RECOGNITION_PIPELINE_CLOSED" }
        if (bitmap.width <= 0 || bitmap.height <= 0) {
            throw RecognitionStageFailureException(
                RecognitionFailureCode.INVALID_PHOTO_GEOMETRY,
                IllegalArgumentException("Recognition source bitmap must have positive dimensions"),
            )
        }
        val stateMachine = RecognitionStateMachine()
        fun advance(event: RecognitionEvent, assessment: FishInputAssessment? = null) {
            val state = stateMachine.dispatch(event)
            onProgress(RecognitionProgress(state.phase, assessment))
        }

        advance(RecognitionEvent.CaptureReady)
        advance(RecognitionEvent.DetectionStarted)
        val detectorStart = android.os.SystemClock.uptimeMillis()
        onDiagnostic("DETECTOR_START", "DETECTOR", "STARTED", mapOf("input_shape" to "[1,3,416,416]", "input_dtype" to "float32"), null)

        val detectorRun = try {
            RecognitionModelWatchdog.execute(
                modelName = "DETECTOR",
                identity = modelIdentity,
            ) { detector.detect(bitmap, modelIdentity?.attemptDeadline, modelIdentity) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (timeout: RecognitionAttemptNativeTimeoutException) {
            val failure = RecognitionStageFailureException(RecognitionFailureCode.DETECTOR_TIMEOUT, timeout)
            onDiagnostic("DETECTOR_FAIL", "DETECTOR", "FAIL", mapOf("failure_code" to failure.failureCode.name), failure)
            throw failure
        } catch (failure: RecognitionStageFailureException) {
            onDiagnostic("DETECTOR_FAIL", "DETECTOR", "FAIL", mapOf("failure_code" to failure.failureCode.name), failure)
            throw failure
        } catch (error: Throwable) {
            onDiagnostic("DETECTOR_FAIL", "DETECTOR", "FAIL", emptyMap(), error)
            throw RecognitionStageFailureException(RecognitionFailureCode.MODEL_INFERENCE_FAILED, error)
        }
        onDiagnostic("DETECTOR_END", "DETECTOR", "PASS", mapOf("duration_ms" to (android.os.SystemClock.uptimeMillis() - detectorStart),
            "detections" to detectorRun.detections.size, "selected_attempt" to detectorRun.selectedAttempt,
            "actual_model_id" to detectorRun.modelVersion, "actual_model_sha256" to detectorRun.onnxSha256,
            "attempts" to detectorRun.attemptTrace.map { it.toString() }), null)
        val assessment = FishDetectionQualityGate.assess(detectorRun.detections)
        onDiagnostic("QUALITY_GATE_END", "QUALITY_GATE", assessment.status.name,
            mapOf("quality" to assessment.qualityLevel.name, "reason" to assessment.qualityReason,
                "bbox_area_ratio" to assessment.bboxAreaRatio, "bbox" to assessment.primary?.box.toString()), null)
        InferenceTrace.detectorOutcome(detectorRun, assessment.primary?.box)

        if (!assessment.isClassifierEligible) {
            if (assessment.status == FishInputStatus.NO_FISH) {
                Log.i("FishRecognitionPipeline", "RECOGNITION_TERMINAL failure_code=${RecognitionFailureCode.NO_FISH_DETECTED}")
            }
            val route = if (assessment.status == FishInputStatus.FISH_TOO_SMALL) {
                DetectionRoute.TOO_FAR
            } else {
                DetectionRoute.NO_FISH
            }
            advance(RecognitionEvent.DetectionFinished(route), assessment)
            val blocked = ProductionRecognitionResult(
                status = assessment.status,
                detectorRun = detectorRun,
                assessment = assessment,
                prediction = null,
                cropPixels = null,
            )
            return blocked
        }

        advance(RecognitionEvent.DetectionFinished(DetectionRoute.OUTLINE), assessment)
        val cropBox = requireNotNull(assessment.cropBox)
        val cropStart = android.os.SystemClock.uptimeMillis()
        onDiagnostic("CROP_START", "CROP", "STARTED", mapOf("bbox" to cropBox.toString(), "expand_ratio" to FishDetectionQualityGate.CROP_EXPAND_RATIO), null)
        val pixels: IntArray
        val crop: Bitmap
        try {
            pixels = FishDetectionQualityGate.cropBoxPixels(cropBox, bitmap.width, bitmap.height)
            crop = Bitmap.createBitmap(
                bitmap,
                pixels[0],
                pixels[1],
                pixels[2] - pixels[0],
                pixels[3] - pixels[1],
            )
        } catch (error: IllegalArgumentException) {
            onDiagnostic("CROP_FAIL", "CROP", "FAIL", emptyMap(), error)
            stateMachine.dispatch(RecognitionEvent.Failed(RecognitionFailureCode.INVALID_CROP))
            return ProductionRecognitionResult(
                status = assessment.status,
                detectorRun = detectorRun,
                assessment = assessment,
                prediction = null,
                cropPixels = null,
                failureCode = RecognitionFailureCode.INVALID_CROP,
            )
        }
        onDiagnostic("CROP_SUCCESS", "CROP", "PASS", mapOf("pixels" to pixels.toList(), "width" to crop.width,
            "height" to crop.height, "duration_ms" to (android.os.SystemClock.uptimeMillis() - cropStart)), null)
        val primary = requireNotNull(assessment.primary)
        val box = primary.box.normalized()
        val traceContext = InferenceTrace.PipelineContext(
            originalWidth = bitmap.width,
            originalHeight = bitmap.height,
            detectorModelVersion = detectorRun.modelVersion,
            detectorOnnxSha256 = detectorRun.onnxSha256,
            detectorRetryPolicyVersion = detectorRun.retryPolicyVersion,
            detectorAttempts = detectorRun.attemptTrace,
            detectorSelectedAttempt = detectorRun.selectedAttempt,
            detectorSelectionReason = detectorRun.selectionReason,
            detectorConfidence = primary.confidence,
            detectorBox = floatArrayOf(box.x1, box.y1, box.x2, box.y2),
            cropExpandRatio = FishDetectionQualityGate.CROP_EXPAND_RATIO,
            cropPixels = pixels.copyOf(),
            cropWidth = crop.width,
            cropHeight = crop.height,
            qualityLevel = assessment.qualityLevel.name,
            qualityReason = assessment.qualityReason,
            bboxAreaRatio = requireNotNull(assessment.bboxAreaRatio),
        )

        advance(RecognitionEvent.ClassificationStarted, assessment)
        val classifierStart = android.os.SystemClock.uptimeMillis()
        onDiagnostic("CLASSIFIER_START", "CLASSIFIER", "STARTED", mapOf("input_shape" to "[1,3,224,224]", "input_dtype" to "float32"), null)
        return try {
            val (prediction, classifierModelInfo) = try {
                classifierRunMutex.withLock {
                    check(!closed) { "RECOGNITION_PIPELINE_CLOSED" }
                    val classifier = classifierSessions.current()
                    val prediction = RecognitionModelWatchdog.execute(
                        modelName = "CLASSIFIER",
                        identity = modelIdentity,
                    ) { classifier.recognize(crop, traceContext, modelIdentity?.attemptDeadline, modelIdentity) }
                    prediction to classifier.modelInfo
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (timeout: RecognitionAttemptNativeTimeoutException) {
                throw RecognitionStageFailureException(RecognitionFailureCode.CLASSIFIER_TIMEOUT, timeout)
            } catch (failure: RecognitionStageFailureException) {
                throw failure
            } catch (error: Throwable) {
                throw RecognitionStageFailureException(RecognitionFailureCode.MODEL_INFERENCE_FAILED, error)
            }
            modelIdentity?.let { identity ->
                val (inputReceipt, outputReceipt) = validateClassifierReceipts(
                    prediction = prediction,
                    identity = identity,
                    model = classifierModelInfo,
                )
                onDiagnostic(
                    "CLASSIFIER_RECEIPTS_ACCEPTED",
                    "CLASSIFIER",
                    "PASS",
                    mapOf(
                        "inference_id" to inputReceipt.inferenceId,
                        "recognition_session_id" to inputReceipt.recognitionSessionId,
                        "attempt_id" to inputReceipt.attemptId,
                        "photo_id" to inputReceipt.photoId,
                        "canonical_pixel_sha256" to inputReceipt.canonicalPixelSha256,
                        "model_sha256" to inputReceipt.modelIdentity.runtimeVerifiedModelSha256,
                        "input_tensor" to inputReceipt.tensorName,
                        "input_content_sha256" to inputReceipt.contentHash,
                        "output_tensor" to outputReceipt.tensorName,
                        "output_content_sha256" to outputReceipt.contentHash,
                    ),
                    null,
                )
            }
            val route = when {
                prediction.top1.confidence < 0.45f -> ClassificationRoute.UNKNOWN
                prediction.candidates.getOrNull(1)?.let {
                    prediction.top1.confidence - it.confidence < 0.12f
                } == true -> ClassificationRoute.CONFIRM
                else -> ClassificationRoute.SUCCESS
            }
            advance(RecognitionEvent.ClassificationFinished(route), assessment)
            onDiagnostic("CLASSIFIER_END", "CLASSIFIER", "PASS", mapOf("duration_ms" to (android.os.SystemClock.uptimeMillis() - classifierStart),
                "top1" to prediction.top1.toString(), "top3" to prediction.candidates.take(3).map { it.toString() },
                "route" to route.name), null)
            val ready = ProductionRecognitionResult(
                status = assessment.status,
                detectorRun = detectorRun,
                assessment = assessment,
                prediction = prediction,
                cropPixels = pixels,
            )
            ready
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: RecognitionStageFailureException) {
            onDiagnostic("CLASSIFIER_FAIL", if (failure.failureCode == RecognitionFailureCode.MODEL_LOAD_FAILED) "CLASSIFIER_MODEL_LOAD" else "CLASSIFIER",
                "FAIL", mapOf("failure_code" to failure.failureCode.name), failure)
            stateMachine.dispatch(RecognitionEvent.Failed(failure.failureCode))
            ProductionRecognitionResult(
                status = assessment.status,
                detectorRun = detectorRun,
                assessment = assessment,
                prediction = null,
                cropPixels = pixels,
                failureCode = failure.failureCode,
                failureCause = failure,
            )
        } catch (error: Exception) {
            onDiagnostic("CLASSIFIER_FAIL", "CLASSIFIER", "FAIL", mapOf("failure_code" to RecognitionFailureCode.MODEL_INFERENCE_FAILED.name), error)
            stateMachine.dispatch(RecognitionEvent.Failed(RecognitionFailureCode.MODEL_INFERENCE_FAILED))
            ProductionRecognitionResult(
                status = assessment.status,
                detectorRun = detectorRun,
                assessment = assessment,
                prediction = null,
                cropPixels = pixels,
                failureCode = RecognitionFailureCode.MODEL_INFERENCE_FAILED,
                failureCause = error,
            )
        } finally {
            if (crop !== bitmap && !crop.isRecycled) crop.recycle()
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        setPrewarmState(PrewarmState.RELEASED)
        modelLedger.release()
        prewarmJob?.cancel(CancellationException("RECOGNITION_PIPELINE_CLOSED"))
        detector.close()
        classifierSessions.close()
    }

    /** Releases loaded models only after any in-flight recognition/prewarm has returned. */
    suspend fun releaseForMemoryPressure() {
        prewarmJob?.takeIf { it.isActive }?.let { pending ->
            pending.cancel(CancellationException("MODEL_PREWARM_RELEASED_FOR_MEMORY_PRESSURE"))
            pending.join()
        }
        modelUseMutex.withLock {
            if (closed) return
            synchronized(prewarmLock) { setPrewarmState(PrewarmState.RELEASING) }
            detector.close()
            classifierRunMutex.withLock { classifierSessions.close() }
            detector = FishDetectorEngine(appContext)
            classifierSessions = newClassifierSlot()
            // READY -> RELEASED for both models; Application observers degrade the gates
            // and the next startPrewarm() opens a brand-new attempt generation (P1-04).
            modelLedger.release()
            synchronized(prewarmLock) { setPrewarmState(PrewarmState.NOT_STARTED) }
            Log.i(TAG, "MODEL_RELEASE_COMPLETE generation_ready_for_reinitialization=true")
        }
    }

    private companion object {
        const val TAG = "FishRecognitionPipeline"
    }

    private fun failureCodeOf(error: Throwable): String {
        val message = error.message
        return if (!message.isNullOrBlank()) message.take(96) else error.javaClass.simpleName
    }

    private fun validateClassifierReceipts(
        prediction: RecognitionPrediction,
        identity: RecognitionModelIdentity,
        model: ProductionModelInfo,
    ): Pair<RecognitionModelTensorReceipt, RecognitionModelTensorReceipt> {
        val input = requireNotNull(prediction.classifierInputReceipt) { "CLASSIFIER_INPUT_RECEIPT_MISSING" }
        val output = requireNotNull(prediction.classifierOutputReceipt) { "CLASSIFIER_OUTPUT_RECEIPT_MISSING" }
        val expectedCanonicalSha = identity.photoIdentity?.canonicalPixelSha256 ?: identity.photoSha256
        val expectedInputTensor = FrozenClassifierTensorBinding.input(model.modelId, model.sha256, model.inputTensorName)
        val expectedOutputTensor = FrozenClassifierTensorBinding.output(model.modelId, model.sha256, model.outputTensorName)
        require(input.isValid()) { "CLASSIFIER_INPUT_RECEIPT_INVALID" }
        require(output.isValid()) { "CLASSIFIER_OUTPUT_RECEIPT_INVALID" }
        require(input.inferenceId == output.inferenceId) { "CLASSIFIER_RECEIPT_INFERENCE_ID_MISMATCH" }
        require(input.modelIdentity == output.modelIdentity) { "CLASSIFIER_RECEIPT_MODEL_IDENTITY_MISMATCH" }
        require(input.recognitionSessionId == identity.sessionId && output.recognitionSessionId == identity.sessionId) {
            "CLASSIFIER_RECEIPT_SESSION_IDENTITY_MISMATCH"
        }
        require(input.attemptId == identity.attemptId && output.attemptId == identity.attemptId) {
            "CLASSIFIER_RECEIPT_ATTEMPT_IDENTITY_MISMATCH"
        }
        require(input.photoId == identity.imageId && output.photoId == identity.imageId) {
            "CLASSIFIER_RECEIPT_PHOTO_IDENTITY_MISMATCH"
        }
        require(input.canonicalPixelSha256 == expectedCanonicalSha && output.canonicalPixelSha256 == expectedCanonicalSha) {
            "CLASSIFIER_RECEIPT_CANONICAL_PIXEL_IDENTITY_MISMATCH"
        }
        require(input.modelIdentity.modelId == model.modelId && output.modelIdentity.modelId == model.modelId) {
            "CLASSIFIER_RECEIPT_MODEL_ID_MISMATCH"
        }
        require(input.modelIdentity.expectedModelSha256 == model.sha256 &&
            input.modelIdentity.actualAssetSha256 == model.sha256 &&
            input.modelIdentity.runtimeVerifiedModelSha256 == model.sha256 &&
            output.modelIdentity.expectedModelSha256 == model.sha256 &&
            output.modelIdentity.actualAssetSha256 == model.sha256 &&
            output.modelIdentity.runtimeVerifiedModelSha256 == model.sha256) {
            "CLASSIFIER_RECEIPT_MODEL_SHA_MISMATCH"
        }
        require(input.tensorName == expectedInputTensor && output.tensorName == expectedOutputTensor) {
            "CLASSIFIER_RECEIPT_TENSOR_NAME_MISMATCH"
        }
        require(input.dataType.equals(model.inputDtype, ignoreCase = true) &&
            output.dataType.equals(model.outputDtype, ignoreCase = true)) {
            "CLASSIFIER_RECEIPT_TENSOR_TYPE_MISMATCH"
        }
        require(input.shape == model.inputShape.map(Int::toLong) && output.shape == model.outputShape.map(Int::toLong)) {
            "CLASSIFIER_RECEIPT_TENSOR_SHAPE_MISMATCH"
        }
        require(prediction.modelVersion == model.modelId && prediction.modelSha256 == model.sha256) {
            "CLASSIFIER_PREDICTION_MODEL_IDENTITY_MISMATCH"
        }
        return input to output
    }
}
