package com.yujian.ai.ui.recognition.diagnostics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.view.Window
import com.yujian.ai.ai.subject.ImmutableMaskBytes
import com.yujian.ai.recognition.ui.BuildConfig
import com.yujian.ai.ui.waterlight.core.EnergyEvent
import com.yujian.ai.ui.waterlight.core.EnergyFeedback
import com.yujian.ai.ui.waterlight.core.EnergyEventRejectionReason
import com.yujian.ai.ui.waterlight.core.RecognitionTaskFilamentState
import com.yujian.ai.ui.waterlight.core.RecognitionSceneFrame
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneModelGates
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEvent
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageEventAction
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageTraceEntry
import com.yujian.ai.ui.recognition.reveal.RecognitionFramePresentedReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphDrawReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

internal data class RecognitionEvidenceExportSnapshot(
    val attemptDirectory: File,
    val identity: RecognitionEvidenceIdentity?,
    val summary: JSONObject,
    val captureIndex: JSONArray,
    val checkpointIndex: JSONArray,
    val queueDiagnostics: RecognitionEvidenceQueueDiagnostics,
    val degradedReasons: List<String>,
)

private data class PendingVisualCheckpoint(
    val id: String,
    val stage: RecognitionSceneStage,
    val eventSequence: Long,
)

