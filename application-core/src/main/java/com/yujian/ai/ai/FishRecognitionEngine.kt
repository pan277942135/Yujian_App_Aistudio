package com.yujian.ai.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.yujian.ai.model.RecognitionCandidate
import com.yujian.ai.model.RecognitionPrediction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.exp

data class ProductionModelClass(
    val classIndex: Int,
    val speciesKey: String,
    val displayName: String,
)

data class ProductionModelInfo(
    val modelId: String,
    val datasetId: String,
    val releaseTag: String,
    val releaseId: Long,
    val sha256: String,
    val bytes: Int,
    val classCount: Int,
    val inputShape: List<Int>,
    val inputDtype: String,
    val inputTensorName: String,
    val inputSchemaHash: String,
    val outputShape: List<Int>,
    val outputDtype: String,
    val outputTensorName: String,
    val outputSchemaHash: String,
    val classMapSha256: String,
    val tensorContractSha256: String,
    val classes: List<ProductionModelClass>,
) {
    val classOrder: List<String> get() = classes.map { it.speciesKey }
}

internal object FrozenClassifierTensorBinding {
    private const val MODEL_ID = "MODEL_CROP_M1_v0.2"

    fun input(modelId: String, sha256: String, logicalName: String): String {
        require(modelId == MODEL_ID && sha256 == FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256 && logicalName == "images") {
            "Unsupported classifier input binding: $modelId/$logicalName"
        }
        return "serving_default_args_0"
    }

    fun output(modelId: String, sha256: String, logicalName: String): String {
        require(modelId == MODEL_ID && sha256 == FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256 && logicalName == "logits") {
            "Unsupported classifier output binding: $modelId/$logicalName"
        }
        return "serving_default_output_0_output"
    }
}

class FishRecognitionEngine(private val context: Context) : AutoCloseable {
    private data class PreparedBitmap(
        val bitmap: Bitmap,
        val scale: Float,
        val drawWidth: Float,
        val drawHeight: Float,
        val padLeft: Float,
        val padTop: Float,
    )

    private data class ModelInput(
        val buffer: ByteBuffer,
        val values: FloatArray,
    )

    private val modelInfoLazy = lazy { readProductionModelInfo() }
    val modelInfo: ProductionModelInfo get() = modelInfoLazy.value
    private val modelSessionId = UUID.randomUUID().toString()
    private val nativeRunLifecycle = RecognitionTfliteNativeRunLifecycle(
        modelSessionId = modelSessionId,
        nowUptimeMs = android.os.SystemClock::uptimeMillis,
        onEvent = ::recordNativeLifecycleEvent,
    )

    /** True only after the prior synchronous native call returned and Interpreter.close succeeded. */
    internal fun isSafeToReplaceSession(): Boolean = nativeRunLifecycle.isSafeToReplace()

