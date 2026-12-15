package com.yujian.ai.magictouch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import androidx.exifinterface.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yujian.ai.ai.subject.segmentation.AndroidBitmapSegmentationInput
import com.yujian.ai.ai.subject.segmentation.FishSegmentationEngine
import com.yujian.ai.ai.subject.segmentation.FishSegmentationRuntimeFactory
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineDiagnostics
import com.yujian.ai.ai.subject.segmentation.SegmentationEngineState
import com.yujian.ai.ai.subject.segmentation.SegmentationInputMetadata
import com.yujian.ai.ai.subject.segmentation.SegmentationPhaseTimings
import com.yujian.ai.ai.subject.segmentation.SegmentationPoint
import com.yujian.ai.ai.subject.segmentation.SegmentationPromptSource
import com.yujian.ai.ai.subject.segmentation.SegmentationPromptStroke
import com.yujian.ai.ai.subject.segmentation.SegmentationRequest
import com.yujian.ai.ai.subject.segmentation.SegmentationRequestIdentity
import com.yujian.ai.ai.subject.segmentation.SegmentationStrokeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.yujian.ai.BuildConfig
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class MagicTouchRound02RealRuntimeTest {
    @Test
    fun missingModelInitializationFailsCleanlyAndCanBeReleasedTwice() = runBlocking {
        assertTrue("This test must run on API28+", Build.VERSION.SDK_INT >= 28)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val testContext = instrumentation.context
        val targetContext = instrumentation.targetContext
        assertNotEquals("Use the instrumentation APK context to exercise a missing model asset", targetContext.packageName, testContext.packageName)

        val engine = FishSegmentationRuntimeFactory(apiLevel = Build.VERSION.SDK_INT)
            .createMagicTouchValidationEngine(testContext)
        val firstFailure = runCatching { engine.initialize() }.exceptionOrNull()
        assertNotNull("Initialization must fail when the pinned model asset is absent", firstFailure)
        assertEquals(SegmentationEngineState.FAILED, engine.state)
        assertNotNull(engine.diagnosticsSnapshot().lastError)
        assertTrue("A FAILED engine cannot be initialized a second time", runCatching { engine.initialize() }.isFailure)

        engine.release()
        engine.release()
        assertEquals(SegmentationEngineState.RELEASED, engine.state)
        assertEquals(0, engine.diagnosticsSnapshot().resources.runtimeInstancesCreated)
        assertEquals(0, engine.diagnosticsSnapshot().resources.runtimeInstancesReleased)
        assertEquals(0, engine.diagnosticsSnapshot().resources.activeNativeCalls)
    }

    @Test
    fun realModelSegmentsDifferentPhotosAndReleasesNativeResources() = runBlocking {
        assertTrue("MagicTouch is supported only on API28+", Build.VERSION.SDK_INT >= 28)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val targetContext = instrumentation.targetContext
        val testContext = instrumentation.context
        val evidenceRoot = File(targetContext.getExternalFilesDir(null), "magictouch-round02")
        evidenceRoot.deleteRecursively()
        evidenceRoot.mkdirs()

        val photoA = loadTestAsset(testContext, "fish-portrait", "performance/fishmask-demo/preset_fish.jpg", fishPortraitPrompt())
        val photoB = loadTestAsset(testContext, "yellow-catfish-portrait", "performance/fishmask-demo/preset_catfish.jpg", catfishPortraitPrompt())
        val landscape = loadTargetAsset(targetContext, "landscape-fish", "test_catches/test_fish_02_yellow_catfish.jpg", landscapePrompt())
        val exifRotated = addExifRotation(targetContext, landscape)
        val fixtures = listOf(photoA, photoB, landscape, exifRotated)
        val engine = FishSegmentationRuntimeFactory(apiLevel = Build.VERSION.SDK_INT)
            .createMagicTouchValidationEngine(targetContext)

        var initialized = false
        val maskRecords = JSONArray()
        val memorySamples = JSONArray()
        val inferenceTimings = JSONArray()
        var memorySlopeBytesPerRun = 0.0
        var memorySlopeR2 = 0.0
        var memoryDeltaBytes = 0L

        try {
            assertEquals(SegmentationEngineState.NOT_STARTED, engine.state)
            engine.initialize()
            initialized = true
            assertEquals(SegmentationEngineState.READY, engine.state)
            engine.initialize()
            assertEquals(1, engine.diagnosticsSnapshot().resources.runtimeInstancesCreated)

            val invalidMetadataRequest = SegmentationRequest(
                identity = SegmentationRequestIdentity("photo-invalid", "session-invalid", "attempt-invalid", 1, "invalid-dimensions"),
                input = AndroidBitmapSegmentationInput(
                    photoA.bitmap,
                    photoA.metadata.copy(inputWidth = photoA.metadata.inputWidth + 1),
                ),
                photoSha256 = photoA.sha256,
                promptStrokes = photoA.prompt,
            )
            assertTrue(
                "Invalid image metadata must be rejected before native inference",
                runCatching { engine.segment(invalidMetadataRequest) }.exceptionOrNull() is IllegalArgumentException,
            )
            val emptyPromptRequest = invalidMetadataRequest.copy(
                identity = SegmentationRequestIdentity("photo-invalid", "session-invalid", "attempt-empty-prompt", 1, "empty-prompt"),
                input = AndroidBitmapSegmentationInput(photoA.bitmap, photoA.metadata),
                promptStrokes = emptyList(),
            )
            assertTrue(
                "MagicTouch must reject empty prompts instead of fabricating a mask",
                runCatching { engine.segment(emptyPromptRequest) }.exceptionOrNull() is IllegalArgumentException,
            )

            val concurrentResults = listOf(
                async(Dispatchers.IO) {
                    runRequest(engine, photoA, "session-photo-a", "attempt-photo-a-1", 1, "initial-photo-a")
                },
                async(Dispatchers.IO) {
                    runRequest(engine, photoB, "session-photo-b", "attempt-photo-b-1", 1, "initial-photo-b")
                },
            ).awaitAll()
            assertEquals(2, concurrentResults.size)
            assertNotEquals(concurrentResults[0].mask.statistics.sha256, concurrentResults[1].mask.statistics.sha256)
            concurrentResults.forEachIndexed { index, result ->
                val photo = if (index == 0) photoA else photoB
                maskRecords.put(saveResultEvidence(evidenceRoot, photo, result, "real-concurrent-session"))
                inferenceTimings.put(result.timings.toJson(result.identity.requestId))
                result.close()
            }
            assertTrue(concurrentResults.all { it.mask.isClosed })
            assertFalse("Engine must not recycle caller Bitmaps", photoA.bitmap.isRecycled || photoB.bitmap.isRecycled)

            val landscapeResult = runRequest(
                engine,
                landscape,
                session = "session-landscape",
                attempt = "attempt-landscape-1",
                generation = 1,
                requestId = "initial-landscape",
            )
            maskRecords.put(saveResultEvidence(evidenceRoot, landscape, landscapeResult, "real-landscape"))
            inferenceTimings.put(landscapeResult.timings.toJson(landscapeResult.identity.requestId))
            landscapeResult.close()
            assertFalse("Engine must preserve caller Bitmap ownership", landscape.bitmap.isRecycled)

            val exifResult = runRequest(
                engine,
                exifRotated,
                session = "session-exif-rotated",
                attempt = "attempt-exif-rotated-1",
                generation = 1,
                requestId = "exif-orientation-6",
            )
            assertEquals(ExifInterface.ORIENTATION_ROTATE_90, exifRotated.metadata.exifOrientation)
            assertEquals(exifRotated.bitmap.width, exifResult.mask.width)
            assertEquals(exifRotated.bitmap.height, exifResult.mask.height)
            maskRecords.put(saveResultEvidence(evidenceRoot, exifRotated, exifResult, "real-exif-orientation-6"))
            inferenceTimings.put(exifResult.timings.toJson(exifResult.identity.requestId))
            exifResult.close()

            val memoryBaseline = sampleMemory("post-warmup-baseline", 0)
            memorySamples.put(memoryBaseline)
            val memoryRunNativeBytes = ArrayList<Long>(20)
            repeat(20) { index ->
                val startedNs = SystemClock.elapsedRealtimeNanos()
                val result = runRequest(
                    engine,
                    photoA,
                    session = "session-memory-loop",
                    attempt = "attempt-memory-$index",
                    generation = 1,
                    requestId = "memory-loop-$index",
                    timeoutMs = 90_000L,
                )
                val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startedNs) / 1_000_000L).coerceAtLeast(0L)
                result.mask.statistics.foregroundPixelCountAtPointFive.let { foreground ->
                    assertTrue("20-run mask $index should contain foreground", foreground > 0)
                }
                inferenceTimings.put(result.timings.toJson(result.identity.requestId).put("wall_total_ms", elapsedMs))
                result.close()
                Runtime.getRuntime().gc()
                System.runFinalization()
                delay(40L)
                val sample = sampleMemory("repeated-real-inference", index + 1)
                memorySamples.put(sample)
                memoryRunNativeBytes += sample.getLong("native_heap_allocated_bytes")
            }
            val regression = linearRegression(memoryRunNativeBytes)
            memorySlopeBytesPerRun = regression.first
            memorySlopeR2 = regression.second
            memoryDeltaBytes = memoryRunNativeBytes.last() - memoryRunNativeBytes.first()
            assertTrue(
                "Native Heap shows sustained linear growth: slope=${memorySlopeBytesPerRun.toLong()} B/run r2=$memorySlopeR2",
                memorySlopeBytesPerRun <= 512.0 * 1024.0 || memorySlopeR2 < 0.80,
            )
            assertTrue("Native Heap failed to return to a stable plateau: delta=$memoryDeltaBytes", memoryDeltaBytes <= 32L * 1024L * 1024L)

            assertTrue("Timed out work must not publish a late Mask", runTimedOutInference(engine, photoA))

            val cancellation = runCancelledInference(engine, exifRotated)
            assertTrue("Cancelled attempt must be counted", engine.diagnosticsSnapshot().cancelledRequests > 0)
            assertTrue("Cancelled attempt must not return a result", cancellation)

            val staleGeneration = runStaleGenerationRace(engine, landscape, photoB)
            assertTrue("Older generation result must be discarded", staleGeneration)
            assertTrue(engine.diagnosticsSnapshot().staleResultsDropped > 0)

            val postCancelResult = runRequest(
                engine,
                photoB,
                session = "session-cancel",
                attempt = "attempt-cancel-retry",
                generation = 2,
                requestId = "after-cancel-recovery",
            )
            assertTrue(postCancelResult.mask.statistics.foregroundPixelCountAtPointFive > 0)
            postCancelResult.close()

            assertTrue("Releasing during real native inference must discard the in-flight result", runReleaseDuringInference(engine, photoA))
        } finally {
            runCatching { engine.release() }
            fixtures.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
        }

        assertEquals(SegmentationEngineState.RELEASED, engine.state)
        assertEquals(SegmentationEngineState.RELEASED, engine.diagnosticsSnapshot().state)
        runCatching { engine.release() }.getOrThrow()
        val finalDiagnostics = engine.diagnosticsSnapshot()
        assertEquals(0, finalDiagnostics.resources.activeNativeCalls)
        assertEquals(finalDiagnostics.resources.runtimeInstancesCreated, finalDiagnostics.resources.runtimeInstancesReleased)
        assertEquals(finalDiagnostics.resources.internalBitmapsCreated, finalDiagnostics.resources.internalBitmapsReleased)
        assertEquals(finalDiagnostics.resources.inputMpImagesCreated, finalDiagnostics.resources.inputMpImagesReleased)
        assertEquals(finalDiagnostics.resources.maskMpImagesCreated, finalDiagnostics.resources.maskMpImagesReleased)
        assertEquals(finalDiagnostics.resources.maskBuffersCreated, finalDiagnostics.resources.maskBuffersReleased)

        val report = JSONObject()
            .put("source_sha", BuildConfig.SOURCE_REVISION)
            .put("api_level", Build.VERSION.SDK_INT)
            .put("runtime_initialized", initialized)
            .put("model_sha256", "38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03")
            .put("test_only_prompt", true)
            .put("photo_results", maskRecords)
            .put("inference_timings", inferenceTimings)
            .put("repeated_real_inference_count", 20)
            .put("native_memory_samples", memorySamples)
            .put("native_memory_slope_bytes_per_run", memorySlopeBytesPerRun)
            .put("native_memory_slope_r2", memorySlopeR2)
            .put("native_memory_first_to_last_delta_bytes", memoryDeltaBytes)
            .put("diagnostics", finalDiagnostics.toJson())
            .put("resource_release_pass", true)
            .put("result", "PASS_REAL_API28_RUNTIME")
        File(evidenceRoot, "round02-runtime-report.json").writeText(report.toString(2))
        println("MAGICTOUCH_ROUND02_EVIDENCE_DIR=${evidenceRoot.absolutePath}")
        println("MAGICTOUCH_ROUND02_REPORT=${report.toString()}")
    }

    private suspend fun runRequest(
        engine: FishSegmentationEngine,
        photo: PhotoFixture,
        session: String,
        attempt: String,
        generation: Long,
        requestId: String,
        timeoutMs: Long = 60_000L,
    ) = engine.segment(
        SegmentationRequest(
            identity = SegmentationRequestIdentity(
                photoId = photo.id,
                sessionId = session,
                attemptId = attempt,
                generation = generation,
                requestId = requestId,
            ),
            input = AndroidBitmapSegmentationInput(photo.bitmap, photo.metadata),
            photoSha256 = photo.sha256,
            promptStrokes = photo.prompt,
            timeoutMs = timeoutMs,
        ),
    )

    private suspend fun runCancelledInference(engine: FishSegmentationEngine, photo: PhotoFixture): Boolean = coroutineScope {
        val session = "session-cancel"
        val attempt = "attempt-cancel"
        val request = async(Dispatchers.IO) {
            runRequest(engine, photo, session, attempt, 1, "cancel-during-real-inference", timeoutMs = 90_000L)
        }
        withTimeout(30_000L) {
            while (engine.diagnosticsSnapshot().events.none {
                    it.requestId == "cancel-during-real-inference" && it.event == "REAL_MODEL_SEGMENT_STARTED"
                }
            ) delay(5L)
        }
        delay(10L)
        assertTrue(engine.cancel(session, attempt))
        try {
            request.await().close()
            false
        } catch (_: CancellationException) {
            true
        }
    }

    private suspend fun runTimedOutInference(engine: FishSegmentationEngine, photo: PhotoFixture): Boolean {
        val error = runCatching {
            runRequest(
                engine,
                photo,
                session = "session-timeout",
                attempt = "attempt-timeout",
                generation = 1,
                requestId = "timeout-deadline",
                timeoutMs = 1L,
            ).also { it.close() }
        }.exceptionOrNull()
        return error is TimeoutCancellationException
    }

    private suspend fun runReleaseDuringInference(engine: FishSegmentationEngine, photo: PhotoFixture): Boolean = coroutineScope {
        val request = async(Dispatchers.IO) {
            runRequest(engine, photo, "session-release", "attempt-release", 1, "release-during-real-inference", timeoutMs = 90_000L)
        }
        withTimeout(30_000L) {
            while (engine.diagnosticsSnapshot().events.none {
                    it.requestId == "release-during-real-inference" && it.event == "REAL_MODEL_SEGMENT_STARTED"
                }
            ) delay(5L)
        }
        delay(10L)
        engine.release()
        try {
            request.await().close()
            false
        } catch (_: CancellationException) {
            true
        }
    }

    private suspend fun runStaleGenerationRace(
        engine: FishSegmentationEngine,
        oldPhoto: PhotoFixture,
        newPhoto: PhotoFixture,
    ): Boolean = coroutineScope {
        val oldRequest = async(Dispatchers.IO) {
            runRequest(engine, oldPhoto, "session-generation-race", "attempt-old", 1, "generation-old", 90_000L)
        }
        withTimeout(30_000L) {
            while (engine.diagnosticsSnapshot().events.none {
                    it.requestId == "generation-old" && it.event == "REAL_MODEL_SEGMENT_STARTED"
                }
            ) delay(5L)
        }
        val newRequest = async(Dispatchers.IO) {
            runRequest(engine, newPhoto, "session-generation-race", "attempt-new", 2, "generation-new", 90_000L)
        }
        val oldDiscarded = try {
            oldRequest.await().close()
            false
        } catch (_: CancellationException) {
            true
        }
        val latest = newRequest.await()
        assertEquals("generation-new", latest.identity.requestId)
        latest.close()
        oldDiscarded
    }

    private fun loadTestAsset(
        context: Context,
        id: String,
        path: String,
        prompt: List<SegmentationPromptStroke>,
    ): PhotoFixture = context.assets.open(path).use { input -> buildFixture(id, input.readBytes(), prompt) }

    private fun loadTargetAsset(
        context: Context,
        id: String,
        path: String,
        prompt: List<SegmentationPromptStroke>,
    ): PhotoFixture = context.assets.open(path).use { input -> buildFixture(id, input.readBytes(), prompt) }

    private fun buildFixture(id: String, bytes: ByteArray, prompt: List<SegmentationPromptStroke>): PhotoFixture {
        val startedNs = SystemClock.elapsedRealtimeNanos()
        val options = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)) { "PHOTO_DECODE_FAILED:$id" }
        val orientation = ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_UNDEFINED,
        )
        val originalWidth = options.outWidth.takeIf { it > 0 } ?: bitmap.width
        val originalHeight = options.outHeight.takeIf { it > 0 } ?: bitmap.height
        val elapsedMs = ((SystemClock.elapsedRealtimeNanos() - startedNs) / 1_000_000L).coerceAtLeast(0L)
        val metadata = SegmentationInputMetadata(
            originalWidth = originalWidth,
            originalHeight = originalHeight,
            exifOrientation = orientation.coerceIn(0, 8),
            inputWidth = bitmap.width,
            inputHeight = bitmap.height,
            scaleX = bitmap.width.toFloat() / originalWidth,
            scaleY = bitmap.height.toFloat() / originalHeight,
            pixelFormat = bitmap.config?.name ?: "UNKNOWN",
            normalizationMs = elapsedMs,
        )
        return PhotoFixture(id, bytes, bitmap, metadata, sha256(bytes), prompt)
    }

    private fun addExifRotation(context: Context, source: PhotoFixture): PhotoFixture {
        val temp = File(context.cacheDir, "magictouch-round02-exif-6.jpg")
        temp.writeBytes(source.bytes)
        ExifInterface(temp.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val bytes = temp.readBytes()
        temp.delete()
        return buildFixture("landscape-fish-exif-6", bytes, source.prompt)
    }

    private fun saveResultEvidence(root: File, photo: PhotoFixture, result: com.yujian.ai.ai.subject.segmentation.SegmentationResult, mode: String): JSONObject {
        assertEquals(photo.id, result.identity.photoId)
        assertEquals(photo.bitmap.width, result.mask.width)
        assertEquals(photo.bitmap.height, result.mask.height)
        assertTrue("Mask must have non-zero output", result.mask.statistics.nonZeroPixelCount > 0)
        assertTrue("Mask must contain visible foreground", result.mask.statistics.foregroundPixelCountAtPointFive > 0)
        val positivePromptConfidence = photo.prompt
            .filter { it.mode == SegmentationStrokeMode.POSITIVE }
            .flatMap { it.points }
            .maxOf { point ->
                val x = (point.x * (result.mask.width - 1)).roundToInt().coerceIn(0, result.mask.width - 1)
                val y = (point.y * (result.mask.height - 1)).roundToInt().coerceIn(0, result.mask.height - 1)
                result.mask.probabilityAt(y * result.mask.width + x)
            }
        assertTrue("Real Mask did not honor any positive test prompt: $positivePromptConfidence", positivePromptConfidence >= 0.5f)
        assertFalse("Caller Bitmap was recycled", photo.bitmap.isRecycled)

        val directory = File(root, photo.id)
        directory.mkdirs()
        File(directory, "input-original.jpg").writeBytes(photo.bytes)
        val values = result.mask.copyValues()
        val rawBytes = ByteBuffer.allocate(values.size * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            values.forEach(::putFloat)
        }.array()
        File(directory, "mask-values.f32le").writeBytes(rawBytes)
        writeMaskPng(File(directory, "mask-gray.png"), result.mask.width, result.mask.height, values)
        writeAlphaPng(File(directory, "mask-alpha.png"), result.mask.width, result.mask.height, values)
        writeOverlayPng(File(directory, "mask-overlay.png"), photo.bitmap, values)
        val promptJson = JSONArray()
        photo.prompt.forEach { stroke ->
            val points = JSONArray()
            stroke.points.forEach { point -> points.put(JSONArray().put(point.x).put(point.y)) }
            promptJson.put(
                JSONObject()
                    .put("mode", stroke.mode.name)
                    .put("source", stroke.source.name)
                    .put("completed", stroke.completed)
                    .put("points", points),
            )
        }
        return JSONObject()
            .put("photo_id", photo.id)
            .put("input_file", "${photo.id}/input-original.jpg")
            .put("input_sha256", photo.sha256)
            .put("original_width", photo.metadata.originalWidth)
            .put("original_height", photo.metadata.originalHeight)
            .put("input_width", photo.metadata.inputWidth)
            .put("input_height", photo.metadata.inputHeight)
            .put("exif_orientation", photo.metadata.exifOrientation)
            .put("scale_x", photo.metadata.scaleX)
            .put("scale_y", photo.metadata.scaleY)
            .put("pixel_format", photo.metadata.pixelFormat)
            .put("prompt_source", "TEST_ONLY")
            .put("prompt", promptJson)
            .put("session_id", result.identity.sessionId)
            .put("attempt_id", result.identity.attemptId)
            .put("generation", result.identity.generation)
            .put("request_id", result.identity.requestId)
            .put("mask_width", result.mask.width)
            .put("mask_height", result.mask.height)
            .put("mask_min", result.mask.statistics.minimum)
            .put("mask_max", result.mask.statistics.maximum)
            .put("mask_mean", result.mask.statistics.mean)
            .put("mask_non_zero_pixels", result.mask.statistics.nonZeroPixelCount)
            .put("mask_foreground_pixels_at_0_5", result.mask.statistics.foregroundPixelCountAtPointFive)
            .put("positive_prompt_max_confidence", positivePromptConfidence)
            .put("mask_sha256_float32_le", result.mask.statistics.sha256)
            .put("raw_mask_file", "${photo.id}/mask-values.f32le")
            .put("mask_gray_file", "${photo.id}/mask-gray.png")
            .put("mask_alpha_file", "${photo.id}/mask-alpha.png")
            .put("mask_overlay_file", "${photo.id}/mask-overlay.png")
            .put("engine", result.engine.name)
            .put("model_sha256", result.modelSha256)
            .put("input_mode", mode)
            .put("timings", result.timings.toJson(result.identity.requestId))
    }

    private fun writeMaskPng(file: File, width: Int, height: Int, values: FloatArray) {
        val pixels = IntArray(values.size) { index ->
            val level = (values[index].coerceIn(0f, 1f) * 255f).roundToInt()
            Color.rgb(level, level, level)
        }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun writeAlphaPng(file: File, width: Int, height: Int, values: FloatArray) {
        val pixels = IntArray(values.size) { index ->
            val alpha = (values[index].coerceIn(0f, 1f) * 255f).roundToInt()
            Color.argb(alpha, 255, 255, 255)
        }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun writeOverlayPng(file: File, source: Bitmap, values: FloatArray) {
        require(source.width * source.height == values.size)
        val sourcePixels = IntArray(values.size)
        source.getPixels(sourcePixels, 0, source.width, 0, 0, source.width, source.height)
        val overlay = IntArray(values.size) { index ->
            val base = sourcePixels[index]
            val amount = (values[index].coerceIn(0f, 1f) * 150f).roundToInt()
            val inverse = 255 - amount
            val red = (Color.red(base) * inverse + 0 * amount) / 255
            val green = (Color.green(base) * inverse + 255 * amount) / 255
            val blue = (Color.blue(base) * inverse + 255 * amount) / 255
            Color.rgb(red, green, blue)
        }
        Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.setPixels(overlay, 0, source.width, 0, 0, source.width, source.height)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }

    private fun sampleMemory(stage: String, index: Int): JSONObject {
        val info = Debug.MemoryInfo()
        Debug.getMemoryInfo(info)
        val runtime = Runtime.getRuntime()
        return JSONObject()
            .put("stage", stage)
            .put("index", index)
            .put("uptime_ms", SystemClock.elapsedRealtime())
            .put("java_heap_used_bytes", runtime.totalMemory() - runtime.freeMemory())
            .put("java_heap_max_bytes", runtime.maxMemory())
            .put("native_heap_allocated_bytes", Debug.getNativeHeapAllocatedSize())
            .put("native_heap_size_bytes", Debug.getNativeHeapSize())
            .put("native_heap_free_bytes", Debug.getNativeHeapFreeSize())
            .put("native_pss_kb", info.nativePss)
            .put("total_pss_kb", info.totalPss)
            .put("dalvik_pss_kb", info.dalvikPss)
    }

    private fun linearRegression(samples: List<Long>): Pair<Double, Double> {
        if (samples.size < 2) return 0.0 to 0.0
        val meanX = (samples.indices.sumOf { it.toDouble() }) / samples.size
        val meanY = samples.average()
        var covariance = 0.0
        var varianceX = 0.0
        var varianceY = 0.0
        samples.forEachIndexed { index, value ->
            val dx = index - meanX
            val dy = value - meanY
            covariance += dx * dy
            varianceX += dx * dx
            varianceY += dy * dy
        }
        val slope = if (varianceX == 0.0) 0.0 else covariance / varianceX
        val r2 = if (varianceY == 0.0) 0.0 else ((covariance * covariance) / (varianceX * varianceY)).coerceIn(0.0, 1.0)
        return slope to r2
    }

    private fun fishPortraitPrompt() = listOf(
        SegmentationPromptStroke(
            SegmentationStrokeMode.POSITIVE,
            listOf(point(0.30f, 0.52f), point(0.31f, 0.68f)),
            source = SegmentationPromptSource.TEST_ONLY,
        ),
        SegmentationPromptStroke(
            SegmentationStrokeMode.NEGATIVE,
            listOf(point(0.68f, 0.49f), point(0.08f, 0.10f)),
            source = SegmentationPromptSource.TEST_ONLY,
        ),
    )

    private fun catfishPortraitPrompt() = listOf(
        SegmentationPromptStroke(
            SegmentationStrokeMode.POSITIVE,
            listOf(point(0.50f, 0.65f), point(0.51f, 0.80f)),
            source = SegmentationPromptSource.TEST_ONLY,
        ),
        SegmentationPromptStroke(
            SegmentationStrokeMode.NEGATIVE,
            listOf(point(0.90f, 0.63f), point(0.08f, 0.10f)),
            source = SegmentationPromptSource.TEST_ONLY,
        ),
    )

    private fun landscapePrompt() = listOf(
        SegmentationPromptStroke(
            SegmentationStrokeMode.POSITIVE,
            listOf(point(0.48f, 0.48f), point(0.67f, 0.40f), point(0.31f, 0.56f)),
            source = SegmentationPromptSource.TEST_ONLY,
        ),
        SegmentationPromptStroke(
            SegmentationStrokeMode.NEGATIVE,
            listOf(point(0.04f, 0.04f), point(0.96f, 0.04f)),
            source = SegmentationPromptSource.TEST_ONLY,
        ),
    )

    private fun point(x: Float, y: Float) = SegmentationPoint(x, y)

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun SegmentationPhaseTimings.toJson(requestId: String) = JSONObject()
        .put("request_id", requestId)
        .put("runtime_initialize_ms", runtimeInitializeMs)
        .put("model_load_ms", modelLoadMs)
        .put("input_normalize_ms", inputNormalizeMs)
        .put("mp_image_build_ms", mpImageBuildMs)
        .put("set_image_ms", setImageMs)
        .put("segment_ms", segmentMs)
        .put("mask_extract_ms", maskExtractMs)
        .put("mask_validate_ms", maskValidateMs)
        .put("resource_release_ms", resourceReleaseMs)
        .put("total_ms", totalMs)

    private fun SegmentationEngineDiagnostics.toJson(): JSONObject {
        val resourcesJson = JSONObject()
            .put("runtime_instances_created", resources.runtimeInstancesCreated)
            .put("runtime_instances_released", resources.runtimeInstancesReleased)
            .put("internal_bitmaps_created", resources.internalBitmapsCreated)
            .put("internal_bitmaps_released", resources.internalBitmapsReleased)
            .put("input_mp_images_created", resources.inputMpImagesCreated)
            .put("input_mp_images_released", resources.inputMpImagesReleased)
            .put("mask_mp_images_created", resources.maskMpImagesCreated)
            .put("mask_mp_images_released", resources.maskMpImagesReleased)
            .put("mask_buffers_created", resources.maskBuffersCreated)
            .put("mask_buffers_released", resources.maskBuffersReleased)
            .put("active_native_calls", resources.activeNativeCalls)
        val eventJson = JSONArray()
        events.forEach { event ->
            eventJson.put(
                JSONObject()
                    .put("stage", event.stage)
                    .put("event", event.event)
                    .put("start_uptime_ns", event.startUptimeNs)
                    .put("end_uptime_ns", event.endUptimeNs)
                    .put("duration_ms", event.durationMs)
                    .put("request_id", event.requestId)
                    .put("detail", event.detail),
            )
        }
        return JSONObject()
            .put("state", state.name)
            .put("asset_verify_ms", assetVerifyMs)
            .put("model_load_ms", modelLoadMs)
            .put("runtime_initialize_ms", runtimeInitializeMs)
            .put("last_error", lastError)
            .put("stale_results_dropped", staleResultsDropped)
            .put("cancelled_requests", cancelledRequests)
            .put("resources", resourcesJson)
            .put("events", eventJson)
    }

    private data class PhotoFixture(
        val id: String,
        val bytes: ByteArray,
        val bitmap: Bitmap,
        val metadata: SegmentationInputMetadata,
        val sha256: String,
        val prompt: List<SegmentationPromptStroke>,
    )
}
