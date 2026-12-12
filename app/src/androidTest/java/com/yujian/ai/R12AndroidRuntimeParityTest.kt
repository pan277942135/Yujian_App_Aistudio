package com.yujian.ai

import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ai.FishDetectionQualityGate
import com.yujian.ai.ai.FishDetectorEngine
import com.yujian.ai.ai.FishRecognitionEngine
import com.yujian.ai.ai.FishRecognitionPipeline
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.R12RuntimeParityCapture
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.media.RecognitionImageStore
import com.yujian.ai.model.SelectedImage
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Executes only the shipping Android Detector → Crop → Classifier path on a controlled licensed fixture. */
class R12AndroidRuntimeParityTest {
    private data class CapturedTensor(
        val name: String,
        val shape: IntArray,
        val values: FloatArray,
    )

    @Test
    fun productionPipelineExportsSamePhotoTensorEvidence() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val testContext = instrumentation.context
        // `adb shell am instrument -e` places values in the arguments Bundle as
        // strings, so Bundle.getBoolean silently returns its default here.
        val includeIosReference = InstrumentationRegistry.getArguments()
            .getString("include_ios_reference")
            ?.toBooleanStrictOrNull() == true
        val iosReference = if (includeIosReference) {
            loadIosReference(testContext)
        } else {
            null
        }
        val photoBytes = testContext.assets.open(SOURCE_ASSET).use { it.readBytes() }
        assertEquals(SOURCE_SHA256, photoBytes.sha256())

        val selectedImage = runBlocking {
            RecognitionImageStore.normalizeAsset(testContext, targetContext, SOURCE_ASSET)
        }
        val bitmap = selectedImage.bitmap
        val captures = CopyOnWriteArrayList<CapturedTensor>()
        val attemptId = UUID.randomUUID().toString().lowercase()
        val sessionId = "r12-runtime-parity-$attemptId"
        val identity = RecognitionModelIdentity(
            sessionId = sessionId,
            attemptId = attemptId,
            imageId = selectedImage.imageId,
            photoSha256 = selectedImage.photoSha256,
            photoIdentity = requireNotNull(selectedImage.photoIdentity),
        )
        val pipeline = FishRecognitionPipeline(targetContext)
        var result: com.yujian.ai.ai.ProductionRecognitionResult? = null
        var crossRuntime = CrossRuntimeCapture(
            files = emptyMap(),
            manifest = JSONObject().put("status", "IOS_REFERENCE_NOT_INCLUDED"),
        )
        var crossRuntimeFailure: Throwable? = null
        try {
            R12RuntimeParityCapture.installObserver { name, shape, values ->
                captures += CapturedTensor(name, shape, values)
            }
            result = runBlocking {
                pipeline.recognize(
                    bitmap = bitmap,
                    onProgress = {},
                    modelIdentity = identity,
                )
            }
            if (iosReference != null) {
                try {
                    crossRuntime = runSameTensorParity(targetContext, testContext, iosReference)
                    assertEquals(
                        "E02 must bind Android preprocessing to the iOS Canonical RGB8 input",
                        "IOS_CANONICAL_RGB8",
                        crossRuntime.manifest.optString("detector_input_source"),
                    )
                    assertTrue(
                        "E02 must export the Android detector tensor computed from iOS Canonical RGB8",
                        crossRuntime.files.containsKey("android-detector-input-from-ios-canonical.f32le"),
                    )
                    assertEquals(
                        "E06 must bind Android preprocessing to the iOS classifier-crop RGB8 input",
                        "IOS_CLASSIFIER_CROP_RGB8",
                        crossRuntime.manifest.optString("classifier_input_source"),
                    )
                    assertTrue(
                        "E06 must export the Android classifier tensor computed from iOS crop RGB8",
                        crossRuntime.files.containsKey("android-classifier-input-from-ios-crop.f32le"),
                    )
                } catch (error: Throwable) {
                    crossRuntimeFailure = error
                    crossRuntime = CrossRuntimeCapture(
                        files = emptyMap(),
                        manifest = JSONObject()
                            .put("status", "SAME_INPUT_ANDROID_RUNTIME_FAILED")
                            .put("failure_type", error.javaClass.simpleName),
                    )
                }
            }
            exportEvidence(
                targetContext = targetContext,
                instrumentation = instrumentation,
                selectedImage = selectedImage,
                bitmap = bitmap,
                result = result,
                captures = captures,
                attemptId = attemptId,
                iosReference = iosReference,
                crossRuntime = crossRuntime,
            )
        } finally {
            R12RuntimeParityCapture.installObserver(null)
            pipeline.close()
            if (!bitmap.isRecycled) bitmap.recycle()
        }

