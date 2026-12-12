package com.yujian.ai.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Production DET_FISH_v0.1 runtime.
 *
 * Contract mirrors backend app/detector_runtime.py:
 * - YOLOX-Nano, 416x416
 * - RGB source -> Pillow-compatible BILINEAR resize -> top-left letterbox with 114
 * - BGR, FLOAT32, NCHW, values remain in 0..255
 * - decoded ONNX rows: [cx, cy, w, h, objectness, fish_probability]
 * - confidence = objectness * fish_probability
 * - weak threshold filtering before NMS
 */
enum class DetectorOrientationAttempt(val wireName: String, val rotationDegrees: Float) {
    ORIGINAL("ORIGINAL", 0f),
    CW90("CW90", 90f),
    CCW90("CCW90", -90f),
}

data class DetectorAttemptTrace(
    val orientationAttempt: String,
    val detectionCount: Int,
    val topConfidence: Float?,
    val qualityStatus: String,
    val qualityLevel: String,
)

internal data class DetectorAssessmentCandidate(
    val orientation: DetectorOrientationAttempt,
    val assessment: FishInputAssessment,
)

class FishDetectorEngine(private val context: Context) : AutoCloseable {
    data class DetectorRun(
        val modelVersion: String,
        val onnxSha256: String,
        val inputSize: Int,
        val inputScale: Float,
        val inputDrawWidth: Int,
        val inputDrawHeight: Int,
        val latencyMs: Long,
        val detections: List<FishDetection>,
        val originalWidth: Int = 0,
        val originalHeight: Int = 0,
        val orientationAttempt: String = DetectorOrientationAttempt.ORIGINAL.wireName,
        val selectedAttempt: String = DetectorOrientationAttempt.ORIGINAL.wireName,
        val selectionReason: String = "ORIGINAL_ASSESSMENT_PRESERVED",
        val attemptTrace: List<DetectorAttemptTrace> = emptyList(),
        val retryPolicyVersion: String = ORIENTATION_RETRY_POLICY_VERSION,
        val inputTensorShape: List<Int> = emptyList(),
        val outputTensorShape: List<Int> = emptyList(),
    )

    private data class PreparedInput(
        val buffer: ByteBuffer,
        val scale: Float,
        val drawWidth: Int,
        val drawHeight: Int,
    )

    private data class VerifiedModel(
        val bytes: ByteArray,
        val sha256: String,
        val expectedSha256: String,
        val inputSize: Int,
        val inputName: String,
        val outputShape: List<Long>,
    )

    private val modelSessionId = UUID.randomUUID().toString()
    private val sessionLifecycleLock = Any()
    private var activeSessionUsers = 0
    private var sessionCloseRequested = false
    private var sessionClosed = false

    private data class PillowAxisCoefficients(
        val starts: IntArray,
        val weights: Array<IntArray>,
    )

    private val environment: OrtEnvironment by lazy {
        try {
            OrtEnvironment.getEnvironment()
        } catch (error: Throwable) {
            throw RecognitionStageFailureException(RecognitionFailureCode.MODEL_LOAD_FAILED, error)
        }
    }

    private val verifiedModel: VerifiedModel by lazy {
        try {
            verifyModelBundle()
        } catch (failure: RecognitionStageFailureException) {
            throw failure
        } catch (error: Throwable) {
            throw RecognitionStageFailureException(RecognitionFailureCode.MODEL_LOAD_FAILED, error)
        }
    }

    private val sessionLazy = lazy {
        try {
            val options = OrtSession.SessionOptions()
            val threadAllocation = RecognitionModelThreadPolicy.allocate()
            options.setIntraOpNumThreads(threadAllocation.detectorThreads)
            options.setInterOpNumThreads(1)
            Log.i(
                "FishDetectorEngine",
                "MODEL_THREAD_POLICY status=${RecognitionModelThreadPolicy.VALIDATION_STATUS} " +
                    "model=detector processors=${threadAllocation.availableProcessors} " +
                    "intra_op=${threadAllocation.detectorThreads} inter_op=1",
            )
            try {
                environment.createSession(verifiedModel.bytes, options)
            } finally {
                options.close()
            }.also { session ->
                require(session.inputNames.size == 1) { "DET_FISH_v0.1 必须只有一个输入 tensor" }
                require(session.outputNames.size == 1) { "DET_FISH_v0.1 必须只有一个输出 tensor" }
                require(session.inputNames.first() == verifiedModel.inputName) {
                    "DET_FISH_v0.1 输入名不一致：runtime=${session.inputNames.first()} metadata=${verifiedModel.inputName}"
                }
                val inputInfo = session.inputInfo.getValue(verifiedModel.inputName).info as? TensorInfo
                    ?: error("DET_FISH_v0.1 runtime input is not a tensor")
                require(inputInfo.type == OnnxJavaType.FLOAT && inputInfo.shape.contentEquals(
                    longArrayOf(1L, 3L, verifiedModel.inputSize.toLong(), verifiedModel.inputSize.toLong()),
                )) { "DET_FISH_v0.1 runtime input schema mismatch: $inputInfo" }
                val outputName = session.outputNames.first()
                val outputInfo = session.outputInfo.getValue(outputName).info as? TensorInfo
                    ?: error("DET_FISH_v0.1 runtime output is not a tensor")
                require(outputInfo.type == OnnxJavaType.FLOAT && outputInfo.shape.toList() == verifiedModel.outputShape) {
                    "DET_FISH_v0.1 runtime output schema mismatch: $outputInfo"
                }
            }
        } catch (failure: RecognitionStageFailureException) {
            throw failure
        } catch (error: Throwable) {
            throw RecognitionStageFailureException(RecognitionFailureCode.MODEL_LOAD_FAILED, error)
        }
    }

