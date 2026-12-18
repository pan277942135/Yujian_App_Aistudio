package com.example.waterworld.host

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import com.yujian.ai.ui.identify.RecognitionImageTransform

data class WaterWorldCpuStageStatus(
    val ready: Boolean = true,
    val failed: Boolean = false,
    val failure: String? = null,
    val resourceVersion: String? = "waterworld-stub-v1",
    val attempts: Int = 1,
    val sharedCpuOwner: String? = null,
)

object WaterWorldProductionPreloader {
    const val ORB_CPU_STAGE = "ORB_CPU_STAGE"
    const val WATERLIGHT_CPU_STAGE = "WATERLIGHT_CPU_STAGE"
    const val GLYPH_CPU_STAGE = "GLYPH_CPU_STAGE"

    private val statuses = mapOf(
        ORB_CPU_STAGE to WaterWorldCpuStageStatus(ready = true),
        WATERLIGHT_CPU_STAGE to WaterWorldCpuStageStatus(ready = true),
        GLYPH_CPU_STAGE to WaterWorldCpuStageStatus(ready = true),
    )

    fun startPreload(context: Context) = Unit

    fun cpuStageStatuses(): Map<String, WaterWorldCpuStageStatus> = statuses
}

object ProductionGpuReadiness {
    enum class Engine { ORB, WATERLIGHT, GLYPH }
    enum class GpuState { NO_CONTEXT, READY, LOST, REJECTED }

    data class GpuReceipt(
        val state: GpuState = GpuState.NO_CONTEXT,
        val contextGeneration: Long = 0L,
        val frameSequence: Long = 0L,
        val reason: String? = null,
        val glRenderer: String? = null,
        val proof: Map<String, String> = emptyMap(),
    )

    fun snapshot(): Map<Engine, GpuReceipt> = emptyMap()
}

data class WaterWorldGlyphIdentity(
    val speciesKey: String = "",
    val speciesName: String = "",
    val confidence: Float = 0f,
)

data class WaterWorldProductionOrbHostState(
    val bitmap: Bitmap,
    val photoTransform: RecognitionImageTransform,
    val orbCenterPx: Offset,
    val orbCoreDiameterPx: Float,
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
    val glyphIdentity: WaterWorldGlyphIdentity? = null,
    val geometryVersion: Long = 0L,
    val attemptEvidenceDirectory: String? = null,
    val onFirstFramePresented: () -> Unit = {},
    val onDiagnostic: (String, Map<String, Any?>) -> Unit = { _, _ -> },
    val onGlyphRuntimeEvent: (String, Map<String, Any?>) -> Unit = { _, _ -> },
)

@Composable
fun WaterWorldProductionOrb(
    bitmap: Bitmap,
    photoTransform: RecognitionImageTransform,
    orbCenterPx: Offset,
    orbCoreDiameterPx: Float,
    renderingActive: Boolean,
    sessionId: String,
    attemptId: String,
    imageId: String,
    photoSha256: String,
    glyphIdentity: WaterWorldGlyphIdentity?,
    glyphSceneStage: String,
    glyphGeometryVersion: Long,
    glyphAttemptEvidenceDirectory: String?,
    modifier: Modifier = Modifier,
    onFirstFramePresented: () -> Unit = {},
    onDiagnostic: (String, Map<String, Any?>) -> Unit = { _, _ -> },
    onGlyphRuntimeEvent: (String, Map<String, Any?>) -> Unit = { _, _ -> },
) {
    Box(modifier = modifier)
}
