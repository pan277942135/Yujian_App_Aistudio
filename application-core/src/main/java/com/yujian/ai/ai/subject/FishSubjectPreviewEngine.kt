package com.yujian.ai.ai.subject

import android.graphics.Bitmap
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.model.SelectedImage

data class SubjectCropConfig(
    val expandRatio: Float = SlimSamMaskQualityGate.DETECTION_CLIP_PADDING_RATIO,
) {
    init { require(expandRatio == SlimSamMaskQualityGate.DETECTION_CLIP_PADDING_RATIO) }
}

/**
 * UI-facing facade for the Application-owned SlimSAM runtime. Closing this facade never closes Sessions.
 *
 * [prepare] and [generate] deliberately do NOT share a lock. The previous `generationMutex` wrapped
 * both entry points, which meant the Detector-BBox decode could not start until the photo warm-up
 * had fully returned (and vice versa) — the two were serialized twice over, here and again on
 * `SlimSamRuntimeManager.operationMutex`. That double serialization is exactly what the field
 * Evidence showed as PATH_TO_FISH blocked 12.86s on `WAITING_FOR_SLIMSAM_TERMINAL`.
 *
 * Native concurrency safety lives one level down:
 *  - `SlimSamNativeSessionGate.acquireQueued()` fairly queues Native requests and admits exactly one
 *    run at a time, so legal overlap is serialized without surfacing a transient BUSY failure.
 *  - `SlimSamEmbeddingSingleFlight` coalesces concurrent Encoder requests for an identical cache key,
 *    so the same photo/model/preprocessing identity is encoded once even under a race.
 *  - The embedding cache instance itself is `@Synchronized`.
 */
class FishSubjectPreviewEngine(
    private val runtime: SlimSamRuntimeManager,
    @Suppress("UNUSED_PARAMETER") private val config: SubjectCropConfig = SubjectCropConfig(),
) : AutoCloseable {
    suspend fun prepare(selected: SelectedImage, identity: RecognitionModelIdentity? = null) =
        runtime.prepare(selected, identity)

    suspend fun generate(source: Bitmap, detectorBbox: NormalizedFishBox): FishSubjectResult =
        runtime.generate(source, detectorBbox)

    suspend fun generate(
        selected: SelectedImage,
        detectorBbox: NormalizedFishBox,
        sessionId: String,
        attemptId: String,
        detectorConfidence: Float? = null,
    ): FishSubjectResult {
        val identity = RecognitionModelIdentity(
            sessionId, attemptId, selected.imageId, selected.photoSha256, selected.photoIdentity,
        )
        return runtime.generate(selected, detectorBbox, identity, detectorConfidence)
    }

    override fun close() {
        // The facade is composition-scoped. Process Sessions are owned and closed by SlimSamRuntimeManager.
    }
}