    private val session: OrtSession get() = sessionLazy.value

    suspend fun detect(
        bitmap: Bitmap,
        deadline: RecognitionAttemptDeadline? = null,
        modelIdentity: RecognitionModelIdentity? = null,
    ): DetectorRun = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        require(bitmap.width > 0 && bitmap.height > 0) { "鱼体检测输入图片尺寸无效" }
        val started = System.nanoTime()
        val model = verifiedModel
        val attempts = mutableListOf<DetectorAttemptTrace>()

        fun evaluate(orientation: DetectorOrientationAttempt): Pair<DetectorRun, FishInputAssessment> {
            val attemptBitmap = orientBitmap(bitmap, orientation)
            val attemptRun = try {
                detectOnce(attemptBitmap, model, deadline, modelIdentity)
            } finally {
                if (attemptBitmap !== bitmap && !attemptBitmap.isRecycled) attemptBitmap.recycle()
            }
            val originalCoordinates = attemptRun.detections.map { detection ->
                detection.copy(box = mapBoxToOriginal(detection.box, orientation))
            }
            val assessment = FishDetectionQualityGate.assess(originalCoordinates)
            attempts += DetectorAttemptTrace(
                orientationAttempt = orientation.wireName,
                detectionCount = attemptRun.detections.size,
                topConfidence = attemptRun.detections.maxOfOrNull { it.confidence },
                qualityStatus = assessment.status.wireName,
                qualityLevel = assessment.qualityLevel.wireName,
            )
            val mappedRun = attemptRun.copy(
                detections = originalCoordinates,
                originalWidth = bitmap.width,
                originalHeight = bitmap.height,
                orientationAttempt = orientation.wireName,
                retryPolicyVersion = ORIENTATION_RETRY_POLICY_VERSION,
            )
            return mappedRun to assessment
        }

        val (originalRun, originalAssessment) = evaluate(DetectorOrientationAttempt.ORIGINAL)
        val plannedAttempts = attemptsForOriginalAssessment(originalAssessment)
        if (plannedAttempts.size == 1) {
            return@withContext originalRun.copy(
                latencyMs = (System.nanoTime() - started) / 1_000_000,
                selectedAttempt = DetectorOrientationAttempt.ORIGINAL.wireName,
                selectionReason = "ORIGINAL_ASSESSMENT_PRESERVED",
                attemptTrace = attempts.toList(),
            )
        }

