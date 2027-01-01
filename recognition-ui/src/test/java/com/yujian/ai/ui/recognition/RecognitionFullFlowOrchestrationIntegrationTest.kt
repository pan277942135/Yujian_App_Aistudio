package com.yujian.ai.ui.recognition

import android.graphics.Bitmap
import com.yujian.ai.ai.FishDetection
import com.yujian.ai.ai.FishDetectorEngine
import com.yujian.ai.ai.FishInputAssessment
import com.yujian.ai.ai.FishInputStatus
import com.yujian.ai.ai.FishRecognitionEngine
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.ProductionRecognitionResult
import com.yujian.ai.ai.RecognitionModelTensorReceipt
import com.yujian.ai.ai.RecognitionRuntimeModelIdentity
import com.yujian.ai.ai.subject.FishSubjectQuality
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.model.RecognitionCandidate
import com.yujian.ai.model.RecognitionPrediction
import com.yujian.ai.model.SelectedImage
import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.recognition.domain.RecognitionOutcome
import com.yujian.ai.ui.identify.DisplayPoint
import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.identify.calculateRecognitionImageTransform
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceEvent
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceEventSink
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidencePriority
import com.yujian.ai.ui.recognition.diagnostics.RecognitionEvidenceZipExporter
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER
import com.yujian.ai.ui.recognition.reveal.RecognitionFishPathSnapshotBindingState
import com.yujian.ai.ui.recognition.reveal.RecognitionFramePresentedReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionBusinessResultStableReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphBounds
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphDrawReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphPathDescriptor
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadinessContract
import com.yujian.ai.ui.recognition.reveal.RecognitionNamePresentationMode
import com.yujian.ai.ui.recognition.reveal.RecognitionNativeNameRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultDeliveryOutcome
import com.yujian.ai.ui.recognition.reveal.RecognitionHandoffTransactionStatus
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphSurfaceProofReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionProcessingPhotoSnapshot
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffConsumer
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.RecognitionResultInfoRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealEligibility
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealKey
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealSessionStore
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealWindowRect
import com.yujian.ai.ui.recognition.reveal.RecognitionSubjectGeometrySnapshot
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import com.yujian.ai.ui.waterlight.core.EnergyFeedback
import com.yujian.ai.ui.waterlight.core.RecognitionContourRenderReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionFishGoldRenderReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionFishPathSnapshot
import com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlinePolicyV1
import com.yujian.ai.ui.waterlight.core.RecognitionGateDeadlineTracker
import com.yujian.ai.ui.waterlight.core.RecognitionGateFailureKind
import com.yujian.ai.ui.waterlight.core.RecognitionGateId
import com.yujian.ai.ui.waterlight.core.RecognitionGateIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionGateProducerEvent
import com.yujian.ai.ui.waterlight.core.RecognitionGateReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionMaskTerminalState
import com.yujian.ai.ui.waterlight.core.RecognitionOrbOnlyReturnPathSnapshot
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingCommitCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionPathBindingIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionResidueRenderReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionSceneAnimationController
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStageOutcome
import com.yujian.ai.ui.waterlight.core.RecognitionSceneOwnerTransferReceipt
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.SceneGeometryState
import com.yujian.ai.ui.waterlight.core.SceneMaskState
import com.yujian.ai.ui.waterlight.core.WaterLightEnergy
import com.yujian.ai.ui.waterlight.core.WaterLightFrame
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometryFactory
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import com.yujian.ai.ui.waterlight.core.WaterLightPhase
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipFile

/**
 * Work P0 V1.1 Section 9.3: Full production orchestration logic integration test.
 *
 * Exercises real production [RecognitionSceneAnimationController], [RecognitionGateDeadlineTracker],
 * [RecognitionPathBindingCommitCoordinator], [RecognitionRevealSessionStore],
 * [RecognitionResultHandoffConsumer], [RecognitionGlyphReadinessContract],
 * [RecognitionEvidenceEventSink], and [RecognitionEvidenceZipExporter].
 *
 * External model / frame presenter inputs are explicitly tagged `TEST_FIXTURE` and pass through
 * the exact production identity, contract, and receipt validation paths.
 * Passing this suite proves production orchestration closure ONLY — NOT real-device model execution
 * or real-device GPU rendering.
 */
class RecognitionFullFlowOrchestrationIntegrationTest {

    @Before
    fun setUpMainThreadSeam() {
        RecognitionResultHandoffConsumer.isMainThread = { true }
    }

    @After
    fun tearDownMainThreadSeam() {
        RecognitionResultHandoffConsumer.isMainThread = { android.os.Looper.myLooper() == android.os.Looper.getMainLooper() }
    }

    @Test
    fun processingGlyphPixelCopyProofIsStoredForTheSameClassifierAttempt() {
        val h = TestHarness()
        h.startSessionAndCommitPhotoFirstFrame()
        val result = h.productionResult()
        assertNotNull(h.store.recordClassifierResult(h.key, result, inferenceAsset = null, highConfidenceResult = true))

        val descriptor = RecognitionGlyphPathDescriptor(
            identity = h.sceneIdentity,
            speciesKey = "grass_carp",
            speciesName = "草鱼",
            pathId = "glyph-mask:${"d".repeat(64)}",
            geometryVersion = h.geometryVersion,
            expectedCharacterCount = 2,
            builtCharacterCount = 2,
            contourCount = 6,
            totalPathLengthPx = 312f,
            bounds = RecognitionGlyphBounds(0f, 0f, 180f, 76f),
        )
        val surfaceProof = RecognitionGlyphSurfaceProofReceipt(
            identity = h.sceneIdentity,
            speciesKey = "grass_carp",
            speciesName = "草鱼",
            pathId = descriptor.pathId,
            renderer = RecognitionGlyphSurfaceProofReceipt.RENDERER,
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            checkpointId = RecognitionGlyphSurfaceProofReceipt.CHECKPOINT_ID,
            frameSequence = 45L,
            geometryVersion = h.geometryVersion,
            drawPassSequence = 45L,
            pixelCopyPngSha256 = "e".repeat(64),
            width = 720,
            height = 720,
            visiblePixelCount = 30_000L,
            distinctColorBucketCount = 18,
            observedAtUptimeMs = h.nowMs + 200L,
        )
        val readiness = RecognitionGlyphReadiness(
            speciesResultReady = true,
            glyphPathReady = true,
            glyphRevealRendered = true,
            nameStable = true,
            descriptor = descriptor,
            surfaceProofReceipt = surfaceProof,
        )

        assertTrue(h.store.recordProductionGlyphReadiness(h.key, readiness))
        assertEquals(readiness, h.store.snapshot?.resultHandoffState?.glyphReadiness)
        assertFalse(h.store.recordProductionGlyphReadiness(
            h.key.copy(recognitionAttemptId = "stale-attempt"),
            readiness,
        ))
        assertFalse(h.store.recordProductionGlyphReadiness(
            h.key,
            readiness.copy(surfaceProofReceipt = surfaceProof.copy(renderer = "GL_SWAP_ONLY")),
        ))
    }

    private class TestHarness(
        val sessionId: String = "session-full-1",
        val attemptId: String = "attempt-full-1",
        val photoId: String = "photo-full-1",
        val photoSha: String = "a".repeat(64),
        val maskSha: String = "c".repeat(64),
        val maskVersion: Long = 5L,
        val geometryVersion: Long = 12L,
        startMs: Long = 1_000L,
    ) {
        var nowMs: Long = startMs
        val viewport = "0:0:44870000:44f00000"
        val pStarSource = DisplayPoint(.52f, .48f)
        val photoIdentity = PhotoIdentity(
            photoId = photoId,
            sourceBytesSha256 = "1".repeat(64),
            canonicalPixelSha256 = photoSha,
            width = 1080,
            height = 1440,
            sourceOrientation = 1,
            normalizationVersion = PhotoIdentity.NORMALIZATION_VERSION_V1,
            photoContentVersion = 1L,
        )
        val sceneIdentity = RecognitionSceneIdentity(
            sessionId = sessionId,
            attemptId = attemptId,
            imageId = photoId,
            photoSha256 = photoSha,
            photoContentVersion = 1L,
            photoIdentity = photoIdentity,
        )
        val key = RecognitionRevealKey(sessionId, attemptId)
        val image = SelectedImage(
            filePath = "/tmp/TEST_FIXTURE_$photoId.jpg",
            bitmap = allocateStubBitmap(),
            source = "TEST_FIXTURE",
            imageId = photoId,
            photoSha256 = photoSha,
            captureTimestampEpochMs = 1_700_000_000_000L,
            captureTimestampSource = "TEST_FIXTURE",
            photoIdentity = photoIdentity,
        )
        val tracker = RecognitionGateDeadlineTracker(attemptId)
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { nowMs })
        val store = RecognitionRevealSessionStore().apply {
            uptimeMsProvider = { nowMs }
            elapsedRealtimeNanosProvider = { nowMs * 1_000_000L }
        }
        val coordinator = RecognitionPathBindingCommitCoordinator()
        val emittedGateEvents = mutableListOf<RecognitionGateProducerEvent>()

        init {
            controller.setGateProducerObserver { event ->
                emittedGateEvents += event
                val receipt = toReceipt(event)
                tracker.acceptReceipt(receipt, nowUptimeMs = nowMs)
            }
        }

        fun gateIdentity(includeGeom: Boolean = false) = RecognitionGateIdentity(
            attemptId = attemptId,
            photoIdentityHash = photoSha,
            snapshotId = store.snapshot?.committedResultSnapshot?.snapshotId,
            snapshotContentHash = store.snapshot?.committedResultSnapshot?.contentHash,
            recognitionSessionId = sessionId,
            photoId = photoId,
            geometryVersion = geometryVersion.takeIf { includeGeom },
            viewportIdentity = viewport.takeIf { includeGeom },
        )

        fun toReceipt(event: RecognitionGateProducerEvent): RecognitionGateReceipt {
            val s = tracker.nextExternalSequence()
            return RecognitionGateReceipt(
                receiptId = "$attemptId:${event.gateId.name}:$s",
                receiptType = "PRODUCTION_SUCCESS",
                gateId = event.gateId,
                producerId = event.producerId,
                producerVersion = event.producerVersion,
                recognitionSessionId = event.recognitionSessionId,
                attemptId = event.attemptId,
                photoId = event.photoId,
                photoIdentityHash = event.photoIdentityHash,
                snapshotId = event.snapshotId ?: store.snapshot?.committedResultSnapshot?.snapshotId,
                snapshotContentHash = event.snapshotContentHash ?: store.snapshot?.committedResultSnapshot?.contentHash,
                sourceEventId = event.sourceEventId,
                eventSequence = s,
                stageId = event.stageId,
                kfId = event.kfId,
                geometryVersion = event.geometryVersion,
                contentHash = event.contentHash,
                monotonicTimestampMs = event.monotonicTimestampMs,
                measuredAtMonotonicMs = event.measuredAtMonotonicMs,
                resultStatus = event.resultStatus,
                viewportIdentity = event.viewportIdentity,
            )
        }

