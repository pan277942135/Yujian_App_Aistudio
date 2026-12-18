package com.yujian.ai.ui.recognition.diagnostics

import android.content.Context
import android.content.Intent
import com.yujian.ai.ui.recognition.reveal.ResultHandoffEvent
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEvent
import java.io.File

data class RecognitionEvidenceIdentity(
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
)

data class RecognitionPixelCopyGateEvent(
    val identity: RecognitionEvidenceIdentity,
    val requestSubmitted: Boolean = false,
    val captureSucceeded: Boolean? = null,
    val status: String = "OK",
    val stageId: String = "",
    val monotonicTimestampMs: Long = 0L,
)

class RecognitionSessionEvidenceRecorder(private val context: Context) {
    @Volatile private var pixelCopyObserver: ((RecognitionPixelCopyGateEvent) -> Unit)? = null

    fun beginAttempt(identity: RecognitionEvidenceIdentity, directResultMode: Boolean = false) = Unit

    fun recordGateDiagnostic(type: String, payload: Map<String, Any?> = emptyMap()) = Unit

    fun recordStageEvent(event: RecognitionSceneStageEvent) = Unit

    fun recordStageTimeline(timeline: List<String>) = Unit

    fun recordOrbRuntime(fileName: String, type: String, payload: Map<String, Any?>) = Unit

    fun recordResultHandoff(event: ResultHandoffEvent, accepted: Boolean, rejectionReason: String?) = Unit

    fun recordSaveOutcome(
        stage: RecognitionSceneStage,
        savedRecordId: String? = null,
        errorType: String? = null,
        errorMessage: String? = null,
    ) = Unit

    fun setPixelCopyGateObserver(observer: ((RecognitionPixelCopyGateEvent) -> Unit)?) {
        pixelCopyObserver = observer
    }
}

object RecognitionEvidenceZipExporter {
    fun export(
        context: Context,
        recorder: RecognitionSessionEvidenceRecorder,
        stage: String,
    ): File {
        val out = File(context.cacheDir, "recognition_evidence_${System.currentTimeMillis()}.zip")
        if (!out.exists()) out.writeBytes(byteArrayOf())
        return out
    }

    fun share(context: Context, file: File) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "导出诊断证据").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