        val recovered = plannedAttempts.drop(1).map { orientation ->
            val (run, assessment) = evaluate(orientation)
            Triple(orientation, run, assessment)
        }
        val selected = selectRecoveredAssessment(
            recovered.map { (orientation, _, assessment) ->
                DetectorAssessmentCandidate(orientation, assessment)
            },
        )
        val selectedRun = if (selected == null) {
            recovered.last().second.copy(
                detections = emptyList(),
                orientationAttempt = DetectorOrientationAttempt.CCW90.wireName,
                selectedAttempt = "NONE",
                selectionReason = "NO_FISH_AFTER_BOUNDED_RETRIES",
            )
        } else {
            val (_, run, assessment) = recovered.first { it.first == selected.orientation }
            run.copy(
                detections = run.detections,
                selectedAttempt = selected.orientation.wireName,
                selectionReason = selectionReasonFor(assessment),
            )
        }
        selectedRun.copy(
            latencyMs = (System.nanoTime() - started) / 1_000_000,
            attemptTrace = attempts.toList(),
        )
    }

    private fun detectOnce(
        bitmap: Bitmap,
        model: VerifiedModel,
        deadline: RecognitionAttemptDeadline?,
        modelIdentity: RecognitionModelIdentity?,
    ): DetectorRun = withSessionLease { activeSession ->
        detectOnceWithSession(bitmap, model, deadline, modelIdentity, activeSession)
    }

    private fun detectOnceWithSession(
        bitmap: Bitmap,
        model: VerifiedModel,
        deadline: RecognitionAttemptDeadline?,
        modelIdentity: RecognitionModelIdentity?,
        activeSession: OrtSession,
    ): DetectorRun {
        val attemptStarted = System.nanoTime()
        val inferenceStartedAtMs = android.os.SystemClock.uptimeMillis()
        val inferenceId = "${modelIdentity?.attemptId ?: "unbound"}:DETECTOR:${inferenceSequence.incrementAndGet()}"
        val prepared = prepareInput(bitmap, model.inputSize)
        val shape = longArrayOf(1, 3, model.inputSize.toLong(), model.inputSize.toLong())
        if (R12RuntimeParityCapture.isEnabled()) {
            val inputValues = prepared.buffer.asReadOnlyBuffer()
                .order(ByteOrder.LITTLE_ENDIAN)
                .asFloatBuffer()
                .let { values -> FloatArray(values.remaining()).also(values::get) }
            R12RuntimeParityCapture.capture("detector-input", shape.map { it.toInt() }.toIntArray(), inputValues)
        }
        val outputName = activeSession.outputNames.single()
        val outputInfo = activeSession.outputInfo.getValue(outputName).info as TensorInfo
        val inputSchemaHash = schemaHash("${model.inputName}|FLOAT|${shape.joinToString()}")
        val outputSchemaHash = schemaHash("$outputName|${outputInfo.type.name}|${outputInfo.shape.joinToString()}")
        val runtimeIdentity = modelIdentity?.let {
            RecognitionRuntimeModelIdentity(
                modelId = MODEL_FAMILY,
                modelVersion = MODEL_VERSION,
                expectedModelSha256 = model.expectedSha256,
                actualAssetSha256 = model.sha256,
                runtimeVerifiedModelSha256 = model.sha256,
                modelFormat = "ONNX",
                inputSchemaHash = inputSchemaHash,
                outputSchemaHash = outputSchemaHash,
                preprocessVersion = DETECTOR_PREPROCESS_VERSION,
                postprocessVersion = DETECTOR_POSTPROCESS_VERSION,
                runtimeName = "ONNX Runtime Android",
                runtimeVersion = ORT_RUNTIME_VERSION,
                executionProvider = "CPU",
                modelSessionId = modelSessionId,
            ).also { identity -> require(identity.isValid()) { "DETECTOR_MODEL_IDENTITY_INVALID" } }
        }

        var outputShape = emptyList<Int>()
        val rows = OnnxTensor.createTensor(environment, prepared.buffer.asFloatBuffer(), shape).use { inputTensor ->
            require(inputTensor.info.type == OnnxJavaType.FLOAT && inputTensor.info.shape.contentEquals(shape)) {
                "DET_FISH_v0.1 submitted input tensor schema mismatch"
            }
            runtimeIdentity?.let { identity ->
                val receipt = RecognitionModelTensorReceipt(
                    inferenceId = inferenceId,
                    recognitionSessionId = requireNotNull(modelIdentity).sessionId,
                    attemptId = modelIdentity.attemptId,
                    photoId = modelIdentity.imageId,
                    canonicalPixelSha256 = modelIdentity.photoIdentity?.canonicalPixelSha256 ?: modelIdentity.photoSha256,
                    modelIdentity = identity,
                    tensorName = model.inputName,
                    dataType = inputTensor.info.type.name,
                    shape = shape.toList(),
                    byteSize = prepared.buffer.capacity().toLong(),
                    contentHash = RecognitionTensorContentHash.sha256(prepared.buffer),
                    startUptimeMs = inferenceStartedAtMs,
                    endUptimeMs = android.os.SystemClock.uptimeMillis(),
                    validationStatus = "VALID",
                )
                require(receipt.isValid()) { "DETECTOR_INPUT_RECEIPT_INVALID" }
                logTensorReceipt("INPUT", receipt)
            }
            RecognitionOrtNativeRun.run(deadline) { runOptions ->
                activeSession.run(mapOf(model.inputName to inputTensor), runOptions)
            }.use { result ->
                val output = result[0] as? OnnxTensor
                    ?: error("DET_FISH_v0.1 输出不是 FLOAT tensor")
                require(output.info.type == OnnxJavaType.FLOAT) { "DET_FISH_v0.1 output dtype mismatch" }
                outputShape = output.info.shape.map { it.toInt() }
                require(output.info.shape.toList() == model.outputShape) { "DET_FISH_v0.1 output shape mismatch" }
                val outputRows = materializeRows(output.value)
                val finite = outputRows.all { row -> row.all(Float::isFinite) }
                if (R12RuntimeParityCapture.isEnabled()) {
                    val outputValues = outputRows.flatMap { row -> row.asIterable() }.toFloatArray()
                    R12RuntimeParityCapture.capture("detector-output", outputShape.toIntArray(), outputValues)
                }
                runtimeIdentity?.let { identity ->
                    val receipt = RecognitionModelTensorReceipt(
                        inferenceId = inferenceId,
                        recognitionSessionId = requireNotNull(modelIdentity).sessionId,
                        attemptId = modelIdentity.attemptId,
                        photoId = modelIdentity.imageId,
                        canonicalPixelSha256 = modelIdentity.photoIdentity?.canonicalPixelSha256 ?: modelIdentity.photoSha256,
                        modelIdentity = identity,
                        tensorName = outputName,
                        dataType = output.info.type.name,
                        shape = output.info.shape.toList(),
                        byteSize = output.floatBuffer.remaining().toLong() * Float.SIZE_BYTES,
                        contentHash = RecognitionTensorContentHash.sha256(output.floatBuffer),
                        startUptimeMs = inferenceStartedAtMs,
                        endUptimeMs = android.os.SystemClock.uptimeMillis(),
                        validationStatus = if (finite) "VALID" else "INVALID",
                        errorCode = if (finite) null else "NON_FINITE_OUTPUT",
                    )
                    logTensorReceipt("OUTPUT", receipt)
                    require(receipt.isValid()) { "DETECTOR_OUTPUT_RECEIPT_INVALID" }
                }
                require(finite) { "DETECTOR_OUTPUT_NON_FINITE" }
                outputRows
            }
        }

        val detections = decodeAndNms(
            rows = rows,
            scale = prepared.scale,
            sourceWidth = bitmap.width,
            sourceHeight = bitmap.height,
            minConfidence = FishDetectionQualityGate.WEAK_CONFIDENCE,
            nmsIou = FishDetectionQualityGate.NMS_IOU,
        )
        return DetectorRun(
            modelVersion = MODEL_VERSION,
            onnxSha256 = model.sha256,
            inputSize = model.inputSize,
            inputScale = prepared.scale,
            inputDrawWidth = prepared.drawWidth,
            inputDrawHeight = prepared.drawHeight,
            latencyMs = (System.nanoTime() - attemptStarted) / 1_000_000,
            detections = detections,
            inputTensorShape = shape.map { it.toInt() },
            outputTensorShape = outputShape,
        )
    }

    /** Runs an externally prepared R1.2 diagnostic tensor through this production ONNX Runtime session. */
    fun runR12ParityInputTensor(values: FloatArray): FloatArray {
        val model = verifiedModel
        require(values.size == 3 * model.inputSize * model.inputSize && values.all(Float::isFinite)) {
            "R12_DETECTOR_REFERENCE_TENSOR_INVALID"
        }
        val shape = longArrayOf(1, 3, model.inputSize.toLong(), model.inputSize.toLong())
        val buffer = ByteBuffer.allocateDirect(values.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        buffer.asFloatBuffer().put(values)
        buffer.rewind()
        return withSessionLease { activeSession ->
            OnnxTensor.createTensor(environment, buffer.asFloatBuffer(), shape).use { input ->
                require(input.info.type == OnnxJavaType.FLOAT && input.info.shape.contentEquals(shape)) {
                    "R12_DETECTOR_REFERENCE_TENSOR_SCHEMA_INVALID"
                }
                activeSession.run(mapOf(model.inputName to input)).use { result ->
                    val output = result[0] as? OnnxTensor ?: error("R12_DETECTOR_REFERENCE_OUTPUT_NOT_TENSOR")
                    require(output.info.type == OnnxJavaType.FLOAT && output.info.shape.toList() == model.outputShape) {
                        "R12_DETECTOR_REFERENCE_OUTPUT_SCHEMA_INVALID"
                    }
                    val rows = materializeRows(output.value)
                    require(rows.all { row -> row.all(Float::isFinite) }) { "R12_DETECTOR_REFERENCE_OUTPUT_NON_FINITE" }
                    rows.flatMap { row -> row.asIterable() }.toFloatArray()
                }
            }
        }
    }

    /** Preprocesses supplied Canonical RGB8 pixels through the production detector path. */
    fun prepareR12ParityInputTensorFromRgb(
        width: Int,
        height: Int,
        rgbBytes: ByteArray,
        orientation: String,
    ): FloatArray {
        require(width > 0 && height > 0 && rgbBytes.size == width * height * 3) {
            "R12_DETECTOR_REFERENCE_IMAGE_INVALID"
        }
        val attempt = DetectorOrientationAttempt.values().firstOrNull { it.wireName == orientation }
            ?: error("R12_DETECTOR_REFERENCE_ORIENTATION_INVALID:$orientation")
        val outputWidth = if (attempt == DetectorOrientationAttempt.ORIGINAL) width else height
        val outputHeight = if (attempt == DetectorOrientationAttempt.ORIGINAL) height else width
        val argb = IntArray(outputWidth * outputHeight)
        for (sourceY in 0 until height) {
            for (sourceX in 0 until width) {
                val destination = when (attempt) {
                    DetectorOrientationAttempt.ORIGINAL -> sourceX to sourceY
                    DetectorOrientationAttempt.CW90 -> (height - 1 - sourceY) to sourceX
                    DetectorOrientationAttempt.CCW90 -> sourceY to (width - 1 - sourceX)
                }
                val sourceOffset = (sourceY * width + sourceX) * 3
                argb[destination.second * outputWidth + destination.first] = Color.rgb(
                    rgbBytes[sourceOffset].toInt() and 0xFF,
                    rgbBytes[sourceOffset + 1].toInt() and 0xFF,
                    rgbBytes[sourceOffset + 2].toInt() and 0xFF,
                )
            }
        }

        val bitmap = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
        try {
            bitmap.setPixels(argb, 0, outputWidth, 0, 0, outputWidth, outputHeight)
            val prepared = prepareInput(bitmap, verifiedModel.inputSize)
            val values = prepared.buffer.asReadOnlyBuffer()
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
            return FloatArray(values.remaining()).also(values::get)
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    /** Runs Android's production DET_FISH decode/NMS on an externally supplied raw output tensor. */
    fun decodeR12ParityOutputTensor(
        values: FloatArray,
        sourceWidth: Int,
        sourceHeight: Int,
        inputScale: Float,
    ): List<FishDetection> {
        val model = verifiedModel
        require(model.outputShape == listOf(1L, 3549L, 6L) && values.size == 3549 * 6) {
            "R12_DETECTOR_REFERENCE_OUTPUT_SCHEMA_INVALID"
        }
        require(sourceWidth > 0 && sourceHeight > 0 && inputScale.isFinite() && inputScale > 0f && values.all(Float::isFinite)) {
            "R12_DETECTOR_REFERENCE_OUTPUT_VALUES_INVALID"
        }
        val rows = Array(3549) { row -> FloatArray(6) { column -> values[row * 6 + column] } }
        return decodeAndNms(
            rows = rows,
            scale = inputScale,
            sourceWidth = sourceWidth,
            sourceHeight = sourceHeight,
            minConfidence = FishDetectionQualityGate.WEAK_CONFIDENCE,
            nmsIou = FishDetectionQualityGate.NMS_IOU,
        )
    }

    private fun orientBitmap(bitmap: Bitmap, orientation: DetectorOrientationAttempt): Bitmap {
        if (orientation == DetectorOrientationAttempt.ORIGINAL) return bitmap
        val matrix = Matrix().apply { postRotate(orientation.rotationDegrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun verifyModelBundle(): VerifiedModel {
        val modelBytes = readAssetBytes(MODEL_FILE)
        val metadataText = readAssetText(METADATA_FILE)
        val contractText = readAssetText(CONTRACT_FILE)
        val metadata = JSONObject(metadataText)
        val contract = JSONObject(contractText)

        require(metadata.getString("model_version") == MODEL_VERSION) { "Detector 模型版本不匹配" }
        require(metadata.getString("model_family") == MODEL_FAMILY) { "Detector 模型家族不匹配" }
        require(metadata.getString("dataset_version") == DATASET_VERSION) { "Detector 数据集版本不匹配" }

        val actualSha = modelBytes.sha256()
        val expectedSha = metadata.getString("onnx_sha256")
        require(expectedSha == actualSha) { "Detector ONNX SHA256 校验失败：$actualSha" }
        require(metadata.getLong("onnx_bytes") == modelBytes.size.toLong()) {
            "Detector ONNX 大小异常：${modelBytes.size}"
        }

        require(contract.getString("contract_version") == FishDetectionQualityGate.CONTRACT_VERSION) {
            "Detector recognition contract 版本不匹配"
        }
        val detector = contract.getJSONObject("detector")
        require(detector.getString("model_family") == MODEL_FAMILY)
        val inputSize = detector.getInt("input_size")
        require(inputSize == EXPECTED_INPUT_SIZE) { "Detector 输入必须为 ${EXPECTED_INPUT_SIZE}x${EXPECTED_INPUT_SIZE}" }
        require(closeEnough(detector.getDouble("strong_confidence").toFloat(), FishDetectionQualityGate.STRONG_CONFIDENCE))
        require(closeEnough(detector.getDouble("weak_confidence").toFloat(), FishDetectionQualityGate.WEAK_CONFIDENCE))
        require(closeEnough(detector.getDouble("nms_iou").toFloat(), FishDetectionQualityGate.NMS_IOU))

        val quality = contract.getJSONObject("quality_gate")
        require(closeEnough(quality.getDouble("min_primary_area_ratio").toFloat(), FishDetectionQualityGate.MIN_PRIMARY_AREA_RATIO))
        require(closeEnough(quality.getDouble("incomplete_edge_margin_ratio").toFloat(), FishDetectionQualityGate.INCOMPLETE_EDGE_MARGIN_RATIO))
        val crop = contract.getJSONObject("crop")
        require(closeEnough(crop.getDouble("expand_ratio").toFloat(), FishDetectionQualityGate.CROP_EXPAND_RATIO))
        require(crop.getInt("classifier_size") == 224)
        require(crop.getString("resize_mode") == "letterbox")

        val onnx = metadata.getJSONObject("onnx")
        val shape = onnx.getJSONArray("input_shape")
        require(shape.length() == 4 && shape.getInt(0) == 1 && shape.getInt(1) == 3)
        require(shape.getInt(2) == inputSize && shape.getInt(3) == inputSize) {
            "Detector metadata 输入 shape 与 contract 不一致"
        }
        val inputName = onnx.getString("input_name")
        require(inputName.isNotBlank())

        val outputShape = onnx.getJSONArray("output_shape").let { array ->
            require(array.length() == 3)
            (0 until array.length()).map { index -> array.getLong(index).also { require(it > 0L) } }
        }
        return VerifiedModel(modelBytes, actualSha, expectedSha, inputSize, inputName, outputShape)
    }

    private fun prepareInput(bitmap: Bitmap, inputSize: Int): PreparedInput {
        val scale = min(inputSize / bitmap.width.toFloat(), inputSize / bitmap.height.toFloat())
        val drawWidth = max(1, (bitmap.width * scale).toInt())
        val drawHeight = max(1, (bitmap.height * scale).toInt())
        val resizedPixels = pillowBilinearResize(bitmap, drawWidth, drawHeight)
        val pixelCount = inputSize * inputSize
        val values = FloatArray(pixelCount * 3) { YOLOX_FILL.toFloat() }
        resizedPixels.forEachIndexed { sourceIndex, pixel ->
            val x = sourceIndex % drawWidth
            val y = sourceIndex / drawWidth
            val target = y * inputSize + x
            val r = pixel shr 16 and 0xFF
            val g = pixel shr 8 and 0xFF
            val b = pixel and 0xFF
            values[target] = b.toFloat()
            values[pixelCount + target] = g.toFloat()
            values[pixelCount * 2 + target] = r.toFloat()
        }

        val buffer = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
        buffer.asFloatBuffer().put(values)
        buffer.rewind()
        return PreparedInput(buffer, scale, drawWidth, drawHeight)
    }

    /**
     * Mirrors Pillow's 8-bit Image.Resampling.BILINEAR resize path.
     *
     * Pillow resize is a separable convolution. During downsampling it widens the
     * bilinear support by the scale factor (anti-aliasing), quantizes normalized
     * coefficients to 22-bit fixed point, clips after the horizontal pass, then
     * repeats the same process vertically. Skia's Bitmap.createScaledBitmap does
     * not use this exact contract and materially changes borderline detector scores.
     */
    private fun pillowBilinearResize(bitmap: Bitmap, outWidth: Int, outHeight: Int): IntArray {
        require(outWidth > 0 && outHeight > 0)
        val inWidth = bitmap.width
        val inHeight = bitmap.height
        val source = IntArray(inWidth * inHeight)
        bitmap.getPixels(source, 0, inWidth, 0, 0, inWidth, inHeight)
        if (inWidth == outWidth && inHeight == outHeight) {
            return IntArray(source.size) { index -> source[index] or (0xFF shl 24) }
        }

        val horizontalCoefficients = pillowBilinearCoefficients(inWidth, outWidth)
        val horizontal = IntArray(outWidth * inHeight)
        for (y in 0 until inHeight) {
            val sourceRow = y * inWidth
            val targetRow = y * outWidth
            for (xOut in 0 until outWidth) {
                val start = horizontalCoefficients.starts[xOut]
                val weights = horizontalCoefficients.weights[xOut]
                var red = PILLOW_ROUNDING
                var green = PILLOW_ROUNDING
                var blue = PILLOW_ROUNDING
                for (offset in weights.indices) {
                    val pixel = source[sourceRow + start + offset]
                    val weight = weights[offset]
                    red += (pixel shr 16 and 0xFF) * weight
                    green += (pixel shr 8 and 0xFF) * weight
                    blue += (pixel and 0xFF) * weight
                }
                horizontal[targetRow + xOut] = packRgb(
                    pillowClip(red),
                    pillowClip(green),
                    pillowClip(blue),
                )
            }
        }

        val verticalCoefficients = pillowBilinearCoefficients(inHeight, outHeight)
        val output = IntArray(outWidth * outHeight)
        for (yOut in 0 until outHeight) {
            val start = verticalCoefficients.starts[yOut]
            val weights = verticalCoefficients.weights[yOut]
            val targetRow = yOut * outWidth
            for (x in 0 until outWidth) {
                var red = PILLOW_ROUNDING
                var green = PILLOW_ROUNDING
                var blue = PILLOW_ROUNDING
                for (offset in weights.indices) {
                    val pixel = horizontal[(start + offset) * outWidth + x]
                    val weight = weights[offset]
                    red += (pixel shr 16 and 0xFF) * weight
                    green += (pixel shr 8 and 0xFF) * weight
                    blue += (pixel and 0xFF) * weight
                }
                output[targetRow + x] = packRgb(
                    pillowClip(red),
                    pillowClip(green),
                    pillowClip(blue),
                )
            }
        }
        return output
    }

    private fun pillowBilinearCoefficients(inSize: Int, outSize: Int): PillowAxisCoefficients {
        val scale = inSize.toDouble() / outSize.toDouble()
        val filterScale = max(scale, 1.0)
        val support = filterScale
        val starts = IntArray(outSize)
        val weights = Array(outSize) { IntArray(0) }
        for (outIndex in 0 until outSize) {
            val center = (outIndex + 0.5) * scale
            var minSource = (center - support + 0.5).toInt()
            if (minSource < 0) minSource = 0
            var maxSource = (center + support + 0.5).toInt()
            if (maxSource > inSize) maxSource = inSize
            val count = maxSource - minSource
            val raw = DoubleArray(count)
            var total = 0.0
            for (offset in 0 until count) {
                val distance = abs((offset + minSource - center + 0.5) / filterScale)
                val weight = if (distance < 1.0) 1.0 - distance else 0.0
                raw[offset] = weight
                total += weight
            }
            val fixed = IntArray(count)
            if (total != 0.0) {
                for (offset in 0 until count) {
                    val normalized = raw[offset] / total
                    fixed[offset] = if (normalized < 0.0) {
                        (-0.5 + normalized * PILLOW_PRECISION_SCALE).toInt()
                    } else {
                        (0.5 + normalized * PILLOW_PRECISION_SCALE).toInt()
                    }
                }
            }
            starts[outIndex] = minSource
            weights[outIndex] = fixed
        }
        return PillowAxisCoefficients(starts, weights)
    }

    override fun close() {
        val closeNow = synchronized(sessionLifecycleLock) {
            sessionCloseRequested = true
            if (activeSessionUsers == 0 && !sessionClosed && sessionLazy.isInitialized()) {
                sessionClosed = true
                sessionLazy.value
            } else null
        }
        closeNow?.close()
    }

    private inline fun <T> withSessionLease(block: (OrtSession) -> T): T {
        val leasedSession = synchronized(sessionLifecycleLock) {
            check(!sessionCloseRequested) { "DETECTOR_SESSION_CLOSE_REQUESTED" }
            val initialized = session
            check(!sessionClosed) { "DETECTOR_SESSION_CLOSED" }
            activeSessionUsers += 1
            initialized
        }
        try {
            return block(leasedSession)
        } finally {
            val closeNow = synchronized(sessionLifecycleLock) {
                activeSessionUsers = (activeSessionUsers - 1).coerceAtLeast(0)
                if (sessionCloseRequested && activeSessionUsers == 0 && !sessionClosed) {
                    sessionClosed = true
                    leasedSession
                } else null
            }
            closeNow?.close()
        }
    }

    private fun schemaHash(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun logTensorReceipt(direction: String, receipt: RecognitionModelTensorReceipt) {
        Log.i(
            "RecognitionModelReceipt",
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

    private fun readAssetBytes(name: String): ByteArray =
        context.assets.open(name).use { input ->
            ByteArrayOutputStream().use { out -> input.copyTo(out); out.toByteArray() }
        }

    private fun readAssetText(name: String): String =
        context.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    companion object {
        const val MODEL_VERSION = "DET_FISH_v0.3"
        const val DATASET_VERSION = "DET_DS_v0.3"
        const val MODEL_FAMILY = "YOLOX_NANO"
        const val MODEL_FILE = "fish_detector_yolox_nano_v0_1.onnx"
        const val METADATA_FILE = "detector_metadata.json"
        const val CONTRACT_FILE = "recognition_pipeline_v1.json"
        const val EXPECTED_INPUT_SIZE = 416
        const val YOLOX_FILL = 114
        const val ORIENTATION_RETRY_POLICY_VERSION = "DETECTOR_ORIENTATION_RETRY_v2"
        const val ORT_RUNTIME_VERSION = "1.29.0"
        const val DETECTOR_PREPROCESS_VERSION = "YOLOX_BGR_NCHW_LETTERBOX_PILLOW_BILINEAR_V1"
        const val DETECTOR_POSTPROCESS_VERSION = "YOLOX_DECODE_NMS_V1"
        private val inferenceSequence = AtomicLong(0L)
        val ORIENTATION_ATTEMPTS = listOf(
            DetectorOrientationAttempt.ORIGINAL,
            DetectorOrientationAttempt.CW90,
            DetectorOrientationAttempt.CCW90,
        )
        private const val PILLOW_PRECISION_BITS = 22
        private const val PILLOW_PRECISION_SCALE = 1 shl PILLOW_PRECISION_BITS
        private const val PILLOW_ROUNDING = 1 shl (PILLOW_PRECISION_BITS - 1)

        internal fun decodeAndNms(
            rows: Array<FloatArray>,
            scale: Float,
            sourceWidth: Int,
            sourceHeight: Int,
            minConfidence: Float = FishDetectionQualityGate.WEAK_CONFIDENCE,
            nmsIou: Float = FishDetectionQualityGate.NMS_IOU,
        ): List<FishDetection> {
            require(scale > 0f && sourceWidth > 0 && sourceHeight > 0)
            val decoded = rows.mapNotNull { row ->
                if (row.size < 6) return@mapNotNull null
                val cx = row[0]
                val cy = row[1]
                val width = row[2]
                val height = row[3]
                val confidence = row[4] * row[5]
                if (!confidence.isFinite() || confidence < minConfidence ||
                    !cx.isFinite() || !cy.isFinite() || !width.isFinite() || !height.isFinite()
                ) return@mapNotNull null

                val box = NormalizedFishBox(
                    x1 = (cx - width / 2f) / scale / sourceWidth,
                    y1 = (cy - height / 2f) / scale / sourceHeight,
                    x2 = (cx + width / 2f) / scale / sourceWidth,
                    y2 = (cy + height / 2f) / scale / sourceHeight,
                ).normalized()
                if (box.areaRatio <= 0f) null else FishDetection(confidence, box, "fish")
            }
            return nms(decoded, nmsIou)
        }

        internal fun mapBoxToOriginal(
            box: NormalizedFishBox,
            orientation: DetectorOrientationAttempt,
        ): NormalizedFishBox {
            val b = box.normalized()
            return when (orientation) {
                DetectorOrientationAttempt.ORIGINAL -> b
                DetectorOrientationAttempt.CW90 -> NormalizedFishBox(
                    x1 = b.y1,
                    y1 = 1f - b.x2,
                    x2 = b.y2,
                    y2 = 1f - b.x1,
                ).normalized()
                DetectorOrientationAttempt.CCW90 -> NormalizedFishBox(
                    x1 = 1f - b.y2,
                    y1 = b.x1,
                    x2 = 1f - b.y1,
                    y2 = b.x2,
                ).normalized()
            }
        }

        internal fun shouldRetryAfter(assessment: FishInputAssessment): Boolean =
            assessment.status == FishInputStatus.NO_FISH

        internal fun attemptsForOriginalAssessment(assessment: FishInputAssessment): List<DetectorOrientationAttempt> =
            if (shouldRetryAfter(assessment)) ORIENTATION_ATTEMPTS else listOf(DetectorOrientationAttempt.ORIGINAL)

        internal fun selectRecoveredAssessment(
            candidates: List<DetectorAssessmentCandidate>,
        ): DetectorAssessmentCandidate? = candidates
            .filter { it.assessment.status != FishInputStatus.NO_FISH }
            .sortedWith(
                compareByDescending<DetectorAssessmentCandidate> { assessmentPriority(it.assessment) }
                    .thenByDescending { assessmentRankScore(it.assessment) }
                    .thenBy { it.orientation.ordinal },
            )
            .firstOrNull()

        internal fun selectionReasonFor(assessment: FishInputAssessment): String = when {
            assessment.isClassifierEligible && assessment.qualityLevel == FishQualityLevel.GOOD ->
                "GOOD_HIGHEST_RANK_SCORE"
            assessment.isClassifierEligible && assessment.qualityLevel == FishQualityLevel.WARNING ->
                "WARNING_HIGHEST_RANK_SCORE"
            assessment.primary != null -> "FISH_PRESENT_HIGHEST_RANK_SCORE"
            else -> "NO_FISH_AFTER_BOUNDED_RETRIES"
        }

        private fun assessmentPriority(assessment: FishInputAssessment): Int = when {
            assessment.isClassifierEligible && assessment.qualityLevel == FishQualityLevel.GOOD -> 4
            assessment.isClassifierEligible && assessment.qualityLevel == FishQualityLevel.WARNING -> 3
            assessment.primary != null -> 2
            else -> 0
        }

        private fun assessmentRankScore(assessment: FishInputAssessment): Float =
            assessment.primary?.let { FishDetectionQualityGate.rankScore(it) } ?: 0f

        internal fun nms(detections: List<FishDetection>, iouThreshold: Float): List<FishDetection> {
            val kept = mutableListOf<FishDetection>()
            detections.sortedByDescending { it.confidence }.forEach { candidate ->
                if (kept.all { iou(candidate.box, it.box) <= iouThreshold }) kept += candidate
            }
            return kept
        }

        internal fun iou(left: NormalizedFishBox, right: NormalizedFishBox): Float {
            val a = left.normalized()
            val b = right.normalized()
            val overlapX = max(0f, min(a.x2, b.x2) - max(a.x1, b.x1))
            val overlapY = max(0f, min(a.y2, b.y2) - max(a.y1, b.y1))
            val overlap = overlapX * overlapY
            val union = a.areaRatio + b.areaRatio - overlap
            return if (union > 0f) overlap / union else 0f
        }

        private fun materializeRows(value: Any): Array<FloatArray> {
            val batch = value as? Array<*> ?: error("DET_FISH_v0.1 输出维度异常")
            require(batch.size == 1) { "DET_FISH_v0.1 batch size 必须为 1" }
            val rows = batch[0] as? Array<*> ?: error("DET_FISH_v0.1 输出 rows 异常")
            return Array(rows.size) { index ->
                rows[index] as? FloatArray ?: error("DET_FISH_v0.1 row[$index] 不是 FloatArray")
            }
        }

        private fun packRgb(red: Int, green: Int, blue: Int): Int =
            (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

        private fun pillowClip(accumulator: Int): Int =
            (accumulator shr PILLOW_PRECISION_BITS).coerceIn(0, 255)

        private fun ByteArray.sha256(): String =
            MessageDigest.getInstance("SHA-256").digest(this).joinToString("") { "%02x".format(it) }

        private fun closeEnough(left: Float, right: Float): Boolean = kotlin.math.abs(left - right) <= 1e-6f
    }
}