    private fun readProductionModelInfo(): ProductionModelInfo {
        fun assetBytes(name: String): ByteArray = context.assets.open(name).use { it.readBytes() }
        fun shape(source: JSONObject, key: String): List<Int> {
            val array = source.getJSONArray(key)
            require(array.length() > 0) { "$key 不能为空" }
            return (0 until array.length()).map { index -> array.getInt(index).also { require(it > 0) } }
        }
        fun sha256(bytes: ByteArray): String = bytes.sha256()

        val snapshotBytes = assetBytes(MODEL_SNAPSHOT_FILE)
        val snapshot = JSONObject(snapshotBytes.toString(Charsets.UTF_8))
        val metadataBytes = assetBytes(MODEL_METADATA_FILE)
        val metadata = JSONObject(metadataBytes.toString(Charsets.UTF_8))
        val classMapBytes = assetBytes(MODEL_CLASS_MAP_FILE)
        val classMap = JSONObject(classMapBytes.toString(Charsets.UTF_8))
        val tensorContractBytes = assetBytes(MODEL_TENSOR_CONTRACT_FILE)
        val tensorContract = JSONObject(tensorContractBytes.toString(Charsets.UTF_8))
        ModelSnapshotDtypeContract.validate(snapshot, tensorContract)

        val modelId = snapshot.getString("model_id")
        val datasetId = snapshot.getString("dataset_id")
        val releaseTag = snapshot.getString("release_tag")
        val schema = snapshot.getInt("schema_version")
        require(schema == 1 || schema == 2) { "不支持的正式模型快照版本" }
        val releaseId = if (schema == 1) snapshot.getLong("release_id") else 0L
        require(modelId.isNotBlank() && datasetId.isNotBlank())
        if (schema == 1) require(releaseId > 0L)
        if (schema == 2) {
            require(snapshot.getString("source") == "MAIN_COMMITTED_ASSETS") { "模型来源不是 Main 已提交资产" }
            require(modelId == "MODEL_CROP_M1_v0.2" && datasetId == "DS_M1_v1.1")
            require(snapshot.getString("sha256") == FROZEN_CLASSIFIER_SHA256) { "冻结分类模型 SHA 不匹配" }
        }
        require(releaseTag == PRODUCTION_RELEASE_TAG) { "正式模型 Release tag 不匹配" }
        require(metadata.getString("model_id") == modelId) { "模型 metadata/model_id 不匹配" }
        require(metadata.getString("dataset_id") == datasetId) { "模型 metadata/dataset_id 不匹配" }
        require(metadata.getString("published_filename") == PRODUCTION_RELEASE_MODEL_FILE)

        val modelSha = snapshot.getString("sha256")
        val modelBytes = snapshot.getInt("bytes")
        require(modelBytes >= 8) { "正式模型快照 bytes 无效" }
        require(modelSha.matches(Regex("[0-9a-f]{64}")))
        require(metadata.getString("sha256") == modelSha) { "正式模型 metadata SHA 与快照不匹配" }
        require(snapshot.getString("metadata_sha256") == sha256(metadataBytes)) {
            "正式模型 metadata 文件与快照不匹配"
        }
        val classMapSha = sha256(classMapBytes)
        val tensorSha = sha256(tensorContractBytes)
        require(snapshot.getString("class_map_sha256") == classMapSha) { "class_map SHA 与快照不匹配" }
        require(snapshot.getString("tensor_contract_sha256") == tensorSha) {
            "tensor_contract SHA 与快照不匹配"
        }

        val classArray = classMap.getJSONArray("classes")
        val classes = (0 until classArray.length()).map { index ->
            val item = classArray.getJSONObject(index)
            ProductionModelClass(
                classIndex = item.getInt("class_index"),
                speciesKey = item.getString("species_key"),
                displayName = item.optString("common_name_zh").ifBlank { item.getString("species_key") },
            )
        }.sortedBy { it.classIndex }
        require(classes.isNotEmpty() && classes.map { it.classIndex } == classes.indices.toList()) {
            "正式 class_map 的 class_index 必须从 0 连续排列"
        }
        require(classes.map { it.speciesKey }.distinct().size == classes.size) { "class_map species_key 重复" }
        require(classes.all { it.speciesKey.isNotBlank() && it.displayName.isNotBlank() })

        val classCount = snapshot.getInt("class_count")
        require(classCount == classes.size && metadata.getInt("num_classes") == classes.size) {
            "正式 model metadata/class_map 类别数不一致"
        }
        val classOrder = snapshot.getJSONArray("class_order")
        require(classOrder.length() == classes.size && (0 until classOrder.length()).all { classOrder.getString(it) == classes[it].speciesKey }) {
            "正式模型快照类别顺序与 class_map 不一致"
        }
        val metadataClassNames = metadata.getJSONArray("class_names")
        require(metadataClassNames.length() == classes.size &&
            (0 until metadataClassNames.length()).all { metadataClassNames.getString(it) == classes[it].speciesKey }) {
            "model metadata 类别顺序与 class_map 不一致"
        }

        val inputs = tensorContract.getJSONArray("inputs")
        val outputs = tensorContract.getJSONArray("outputs")
        require(inputs.length() == 1 && outputs.length() == 1) { "classifier 必须恰有一个输入和一个输出 tensor" }
        val inputTensor = inputs.getJSONObject(0)
        val outputTensor = outputs.getJSONObject(0)
        FrozenClassifierTensorBinding.input(modelId, modelSha, inputTensor.getString("name"))
        FrozenClassifierTensorBinding.output(modelId, modelSha, outputTensor.getString("name"))
        require(inputTensor.getString("layout") == "NCHW") { "Classifier input layout must be NCHW" }
        val inputShape = shape(inputTensor, "shape")
        val outputShape = shape(outputTensor, "shape")
        val snapshotInputShape = shape(snapshot, "input_shape")
        val snapshotOutputShape = shape(snapshot, "output_shape")
        require(inputShape == snapshotInputShape && outputShape == snapshotOutputShape) {
            "tensor_contract shape 与正式模型快照不一致"
        }
        require(inputShape.size == 4 && inputShape[0] == 1 && (inputShape[1] == 3 || inputShape.last() == 3)) {
            "正式模型输入必须为 batch-one RGB 4D tensor: $inputShape"
        }
        require(outputShape.last() == classes.size) { "模型输出类别数与 class_map 不一致" }
        val inputDtype = inputTensor.getString("dtype")
        val outputDtype = outputTensor.getString("dtype")
        require(inputDtype.contains("float32", ignoreCase = true) && outputDtype.contains("float32", ignoreCase = true)) {
            "正式模型 tensor dtype 必须为 FLOAT32"
        }
        require(snapshot.getString("input_dtype") == inputDtype && snapshot.getString("output_dtype") == outputDtype)

        if (schema == 1) {
          val assets = snapshot.getJSONArray("release_assets")
          val requiredAssetNames = setOf(
            PRODUCTION_RELEASE_MODEL_FILE,
            MODEL_METADATA_FILE,
            MODEL_CLASS_MAP_FILE,
            MODEL_TENSOR_CONTRACT_FILE,
        )
        require(assets.length() == requiredAssetNames.size) { "模型快照缺少正式 Release asset 记录" }
        val assetNames = (0 until assets.length()).map { index ->
            val item = assets.getJSONObject(index)
            require(item.getLong("release_id") == releaseId) { "模型 assets 并非来自同一个 Release" }
            item.getString("name")
        }
        require(assetNames.toSet() == requiredAssetNames && assetNames.distinct().size == assetNames.size) {
            "正式模型快照 asset 集合不完整或重复"
        }
        }

        return ProductionModelInfo(
            modelId = modelId,
            datasetId = datasetId,
            releaseTag = releaseTag,
            releaseId = releaseId,
            sha256 = modelSha,
            bytes = modelBytes,
            classCount = classCount,
            inputShape = inputShape,
            inputDtype = inputDtype,
            inputTensorName = inputTensor.getString("name"),
            inputSchemaHash = inputTensor.toString().toByteArray(Charsets.UTF_8).sha256(),
            outputShape = outputShape,
            outputDtype = outputDtype,
            outputTensorName = outputTensor.getString("name"),
            outputSchemaHash = outputTensor.toString().toByteArray(Charsets.UTF_8).sha256(),
            classMapSha256 = classMapSha,
            tensorContractSha256 = tensorSha,
            classes = classes,
        )
    }

