package com.yujian.ai.ui.recognition

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionSaveNavigationOwnershipTest {
    @Test
    fun savedArchiveAndResultSurviveUntilDestinationComposition() {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .first { File(it, "app/build.gradle.kts").isFile }
        val source = File(root, "app/src/main/java/com/yujian/ai/YujianApp.kt").readText()
        val save = source.substringAfter("onSave = { draft, feedback, destination ->")
            .substringBefore("val error = requireNotNull(saveResult.exceptionOrNull())")
        assertTrue(save.contains("catchesState = CatchArchiveState("))
        assertFalse(save.contains("catchReload++"))
        assertTrue(save.contains("pendingSavedAttemptId = saveAttemptId"))
        assertFalse(save.contains("""clearRecognitionSession(completionReason = "SAVED")"""))
        val cleanup = source.substringAfter("LaunchedEffect(currentRoute, pendingSavedAttemptId)")
            .substringBefore("fun startCapture(")
        assertTrue(cleanup.contains("""currentRoute == null || currentRoute == "result""""))
        assertTrue(cleanup.contains("activeRecognitionAttemptId == savedAttempt"))
        assertTrue(cleanup.contains("""clearRecognitionSession(completionReason = "SAVED")"""))
    }
}