        fun productionResult(
            speciesKey: String = "grass_carp",
            speciesName: String = "草鱼",
            confidence: Float = .94f,
            ready: Boolean = true,
        ): ProductionRecognitionResult {
            val box = NormalizedFishBox(.20f, .18f, .84f, .82f)
            val det = FishDetection(confidence = .96f, box = box)
            val assessment = FishInputAssessment(
                status = if (ready) FishInputStatus.READY else FishInputStatus.NO_FISH,
                primary = if (ready) det else null,
                cropBox = if (ready) box else null,
                strongDetections = if (ready) listOf(det) else emptyList(),
                weakDetections = emptyList(),
                reason = "TEST_FIXTURE",
            )
            val detectorRun = FishDetectorEngine.DetectorRun(
                modelVersion = "TEST_FIXTURE_DET_V1",
                onnxSha256 = "98257b953b0e9f8aa673572fe4a9749a730ed8a2c014a42b7c492a0e3592c9a1",
                inputSize = 640,
                inputScale = 1f,
                inputDrawWidth = 640,
                inputDrawHeight = 480,
                latencyMs = 28L,
                detections = if (ready) listOf(det) else emptyList(),
                originalWidth = 1080,
                originalHeight = 1440,
            )
            val prediction = if (ready) {
                val top1 = RecognitionCandidate(0, speciesKey, speciesName, confidence)
                val modelId = RecognitionRuntimeModelIdentity(
                    modelId = FishRecognitionEngine.PRODUCTION_RELEASE_TAG,
                    modelVersion = FishRecognitionEngine.PRODUCTION_RELEASE_TAG,
                    expectedModelSha256 = FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256,
                    actualAssetSha256 = FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256,
                    runtimeVerifiedModelSha256 = FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256,
                    modelFormat = "TFLITE",
                    inputSchemaHash = "2".repeat(64),
                    outputSchemaHash = "3".repeat(64),
                    preprocessVersion = "V1",
                    postprocessVersion = "V1",
                    runtimeName = "TFLITE_CPU",
                    runtimeVersion = "TEST_FIXTURE",
                    executionProvider = "CPU",
                    modelSessionId = "cls-session-$attemptId",
                )
                val inferenceId = "cls-inf-$attemptId-$speciesKey"
                val inputReceipt = RecognitionModelTensorReceipt(
                    inferenceId = inferenceId,
                    recognitionSessionId = sessionId,
                    attemptId = attemptId,
                    photoId = photoId,
                    canonicalPixelSha256 = photoSha,
                    modelIdentity = modelId,
                    tensorName = "input_0",
                    dataType = "FLOAT32",
                    shape = listOf(1L, 3L, 224L, 224L),
                    byteSize = 1L * 3L * 224L * 224L * 4L,
                    contentHash = "4".repeat(64),
                    startUptimeMs = nowMs,
                    endUptimeMs = nowMs + 10L,
                    validationStatus = "VALID",
                )
                val outputReceipt = RecognitionModelTensorReceipt(
                    inferenceId = inferenceId,
                    recognitionSessionId = sessionId,
                    attemptId = attemptId,
                    photoId = photoId,
                    canonicalPixelSha256 = photoSha,
                    modelIdentity = modelId,
                    tensorName = "output_0",
                    dataType = "FLOAT32",
                    shape = listOf(1L, 12L),
                    byteSize = 1L * 12L * 4L,
                    contentHash = "5".repeat(64),
                    startUptimeMs = nowMs + 10L,
                    endUptimeMs = nowMs + 45L,
                    validationStatus = "VALID",
                )
                RecognitionPrediction(
                    modelVersion = FishRecognitionEngine.PRODUCTION_RELEASE_TAG,
                    modelSha256 = FishRecognitionEngine.FROZEN_CLASSIFIER_SHA256,
                    top1 = top1,
                    candidates = listOf(top1),
                    latencyMs = 45L,
                    classifierInputReceipt = inputReceipt,
                    classifierOutputReceipt = outputReceipt,
                )
            } else null
            return ProductionRecognitionResult(
                status = assessment.status,
                detectorRun = detectorRun,
                assessment = assessment,
                prediction = prediction,
                cropPixels = if (ready) intArrayOf(216, 259, 691, 921) else null,
            )
        }

        fun subjectGeometry(): RecognitionSubjectGeometrySnapshot = RecognitionSubjectGeometrySnapshot(
            imageId = photoId,
            recognitionSessionId = sessionId,
            recognitionAttemptId = attemptId,
            photoSha256 = photoSha,
            sourceWidthPx = 1080,
            sourceHeightPx = 1440,
            detectorBox = NormalizedFishBox(.20f, .18f, .84f, .82f),
            detectorConfidence = .96f,
            subjectBox = NormalizedSourceRect(.18f, .16f, .86f, .84f),
            contour = listOf(
                RecognitionContourSegment(.30f, .30f, .70f, .30f, beginsContour = true),
                RecognitionContourSegment(.70f, .30f, .70f, .70f),
                RecognitionContourSegment(.70f, .70f, .30f, .70f),
                RecognitionContourSegment(.30f, .70f, .30f, .30f, closesContour = true),
            ),
            quality = FishSubjectQuality.GOOD,
            maskSize = 256,
            expectedMaskSize = 256,
            maskVersion = maskVersion,
            maskSha256 = maskSha,
            photoIdentity = photoIdentity,
        )

        fun processingPhoto(includePStar: Boolean = true): RecognitionProcessingPhotoSnapshot {
            val transform = calculateRecognitionImageTransform(1080f, 1920f, 1080, 1440)
            return RecognitionProcessingPhotoSnapshot(
                imageId = photoId,
                viewportBoundsInWindow = RecognitionRevealWindowRect(0f, 0f, 1080f, 1920f),
                sourceToViewport = transform,
                photoBoundsInWindow = RecognitionRevealWindowRect(0f, 240f, 1080f, 1680f),
                cornerRadiusPx = 36f,
                processingOrbCenterInWindow = DisplayPoint(540f, 1720f),
                processingOrbCoreDiameterPx = 152f,
                contactPointNormalizedSource = pStarSource.takeIf { includePStar },
                contactPointMaskSha256 = if (includePStar) maskSha else "",
                contactPointMaskVersion = if (includePStar) maskVersion else -1L,
                contactPointGeometryVersion = if (includePStar) geometryVersion else 0L,
                photoIdentity = photoIdentity,
                geometryVersion = geometryVersion,
            )
        }

        fun fishPathSnapshot(photo: RecognitionProcessingPhotoSnapshot): RecognitionFishPathSnapshot {
            val mapped = photo.sourceToViewport.mapNormalized(pStarSource.x, pStarSource.y)
            val pStarVp = WaterLightPathPoint(mapped.x, mapped.y)
            val orb = WaterLightPathPoint(540f, 1720f)
            val perim = WaterLightPathPoint(540f, 1680f)
            val branch = WaterLightPathPoint(420f, 1180f)
            val pStarNorm = WaterLightPathPoint(pStarSource.x, pStarSource.y)
            val fId = "waterlight:$sessionId:$attemptId:$photoId:1:$geometryVersion:mask:${maskSha.take(16)}:$maskVersion:" +
                "${"%.6f".format(java.util.Locale.US, pStarNorm.x)}:${"%.6f".format(java.util.Locale.US, pStarNorm.y)}"
            val orbRel = WaterLightPathGeometryFactory.between(orb, perim, seed = 1)!!
            val perimBr = WaterLightPathGeometryFactory.between(perim, branch, seed = 2)!!
            val fishSeg = WaterLightPathGeometryFactory.between(branch, pStarVp, seed = 3)!!
            val r1 = WaterLightPathGeometryFactory.between(pStarVp, branch, seed = 4)!!
            val r2 = WaterLightPathGeometryFactory.between(branch, perim, seed = 5)!!
            val r3 = WaterLightPathGeometryFactory.between(perim, orb, seed = 6)!!
            val base = RecognitionFishPathSnapshot(
                sessionId = sessionId,
                attemptId = attemptId,
                imageId = photoId,
                photoSha256 = photoSha,
                photoContentVersion = 1L,
                maskSha256 = maskSha,
                maskVersion = maskVersion,
                geometryVersion = geometryVersion,
                pStarNormalizedSource = pStarNorm,
                fishPathId = fId,
                fishPathGeometry = fishSeg,
                perimeterBranch = perimBr,
                orbReleasePath = orbRel,
                returnPathId = fId,
                returnPathSegments = listOf(r1, r2, r3),
                sourceCoordinateSpace = fishSeg.coordinateSpace,
                creationTimestampMonotonicMs = nowMs,
                creationEventSequence = 1L,
                pStarViewport = pStarVp,
                photoIdentity = photoIdentity,
            )
            return base.copy(snapshotSha256 = base.calculateContentSha256())
        }