    private fun checkTfliteHeader(bytes: ByteArray) {
        require(bytes.size >= 8 && bytes.copyOfRange(4, 8).contentEquals(byteArrayOf(0x54, 0x46, 0x4c, 0x33))) {
            "正式 classifier 不是有效 TFLite FlatBuffer"
        }
        val rootOffset = ByteBuffer.wrap(bytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xffffffffL
        require(rootOffset in 8 until bytes.size.toLong()) { "正式 classifier FlatBuffer root offset 无效" }
    }

    private val modelBytes: ByteArray by lazy {
        context.assets.open(MODEL_FILE).use { input ->
            ByteArrayOutputStream().use { out -> input.copyTo(out); out.toByteArray() }
        }.also { bytes ->
            val actual = bytes.sha256()
            check(actual == modelInfo.sha256) { "鱼类识别模型校验失败：$actual" }
            check(bytes.size == modelInfo.bytes) { "鱼类识别模型大小异常：${bytes.size}" }
            checkTfliteHeader(bytes)
            InferenceTrace.model(actual, bytes.size)
        }
    }
    private val actualModelSha256: String by lazy { modelBytes.sha256() }
    private val threadAllocation = RecognitionModelThreadPolicy.allocate()

    private val interpreterLazy = lazy {
        try {
            Log.i(
                LOG_TAG,
                "MODEL_THREAD_POLICY status=${RecognitionModelThreadPolicy.VALIDATION_STATUS} " +
                    "model=classifier processors=${threadAllocation.availableProcessors} " +
                    "intra_op=${threadAllocation.classifierThreads}",
            )
            Log.i(LOG_TAG, "event=TFLITE_INTERPRETER_CREATE_START model_session_id=$modelSessionId model_sha=${modelInfo.sha256} uptime_ms=${android.os.SystemClock.uptimeMillis()} thread=${Thread.currentThread().name}")
            val buffer = ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder())
            buffer.put(modelBytes).rewind()
            Interpreter(buffer, Interpreter.Options().apply { setNumThreads(threadAllocation.classifierThreads) }).also {
                Log.i(LOG_TAG, "event=TFLITE_INTERPRETER_CREATE_READY model_session_id=$modelSessionId model_sha=$actualModelSha256 uptime_ms=${android.os.SystemClock.uptimeMillis()} thread=${Thread.currentThread().name}")
            }
        } catch (failure: RecognitionStageFailureException) {
            throw failure
        } catch (error: Throwable) {
            throw RecognitionStageFailureException(RecognitionFailureCode.MODEL_LOAD_FAILED, error)
        }
    }
    private val interpreter get() = interpreterLazy.value

    /** Loads and validates the frozen model bundle without claiming an inference warm-up. */
    fun warmUpSession(): Long {
        val startedAtMs = android.os.SystemClock.uptimeMillis()
        interpreter
        return (android.os.SystemClock.uptimeMillis() - startedAtMs).coerceAtLeast(0L)
    }

