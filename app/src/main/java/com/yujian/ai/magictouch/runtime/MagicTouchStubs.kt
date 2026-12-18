package com.yujian.ai.magictouch.runtime

import android.content.Context
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionAttemptDeadline
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.model.SelectedImage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MagicTouchModelReadiness {
    NOT_STARTED,
    LOADING,
    MODEL_LOADED,
    WARMING,
    WARM_READY,
    FAILED,
    RELEASING,
    RELEASED,
}

data class MagicTouchRuntimeSnapshot(
    val readiness: MagicTouchModelReadiness = MagicTouchModelReadiness.NOT_STARTED,
    val modelSha256: String? = null,
    val warmUpMs: Long? = null,
    val runtimeInstancesCreated: Int = 0,
    val runtimeGeneration: Long = 0L,
    val error: String? = null,
) {
    val state: MagicTouchModelReadiness get() = readiness
}

class MagicTouchRuntimeManager(private val context: Context) {
    private val mutableState = MutableStateFlow(MagicTouchRuntimeSnapshot())
    val state: StateFlow<MagicTouchRuntimeSnapshot> = mutableState.asStateFlow()

    fun startPreload() {
        if (mutableState.value.readiness == MagicTouchModelReadiness.NOT_STARTED) {
            mutableState.value = MagicTouchRuntimeSnapshot(
                readiness = MagicTouchModelReadiness.RELEASED,
                error = "MAGICTOUCH_RUNTIME_STUBBED_UNAVAILABLE",
            )
        }
    }

    suspend fun initialize(): Boolean {
        startPreload()
        return false
    }

    fun releaseBestEffort() {
        mutableState.value = mutableState.value.copy(
            readiness = MagicTouchModelReadiness.RELEASED,
        )
    }
}

class MagicTouchProductionSegmenter(
    private val context: Context,
    private val runtimeManager: MagicTouchRuntimeManager,
    private val onDiagnostic: (String, Map<String, Any?>) -> Unit = { _, _ -> },
) {
    suspend fun segment(
        image: SelectedImage,
        box: NormalizedFishBox,
        detectorConfidence: Float,
        sessionId: String,
        attemptId: String,
        deadline: RecognitionAttemptDeadline,
    ): FishSubjectResult {
        onDiagnostic(
            "MAGICTOUCH_UNAVAILABLE",
            mapOf(
                "sessionId" to sessionId,
                "attemptId" to attemptId,
                "imageId" to image.imageId,
                "detectorConfidence" to detectorConfidence,
                "reason" to "STUB_FALLBACK_TO_ORB_ONLY",
            ),
        )
        return FishSubjectResult(
            status = SubjectStatus.UNAVAILABLE,
            errorCode = "MAGICTOUCH_RUNTIME_UNAVAILABLE",
            errorMessage = "MagicTouch segmentation runtime omitted in standalone build",
        )
    }
}