/** One Session/Attempt evidence owner shared by Processing, Result, and Export. */
class RecognitionSessionEvidenceRecorder(
    context: Context,
    private val clockMs: () -> Long = { SystemClock.uptimeMillis() },
    private val losslessVisualEvidence: Boolean = false,
) {
    private val applicationContext = context.applicationContext
    private val store = RecognitionSessionEvidenceStore(applicationContext)
    private val pixelIo = RecognitionEvidenceWorkQueue()
    private val pendingMaskEvidenceBytes = AtomicLong(0L)
    private val captureLock = ReentrantLock()
    private val capturesIdle = captureLock.newCondition()
    private var pendingCaptures = 0
    private val lock = Any()
    private var activeGeneration = 0L
    private var activeIdentity: RecognitionEvidenceIdentity? = null
    private var activeAttempt: RecognitionSessionEvidenceStore.AttemptStore? = null
    private var eventSink: RecognitionEvidenceEventSink? = null
    private val stageStatuses = linkedMapOf<RecognitionSceneStage, RecognitionEvidenceStageStatus>()
    private var recordedStageTimelineCount = 0
    private val captureRows = mutableListOf<JSONObject>()
    private val motionCapturedStages = linkedSetOf<RecognitionSceneStage>()
    private val checkpointStatuses = linkedMapOf<String, RecognitionEvidenceCheckpointSnapshot>()
    private val pendingVisualCheckpoints = mutableListOf<PendingVisualCheckpoint>()
    private val blockedCaptureStages = linkedSetOf<RecognitionSceneStage>()
    private var pendingBitmapWrites = 0
    private var droppedSampleCaptureCount = 0L
    private var lastHeartbeatMs = Long.MIN_VALUE
    private var frameSequence = 0L
    private var screenshotRequestCount = 0
    private var screenshotSuccessCount = 0
    private var screenshotFailureCount = 0
    private var motionRequestCount = 0
    private var pixelCopyInFlight = false
    private var pixelCopySuspendedReason: String? = null
    private var pixelCopyGateObserver: ((RecognitionPixelCopyGateEvent) -> Unit)? = null
    private var firstFrameTimestampMs: Long? = null
    private var latestSceneElapsedMs = 0L

    /**
     * Wall-clock anchor for the attempt, captured as monotonic uptime at SESSION_ATTEMPT_STARTED.
     *
     * Evidence rows record `SystemClock.uptimeMillis()`, which is useless as a logcat `-T` bound.
     * Keeping the start uptime lets the exporter reconstruct an epoch window
     * (`now - (nowUptime - startUptime)`) so `logs/logcat.txt` covers this attempt instead of an
     * arbitrary tail that predates the scene.
     */
    private var attemptStartedAtUptimeMs = 0L
    private var latestGeometryVersion = -1L

    fun setPixelCopyGateObserver(observer: ((RecognitionPixelCopyGateEvent) -> Unit)?) {
        synchronized(lock) { pixelCopyGateObserver = observer }
    }

    private fun emitPixelCopyGateEvent(event: RecognitionPixelCopyGateEvent) {
        val observer = synchronized(lock) { pixelCopyGateObserver }
        observer?.invoke(event)
    }

    fun beginAttempt(
        identity: RecognitionEvidenceIdentity,
        directResultMode: Boolean = false,
    ) {
        synchronized(lock) {
            activeGeneration++
            eventSink?.flush()
            eventSink?.dispose()
            activeIdentity = identity
            activeAttempt = store.begin(identity)
            eventSink = RecognitionEvidenceEventSink(requireNotNull(activeAttempt).directory, clockMs)
            stageStatuses.clear()
            recordedStageTimelineCount = 0
            RecognitionSceneStage.entries.forEach { stage ->
                stageStatuses[stage] = RecognitionEvidenceStageStatus(stage, "NOT_REACHED")
            }
            captureRows.clear()
            motionCapturedStages.clear()
            checkpointStatuses.clear()
            RecognitionEvidenceCapturePolicy.checkpointIds.forEach { checkpointId ->
                checkpointStatuses[checkpointId] = RecognitionEvidenceCheckpointSnapshot(
                    id = checkpointId,
                    stage = RecognitionEvidenceCapturePolicy.checkpointStage(checkpointId)?.name
                        ?: if (checkpointId == "KF00") "HOME" else "IDENTIFY",
                    status = RecognitionEvidenceCapturePolicy.initialCheckpointStatus(checkpointId, directResultMode),
                    reason = RecognitionEvidenceCapturePolicy.initialCheckpointReason(checkpointId),
                )
            }
            pendingVisualCheckpoints.clear()
            blockedCaptureStages.clear()
            lastHeartbeatMs = Long.MIN_VALUE
            frameSequence = 0L
            screenshotRequestCount = 0
            screenshotSuccessCount = 0
            screenshotFailureCount = 0
            motionRequestCount = 0
            pixelCopyInFlight = false
            pixelCopySuspendedReason = null
            firstFrameTimestampMs = null
            latestSceneElapsedMs = 0L
            attemptStartedAtUptimeMs = SystemClock.uptimeMillis()
            latestGeometryVersion = -1L
            droppedSampleCaptureCount = 0L
        }
        record(
            type = "SESSION_ATTEMPT_STARTED",
            fileName = "recognition_events.jsonl",
            payload = mapOf(
                "sessionIdHash" to sha256(identity.sessionId),
                "attemptIdHash" to sha256(identity.attemptId),
                "imageIdHash" to sha256(identity.imageId),
                "photoSha256" to identity.photoSha256,
                "sourceSha" to BuildConfig.SOURCE_REVISION,
                "buildType" to BuildConfig.BUILD_TYPE,
            ),
        )
    }

    fun recordStageEvent(event: RecognitionSceneStageEvent) {
        val identity = activeIdentity ?: return
        if (identity.sessionId != event.sessionId || identity.attemptId != event.attemptId) return
        synchronized(lock) {
            latestSceneElapsedMs = maxOf(latestSceneElapsedMs, event.sceneElapsedMs)
            latestGeometryVersion = event.geometryVersion
            if (event.stage == RecognitionSceneStage.PHOTO_STABLE &&
                event.action == RecognitionSceneStageEventAction.ENTERED && firstFrameTimestampMs == null
            ) firstFrameTimestampMs = SystemClock.uptimeMillis()
            val previous = stageStatuses[event.stage] ?: RecognitionEvidenceStageStatus(event.stage, "NOT_REACHED")
            stageStatuses[event.stage] = when (event.action) {
                RecognitionSceneStageEventAction.ENTERED -> previous.copy(
                    status = "ENTERED",
                    enteredAtSceneMs = event.sceneElapsedMs,
                    lastWaitingReason = null,
                )
                RecognitionSceneStageEventAction.EXITED -> previous.copy(
                    status = "COMPLETED",
                    exitedAtSceneMs = event.sceneElapsedMs,
                    lastWaitingReason = null,
                )
                RecognitionSceneStageEventAction.BLOCKED -> previous.copy(
                    status = "BLOCKED",
                    lastWaitingReason = event.waitingReason,
                )
            }
        }
        val payload = event.toEvidencePayload()
        record("SCENE_STAGE_${event.action.name}", "recognition_events.jsonl", payload)
        record("SCENE_STAGE_${event.action.name}", "stage_timeline.jsonl", payload)
    }

    fun recordStageTimeline(entries: List<RecognitionSceneStageTraceEntry>) {
        val pending = synchronized(lock) {
            val newEntries = entries.drop(recordedStageTimelineCount.coerceAtMost(entries.size))
            recordedStageTimelineCount = maxOf(recordedStageTimelineCount, entries.size)
            newEntries
        }
        pending.forEach { entry ->
            record(
                type = "SCENE_STAGE_TRACE_ENTRY",
                fileName = "stage_timeline.jsonl",
                payload = entry.toJsonObject().toMap(),
            )
        }
    }

    fun recordEnergyEvent(
        event: EnergyEvent,
        accepted: Boolean,
        taskEnergyMergedBeforeEvent: Boolean = false,
    ) {
        val merged = event.feedback == EnergyFeedback.RETURN && accepted && event.level >= .999f
        val taskState = RecognitionTaskFilamentState.fromEvent(
            event,
            taskEnergyMerged = taskEnergyMergedBeforeEvent || merged,
        )
        val payload = energyPayload(event) + mapOf(
            "controllerAccepted" to accepted,
            "taskFilamentState" to taskState?.let {
                mapOf(
                    "phase" to it.phase.name,
                    "taskId" to it.taskId,
                    "taskPathId" to it.taskPathId,
                    "pStarPathId" to it.pStarPathId,
                    "sessionId" to it.sessionId,
                    "attemptId" to it.attemptId,
                    "imageId" to it.imageId,
                    "maskSha256" to it.maskSha256,
                    "maskVersion" to it.maskVersion,
                    "geometryVersion" to it.geometryVersion,
                    "pathGeometryVersion" to it.pathGeometryVersion,
                    "eventSequence" to it.eventSequence,
                    "releaseProgress" to it.releaseProgress,
                    "contactProgress" to it.contactProgress,
                    "returnProgress" to it.returnProgress,
                    "taskAlpha" to it.taskAlpha,
                )
            },
        )
        record("TASK_WATERLIGHT_EVENT", "waterlight_paths.jsonl", payload)
        if (merged) {
            record(
                "TASK_ENERGY_MERGED",
                "recognition_events.jsonl",
                payload + mapOf(
                    "mergeEvent" to "TASK_ENERGY_MERGED",
                    "taskPathId" to event.pathId,
                    "pStarPathId" to event.pathId,
                    "maskSha256" to event.pathMaskSha256,
                    "geometryVersion" to event.pathGeometryVersion,
                    "eventSequence" to event.eventSequence,
                ),
            )
        }
        if (event.feedback == EnergyFeedback.TRANSLATE && accepted && taskEnergyMergedBeforeEvent) {
            record(
                "ORB_DISSOLVE",
                "recognition_events.jsonl",
                payload + mapOf(
                    "dissolveEvent" to "ORB_DISSOLVE",
                    "sourceEvent" to "ORB_TO_GLYPH_ACCEPTED",
                    "taskEnergyMerged" to taskEnergyMergedBeforeEvent,
                ),
            )
        }
    }

    fun recordEnergyEventRejection(
        frame: RecognitionSceneFrame,
        event: EnergyEvent,
        reason: EnergyEventRejectionReason,
        modelGates: RecognitionSceneModelGates,
    ) {
        record(
            type = "ENERGY_EVENT_REJECTED",
            fileName = "waterlight_paths.jsonl",
            payload = energyPayload(event) + mapOf(
                "stage" to frame.stage.name,
                "stageProgress" to frame.stageProgress,
                "feedback" to event.feedback.name,
                "pathId" to event.pathId,
                "geometryVersion" to event.geometryVersion,
                "maskSha256" to event.pathMaskSha256,
                "eventSequence" to event.eventSequence,
                "sessionIdHash" to sha256(event.sessionId),
                "attemptIdHash" to sha256(event.attemptId),
                "imageIdHash" to sha256(event.imageId),
                "modelGates" to mapOf(
                    "detector" to modelGates.detector.name,
                    "classifier" to modelGates.classifier.name,
                    "magicTouch" to modelGates.magicTouch.name,
                    "mask" to modelGates.mask.name,
                    "geometry" to modelGates.geometry.name,
                    "waitingReason" to modelGates.waitingReason,
                ),
                "rejectionReason" to reason.name,
            ),
        )
    }

    /**
     * Explains why `logs/result_handoff.jsonl` carries no substage events for this Attempt.
     *
     * The substage chain (PHOTO_SETTLE / RESULT_SCENE_HANDOFF / RESULT_INFO_ARRIVAL /
     * RESULT_SCENE_STABLE / NAME_STABLE) is emitted by the Result screen's `onResultHandoffEvent`
     * callback, which only runs when the scene continues past ORB_RETURN. In DIRECT_RESULT_MODE_V1
     * the scene intentionally holds at ORB_RETURN, so that chain never executes — the file was
     * previously absent with no explanation, which reads as evidence loss even though nothing was
     * lost. This row makes the skip explicit and machine-checkable.
     */
    fun recordResultHandoffSkipped(
        mode: String,
        stage: RecognitionSceneStage,
        sceneElapsedMs: Long,
        reasonCode: String,
        resultDelivered: Boolean,
        speciesNamePresent: Boolean,
    ) {
        record(
            "RESULT_HANDOFF_SKIPPED_BY_DELIVERY_MODE",
            "result_handoff.jsonl",
            mapOf(
                "deliveryMode" to mode,
                "terminalStage" to stage.name,
                "sceneElapsedMs" to sceneElapsedMs,
                "reasonCode" to reasonCode,
                "resultDelivered" to resultDelivered,
                "speciesNamePresent" to speciesNamePresent,
                "substageChainExecuted" to false,
            ),
        )
    }

    fun recordResultHandoff(event: RecognitionResultHandoffEvent, accepted: Boolean, reason: String?) {
        record(
            "RESULT_HANDOFF_${event.substage.name}",
            "result_handoff.jsonl",
            mapOf(
                "sessionIdHash" to sha256(event.identity.sessionId),
                "attemptIdHash" to sha256(event.identity.attemptId),
                "imageIdHash" to sha256(event.identity.imageId),
                "stage" to event.stage.name,
                "substage" to event.substage.name,
                "eventSequence" to event.eventSequence,
                "monotonicTimestampMs" to event.monotonicTimestampMs,
                "geometryVersion" to event.geometryVersion,
                "pathId" to event.pathId,
                "pStarNormalizedSource" to event.pStarNormalizedSource?.let { listOf(it.x, it.y) },
                "maskSha256" to event.maskSha256,
                "maskVersion" to event.maskVersion,
                "pathGeometryVersion" to event.pathGeometryVersion,
                "pathSegments" to event.pathSegments.map { segment ->
                    mapOf(
                        "start" to listOf(segment.start.x, segment.start.y),
                        "control1" to listOf(segment.control1.x, segment.control1.y),
                        "control2" to listOf(segment.control2.x, segment.control2.y),
                        "end" to listOf(segment.end.x, segment.end.y),
                        "coordinateSpace" to segment.coordinateSpace,
                    )
                },
                "source" to event.source,
                "target" to event.target,
                "feedback" to event.feedback,
                "progress" to event.progress,
                "renderStatus" to event.renderStatus,
                "accepted" to accepted,
                "rejectionReason" to reason,
                "resultIdentity" to event.resultIdentity,
            ),
        )
    }

    fun recordResultInfoEntranceCheckpoint(
        checkpoint: String,
        identity: RecognitionSceneIdentity,
        resultIdentity: String,
        stage: RecognitionSceneStage,
        stageProgress: Float,
        entranceProgress: Float,
        geometryVersion: Long,
        drawPassSequence: Long? = null,
        renderStatus: String,
    ) {
        record(
            type = checkpoint,
            fileName = "result_handoff.jsonl",
            payload = mapOf(
                "sessionIdHash" to sha256(identity.sessionId),
                "attemptIdHash" to sha256(identity.attemptId),
                "imageIdHash" to sha256(identity.imageId),
                "resultIdentity" to resultIdentity,
                "stage" to stage.name,
                "stageProgress" to stageProgress,
                "infoEntranceProgress" to entranceProgress,
                "geometryVersion" to geometryVersion,
                "drawPassSequence" to drawPassSequence,
                "renderStatus" to renderStatus,
            ),
        )
    }

    fun recordResultGeometryDiagnostic(
        identity: RecognitionSceneIdentity,
        failureReason: String?,
        geometryReady: Boolean,
        geometryVersion: Long,
        pathId: String?,
        maskSha256: String?,
        maskVersion: Long,
        resultIdentity: String?,
        gates: Map<String, Any?> = emptyMap(),
    ) {
        record(
            "RESULT_GEOMETRY_RESOLVED",
            "result_geometry_diagnostics.jsonl",
            mapOf(
                "sessionIdHash" to sha256(identity.sessionId),
                "attemptIdHash" to sha256(identity.attemptId),
                "imageIdHash" to sha256(identity.imageId),
                "photoSha256" to identity.photoSha256,
                "failureReason" to failureReason,
                "geometryReady" to geometryReady,
                "geometryVersion" to geometryVersion,
                "pathId" to pathId,
                "maskSha256" to maskSha256,
                "maskVersion" to maskVersion,
                "resultIdentity" to resultIdentity,
                "gates" to gates,
            ),
        )
    }

    fun recordModelState(
        stage: RecognitionSceneStage,
        sceneElapsedMs: Long,
        detectorStatus: String,
        classifierStatus: String,
        magicTouchStatus: String,
        maskStatus: String,
        waitingReason: String?,
        /**
         * Scene geometry fingerprint at this sample.
         *
         * Previously dropped from the row, which made the c644662f Evidence unreconcilable: stage
         * events carried a silent geometry change between FISH_GOLD_PEAK and ORB_RETURN with no
         * model-side sample to compare against.
         */
        geometryVersion: Long? = null,
        extra: Map<String, Any?> = emptyMap(),
    ) {
        record(
            "MODEL_RUNTIME_STATE",
            "model_inference.jsonl",
            mapOf(
                "stage" to stage.name,
                "sceneElapsedMs" to sceneElapsedMs,
                "detectorStatus" to detectorStatus,
                "classifierStatus" to classifierStatus,
                "magicTouchStatus" to magicTouchStatus,
                "maskStatus" to maskStatus,
                "geometryVersion" to geometryVersion,
                "waitingReason" to waitingReason,
            ) + extra,
            RecognitionEvidencePriority.SAMPLE,
        )
        if (waitingReason != null) heartbeat(stage, sceneElapsedMs, waitingReason)
    }

    /**
     * Records every scene-geometry fingerprint transition with both the previous and the new value.
     *
     * A geometry change invalidates the Mask contact path and can legitimately push reveal back to
     * ORB_ONLY. Once that happens the per-stage `MASK_GEOMETRY_INVALID` waiting reasons are only a
     * symptom; the causal transition must be auditable in a single row.
     */
    fun recordPhotoGeometryTransition(
        previousVersion: Long,
        nextVersion: Long,
        stage: RecognitionSceneStage,
        sceneElapsedMs: Long,
        source: String,
        detail: Map<String, Any?> = emptyMap(),
    ) {
        if (previousVersion == nextVersion) return
        record(
            "PHOTO_GEOMETRY_TRANSITION",
            "recognition_events.jsonl",
            mapOf(
                "stage" to stage.name,
                "sceneElapsedMs" to sceneElapsedMs,
                "previousGeometryVersion" to previousVersion,
                "nextGeometryVersion" to nextVersion,
                "source" to source,
            ) + detail,
        )
    }

    /**
     * Records which component field of the geometry fingerprint actually moved.
     *
     * The last real-device Evidence showed a jump between two unrelated hashes; a bare hash pair
     * cannot say whether the photo moved, the viewport resized, or two *different* fingerprints
     * (Processing transform vs Result Hero transform) were simply written into one counter. Only
     * field-level comparison distinguishes an actual geometry regression from a namespace mixing
     * bug, so every transition carries its decomposition.
     */
    fun recordPhotoGeometryChange(
        source: String,
        stage: RecognitionSceneStage,
        sceneElapsedMs: Long,
        previous: PhotoGeometryFingerprint?,
        next: PhotoGeometryFingerprint,
    ) {
        val changed = if (previous == null) listOf("NO_PREVIOUS_MEASUREMENT")
        else PhotoGeometryFingerprint.changedFields(previous, next)
        // A namespace flip is the "different fingerprint written into one counter" case, not a
        // layout regression. Flagging it separately keeps the transition auditable either way.
        val namespaceFlip = previous != null && previous.namespace != next.namespace
        recordPhotoGeometryTransition(
            previousVersion = previous?.version ?: 0L,
            nextVersion = next.version,
            stage = stage,
            sceneElapsedMs = sceneElapsedMs,
            source = source,
            detail = mapOf(
                "changedFields" to changed,
                "previousFingerprint" to previous?.toPayload(),
                "nextFingerprint" to next.toPayload(),
                "fromNamespace" to (previous?.namespace ?: "NONE"),
                "toNamespace" to next.namespace,
                "namespaceChanged" to namespaceFlip,
            ),
        )
    }

    fun recordMaskRuntime(
        status: String,
        trusted: Boolean,
        maskSha256: String?,
        maskVersion: Long?,
        geometryVersion: Long?,
        fallbackReason: String?,
        extra: Map<String, Any?> = emptyMap(),
    ) {
        record(
            "MASK_RUNTIME",
            "mask_runtime.jsonl",
            mapOf(
                "status" to status,
                "trusted" to trusted,
                "maskSha256" to maskSha256,
                "maskVersion" to maskVersion,
                "geometryVersion" to geometryVersion,
                "fallback" to if (trusted) "NONE" else "BBOX_ONLY",
                "fallbackReason" to fallbackReason,
            ) + extra,
        )
    }

    /** Queue one immutable MagicTouch PNG payload for production-file and Evidence persistence. */
    fun recordMaskArtifact(
        source: File, bitmap: Bitmap, expectedSha256: String,
        sceneIdentity: RecognitionSceneIdentity,
        /**
         * The one in-memory PNG payload already hashed by the caller. It is immutable, so the
         * worker can retain it without making another large copy on the recognition path.
         */
        preloadedBytes: ImmutableMaskBytes? = null,
        /** Alpha plane already extracted by the caller for this bitmap; identical values. */
        preloadedAlpha: ImmutableMaskBytes? = null,
    ): Boolean {
        if ((preloadedBytes == null && !source.isFile) || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return false
        val width = bitmap.width
        val height = bitmap.height
        val pixelCount = width * height
        val selected = synchronized(lock) {
            if (activeIdentity?.matches(sceneIdentity) == true) {
                Triple(activeAttempt, activeGeneration, eventSink)
            } else null
        } ?: return false
        val attempt = selected.first ?: return false
        val generation = selected.second
        val selectedSink = selected.third
        if (preloadedBytes == null && !source.isFile) {
            selectedSink?.markIncomplete("MASK_EVIDENCE_INPUT_SNAPSHOT_FAILED")
            return false
        }
        val retainedBytes = preloadedBytes?.size?.toLong() ?: source.length()
        if (!reserveMaskEvidenceBytes(retainedBytes)) {
            selectedSink?.markIncomplete("MASK_EVIDENCE_MEMORY_BUDGET_EXCEEDED")
            record(
                "MASK_EVIDENCE_MEMORY_BUDGET_EXCEEDED",
                "recognition_events.jsonl",
                mapOf("attemptId" to sceneIdentity.attemptId, "bytes" to retainedBytes),
                generation = generation,
            )
            return false
        }
        synchronized(lock) { pendingBitmapWrites++ }
        val accepted = runCatching {
            pixelIo.execute {
                var decodedBitmap: Bitmap? = null
                try {
                    val bytes = preloadedBytes?.copyToByteArray() ?: source.readBytes()
                    val actualSha = sha256(bytes)
                    check(actualSha.equals(expectedSha256, ignoreCase = true)) { "MASK_EVIDENCE_SHA_MISMATCH" }
                    val alpha = preloadedAlpha?.takeIf { it.size == pixelCount }?.copyToByteArray() ?: run {
                        val decoded = BitmapFactory.decodeByteArray(
                            bytes, 0, bytes.size, BitmapFactory.Options().apply { inScaled = false },
                        ) ?: error("MASK_EVIDENCE_PNG_DECODE_FAILED")
                        decodedBitmap = decoded
                        check(decoded.width == width && decoded.height == height) { "MASK_EVIDENCE_DIMENSIONS_MISMATCH" }
                        alphaFromBitmap(decoded)
                    }
                    val histogram = IntArray(256)
                    alpha.forEach { histogram[it.toInt() and 0xff]++ }
                    writeAtomically(source, bytes)
                    val folder = File(attempt.directory, "mask")
                    writeAtomically(File(folder, "original_mask.png"), bytes)
                    val statistics = JSONObject().put("maskSha256", actualSha)
                        .put("width", width).put("height", height)
                        .put("alphaMin", histogram.indexOfFirst { it > 0 })
                        .put("alphaMax", histogram.indexOfLast { it > 0 })
                        .put("alphaNonZeroCount", pixelCount - histogram[0])
                        .put("alphaAbove36Count", histogram.slice(37..255).sum())
                        .put("alphaAbove128Count", histogram.slice(129..255).sum())
                        .put("alphaAt128Count", histogram[128])
                        .put("alphaAtLeast128Count", histogram.slice(128..255).sum())
                        .put("alphaAt255Count", histogram[255])
                        .put("histogram", JSONArray(histogram.toList()))
                        .toString(2).toByteArray(Charsets.UTF_8)
                    writeAtomically(File(folder, "alpha_statistics.json"), statistics)
                } catch (failure: Throwable) {
                    selectedSink?.markIncomplete("MASK_EVIDENCE_WRITE_FAILED:${failure.javaClass.simpleName}")
                    record(
                        "MASK_EVIDENCE_WRITE_FAILED",
                        "recognition_events.jsonl",
                        mapOf("attemptId" to sceneIdentity.attemptId, "error" to failure.javaClass.name, "message" to failure.message),
                        generation = generation,
                    )
                } finally {
                    decodedBitmap?.takeIf { !it.isRecycled }?.recycle()
                    pendingMaskEvidenceBytes.addAndGet(-retainedBytes)
                    synchronized(lock) { pendingBitmapWrites = (pendingBitmapWrites - 1).coerceAtLeast(0) }
                }
            }
        }.isSuccess
        if (!accepted) {
            pendingMaskEvidenceBytes.addAndGet(-retainedBytes)
            synchronized(lock) { pendingBitmapWrites = (pendingBitmapWrites - 1).coerceAtLeast(0) }
            selectedSink?.markIncomplete("MASK_EVIDENCE_QUEUE_FULL")
            record(
                "MASK_EVIDENCE_QUEUE_FULL",
                "recognition_events.jsonl",
                mapOf("attemptId" to sceneIdentity.attemptId),
                generation = generation,
            )
        } else {
            record(
                "MASK_EVIDENCE_QUEUED",
                "recognition_events.jsonl",
                mapOf("attemptId" to sceneIdentity.attemptId, "maskSha256" to expectedSha256),
                generation = generation,
            )
        }
        return accepted
    }

    fun recordOrbRuntime(fileName: String, type: String, payload: Map<String, Any?>) {
        record(type, fileName, payload, RecognitionEvidencePriority.SAMPLE)
    }

    fun recordGateDiagnostic(type: String, payload: Map<String, Any?>) {
        record(type, "recognition_events.jsonl", payload, RecognitionEvidencePriority.CRITICAL)
    }

    /** Stores a platform presentation-fence receipt only for the active Attempt identity. */
    fun recordFramePresented(receipt: RecognitionFramePresentedReceipt): Boolean {
        val identityMatches = synchronized(lock) { activeIdentity?.matches(receipt.identity) == true }
        val accepted = identityMatches && receipt.isValid()
        recordGateDiagnostic(
            if (accepted) "FRAME_PRESENTED" else "FRAME_PRESENTATION_RECEIPT_REJECTED",
            mapOf(
                "receiptAccepted" to accepted,
                "rejectionReason" to when {
                    !identityMatches -> "SCENE_IDENTITY_NOT_ACTIVE"
                    !receipt.isValid() -> "INVALID_PRESENT_FENCE_RECEIPT"
                    else -> null
                },
                "attemptId" to receipt.identity.attemptId,
                "imageId" to receipt.identity.imageId,
                "photoSha256" to receipt.identity.photoSha256,
                "snapshotId" to receipt.snapshotId,
                "snapshotContentHash" to receipt.snapshotContentHash,
                "renderer" to receipt.renderer,
                "stage" to receipt.stage.name,
                "checkpointId" to receipt.checkpointId,
                "frameSequence" to receipt.frameSequence,
                "geometryVersion" to receipt.geometryVersion,
                "drawPassSequence" to receipt.drawPassSequence,
                "presentFenceSignalTimeNanos" to receipt.presentFenceSignalTimeNanos,
                "observedAtUptimeMs" to receipt.observedAtUptimeMs,
            ),
        )
        return accepted
    }

    /** Records a Compose Glyph draw submission without treating it as a visible platform frame. */
    fun recordGlyphDrawSubmitted(receipt: RecognitionGlyphDrawReceipt): Boolean {
        val identityMatches = synchronized(lock) { activeIdentity?.matches(receipt.identity) == true }
        val snapshotValid = (receipt.snapshotId == null && receipt.snapshotContentHash == null) ||
            (!receipt.snapshotId.isNullOrBlank() &&
                receipt.snapshotContentHash?.matches(Regex("(?i)^[a-f0-9]{64}$")) == true)
        val accepted = identityMatches && snapshotValid && receipt.speciesKey.isNotBlank() &&
            receipt.speciesName.isNotBlank() && receipt.pathId.isNotBlank() && receipt.geometryVersion > 0L &&
            receipt.renderedProgress.isFinite() && receipt.renderedProgress >= .999f &&
            receipt.fillPathDrawn && receipt.contourPathDrawn && receipt.drawPassSequence > 0L
        recordGateDiagnostic(
            if (accepted) "DRAW_SUBMITTED" else "DRAW_SUBMISSION_REJECTED",
            mapOf(
                "receiptAccepted" to accepted,
                "attemptId" to receipt.identity.attemptId,
                "imageId" to receipt.identity.imageId,
                "snapshotId" to receipt.snapshotId,
                "snapshotContentHash" to receipt.snapshotContentHash,
                "renderer" to "COMPOSE_TEXT_GLYPH",
                "stage" to RecognitionSceneStage.SPECIES_NAME_REVEAL.name,
                "checkpointId" to "KF18",
                "geometryVersion" to receipt.geometryVersion,
                "drawPassSequence" to receipt.drawPassSequence,
                "rejectionReason" to when {
                    !identityMatches -> "SCENE_IDENTITY_NOT_ACTIVE"
                    !snapshotValid -> "SNAPSHOT_IDENTITY_INVALID"
                    else -> "GLYPH_DRAW_RECEIPT_INVALID"
                },
            ),
        )
        return accepted
    }

    /** Records the repository outcome for the KF25 save tap without exporting the raw record id. */
    fun recordSaveOutcome(
        stage: RecognitionSceneStage,
        savedRecordId: String? = null,
        errorType: String? = null,
        errorMessage: String? = null,
    ) {
        val active = synchronized(lock) {
            val identity = activeIdentity ?: return@synchronized null
            identity to checkpointStatuses["KF25"]?.eventSequence
        } ?: return
        val accepted = !savedRecordId.isNullOrBlank()
        recordGateDiagnostic(
            if (accepted) "SAVE_RESULT_ACCEPTED" else "SAVE_FAILED",
            mapOf(
                "sessionIdHash" to sha256(active.first.sessionId),
                "attemptIdHash" to sha256(active.first.attemptId),
                "imageIdHash" to sha256(active.first.imageId),
                "stage" to stage.name,
                "checkpointId" to "KF25",
                "recordIdentityAccepted" to accepted,
                "savedRecordIdHash" to savedRecordId?.takeIf(String::isNotBlank)?.let(::sha256),
                "errorType" to errorType,
                "errorMessage" to errorMessage?.take(512),
                "eventSequence" to active.second,
            ),
        )
    }

    /** Stores the GPU host receipt in the existing bounded evidence stream. */
    fun recordGpuRenderResult(
        identity: RecognitionSceneIdentity,
        payload: Map<String, Any?>,
    ): Boolean {
        val geometry = (payload["geometryVersion"] as? Number)?.toLong()
        val (identityMatches, expectedGeometry) = synchronized(lock) {
            (activeIdentity?.matches(identity) == true) to latestGeometryVersion
        }
        val reason = when {
            !identityMatches -> "SCENE_IDENTITY_NOT_ACTIVE"
            expectedGeometry >= 0L && geometry != expectedGeometry -> "GEOMETRY_VERSION_NOT_ACTIVE"
            else -> null
        }
        val reasonPayload = if (reason == null) emptyMap() else mapOf(
            "receiptAccepted" to false,
            "receiptRejectionReason" to reason,
            "receivedSessionIdHash" to sha256(identity.sessionId),
            "receivedAttemptIdHash" to sha256(identity.attemptId),
            "receivedPhotoIdentityHash" to sha256(identity.imageId),
        )
        val ownerAccepted = payload["ownerAccepted"] == true
        val failureReason = payload["failureReason"]?.toString()?.takeIf(String::isNotBlank)
        val eventType = payload["eventType"]?.toString()?.takeIf(String::isNotBlank) ?: when {
            reason != null -> "GPU_RENDER_RECEIPT_REJECTED"
            failureReason?.contains("CONTEXT_LOST", ignoreCase = true) == true -> "GPU_CONTEXT_LOST"
            failureReason?.contains("SURFACE", ignoreCase = true) == true -> "SURFACE_NOT_READY"
            ownerAccepted -> "GPU_RENDER_ACTIVE"
            payload.values.any { it == "FAIL" } -> "GPU_RENDER_FAILED"
            else -> "GPU_RENDER_SUPPRESSED"
        }
        val priority = if (
            reason != null || failureReason != null || payload.values.any { it == "FAIL" } ||
            eventType in setOf("FIRST_FRAME_ACCEPTED", "FIRST_FRAME_REJECTED", "FALLBACK_ACTIVE", "GPU_CONTEXT_LOST", "SURFACE_NOT_READY")
        ) RecognitionEvidencePriority.CRITICAL else RecognitionEvidencePriority.SAMPLE
        val queued = record(
            type = eventType,
            fileName = "gpu_trace.jsonl",
            payload = payload + reasonPayload + mapOf("receiptAccepted" to (reason == null)),
            priority = priority,
        )
        return queued != null
    }

    fun recordHeartbeat(frame: RecognitionSceneFrame) {
        val waiting = frame.modelGates.waitingReason ?: return
        heartbeat(frame.stage, frame.sceneElapsedMs, waiting)
    }

    /** Called after drawWithContent; starts independent evidence capture without claiming presentation. */
    fun onDrawSubmitted(
        window: Window?,
        frame: RecognitionSceneFrame,
        latestFrame: () -> RecognitionSceneFrame?,
        resultSceneStable: Boolean = false,
        allowPixelCopyCapture: Boolean = false,
    ) {
        if (!allowPixelCopyCapture || window == null || frame.geometryVersion <= 0L) return
        val isCurrentFrame = synchronized(lock) {
            activeIdentity?.matches(frame.identity) == true && pixelCopySuspendedReason == null
        }
        if (!isCurrentFrame) return
        recordGateDiagnostic(
            "DRAW_SUBMITTED",
            mapOf(
                "attemptId" to frame.identity.attemptId,
                "imageId" to frame.identity.imageId,
                "renderer" to "RECOGNITION_SCENE_LAYER",
                "stage" to frame.stage.name,
                "geometryVersion" to frame.geometryVersion,
                "sceneEventSequence" to frame.eventSequence,
            ),
        )
        synchronized(lock) {
            latestGeometryVersion = frame.geometryVersion
            latestSceneElapsedMs = maxOf(latestSceneElapsedMs, frame.sceneElapsedMs)
        }
        RecognitionEvidenceCapturePolicy.checkpointsPresented(frame).forEach(::queueVisualCheckpoint)
        val readyCheckpoint = synchronized(lock) {
            markStaleCheckpointsMissingLocked(frame.stage)
            pendingVisualCheckpoints.firstOrNull { it.stage == frame.stage }
        }
        if (readyCheckpoint != null) {
            val handled = requestCapture(
                window = window,
                frame = frame,
                latestFrame = latestFrame,
                captureType = "VISUAL_CHECKPOINT",
                directoryName = "checkpoints",
                priority = "KEY",
                checkpointId = readyCheckpoint.id,
            )
            if (handled) synchronized(lock) {
                pendingVisualCheckpoints.removeAll { it.id == readyCheckpoint.id }
            }
            return
        }
        val firstBlockedFrame = synchronized(lock) {
            val alreadyCaptured = frame.stage in blockedCaptureStages
            val shouldCapture = RecognitionEvidenceCapturePolicy.isFirstBlockedFrame(frame, alreadyCaptured)
            if (shouldCapture) blockedCaptureStages += frame.stage
            shouldCapture
        }
        if (firstBlockedFrame) {
            val handled = requestCapture(
                window = window,
                frame = frame,
                latestFrame = latestFrame,
                captureType = "GATE_BLOCKED",
                directoryName = "anomalies",
                priority = "KEY",
            )
            if (!handled) synchronized(lock) { blockedCaptureStages.remove(frame.stage) }
            return
        }
        // Optional motion support is one actual midpoint frame per progressing Stage.
        // It is never periodic and is skipped whenever a KF checkpoint is queued.
        val visibleMotion = RecognitionEvidenceCapturePolicy.shouldCaptureMotion(
            paused = frame.paused,
            runState = frame.modelGates.runState,
            waitingReason = frame.modelGates.waitingReason,
            stage = frame.stage,
            stageProgress = frame.stageProgress,
        )
        val shouldCaptureMotion = synchronized(lock) {
            visibleMotion && pendingVisualCheckpoints.isEmpty() &&
                motionRequestCount < MAX_MOTION_SAMPLES && motionCapturedStages.add(frame.stage)
        }
        if (shouldCaptureMotion) {
            synchronized(lock) { motionRequestCount++ }
            requestCapture(window, frame, latestFrame, "MOTION_SAMPLE", "motion_samples", priority = "SAMPLE")
        }
    }

    fun recordResultFirstPresented(sceneElapsedMs: Long, geometryVersion: Long, resultIdentity: String?) {
        synchronized(lock) { latestGeometryVersion = geometryVersion }
        record(
            "RESULT_FIRST_PRESENTED",
            "result_handoff.jsonl",
            mapOf(
                "sceneElapsedMs" to sceneElapsedMs,
                "geometryVersion" to geometryVersion,
                "resultIdentity" to resultIdentity,
            ),
        )
    }

    fun activeAttemptDirectory(): File? = synchronized(lock) { activeAttempt?.directory }
    fun exportIdentity(): RecognitionEvidenceIdentity? = synchronized(lock) { activeIdentity }

    fun flush(timeoutMs: Long = DEFAULT_FLUSH_TIMEOUT_MS): Boolean {
        val clampedTimeoutMs = timeoutMs.coerceIn(1L, MAX_FLUSH_TIMEOUT_MS)
        val deadline = clockMs() + clampedTimeoutMs
        val pixelCopyDeadline = deadline
        val pixelCopyDrained = captureLock.withLock {
            var remaining = pixelCopyDeadline - clockMs()
            while (pendingCaptures > 0 && remaining > 0L) {
                capturesIdle.awaitNanos(TimeUnit.MILLISECONDS.toNanos(remaining))
                remaining = pixelCopyDeadline - clockMs()
            }
            pendingCaptures == 0
        }
        if (!pixelCopyDrained) {
            eventSink?.markIncomplete("PIXELCOPY_FLUSH_TIMEOUT")
        }
        val pixelIoWaitMs = (deadline - clockMs()).coerceAtLeast(DEFAULT_TAIL_FLUSH_WAIT_MS)
        val pixelWritesDrained = pixelIo.flush(pixelIoWaitMs)
        if (!pixelWritesDrained) {
            val reason = "PIXEL_WRITE_FLUSH_TIMEOUT_OR_FAILURE"
            eventSink?.markIncomplete(reason)
        }
        val sinkWaitMs = (deadline - clockMs()).coerceAtLeast(DEFAULT_TAIL_FLUSH_WAIT_MS)
            .coerceAtMost(RecognitionEvidenceEventSink.DEFAULT_FLUSH_TIMEOUT_MS)
        val eventsDrained = eventSink?.flush(sinkWaitMs) ?: true
        return pixelCopyDrained && pixelWritesDrained && eventsDrained
    }

    /**
     * Produces a frozen, isolated directory snapshot of logs, frames, and summary metadata.
     * Pending PixelCopy / EventSink timeouts are degraded cleanly into [degradedReasons] without failing.
     */
    internal fun createImmutableExportSnapshot(
        stagingDirectory: File,
        flushTimeoutMs: Long = DEFAULT_FLUSH_TIMEOUT_MS,
    ): RecognitionEvidenceExportSnapshot? {
        flush(flushTimeoutMs)
        val exportStart = synchronized(lock) {
            val attempt = activeAttempt ?: return null
            finalizeCheckpointStatusesLocked()
            ExportStart(
                attempt = attempt,
                sink = eventSink,
                identity = activeIdentity,
                summary = summaryJson(),
                captureIndex = captureIndexJson(),
                checkpointIndex = checkpointIndexJsonLocked(),
            )
        }
        val attempt = exportStart.attempt
        val sink = exportStart.sink

        val degradedReasons = mutableListOf<String>()
        val targetLogs = File(stagingDirectory, "logs").apply { mkdirs() }
        val logSnapshot = sink?.snapshotLogsTo(
            targetLogsDir = targetLogs,
            flushTimeoutMs = minOf(flushTimeoutMs.coerceAtLeast(1L), RecognitionEvidenceEventSink.DEFAULT_FLUSH_TIMEOUT_MS),
        )
        if (logSnapshot?.sizeCapReached == true) {
            degradedReasons += "LOG_SNAPSHOT_SIZE_CAP_REACHED:${logSnapshot.truncatedFiles.joinToString(",")}"
        }

        return run {
            val identity = exportStart.identity
            val summary = exportStart.summary
            val captureIndex = exportStart.captureIndex
            val checkpointIndex = exportStart.checkpointIndex
            val sessionIdentitySource = attempt.file("session/session_identity.json")
            if (sessionIdentitySource.isFile) {
                val targetIdentity = File(stagingDirectory, "session/session_identity.json")
                targetIdentity.parentFile?.mkdirs()
                sessionIdentitySource.copyTo(targetIdentity, overwrite = true)
            }
            val framesSourceRoot = File(attempt.directory, "frames")
            var copiedFrameBytes = 0L
            var droppedSamples = 0L
            var missingKeyFrames = 0
            val captureRowsByPath = buildMap {
                for (index in 0 until captureIndex.length()) {
                    val row = captureIndex.optJSONObject(index) ?: continue
                    val path = row.optString("relativePath").takeIf(String::isNotBlank) ?: continue
                    put(path, row)
                }
            }
            val frameFiles = framesSourceRoot.walkTopDown().filter(File::isFile).toList()
            val indexedFrames = frameFiles.mapNotNull { source ->
                val rel = source.relativeTo(attempt.directory).invariantSeparatorsPath
                captureRowsByPath[rel]?.let { row -> Triple(source, rel, row) }
            }
            // Preserve every accepted checkpoint frame, even if the optional-frame budget
            // is exceeded. Only SAMPLE captures may be dropped to satisfy the archive cap.
            val orderedFrames = indexedFrames.sortedWith(
                compareBy<Triple<File, String, JSONObject>> { it.third.optString("priority") == "SAMPLE" }
                    .thenBy { it.second },
            )
            for ((sourceFrame, rel, row) in orderedFrames) {
                val size = sourceFrame.length()
                val isSample = row.optString("priority") == "SAMPLE"
                if (isSample && copiedFrameBytes + size > MAX_EXPORT_FRAMES_BYTES) {
                    row.put("pixelCopyStatus", "DROPPED_SAMPLE_SNAPSHOT_BUDGET")
                        .put("dropReason", "EXPORT_SNAPSHOT_FRAME_BUDGET")
                    droppedSamples++
                    continue
                }
                val destFrame = File(stagingDirectory, rel)
                destFrame.parentFile?.mkdirs()
                sourceFrame.copyTo(destFrame, overwrite = true)
                copiedFrameBytes += size
            }
            var missingFrameCount = 0
            captureRowsByPath.forEach { (path, row) ->
                if (row.optString("pixelCopyStatus") != "SUCCESS") return@forEach
                if (File(attempt.directory, path).isFile) return@forEach
                row.put("pixelCopyStatus", "CAPTURE_FAILED")
                    .put("failureReason", "FRAME_FILE_MISSING_FROM_ACTIVE_ATTEMPT")
                missingFrameCount++
                val captureId = row.optString("captureId")
                for (index in 0 until checkpointIndex.length()) {
                    val checkpoint = checkpointIndex.optJSONObject(index) ?: continue
                    if (checkpoint.optString("captureId") == captureId) {
                        checkpoint.put("status", "CAPTURE_FAILED")
                            .put("reason", "FRAME_FILE_MISSING_FROM_ACTIVE_ATTEMPT")
                    }
                }
            }
            val keyFrameBudgetExceededBytes = (copiedFrameBytes - MAX_EXPORT_FRAMES_BYTES).coerceAtLeast(0L)
            if (droppedSamples > 0L) {
                degradedReasons += "OPTIONAL_SAMPLE_FRAMES_DROPPED_AT_SNAPSHOT:$droppedSamples"
            }
            if (missingFrameCount > 0) {
                sink?.markIncomplete("FRAME_FILE_MISSING_FROM_ACTIVE_ATTEMPT:$missingFrameCount")
                degradedReasons += "FRAME_FILE_MISSING_FROM_ACTIVE_ATTEMPT:$missingFrameCount"
            }
            if (keyFrameBudgetExceededBytes > 0L) {
                sink?.markIncomplete("KEYFRAME_FRAME_BUDGET_EXCEEDED:$keyFrameBudgetExceededBytes")
                degradedReasons += "KEYFRAME_FRAME_BUDGET_EXCEEDED:$keyFrameBudgetExceededBytes"
            }
            val maskSource = File(attempt.directory, "mask")
            maskSource.listFiles()?.filter(File::isFile)?.forEach { sourceMask ->
                val destMask = File(stagingDirectory, "mask/${sourceMask.name}")
                destMask.parentFile?.mkdirs()
                sourceMask.copyTo(destMask, overwrite = true)
            }
            val glyphEvidence = copyGlyphRuntimeEvidence(attempt.directory, stagingDirectory)
            if (glyphEvidence.omitted.isNotEmpty()) {
                degradedReasons += "GLYPH_RUNTIME_EVIDENCE_OMITTED:${glyphEvidence.omitted.size}"
            }
            val finalDiagnostics = sink?.diagnostics()
                ?: RecognitionEvidenceQueueDiagnostics(0L, 0L, 0L, emptyList(), 0L)
            val refreshedSummary = JSONObject(summary.toString())
            refreshedSummary.put("droppedSampleCaptureCount", summary.optLong("droppedSampleCaptureCount") + droppedSamples)
                .put("snapshotFrameBytes", copiedFrameBytes)
                .put("snapshotFrameBudgetBytes", MAX_EXPORT_FRAMES_BYTES)
                .put("screenshotFailureCount", summary.optInt("screenshotFailureCount") + missingFrameCount)
                .put("checkpointCapturedCount", checkpointStatusCount(checkpointIndex, "CAPTURED"))
                .put("checkpointMissingCount", checkpointStatusCount(checkpointIndex, "MISSING"))
                .put("checkpointNotReachedCount", checkpointStatusCount(checkpointIndex, "NOT_REACHED"))
                .put("checkpointCaptureFailedCount", checkpointStatusCount(checkpointIndex, "CAPTURE_FAILED"))
                .put("glyphRuntimeEvidenceFileCount", glyphEvidence.copied.size)
                .put("glyphRuntimeEvidenceBytes", glyphEvidence.bytes)
                .put("glyphRuntimeEvidenceOmittedCount", glyphEvidence.omitted.size)
            RecognitionEvidenceExportSnapshot(
                attemptDirectory = attempt.directory,
                identity = identity,
                summary = refreshedSummary,
                captureIndex = captureIndex,
                checkpointIndex = checkpointIndex,
                queueDiagnostics = finalDiagnostics,
                degradedReasons = (degradedReasons + finalDiagnostics.incompleteReasons).distinct(),
            )
        }
    }

    private data class ExportStart(
        val attempt: RecognitionSessionEvidenceStore.AttemptStore,
        val sink: RecognitionEvidenceEventSink?,
        val identity: RecognitionEvidenceIdentity?,
        val summary: JSONObject,
        val captureIndex: JSONArray,
        val checkpointIndex: JSONArray,
    )

    private data class GlyphEvidenceCopyResult(
        val copied: List<String>,
        val omitted: List<String>,
        val bytes: Long,
    )

    /** Copies bounded renderer manifests/logs plus only the three named surface proof PNGs. */
    private fun copyGlyphRuntimeEvidence(attemptDirectory: File, stagingDirectory: File): GlyphEvidenceCopyResult {
        val sourceRoot = File(attemptDirectory, "transition/glyph_runtime")
        if (!sourceRoot.isDirectory) return GlyphEvidenceCopyResult(emptyList(), emptyList(), 0L)
        val proofImages = setOf(
            "t0_surface_proof.png",
            "orb_dissolve_surface_proof.png",
            "glyph_name_stable_surface_proof.png",
        )
        val manifest = JSONObject()
        val copied = JSONArray()
        val omitted = JSONArray()
        var totalBytes = 0L
        val copiedPaths = mutableListOf<String>()
        val omittedPaths = mutableListOf<String>()
        sourceRoot.walkTopDown().filter(File::isFile).sortedBy { it.absolutePath }.forEach { source ->
            val relative = source.relativeTo(attemptDirectory).invariantSeparatorsPath
            val fileName = source.name
            val extension = fileName.substringAfterLast('.', "").lowercase()
            val isProofImage = fileName in proofImages
            val isRuntimeRecord = extension in setOf("json", "jsonl", "csv", "md", "txt")
            if (!isProofImage && !isRuntimeRecord) return@forEach
            val size = source.length()
            val perFileLimit = if (isProofImage) MAX_GLYPH_PROOF_IMAGE_BYTES else MAX_GLYPH_RUNTIME_RECORD_BYTES
            val canonicalSource = runCatching { source.canonicalFile }.getOrNull()
            if (canonicalSource == null || !canonicalSource.path.startsWith(sourceRoot.canonicalPath + File.separator)) {
                omittedPaths += relative
                omitted.put(JSONObject().put("path", relative).put("reason", "PATH_OUTSIDE_GLYPH_RUNTIME_ROOT"))
                return@forEach
            }
            if (size > perFileLimit || totalBytes + size > MAX_GLYPH_RUNTIME_EXPORT_BYTES) {
                omittedPaths += relative
                omitted.put(JSONObject().put("path", relative).put("bytes", size).put("reason", "GLYPH_RUNTIME_EVIDENCE_SIZE_CAP"))
                return@forEach
            }
            val target = File(stagingDirectory, relative)
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
            totalBytes += size
            copiedPaths += relative
            copied.put(JSONObject().put("path", relative).put("bytes", size).put("sha256", target.sha256()))
        }
        manifest.put("schemaVersion", 1)
            .put("source", "active_attempt/transition/glyph_runtime")
            .put("maxBytes", MAX_GLYPH_RUNTIME_EXPORT_BYTES)
            .put("copiedBytes", totalBytes)
            .put("copied", copied)
            .put("omitted", omitted)
        val destinationManifest = File(stagingDirectory, "transition/glyph_runtime/evidence_copy_manifest.json")
        destinationManifest.parentFile?.mkdirs()
        destinationManifest.writeText(manifest.toString(2) + "\n", Charsets.UTF_8)
        return GlyphEvidenceCopyResult(copiedPaths, omittedPaths, totalBytes)
    }

    fun diagnostics(): RecognitionEvidenceQueueDiagnostics = eventSink?.diagnostics()
        ?: RecognitionEvidenceQueueDiagnostics(0, 0, 0, listOf("ATTEMPT_NOT_STARTED"), 0)

    fun summaryJson(): JSONObject = synchronized(lock) {
        val sinkStatus = eventSink?.diagnostics()
        val resultEvidenceStatus = resultEvidenceStatusSnapshotLocked()
        val stageArray = JSONArray()
        stageStatuses.values.forEach { status ->
            stageArray.put(
                JSONObject()
                    .put("stage", status.stage.name)
                    .put("status", status.status)
                    .put("enteredAtSceneMs", status.enteredAtSceneMs)
                    .put("exitedAtSceneMs", status.exitedAtSceneMs)
                    .put("lastWaitingReason", status.lastWaitingReason),
            )
        }
        JSONObject()
            .put("schemaVersion", 1)
            .put("sessionIdHash", activeIdentity?.let { sha256(it.sessionId) })
            .put("attemptIdHash", activeIdentity?.let { sha256(it.attemptId) })
            .put("imageIdHash", activeIdentity?.let { sha256(it.imageId) })
            .put("photoSha256", activeIdentity?.photoSha256)
            .put("resultEvidenceStatus", resultEvidenceStatus.status)
            .put("resultEvidenceMissingReason", resultEvidenceStatus.missingReason ?: JSONObject.NULL)
            .put("firstFrameTimestampMs", firstFrameTimestampMs ?: -1L)
            .put("attemptStartedAtUptimeMs", attemptStartedAtUptimeMs)
            .put("recognitionDurationMs", latestSceneElapsedMs)
            .put("stageStatuses", stageArray)
            .put("completedStageCount", stageStatuses.values.count { it.status == "COMPLETED" })
            .put("stageCount", RecognitionSceneStage.entries.size)
            .put("screenshotRequestCount", screenshotRequestCount)
            .put("screenshotSuccessCount", screenshotSuccessCount)
            .put("screenshotFailureCount", screenshotFailureCount)
            .put("droppedSampleCaptureCount", droppedSampleCaptureCount)
            .put("screenshotEncoding", if (losslessVisualEvidence) "PNG_LOSSLESS" else "CHECKPOINT_PNG_MOTION_WEBP_Q90")
            .put("checkpointCount", checkpointStatuses.size)
            .put("checkpointCapturedCount", checkpointStatuses.values.count { it.status == "CAPTURED" })
            .put("checkpointMissingCount", checkpointStatuses.values.count { it.status == "MISSING" })
            .put("checkpointNotReachedCount", checkpointStatuses.values.count { it.status == "NOT_REACHED" })
            .put("eventCount", sinkStatus?.eventCount ?: 0L)
            .put("droppedCriticalEventCount", sinkStatus?.droppedCriticalEvents ?: 0L)
            .put("droppedSampleEventCount", sinkStatus?.droppedSampleEvents ?: 0L)
            .put("eventWriteFailureCount", sinkStatus?.writeFailures ?: 0L)
            .put("incompleteReasons", JSONArray(sinkStatus?.incompleteReasons.orEmpty()))
    }

    private fun resultEvidenceStatusSnapshotLocked(): RecognitionEvidenceResultStatusSnapshot =
        RecognitionEvidenceResultStatusPolicy.fromCaptureSnapshots(
            captureRows.map { row ->
                RecognitionEvidenceCaptureSnapshot(
                    stage = row.optString("stage"),
                    captureType = row.optString("captureType"),
                    pixelCopyStatus = row.optString("pixelCopyStatus"),
                    checkpointId = row.optString("checkpointId").takeIf(String::isNotBlank),
                )
            },
        )

    fun captureIndexJson(): JSONArray = synchronized(lock) { JSONArray(captureRows.map { JSONObject(it.toString()) }) }

    fun checkpointIndexJson(): JSONArray = synchronized(lock) { checkpointIndexJsonLocked() }

    /** KF25 is an optional save action; without a user tap it stays NOT_APPLICABLE. */
    fun requestSaveCheckpointCapture(
        stage: RecognitionSceneStage?,
        eventSequence: Long?,
    ): Boolean {
        val prepared = synchronized(lock) {
            val current = checkpointStatuses["KF25"] ?: return@synchronized false
            if (current.status == "NOT_APPLICABLE") {
                checkpointStatuses["KF25"] = current.copy(status = "NOT_REACHED", reason = null)
            }
            checkpointStatuses["KF25"]?.status in setOf("NOT_REACHED", "PENDING", "CAPTURE_REQUESTED", "CAPTURED")
        }
        if (!prepared) return false
        if (stage == null || eventSequence == null) {
            synchronized(lock) { markCheckpointCaptureFailedLocked("KF25", "SAVE_ACTION_WITHOUT_PRESENTED_FRAME") }
            recordGateDiagnostic("SAVE_ENTRY_CAPTURE_FAILED", mapOf(
                "checkpointId" to "KF25",
                "reason" to "SAVE_ACTION_WITHOUT_PRESENTED_FRAME",
            ))
            return false
        }
        return requestCheckpointCapture(
            checkpointId = "KF25",
            stage = stage,
            eventSequence = eventSequence,
            eventType = "SAVE_ENTRY_TAP",
        )
    }

    /** Arms a post-draw screenshot for a true UI checkpoint such as the Result save action. */
    fun requestCheckpointCapture(
        checkpointId: String,
        stage: RecognitionSceneStage,
        eventSequence: Long,
        eventType: String,
    ): Boolean {
        if (checkpointId !in RecognitionEvidenceCapturePolicy.checkpointIds) return false
        synchronized(lock) {
            val current = checkpointStatuses[checkpointId] ?: return false
            if (!RecognitionEvidenceCapturePolicy.shouldQueueCheckpoint(current.status)) {
                return current.status in setOf("PENDING", "CAPTURE_REQUESTED", "CAPTURED")
            }
            val expectedStage = RecognitionEvidenceCapturePolicy.checkpointStage(checkpointId) ?: stage
            checkpointStatuses[checkpointId] = current.copy(
                stage = expectedStage.name,
                status = "PENDING",
                reason = null,
                eventSequence = eventSequence,
            )
            pendingVisualCheckpoints += PendingVisualCheckpoint(checkpointId, expectedStage, eventSequence)
            record(
                eventType,
                "recognition_events.jsonl",
                mapOf(
                    "checkpointId" to checkpointId,
                    "stage" to stage.name,
                    "expectedCaptureStage" to expectedStage.name,
                    "eventSequence" to eventSequence,
                    "captureAfterDrawSubmission" to true,
                ),
                generation = activeGeneration,
            )
        }
        return true
    }

    private fun queueVisualCheckpoint(signal: RecognitionEvidenceCheckpointSignal) {
        synchronized(lock) {
            val current = checkpointStatuses[signal.id] ?: return
            if (!RecognitionEvidenceCapturePolicy.shouldQueueCheckpoint(current.status)) return
            checkpointStatuses[signal.id] = current.copy(
                status = "PENDING",
                reason = null,
                eventSequence = signal.eventSequence,
            )
            pendingVisualCheckpoints += PendingVisualCheckpoint(signal.id, signal.stage, signal.eventSequence)
            record(
                "VISUAL_CHECKPOINT_REACHED",
                "recognition_events.jsonl",
                mapOf(
                    "checkpointId" to signal.id,
                    "stage" to signal.stage.name,
                    "eventSequence" to signal.eventSequence,
                    "drawSubmitted" to true,
                ),
                generation = activeGeneration,
            )
        }
    }

    private fun markStaleCheckpointsMissingLocked(currentStage: RecognitionSceneStage) {
        val stale = pendingVisualCheckpoints.filter { currentStage.ordinal > it.stage.ordinal }
        stale.forEach { pending ->
            checkpointStatuses[pending.id]?.let { old ->
                checkpointStatuses[pending.id] = old.copy(
                    status = "MISSING",
                    reason = "SCENE_ADVANCED_BEFORE_MATCHING_FRAME_CAPTURE",
                )
            }
            pendingVisualCheckpoints.removeAll { it.id == pending.id }
        }
    }

    private fun finalizeCheckpointStatusesLocked() {
        val stageSnapshots = stageStatuses.values.map { RecognitionEvidenceStageSnapshot(it.stage.name, it.status) }
        checkpointStatuses.entries.toList().forEach { (id, checkpoint) ->
            checkpointStatuses[id] = RecognitionEvidenceCapturePolicy.checkpointStatusAfterExport(checkpoint, stageSnapshots)
        }
        checkpointStatuses.entries.toList().forEach { (id, checkpoint) ->
            if (checkpoint.status == "CAPTURE_REQUESTED" || checkpoint.status == "PENDING") {
                checkpointStatuses[id] = checkpoint.copy(
                    status = "CAPTURE_FAILED",
                    reason = "EXPORT_FLUSH_DID_NOT_COMPLETE_CAPTURE",
                )
            }
        }
        pendingVisualCheckpoints.forEach { pending ->
            checkpointStatuses[pending.id]?.let { old ->
                checkpointStatuses[pending.id] = old.copy(
                    status = "MISSING",
                    reason = "EXPORT_BEFORE_CHECKPOINT_FRAME_CAPTURE",
                )
            }
        }
        pendingVisualCheckpoints.clear()
    }

    private fun checkpointIndexJsonLocked(): JSONArray = JSONArray().apply {
        RecognitionEvidenceCapturePolicy.checkpointIds.forEach { id ->
            val checkpoint = checkpointStatuses[id]
                ?: RecognitionEvidenceCheckpointSnapshot(id, "UNKNOWN", "NOT_REACHED")
            val capture = captureRows.firstOrNull { it.optString("checkpointId") == id }
            put(
                JSONObject()
                    .put("checkpointId", checkpoint.id)
                    .put("stage", checkpoint.stage)
                    .put("status", checkpoint.status)
                    .put("reason", checkpoint.reason ?: JSONObject.NULL)
                    .put("eventSequence", checkpoint.eventSequence ?: JSONObject.NULL)
                    .put("captureId", capture?.optString("captureId") ?: JSONObject.NULL)
                    .put("relativePath", capture?.optString("relativePath") ?: JSONObject.NULL)
                    .put("sha256", capture?.optString("sha256") ?: JSONObject.NULL),
            )
        }
    }

    private fun checkpointStatusCount(index: JSONArray, status: String): Int = (0 until index.length())
        .count { index.optJSONObject(it)?.optString("status") == status }

    private fun heartbeat(stage: RecognitionSceneStage, sceneElapsedMs: Long, waitingReason: String) {
        val now = SystemClock.uptimeMillis()
        val write = synchronized(lock) {
            if (lastHeartbeatMs != Long.MIN_VALUE && now - lastHeartbeatMs < WAIT_HEARTBEAT_INTERVAL_MS) false
            else { lastHeartbeatMs = now; true }
        }
        if (write) record(
            "MODEL_WAIT_HEARTBEAT",
            "recognition_events.jsonl",
            mapOf(
                "stage" to stage.name,
                "sceneElapsedMs" to sceneElapsedMs,
                "waitingReason" to waitingReason,
            ),
            RecognitionEvidencePriority.SAMPLE,
        )
    }

    private fun requestCapture(
        window: Window?,
        frame: RecognitionSceneFrame,
        latestFrame: () -> RecognitionSceneFrame?,
        captureType: String,
        directoryName: String,
        priority: String,
        checkpointId: String? = null,
    ): Boolean {
        val setup = synchronized(lock) {
            if (activeIdentity?.matches(frame.identity) != true) null
            else activeAttempt?.let { it to activeGeneration }
        } ?: run {
            return false
        }
        val attempt = setup.first
        val generation = setup.second
        val captureId = UUID.randomUUID().toString()
        val drawFrameSequence: Long
        val requestTimestamp = SystemClock.uptimeMillis()
        synchronized(lock) {
            if (generation != activeGeneration) {
                return false
            }
            if (pixelCopySuspendedReason != null || pixelCopyInFlight ||
                pendingBitmapWrites >= RecognitionEvidenceCapturePolicy.MAX_UNFINISHED_PIXEL_WRITES
            ) {
                if (priority == "SAMPLE") droppedSampleCaptureCount++
                if (checkpointId != null && pixelCopySuspendedReason != null) {
                    checkpointStatuses[checkpointId]?.let { old ->
                        checkpointStatuses[checkpointId] = old.copy(
                            status = "CAPTURE_FAILED",
                            reason = "PIXELCOPY_SUSPENDED:$pixelCopySuspendedReason",
                        )
                    }
                    pendingVisualCheckpoints.removeAll { it.id == checkpointId }
                }
                return false
            }
            if (screenshotRequestCount >= MAX_TOTAL_SCREENSHOTS) {
                screenshotFailureCount++
                eventSink?.markIncomplete("CAPTURE_LIMIT_REACHED")
                appendCaptureRow(
                    failureRow(captureId, frame, captureType, "CAPTURE_LIMIT_REACHED", requestTimestamp, requestTimestamp, frame.stage.name, checkpointId = checkpointId),
                )
                markCheckpointCaptureFailedLocked(checkpointId, "CAPTURE_LIMIT_REACHED")
                record(
                    "CAPTURE_LIMIT_REACHED",
                    "recognition_events.jsonl",
                    mapOf("captureId" to captureId, "stage" to frame.stage.name, "checkpointId" to checkpointId),
                    generation = generation,
                )
                // The request is terminally accounted for. Tell the caller not to retry
                // this same checkpoint or blocked-stage frame on every subsequent draw.
                return true
            }
            pixelCopyInFlight = true
            screenshotRequestCount++
            drawFrameSequence = ++frameSequence
            if (checkpointId != null) {
                checkpointStatuses[checkpointId]?.let { old ->
                    checkpointStatuses[checkpointId] = old.copy(status = "CAPTURE_REQUESTED")
                }
            }
        }
        captureLock.withLock { pendingCaptures++ }
        val sessionHash = sha256(frame.identity.sessionId)
        val attemptHash = sha256(frame.identity.attemptId)
        val imageHash = sha256(frame.identity.imageId)
        record(
            "PIXELCOPY_REQUESTED",
            "recognition_events.jsonl",
            mapOf(
                "captureId" to captureId,
                "captureType" to captureType,
                "checkpointId" to checkpointId,
                "priority" to priority,
                "stage" to frame.stage.name,
                "frameSequence" to drawFrameSequence,
                "sceneElapsedMs" to frame.sceneElapsedMs,
                "stageProgress" to frame.stageProgress,
            ),
        )
        RecognitionPixelCopyCapture.request(
            window = window,
            frame = frame,
            currentFrame = latestFrame,
            timeoutMs = RecognitionPixelCopyCapture.DEFAULT_TIMEOUT_MS,
            onRequestSubmitted = {
                emitPixelCopyGateEvent(
                    RecognitionPixelCopyGateEvent(
                        identity = frame.identity,
                        stageId = frame.stage.name,
                        requestSubmitted = true,
                        status = "PIXELCOPY_REQUEST_SUBMITTED",
                        monotonicTimestampMs = SystemClock.uptimeMillis(),
                    ),
                )
            },
        ) { result ->
            emitPixelCopyGateEvent(
                RecognitionPixelCopyGateEvent(
                    identity = frame.identity,
                    stageId = frame.stage.name,
                    requestSubmitted = false,
                    captureSucceeded = result.bitmap != null && result.status == "SUCCESS",
                    status = result.status,
                    monotonicTimestampMs = result.completionTimestampMs,
                ),
            )
            synchronized(lock) {
                if (generation == activeGeneration) {
                    pixelCopyInFlight = false
                }
            }
            if (!isActiveGeneration(generation)) {
                result.bitmap?.recycle()
                completeCapture()
                return@request
            }
            val status = RecognitionEvidenceCapturePolicy.pixelCopyStatus(
                pixelCopyStatus = result.status,
                requestedStage = frame.stage.name,
                completedStage = result.stageAtCompletion,
                sameSceneIdentityAndGeometry = result.sameSceneIdentity,
            )
            if (status != "SUCCESS" || result.bitmap == null) {
                result.bitmap?.recycle()
                synchronized(lock) {
                    if (generation == activeGeneration) {
                        if (status == "PIXELCOPY_ERROR" || status == "PIXELCOPY_TIMEOUT") {
                            pixelCopySuspendedReason = status
                        }
                        screenshotFailureCount++
                        eventSink?.markIncomplete(status)
                        markCheckpointCaptureFailedLocked(checkpointId, status)
                        appendCaptureRow(
                            failureRow(
                                captureId, frame, captureType, status, requestTimestamp,
                                result.completionTimestampMs, result.stageAtCompletion, result.geometryVersionAtCompletion,
                                checkpointId = checkpointId,
                            ),
                        )
                    }
                }
                record(
                    status,
                    "recognition_events.jsonl",
                    mapOf(
                        "captureId" to captureId,
                        "checkpointId" to checkpointId,
                        "stage" to frame.stage.name,
                        "stageAtCompletion" to result.stageAtCompletion,
                        "geometryVersionAtRequest" to frame.geometryVersion,
                        "geometryVersionAtCompletion" to result.geometryVersionAtCompletion,
                        "sameSceneIdentity" to result.sameSceneIdentity,
                        "requestTimestamp" to requestTimestamp,
                        "completionTimestamp" to result.completionTimestampMs,
                        "frameSequence" to drawFrameSequence,
                    ),
                    generation = generation,
                )
                completeCapture()
                return@request
            }
            val bitmap = result.bitmap
            val acceptedWriteSlot = synchronized(lock) {
                if (pendingBitmapWrites >= RecognitionEvidenceCapturePolicy.MAX_UNFINISHED_PIXEL_WRITES) false
                else { pendingBitmapWrites++; true }
            }
            if (!acceptedWriteSlot) {
                bitmap.recycle()
                synchronized(lock) {
                    if (priority == "SAMPLE") droppedSampleCaptureCount++ else screenshotFailureCount++
                    markCheckpointCaptureFailedLocked(checkpointId, "PIXEL_WRITE_QUEUE_FULL")
                    if (priority == "KEY") eventSink?.markIncomplete("PIXEL_WRITE_QUEUE_FULL")
                    appendCaptureRow(
                        failureRow(
                            captureId, frame, captureType, "PIXEL_WRITE_QUEUE_FULL", requestTimestamp,
                            result.completionTimestampMs, frame.stage.name, checkpointId = checkpointId,
                        ),
                    )
                }
                record(
                    "PIXEL_WRITE_QUEUE_FULL",
                    "recognition_events.jsonl",
                    mapOf("captureId" to captureId, "priority" to priority, "stage" to frame.stage.name, "checkpointId" to checkpointId),
                    generation = generation,
                )
                completeCapture()
                return@request
            }
            runCatching {
                pixelIo.execute {
                    try {
                        saveCapturedBitmap(
                            attempt = attempt,
                            bitmap = bitmap,
                            captureId = captureId,
                            captureType = captureType,
                            directoryName = directoryName,
                            generation = generation,
                            frame = frame,
                            requestTimestamp = requestTimestamp,
                            completionTimestamp = result.completionTimestampMs,
                            drawFrameSequence = drawFrameSequence,
                            sessionHash = sessionHash,
                            attemptHash = attemptHash,
                            imageHash = imageHash,
                            checkpointId = checkpointId,
                        )
                    } finally {
                        synchronized(lock) { pendingBitmapWrites = (pendingBitmapWrites - 1).coerceAtLeast(0) }
                        completeCapture()
                    }
                }
            }.onFailure {
                bitmap.recycle()
                if (isActiveGeneration(generation)) synchronized(lock) {
                    pendingBitmapWrites = (pendingBitmapWrites - 1).coerceAtLeast(0)
                    screenshotFailureCount++
                    eventSink?.markIncomplete("CAPTURE_IO_QUEUE_FAILED")
                    markCheckpointCaptureFailedLocked(checkpointId, "CAPTURE_IO_QUEUE_FAILED:${it.javaClass.simpleName}")
                }
                completeCapture()
            }
        }
        return true
    }

    private fun completeCapture() {
        captureLock.withLock {
            pendingCaptures = (pendingCaptures - 1).coerceAtLeast(0)
            if (pendingCaptures == 0) capturesIdle.signalAll()
        }
    }

    private fun saveCapturedBitmap(
        attempt: RecognitionSessionEvidenceStore.AttemptStore,
        bitmap: Bitmap,
        captureId: String,
        captureType: String,
        directoryName: String,
        generation: Long,
        frame: RecognitionSceneFrame,
        requestTimestamp: Long,
        completionTimestamp: Long,
        drawFrameSequence: Long,
        sessionHash: String,
        attemptHash: String,
        imageHash: String,
        checkpointId: String?,
    ) {
        try {
            val encoding = RecognitionEvidenceCapturePolicy.screenshotEncoding(captureType, losslessVisualEvidence)
            val suffix = if (encoding.format == "PNG") "png" else "webp"
            val fileName = "${checkpointId?.let { "${it}_" }.orEmpty()}${frame.stage.name}_${captureId}.$suffix"
            val file = attempt.file("frames/$directoryName/$fileName")
            val temporary = File(file.parentFile, "${file.name}.${UUID.randomUUID()}.tmp")
            val (accepted, digest) = run {
                file.parentFile?.mkdirs()
                val bitmapFormat = when (encoding.format) {
                    "PNG" -> Bitmap.CompressFormat.PNG
                    else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else Bitmap.CompressFormat.WEBP
                }
                val compressed = temporary.outputStream().use {
                    bitmap.compress(bitmapFormat, encoding.quality ?: 100, it)
                }
                if (!compressed || !temporary.isFile) error("${encoding.format}_WRITE_FAILED")
                val hash = temporary.sha256()
                commitTemporaryFile(temporary, file)
                val row = JSONObject()
                    .put("captureId", captureId)
                    .put("checkpointId", checkpointId ?: JSONObject.NULL)
                    .put("sessionIdHash", sessionHash)
                    .put("attemptIdHash", attemptHash)
                    .put("imageIdHash", imageHash)
                    .put("stage", frame.stage.name)
                    .put("stageProgress", frame.stageProgress)
                    .put("sceneElapsedMs", frame.sceneElapsedMs)
                    .put("frameSequence", drawFrameSequence)
                    .put("geometryVersion", frame.geometryVersion)
                    .put("geometryVersionAtCompletion", frame.geometryVersion)
                    .put("requestTimestamp", requestTimestamp)
                    .put("completionTimestamp", completionTimestamp)
                    .put("stageAtRequest", frame.stage.name)
                    .put("stageAtCompletion", frame.stage.name)
                    .put("pixelCopyStatus", "SUCCESS")
                    .put("captureType", captureType)
                    .put("priority", if (captureType != "MOTION_SAMPLE") "KEY" else "SAMPLE")
                    .put("encoding", encoding.format)
                    .put("quality", encoding.quality ?: JSONObject.NULL)
                    .put("mimeType", encoding.mimeType)
                    .put("relativePath", "frames/$directoryName/$fileName")
                    .put("sha256", hash)
                    .put("width", bitmap.width)
                    .put("height", bitmap.height)
                val stored = synchronized(lock) {
                    if (generation != activeGeneration) false else {
                        screenshotSuccessCount++
                        if (checkpointId != null) {
                            checkpointStatuses[checkpointId]?.let { old ->
                                checkpointStatuses[checkpointId] = old.copy(status = "CAPTURED", reason = null)
                            }
                        }
                        appendCaptureRow(row)
                        true
                    }
                }
                if (!stored) file.delete()
                stored to row
            }
            if (accepted) {
                record("PIXELCOPY_SAVED", "recognition_events.jsonl", digest.toMap(), generation = generation)
            }
        } catch (failure: Throwable) {
            if (isActiveGeneration(generation)) synchronized(lock) {
                screenshotFailureCount++
                eventSink?.markIncomplete("CAPTURE_WRITE_FAILED:${failure.javaClass.simpleName}")
                markCheckpointCaptureFailedLocked(checkpointId, "CAPTURE_WRITE_FAILED:${failure.javaClass.simpleName}")
                appendCaptureRow(
                    failureRow(captureId, frame, captureType, "REQUEST_FAILED", requestTimestamp, completionTimestamp, frame.stage.name, checkpointId = checkpointId),
                )
            }
            if (isActiveGeneration(generation)) {
                record(
                    "REQUEST_FAILED",
                    "recognition_events.jsonl",
                    mapOf("captureId" to captureId, "checkpointId" to checkpointId, "error" to failure.javaClass.simpleName, "message" to failure.message),
                    generation = generation,
                )
            }
        } finally {
            // A failed compression/hash never leaves a partial Evidence artifact behind.
            // The normal path has already atomically renamed this unique temporary file.
            runCatching { File(attempt.directory, "frames/$directoryName").listFiles()
                ?.filter { it.name.endsWith(".tmp") && it.name.contains(captureId) }
                ?.forEach(File::delete) }
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun failureRow(
        captureId: String,
        frame: RecognitionSceneFrame,
        captureType: String,
        status: String,
        requestTimestamp: Long,
        completionTimestamp: Long,
        stageAtCompletion: String,
        geometryVersionAtCompletion: Long? = null,
        checkpointId: String? = null,
    ) = JSONObject()
        .put("captureId", captureId)
        .put("checkpointId", checkpointId ?: JSONObject.NULL)
        .put("sessionIdHash", sha256(frame.identity.sessionId))
        .put("attemptIdHash", sha256(frame.identity.attemptId))
        .put("imageIdHash", sha256(frame.identity.imageId))
        .put("stage", frame.stage.name)
        .put("stageProgress", frame.stageProgress)
        .put("sceneElapsedMs", frame.sceneElapsedMs)
        .put("frameSequence", frameSequence)
        .put("geometryVersion", frame.geometryVersion)
        .put("geometryVersionAtCompletion", geometryVersionAtCompletion)
        .put("requestTimestamp", requestTimestamp)
        .put("completionTimestamp", completionTimestamp)
        .put("stageAtRequest", frame.stage.name)
        .put("stageAtCompletion", stageAtCompletion)
        .put("pixelCopyStatus", status)
        .put("captureType", captureType)

    private fun markCheckpointCaptureFailedLocked(checkpointId: String?, reason: String) {
        if (checkpointId == null) return
        checkpointStatuses[checkpointId]?.let { old ->
            checkpointStatuses[checkpointId] = old.copy(status = "CAPTURE_FAILED", reason = reason)
        }
        pendingVisualCheckpoints.removeAll { it.id == checkpointId }
    }

    private fun appendCaptureRow(row: JSONObject) {
        captureRows += JSONObject(row.toString())
    }

    private fun record(
        type: String,
        fileName: String,
        payload: Map<String, Any?>,
        priority: RecognitionEvidencePriority = RecognitionEvidencePriority.CRITICAL,
        generation: Long? = null,
    ) {
        val result = synchronized(lock) {
            if (generation != null && generation != activeGeneration) return
            val sink = eventSink ?: return
            sink to sink.record(RecognitionEvidenceEvent(fileName, type, payload, priority))
        }
        if (!result.second) {
            result.first.markIncomplete("EVENT_QUEUE_OVERFLOW")
        }
    }

    private fun isActiveGeneration(generation: Long): Boolean = synchronized(lock) {
        generation == activeGeneration
    }

    private fun energyPayload(event: EnergyEvent): Map<String, Any?> = mapOf(
        "eventId" to event.eventId,
        "sessionIdHash" to sha256(event.sessionId),
        "attemptIdHash" to sha256(event.attemptId),
        "imageIdHash" to sha256(event.imageId),
        "photoSha256" to event.photoSha256,
        "feedback" to event.feedback.name,
        "source" to event.source.name,
        "target" to event.target.name,
        "level" to event.level,
        "stage" to event.stage.name,
        "sourceStage" to event.sourceStage.name,
        "targetStage" to event.targetStage.name,
        "eventSequence" to event.eventSequence,
        "geometryVersion" to event.geometryVersion,
        "monotonicTimestampMs" to event.monotonicTimestampMs,
        "producerId" to event.producerId,
        "consumerId" to event.consumerId,
        "taskPathId" to event.pathId,
        "pStarPathId" to event.pathId,
        "taskPathGeometry" to event.pathGeometry?.toEvidenceMap(),
        "returnPathGeometry" to event.pathSegments.map { it.toEvidenceMap() },
        "maskSha256" to event.pathMaskSha256,
        "maskVersion" to event.pathMaskVersion,
        "pathGeometryVersion" to event.pathGeometryVersion,
        "pStarNormalizedSource" to event.pathContactPointNormalizedSource?.let { listOf(it.x, it.y) },
        "referenceMs" to event.referenceMs,
        "renderStatus" to event.renderStatus,
        "sourceHost" to event.sourceHost,
        "targetHost" to event.targetHost,
        "pathSegments" to event.pathSegments.size,
    )

    private fun com.yujian.ai.ui.waterlight.core.WaterLightPathGeometry.toEvidenceMap(): Map<String, Any?> = mapOf(
        "start" to listOf(start.x, start.y),
        "control1" to listOf(control1.x, control1.y),
        "control2" to listOf(control2.x, control2.y),
        "end" to listOf(end.x, end.y),
        "coordinateSpace" to coordinateSpace,
    )

    private fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().associateWith { get(it) }

    private fun alphaFromBitmap(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(Math.multiplyExact(width, height))
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val alpha = ByteArray(pixels.size) { index -> (pixels[index] ushr 24).toByte() }
        pixels.fill(0)
        return alpha
    }

    private fun reserveMaskEvidenceBytes(bytes: Long): Boolean {
        if (bytes <= 0L || bytes > MAX_QUEUED_MASK_EVIDENCE_BYTES) return false
        while (true) {
            val current = pendingMaskEvidenceBytes.get()
            if (current + bytes > MAX_QUEUED_MASK_EVIDENCE_BYTES) return false
            if (pendingMaskEvidenceBytes.compareAndSet(current, current + bytes)) return true
        }
    }

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        try {
            temporary.outputStream().buffered().use { it.write(bytes) }
            commitTemporaryFile(temporary, target)
        } finally {
            if (temporary.exists()) temporary.delete()
        }
    }

    private fun commitTemporaryFile(temporary: File, target: File) {
        if (temporary.renameTo(target)) return
        if (target.exists()) check(target.delete()) { "EVIDENCE_TARGET_REPLACE_FAILED:${target.name}" }
        check(temporary.renameTo(target)) { "EVIDENCE_ATOMIC_RENAME_FAILED:${target.name}" }
    }

    private fun File.sha256(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    internal companion object {
        const val MAX_TOTAL_SCREENSHOTS = 64
        const val MAX_MOTION_SAMPLES = 13
        const val WAIT_HEARTBEAT_INTERVAL_MS = 1_000L
        const val DEFAULT_FLUSH_TIMEOUT_MS = 20_000L
        const val MAX_FLUSH_TIMEOUT_MS = 30_000L
        const val DEFAULT_TAIL_FLUSH_WAIT_MS = 400L
        // Full-resolution WebP checkpoints and optional lossless PNG captures are
        // copied on disk, not retained as Bitmaps. The former 24 MiB cap dropped valid captures.
        const val MAX_EXPORT_FRAMES_BYTES = 128L * 1024L * 1024L
        const val MAX_GLYPH_RUNTIME_EXPORT_BYTES = 24L * 1024L * 1024L
        const val MAX_GLYPH_RUNTIME_RECORD_BYTES = 4L * 1024L * 1024L
        const val MAX_GLYPH_PROOF_IMAGE_BYTES = 8L * 1024L * 1024L
        const val MAX_QUEUED_MASK_EVIDENCE_BYTES = 8L * 1024L * 1024L
        const val MAX_RETAINED_SEGMENTATION_EVENTS = 8_192
    }
}