        fun startSessionAndCommitPhotoFirstFrame() {
            store.beginAttempt(sessionId, attemptId, image, createdTimestampUptimeMs = nowMs)
            controller.beginNewSession(sceneIdentity, debugBuild = false, nowMs = nowMs)
            assertNotNull(tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, nowMs, gateIdentity()))
            nowMs += 50L
            assertTrue(controller.markPhotoFirstFrameCommitted(sceneIdentity, nowMs))
            assertTrue(tracker.isSatisfied(RecognitionGateId.PHOTO_FIRST_FRAME))
        }

        fun bindProcessingGeometryAndOrbAnchor(includePStar: Boolean = true): RecognitionProcessingPhotoSnapshot {
            val photo = processingPhoto(includePStar = includePStar)
            val measuredPhotoAt = nowMs + 10L
            val measuredOrbAt = nowMs + 15L
            nowMs += 20L
            controller.onPhotoTransformAvailable(
                ready = true,
                currentIdentity = sceneIdentity,
                geometryVersion = geometryVersion,
                viewportIdentity = viewport,
                measuredAtUptimeMs = measuredPhotoAt,
                submittedAtUptimeMs = nowMs,
                sourceEventId = "TEST_FIXTURE:PHOTO_GEOM",
            )
            controller.onOrbAnchorAvailable(
                ready = true,
                currentIdentity = sceneIdentity,
                geometryVersion = geometryVersion,
                centerX = 540f,
                centerY = 1720f,
                radiusPx = 76f,
                viewportIdentity = viewport,
                measuredAtUptimeMs = measuredOrbAt,
                submittedAtUptimeMs = nowMs,
                sourceEventId = "TEST_FIXTURE:ORB_ANCHOR",
            )
            nowMs += 30L
            assertNotNull(tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, nowMs, gateIdentity(includeGeom = true)))
            nowMs += 5L
            assertTrue(controller.resubmitCachedProcessingGeometryIfReady(nowMs))
            assertTrue(tracker.isSatisfied(RecognitionGateId.PROCESSING_GEOMETRY))
            nowMs += 30L
            assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(nowMs))
            assertNotNull(tracker.armOnce(RecognitionGateId.ORB_ANCHOR, nowMs, gateIdentity(includeGeom = true)))
            nowMs += 5L
            assertTrue(controller.resubmitCachedOrbAnchorIfReady(nowMs))
            assertTrue(tracker.isSatisfied(RecognitionGateId.ORB_ANCHOR))
            store.updateProcessingPhoto(key, photo)
            return photo
        }

        fun acceptAbsorbEvent(snap: RecognitionFishPathSnapshot) {
            controller.beginStepPreview(RecognitionSceneStage.PATH_TO_FISH, nowMs)
            val completed = controller.currentFrame(sceneIdentity, nowMs, geometryVersion).copy(stageProgress = 1f)
            val wlFrame = WaterLightFrame(
                sessionId = sessionId, photoSha256 = photoSha,
                elapsedMs = completed.opticalReferenceElapsedMs,
                opticalReferenceElapsedMs = completed.opticalReferenceElapsedMs,
                phase = WaterLightPhase.PROCESSING, completion = 1f, reducedMotion = false,
                geometryVersion = geometryVersion, attemptId = attemptId, imageId = photoId,
                photoContentVersion = 1L, eventSequence = completed.eventSequence,
                sceneFrameOverride = completed, photoIdentity = photoIdentity,
            )
            val absorb = WaterLightEnergy.at(
                frame = wlFrame, trustedMask = true,
                pathGeometry = snap.fishPathGeometry,
                pathIdOverride = snap.fishPathId,
                pathMaskSha256 = snap.maskSha256,
                pathMaskVersion = snap.maskVersion,
                pathGeometryVersion = snap.geometryVersion,
                pathContactPointNormalizedSource = snap.pStarNormalizedSource,
            )!!
            assertTrue(controller.recordEnergyEventWithReason(completed, absorb).accepted)
        }

        fun commitModelsAndBindFishPath(
            photo: RecognitionProcessingPhotoSnapshot,
            result: ProductionRecognitionResult = productionResult(),
        ): RecognitionFishPathSnapshot {
            val subjectGeo = subjectGeometry()
            val subjectRes = FishSubjectResult(
                status = SubjectStatus.READY,
                width = 256,
                height = 256,
                maskSha256 = maskSha,
            )
            store.recordClassifierResult(key, result, inferenceAsset = null, highConfidenceResult = true)
            store.updateSubject(key, subjectRes, subjectGeo)
            controller.updateModelJoin(
                detectorReady = true,
                classifierReady = true,
                magicTouchTerminal = true,
                maskTrusted = true,
                contourValid = true,
                contourClosed = true,
                currentIdentity = sceneIdentity,
                maskSha256 = maskSha,
                maskVersion = maskVersion,
            )
            assertTrue(
                controller.onMaskTerminal(
                    trusted = true,
                    contourValid = true,
                    contourClosed = true,
                    currentIdentity = sceneIdentity,
                    terminalState = RecognitionMaskTerminalState.READY_TRUSTED,
                    nowMs = nowMs,
                ),
            )
            val snap = fishPathSnapshot(photo)
            assertTrue(
                controller.onFishContactPathAvailable(
                    pathId = snap.fishPathId,
                    maskSha256 = maskSha,
                    maskVersion = maskVersion,
                    geometryVersion = geometryVersion,
                    contactPointNormalizedSource = snap.pStarNormalizedSource,
                    currentIdentity = sceneIdentity,
                ),
            )
            acceptAbsorbEvent(snap)
            val controllerPrepared = controller.prepareFishPathSnapshot(snap, sceneIdentity)
            val storePrepared = store.prepareFishPathSnapshot(key, snap)
            assertTrue(controllerPrepared && storePrepared)
            val commitId = RecognitionPathBindingIdentity(
                recognitionSessionId = sessionId,
                attemptId = attemptId,
                photoId = photoId,
                photoIdentityHash = photoSha,
                pathSnapshotContentHash = snap.calculateContentSha256(),
                fishPathId = snap.fishPathId,
                maskSha256 = maskSha,
                maskVersion = maskVersion,
                geometryVersion = geometryVersion,
            )
            val receipt = coordinator.commit(
                identity = commitId,
                nowUptimeMs = nowMs,
                controllerPrepared = controllerPrepared,
                storePrepared = storePrepared,
                commitController = { r -> controller.commitFishPathBinding(r, sceneIdentity) },
                commitStore = { r -> store.commitPreparedFishPathSnapshot(key, r) },
                compensateController = { r -> controller.abortFishPathBinding(r) },
                abortPreparedController = { controller.clearPreparedFishPathSnapshot() },
                abortStore = { r -> store.abortPreparedFishPathSnapshot(key, r?.receiptId) },
            )
            assertNotNull(receipt)
            assertEquals(RecognitionFishPathSnapshotBindingState.BOUND, store.snapshot?.fishPathSnapshotBindingState)
            assertTrue(controller.fishPathSnapshotReady())
            controller.onRevealDecision(RecognitionRevealDecisionState.FISH_FOCUS_READY, nowMs, sceneIdentity)
            return snap
        }
    }

    @Test
    fun happyPath_photoFirstFramePresentedToResultSceneStableEndToEnd() {
        val h = TestHarness()
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor()
        val result = h.productionResult(speciesKey = "grass_carp", speciesName = "草鱼", confidence = .94f)
        val fishPath = h.commitModelsAndBindFishPath(photo, result)

        // Contour A -> B -> C strict real draw receipts
        h.nowMs += 200L
        h.controller.beginStepPreview(RecognitionSceneStage.CONTOUR_A, h.nowMs)
        assertTrue(
            h.controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    identity = h.sceneIdentity, stage = RecognitionSceneStage.CONTOUR_A,
                    maskSha256 = h.maskSha, maskVersion = h.maskVersion, geometryVersion = h.geometryVersion,
                    fishPathId = fishPath.fishPathId, stageProgress = 1f, renderedContourProgress = 1f / 3f,
                    contourStrokeDrawn = true, drawPassSequence = 10L,
                ).withVerifiedGlEvidence(fishPath.calculateContentSha256(), h.nowMs),
                h.sceneIdentity,
            ),
        )
        h.nowMs += 500L
        h.controller.beginStepPreview(RecognitionSceneStage.CONTOUR_B, h.nowMs)
        assertTrue(
            h.controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    identity = h.sceneIdentity, stage = RecognitionSceneStage.CONTOUR_B,
                    maskSha256 = h.maskSha, maskVersion = h.maskVersion, geometryVersion = h.geometryVersion,
                    fishPathId = fishPath.fishPathId, stageProgress = 1f, renderedContourProgress = 2f / 3f,
                    contourStrokeDrawn = true, drawPassSequence = 11L,
                ).withVerifiedGlEvidence(fishPath.calculateContentSha256(), h.nowMs),
                h.sceneIdentity,
            ),
        )
        h.nowMs += 500L
        h.controller.beginStepPreview(RecognitionSceneStage.CONTOUR_C, h.nowMs)
        assertTrue(
            h.controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    identity = h.sceneIdentity, stage = RecognitionSceneStage.CONTOUR_C,
                    maskSha256 = h.maskSha, maskVersion = h.maskVersion, geometryVersion = h.geometryVersion,
                    fishPathId = fishPath.fishPathId, stageProgress = 1f, renderedContourProgress = 1f,
                    contourStrokeDrawn = true, drawPassSequence = 12L,
                ).withVerifiedGlEvidence(fishPath.calculateContentSha256(), h.nowMs),
                h.sceneIdentity,
            ),
        )

        // Stage 09 FISH_GOLD_PEAK: Gold render + uninterrupted 1000ms stability window
        h.controller.playProductionTimeline(h.nowMs, h.nowMs)
        h.nowMs += 500L
        assertEquals(RecognitionSceneStage.FISH_GOLD_PEAK, h.controller.currentSceneStage(h.nowMs))
        val goldStageStartedAt = h.nowMs
        for (frameIndex in 0L..10L) {
            h.nowMs = goldStageStartedAt + frameIndex * 100L
            assertTrue(
                h.controller.onFishGoldRenderComplete(
                    RecognitionFishGoldRenderReceipt(
                    identity = h.sceneIdentity, stage = RecognitionSceneStage.FISH_GOLD_PEAK,
                    maskSha256 = h.maskSha, maskVersion = h.maskVersion, geometryVersion = h.geometryVersion,
                    fishPathId = fishPath.fishPathId, renderedProgress = frameIndex / 10f,
                    contourDrawn = true, goldCoreDrawn = true, softGlowDrawn = true,
                    outerHaloDrawn = true, glintDrawn = true, drawPassSequence = 13L + frameIndex,
                    ).withVerifiedGlEvidence(fishPath.calculateContentSha256(), h.nowMs),
                    h.sceneIdentity,
                ),
            )
            if (frameIndex < 10L) {
                assertEquals(
                    "Must remain in FISH_GOLD_PEAK until the presented stability window completes",
                    RecognitionSceneStage.FISH_GOLD_PEAK,
                    h.controller.currentSceneStage(h.nowMs),
                )
            }
        }
        assertEquals("Must advance only after a full presented 1000ms window", RecognitionSceneStage.ORB_RETURN, h.controller.currentSceneStage(h.nowMs))
        assertTrue(h.controller.fishStabilitySnapshot().stable)

        // Atomic ResultSnapshot commit + Result navigation + attachment
        val handoff = h.store.completeAttempt(
            key = h.key,
            result = result,
            highConfidenceResult = true,
            inferenceAsset = null,
            handoffTimestampUptimeMs = h.nowMs,
        )
        assertNotNull(handoff)
        assertEquals(RecognitionRevealEligibility.FULL_REVEAL, handoff!!.eligibility)
        assertEquals(fishPath.fishPathId, handoff.fishPathSnapshot?.fishPathId)
        val committed = h.store.snapshot?.committedResultSnapshot
        assertNotNull(committed)
        assertEquals(RecognitionOutcome.FULL_REVEAL, committed!!.recognitionOutcome)
        assertTrue(committed.isValid())
        assertTrue(h.store.requestResultNavigation(h.key, h.nowMs + 10L))
        assertTrue(h.store.markResultAttached(h.key, h.nowMs + 20L))
        assertTrue(h.store.claimPlayback(h.key))
        assertTrue(h.store.startPlayback(h.key))

        // T21: Glyph real path descriptor + draw receipt + frame presentation verification
        h.nowMs += 100L
        h.controller.beginStepPreview(RecognitionSceneStage.SPECIES_NAME_REVEAL, h.nowMs)
        val glyphDesc = RecognitionGlyphPathDescriptor(
            identity = h.sceneIdentity,
            speciesKey = "grass_carp",
            speciesName = "草鱼",
            pathId = "TEST_FIXTURE:glyph:grass_carp",
            geometryVersion = h.geometryVersion,
            expectedCharacterCount = 2,
            builtCharacterCount = 2,
            contourCount = 6,
            totalPathLengthPx = 312f,
            bounds = RecognitionGlyphBounds(0f, 0f, 180f, 76f),
        )
        val glyphDraw = RecognitionGlyphDrawReceipt(
            identity = h.sceneIdentity,
            speciesKey = "grass_carp",
            speciesName = "草鱼",
            pathId = glyphDesc.pathId,
            geometryVersion = h.geometryVersion,
            renderedProgress = 1f,
            fillPathDrawn = true,
            contourPathDrawn = true,
            drawPassSequence = 21L,
            snapshotId = committed.snapshotId,
            snapshotContentHash = committed.contentHash,
        )
        val glyphFrameReceipt = RecognitionFramePresentedReceipt(
            identity = h.sceneIdentity,
            snapshotId = committed.snapshotId,
            snapshotContentHash = committed.contentHash,
            renderer = "COMPOSE_TEXT_GLYPH",
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            checkpointId = "KF18",
            frameSequence = 21L,
            geometryVersion = h.geometryVersion,
            drawPassSequence = 21L,
            presentFenceSignalTimeNanos = h.nowMs * 1_000_000L,
            observedAtUptimeMs = h.nowMs,
        )
        val glyphReadiness = RecognitionGlyphReadiness(
            speciesResultReady = true,
            glyphPathReady = true,
            glyphRevealRendered = true,
            nameStable = true,
            descriptor = glyphDesc,
            renderReceipt = glyphDraw,
            framePresentedReceipt = glyphFrameReceipt,
        )
        assertTrue(RecognitionGlyphReadinessContract.isNameStableClaim(h.sceneIdentity, "grass_carp", "草鱼", glyphReadiness))
        h.controller.onGlyphPathReady(glyphReadiness, h.sceneIdentity)
        assertTrue(h.controller.onGlyphRevealRendered(glyphReadiness, h.sceneIdentity))

        // Stage 13.1–13.5 Result Handoff + Scene Owner Transfer -> RESULT_SCENE_STABLE
        h.nowMs += 50L
        assertNotNull(h.tracker.armOnce(RecognitionGateId.RESULT_HOST_GEOMETRY, h.nowMs, h.gateIdentity()))
        h.controller.setResultGeometryState(SceneGeometryState.READY, h.nowMs, h.sceneIdentity, geometryVersions = setOf(h.geometryVersion))
        assertTrue(h.tracker.isSatisfied(RecognitionGateId.RESULT_HOST_GEOMETRY))

        val resultId = requireNotNull(handoff.resultIdentity)
        // 13.1 NAME_STABLE on SPECIES_NAME_REVEAL
        h.nowMs += 40L
        val e1 = buildHandoffEvent(
            h = h, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL, substage = ResultHandoffSubstage.NAME_STABLE,
            seq = 1L, resultIdentity = resultId, fishPath = fishPath, glyphReadiness = glyphReadiness,
        )
        assertTrue(RecognitionResultHandoffConsumer.consume(h.key, e1, h.store, h.controller).accepted)

        // Transition to RESIDUE_SETTLE for 13.2–13.5
        h.nowMs += 40L
        h.controller.beginStepPreview(RecognitionSceneStage.RESIDUE_SETTLE, h.nowMs)
        val e2 = buildHandoffEvent(
            h = h, stage = RecognitionSceneStage.RESIDUE_SETTLE, substage = ResultHandoffSubstage.PHOTO_SETTLE,
            seq = 2L, resultIdentity = resultId, fishPath = fishPath, glyphReadiness = glyphReadiness,
        )
        assertTrue(RecognitionResultHandoffConsumer.consume(h.key, e2, h.store, h.controller).accepted)

        h.nowMs += 40L
        val e3 = buildHandoffEvent(
            h = h, stage = RecognitionSceneStage.RESIDUE_SETTLE, substage = ResultHandoffSubstage.RESULT_SCENE_HANDOFF,
            seq = 3L, resultIdentity = resultId, fishPath = fishPath, glyphReadiness = glyphReadiness,
        )
        assertTrue(RecognitionResultHandoffConsumer.consume(h.key, e3, h.store, h.controller).accepted)
        val transfer = RecognitionSceneOwnerTransferReceipt(
            receiptId = "scene-owner:${h.attemptId}:3",
            recognitionSessionId = h.sessionId,
            attemptId = h.attemptId,
            photoId = h.photoId,
            photoIdentityHash = h.photoSha,
            snapshotId = committed.snapshotId,
            snapshotContentHash = committed.contentHash,
            handoffAckEventSequence = 3L,
            transferredAtUptimeMs = h.nowMs,
        )
        assertTrue(h.controller.transferResultSceneOwnership(transfer))
        assertTrue(h.store.transferSceneOwner(h.key, transfer))

        h.nowMs += 40L
        val infoReceipt = RecognitionResultInfoRenderReceipt(
            identity = h.sceneIdentity, resultIdentity = resultId,
            geometryVersion = h.geometryVersion, renderedProgress = 1f,
            layoutWidthPx = 1080, layoutHeightPx = 420, contentDrawn = true, drawPassSequence = 31L,
        )
        val e4 = buildHandoffEvent(
            h = h, stage = RecognitionSceneStage.RESIDUE_SETTLE, substage = ResultHandoffSubstage.RESULT_INFO_ARRIVAL,
            seq = 4L, resultIdentity = resultId, fishPath = fishPath, glyphReadiness = glyphReadiness, infoReceipt = infoReceipt,
        )
        assertTrue(RecognitionResultHandoffConsumer.consume(h.key, e4, h.store, h.controller).accepted)

        // Optical residue settle + SETTLE event before 13.5 RESULT_SCENE_STABLE
        h.nowMs += 40L
        val settleScene = h.controller.currentFrame(h.sceneIdentity, h.nowMs, h.geometryVersion).copy(stageProgress = 1f)
        val settleWl = WaterLightFrame(
            sessionId = h.sessionId, photoSha256 = h.photoSha,
            elapsedMs = settleScene.opticalReferenceElapsedMs,
            opticalReferenceElapsedMs = settleScene.opticalReferenceElapsedMs,
            phase = WaterLightPhase.RESIDUE, completion = 1f, reducedMotion = false,
            geometryVersion = h.geometryVersion, attemptId = h.attemptId, imageId = h.photoId,
            photoContentVersion = 1L, eventSequence = settleScene.eventSequence, sceneFrameOverride = settleScene,
            photoIdentity = h.photoIdentity,
        )
        val settleEvent = WaterLightEnergy.at(
            frame = settleWl, trustedMask = true, successfulRevealAllowed = true,
            pathGeometry = fishPath.orbReleasePath,
        )!!
        assertTrue(h.controller.recordEnergyEventWithReason(settleScene, settleEvent).accepted)
        assertTrue(
            h.controller.onResidueRenderComplete(
                RecognitionResidueRenderReceipt(
                    identity = h.sceneIdentity, stage = RecognitionSceneStage.RESIDUE_SETTLE,
                    stageProgress = 1f, afterglowAlpha = 0f, residueCanvasSubmitted = true, drawPassSequence = 41L,
                ),
                h.sceneIdentity,
            ),
        )

        h.nowMs += 40L
        val stableReceipt = RecognitionResultStableRenderReceipt(
            identity = h.sceneIdentity, resultIdentity = resultId,
            geometryVersion = h.geometryVersion,
            completedPrerequisites = ResultHandoffSubstage.entries.dropLast(1).toSet(),
            photoProgress = 1f, resultInfoProgress = 1f, opticalResidueComplete = true,
            layoutWidthPx = 1080, layoutHeightPx = 1920, contentDrawn = true, drawPassSequence = 42L,
        )
        val e5 = buildHandoffEvent(
            h = h, stage = RecognitionSceneStage.RESIDUE_SETTLE, substage = ResultHandoffSubstage.RESULT_SCENE_STABLE,
            seq = 5L, resultIdentity = resultId, fishPath = fishPath, glyphReadiness = glyphReadiness, stableReceipt = stableReceipt,
        )
        assertTrue(RecognitionResultHandoffConsumer.consume(h.key, e5, h.store, h.controller).accepted)
        assertTrue(h.controller.resultSceneStable)
        assertTrue(h.store.snapshot?.resultHandoffState?.resultSceneStable == true)
    }

    @Test
    fun softGlyphFailureCompletesInteractiveBusinessResultWithoutClaimingFullReveal() {
        val h = TestHarness(attemptId = "attempt-native-result")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor()
        val result = h.productionResult(speciesKey = "grass_carp", speciesName = "草鱼", confidence = .94f)
        val fishPath = h.commitModelsAndBindFishPath(photo, result)
        val handoff = h.store.completeAttempt(h.key, result, true, null, h.nowMs)!!
        val committed = requireNotNull(h.store.snapshot?.committedResultSnapshot)
        assertTrue(h.store.requestResultNavigation(h.key, h.nowMs + 10L))
        assertTrue(h.store.markResultAttached(h.key, h.nowMs + 20L))
        assertTrue(h.store.claimPlayback(h.key))
        assertTrue(h.store.startPlayback(h.key))

        h.nowMs += 100L
        h.controller.setResultGeometryState(SceneGeometryState.READY, h.nowMs, h.sceneIdentity, setOf(h.geometryVersion))
        h.controller.beginStepPreview(RecognitionSceneStage.SPECIES_NAME_REVEAL, h.nowMs)
        val failureCode = "GLYPH_REVEAL_NAME_STABLE_TIMEOUT"
        assertFalse(h.controller.onGateFailure(
            RecognitionGateId.GLYPH_REVEAL_NAME_STABLE,
            failureCode,
            h.nowMs + 1L,
            RecognitionGateFailureKind.SOFT_TIMEOUT,
        ))
        assertTrue(h.controller.nativeNameFallbackRequired())

        val nativeFrame = RecognitionFramePresentedReceipt(
            identity = h.sceneIdentity,
            snapshotId = null,
            snapshotContentHash = null,
            renderer = RecognitionNativeNameRenderReceipt.RENDERER,
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            checkpointId = RecognitionNativeNameRenderReceipt.CHECKPOINT_ID,
            frameSequence = 51L,
            geometryVersion = h.geometryVersion,
            drawPassSequence = 51L,
            presentFenceSignalTimeNanos = (h.nowMs + 2L) * 1_000_000L,
            observedAtUptimeMs = h.nowMs + 2L,
        )
        val nativeNameReceipt = RecognitionNativeNameRenderReceipt(
            identity = h.sceneIdentity,
            speciesKey = "grass_carp",
            speciesName = "草鱼",
            geometryVersion = h.geometryVersion,
            widthPx = 480,
            heightPx = 88,
            drawPassSequence = 51L,
            framePresentedReceipt = nativeFrame,
        )
        val resultIdentity = requireNotNull(handoff.resultIdentity)
        fun nativeEvent(
            stage: RecognitionSceneStage,
            substage: ResultHandoffSubstage,
            seq: Long,
            infoReceipt: RecognitionResultInfoRenderReceipt? = null,
            businessReceipt: RecognitionBusinessResultStableReceipt? = null,
        ) = buildHandoffEvent(
            h = h,
            stage = stage,
            substage = substage,
            seq = seq,
            resultIdentity = resultIdentity,
            fishPath = fishPath,
            infoReceipt = infoReceipt,
        ).copy(
            glyphReadiness = null,
            namePresentationMode = RecognitionNamePresentationMode.NATIVE_TEXT,
            degradationReason = failureCode,
            nativeNameRenderReceipt = nativeNameReceipt,
            businessStableRenderReceipt = businessReceipt,
        )

        h.nowMs += 10L
        val namePresented = RecognitionResultHandoffConsumer.consume(
            h.key,
            nativeEvent(RecognitionSceneStage.SPECIES_NAME_REVEAL, ResultHandoffSubstage.NAME_STABLE, 1L),
            h.store,
            h.controller,
        )
        assertTrue("native name receipt must be accepted: ${namePresented.rejectionReason}", namePresented.accepted)
        assertEquals(RecognitionSceneStage.RESIDUE_SETTLE, h.controller.advanceToNextStage(h.nowMs + 1L))

        h.nowMs += 20L
        val photoSettled = RecognitionResultHandoffConsumer.consume(
            h.key,
            nativeEvent(RecognitionSceneStage.RESIDUE_SETTLE, ResultHandoffSubstage.PHOTO_SETTLE, 2L),
            h.store,
            h.controller,
        )
        assertTrue("photo settle must follow native name: ${photoSettled.rejectionReason}", photoSettled.accepted)
        h.nowMs += 20L
        val handoffAck = RecognitionResultHandoffConsumer.consume(
            h.key,
            nativeEvent(RecognitionSceneStage.RESIDUE_SETTLE, ResultHandoffSubstage.RESULT_SCENE_HANDOFF, 3L),
            h.store,
            h.controller,
        )
        assertTrue("Result host handoff must complete: ${handoffAck.rejectionReason}", handoffAck.accepted)
        val ownerTransfer = RecognitionSceneOwnerTransferReceipt(
            receiptId = "scene-owner:${h.attemptId}:native",
            recognitionSessionId = h.sessionId,
            attemptId = h.attemptId,
            photoId = h.photoId,
            photoIdentityHash = h.photoSha,
            snapshotId = committed.snapshotId,
            snapshotContentHash = committed.contentHash,
            handoffAckEventSequence = 3L,
            transferredAtUptimeMs = h.nowMs,
        )
        assertTrue(h.controller.transferResultSceneOwnership(ownerTransfer))
        assertTrue(h.store.transferSceneOwner(h.key, ownerTransfer))

        h.nowMs += 20L
        val infoReceipt = RecognitionResultInfoRenderReceipt(
            identity = h.sceneIdentity,
            resultIdentity = resultIdentity,
            geometryVersion = h.geometryVersion,
            renderedProgress = 1f,
            layoutWidthPx = 1080,
            layoutHeightPx = 420,
            contentDrawn = true,
            drawPassSequence = 61L,
        )
        val infoArrival = RecognitionResultHandoffConsumer.consume(
            h.key,
            nativeEvent(RecognitionSceneStage.RESIDUE_SETTLE, ResultHandoffSubstage.RESULT_INFO_ARRIVAL, 4L, infoReceipt),
            h.store,
            h.controller,
        )
        assertTrue("classifier result info must arrive: ${infoArrival.rejectionReason}", infoArrival.accepted)

        h.nowMs += 20L
        val businessReceipt = RecognitionBusinessResultStableReceipt(
            identity = h.sceneIdentity,
            resultIdentity = resultIdentity,
            geometryVersion = h.geometryVersion,
            photoProgress = 1f,
            resultInfoProgress = 1f,
            layoutWidthPx = 1080,
            layoutHeightPx = 1920,
            contentDrawn = true,
            formInteractive = true,
            drawPassSequence = 62L,
        )
        val resultDelivered = RecognitionResultHandoffConsumer.consume(
            h.key,
            nativeEvent(
                RecognitionSceneStage.RESIDUE_SETTLE,
                ResultHandoffSubstage.RESULT_SCENE_STABLE,
                5L,
                businessReceipt = businessReceipt,
            ),
            h.store,
            h.controller,
        )
        assertTrue("interactive Result delivery must complete: ${resultDelivered.rejectionReason}", resultDelivered.accepted)
        assertEquals(RecognitionResultDeliveryOutcome.DEGRADED_COMPLETED, h.controller.resultDeliveryOutcome())
        assertFalse(h.controller.resultSceneStable)
        assertEquals(RecognitionResultDeliveryOutcome.DEGRADED_COMPLETED, h.store.snapshot?.resultHandoffState?.deliveryOutcome)
        assertFalse(h.store.snapshot?.resultHandoffState?.resultSceneStable == true)
        assertEquals(com.yujian.ai.ui.recognition.reveal.RevealPlaybackStatus.COMPLETED, h.store.snapshot?.resultHandoffState?.playbackStatus)
        assertTrue(h.store.snapshot?.resultHandoffState?.deliveryCompletedTimestampMs != null)
        assertTrue(h.store.snapshot?.resultHandoffState?.businessStableRenderReceipt?.formInteractive == true)
    }

    @Test
    fun staticResult_mediumConfidenceCommitsCleanlyWithoutFakeFishPath() {
        val h = TestHarness(attemptId = "attempt-static-flow")
        h.startSessionAndCommitPhotoFirstFrame()
        val result = h.productionResult(speciesKey = "crucian_carp", speciesName = "鲫鱼", confidence = .68f)
        h.store.recordClassifierResult(h.key, result, inferenceAsset = null, highConfidenceResult = false)
        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, h.store.revealDecisionFor(h.key))

        val handoff = h.store.completeAttempt(
            key = h.key,
            result = result,
            highConfidenceResult = false,
            inferenceAsset = null,
            handoffTimestampUptimeMs = h.nowMs + 100L,
        )
        assertNotNull("STATIC_RESULT must commit instead of rejecting snapshot", handoff)
        assertEquals(RecognitionRevealEligibility.STATIC_RESULT, handoff!!.eligibility)
        assertNull(handoff.fishPathSnapshot)
        assertEquals(RecognitionOutcome.STATIC_RESULT, h.store.snapshot?.committedResultSnapshot?.recognitionOutcome)
    }

    @Test
    fun sealedV3SurvivesLegacyDeadlineWithoutCreatingAPath() {
        for (elapsed in listOf(59_999L, 60_000L, 69_713L)) {
            val h = TestHarness()
            h.startSessionAndCommitPhotoFirstFrame()
            val result = h.productionResult(confidence = .94f)
            h.store.recordClassifierResult(h.key, result, inferenceAsset = null, highConfidenceResult = true)
            val evidence = com.yujian.ai.ui.recognition.reveal.RecognitionV3RevealEvidence(
                h.photoSha, "a".repeat(64), "b".repeat(64), 4, 25,
                .1f, .2f, .9f, .8f, .91f, 412L, "grass_carp", "草鱼", .94f,
                h.nowMs, h.photoId, h.key.recognitionAttemptId, h.key.recognitionSessionId,
            )
            assertFalse(h.store.recordV3RevealEvidence(h.key, evidence.copy(attemptId = "stale")))
            assertFalse(h.store.recordV3RevealEvidence(h.key, evidence.copy(photoSha256 = "other")))
            assertFalse(h.store.recordV3RevealEvidence(h.key, evidence.copy(speciesKey = "other")))
            assertFalse(h.store.recordV3RevealEvidence(h.key, evidence.copy(contourPoints = 0)))
            assertTrue(h.store.recordV3RevealEvidence(h.key, evidence))
            val time = requireNotNull(h.store.snapshot).attemptStartedUptimeMs + elapsed
            if (elapsed == 60_000L) assertFalse(h.store.expirePendingPathBinding(h.key, time))
            assertNull(h.store.recordClassifierResult(h.key, result, null, highConfidenceResult = false))
            val handoff = h.store.completeAttempt(h.key, result, true, null, time)
            assertEquals("V3 after ${elapsed}ms", RecognitionRevealDecisionState.STATIC_RESULT, handoff?.revealDecision)
            assertNull(handoff?.fishPathSnapshot)
            assertTrue(h.store.requestResultNavigation(h.key, time + 1))
            assertFalse(h.store.requestResultNavigation(h.key, time + 2))
        }
    }

    @Test
    fun noContourStillNeedsThisPhotoAndHighConfidenceBeforeNavigation() {
        for (high in listOf(false,true)) {
            val h = TestHarness()
            h.startSessionAndCommitPhotoFirstFrame()
            val result = h.productionResult(confidence = if (high) .94f else .68f)
            h.store.recordClassifierResult(h.key,result,inferenceAsset=null,highConfidenceResult=high)
            val code="MAGICTOUCH_MASK_EMPTY_AFTER_THRESHOLD"
            val receipt=com.yujian.ai.ui.recognition.reveal.PhotoRevealReceipt(
                h.key,h.photoId,h.photoSha,requireNotNull(h.image.photoIdentity).photoContentVersion,
                "grass_carp","草鱼",code,h.nowMs,h.nowMs+10,h.nowMs+30,h.nowMs+20)
            assertFalse(h.store.recordPhotoReveal(receipt))
            h.store.updateSubject(h.key,FishSubjectResult(SubjectStatus.FAILED,errorCode=code),null)
            assertFalse(h.store.recordPhotoReveal(receipt.copy(key=h.key.copy(recognitionAttemptId="old"))))
            assertFalse(h.store.recordPhotoReveal(receipt.copy(version=receipt.version+1)))
            assertFalse(h.store.recordPhotoReveal(receipt.copy(photoSha="c".repeat(64))))
            assertFalse(h.store.recordPhotoReveal(receipt.copy(terminal="MASK_UNTRUSTED")))
            assertFalse(h.store.recordPhotoReveal(receipt.copy(species="other")))
            assertEquals(high,h.store.recordPhotoReveal(receipt))
            assertFalse(h.store.recordPhotoReveal(receipt))
            if (!high) continue
            h.store.updateSubject(h.key,FishSubjectResult(SubjectStatus.PROCESSING),null)
            assertEquals(code,h.store.snapshot?.subjectResult?.errorCode)
            assertNull(h.store.recordClassifierResult(h.key,result,null,highConfidenceResult=false))
            assertEquals(RecognitionRevealDecisionState.STATIC_RESULT,h.store.revealDecisionFor(h.key))
            val handoff=requireNotNull(h.store.completeAttempt(h.key,result,highConfidenceResult=true,
                inferenceAsset=null,handoffTimestampUptimeMs=h.nowMs+100))
            assertNull(handoff.fishPathSnapshot)
            assertEquals("grass_carp",handoff.resultIdentity)
            assertTrue(h.store.requestResultNavigation(h.key,h.nowMs+110))
            assertTrue(h.store.navigationAccepted(h.key))
        }
    }

    @Test
    fun untrustedMagicTouchSkipsFishPathButStillDeliversTheSpeciesResult() {
        val h = TestHarness(attemptId = "attempt-mask-untrusted-result")
        h.startSessionAndCommitPhotoFirstFrame()
        val result = h.productionResult(confidence = .68f)
        h.store.recordClassifierResult(h.key, result, inferenceAsset = null, highConfidenceResult = false)
        h.store.updateSubject(
            h.key,
            FishSubjectResult(SubjectStatus.FAILED, errorCode = "MASK_UNTRUSTED"),
            geometry = null,
        )

        assertEquals(RecognitionRevealDecisionState.STATIC_RESULT, h.store.revealDecisionFor(h.key))
        val handoff = h.store.completeAttempt(
            key = h.key,
            result = result,
            highConfidenceResult = false,
            inferenceAsset = null,
            handoffTimestampUptimeMs = h.nowMs + 100L,
        )
        assertNotNull("untrusted mask cannot block Result delivery", handoff)
        assertEquals(RecognitionRevealEligibility.STATIC_RESULT, handoff!!.eligibility)
        assertNull("untrusted mask must not create FishPath", handoff.fishPathSnapshot)
        assertEquals("grass_carp", handoff.resultIdentity)
        assertTrue(h.store.requestResultNavigation(h.key, h.nowMs + 110L))
        assertTrue(h.store.navigationAccepted(h.key))
        assertTrue(h.store.markResultAttached(h.key, h.nowMs + 120L))
    }

    @Test
    fun negative01_orbAnchorTimeRaceRejectedWhenMeasuredAfterAcceptOrWrongGeometry() {
        val h = TestHarness(attemptId = "attempt-neg01")
        h.startSessionAndCommitPhotoFirstFrame()
        h.nowMs += 30L
        assertNotNull(h.tracker.armOnce(RecognitionGateId.PROCESSING_GEOMETRY, h.nowMs, h.gateIdentity(includeGeom = true)))
        h.controller.onPhotoTransformAvailable(
            true, h.sceneIdentity, geometryVersion = h.geometryVersion, viewportIdentity = h.viewport,
            measuredAtUptimeMs = h.nowMs - 5L, submittedAtUptimeMs = h.nowMs,
        )
        h.nowMs += 10L
        assertTrue(h.controller.resubmitCachedProcessingGeometryIfReady(h.nowMs))
        assertTrue(h.tracker.isSatisfied(RecognitionGateId.PROCESSING_GEOMETRY))

        h.nowMs += 20L
        assertNotNull(h.tracker.armOnce(RecognitionGateId.ORB_ANCHOR, h.nowMs, h.gateIdentity(includeGeom = true)))
        val spec = RecognitionGateDeadlinePolicyV1.spec(RecognitionGateId.ORB_ANCHOR)
        val earlyReceipt = RecognitionGateReceipt(
            receiptId = "neg01:early",
            receiptType = "PRODUCTION_SUCCESS",
            gateId = RecognitionGateId.ORB_ANCHOR,
            producerId = spec.producerId,
            producerVersion = spec.producerVersion,
            recognitionSessionId = h.sessionId,
            attemptId = h.attemptId,
            photoId = h.photoId,
            photoIdentityHash = h.photoSha,
            sourceEventId = "TEST_FIXTURE:EARLY_TS",
            eventSequence = h.tracker.nextExternalSequence(),
            stageId = RecognitionSceneStage.ORB_WAKE.name,
            geometryVersion = h.geometryVersion,
            monotonicTimestampMs = h.nowMs - 50L,
            measuredAtMonotonicMs = h.nowMs - 60L,
            resultStatus = "ACCEPTED",
            viewportIdentity = h.viewport,
        )
        assertFalse(h.tracker.acceptReceipt(earlyReceipt, nowUptimeMs = h.nowMs + 5L))
        assertFalse(h.tracker.isSatisfied(RecognitionGateId.ORB_ANCHOR))
    }

    @Test
    fun negative02_maskMisjudgmentCannotBeForcedByClassifierOrStageQuery() {
        val h = TestHarness(attemptId = "attempt-neg02")
        h.startSessionAndCommitPhotoFirstFrame()
        h.controller.updateModelJoin(
            detectorReady = true, classifierReady = true, magicTouchTerminal = false,
            maskTrusted = false, contourValid = false, contourClosed = false,
            currentIdentity = h.sceneIdentity,
        )
        h.nowMs += 500L
        h.controller.currentSceneStage(h.nowMs)
        assertEquals(RecognitionMaskTerminalState.RUNNING, h.controller.maskTerminalState())
        assertEquals(SceneMaskState.PENDING, h.controller.modelGates.magicTouch)
    }

    @Test
    fun negative03_decoderTimeoutForcesExplicitTerminalAndBlocksFullReveal() {
        val h = TestHarness(attemptId = "attempt-neg03")
        h.startSessionAndCommitPhotoFirstFrame()
        assertTrue(
            h.controller.onMaskTerminal(
                trusted = false,
                contourValid = false,
                contourClosed = false,
                failedTerminal = true,
                currentIdentity = h.sceneIdentity,
                terminalState = RecognitionMaskTerminalState.TIMED_OUT,
                nowMs = h.nowMs + 100L,
            ),
        )
        assertEquals(RecognitionMaskTerminalState.TIMED_OUT, h.controller.maskTerminalState())
        assertEquals(SceneMaskState.FAILED, h.controller.modelGates.magicTouch)
        val result = h.productionResult()
        h.store.recordClassifierResult(h.key, result, null, highConfidenceResult = true)
        h.store.updateSubject(h.key, FishSubjectResult(SubjectStatus.FAILED, errorCode = "MAGIC_TOUCH_DECODER_TIMEOUT"), null)
        assertEquals(RecognitionRevealDecisionState.ORB_ONLY_READY, h.store.revealDecisionFor(h.key))
    }

    @Test
    fun negative04_fishPathPrepareWaitingForInputsDefersCleanlyAndRetriesWhenInputsArrive() {
        val h = TestHarness(attemptId = "attempt-neg04")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.processingPhoto(includePStar = true)
        val snap = h.fishPathSnapshot(photo)
        assertFalse(h.store.prepareFishPathSnapshot(h.key, snap))
        assertTrue(h.store.isFishPathWaitingForInputs(h.key))
        h.controller.clearPreparedFishPathSnapshot()
        assertTrue(h.store.isFishPathWaitingForInputs(h.key))

        h.store.updateProcessingPhoto(h.key, photo)
        h.store.updateSubject(
            h.key,
            FishSubjectResult(SubjectStatus.READY, width = 256, height = 256, maskSha256 = h.maskSha),
            h.subjectGeometry(),
        )
        assertTrue(h.store.prepareFishPathSnapshot(h.key, snap))
    }

    @Test
    fun negative04b_fishPathPrepareWaitingForInputsThenInputsArriveThenCoordinatorCommitSucceeds() {
        val h = TestHarness(attemptId = "attempt-neg04b")
        h.startSessionAndCommitPhotoFirstFrame()
        // Initial processing photo arrives without P* contact fields (exact pre-sync state on device).
        h.bindProcessingGeometryAndOrbAnchor(includePStar = false)
        h.store.updateSubject(
            h.key,
            FishSubjectResult(SubjectStatus.READY, width = 256, height = 256, maskSha256 = h.maskSha),
            h.subjectGeometry(),
        )
        h.controller.updateModelJoin(
            detectorReady = true, classifierReady = true, magicTouchTerminal = true,
            maskTrusted = true, contourValid = true, contourClosed = true,
            currentIdentity = h.sceneIdentity, maskSha256 = h.maskSha, maskVersion = h.maskVersion,
        )
        val photoWithPStar = h.processingPhoto(includePStar = true)
        val snap = h.fishPathSnapshot(photoWithPStar)
        assertTrue(
            h.controller.onFishContactPathAvailable(
                snap.fishPathId, h.maskSha, h.maskVersion, h.geometryVersion, snap.pStarNormalizedSource, h.sceneIdentity,
            ),
        )
        h.acceptAbsorbEvent(snap)

        // First binding attempt arrives before updateProcessingPhoto publishes P* fields -> defers cleanly.
        assertTrue(h.controller.prepareFishPathSnapshot(snap, h.sceneIdentity))
        assertFalse(h.store.prepareFishPathSnapshot(h.key, snap))
        assertTrue(h.store.isFishPathWaitingForInputs(h.key))
        h.controller.clearPreparedFishPathSnapshot()

        // Measured processing photo with P* arrives: two-phase staged path must NOT leak to BOUND without receipt.
        h.store.updateProcessingPhoto(h.key, photoWithPStar)
        assertNull(h.store.snapshot?.fishPathSnapshot)
        assertEquals(
            RecognitionFishPathSnapshotBindingState.PREPARED,
            h.store.snapshot?.fishPathSnapshotBindingState,
        )
        assertNull(h.store.snapshot?.fishPathBindingCommitReceiptId)

        // Retry two-phase prepare + coordinator commit succeeds cleanly on both controller and store.
        val controllerPrepared = h.controller.prepareFishPathSnapshot(snap, h.sceneIdentity)
        val storePrepared = h.store.prepareFishPathSnapshot(h.key, snap)
        assertTrue(controllerPrepared)
        assertTrue(storePrepared)
        val commitId = RecognitionPathBindingIdentity(
            h.sessionId, h.attemptId, h.photoId, h.photoSha, snap.calculateContentSha256(),
            snap.fishPathId, h.maskSha, h.maskVersion, h.geometryVersion,
        )
        val committed = h.coordinator.commit(
            identity = commitId,
            nowUptimeMs = h.nowMs,
            controllerPrepared = controllerPrepared,
            storePrepared = storePrepared,
            commitController = { r -> h.controller.commitFishPathBinding(r, h.sceneIdentity) },
            commitStore = { r -> h.store.commitPreparedFishPathSnapshot(h.key, r) },
            compensateController = { r -> h.controller.abortFishPathBinding(r) },
            abortPreparedController = { h.controller.clearPreparedFishPathSnapshot() },
            abortStore = { r -> h.store.abortPreparedFishPathSnapshot(h.key, r?.receiptId) },
        )
        assertNotNull(committed)
        assertTrue(h.controller.fishPathSnapshotReady())
        assertEquals(snap, h.store.snapshot?.fishPathSnapshot)
        assertEquals(
            RecognitionFishPathSnapshotBindingState.BOUND,
            h.store.snapshot?.fishPathSnapshotBindingState,
        )
        assertEquals(committed?.receiptId, h.store.snapshot?.fishPathBindingCommitReceiptId)
    }

    @Test
    fun negative04c_preBoundFishPathWithoutReceiptStillCommitsFailClosed() {
        val h = TestHarness(attemptId = "attempt-neg04c")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor(includePStar = true)
        h.store.updateSubject(
            h.key,
            FishSubjectResult(SubjectStatus.READY, width = 256, height = 256, maskSha256 = h.maskSha),
            h.subjectGeometry(),
        )
        h.controller.updateModelJoin(
            detectorReady = true, classifierReady = true, magicTouchTerminal = true,
            maskTrusted = true, contourValid = true, contourClosed = true,
            currentIdentity = h.sceneIdentity, maskSha256 = h.maskSha, maskVersion = h.maskVersion,
        )
        val snap = h.fishPathSnapshot(photo)
        assertTrue(
            h.controller.onFishContactPathAvailable(
                snap.fishPathId, h.maskSha, h.maskVersion, h.geometryVersion, snap.pStarNormalizedSource, h.sceneIdentity,
            ),
        )
        h.acceptAbsorbEvent(snap)
        // Legacy one-phase update promotes directly to BOUND without a commit receipt.
        assertTrue(h.store.updateFishPathSnapshot(h.key, snap))
        assertEquals(RecognitionFishPathSnapshotBindingState.BOUND, h.store.snapshot?.fishPathSnapshotBindingState)
        assertNull(h.store.snapshot?.fishPathBindingCommitReceiptId)

        // Subsequent two-phase coordinator commit validates fail-closed and stamps receipt.
        assertTrue(h.controller.prepareFishPathSnapshot(snap, h.sceneIdentity))
        assertTrue(h.store.prepareFishPathSnapshot(h.key, snap))
        val commitId = RecognitionPathBindingIdentity(
            h.sessionId, h.attemptId, h.photoId, h.photoSha, snap.calculateContentSha256(),
            snap.fishPathId, h.maskSha, h.maskVersion, h.geometryVersion,
        )
        val committed = h.coordinator.commit(
            identity = commitId,
            nowUptimeMs = h.nowMs,
            controllerPrepared = true,
            storePrepared = true,
            commitController = { r -> h.controller.commitFishPathBinding(r, h.sceneIdentity) },
            commitStore = { r -> h.store.commitPreparedFishPathSnapshot(h.key, r) },
            compensateController = { r -> h.controller.abortFishPathBinding(r) },
            abortPreparedController = { h.controller.clearPreparedFishPathSnapshot() },
            abortStore = { r -> h.store.abortPreparedFishPathSnapshot(h.key, r?.receiptId) },
        )
        assertNotNull(committed)
        assertEquals(committed?.receiptId, h.store.snapshot?.fishPathBindingCommitReceiptId)
        assertEquals(snap, h.store.snapshot?.fishPathSnapshot)
    }

    @Test
    fun negative05_fishPathCommitFailureCompensatesControllerAndStore() {
        val h = TestHarness(attemptId = "attempt-neg05")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor()
        h.store.updateSubject(h.key, FishSubjectResult(SubjectStatus.READY, width = 256, height = 256, maskSha256 = h.maskSha), h.subjectGeometry())
        h.controller.updateModelJoin(
            detectorReady = true, classifierReady = true, magicTouchTerminal = true,
            maskTrusted = true, contourValid = true, contourClosed = true,
            currentIdentity = h.sceneIdentity, maskSha256 = h.maskSha, maskVersion = h.maskVersion,
        )
        val snap = h.fishPathSnapshot(photo)
        assertTrue(h.controller.onFishContactPathAvailable(snap.fishPathId, h.maskSha, h.maskVersion, h.geometryVersion, snap.pStarNormalizedSource, h.sceneIdentity))
        h.acceptAbsorbEvent(snap)
        assertTrue(h.controller.prepareFishPathSnapshot(snap, h.sceneIdentity))
        assertTrue(h.store.prepareFishPathSnapshot(h.key, snap))

        val commitId = RecognitionPathBindingIdentity(
            h.sessionId, h.attemptId, h.photoId, h.photoSha, snap.calculateContentSha256(),
            snap.fishPathId, h.maskSha, h.maskVersion, h.geometryVersion,
        )
        val committed = h.coordinator.commit(
            identity = commitId,
            nowUptimeMs = h.nowMs,
            controllerPrepared = true,
            storePrepared = true,
            commitController = { r -> h.controller.commitFishPathBinding(r, h.sceneIdentity) },
            commitStore = { false },
            compensateController = { r -> h.controller.abortFishPathBinding(r) },
            abortPreparedController = { h.controller.clearPreparedFishPathSnapshot() },
            abortStore = { r -> h.store.abortPreparedFishPathSnapshot(h.key, r?.receiptId) },
        )
        assertNull(committed)
        assertFalse(h.controller.fishPathSnapshotReady())
        assertNull(h.store.snapshot?.fishPathSnapshot)
    }

    @Test
    fun negative06_missingContourReceiptBlocksStageProgression() {
        val h = TestHarness(attemptId = "attempt-neg06")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor()
        h.commitModelsAndBindFishPath(photo)
        h.controller.beginStepPreview(RecognitionSceneStage.CONTOUR_A, h.nowMs)
        h.controller.playProductionTimeline(h.nowMs, h.nowMs)
        h.nowMs += 2_000L
        assertEquals(RecognitionSceneStage.CONTOUR_A, h.controller.currentSceneStage(h.nowMs))
    }

    @Test
    fun negative07_fishStability1000msInterruptionResetsTimer() {
        val h = TestHarness(attemptId = "attempt-neg07")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor()
        val snap = h.commitModelsAndBindFishPath(photo)
        h.controller.beginStepPreview(RecognitionSceneStage.CONTOUR_C, h.nowMs)
        assertTrue(
            h.controller.onContourRenderComplete(
                RecognitionContourRenderReceipt(
                    h.sceneIdentity, RecognitionSceneStage.CONTOUR_C, h.maskSha, h.maskVersion,
                    h.geometryVersion, snap.fishPathId, 1f, 1f, true, 1L,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), h.nowMs),
                h.sceneIdentity,
            ),
        )
        h.controller.playProductionTimeline(h.nowMs, h.nowMs)
        h.nowMs += 500L
        assertEquals(RecognitionSceneStage.FISH_GOLD_PEAK, h.controller.currentSceneStage(h.nowMs))
        val goldStartedAt = h.nowMs
        for (frameIndex in 0L..6L) {
            h.nowMs = goldStartedAt + frameIndex * 100L
            assertTrue(h.controller.onFishGoldRenderComplete(
                RecognitionFishGoldRenderReceipt(
                    h.sceneIdentity, RecognitionSceneStage.FISH_GOLD_PEAK, h.maskSha, h.maskVersion,
                    h.geometryVersion, snap.fishPathId, frameIndex / 10f, true, true, true, true, true, 2L + frameIndex,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), h.nowMs),
                h.sceneIdentity,
            ))
        }
        assertEquals(RecognitionSceneStage.FISH_GOLD_PEAK, h.controller.currentSceneStage(h.nowMs))
        assertTrue(h.controller.notifyFishStabilityDrift(h.nowMs, h.sceneIdentity))
        for (frameIndex in 0L..5L) {
            h.nowMs = goldStartedAt + 600L + frameIndex * 100L
            assertTrue(h.controller.onFishGoldRenderComplete(
                RecognitionFishGoldRenderReceipt(
                    h.sceneIdentity, RecognitionSceneStage.FISH_GOLD_PEAK, h.maskSha, h.maskVersion,
                    h.geometryVersion, snap.fishPathId, frameIndex / 10f, true, true, true, true, true, 9L + frameIndex,
                ).withVerifiedGlEvidence(snap.calculateContentSha256(), h.nowMs),
                h.sceneIdentity,
            ))
        }
        assertEquals(RecognitionSceneStage.FISH_GOLD_PEAK, h.controller.currentSceneStage(h.nowMs))
        assertEquals(1, h.controller.fishStabilitySnapshot().resetCount)
    }

    @Test
    fun negative08_glyphGenerationFailureBlocksNameStable() {
        val h = TestHarness(attemptId = "attempt-neg08")
        val brokenDescriptor = RecognitionGlyphPathDescriptor(
            identity = h.sceneIdentity,
            speciesKey = "grass_carp",
            speciesName = "草鱼",
            pathId = "TEST_FIXTURE:glyph:broken",
            geometryVersion = h.geometryVersion,
            expectedCharacterCount = 2,
            builtCharacterCount = 1,
            contourCount = 0,
            totalPathLengthPx = 0f,
            bounds = RecognitionGlyphBounds(0f, 0f, 0f, 0f),
        )
        val draw = RecognitionGlyphDrawReceipt(
            identity = h.sceneIdentity, speciesKey = "grass_carp", speciesName = "草鱼",
            pathId = brokenDescriptor.pathId, geometryVersion = h.geometryVersion,
            renderedProgress = 1f, fillPathDrawn = true, contourPathDrawn = true, drawPassSequence = 1L,
        )
        val readiness = RecognitionGlyphReadiness(
            speciesResultReady = true, glyphPathReady = true, glyphRevealRendered = true,
            nameStable = true, descriptor = brokenDescriptor, renderReceipt = draw,
        )
        assertFalse(RecognitionGlyphReadinessContract.isNameStableClaim(h.sceneIdentity, "grass_carp", "草鱼", readiness))
    }

    @Test
    fun negative09_orbReturnPathMismatchRejected() {
        val h = TestHarness(attemptId = "attempt-neg09")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor()
        val snap = h.commitModelsAndBindFishPath(photo)
        h.controller.beginStepPreview(RecognitionSceneStage.ORB_RETURN, h.nowMs)
        val sceneFrame = h.controller.currentFrame(h.sceneIdentity, h.nowMs, h.geometryVersion).copy(stageProgress = 1f)
        val wlFrame = WaterLightFrame(
            sessionId = h.sessionId, photoSha256 = h.photoSha,
            elapsedMs = sceneFrame.opticalReferenceElapsedMs,
            opticalReferenceElapsedMs = sceneFrame.opticalReferenceElapsedMs,
            phase = WaterLightPhase.PROCESSING, completion = 1f, reducedMotion = false,
            geometryVersion = h.geometryVersion, attemptId = h.attemptId, imageId = h.photoId,
            photoContentVersion = 1L, eventSequence = sceneFrame.eventSequence, sceneFrameOverride = sceneFrame,
            photoIdentity = h.photoIdentity,
        )
        val wrongReturn = WaterLightEnergy.at(
            frame = wlFrame,
            trustedMask = true,
            successfulRevealAllowed = true,
            pathSegments = snap.returnPathSegments,
            pathIdOverride = "${snap.returnPathId}:FORGED",
            pathMaskSha256 = h.maskSha,
            pathMaskVersion = h.maskVersion,
            pathGeometryVersion = h.geometryVersion,
            pathContactPointNormalizedSource = snap.pStarNormalizedSource,
        )!!
        assertEquals(EnergyFeedback.RETURN, wrongReturn.feedback)
        assertFalse(h.controller.recordEnergyEventWithReason(sceneFrame, wrongReturn).accepted)
    }

    @Test
    fun negative10_resultGeometryMissingRejectedAndEarlyReadyReplayed() {
        val h = TestHarness(attemptId = "attempt-neg10")
        h.startSessionAndCommitPhotoFirstFrame()
        h.nowMs += 40L
        assertNotNull(h.tracker.armOnce(RecognitionGateId.RESULT_HOST_GEOMETRY, h.nowMs, h.gateIdentity()))
        h.controller.setResultGeometryState(SceneGeometryState.INVALID, h.nowMs, h.sceneIdentity)
        assertFalse(h.tracker.isSatisfied(RecognitionGateId.RESULT_HOST_GEOMETRY))

        val h2 = TestHarness(attemptId = "attempt-neg10-replay")
        h2.startSessionAndCommitPhotoFirstFrame()
        h2.nowMs += 20L
        h2.controller.setResultGeometryState(SceneGeometryState.READY, h2.nowMs, h2.sceneIdentity, geometryVersions = setOf(h2.geometryVersion))
        h2.nowMs += 30L
        assertNotNull(h2.tracker.armOnce(RecognitionGateId.RESULT_HOST_GEOMETRY, h2.nowMs, h2.gateIdentity()))
        h2.nowMs += 5L
        assertTrue(h2.controller.resubmitResultHostGeometryIfReady(h2.nowMs))
        assertTrue(h2.tracker.isSatisfied(RecognitionGateId.RESULT_HOST_GEOMETRY))
    }

    @Test
    fun negative11_handoffAckMissingPreventsSceneOwnerTransferAndStableAndCompensatesSplitBrain() {
        val h = TestHarness(attemptId = "attempt-neg11")
        h.startSessionAndCommitPhotoFirstFrame()
        val photo = h.bindProcessingGeometryAndOrbAnchor()
        val snap = h.commitModelsAndBindFishPath(photo)
        val result = h.productionResult()
        val handoff = h.store.completeAttempt(h.key, result, true, null, h.nowMs)!!
        assertTrue(h.store.requestResultNavigation(h.key, h.nowMs + 10L))
        assertTrue(h.store.markResultAttached(h.key, h.nowMs + 20L))

        val resultId = requireNotNull(handoff.resultIdentity)
        val skipped = buildHandoffEvent(
            h = h, stage = RecognitionSceneStage.RESIDUE_SETTLE, substage = ResultHandoffSubstage.RESULT_SCENE_STABLE,
            seq = 1L, resultIdentity = resultId, fishPath = snap,
        )
        val rejected = RecognitionResultHandoffConsumer.consume(h.key, skipped, h.store, h.controller)
        assertFalse(rejected.accepted)
        assertFalse(h.store.snapshot?.resultHandoffState?.resultSceneStable == true)

        // Off-main-thread handoff transaction must fail closed
        RecognitionResultHandoffConsumer.isMainThread = { false }
        val offMain = RecognitionResultHandoffConsumer.consume(h.key, skipped, h.store, h.controller)
        assertFalse(offMain.accepted)
        assertEquals("HANDOFF_TRANSACTION_NOT_ON_MAIN_THREAD", offMain.rejectionReason)
        RecognitionResultHandoffConsumer.isMainThread = { true }

        // Split-brain rollback check: if Store rejects (wrong key), Controller rolls back its accepted NAME_STABLE
        h.nowMs += 30L
        h.controller.beginStepPreview(RecognitionSceneStage.SPECIES_NAME_REVEAL, h.nowMs)
        val committed = h.store.snapshot!!.committedResultSnapshot!!
        val glyphDesc = RecognitionGlyphPathDescriptor(
            h.sceneIdentity, "grass_carp", "草鱼", "TEST_FIXTURE:glyph:rb", h.geometryVersion,
            2, 2, 6, 300f, RecognitionGlyphBounds(0f, 0f, 180f, 70f),
        )
        val glyphDraw = RecognitionGlyphDrawReceipt(
            h.sceneIdentity, "grass_carp", "草鱼", glyphDesc.pathId, h.geometryVersion,
            1f, true, true, 1L, committed.snapshotId, committed.contentHash,
        )
        val glyphFrame = RecognitionFramePresentedReceipt(
            h.sceneIdentity, committed.snapshotId, committed.contentHash,
            "COMPOSE_TEXT_GLYPH", RecognitionSceneStage.SPECIES_NAME_REVEAL, "KF18",
            1L, h.geometryVersion, 1L, h.nowMs * 1_000_000L, h.nowMs,
        )
        val readiness = RecognitionGlyphReadiness(true, true, true, true, glyphDesc, glyphDraw, glyphFrame)
        h.controller.onGlyphPathReady(readiness, h.sceneIdentity)
        assertTrue(h.controller.onGlyphRevealRendered(readiness, h.sceneIdentity))

        h.controller.setResultGeometryState(SceneGeometryState.READY, h.nowMs, h.sceneIdentity, geometryVersions = setOf(h.geometryVersion))
        h.nowMs += 10L
        val validNameStable = buildHandoffEvent(
            h = h, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL, substage = ResultHandoffSubstage.NAME_STABLE,
            seq = 1L, resultIdentity = resultId, fishPath = snap, glyphReadiness = readiness,
        )
        val wrongKey = RecognitionRevealKey(h.sessionId, "wrong-attempt")
        val splitRejected = RecognitionResultHandoffConsumer.consume(wrongKey, validNameStable, h.store, h.controller)
        assertFalse(splitRejected.accepted)
        val retryAccepted = RecognitionResultHandoffConsumer.consume(h.key, validNameStable, h.store, h.controller)
        assertTrue("Rollback must let real key succeed: ${retryAccepted.rejectionReason}", retryAccepted.accepted)
    }

    @Test
    fun negative12_staleAttemptLateEventRejectedAcrossAllEndpoints() {
        val h1 = TestHarness(sessionId = "s1", attemptId = "a1", photoId = "p1", photoSha = "a".repeat(64))
        h1.startSessionAndCommitPhotoFirstFrame()
        val id2 = RecognitionSceneIdentity("s2", "a2", "p2", "b".repeat(64), 1L)
        val img2 = h1.image.copy(imageId = "p2", photoSha256 = "b".repeat(64), photoIdentity = h1.photoIdentity.copy(photoId = "p2", canonicalPixelSha256 = "b".repeat(64)))
        h1.store.beginAttempt("s2", "a2", img2, createdTimestampUptimeMs = 2_000L)
        h1.controller.beginNewSession(id2, debugBuild = false, nowMs = 2_000L)
        assertTrue(h1.tracker.resetForNewAttempt("a2", 2_000L))

        assertFalse(h1.controller.onMaskTerminal(true, true, true, false, h1.sceneIdentity, RecognitionMaskTerminalState.READY_TRUSTED, 2_100L))
        assertNull(h1.store.recordClassifierResult(h1.key, h1.productionResult(), null, true))
        val lateEvent = buildHandoffEvent(
            h = h1, stage = RecognitionSceneStage.SPECIES_NAME_REVEAL, substage = ResultHandoffSubstage.NAME_STABLE,
            seq = 1L, resultIdentity = "grass_carp", fishPath = null,
        )
        assertFalse(RecognitionResultHandoffConsumer.consume(h1.key, lateEvent, h1.store, h1.controller).accepted)
    }

    @Test
    fun fiveRoundAttemptIsolationLifecycle() {
        val controller = RecognitionSceneAnimationController(monotonicClockMs = { 5_000L })
        val store = RecognitionRevealSessionStore().apply {
            uptimeMsProvider = { 5_000L }
            elapsedRealtimeNanosProvider = { 5_000_000_000L }
        }
        val tracker = RecognitionGateDeadlineTracker("round-1")

        // Round 1: FULL_REVEAL success
        val r1 = TestHarness(sessionId = "s-r1", attemptId = "round-1", photoId = "p-r1", photoSha = "1".repeat(64), maskSha = "a".repeat(64))
        r1.startSessionAndCommitPhotoFirstFrame()
        val p1 = r1.bindProcessingGeometryAndOrbAnchor()
        r1.commitModelsAndBindFishPath(p1)
        val snap1 = r1.store.completeAttempt(r1.key, r1.productionResult(), true, null, r1.nowMs)
        assertEquals(RecognitionRevealEligibility.FULL_REVEAL, snap1?.eligibility)

        // Round 2: Switch photo -> previous attempt invalidated
        val r2Img = r1.image.copy(imageId = "p-r2", photoSha256 = "2".repeat(64), photoIdentity = r1.photoIdentity.copy(photoId = "p-r2", canonicalPixelSha256 = "2".repeat(64)))
        val r2Id = RecognitionSceneIdentity("s-r2", "round-2", "p-r2", "2".repeat(64), 1L, r2Img.photoIdentity)
        store.beginAttempt("s-r2", "round-2", r2Img, 2_000L)
        controller.beginNewSession(r2Id, debugBuild = false, nowMs = 2_000L)
        assertTrue(tracker.resetForNewAttempt("round-2", 2_000L))
        assertFalse(controller.onMaskTerminal(true, true, true, false, r1.sceneIdentity, RecognitionMaskTerminalState.READY_TRUSTED, 2_100L))
        assertEquals(RecognitionMaskTerminalState.PENDING, controller.maskTerminalState())

        // Round 3: Mask Failed -> ORB_ONLY downgrade
        val r3 = TestHarness(sessionId = "s-r3", attemptId = "round-3", photoId = "p-r3", photoSha = "3".repeat(64))
        r3.startSessionAndCommitPhotoFirstFrame()
        assertTrue(r3.controller.onMaskTerminal(false, false, false, true, r3.sceneIdentity, RecognitionMaskTerminalState.FAILED, r3.nowMs + 50L))
        r3.store.recordClassifierResult(r3.key, r3.productionResult(), null, highConfidenceResult = true)
        r3.store.updateSubject(r3.key, FishSubjectResult(SubjectStatus.FAILED, errorCode = "MASK_LOW_QUALITY"), null)
        val orbRoute = RecognitionOrbOnlyReturnPathSnapshot(
            sessionId = r3.sessionId, attemptId = r3.attemptId, imageId = r3.photoId,
            photoSha256 = r3.photoSha, photoContentVersion = 1L, pathId = "orb-only:round-3",
            geometryVersion = 1L,
            segment = WaterLightPathGeometryFactory.between(WaterLightPathPoint(540f, 1200f), WaterLightPathPoint(540f, 1700f), seed = 1)!!,
            sourceCoordinateSpace = "RECOGNITION_VIEWPORT_PX", creationTimestampMonotonicMs = r3.nowMs + 60L,
            creationEventSequence = 1L, photoIdentity = r3.photoIdentity,
        )
        assertTrue(r3.store.updateOrbOnlyReturnPathSnapshot(r3.key, orbRoute))
        val orbHandoff = r3.store.completeAttempt(r3.key, r3.productionResult(), true, null, r3.nowMs + 80L)
        assertNotNull(orbHandoff)
        assertNull(orbHandoff!!.fishPathSnapshot)
        assertEquals(RecognitionOutcome.ORB_ONLY, r3.store.snapshot?.committedResultSnapshot?.recognitionOutcome)

        // Round 4: Gate Timeout (3100ms > 3000ms PHOTO_FIRST_FRAME deadline, < 5000ms attempt budget)
        assertTrue(tracker.resetForNewAttempt("round-4", 10_000L))
        tracker.armOnce(RecognitionGateId.PHOTO_FIRST_FRAME, 10_000L, RecognitionGateIdentity("round-4", "4".repeat(64)))
        assertEquals(listOf(RecognitionGateId.PHOTO_FIRST_FRAME), tracker.evaluateTimeouts(13_100L))
        assertNotNull(tracker.snapshot(13_100L).firstFailure)

        // Round 5: Re-recognize fresh photo -> clean FULL_REVEAL isolated from rounds 1-4
        val r5 = TestHarness(sessionId = "s-r5", attemptId = "round-5", photoId = "p-r5", photoSha = "5".repeat(64), maskSha = "e".repeat(64))
        r5.startSessionAndCommitPhotoFirstFrame()
        val p5 = r5.bindProcessingGeometryAndOrbAnchor()
        val res5 = r5.productionResult(speciesKey = "black_carp", speciesName = "青鱼", confidence = .95f)
        val f5 = r5.commitModelsAndBindFishPath(p5, res5)
        val snap5 = r5.store.completeAttempt(r5.key, res5, true, null, r5.nowMs)
        assertNotNull(snap5)
        assertEquals(RecognitionRevealEligibility.FULL_REVEAL, snap5!!.eligibility)
        assertEquals(f5.fishPathId, snap5.fishPathSnapshot?.fishPathId)
        assertFalse(snap5.recognitionSnapshotId == snap1?.recognitionSnapshotId)
    }

    /**
     * Regression test for Live Bug #2 (EVENT_SEQUENCE_NOT_INCREASING:39) + Work P0 V1.1 T28:
     * Interleaved burst of SAMPLE (heartbeat) and CRITICAL (gate/stage) events written to
     * logs/recognition_events.jsonl must serialize with strictly increasing `sequence` numbers
     * and pass RecognitionEvidenceZipExporter.packageSnapshotAndVerify(...) cleanly.
     */
    @Test
    fun t28_and_liveBug02_evidenceSinkInterleavedPrioritiesAndZipIntegrityVerifyCleanly() {
        val tempRoot = Files.createTempDirectory("yujian-p0-evidence-t28").toFile()
        val attemptDir = File(tempRoot, "attempt").apply { mkdirs() }
        var clock = 1_000L
        val sink = RecognitionEvidenceEventSink(attemptDir) { ++clock }
        try {
            // Burst interleaved SAMPLE and CRITICAL events into the same recognition_events.jsonl
            // (previously CRITICAL preempting SAMPLE inverted sequence numbers and threw EVENT_SEQUENCE_NOT_INCREASING).
            for (i in 1..60) {
                sink.record(
                    RecognitionEvidenceEvent(
                        fileName = "recognition_events.jsonl",
                        type = "HEARTBEAT_SAMPLE",
                        payload = mapOf(
                            "tick" to i,
                            "sessionIdHash" to "s".repeat(64),
                            "attemptIdHash" to "a".repeat(64),
                            "imageIdHash" to "p".repeat(64),
                        ),
                        priority = RecognitionEvidencePriority.SAMPLE,
                    ),
                )
                if (i % 3 == 0) {
                    sink.record(
                        RecognitionEvidenceEvent(
                            fileName = "recognition_events.jsonl",
                            type = "GATE_DIAGNOSTIC",
                            payload = mapOf(
                                "index" to i,
                                "sessionIdHash" to "s".repeat(64),
                                "attemptIdHash" to "a".repeat(64),
                                "imageIdHash" to "p".repeat(64),
                            ),
                            priority = RecognitionEvidencePriority.CRITICAL,
                        ),
                    )
                }
            }
            assertTrue("Event sink flush must succeed", sink.flush(5_000L))

            val staging = File(tempRoot, "staging").apply { mkdirs() }
            val sessionDir = File(staging, "session").apply { mkdirs() }
            val logsDir = File(staging, "logs").apply { mkdirs() }
            val reportsDir = File(staging, "reports").apply { mkdirs() }
            val framesDir = File(staging, "frames").apply { mkdirs() }

            val snapResult = sink.snapshotLogsTo(logsDir)
            assertTrue("recognition_events.jsonl must be copied", "recognition_events.jsonl" in snapResult.copiedFiles)

            // Verify every line in recognition_events.jsonl has strictly increasing sequence
            val lines = File(logsDir, "recognition_events.jsonl").readLines().filter(String::isNotBlank)
            assertEquals(80, lines.size)
            var prevSeq = 0L
            lines.forEach { line ->
                val seq = JSONObject(line).getLong("sequence")
                assertTrue("Sequence $seq must be > $prevSeq", seq > prevSeq)
                prevSeq = seq
            }

            // Record FIRST_FAILURE + valid 26KF checkpoint matrix + honest NOT_RUN/UNAVAILABLE declarations
            val summaryJson = JSONObject()
                .put("attemptId", "attempt-t28-failure")
                .put("firstFailure", JSONObject().put("gateId", "MASK_CONTOUR_PSTAR").put("failureCode", "MAGIC_TOUCH_DECODER_TIMEOUT"))
                .put("lastSuccessfulEvent", "PROCESSING_GEOMETRY_READY")
                .put("firstFailedEvent", "MAGIC_TOUCH_DECODER_TIMEOUT")
            File(sessionDir, "session_summary.json").writeText(summaryJson.toString(2), Charsets.UTF_8)
            val matrix = JSONArray()
            for (k in 0..25) {
                matrix.put(
                    JSONObject()
                        .put("checkpointId", "KF${k.toString().padStart(2, '0')}")
                        .put("status", "NOT_REACHED"),
                )
            }
            File(framesDir, "26kf_checkpoint_index.json").writeText(matrix.toString(2), Charsets.UTF_8)
            File(logsDir, "model_inference.jsonl").writeText("")
            val degraded = RecognitionEvidenceZipExporter.writeEvidenceAvailability(logsDir, reportsDir)
            assertTrue(degraded.any { it.contains("logs/model_inference.jsonl") })
            assertFalse(File(logsDir, "model_inference.jsonl").exists())

            val outputZip = File(tempRoot, "diagnostics/t28_evidence.zip")
            val packaged = RecognitionEvidenceZipExporter.packageSnapshotAndVerify(staging, outputZip) { hashes ->
                JSONObject()
                    .put("schemaVersion", 2)
                    .put("attemptId", "attempt-t28-failure")
                    .put("fileSha256", JSONObject(hashes))
                    .toString(2)
                    .toByteArray(Charsets.UTF_8)
            }
            assertTrue(outputZip.isFile && outputZip.length() > 0L)
            assertEquals(64, packaged.sha256.length)
            ZipFile(outputZip).use { zip ->
                assertNotNull(zip.getEntry("manifest.json"))
                val summaryEntry = zip.getEntry("session/session_summary.json")!!
                val summaryContent = zip.getInputStream(summaryEntry).use { it.readBytes().toString(Charsets.UTF_8) }
                assertTrue(summaryContent.contains("MAGIC_TOUCH_DECODER_TIMEOUT"))
                val availabilityEntry = zip.getEntry("reports/evidence_availability.json")!!
                val availability = JSONObject(zip.getInputStream(availabilityEntry).use { it.readBytes().toString(Charsets.UTF_8) })
                assertEquals("NOT_RUN", availability.getJSONObject("files").getJSONObject("logs/model_inference.jsonl").getString("status"))
                assertEquals("UNAVAILABLE", availability.getJSONObject("files").getJSONObject("reports/model_summary.json").getString("status"))
                val entries = zip.entries().asSequence().toList()
                assertTrue(entries.isNotEmpty())
                entries.forEach { entry ->
                    assertTrue("ZIP entry ${entry.name} must have valid CRC", entry.crc >= 0L)
                    assertTrue("ZIP entry ${entry.name} must not be empty placeholder", entry.size > 0L)
                }
            }
        } finally {
            sink.dispose()
            tempRoot.deleteRecursively()
        }
    }

    private fun buildHandoffEvent(
        h: TestHarness,
        stage: RecognitionSceneStage,
        substage: ResultHandoffSubstage,
        seq: Long,
        resultIdentity: String,
        fishPath: RecognitionFishPathSnapshot?,
        glyphReadiness: RecognitionGlyphReadiness? = null,
        infoReceipt: RecognitionResultInfoRenderReceipt? = null,
        stableReceipt: RecognitionResultStableRenderReceipt? = null,
    ) = RecognitionResultHandoffEvent(
        identity = h.sceneIdentity,
        maskSha256 = fishPath?.maskSha256,
        maskVersion = fishPath?.maskVersion,
        geometryVersion = h.geometryVersion,
        pathId = fishPath?.fishPathId,
        pathGeometryVersion = fishPath?.geometryVersion,
        pStarNormalizedSource = fishPath?.pStarNormalizedSource,
        pathSegments = fishPath?.returnPathSegments.orEmpty(),
        stage = stage,
        substage = substage,
        eventSequence = seq,
        monotonicTimestampMs = h.nowMs,
        eventProducer = RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER,
        source = stage.name,
        target = substage.name,
        feedback = substage.name,
        progress = 1f,
        renderStatus = "READY",
        resultIdentity = resultIdentity,
        glyphReadiness = glyphReadiness,
        resultInfoRenderReceipt = infoReceipt,
        resultStableRenderReceipt = stableReceipt,
    )

    @Test
    fun returnRenderTimeoutDoesNotTerminateAttemptOrCommitStaticResult() {
        val h = TestHarness(
            sessionId = "s-fallback",
            attemptId = "att-fallback",
            photoId = "p-fallback",
            photoSha = "f".repeat(64),
        )
        h.startSessionAndCommitPhotoFirstFrame()
        // Simulate the bounded RETURN_RENDER deadline while MagicTouch/FishPath never ran.
        h.controller.beginStepPreview(RecognitionSceneStage.ORB_RETURN, h.nowMs + 100L)
        assertFalse(h.controller.onGateFailure(
            RecognitionGateId.RETURN_RENDER,
            "RETURN_RENDER_TIMEOUT",
            h.nowMs + 1_500L,
            com.yujian.ai.ui.waterlight.core.RecognitionGateFailureKind.SOFT_TIMEOUT,
        ))
        assertFalse(h.controller.isFailed())
        assertEquals("RETURN_RENDER_TIMEOUT", h.controller.lastGateFailureCode())
        assertEquals(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            h.controller.stageOutcome(RecognitionSceneStage.ORB_RETURN),
        )
        assertNull(h.store.snapshot?.committedResultSnapshot)
        assertFalse(h.store.requestResultNavigation(h.key, h.nowMs + 1_610L))
    }

    private fun RecognitionContourRenderReceipt.withVerifiedGlEvidence(
        fishPathHash: String,
        presentedAtUptimeMs: Long,
    ) = copy(
        fishPathHash = fishPathHash,
        renderer = "STAGE045_GLES_RENDERER",
        drawCallId = "${identity.attemptId}:${stage.name}:$drawPassSequence:test-contour",
        frameId = drawPassSequence,
        renderThreadName = "Stage045EnergyGlThread",
        drawStartedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 2L,
        drawCompletedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 1L,
        presentedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L),
        surfaceWidthPx = 1080,
        surfaceHeightPx = 2400,
        glVendor = "test-vendor",
        glRenderer = "test-renderer",
        glVersion = "OpenGL ES 3.2 test",
        gpuSubmitted = true,
        drawCallCount = 5,
    )

    private fun RecognitionFishGoldRenderReceipt.withVerifiedGlEvidence(
        fishPathHash: String,
        presentedAtUptimeMs: Long,
    ) = copy(
        fishPathHash = fishPathHash,
        renderer = "STAGE045_GLES_RENDERER",
        drawCallId = "${identity.attemptId}:${stage.name}:$drawPassSequence:test-gold",
        frameId = drawPassSequence,
        renderThreadName = "Stage045EnergyGlThread",
        drawStartedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 2L,
        drawCompletedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L) - 1L,
        presentedAtUptimeMs = presentedAtUptimeMs.coerceAtLeast(0L),
        surfaceWidthPx = 1080,
        surfaceHeightPx = 2400,
        glVendor = "test-vendor",
        glRenderer = "test-renderer",
        glVersion = "OpenGL ES 3.2 test",
        gpuSubmitted = true,
        drawCallCount = 5,
    )

    private companion object {
        fun allocateStubBitmap(): Bitmap {
            val unsafeClass = Class.forName("sun.misc.Unsafe")
            val field = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
            val unsafe = field.get(null)
            val allocate = unsafeClass.getMethod("allocateInstance", Class::class.java)
            return allocate.invoke(unsafe, Bitmap::class.java) as Bitmap
        }
    }
}
