package com.yujian.ai.ai.subject.segmentation

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.yujian.ai.ai.NormalizedFishBox

/** Shared state for segmentation engines. This package deliberately has no MediaPipe types. */
enum class SegmentationEngineState {
    NOT_STARTED,
    INITIALIZING,
    READY,
    FAILED,
    RELEASING,
    RELEASED,
}

enum class SegmentationEngineKind { MAGIC_TOUCH, SLIMSAM }

data class SegmentationEngineCapabilities(
    val kind: SegmentationEngineKind,
    val minimumApi: Int,
    val acceptsInteractivePrompt: Boolean,
    val serializesNativeCalls: Boolean,
    val supportsNativeCancellation: Boolean,
)

data class SegmentationRequestIdentity(
    val photoId: String,
    val sessionId: String,
    val attemptId: String,
    val generation: Long,
    val requestId: String,
) {
    init {
        require(photoId.isNotBlank()) { "SEGMENTATION_PHOTO_ID_REQUIRED" }
        require(sessionId.isNotBlank()) { "SEGMENTATION_SESSION_ID_REQUIRED" }
        require(attemptId.isNotBlank()) { "SEGMENTATION_ATTEMPT_ID_REQUIRED" }
        require(generation >= 0L) { "SEGMENTATION_GENERATION_INVALID" }
        require(requestId.isNotBlank()) { "SEGMENTATION_REQUEST_ID_REQUIRED" }
    }
}

data class SegmentationPoint(val x: Float, val y: Float) {
    init {
        require(x.isFinite() && y.isFinite() && x in 0f..1f && y in 0f..1f) {
            "SEGMENTATION_PROMPT_POINT_OUT_OF_RANGE"
        }
    }
}

enum class SegmentationStrokeMode { POSITIVE, NEGATIVE, LASSO }
enum class SegmentationPromptSource { USER, DETECTOR, TEST_ONLY }

data class SegmentationPromptStroke(
    val mode: SegmentationStrokeMode,
    val points: List<SegmentationPoint>,
    val completed: Boolean = true,
    val source: SegmentationPromptSource,
) {
    init {
        require(points.isNotEmpty()) { "SEGMENTATION_PROMPT_STROKE_EMPTY" }
    }
}

data class SegmentationInputMetadata(
    val originalWidth: Int,
    val originalHeight: Int,
    val exifOrientation: Int,
    val inputWidth: Int,
    val inputHeight: Int,
    val scaleX: Float,
    val scaleY: Float,
    val pixelFormat: String,
    val normalizationMs: Long,
) {
    init {
        require(originalWidth > 0 && originalHeight > 0 && inputWidth > 0 && inputHeight > 0) {
            "SEGMENTATION_INPUT_DIMENSIONS_INVALID"
        }
        require(exifOrientation in 0..8) { "SEGMENTATION_EXIF_ORIENTATION_INVALID" }
        require(scaleX.isFinite() && scaleX > 0f && scaleY.isFinite() && scaleY > 0f) {
            "SEGMENTATION_INPUT_SCALE_INVALID"
        }
        require(pixelFormat.isNotBlank()) { "SEGMENTATION_PIXEL_FORMAT_REQUIRED" }
        require(normalizationMs >= 0L) { "SEGMENTATION_NORMALIZATION_TIME_INVALID" }
    }
}

/** The caller retains and owns the source bitmap for the entire request. */
interface SegmentationInputImage {
    val width: Int
    val height: Int
    val metadata: SegmentationInputMetadata
}

class AndroidBitmapSegmentationInput(
    val bitmap: Bitmap,
    override val metadata: SegmentationInputMetadata = SegmentationInputMetadata(
        originalWidth = bitmap.width,
        originalHeight = bitmap.height,
        exifOrientation = 1,
        inputWidth = bitmap.width,
        inputHeight = bitmap.height,
        scaleX = 1f,
        scaleY = 1f,
        pixelFormat = bitmap.config?.name ?: "UNKNOWN",
        normalizationMs = 0L,
    ),
) : SegmentationInputImage {
    override val width: Int get() = bitmap.width
    override val height: Int get() = bitmap.height
}

data class SegmentationRequest(
    val identity: SegmentationRequestIdentity,
    val input: SegmentationInputImage,
    val photoSha256: String,
    val promptStrokes: List<SegmentationPromptStroke> = emptyList(),
    val detectorBbox: NormalizedFishBox? = null,
    val timeoutMs: Long = 30_000L,
) {
    init {
        require(photoSha256.matches(Regex("[0-9a-fA-F]{64}"))) { "SEGMENTATION_PHOTO_SHA_INVALID" }
        require(input.width > 0 && input.height > 0) { "SEGMENTATION_INPUT_DIMENSIONS_INVALID" }
        require(timeoutMs > 0L) { "SEGMENTATION_TIMEOUT_INVALID" }
        require(detectorBbox == null || detectorBbox.isValidNormalized()) {
            "SEGMENTATION_DETECTOR_BBOX_INVALID"
        }
    }
}

