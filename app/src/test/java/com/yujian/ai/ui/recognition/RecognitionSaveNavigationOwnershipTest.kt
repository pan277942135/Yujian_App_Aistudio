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
        val save = source.substringAfter("onSave = save@{ draft, feedback, destination ->")
            .substringBefore("val error = requireNotNull(saveResult.exceptionOrNull())")
        assertTrue(save.contains("catchesState = catchesState.copy("))
        assertTrue(save.contains("catches = updatedCatches,"))
        assertTrue(save.contains("statistics = updatedStats,"))
        assertFalse(save.contains("catchReload++"))
        assertTrue(save.contains("pendingSavedAttemptId = saveAttemptId"))
        assertFalse(save.contains("""clearRecognitionSession(completionReason = "SAVED")"""))
        val cleanup = source.substringAfter("LaunchedEffect(currentRoute,flight,flightOwner)")
            .substringBefore("Scaffold(")
        assertTrue(cleanup.contains("trip.targetReady.await()"))
        assertTrue(cleanup.contains("activeRecognitionAttemptId == pendingSavedAttemptId"))
        assertTrue(cleanup.contains("""clearRecognitionSession(completionReason = "SAVED")"""))
        val success = cleanup.substringAfter("if (received != null)").substringBefore("} else {")
        assertTrue(success.contains("trip.land(isReduceMotion)"))
        assertTrue(success.contains("handedOff && key.home && flight === trip"))
        assertTrue(success.substringAfter("handedOff && key.home").contains("if (trip.announce)"))
        assertFalse(cleanup.substringAfter("PHOTO_TARGET_UNAVAILABLE").contains("FIRST_CARD_DRAWN"))
    }
}
