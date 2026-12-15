package com.yujian.ai.ai.subject.segmentation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import com.yujian.ai.ai.RecognitionModelIdentity
import com.yujian.ai.ai.subject.SlimSamRuntimeManager
import com.yujian.ai.ai.subject.SlimSamRuntimeState
import com.yujian.ai.ai.subject.SubjectStatus
import kotlinx.coroutines.CancellationException

/**
 * Thin adapter over the existing SlimSAM process runtime. It does not change production routing,
 * model inputs, preprocessing, inference, postprocessing, or quality decisions.
 */
class SlimSamSegmentationEngine private constructor(
    private val runtime: SlimSamRuntimeManager,
) : FishSegmentationEngine {
    constructor(context: Context) : this(SlimSamRuntimeManager(context.applicationContext))

    private val ledger = SegmentationRequestLedger()

    override val capabilities = SegmentationEngineCapabilities(
        kind = SegmentationEngineKind.SLIMSAM,
        minimumApi = 24,
        acceptsInteractivePrompt = false,
        serializesNativeCalls = true,
        supportsNativeCancellation = false,
    )

    override val state: SegmentationEngineState
        get() = when (runtime.state.value.state) {
            SlimSamRuntimeState.NOT_STARTED -> SegmentationEngineState.NOT_STARTED
            SlimSamRuntimeState.READY -> SegmentationEngineState.READY
            SlimSamRuntimeState.CLOSED -> SegmentationEngineState.RELEASED
            SlimSamRuntimeState.FAILED,
            SlimSamRuntimeState.DEGRADED,
            SlimSamRuntimeState.DEGRADED_POISONED -> SegmentationEngineState.FAILED
            SlimSamRuntimeState.ASSETS_VERIFYING,
            SlimSamRuntimeState.ORT_INITIALIZING,
            SlimSamRuntimeState.VISION_LOADING,
            SlimSamRuntimeState.DECODER_LOADING,
            SlimSamRuntimeState.REINITIALIZING -> SegmentationEngineState.INITIALIZING
        }

    override fun diagnosticsSnapshot(): SegmentationEngineDiagnostics {
        val stats = runtime.metricsSnapshot()
        val runtimeState = runtime.state.value
        return SegmentationEngineDiagnostics(
            state = state,
            lastError = runtimeState.errorMessage,
            resources = SegmentationRuntimeResourceSnapshot(
                runtimeInstancesCreated = 1,
                runtimeInstancesReleased = if (state == SegmentationEngineState.RELEASED) 1 else 0,
                activeNativeCalls = stats.activeNativeRunCount,
            ),
            events = runtime.snapshotEvents().map { event ->
                SegmentationEngineEvent(
                    stage = event.stageName,
                    event = event.eventName,
                    startUptimeNs = event.startUptimeNs,
                    endUptimeNs = event.endUptimeNs,
                    durationMs = event.durationMs.toLong().coerceAtLeast(0L),
                    requestId = event.runOptionsId,
                    detail = event.errorCode.takeIf(String::isNotBlank),
                )
            },
        )
    }

    override suspend fun initialize() {
        check(state != SegmentationEngineState.RELEASED) { "SLIMSAM_ENGINE_RELEASED" }
        runtime.startPreload()
        runtime.awaitReady()
        check(state == SegmentationEngineState.READY) { "SLIMSAM_ENGINE_NOT_READY" }
    }

    override suspend fun segment(request: SegmentationRequest): SegmentationResult {
        check(state == SegmentationEngineState.READY) { "SLIMSAM_ENGINE_NOT_READY" }
        val input = request.input as? AndroidBitmapSegmentationInput
            ?: throw IllegalArgumentException("SLIMSAM_BITMAP_INPUT_REQUIRED")
        check(!input.bitmap.isRecycled) { "SLIMSAM_CALLER_BITMAP_RECYCLED" }
        val box = request.detectorBbox ?: throw IllegalArgumentException("SLIMSAM_DETECTOR_BBOX_REQUIRED")
        if (!ledger.begin(request.identity)) throw CancellationException("SLIMSAM_REQUEST_STALE_OR_CANCELLED")

        val startedNs = SystemClock.elapsedRealtimeNanos()
        var decodedMask: Bitmap? = null
        try {
            val identity = RecognitionModelIdentity(
                sessionId = request.identity.sessionId,
                attemptId = request.identity.attemptId,
                imageId = request.identity.photoId,
                photoSha256 = request.photoSha256,
            )
            val fishResult = runtime.generate(
                source = input.bitmap,
                detectorBbox = box,
                photoSha256 = request.photoSha256,
                identity = identity,
            )
            if (!ledger.canPublish(request.identity)) {
                throw CancellationException("SLIMSAM_RESULT_STALE_OR_CANCELLED")
            }
            check(fishResult.status == SubjectStatus.READY && !fishResult.bitmapPath.isNullOrBlank()) {
                "SLIMSAM_RESULT_NOT_READY:${fishResult.errorCode.orEmpty()}"
            }
            decodedMask = BitmapFactory.decodeFile(
                fishResult.bitmapPath,
                BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 },
            ) ?: throw IllegalStateException("SLIMSAM_MASK_DECODE_FAILED")
            val maskBitmap = decodedMask
            val count = maskBitmap.width.toLong() * maskBitmap.height.toLong()
            require(count <= Int.MAX_VALUE) { "SLIMSAM_MASK_TOO_LARGE" }
            val pixels = IntArray(count.toInt())
            maskBitmap.getPixels(pixels, 0, maskBitmap.width, 0, 0, maskBitmap.width, maskBitmap.height)
            val values = FloatArray(pixels.size) { index -> ((pixels[index] ushr 24) and 0xff) / 255f }
            val mask = SegmentationMaskBuffer.validated(maskBitmap.width, maskBitmap.height, values)
            if (!ledger.canPublish(request.identity)) {
                mask.close()
                throw CancellationException("SLIMSAM_RESULT_STALE_OR_CANCELLED")
            }
            val maskCopyDoneNs = SystemClock.elapsedRealtimeNanos()
            val result = SegmentationResult(
                identity = request.identity,
                engine = SegmentationEngineKind.SLIMSAM,
                modelSha256 = fishResult.geometry?.modelSha256,
                inputMetadata = request.input.metadata,
                timings = SegmentationPhaseTimings(
                    inputNormalizeMs = request.input.metadata.normalizationMs,
                    maskExtractMs = ((maskCopyDoneNs - startedNs) / 1_000_000L).coerceAtLeast(0L),
                    totalMs = ((maskCopyDoneNs - startedNs) / 1_000_000L).coerceAtLeast(0L),
                ),
                mask = mask,
            )
            return result
        } finally {
            decodedMask?.let { if (!it.isRecycled) it.recycle() }
            ledger.finish(request.identity)
        }
    }

    override fun cancel(sessionId: String, attemptId: String): Boolean = ledger.cancel(sessionId, attemptId)

    override suspend fun release() {
        ledger.release()
        runtime.closeForProcessTermination()
    }
}
