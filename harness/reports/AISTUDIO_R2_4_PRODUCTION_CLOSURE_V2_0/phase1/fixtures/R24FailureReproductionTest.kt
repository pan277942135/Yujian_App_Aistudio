package com.yujian.ai.ui.recognition.reveal

import com.yujian.ai.ai.subject.SlimSamRuntimeEvent
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceZipExporter
import com.yujian.ai.ui.waterlight.core.RecognitionResultDeliveryContract
import com.yujian.ai.ui.waterlight.core.RecognitionResultDeliveryMode
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class R24FailureReproductionTest {
    @Test
    fun directModeExposesResultInfoBeforeLegacyHandoffAndWithoutPresentFence() {
        assertTrue(RecognitionResultDeliveryContract.isSkippedByDirectResultMode(
            RecognitionResultDeliveryMode.DIRECT_RESULT_MODE_V1, RecognitionSceneStage.ORB_TO_NAME,
        ))
        // Direct name rendering is enabled, but Result form exposure still follows the legacy gate.
        assertTrue(RecognitionResultHandoffContract.mayExposeResultInfo(true, emptySet()))
    }

    @Test
    fun resultExportZipContainsCurrentAttemptTimingProducedByRuntimeRecorder() {
        val identity = "attempt-r24"
        val produced = listOf(
            SlimSamRuntimeEvent(
                recognitionSessionId = "session-r24", recognitionAttemptId = identity,
                imageId = "photo-r24", photoSha256 = "f".repeat(64),
                stageName = "VISION_ENCODER", eventName = "VISION_ENCODER_END",
                startUptimeNs = 1_000_000L, endUptimeNs = 2_000_000L,
                durationMs = 1.0, threadName = "test", result = "PASS",
            ),
        )

        // Mirrors the production Result export call: no timing argument and no live provider.
        val degraded = mutableListOf<String>()
        val resultRouteRows = RecognitionEvidenceZipExporter.resolveSlimSamTimingEvents(
            argument = emptyList(), recorderSnapshot = { emptyList() }, provider = null,
            degradedReasons = degraded,
        )
        assertTrue("fault injection supplies a valid event to the runtime/Result boundary", produced.single().eventName.isNotBlank())
        val root = java.nio.file.Files.createTempDirectory("r24-result-route-export").toFile()
        try {
            val timing = File(root, "snapshot/logs/slimsam_timing.jsonl").apply {
                parentFile!!.mkdirs()
                writeText(resultRouteRows.joinToString("\n") { row -> row.toJsonLine() })
            }
            val archive = File(root, "result.zip")
            RecognitionEvidenceZipExporter.packageSnapshotAndVerify(File(root, "snapshot"), archive) { hashes ->
                JSONObject().put("schemaVersion", 1).put("fileSha256", JSONObject(hashes))
                    .toString().toByteArray()
            }
            ZipFile(archive).use { zip ->
                val jsonl = zip.getInputStream(zip.getEntry("logs/slimsam_timing.jsonl"))
                    .use { it.readBytes().toString(Charsets.UTF_8) }
                assertTrue("expected current Attempt event in Result ZIP", jsonl.contains(identity))
            }
        } finally { root.deleteRecursively() }
    }

    private fun SlimSamRuntimeEvent.toJsonLine() = JSONObject()
        .put("eventName", eventName).put("stageName", stageName)
        .put("recognitionAttemptId", recognitionAttemptId).toString()
}