    /** Executes one private neutral input and discards its logits; it creates no prediction. */
    suspend fun warmUpInference(): Long = withContext(Dispatchers.Default) {
        val info = modelInfo
        val inputShape = info.inputShape.toIntArray()
        val nchw = inputShape[1] == 3
        val nhwc = inputShape[3] == 3
        require(nchw || nhwc) { "CLASSIFIER_WARMUP_INPUT_LAYOUT_INVALID" }
        val height = if (nchw) inputShape[2] else inputShape[1]
        val width = if (nchw) inputShape[3] else inputShape[2]
        val warmupSource = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
        val prepared = prepareModelBitmap(warmupSource, width, height)
        val input = makeInputBuffer(prepared.bitmap, nchw, recordTensorHead = false)
        val inputTensor = interpreter.getInputTensor(0)
        require(inputTensor.name() == FrozenClassifierTensorBinding.input(info.modelId, info.sha256, info.inputTensorName))
        require(inputTensor.dataType() == DataType.FLOAT32 && inputTensor.shape().contentEquals(inputShape))
        val outputTensor = interpreter.getOutputTensor(0)
        val outputShape = info.outputShape.toIntArray()
        require(outputTensor.name() == FrozenClassifierTensorBinding.output(info.modelId, info.sha256, info.outputTensorName))
        require(outputTensor.dataType() == DataType.FLOAT32 && outputTensor.shape().contentEquals(outputShape))
        val output = ByteBuffer.allocateDirect(outputShape.last() * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        val token = nativeRunLifecycle.begin(
            inferenceId = "PREWARM_ONLY:CLASSIFIER:$modelSessionId",
            attemptId = "PREWARM_ONLY:$modelSessionId",
            deadline = null,
        )
        var nativeSubmitted = false
        var nativeReturned = false
        val startedAtMs = android.os.SystemClock.uptimeMillis()
        try {
            check(nativeRunLifecycle.startNative(token, input.buffer.capacity().toLong(), output.capacity().toLong())) {
                "CLASSIFIER_PREWARM_NATIVE_SUBMISSION_REJECTED"
            }
            nativeSubmitted = true
            interpreter.run(input.buffer, output)
            nativeReturned = nativeRunLifecycle.nativeReturned(token)
            check(nativeReturned) { "CLASSIFIER_PREWARM_NATIVE_RESULT_UNAVAILABLE" }
            output.rewind()
            repeat(outputShape.last()) { check(output.float.isFinite()) { "CLASSIFIER_PREWARM_OUTPUT_NON_FINITE" } }
            val durationMs = (android.os.SystemClock.uptimeMillis() - startedAtMs).coerceAtLeast(0L)
            Log.i(LOG_TAG, "CLASSIFIER_PREWARM status=WARM_READY duration_ms=$durationMs model_session_id=$modelSessionId")
            durationMs
        } catch (failure: Throwable) {
            if (nativeSubmitted && !nativeReturned) {
                nativeReturned = nativeRunLifecycle.nativeReturned(token)
            }
            throw failure
        } finally {
            if (nativeRunLifecycle.finish(token)) closeInterpreterAfterSafeReturn()
            if (!prepared.bitmap.isRecycled) prepared.bitmap.recycle()
            if (!warmupSource.isRecycled) warmupSource.recycle()
        }
    }

    suspend fun recognize(
        bitmap: Bitmap,
        pipelineContext: InferenceTrace.PipelineContext? = null,
        deadline: RecognitionAttemptDeadline? = null,
        modelIdentity: RecognitionModelIdentity? = null,
    ): RecognitionPrediction = withContext(Dispatchers.Default) {
        val inferenceId = "${modelIdentity?.attemptId ?: "unbound"}:CLASSIFIER:${inferenceSequence.incrementAndGet()}"
        val token = nativeRunLifecycle.begin(inferenceId, modelIdentity?.attemptId ?: "UNBOUND_ATTEMPT", deadline)
        val timeoutTask: ScheduledFuture<*>? = deadline?.let { attemptDeadline ->
            nativeDeadlineScheduler.schedule(
                { nativeRunLifecycle.onDeadline(token) },
                attemptDeadline.remainingMs(android.os.SystemClock.uptimeMillis()),
                TimeUnit.MILLISECONDS,
            )
        }
        try {
        if (deadline?.isExpired(android.os.SystemClock.uptimeMillis()) == true) {
            throw RecognitionAttemptNativeTimeoutException("CLASSIFIER deadline expired before native submission")
        }
        val started = System.nanoTime()
        val inferenceStartedAtMs = android.os.SystemClock.uptimeMillis()
        val inputTensor = interpreter.getInputTensor(0)
        require(inputTensor.name() == FrozenClassifierTensorBinding.input(modelInfo.modelId, modelInfo.sha256, modelInfo.inputTensorName)) {
            "TFLITE runtime input name=${inputTensor.name()} contract=${modelInfo.inputTensorName}"
        }
        val inputShape = inputTensor.shape()
        require(inputTensor.dataType() == DataType.FLOAT32) { "${modelInfo.modelId} 输入必须为 FLOAT32" }
        require(inputShape.contentEquals(modelInfo.inputShape.toIntArray())) {
            "模型实际输入 shape=${inputShape.contentToString()} 与打包合同 ${modelInfo.inputShape} 不符"
        }

        val nchw = inputShape[1] == 3
        val nhwc = inputShape[3] == 3
        require(nchw || nhwc) { "模型输入必须包含 3 个 RGB 通道，实际=${inputShape.contentToString()}" }
        val height = if (nchw) inputShape[2] else inputShape[1]
        val width = if (nchw) inputShape[3] else inputShape[2]
        val layout = if (nchw) "NCHW" else "NHWC"

        InferenceTrace.bitmap("classifier_source_bitmap", bitmap)
        val prepared = prepareModelBitmap(bitmap, width, height)
        InferenceTrace.bitmap("model_input_letterbox", prepared.bitmap)
        val input = makeInputBuffer(prepared.bitmap, nchw)
        R12RuntimeParityCapture.capture("classifier-input", inputShape, input.values)

        val outputTensor = interpreter.getOutputTensor(0)
        require(outputTensor.name() == FrozenClassifierTensorBinding.output(modelInfo.modelId, modelInfo.sha256, modelInfo.outputTensorName)) {
            "TFLITE runtime output name=${outputTensor.name()} contract=${modelInfo.outputTensorName}"
        }
        require(outputTensor.dataType() == DataType.FLOAT32) { "${modelInfo.modelId} 输出必须为 FLOAT32" }
        val outputShape = outputTensor.shape()
        require(outputShape.contentEquals(modelInfo.outputShape.toIntArray())) {
            "模型实际输出 shape=${outputShape.contentToString()} 与打包合同 ${modelInfo.outputShape} 不符"
        }
        val count = outputTensor.shape().last()
        require(count == modelInfo.classes.size && count == modelInfo.classCount) {
            "模型输出类别数应为 ${modelInfo.classCount}，实际为 $count"
        }

        val runtimeIdentity = modelIdentity?.let { identity ->
            RecognitionRuntimeModelIdentity(
                modelId = modelInfo.modelId,
                modelVersion = modelInfo.releaseTag,
                expectedModelSha256 = modelInfo.sha256,
                actualAssetSha256 = actualModelSha256,
                runtimeVerifiedModelSha256 = actualModelSha256,
                modelFormat = "TFLITE",
                inputSchemaHash = modelInfo.inputSchemaHash,
                outputSchemaHash = modelInfo.outputSchemaHash,
                preprocessVersion = CLASSIFIER_PREPROCESS_VERSION,
                postprocessVersion = CLASSIFIER_POSTPROCESS_VERSION,
                runtimeName = "TensorFlow Lite",
                runtimeVersion = TFLITE_RUNTIME_VERSION,
                executionProvider = "CPU",
                modelSessionId = modelSessionId,
            ).also { require(it.isValid()) { "CLASSIFIER_MODEL_IDENTITY_INVALID" } }
        }

        val output = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder())
        var inputReceipt: RecognitionModelTensorReceipt? = null
        var outputReceipt: RecognitionModelTensorReceipt? = null
        if (runtimeIdentity != null) {
            val receipt = RecognitionModelTensorReceipt(
                inferenceId = inferenceId,
                recognitionSessionId = requireNotNull(modelIdentity).sessionId,
                attemptId = modelIdentity.attemptId,
                photoId = modelIdentity.imageId,
                canonicalPixelSha256 = modelIdentity.photoIdentity?.canonicalPixelSha256 ?: modelIdentity.photoSha256,
                modelIdentity = runtimeIdentity,
                tensorName = inputTensor.name(),
                dataType = inputTensor.dataType().name,
                shape = inputShape.map(Int::toLong),
                byteSize = input.buffer.capacity().toLong(),
                contentHash = RecognitionTensorContentHash.sha256(input.buffer),
                startUptimeMs = inferenceStartedAtMs,
                endUptimeMs = android.os.SystemClock.uptimeMillis(),
                validationStatus = "VALID",
            )
            require(receipt.isValid()) { "CLASSIFIER_INPUT_RECEIPT_INVALID" }
            inputReceipt = receipt
            logTensorReceipt("INPUT", receipt)
            traceClassifierEvent("CLASSIFIER_INPUT_RECEIPT_ACCEPTED", inferenceId, modelIdentity, inferenceStartedAtMs)
        }
        if (!nativeRunLifecycle.startNative(token, input.buffer.capacity().toLong(), output.capacity().toLong())) {
            if (token.timeoutObserved || deadline?.isExpired(android.os.SystemClock.uptimeMillis()) == true) {
                throw RecognitionAttemptNativeTimeoutException("CLASSIFIER deadline expired before native submission")
            }
            throw IllegalStateException("TFLITE_SESSION_CLOSED_OR_QUARANTINED")
        }
        try {
            traceClassifierEvent("TFLITE_INTERPRETER_RUN_START", inferenceId, modelIdentity, inferenceStartedAtMs)
            interpreter.run(input.buffer, output)
        } catch (nativeError: Throwable) {
            traceClassifierEvent("TFLITE_INTERPRETER_RUN_FAILURE", inferenceId, modelIdentity, inferenceStartedAtMs,
                nativeError.javaClass.simpleName)
            val outputUsable = nativeRunLifecycle.nativeReturned(token)
            if (!outputUsable) {
                throw RecognitionAttemptNativeTimeoutException(
                    "CLASSIFIER native run exceeded the shared deadline; native exception output discarded",
                    nativeError,
                )
            }
            throw nativeError
        }
        if (!nativeRunLifecycle.nativeReturned(token)) {
            throw RecognitionAttemptNativeTimeoutException(
                "CLASSIFIER native run returned after the shared deadline; result discarded",
            )
        }
        traceClassifierEvent("TFLITE_INTERPRETER_RUN_RETURN", inferenceId, modelIdentity, inferenceStartedAtMs)
        output.rewind()
        val outputContentHash = RecognitionTensorContentHash.sha256(output.asReadOnlyBuffer())
        output.rewind()
        val logits = FloatArray(count) { output.float }
        require(logits.all(Float::isFinite)) { "CLASSIFIER_OUTPUT_NON_FINITE" }
        R12RuntimeParityCapture.capture("classifier-output", outputShape, logits)
        traceClassifierEvent("CLASSIFIER_OUTPUT_READ", inferenceId, modelIdentity, inferenceStartedAtMs)
        if (runtimeIdentity != null) {
            val receipt = RecognitionModelTensorReceipt(
                inferenceId = inferenceId,
                recognitionSessionId = requireNotNull(modelIdentity).sessionId,
                attemptId = modelIdentity.attemptId,
                photoId = modelIdentity.imageId,
                canonicalPixelSha256 = modelIdentity.photoIdentity?.canonicalPixelSha256 ?: modelIdentity.photoSha256,
                modelIdentity = runtimeIdentity,
                tensorName = outputTensor.name(),
                dataType = outputTensor.dataType().name,
                shape = outputShape.map(Int::toLong),
                byteSize = output.capacity().toLong(),
                contentHash = outputContentHash,
                startUptimeMs = inferenceStartedAtMs,
                endUptimeMs = android.os.SystemClock.uptimeMillis(),
                validationStatus = "VALID",
            )
            require(receipt.isValid()) { "CLASSIFIER_OUTPUT_RECEIPT_INVALID" }
            outputReceipt = receipt
            logTensorReceipt("OUTPUT", receipt)
            traceClassifierEvent("CLASSIFIER_OUTPUT_RECEIPT_ACCEPTED", inferenceId, modelIdentity, inferenceStartedAtMs)
        }
        val probabilities = softmax(logits)
        traceClassifierEvent("CLASSIFIER_SOFTMAX_COMPLETE", inferenceId, modelIdentity, inferenceStartedAtMs)
        val candidates = modelInfo.classes.map { label ->
            RecognitionCandidate(
                label.classIndex,
                label.speciesKey,
                label.displayName,
                probabilities[label.classIndex].coerceIn(0f, 1f),
            )
        }.sortedByDescending { it.confidence }
        val top1 = candidates.first()
        traceClassifierEvent("CLASSIFIER_TOP1_COMPLETE", inferenceId, modelIdentity, inferenceStartedAtMs)
        val latencyMs = (System.nanoTime() - started) / 1_000_000

        InferenceTrace.report(
            modelVersion = modelInfo.modelId,
            modelSha256 = modelInfo.sha256,
            sourceBitmap = bitmap,
            preparedBitmap = prepared.bitmap,
            inputShape = inputShape,
            layout = layout,
            scale = prepared.scale,
            drawWidth = prepared.drawWidth,
            drawHeight = prepared.drawHeight,
            padLeft = prepared.padLeft,
            padTop = prepared.padTop,
            paddingRgb = intArrayOf(PADDING_R, PADDING_G, PADDING_B),
            normalizationMean = IMAGENET_MEAN,
            normalizationStd = IMAGENET_STD,
            inputValues = input.values,
            logits = logits,
            probabilities = probabilities,
            labels = modelInfo.classes.map { it.speciesKey to it.displayName },
            latencyMs = latencyMs,
            pipelineContext = pipelineContext,
        )

        Log.i(
            LOG_TAG,
            "model=${modelInfo.modelId} top1=${top1.classIndex}:${top1.speciesKey} confidence=${top1.confidence} latencyMs=$latencyMs",
        )
        Log.i(
            LOG_TAG,
            "top3=" + candidates.take(3).joinToString { "${it.classIndex}:${it.speciesKey}:${it.confidence}" },
        )
        RecognitionPrediction(
            modelVersion = modelInfo.modelId,
            modelSha256 = modelInfo.sha256,
            top1 = top1,
            candidates = candidates,
            latencyMs = latencyMs,
            modelInputBitmap = prepared.bitmap,
            classifierInputReceipt = inputReceipt,
            classifierOutputReceipt = outputReceipt,
        )
        } finally {
            timeoutTask?.cancel(false)
            if (nativeRunLifecycle.finish(token)) closeInterpreterAfterSafeReturn()
        }
    }

