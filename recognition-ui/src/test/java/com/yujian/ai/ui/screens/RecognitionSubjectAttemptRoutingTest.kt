package com.yujian.ai.ui.screens

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionSubjectAttemptRoutingTest {
    @Test
    fun fastPathIsDisabledInProductionWithSlimSamRemainingAuthoritative() {
        val runner = sourceFile(
            "recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognitionSubjectAttemptRunner.kt",
            "src/main/java/com/yujian/ai/ui/screens/RecognitionSubjectAttemptRunner.kt",
        ).readText()
        val app = sourceFile(
            "app/src/main/java/com/yujian/ai/YujianApp.kt",
            "src/main/java/com/yujian/ai/YujianApp.kt",
        ).readText()

        val segmenter = sourceFile(
            "application-core/src/main/java/com/yujian/ai/ai/subject/FastFishSubjectSegmenter.kt",
            "src/main/java/com/yujian/ai/ai/subject/FastFishSubjectSegmenter.kt",
        ).readText()

        // The model gate is closed, so changing the experiment flag alone cannot create a Mask.
        assertTrue(runner.contains("fastSegmenter: FastFishSubjectSegmenter? = null"))
        assertTrue(runner.contains("private val fastPathEnabled: Boolean = false"))
        assertTrue(runner.contains("fastSegmenter?.modelAvailable == true"))
        assertTrue(runner.contains("MODEL_GATE_BLOCKED"))
        assertTrue(runner.contains("FAST_PATH_DISABLED_NON_MODEL"))
        assertTrue(runner.contains("FISHSEG_FAST_STARTED"))
        assertTrue(runner.contains("FISHSEG_FAST_COMPLETED"))
        assertTrue(runner.contains("FISHSEG_FAST_REJECTED"))
        assertTrue(runner.contains("FISHSEG_FAST_TIMEOUT"))
        assertTrue(runner.contains("FISHSEG_FAST_ERROR"))
        assertTrue(runner.contains("FISHSEG_FAST_ACCEPTED"))
        assertTrue(runner.contains("FISHSEG_FAST_FALLBACK"))
        assertTrue(runner.contains("RecognitionModelWatchdog.execute(modelName = \"FISHSEG_FAST\""))
        assertTrue(runner.contains("(acceptanceInScreen || geometry != null)"))
        assertTrue(runner.contains("RecognitionModelWatchdog.execute(modelName = \"SLIMSAM\""))
        assertTrue(runner.contains("trustedGeometry(selected, box, confidence, sessionId, attemptId, result)"))
        assertTrue(app.contains("FastFishSubjectSegmenter()"))
        assertTrue(app.contains("fastPathEnabled = false"))
        assertTrue(app.contains("evidenceSink"))
        assertTrue(segmenter.contains("val modelAvailable: Boolean = false"))
        assertTrue(segmenter.contains("FAST_MODEL_UNAVAILABLE"))
        assertTrue(!segmenter.contains("buildFastFishSubjectRaster"))
    }

    private fun sourceFile(vararg relativePaths: String): File {
        var directory: File? = File(".").canonicalFile
        while (directory != null) {
            relativePaths.forEach { relativePath ->
                val candidate = File(directory, relativePath)
                if (candidate.isFile) return candidate
            }
            directory = directory.parentFile
        }
        error("Could not locate source file: ${relativePaths.joinToString()}")
    }
}
