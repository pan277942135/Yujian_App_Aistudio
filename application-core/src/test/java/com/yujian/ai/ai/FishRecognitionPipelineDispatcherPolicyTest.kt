package com.yujian.ai.ai

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FishRecognitionPipelineDispatcherPolicyTest {
    @Test
    fun productionRecognitionRunsDetectorAndClassifierOnBackgroundDispatcher() {
        val source = File(
            "src/main/java/com/yujian/ai/ai/FishRecognitionPipeline.kt",
        ).readText()

        assertTrue(source.contains("import kotlinx.coroutines.withContext"))
        assertTrue(
            Regex(
                """suspend fun recognize\([\s\S]*?\): ProductionRecognitionResult\s*=\s*withContext\(Dispatchers\.Default\)""",
            ).containsMatchIn(source),
        )
    }
}
