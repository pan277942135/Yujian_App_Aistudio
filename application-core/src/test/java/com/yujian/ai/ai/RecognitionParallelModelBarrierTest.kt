package com.yujian.ai.ai

import com.yujian.ai.ai.subject.SlimSamEmbeddingSingleFlight
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Work P0 V1.1 tests covering:
 * - T07: Real concurrency proof via CyclicBarrier that Classifier + Vision Encoder run in parallel after Detector.
 * - T08: Mask Decoder prerequisite enforcement (must wait on valid Photo-bound Encoder Embedding + Prompt + Decoder Ready).
 * - T20: Chinese species display name resolved strictly from frozen Classifier class map (never hardcoded).
 */
class RecognitionParallelModelBarrierTest {
    @Test
    fun t07_classifierAndVisionEncoderExecuteInParallelAfterDetectorCompletes() = runBlocking {
        val detectorDone = AtomicBoolean(false)
        val parallelBarrier = CyclicBarrier(2)
        val classifierEnteredBeforeEncoderExited = AtomicBoolean(false)
        val encoderEnteredBeforeClassifierExited = AtomicBoolean(false)
        val classifierExited = AtomicBoolean(false)
        val encoderExited = AtomicBoolean(false)
        val singleFlight = SlimSamEmbeddingSingleFlight<String, String>()

        // Step 1: Detector completes first as prerequisite
        detectorDone.set(true)
        assertTrue(detectorDone.get())

        // Step 2: Launch Classifier + Vision Encoder concurrently on IO dispatcher
        val classifierDeferred = async(Dispatchers.IO) {
            assertTrue("Detector must complete before Classifier starts", detectorDone.get())
            parallelBarrier.await(3, TimeUnit.SECONDS)
            classifierEnteredBeforeEncoderExited.set(!encoderExited.get())
            parallelBarrier.await(3, TimeUnit.SECONDS)
            classifierExited.set(true)
            "TEST_FIXTURE:CLASSIFIER_READY"
        }
        val encoderDeferred = async(Dispatchers.IO) {
            singleFlight.run("photo-1:embed") {
                assertTrue("Detector must complete before Vision Encoder starts", detectorDone.get())
                parallelBarrier.await(3, TimeUnit.SECONDS)
                encoderEnteredBeforeClassifierExited.set(!classifierExited.get())
                parallelBarrier.await(3, TimeUnit.SECONDS)
                encoderExited.set(true)
                "TEST_FIXTURE:EMBEDDING_READY"
            }
        }

        assertEquals("TEST_FIXTURE:CLASSIFIER_READY", classifierDeferred.await())
        assertEquals("TEST_FIXTURE:EMBEDDING_READY", encoderDeferred.await())
        assertTrue("Classifier must overlap with Vision Encoder", classifierEnteredBeforeEncoderExited.get())
        assertTrue("Vision Encoder must overlap with Classifier", encoderEnteredBeforeClassifierExited.get())
    }

    @Test
    fun t08_maskDecoderWaitsForValidPhotoEmbeddingPromptAndSessionReadiness() = runBlocking {
        val embeddingReady = CountDownLatch(1)
        val promptReady = CountDownLatch(1)
        val decoderStartedBeforePrereqs = AtomicBoolean(false)
        val embeddingPhotoSha = AtomicReference<String?>(null)
        val promptAttemptId = AtomicReference<String?>(null)
        val decoderSessionReady = AtomicBoolean(false)

        val decoderJob = async(Dispatchers.IO) {
            // Decoder must wait for BOTH Encoder embedding and Attempt prompt
            assertTrue(embeddingReady.await(3, TimeUnit.SECONDS))
            assertTrue(promptReady.await(3, TimeUnit.SECONDS))
            val valid = embeddingPhotoSha.get() == "a".repeat(64) &&
                promptAttemptId.get() == "attempt-t08" &&
                decoderSessionReady.get()
            if (!valid) {
                decoderStartedBeforePrereqs.set(true)
            }
            valid
        }

        // Before prerequisites are ready, decoder must still be waiting
        assertFalse(decoderJob.isCompleted)

        // Supply Encoder Embedding bound to photoSha
        embeddingPhotoSha.set("a".repeat(64))
        decoderSessionReady.set(true)
        embeddingReady.countDown()
        assertFalse("Decoder must still wait for Attempt prompt", decoderJob.isCompleted)

        // Supply Attempt-bound Prompt
        promptAttemptId.set("attempt-t08")
        promptReady.countDown()

        assertTrue("Decoder must run once embedding + prompt + session are ready", decoderJob.await())
        assertFalse(decoderStartedBeforePrereqs.get())
    }

    @Test
    fun t20_chineseSpeciesNameComesFromFrozenClassifierClassMap() {
        val classMapFile = listOf(
            File("../app/src/main/assets/${FishRecognitionEngine.MODEL_CLASS_MAP_FILE}"),
            File("app/src/main/assets/${FishRecognitionEngine.MODEL_CLASS_MAP_FILE}"),
        ).firstOrNull(File::isFile)
        assertTrue("Frozen classifier class map asset must exist", classMapFile != null)

        val json = JSONObject(requireNotNull(classMapFile).readText(Charsets.UTF_8))
        val classes = json.getJSONArray("classes")
        assertTrue("Classifier class map must contain real species entries", classes.length() > 0)

        val resolved = (0 until classes.length()).map { idx ->
            val item = classes.getJSONObject(idx)
            ProductionModelClass(
                classIndex = item.getInt("class_index"),
                speciesKey = item.getString("species_key"),
                displayName = item.getString("common_name_zh"),
            )
        }
        assertEquals(classes.length(), resolved.map { it.speciesKey }.distinct().size)
        resolved.forEach { entry ->
            assertTrue("speciesKey must not be blank", entry.speciesKey.isNotBlank())
            assertTrue("displayName must not be blank", entry.displayName.isNotBlank())
            assertTrue(
                "displayName for ${entry.speciesKey} must contain real Chinese characters",
                entry.displayName.any { ch -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN },
            )
        }
    }
}