    /**
     * Production classifier preprocessing from the packaged tensor contract.
     *
     * The caller owns source selection. The production FishRecognitionPipeline passes
     * a detector-expanded fish crop; classifier-only parity tests can pass a direct bitmap.
     * This method preserves the entire supplied bitmap, fits it inside the model square,
     * and pads with ImageNet-mean RGB so padding becomes ~0 after normalization.
     */
    /** Runs an externally prepared R1.2 tensor through this production TensorFlow Lite interpreter. */
    fun runR12ParityInputTensor(values: FloatArray): FloatArray {
        val info = modelInfo
        require(info.inputShape == listOf(1, 3, 224, 224) && info.outputShape == listOf(1, 15)) {
            "R12_CLASSIFIER_MODEL_SCHEMA_INVALID"
        }
        require(values.size == info.inputShape.fold(1) { product, dimension -> product * dimension } && values.all(Float::isFinite)) {
            "R12_CLASSIFIER_REFERENCE_TENSOR_INVALID"
        }
        val input = ByteBuffer.allocateDirect(values.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).also { buffer ->
            buffer.asFloatBuffer().put(values)
            buffer.rewind()
        }
        val outputTensor = interpreter.getOutputTensor(0)
        val output = ByteBuffer.allocateDirect(outputTensor.numBytes()).order(ByteOrder.nativeOrder())
        interpreter.run(input, output)
        output.rewind()
        return FloatArray(info.outputShape.last()) { output.float }.also { logits ->
            require(logits.all(Float::isFinite)) { "R12_CLASSIFIER_REFERENCE_OUTPUT_NON_FINITE" }
        }
    }