        val completed = requireNotNull(result)
        crossRuntimeFailure?.let { throw AssertionError("Same-tensor Android runtime execution failed", it) }
        assertTrue("frozen model must execute the production detector", completed.detectorRun.detections.isNotEmpty())
        assertTrue("controlled fish fixture must pass the production classifier gate", completed.ready)
        assertEquals("Detector Runtime must use the frozen production model", FishDetectorEngine.MODEL_VERSION, completed.detectorRun.modelVersion)
        assertEquals("Classifier Runtime must use the frozen production model", FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256, completed.prediction?.modelSha256)
        assertEquals("controlled fish fixture must pass the Android ready gate", "READY", completed.assessment.status.name)
        assertEquals("Android production crop must retain its frozen expansion ratio", 0.15f, FishDetectionQualityGate.CROP_EXPAND_RATIO, 0f)
        assertTrue("Detector input/output and classifier input/logits must all be captured", captures.map { it.name }.toSet().containsAll(
            setOf("detector-input", "detector-output", "classifier-input", "classifier-output"),
        ))
    }

    private fun exportEvidence(
        targetContext: android.content.Context,
        instrumentation: android.app.Instrumentation,
        selectedImage: SelectedImage,
        bitmap: Bitmap,
        result: com.yujian.ai.ai.ProductionRecognitionResult,
        captures: List<CapturedTensor>,
        attemptId: String,
        iosReference: JSONObject?,
        crossRuntime: CrossRuntimeCapture,
    ) {
        val evidenceDirectory = File(targetContext.filesDir, "r1-2-runtime-diagnostic/$attemptId")
        check(evidenceDirectory.mkdirs() || evidenceDirectory.isDirectory)
        val canonicalRgb = bitmap.toRgb8()
        File(evidenceDirectory, "canonical-rgb.rgb8").writeBytes(canonicalRgb)
        val canonicalMetadata = JSONObject()
            .put("filename", "canonical-rgb.rgb8")
            .put("width", bitmap.width)
            .put("height", bitmap.height)
            .put("pixel_format", "RGB8")
            .put("row_stride_bytes", bitmap.width * 3)
            .put("sha256", canonicalRgb.sha256())

        val tensorRecords = JSONArray()
        val tensorSequence = mutableMapOf<String, Int>()
        captures.forEachIndexed { index, capture ->
            val filename = "${capture.name}-$index.f32le"
            val raw = capture.values.toLittleEndianBytes()
            File(evidenceDirectory, filename).writeBytes(raw)
            val detectorAttempt = if (capture.name == "detector-input" || capture.name == "detector-output") {
                val sequence = tensorSequence.getOrDefault(capture.name, 0)
                tensorSequence[capture.name] = sequence + 1
                result.detectorRun.attemptTrace.getOrNull(sequence)?.orientationAttempt
            } else {
                null
            }
            tensorRecords.put(
                JSONObject()
                    .put("name", capture.name)
                    .put("sequence", index)
                    .put("filename", filename)
                    .put("shape", JSONArray(capture.shape.toList()))
                    .put("dtype", "float32")
                    .put("byte_order", "little")
                    .put("byte_count", raw.size)
                    .put("sha256", raw.sha256())
                    .put("finite_values", capture.values.all(Float::isFinite))
                    .put("orientation_attempt", detectorAttempt ?: JSONObject.NULL),
            )
        }

        val crossRuntimeFileRecords = JSONObject()
        crossRuntime.files.forEach { (filename, bytes) ->
            File(evidenceDirectory, filename).writeBytes(bytes)
            crossRuntimeFileRecords.put(
                filename,
                JSONObject().put("byte_count", bytes.size).put("sha256", bytes.sha256()),
            )
        }

        val cropPixels = result.cropPixels
        val cropMetadata = if (cropPixels != null && cropPixels.size == 4) {
            val crop = Bitmap.createBitmap(
                bitmap,
                cropPixels[0],
                cropPixels[1],
                cropPixels[2] - cropPixels[0],
                cropPixels[3] - cropPixels[1],
            )
            try {
                val cropRgb = crop.toRgb8()
                File(evidenceDirectory, "classifier-crop-rgb.rgb8").writeBytes(cropRgb)
                JSONObject()
                    .put("filename", "classifier-crop-rgb.rgb8")
                    .put("width", crop.width)
                    .put("height", crop.height)
                    .put("pixel_format", "RGB8")
                    .put("row_stride_bytes", crop.width * 3)
                    .put("pixel_bounds_left_top_right_bottom", JSONArray(cropPixels.toList()))
                    .put("sha256", cropRgb.sha256())
            } finally {
                crop.recycle()
            }
        } else {
            JSONObject.NULL
        }

        val prediction = result.prediction
        val detections = JSONArray().apply {
            result.detectorRun.detections.forEach { detection ->
                put(
                    JSONObject()
                        .put("confidence", detection.confidence.toDouble())
                        .put("class_name", detection.className)
                        .put("bbox_xyxy_normalized_top_left", JSONArray(listOf(
                            detection.box.x1.toDouble(), detection.box.y1.toDouble(),
                            detection.box.x2.toDouble(), detection.box.y2.toDouble(),
                        )))
                        .put("area_ratio", detection.areaRatio.toDouble()),
                )
            }
        }
        val topK = JSONArray().apply {
            prediction?.candidates?.take(3)?.forEach { candidate ->
                put(
                    JSONObject()
                        .put("class_index", candidate.classIndex)
                        .put("species_key", candidate.speciesKey)
                        .put("display_name", candidate.speciesName)
                        .put("probability", candidate.confidence.toDouble()),
                )
            }
        }
        val attempts = JSONArray().apply {
            result.detectorRun.attemptTrace.forEach { attempt ->
                put(
                    JSONObject()
                        .put("orientation", attempt.orientationAttempt)
                        .put("detection_count", attempt.detectionCount)
                        .put("top_confidence", attempt.topConfidence?.toDouble() ?: JSONObject.NULL)
                        .put("quality_status", attempt.qualityStatus)
                        .put("quality_level", attempt.qualityLevel),
                )
            }
        }
        val arguments = InstrumentationRegistry.getArguments()
        val manifest = JSONObject()
            .put("schema_version", 1)
            .put("evidence_type", "ANDROID_PRODUCTION_RUNTIME_DIAGNOSTIC_CANDIDATE")
            .put("status", if (result.ready) "ANDROID_REAL_RUNTIME_TENSORS_EXPORTED" else "CLASSIFIER_PIPELINE_NOT_READY")
            .put("product_android_main_sha", PRODUCT_ANDROID_MAIN_SHA)
            .put("product_android_runtime_source_sha", PRODUCT_ANDROID_RUNTIME_SOURCE_SHA)
            .put("diagnostic_source_sha", BuildConfig.SOURCE_REVISION)
            .put("workflow_source_sha", arguments.getString("source_sha") ?: JSONObject.NULL)
            .put("attempt_id", attemptId)
            .put("fixture_license", "CC-BY-3.0")
            .put("fixture_photo_sha256", SOURCE_SHA256)
            .put("original_photo_file_included", false)
            .put("user_photo_or_tensor_included", false)
            .put("controlled_fixture_pixels_included", true)
            .put("android_runtime", JSONObject()
                .put("api_level", Build.VERSION.SDK_INT)
                .put("release", Build.VERSION.RELEASE)
                .put("fingerprint", Build.FINGERPRINT)
                .put("device_model", Build.MODEL)
                .put("hardware", Build.HARDWARE)
                .put("supported_abis", JSONArray(Build.SUPPORTED_ABIS.toList()))
                .put("execution_providers", JSONArray(listOf("ONNX Runtime Android default CPU", "TensorFlow Lite CPU")))
                .put("execution_provider_configuration", JSONObject()
                    .put("onnxruntime_provider_selection", "DEFAULT_CPU_NO_PROVIDER_OVERRIDE")
                    .put("tflite_explicit_delegate", "NONE")
                    .put("tflite_delegate_policy", "INTERPRETER_OPTIONS_DEFAULT_CPU_PATH")))
            .put("source_image", JSONObject()
                .put("width", bitmap.width)
                .put("height", bitmap.height)
                .put("source_exif_orientation", selectedImage.sourceExifOrientation)
                .put("canonical_pixel_sha256", selectedImage.photoIdentity?.canonicalPixelSha256 ?: JSONObject.NULL)
                .put("canonical_rgb", canonicalMetadata))
            .put("models", JSONObject()
                .put("detector_model_version", result.detectorRun.modelVersion)
                .put("detector_sha256", result.detectorRun.onnxSha256)
                .put("detector_runtime", "onnxruntime-android ${FishDetectorEngine.ORT_RUNTIME_VERSION}")
                .put("classifier_model_version", prediction?.modelVersion ?: JSONObject.NULL)
                .put("classifier_sha256", prediction?.modelSha256 ?: JSONObject.NULL)
                .put("classifier_runtime", "org.tensorflow:tensorflow-lite:${FishRecognitionEngine.TFLITE_RUNTIME_VERSION}"))
            .put("detector", JSONObject()
                .put("selected_orientation", result.detectorRun.selectedAttempt)
                .put("selection_reason", result.detectorRun.selectionReason)
                .put("input_shape", JSONArray(result.detectorRun.inputTensorShape.toList()))
                .put("output_shape", JSONArray(result.detectorRun.outputTensorShape.toList()))
                .put("detections", detections)
                .put("attempts", attempts))
            .put("quality_gate", JSONObject()
                .put("status", result.assessment.status.name)
                .put("quality_level", result.assessment.qualityLevel.name)
                .put("reason", result.assessment.reason)
                .put("strong_detection_count", result.assessment.strongDetections.size)
                .put("weak_detection_count", result.assessment.weakDetections.size)
                .put("classifier_eligible", result.assessment.isClassifierEligible))
            .put("classifier", JSONObject()
                .put("crop_pixels_left_top_right_bottom", cropPixels?.toList()?.let(::JSONArray) ?: JSONObject.NULL)
                .put("crop_rgb", cropMetadata)
                .put("input_receipt_sha256", prediction?.classifierInputReceipt?.contentHash ?: JSONObject.NULL)
                .put("output_receipt_sha256", prediction?.classifierOutputReceipt?.contentHash ?: JSONObject.NULL)
                .put("top_k", topK))
            .put("ios_reference", iosReference?.let { reference ->
                JSONObject()
                    .put("source_sha", reference.getString("source_sha"))
                    .put("photo_sha256", reference.getString("photo_sha256"))
                    .put("detector_model_sha256", reference.getString("detector_model_sha256"))
                    .put("classifier_model_sha256", reference.getString("classifier_model_sha256"))
                    .put("runtime_version", reference.getString("runtime_version"))
            } ?: JSONObject.NULL)
            .put("cross_runtime", crossRuntime.manifest.put("files", crossRuntimeFileRecords))
            .put("tensors", tensorRecords)
        val manifestFile = File(evidenceDirectory, "manifest.json")
        manifestFile.writeText(manifest.toString(2))
    }

    private data class CrossRuntimeCapture(
        val files: Map<String, ByteArray>,
        val manifest: JSONObject,
    )

    private fun loadIosReference(context: android.content.Context): JSONObject {
        val manifest = context.assets.open("$IOS_REFERENCE_DIRECTORY/reference-manifest.json").use {
            JSONObject(it.readBytes().toString(Charsets.UTF_8))
        }
        assertEquals("IOS_MODEL_REFERENCE", manifest.getString("evidence_type"))
        assertEquals(IOS_REFERENCE_SOURCE_SHA, manifest.getString("source_sha"))
        assertEquals(SOURCE_SHA256, manifest.getString("photo_sha256"))
        assertEquals(FROZEN_DETECTOR_SHA256, manifest.getString("detector_model_sha256"))
        assertEquals(FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256, manifest.getString("classifier_model_sha256"))
        assertEquals(listOf(1, 3, 416, 416), manifest.getJSONArray("detector_input_shape").toIntList())
        assertEquals(listOf(1, 3549, 6), manifest.getJSONArray("detector_output_shape").toIntList())
        assertEquals(listOf(1, 3, 224, 224), manifest.getJSONArray("classifier_input_shape").toIntList())
        assertEquals(listOf(1, 15), manifest.getJSONArray("classifier_output_shape").toIntList())
        return manifest
    }

    private fun runSameTensorParity(
        targetContext: android.content.Context,
        testContext: android.content.Context,
        reference: JSONObject,
    ): CrossRuntimeCapture {
        fun readReference(name: String): ByteArray =
            testContext.assets.open("$IOS_REFERENCE_DIRECTORY/$name").use { it.readBytes() }.also { bytes ->
                val fileRecord = reference.getJSONObject("files").getJSONObject(name)
                require(bytes.size == fileRecord.getInt("byte_count") && bytes.sha256() == fileRecord.getString("sha256")) {
                    "R12_IOS_REFERENCE_FILE_INTEGRITY_FAILED:$name"
                }
            }

        val detectorInput = readReference(reference.getString("detector_input_filename")).toFloatArrayLittleEndian()
        val detectorReferenceOutput = readReference(reference.getString("detector_output_filename")).toFloatArrayLittleEndian()
        val classifierInput = readReference(reference.getString("classifier_input_filename")).toFloatArrayLittleEndian()
        val classifierCrop = readReference(reference.getString("classifier_crop_rgb_filename"))
        val canonicalPixels = readReference(reference.getString("canonical_rgb_filename"))
        val sourceWidth = reference.getInt("source_width")
        val sourceHeight = reference.getInt("source_height")

        val detectorEngine = FishDetectorEngine(targetContext)
        val androidDetectorInputFromIosCanonical: FloatArray
        val androidDetectorOutput: FloatArray
        val androidDetectionsFromIosOutput: List<com.yujian.ai.ai.FishDetection>
        try {
            androidDetectorInputFromIosCanonical = detectorEngine.prepareR12ParityInputTensorFromRgb(
                width = sourceWidth,
                height = sourceHeight,
                rgbBytes = canonicalPixels,
                orientation = reference.getString("detector_selected_orientation"),
            )
            androidDetectorOutput = detectorEngine.runR12ParityInputTensor(detectorInput)
            val scale = minOf(416f / sourceWidth, 416f / sourceHeight)
            androidDetectionsFromIosOutput = detectorEngine.decodeR12ParityOutputTensor(
                values = detectorReferenceOutput,
                sourceWidth = sourceWidth,
                sourceHeight = sourceHeight,
                inputScale = scale,
            )
        } finally {
            detectorEngine.close()
        }

        val classifierEngine = FishRecognitionEngine(targetContext)
        val androidClassifierInput: FloatArray
        val androidClassifierOutput: FloatArray
        try {
            androidClassifierInput = classifierEngine.prepareR12ParityTensorFromRgb(
                width = reference.getInt("classifier_crop_width"),
                height = reference.getInt("classifier_crop_height"),
                rgbBytes = classifierCrop,
            )
            androidClassifierOutput = classifierEngine.runR12ParityInputTensor(classifierInput)
        } finally {
            classifierEngine.close()
        }

        val cropBoxValues = reference.getJSONArray("classifier_crop_bbox_xyxy_normalized_top_left").toFloatList()
        require(cropBoxValues.size == 4)
        val cropBounds = FishDetectionQualityGate.cropBoxPixels(
            NormalizedFishBox(
                x1 = cropBoxValues[0],
                y1 = cropBoxValues[1],
                x2 = cropBoxValues[2],
                y2 = cropBoxValues[3],
            ),
            sourceWidth,
            sourceHeight,
        )
        val canonicalBitmap = Bitmap.createBitmap(sourceWidth, sourceHeight, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(sourceWidth * sourceHeight) { index ->
            val offset = index * 3
            Color.rgb(
                canonicalPixels[offset].toInt() and 0xFF,
                canonicalPixels[offset + 1].toInt() and 0xFF,
                canonicalPixels[offset + 2].toInt() and 0xFF,
            )
        }
        canonicalBitmap.setPixels(pixels, 0, sourceWidth, 0, 0, sourceWidth, sourceHeight)
        val iosCanonicalCrop = try {
            Bitmap.createBitmap(
                canonicalBitmap,
                cropBounds[0],
                cropBounds[1],
                cropBounds[2] - cropBounds[0],
                cropBounds[3] - cropBounds[1],
            ).let { crop ->
                try { crop.toRgb8() } finally { crop.recycle() }
            }
        } finally {
            canonicalBitmap.recycle()
        }

        val outputFiles = linkedMapOf(
            "android-detector-input-from-ios-canonical.f32le" to androidDetectorInputFromIosCanonical.toLittleEndianBytes(),
            "android-detector-output-from-ios-input.f32le" to androidDetectorOutput.toLittleEndianBytes(),
            "android-classifier-output-from-ios-input.f32le" to androidClassifierOutput.toLittleEndianBytes(),
            "android-classifier-input-from-ios-crop.f32le" to androidClassifierInput.toLittleEndianBytes(),
            "android-crop-from-ios-canonical.rgb8" to iosCanonicalCrop,
        )
        val detectionsJson = JSONArray().apply {
            androidDetectionsFromIosOutput.forEach { detection ->
                put(JSONObject()
                    .put("confidence", detection.confidence.toDouble())
                    .put("bbox_xyxy_normalized_top_left", JSONArray(listOf(
                        detection.box.x1.toDouble(), detection.box.y1.toDouble(),
                        detection.box.x2.toDouble(), detection.box.y2.toDouble(),
                    )))
                    .put("area_ratio", detection.areaRatio.toDouble()))
            }
        }
        outputFiles["android-decoded-ios-detector-output.json"] = JSONObject()
            .put("postprocess_version", FishDetectorEngine.DETECTOR_POSTPROCESS_VERSION)
            .put("detections", detectionsJson)
            .toString(2)
            .toByteArray(Charsets.UTF_8)
        val crossManifest = JSONObject()
            .put("status", "SAME_INPUT_ANDROID_RUNTIME_EXECUTED")
            .put("ios_source_sha", reference.getString("source_sha"))
            .put("detector_input_source", "IOS_CANONICAL_RGB8")
            .put("detector_preprocess_orientation", reference.getString("detector_selected_orientation"))
            .put("detector_runtime", "onnxruntime-android ${FishDetectorEngine.ORT_RUNTIME_VERSION}")
            .put("classifier_runtime", "org.tensorflow:tensorflow-lite:${FishRecognitionEngine.TFLITE_RUNTIME_VERSION}")
            .put("classifier_input_source", "IOS_CLASSIFIER_CROP_RGB8")
            .put("detector_input_sha256", readReference(reference.getString("detector_input_filename")).sha256())
            .put("detector_input_from_ios_canonical_file", "android-detector-input-from-ios-canonical.f32le")
            .put("classifier_input_crop_sha256", classifierCrop.sha256())
            .put("classifier_input_from_ios_crop_file", "android-classifier-input-from-ios-crop.f32le")
            .put("classifier_input_sha256", readReference(reference.getString("classifier_input_filename")).sha256())
            .put("detector_output_from_ios_input_file", "android-detector-output-from-ios-input.f32le")
            .put("classifier_output_from_ios_input_file", "android-classifier-output-from-ios-input.f32le")
            .put("crop_from_ios_canonical_file", "android-crop-from-ios-canonical.rgb8")
            .put("postprocess_from_ios_detector_output_file", "android-decoded-ios-detector-output.json")
            .put("crop_pixel_bounds_left_top_right_bottom", JSONArray(cropBounds.toList()))
            .put("postprocess_version", FishDetectorEngine.DETECTOR_POSTPROCESS_VERSION)
            .put("detector_detections_from_ios_raw_output", detectionsJson)
        return CrossRuntimeCapture(outputFiles, crossManifest)
    }

    private fun JSONArray.toIntList(): List<Int> = (0 until length()).map { getInt(it) }

    private fun JSONArray.toFloatList(): List<Float> = (0 until length()).map { getDouble(it).toFloat() }

    private fun ByteArray.toFloatArrayLittleEndian(): FloatArray {
        require(size % Float.SIZE_BYTES == 0)
        val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        return FloatArray(buffer.remaining()).also(buffer::get)
    }

    private fun Bitmap.toRgb8(): ByteArray {
        val argb = IntArray(width * height)
        getPixels(argb, 0, width, 0, 0, width, height)
        val output = ByteArray(argb.size * 3)
        var cursor = 0
        argb.forEach { pixel ->
            output[cursor++] = (pixel shr 16 and 0xFF).toByte()
            output[cursor++] = (pixel shr 8 and 0xFF).toByte()
            output[cursor++] = (pixel and 0xFF).toByte()
        }
        return output
    }

    private fun FloatArray.toLittleEndianBytes(): ByteArray {
        val output = ByteBuffer.allocate(size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        forEach { output.putFloat(it) }
        return output.array()
    }

    private fun ByteArray.sha256(): String = MessageDigest.getInstance("SHA-256")
        .digest(this).joinToString("") { "%02x".format(it) }

    private companion object {
        const val SOURCE_ASSET = "yellow_catfish_cc_by_3_0.jpg"
        const val SOURCE_SHA256 = "9e8d67756076cd28d7c5ca76594aae75ee311cb6f2ff0965af554d2633afa3ee"
        const val PRODUCT_ANDROID_MAIN_SHA = "4250c595bd4668c5cc78a9c812754a23306990a4"
        const val PRODUCT_ANDROID_RUNTIME_SOURCE_SHA = "e8b05e5bf2bd95bdae74bba3d816eb68aefeaf0c"
        const val FROZEN_DETECTOR_SHA256 = "98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1"
        const val IOS_REFERENCE_SOURCE_SHA = "09c0f7104d550739defcaa451158d3fb5312ab30"
        const val IOS_REFERENCE_DIRECTORY = "r1-2-ios-reference"
    }
}
