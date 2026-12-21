package com.yujian.ai.ui.recognition

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FishScanNavigationOwnershipTest {
    @Test
    fun onlyFishScanCompletionCanReleaseTheProductionResult() {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .first { File(it, "app/build.gradle.kts").isFile }
        val app = File(root, "app/src/main/java/com/yujian/ai/YujianApp.kt").readText()
        val retry = app.substringAfter("fun retryReadyRecognitionHandoff(")
            .substringBefore("fun schedulePStarDeadlineRetry(")
        assertTrue(retry.contains("if (saved.v3RevealEvidence == null) return false"))
        assertTrue(retry.contains("orbOnlyPathReady = false"))
        val subject = app.substringAfter("onSubjectGeometry = { resolvedSubject, geometry ->")
            .substringBefore("recognitionSessionId = recognitionSessionId,")
        assertTrue(subject.contains("geometry ?: priorGeometry"))
        assertFalse(subject.contains("armRecognitionGate("))
        assertFalse(subject.contains("retryReadyRecognitionHandoff("))
        val finished = app.substringAfter("onFinished = { result ->").substringBefore("onV3RevealEvidence =")
        assertTrue(finished.contains("FISH_SCAN_RECEIPT_UNAVAILABLE"))
        assertTrue(finished.contains("deliverRecognitionAttempt("))
    }
}