    /** Applies the Android production classifier preprocessing to a supplied RGB8 crop. */
    fun prepareR12ParityTensorFromRgb(width: Int, height: Int, rgbBytes: ByteArray): FloatArray {
        require(width > 0 && height > 0 && rgbBytes.size == width * height * 3) {
            "R12_CLASSIFIER_REFERENCE_CROP_INVALID"
        }
        val source = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val argb = IntArray(width * height) { index ->
                val offset = index * 3
                Color.rgb(
                    rgbBytes[offset].toInt() and 0xFF,
                    rgbBytes[offset + 1].toInt() and 0xFF,
                    rgbBytes[offset + 2].toInt() and 0xFF,
                )
            }
            source.setPixels(argb, 0, width, 0, 0, width, height)
            val prepared = prepareModelBitmap(source, 224, 224)
            return try {
                makeInputBuffer(prepared.bitmap, nchw = true).values.copyOf()
            } finally {
                if (!prepared.bitmap.isRecycled) prepared.bitmap.recycle()
            }
        } finally {
            if (!source.isRecycled) source.recycle()
        }
    }

    private fun prepareModelBitmap(bitmap: Bitmap, width: Int, height: Int): PreparedBitmap {
        require(bitmap.width > 0 && bitmap.height > 0)
        val fit = ClassifierLetterboxGeometry.centerFit(bitmap.width, bitmap.height, width, height)
        val drawWidth = fit.drawWidth
        val drawHeight = fit.drawHeight
        val left = fit.left
        val top = fit.top
        val resized = PillowBilinearImageResizer.resize(bitmap, drawWidth, drawHeight)
        val pixels = IntArray(width * height) { Color.rgb(PADDING_R, PADDING_G, PADDING_B) }
        for (y in 0 until drawHeight) {
            for (x in 0 until drawWidth) {
                pixels[(top + y) * width + left + x] = resized[y * drawWidth + x]
            }
        }
        val prepared = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { out ->
            out.setPixels(pixels, 0, width, 0, 0, width, height)
        }
        return PreparedBitmap(
            bitmap = prepared,
            scale = fit.scale.toFloat(),
            drawWidth = drawWidth.toFloat(),
            drawHeight = drawHeight.toFloat(),
            padLeft = left.toFloat(),
            padTop = top.toFloat(),
        )
    }

    private fun makeInputBuffer(bitmap: Bitmap, nchw: Boolean, recordTensorHead: Boolean = true): ModelInput {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val pixelCount = pixels.size
        val values = FloatArray(pixelCount * 3)

        pixels.forEachIndexed { index, pixel ->
            val r = normalize(pixel shr 16 and 0xFF, IMAGENET_MEAN[0], IMAGENET_STD[0])
            val g = normalize(pixel shr 8 and 0xFF, IMAGENET_MEAN[1], IMAGENET_STD[1])
            val b = normalize(pixel and 0xFF, IMAGENET_MEAN[2], IMAGENET_STD[2])
            if (nchw) {
                values[index] = r
                values[pixelCount + index] = g
                values[pixelCount * 2 + index] = b
            } else {
                val offset = index * 3
                values[offset] = r
                values[offset + 1] = g
                values[offset + 2] = b
            }
        }

        if (recordTensorHead) InferenceTrace.tensorHead(values)
        val buffer = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).also { out ->
            out.asFloatBuffer().put(values)
            out.rewind()
        }
        return ModelInput(buffer = buffer, values = values)
    }

    private fun normalize(channel: Int, mean: Float, std: Float): Float = (channel / 255f - mean) / std

    private fun softmax(values: FloatArray): FloatArray {
        val max = values.maxOrNull() ?: 0f
        val exps = values.map { exp((it - max).toDouble()).toFloat() }
        val denominator = exps.sum().coerceAtLeast(0.0001f)
        return exps.map { it / denominator }.toFloatArray()
    }

    override fun close() {
        if (nativeRunLifecycle.requestClose()) closeInterpreterAfterSafeReturn()
    }

    private fun closeInterpreterAfterSafeReturn() {
        try {
            if (interpreterLazy.isInitialized()) interpreterLazy.value.close()
            nativeRunLifecycle.confirmSessionClosed()
        } catch (error: Throwable) {
            Log.e(LOG_TAG, "TFLITE_SESSION_CLOSE_FAILED modelSessionId=$modelSessionId", error)
        }
    }

    private fun logTensorReceipt(direction: String, receipt: RecognitionModelTensorReceipt) {
        Log.i(
            LOG_TAG,
            "MODEL_TENSOR_RECEIPT direction=$direction inferenceId=${receipt.inferenceId} " +
                "recognitionSessionId=${receipt.recognitionSessionId} attemptId=${receipt.attemptId} " +
                "photoId=${receipt.photoId} canonicalPixelSha256=${receipt.canonicalPixelSha256} " +
                "modelId=${receipt.modelIdentity.modelId} modelVersion=${receipt.modelIdentity.modelVersion} " +
                "expectedModelSha256=${receipt.modelIdentity.expectedModelSha256} " +
                "actualAssetSha256=${receipt.modelIdentity.actualAssetSha256} " +
                "runtimeVerifiedModelSha256=${receipt.modelIdentity.runtimeVerifiedModelSha256} " +
                "inputSchemaHash=${receipt.modelIdentity.inputSchemaHash} " +
                "outputSchemaHash=${receipt.modelIdentity.outputSchemaHash} " +
                "runtime=${receipt.modelIdentity.runtimeName}/${receipt.modelIdentity.runtimeVersion} " +
                "provider=${receipt.modelIdentity.executionProvider} modelSessionId=${receipt.modelIdentity.modelSessionId} " +
                "tensor=${receipt.tensorName} type=${receipt.dataType} shape=${receipt.shape} " +
                "byteSize=${receipt.byteSize} contentHash=${receipt.contentHash} " +
                "startUptimeMs=${receipt.startUptimeMs} endUptimeMs=${receipt.endUptimeMs} " +
                "validation=${receipt.validationStatus} error=${receipt.errorCode.orEmpty()}",
        )
    }

    private fun traceClassifierEvent(
        event: String,
        inferenceId: String,
        identity: RecognitionModelIdentity?,
        startedAtMs: Long,
        errorCode: String = "",
    ) {
        val now = android.os.SystemClock.uptimeMillis()
        Log.i(LOG_TAG, "event=$event inference_id=$inferenceId model_sha=$actualModelSha256 " +
            "model_session_id=$modelSessionId session_id=${identity?.sessionId.orEmpty()} " +
            "attempt_id=${identity?.attemptId.orEmpty()} photo_id=${identity?.imageId.orEmpty()} " +
            "source_sha=${identity?.photoIdentity?.sourceBytesSha256.orEmpty()} " +
            "canonical_pixel_sha256=${identity?.photoIdentity?.canonicalPixelSha256 ?: identity?.photoSha256.orEmpty()} " +
            "uptime_ms=$now duration_ms=${(now - startedAtMs).coerceAtLeast(0)} " +
            "thread=${Thread.currentThread().name} error_code=$errorCode")
    }

    private fun recordNativeLifecycleEvent(event: RecognitionTfliteNativeEvent) {
        val memoryProfile = runCatching {
            RecognitionNativeMemoryProfiler.sample(
                attemptId = event.attemptId,
                modelRunId = event.inferenceId,
                modelId = modelInfoLazy.value.modelId,
                stageId = "TFLITE_NATIVE_${event.state.name}",
                nowUptimeMs = event.monotonicTimestampMs,
            ).toJson().toString()
        }.getOrNull()
        val hardTermination = if (event.state == RecognitionTfliteNativeState.NATIVE_CALL_STUCK) {
            " HARD_NATIVE_TERMINATION_NOT_VERIFIED"
        } else ""
        Log.i(
            LOG_TAG,
            "TFLITE_NATIVE_LIFECYCLE inferenceId=${event.inferenceId} attemptId=${event.attemptId} " +
                "modelSessionId=${event.modelSessionId} state=${event.state.name} " +
                "timestampUptimeMs=${event.monotonicTimestampMs} inputBytes=${event.inputBufferBytes} " +
                "outputBytes=${event.outputBufferBytes} detail=${event.detail.orEmpty()} " +
                "memoryProfile=${memoryProfile ?: "UNAVAILABLE"}$hardTermination",
        )
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

    companion object {
        const val FROZEN_CLASSIFIER_SHA256 = "29c2f2fd1608178f023b8e35edf632c0dd685df4a7ae1c3562220a7352ccce18"
        const val MODEL_FILE = "fish_classifier.tflite"
        const val MODEL_METADATA_FILE = "fish_classifier_v0_2.metadata.json"
        const val MODEL_CLASS_MAP_FILE = "class_map.json"
        const val MODEL_TENSOR_CONTRACT_FILE = "tensor_contract.json"
        const val MODEL_SNAPSHOT_FILE = "model_release_contract.json"
        const val PRODUCTION_RELEASE_MODEL_FILE = "fish_classifier_v0_2.tflite"
        const val PRODUCTION_RELEASE_TAG = "mobile-model-v0.2"
        const val TFLITE_RUNTIME_VERSION = "2.16.1"
        const val CLASSIFIER_PREPROCESS_VERSION = "LETTERBOX_RGB8_PILLOW_BILINEAR_DOUBLE_CENTER_FIT_IMAGENET_NORMALIZATION_V2"
        const val CLASSIFIER_POSTPROCESS_VERSION = "SOFTMAX_CLASS_ORDER_V1"
        private const val LOG_TAG = "FishRecognitionEngine"
        private val inferenceSequence = AtomicLong(0L)
        private val nativeDeadlineScheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "yujian-tflite-deadline").apply { isDaemon = true }
        }

        private const val PADDING_R = 124
        private const val PADDING_G = 116
        private const val PADDING_B = 104
        private val IMAGENET_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        private val IMAGENET_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
    }
}