data class SegmentationPhaseTimings(
    val runtimeInitializeMs: Long = 0L,
    val modelLoadMs: Long = 0L,
    val inputNormalizeMs: Long = 0L,
    val mpImageBuildMs: Long = 0L,
    val setImageMs: Long = 0L,
    val segmentMs: Long = 0L,
    val maskExtractMs: Long = 0L,
    val maskValidateMs: Long = 0L,
    val resourceReleaseMs: Long = 0L,
    val totalMs: Long = 0L,
)

data class SegmentationRuntimeResourceSnapshot(
    val runtimeInstancesCreated: Int = 0,
    val runtimeInstancesReleased: Int = 0,
    val internalBitmapsCreated: Int = 0,
    val internalBitmapsReleased: Int = 0,
    val inputMpImagesCreated: Int = 0,
    val inputMpImagesReleased: Int = 0,
    val maskMpImagesCreated: Int = 0,
    val maskMpImagesReleased: Int = 0,
    val maskBuffersCreated: Int = 0,
    val maskBuffersReleased: Int = 0,
    val activeNativeCalls: Int = 0,
)

data class SegmentationEngineEvent(
    val stage: String,
    val event: String,
    val startUptimeNs: Long,
    val endUptimeNs: Long,
    val durationMs: Long,
    val requestId: String? = null,
    val detail: String? = null,
)

data class SegmentationEngineDiagnostics(
    val state: SegmentationEngineState,
    val assetVerifyMs: Long = 0L,
    val modelLoadMs: Long = 0L,
    val runtimeInitializeMs: Long = 0L,
    val lastError: String? = null,
    val staleResultsDropped: Int = 0,
    val cancelledRequests: Int = 0,
    val resources: SegmentationRuntimeResourceSnapshot = SegmentationRuntimeResourceSnapshot(),
    val events: List<SegmentationEngineEvent> = emptyList(),
)

interface FishSegmentationEngine {
    val state: SegmentationEngineState
    val capabilities: SegmentationEngineCapabilities
    fun diagnosticsSnapshot(): SegmentationEngineDiagnostics = SegmentationEngineDiagnostics(state = state)
    suspend fun initialize()
    suspend fun segment(request: SegmentationRequest): SegmentationResult
    fun cancel(sessionId: String, attemptId: String): Boolean
    suspend fun release()
}

/** A failure is raised before any API 28 class name is resolved. */
class MagicTouchApiUnsupportedException(apiLevel: Int) :
    IllegalStateException("MAGICTOUCH_API_UNSUPPORTED:api=$apiLevel:minimum=28")

/** API24-safe composition point. The production selector always returns the supplied SlimSAM engine. */
class FishSegmentationRuntimeFactory(
    private val apiLevel: Int = Build.VERSION.SDK_INT,
    private val magicTouchLoader: (Context) -> FishSegmentationEngine = ::loadMagicTouchByReflection,
) {
    fun createProductionEngine(slimSamEngine: FishSegmentationEngine): FishSegmentationEngine = slimSamEngine

    /** This explicit validation-only path is never used by the production recognition route. */
    fun createMagicTouchValidationEngine(context: Context): FishSegmentationEngine {
        if (!isMagicTouchSupported(apiLevel)) throw MagicTouchApiUnsupportedException(apiLevel)
        return magicTouchLoader(context.applicationContext)
    }

    companion object {
        private const val MAGIC_TOUCH_MIN_API = 28
        private const val MAGIC_TOUCH_RUNTIME_CLASS = "com.yujian.ai.magictouch.runtime.MagicTouchSegmentationEngine"

        @JvmStatic
        fun isMagicTouchSupported(apiLevel: Int): Boolean = apiLevel >= MAGIC_TOUCH_MIN_API

        fun loadMagicTouchByReflection(context: Context): FishSegmentationEngine {
            val implementation = Class.forName(MAGIC_TOUCH_RUNTIME_CLASS, true, context.classLoader)
            val instance = implementation.getConstructor(Context::class.java).newInstance(context)
            return instance as? FishSegmentationEngine
                ?: throw IllegalStateException("MAGICTOUCH_RUNTIME_INTERFACE_MISMATCH")
        }
    }
}
