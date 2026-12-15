package com.yujian.ai.ui.screens

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionSubjectAttemptRoutingTest {
    @Test
    fun productionUsesOneMagicTouchRouteWithNoAlternateSegmenter() {
        val runner = sourceFile(
            "recognition-ui/src/main/java/com/yujian/ai/ui/screens/RecognitionSubjectAttemptRunner.kt",
            "src/main/java/com/yujian/ai/ui/screens/RecognitionSubjectAttemptRunner.kt",
        ).readText()
        val app = sourceFile(
            "app/src/main/java/com/yujian/ai/YujianApp.kt",
            "src/main/java/com/yujian/ai/YujianApp.kt",
        ).readText()
        val application = sourceFile(
            "app/src/main/java/com/yujian/ai/YujianApplication.kt",
            "src/main/java/com/yujian/ai/YujianApplication.kt",
        ).readText()
        val productionSegmenter = sourceFile(
            "magictouch-runtime/src/main/java/com/yujian/ai/magictouch/runtime/MagicTouchProductionSegmenter.kt",
            "src/main/java/com/yujian/ai/magictouch/runtime/MagicTouchProductionSegmenter.kt",
        ).readText()
        val runtimeManager = sourceFile(
            "magictouch-runtime/src/main/java/com/yujian/ai/magictouch/runtime/MagicTouchRuntimeManager.kt",
            "src/main/java/com/yujian/ai/magictouch/runtime/MagicTouchRuntimeManager.kt",
        ).readText()
        val promptMapper = sourceFile(
            "application-core/src/main/java/com/yujian/ai/ai/subject/segmentation/MagicTouchPromptMapper.kt",
            "src/main/java/com/yujian/ai/ai/subject/segmentation/MagicTouchPromptMapper.kt",
        ).readText()
        val maskAdapter = sourceFile(
            "magictouch-runtime/src/main/java/com/yujian/ai/magictouch/runtime/MagicTouchMaskAdapter.kt",
            "src/main/java/com/yujian/ai/magictouch/runtime/MagicTouchMaskAdapter.kt",
        ).readText()

        assertTrue(runner.contains("MagicTouchProductionSegmenter"))
        assertTrue(runner.contains("RecognitionModelWatchdog.execute(modelName = \"MAGIC_TOUCH\""))
        assertTrue(runner.contains("RecognitionAttemptFailureCode.MAGIC_TOUCH_TIMEOUT"))
        assertTrue(runner.contains("trustedGeometry"))
        assertFalse(runner.contains("FastFishSubjectSegmenter"))
        assertFalse(runner.contains("SlimSam"))
        assertFalse(runner.contains("fallback"))
        assertTrue(app.contains("MagicTouchProductionSegmenter"))
        assertTrue(app.contains("SegmentationEngineState.READY"))
        assertTrue(application.contains("MagicTouchRuntimeManager"))
        assertTrue(runtimeManager.contains("apiLevel < MagicTouchModelSpec.MINIMUM_API"))
        assertTrue(runtimeManager.contains("Class.forName(MagicTouchModelSpec.ENGINE_CLASS_NAME)"))
        assertFalse(runtimeManager.contains("MagicTouchSegmentationEngine("))
        assertTrue(productionSegmenter.contains("MagicTouchPromptMapper.map"))
        assertTrue(productionSegmenter.contains("native.segment("))
        assertTrue(productionSegmenter.contains("fallback\" to \"NONE\""))
        assertTrue(promptMapper.contains("SegmentationPromptSource.DETECTOR"))
        assertTrue(promptMapper.contains("SegmentationStrokeMode.POSITIVE"))
        assertTrue(maskAdapter.contains("SegmentationMaskBuffer"))
        assertTrue(maskAdapter.contains("FishContourGeometry.getLargestConnectedComponent"))
        assertTrue(maskAdapter.contains("Bitmap.CompressFormat.PNG"))
        assertTrue(maskAdapter.contains("SHA-256"))

        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .first { File(it, "app/build.gradle.kts").isFile }
        assertFalse(File(root, "app/src/main/assets/slimsam").exists())
        assertTrue(File(root, "app/build.gradle.kts").readText().contains("minSdk = 24"))
        assertTrue(File(root, "app/src/main/AndroidManifest.xml").readText().contains("tools:overrideLibrary"))
    }

    private fun sourceFile(vararg relativePaths: String): File {
        var directory: File? = File(".").canonicalFile
        while (directory != null) {
            relativePaths.forEach { relativePath ->
                val candidate = File(directory, relativePath)
                if (candidate.exists()) return candidate
            }
            directory = directory.parentFile
        }
        error("Could not locate source file: ${relativePaths.joinToString()}")
    }
}
