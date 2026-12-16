package com.yujian.ai.ui.waterlight

import com.yujian.ai.ui.waterlight.core.EnergyAnchor
import com.yujian.ai.ui.waterlight.core.EnergyFeedback
import com.yujian.ai.ui.waterlight.core.RecognitionSceneCoordinator
import com.yujian.ai.ui.waterlight.core.RecognitionSceneIdentity
import com.yujian.ai.ui.waterlight.core.RecognitionSceneStage
import com.yujian.ai.ui.waterlight.core.RecognitionResultDeliveryMode
import com.yujian.ai.ui.waterlight.core.RecognitionSceneTimelineProjection
import com.yujian.ai.ui.waterlight.core.SceneGeometryState
import com.yujian.ai.ui.waterlight.core.SceneMotionCoordinator
import com.yujian.ai.ui.waterlight.core.ScenePlaybackMode
import com.yujian.ai.ui.waterlight.core.WaterLightEnergy
import com.yujian.ai.ui.waterlight.core.WaterLightFrame
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometryFactory
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import com.yujian.ai.ui.waterlight.core.WaterLightPhase
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecognitionSceneFrameTest {
    private val identity = RecognitionSceneIdentity("s1", "a1", "i1", "sha", 4L)

    @Test fun semanticStageSetAndOrderRemainExactlyThirteen() {
        assertEquals(
            listOf(
                "PHOTO_STABLE", "ORB_WAKE", "ORB_RELEASE", "PERIMETER_ARRIVAL", "PATH_TO_FISH",
                "CONTOUR_A", "CONTOUR_B", "CONTOUR_C", "FISH_GOLD_PEAK", "ORB_RETURN",
                "ORB_TO_NAME", "SPECIES_NAME_REVEAL", "RESIDUE_SETTLE",
            ),
            RecognitionSceneStage.entries.map(RecognitionSceneStage::name),
        )
    }

    @Test fun frozenFullPathMinimumsAreExactlySixSeconds() {
        assertEquals(
            listOf(0L, 350L, 600L, 125L, 125L, 450L, 450L, 450L, 1_000L, 350L, 850L, 800L, 450L),
            RecognitionSceneStage.entries.map(RecognitionSceneStage::minimumVisibleMs),
        )
        assertEquals(6_000L, RecognitionSceneStage.entries.sumOf(RecognitionSceneStage::minimumVisibleMs))
        assertEquals(RecognitionSceneStage.PERIMETER_ARRIVAL, RecognitionSceneStage.entries[3])
        assertEquals(RecognitionSceneStage.PATH_TO_FISH, RecognitionSceneStage.entries[4])
    }

    @Test fun explicitSemanticStageIsIndependentOfCumulativeSceneTime() {
        val frame = RecognitionSceneCoordinator.frameForStage(
            identity = identity,
            sceneElapsedMs = 45_000L,
            opticalReferenceElapsedMs = 45_000L,
            geometryVersion = 9L,
            stage = RecognitionSceneStage.ORB_RETURN,
            stageElapsedMs = 190L,
            stageProgress = .5f,
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, frame.stage)
        assertEquals(.5f, frame.stageProgress, .0001f)
        assertEquals(45_000L, frame.sceneElapsedMs)
        assertEquals(9L, frame.geometryVersion)
    }

    @Test fun projectionsRemainDeterministicAndPhotoOrbMotionUsesSceneTime() {
        val first = RecognitionSceneCoordinator.frameForStage(
            identity, 1_550L, 1_550L, 9L, RecognitionSceneStage.CONTOUR_B, 125L, .5f,
        )
        assertEquals(first, RecognitionSceneCoordinator.frameForStage(
            identity, 1_550L, 1_550L, 9L, RecognitionSceneStage.CONTOUR_B, 125L, .5f,
        ))
        assertTrue(first.isIdentityValid)
        assertEquals(RecognitionSceneStage.CONTOUR_B, first.stage)

        listOf(0L, 150L, 350L, 650L, 700L, 899L, 900L).forEach { time ->
            val frame = RecognitionSceneCoordinator.frameForStage(
                identity, time, time, 9L, RecognitionSceneStage.PHOTO_STABLE, 0L, 0f,
            )
            assertEquals((time.toFloat() / 700f).coerceIn(0f, 1f),
                RecognitionSceneTimelineProjection.photoEntryProgress(frame.sceneElapsedMs), .0001f)
            assertEquals(time.coerceAtMost(900L), RecognitionSceneTimelineProjection.orbEntranceElapsedMs(frame.sceneElapsedMs))
        }
        assertEquals(1f, RecognitionSceneTimelineProjection.photoEntryProgress(0L, settled = true), 0f)
    }

    @Test fun debugAndReleaseSessionsBothStartInAutoAndWaitForTheRealPhotoFrame() {
        val playback = SceneMotionCoordinator()
        playback.beginNewSession(identity, debugBuild = true, nowMs = 1_000L)
        assertEquals(ScenePlaybackMode.AUTO, playback.mode)
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, playback.currentStage)
        assertEquals(RecognitionSceneStage.PHOTO_STABLE, playback.currentSceneStage(31_000L))
        assertEquals(0L, playback.sceneElapsedMs(31_000L))
        assertFalse(playback.canControl())

        playback.onPhotoTransformAvailable(true, identity, geometryVersion = 9L)
        assertTrue(playback.markPhotoFirstFramePresented(identity, 40_000L))
        assertEquals(RecognitionSceneStage.ORB_WAKE, playback.currentSceneStage(40_000L))
        assertEquals(RecognitionSceneStage.ORB_WAKE, playback.currentSceneStage(70_000L))
        assertFalse(playback.previewCompleted)
        assertEquals(null, playback.advanceToNextStage(70_000L))
        assertEquals(RecognitionSceneStage.ORB_WAKE, playback.currentStage)

        val releasePlayback = SceneMotionCoordinator()
        releasePlayback.beginNewSession(identity.copy(sessionId = "release"), debugBuild = false, nowMs = 1_000L)
        assertEquals(ScenePlaybackMode.AUTO, releasePlayback.mode)
    }

    @Test fun productionStageDoesNotAdvanceUntilTheRenderedReleaseEventCompletes() {
        val playback = SceneMotionCoordinator()
        playback.beginNewSession(identity, debugBuild = false, nowMs = 0L)
        playback.markPhotoFirstFramePresented(identity, 0L)
        playback.onPhotoTransformAvailable(true, identity, geometryVersion = 9L)
        playback.onOrbAnchorAvailable(true, identity)
        assertEquals(RecognitionSceneStage.ORB_WAKE, playback.currentSceneStage(0L))
        assertEquals(RecognitionSceneStage.ORB_RELEASE, playback.currentSceneStage(350L))
        assertEquals(RecognitionSceneStage.ORB_RELEASE, playback.currentSceneStage(949L))

        val path = WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(20f, 200f), WaterLightPathPoint(250f, 360f), seed = 4,
        )!!
        val scene = playback.currentFrame(identity, 950L, 9L)
        assertEquals(1f, scene.stageProgress, .0001f)
        val frame = WaterLightFrame(
            sessionId = identity.sessionId,
            photoSha256 = identity.photoSha256,
            elapsedMs = scene.sceneElapsedMs,
            opticalReferenceElapsedMs = scene.opticalReferenceElapsedMs,
            phase = WaterLightPhase.PROCESSING,
            completion = .5f,
            reducedMotion = false,
            geometryVersion = 9L,
            attemptId = identity.attemptId,
            imageId = identity.imageId,
            photoContentVersion = identity.photoContentVersion,
            eventSequence = scene.eventSequence,
            sceneFrameOverride = scene,
        )
        val event = WaterLightEnergy.at(frame, trustedMask = false, pathGeometry = path)
        assertNotNull(event)
        assertEquals(EnergyAnchor.PHOTO_PERIMETER, event?.target)
        assertTrue(playback.recordEnergyEvent(scene, requireNotNull(event)))
        assertFalse(playback.recordEnergyEvent(scene, requireNotNull(event)))
        assertEquals(RecognitionSceneStage.PERIMETER_ARRIVAL, playback.currentSceneStage(950L))
    }

    @Test fun perimeterArrivalCanBecomeRenderableAfterDetectorTargetArrives() {
        val playback = SceneMotionCoordinator()
        playback.beginNewSession(identity, debugBuild = false, nowMs = 0L)
        playback.markPhotoFirstFramePresented(identity, 0L)
        playback.onPhotoTransformAvailable(true, identity, geometryVersion = 9L)
        playback.onOrbAnchorAvailable(true, identity)
        assertEquals(RecognitionSceneStage.ORB_WAKE, playback.currentSceneStage(0L))
        assertEquals(RecognitionSceneStage.ORB_RELEASE, playback.currentSceneStage(350L))

        val releaseScene = playback.currentFrame(identity, 950L, 9L)
        val releasePath = WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(200f, 360f), WaterLightPathPoint(200f, 24f), seed = 7,
        )!!
        val release = WaterLightEnergy.at(waterLightFrame(releaseScene), false, pathGeometry = releasePath)!!
        assertTrue(playback.recordEnergyEvent(releaseScene, release))
        assertEquals(RecognitionSceneStage.PERIMETER_ARRIVAL, playback.currentSceneStage(950L))
        playback.onDetectorTargetAvailable(true, identity)
        playback.onPhotoTransformAvailable(true, identity, geometryVersion = 9L)

        val pendingScene = playback.currentFrame(identity, 1_074L, 9L)
        val pending = WaterLightEnergy.at(waterLightFrame(pendingScene), trustedMask = false)!!
        assertEquals(EnergyFeedback.ARRIVE, pending.feedback)
        assertEquals("PATH_PENDING", pending.renderStatus)
        assertFalse(playback.recordEnergyEvent(pendingScene, pending))
        assertEquals(RecognitionSceneStage.PERIMETER_ARRIVAL, playback.currentSceneStage(1_074L))

        val readyScene = playback.currentFrame(identity, 1_075L, 9L)
        val arrivalPath = WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(200f, 24f), WaterLightPathPoint(200f, 220f), seed = 7,
        )!!
        val arrivalPathId = "stage04-arrival:${identity.sessionId}:${identity.attemptId}:${identity.imageId}:9"
        assertTrue(playback.onPerimeterArrivalPathAvailable(
            arrivalPathId, arrivalPath, geometryVersion = 9L, currentIdentity = identity,
        ))
        val ready = WaterLightEnergy.at(
            waterLightFrame(readyScene), trustedMask = false, pathGeometry = arrivalPath,
            pathIdOverride = arrivalPathId,
        )!!
        assertEquals(EnergyFeedback.ARRIVE, ready.feedback)
        assertEquals("READY", ready.renderStatus)
        assertTrue(playback.recordEnergyEvent(readyScene, ready))
        assertEquals(RecognitionSceneStage.PATH_TO_FISH, playback.currentSceneStage(1_075L))
    }

    private fun waterLightFrame(scene: com.yujian.ai.ui.waterlight.core.RecognitionSceneFrame) = WaterLightFrame(
        sessionId = scene.identity.sessionId,
        photoSha256 = scene.identity.photoSha256,
        elapsedMs = scene.sceneElapsedMs,
        opticalReferenceElapsedMs = scene.opticalReferenceElapsedMs,
        phase = WaterLightPhase.PROCESSING,
        completion = scene.stageProgress,
        reducedMotion = scene.reducedMotion,
        geometryVersion = scene.geometryVersion,
        attemptId = scene.identity.attemptId,
        imageId = scene.identity.imageId,
        photoContentVersion = scene.identity.photoContentVersion,
        eventSequence = scene.eventSequence,
        sceneFrameOverride = scene,
    )

    @Test fun resultHandoffAndFramesCarryTheExactControllerStageAndIdentity() {
        val playback = SceneMotionCoordinator()
        playback.setResultDeliveryMode(RecognitionResultDeliveryMode.DIRECT_RESULT_MODE_V1)
        playback.beginNewSession(identity, debugBuild = true, nowMs = 0L)
        playback.markPhotoFirstFramePresented(identity, 1L)
        playback.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = identity,
        )
        playback.onRevealDecisionReady(identity)
        playback.onOrbAnchorAvailable(true, identity)
        playback.beginStepPreview(RecognitionSceneStage.ORB_RETURN, 2L)
        assertTrue(playback.resultHostMountReady(2L))
        val frame = playback.currentFrame(identity, 200L, 15L)
        assertEquals(RecognitionSceneStage.ORB_RETURN, frame.stage)
        assertEquals(identity, frame.identity)
        assertEquals(15L, frame.geometryVersion)
        playback.beginStepPreview(RecognitionSceneStage.ORB_TO_NAME, 201L)
        assertFalse(playback.resultHostMountReady(201L))
    }

    @Test fun resultHandoffEventsRejectStaleAttemptAndPrematureHostAttachment() {
        val playback = SceneMotionCoordinator()
        playback.beginNewSession(identity, debugBuild = false, nowMs = 0L)
        playback.markPhotoFirstFramePresented(identity, 0L)
        playback.setResultGeometryState(SceneGeometryState.READY, 1L, identity, setOf(9L))
        val currentStage = playback.currentStage
        val premature = RecognitionResultHandoffEvent(
            identity = identity,
            maskSha256 = null,
            maskVersion = null,
            geometryVersion = 9L,
            pathId = null,
            pathGeometryVersion = null,
            pStarNormalizedSource = null,
            pathSegments = emptyList(),
            stage = currentStage,
            substage = ResultHandoffSubstage.RESULT_SCENE_HANDOFF,
            eventSequence = 1L,
            monotonicTimestampMs = 2L,
            eventProducer = "test",
            source = "PROCESSING_HOST",
            target = "RESULT_HOST",
            feedback = "HOST_ATTACHED",
            progress = 1f,
            renderStatus = "READY",
            resultIdentity = "species-1",
        )
        assertEquals("RESULT_SUBSTAGE_OUT_OF_ORDER", playback.acceptResultHandoffEvent(premature).rejectionReason)

        val stale = premature.copy(
            identity = identity.copy(attemptId = "old-attempt"),
            eventSequence = 2L,
        )
        assertEquals("STALE_OR_MISMATCHED_ATTEMPT", playback.acceptResultHandoffEvent(stale).rejectionReason)
        assertTrue(playback.acceptedResultHandoffEventsSnapshot().isEmpty())
    }

    @Test fun oldAttemptResultEventCannotEnterTheNextProductionSession() {
        val playback = SceneMotionCoordinator()
        val oldIdentity = identity
        val newIdentity = identity.copy(attemptId = "a2", imageId = "i2", photoSha256 = "new-sha")
        playback.beginNewSession(oldIdentity, debugBuild = false, nowMs = 10L)
        playback.markPhotoFirstFramePresented(oldIdentity, 11L)
        playback.beginNewSession(newIdentity, debugBuild = false, nowMs = 20L)

        val stale = RecognitionResultHandoffEvent(
            identity = oldIdentity,
            maskSha256 = null,
            maskVersion = null,
            geometryVersion = 9L,
            pathId = null,
            pathGeometryVersion = null,
            pStarNormalizedSource = null,
            pathSegments = emptyList(),
            stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
            substage = ResultHandoffSubstage.NAME_STABLE,
            eventSequence = 1L,
            monotonicTimestampMs = 21L,
            eventProducer = "test",
            source = "GLYPH",
            target = "RESULT_NAME",
            feedback = "NAME_STABLE",
            progress = 1f,
            renderStatus = "READY",
            resultIdentity = "yellow_catfish",
        )

        assertEquals("STALE_OR_MISMATCHED_ATTEMPT", playback.acceptResultHandoffEvent(stale).rejectionReason)
        assertTrue(playback.acceptedResultHandoffEventsSnapshot().isEmpty())
        assertEquals(newIdentity, playback.currentFrame(newIdentity, 21L, 9L).identity)
    }

    @Test fun sharedSceneFrameCarriesResultInformationArrivalAndStableState() {
        val frame = RecognitionSceneCoordinator.frameForStage(
            identity = identity,
            sceneElapsedMs = 6_000L,
            opticalReferenceElapsedMs = 6_000L,
            geometryVersion = 11L,
            stage = RecognitionSceneStage.RESIDUE_SETTLE,
            stageElapsedMs = 450L,
            stageProgress = 1f,
            resultHandoffSubstage = ResultHandoffSubstage.RESULT_INFO_ARRIVAL,
            resultInfoArrivalProgress = 1f,
            resultSceneStable = false,
        )
        assertEquals(ResultHandoffSubstage.RESULT_INFO_ARRIVAL, frame.resultHandoffSubstage)
        assertEquals(1f, frame.resultInfoArrivalProgress, 0f)
        assertFalse(frame.resultSceneStable)
    }
}
