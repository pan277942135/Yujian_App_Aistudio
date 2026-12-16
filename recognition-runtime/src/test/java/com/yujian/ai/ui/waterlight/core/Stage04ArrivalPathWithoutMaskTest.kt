package com.yujian.ai.ui.waterlight.core

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealDecisionState
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealPathGeometry
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphBounds
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphDrawReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionFramePresentedReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphPathDescriptor
import com.yujian.ai.ui.recognition.reveal.RecognitionGlyphReadiness
import com.yujian.ai.ui.recognition.reveal.RecognitionOrbCoreDissolveReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultHandoffEvent
import com.yujian.ai.ui.recognition.reveal.RecognitionResultInfoRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RecognitionResultStableRenderReceipt
import com.yujian.ai.ui.recognition.reveal.RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER
import com.yujian.ai.ui.recognition.reveal.ResultHandoffSubstage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Stage04ArrivalPathWithoutMaskTest {
    @Test fun arrivalCoincidentWithPhotoEdgeTravelsAlongBoundaryWithoutEnteringPhoto() {
        val transform = RecognitionImageTransform(
            sourceWidthPx = 1_000, sourceHeightPx = 800,
            viewportWidthPx = 500f, viewportHeightPx = 600f,
            contentScaleMode = RecognitionContentScaleMode.FIT,
            scale = .5f, translationX = 0f, translationY = 100f,
            drawnWidth = 500f, drawnHeight = 400f,
            visibleSourceRect = NormalizedSourceRect(0f, 0f, 1f, 1f),
        )
        val photo = transform.photoContentRect
        val release = WaterLightPathPoint(250f, photo.bottom)
        for (box in listOf(
            NormalizedFishBox(.3f, .2f, .7f, .8f),
            NormalizedFishBox(.9f, .9f, 1f, 1f),
            NormalizedFishBox(0f, 0f, .1f, .1f),
        )) {
            val path = requireNotNull(RecognitionRevealPathGeometry.perimeterArrival(transform, box, release, 12))
            assertTrue(path.isValid())
            val onBoundary = { point: WaterLightPathPoint ->
                kotlin.math.abs(point.x - photo.left) < .01f ||
                    kotlin.math.abs(point.x - photo.right) < .01f ||
                    kotlin.math.abs(point.y - photo.top) < .01f ||
                    kotlin.math.abs(point.y - photo.bottom) < .01f
            }
            assertTrue(onBoundary(path.end))
            assertFalse(path.end.x > photo.left && path.end.x < photo.right &&
                path.end.y > photo.top && path.end.y < photo.bottom)
        }
    }

    @Test fun tallCenteredAndCornerDetectorArrivalRespectsReleaseEdgeAndOuterPerimeter() {
        val portraitTransform = RecognitionImageTransform(
            sourceWidthPx = 900, sourceHeightPx = 1_600,
            viewportWidthPx = 540f, viewportHeightPx = 960f,
            contentScaleMode = RecognitionContentScaleMode.FIT,
            scale = .6f, translationX = 0f, translationY = 0f,
            drawnWidth = 540f, drawnHeight = 960f,
            visibleSourceRect = NormalizedSourceRect(0f, 0f, 1f, 1f),
        )
        val photo = portraitTransform.photoContentRect
        val release = WaterLightPathPoint(photo.left + photo.width * .5f, photo.bottom)

        // Centered tall fish must keep Stage-04 arrival along photo.bottom rather than jumping 90 deg to left edge
        val tallCentered = requireNotNull(
            RecognitionRevealPathGeometry.perimeterArrival(
                transform = portraitTransform,
                detectorBox = NormalizedFishBox(.22f, .15f, .72f, .88f),
                releaseEndpoint = release,
                seed = 7,
            ),
        )
        assertTrue(tallCentered.isValid())
        assertEquals(photo.bottom, tallCentered.start.y, .01f)
        assertEquals(photo.bottom, tallCentered.control1.y, .01f)
        assertEquals(photo.bottom, tallCentered.control2.y, .01f)
        assertEquals(photo.bottom, tallCentered.end.y, .01f)

        // Off-center right-bottom fish travels collinearly along photo.bottom toward the fish without interior bow
        val offCenterBottom = requireNotNull(
            RecognitionRevealPathGeometry.perimeterArrival(
                transform = portraitTransform,
                detectorBox = NormalizedFishBox(.68f, .45f, .92f, .82f),
                releaseEndpoint = release,
                seed = 8,
            ),
        )
        assertEquals(photo.bottom, offCenterBottom.end.y, .01f)
        assertEquals(photo.bottom, offCenterBottom.control1.y, .01f)
        assertEquals(photo.bottom, offCenterBottom.control2.y, .01f)
        assertTrue(offCenterBottom.end.x > release.x + 40f)

        // Far top-left corner fish crosses an outer corner, bending near top-left rather than bowing through center
        val cornerFish = requireNotNull(
            RecognitionRevealPathGeometry.perimeterArrival(
                transform = portraitTransform,
                detectorBox = NormalizedFishBox(.02f, .02f, .12f, .12f),
                releaseEndpoint = release,
                seed = 9,
            ),
        )
        assertTrue(cornerFish.isValid())
        assertEquals(photo.left, cornerFish.end.x, .01f)
        assertTrue(cornerFish.control1.x < release.x)
        assertTrue(cornerFish.control2.x < photo.left + photo.width * .4f)
    }

    @Test fun stage04ArrivalPathAndEventCompleteWhileMagicTouchIsPendingThenOrbOnlySkipsContours() {
        val fixture = stage04ReadyFixture()
        assertEquals(RecognitionSceneStage.PATH_TO_FISH, fixture.controller.currentStage)
        assertEquals(SceneMaskState.PENDING, fixture.controller.modelGates.magicTouch)
        assertNotNull(fixture.ledger.perimeterArrivalPath(fixture.arrivalFrame))
        assertNull(fixture.ledger.fishPath(fixture.arrivalFrame, "c".repeat(64), 9L, WaterLightPathPoint(.5f, .5f)))

        fixture.controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = fixture.identity,
        )
        fixture.controller.onRevealDecision(
            RecognitionRevealDecisionState.ORB_ONLY_READY,
            nowMs = 2_075L,
            currentIdentity = fixture.identity,
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(2_200L))
        assertFalse(fixture.controller.stageTimelineSnapshot().any {
            it.stage in setOf(
                RecognitionSceneStage.CONTOUR_A,
                RecognitionSceneStage.CONTOUR_B,
                RecognitionSceneStage.CONTOUR_C,
                RecognitionSceneStage.FISH_GOLD_PEAK,
            )
        })
    }

    @Test fun orbOnlyLedgerPathRequiresCanvasReceiptAndCompletesStage10To135() {
        val fixture = stage04ReadyFixture()
        fixture.controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = fixture.identity,
        )
        fixture.controller.onRevealDecision(
            RecognitionRevealDecisionState.ORB_ONLY_READY,
            nowMs = 2_075L,
            currentIdentity = fixture.identity,
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(2_200L))

        val pathFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        val route = requireNotNull(fixture.ledger.exportOrbOnlyReturnPathSnapshot(pathFrame))
        assertTrue(route.isValid())
        assertTrue(fixture.controller.onOrbOnlyReturnPathAvailable(route, fixture.identity))
        assertEquals("the path is the exact ledger returnRoute(trustedMask=false)",
            route.segment, requireNotNull(fixture.ledger.returnRoute(pathFrame, trustedMask = false)).segments.single())

        val resultGeometryVersion = fixture.geometryVersion + 100L
        fixture.controller.setResultGeometryState(
            SceneGeometryState.READY,
            nowMs = 2_200L,
            currentIdentity = fixture.identity,
            geometryVersions = setOf(resultGeometryVersion),
        )
        val glyphDescriptor = RecognitionGlyphPathDescriptor(
            identity = fixture.identity,
            speciesKey = "yellow_catfish",
            speciesName = "黄颡鱼",
            pathId = "glyph:${fixture.identity.attemptId}:yellow_catfish",
            geometryVersion = resultGeometryVersion,
            expectedCharacterCount = 3,
            builtCharacterCount = 3,
            contourCount = 12,
            totalPathLengthPx = 250f,
            bounds = RecognitionGlyphBounds(0f, 0f, 90f, 36f),
        )
        val glyphReadiness = RecognitionGlyphReadiness(
            speciesResultReady = true,
            glyphPathReady = true,
            descriptor = glyphDescriptor,
        )
        fixture.controller.onGlyphPathReady(glyphReadiness, fixture.identity)

        val returnFrame = controllerFrame(
            fixture.controller, fixture.identity, resultGeometryVersion, 2_550L,
        )
        val returnEvent = requireNotNull(
            WaterLightEnergy.at(
                frame = returnFrame,
                trustedMask = false,
                successfulRevealAllowed = true,
                orbOnlyRevealAllowed = true,
                pathGeometry = route.segment,
                pathIdOverride = route.pathId,
                pathGeometryVersion = route.geometryVersion,
                pathSegments = emptyList(),
            ),
        )
        assertEquals(EnergyFeedback.RETURN, returnEvent.feedback)
        assertNull(returnEvent.pathMaskSha256)
        assertNull(returnEvent.pathMaskVersion)
        assertNull(returnEvent.pathContactPointNormalizedSource)
        assertTrue(returnEvent.pathSegments.isEmpty())
        assertEquals(RecognitionSceneStage.ORB_TO_NAME, returnEvent.targetStage)
        assertTrue(returnEvent.hasValidContract())

        val sequenceBeforeStale = controllerFrame(
            fixture.controller, fixture.identity, resultGeometryVersion, 2_550L,
        ).eventSequence
        val staleContourEvent = returnEvent.copy(
            feedback = EnergyFeedback.ABSORB,
            source = EnergyAnchor.PHOTO_PATH,
            target = EnergyAnchor.FISH_CONTOUR,
            stage = RecognitionSceneStage.CONTOUR_C,
            level = 1f,
        )
        val staleResult = fixture.controller.recordEnergyEventWithReason(
            returnFrame.sceneFrame,
            staleContourEvent,
        )
        assertEquals(EnergyEventRejectionReason.EVENT_STAGE_MISMATCH, staleResult.rejectionReason)
        assertEquals(sequenceBeforeStale, controllerFrame(
            fixture.controller, fixture.identity, resultGeometryVersion, 2_550L,
        ).eventSequence)

        val receipt = RecognitionOrbReturnRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.ORB_RETURN,
            pathId = route.pathId,
            maskSha256 = null,
            maskVersion = null,
            pathGeometryVersion = route.geometryVersion,
            resultGeometryVersion = returnEvent.geometryVersion,
            pathGeometry = returnEvent.pathGeometry,
            pathSegments = emptyList(),
            renderedSegmentCount = 1,
            renderedProgress = 1f,
            renderedPathLength = 400f,
            pathCanvasSubmitted = true,
            drawPassSequence = 1L,
        )
        assertFalse("stage 10 stays blocked until the actual Result canvas receipt arrives",
            fixture.controller.orbReturnRenderReceiptReady())
        assertFalse("an older Attempt cannot satisfy this return path",
            fixture.controller.onOrbReturnRenderComplete(
                receipt.copy(identity = fixture.identity.copy(attemptId = "old-attempt")),
                fixture.identity,
            ))
        assertTrue(fixture.controller.onOrbReturnRenderComplete(receipt, fixture.identity))

        val acceptedFrame = controllerFrame(
            fixture.controller, fixture.identity, resultGeometryVersion, 2_550L,
        )
        val acceptedEvent = requireNotNull(
            WaterLightEnergy.at(
                frame = acceptedFrame,
                trustedMask = false,
                successfulRevealAllowed = true,
                orbOnlyRevealAllowed = true,
                pathGeometry = route.segment,
                pathIdOverride = route.pathId,
                pathGeometryVersion = route.geometryVersion,
                pathSegments = emptyList(),
            ),
        )
        assertTrue(fixture.controller.recordEnergyEventWithReason(
            acceptedFrame.sceneFrame,
            acceptedEvent,
        ).accepted)
        assertTrue(fixture.controller.orbReturnComplete())
        assertEquals(RecognitionSceneStage.ORB_TO_NAME, fixture.controller.currentSceneStage(2_550L))
        val acceptedCountAfterReturn = fixture.controller.acceptedEnergyEventsSnapshot().size
        val duplicateResult = fixture.controller.recordEnergyEventWithReason(
            acceptedFrame.sceneFrame,
            acceptedEvent,
        )
        assertEquals(EnergyEventRejectionReason.EVENT_DUPLICATE, duplicateResult.rejectionReason)
        assertEquals(acceptedCountAfterReturn, fixture.controller.acceptedEnergyEventsSnapshot().size)

        val orbDissolve = RecognitionOrbCoreDissolveReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.ORB_TO_NAME,
            horizontalStretchProgress = 1f,
            coreAlpha = 0f,
            drawPassSequence = 2L,
        )
        assertTrue(fixture.controller.onOrbCoreDissolveRendered(orbDissolve))
        assertEquals(RecognitionSceneStage.SPECIES_NAME_REVEAL, fixture.controller.currentSceneStage(3_400L))
        val renderedGlyph = glyphReadiness.copy(
            glyphRevealRendered = true,
            nameStable = false,
            renderReceipt = RecognitionGlyphDrawReceipt(
                identity = fixture.identity,
                speciesKey = "yellow_catfish",
                speciesName = "黄颡鱼",
                pathId = glyphDescriptor.pathId,
                geometryVersion = glyphDescriptor.geometryVersion,
                renderedProgress = 1f,
                fillPathDrawn = true,
                contourPathDrawn = true,
                drawPassSequence = 3L,
            ),
            framePresentedReceipt = RecognitionFramePresentedReceipt(
                identity = fixture.identity,
                snapshotId = null,
                snapshotContentHash = null,
                renderer = "COMPOSE_TEXT_GLYPH",
                stage = RecognitionSceneStage.SPECIES_NAME_REVEAL,
                checkpointId = "KF18",
                frameSequence = 1L,
                geometryVersion = glyphDescriptor.geometryVersion,
                drawPassSequence = 3L,
                presentFenceSignalTimeNanos = 1L,
                observedAtUptimeMs = 1L,
            ),
        )
        assertTrue(fixture.controller.onGlyphRevealRendered(renderedGlyph, fixture.identity))
        assertTrue(fixture.controller.acceptResultHandoffEvent(
            orbOnlyMilestone(
                fixture.identity,
                resultGeometryVersion,
                ResultHandoffSubstage.NAME_STABLE,
                sequence = 1L,
                timestamp = 4_200L,
                glyph = renderedGlyph.copy(nameStable = true),
            ),
        ).accepted)
        assertEquals(RecognitionSceneStage.RESIDUE_SETTLE, fixture.controller.currentSceneStage(4_200L))
        assertTrue(fixture.controller.onResidueRenderComplete(
            RecognitionResidueRenderReceipt(
                identity = fixture.identity,
                stage = RecognitionSceneStage.RESIDUE_SETTLE,
                stageProgress = 1f,
                afterglowAlpha = 0f,
                residueCanvasSubmitted = true,
                drawPassSequence = 4L,
            ),
            fixture.identity,
        ))
        val settleFrame = controllerFrame(fixture.controller, fixture.identity, resultGeometryVersion, 4_650L)
        val settleEvent = requireNotNull(
            WaterLightEnergy.at(
                frame = settleFrame,
                trustedMask = false,
                successfulRevealAllowed = true,
                pathGeometry = route.segment,
                orbOnlyRevealAllowed = true,
            ),
        )
        assertEquals(EnergyFeedback.SETTLE, settleEvent.feedback)
        assertTrue(fixture.controller.recordEnergyEventWithReason(settleFrame.sceneFrame, settleEvent).accepted)
        val nameStable = renderedGlyph.copy(nameStable = true)
        assertTrue(fixture.controller.acceptResultHandoffEvent(
            orbOnlyMilestone(
                fixture.identity, resultGeometryVersion, ResultHandoffSubstage.PHOTO_SETTLE,
                2L, 4_651L, nameStable,
            ),
        ).accepted)
        assertTrue(fixture.controller.acceptResultHandoffEvent(
            orbOnlyMilestone(
                fixture.identity, resultGeometryVersion, ResultHandoffSubstage.RESULT_SCENE_HANDOFF,
                3L, 4_652L, nameStable,
            ),
        ).accepted)
        val infoReceipt = RecognitionResultInfoRenderReceipt(
            identity = fixture.identity,
            resultIdentity = "yellow_catfish",
            geometryVersion = resultGeometryVersion,
            renderedProgress = 1f,
            layoutWidthPx = 1080,
            layoutHeightPx = 1920,
            contentDrawn = true,
            drawPassSequence = 5L,
        )
        assertTrue(fixture.controller.acceptResultHandoffEvent(
            orbOnlyMilestone(
                fixture.identity, resultGeometryVersion, ResultHandoffSubstage.RESULT_INFO_ARRIVAL,
                4L, 4_653L, nameStable,
                resultInfoRenderReceipt = infoReceipt,
            ),
        ).accepted)
        val stableReceipt = RecognitionResultStableRenderReceipt(
            identity = fixture.identity,
            resultIdentity = "yellow_catfish",
            geometryVersion = resultGeometryVersion,
            completedPrerequisites = ResultHandoffSubstage.entries.dropLast(1).toSet(),
            photoProgress = 1f,
            resultInfoProgress = 1f,
            opticalResidueComplete = true,
            layoutWidthPx = 1080,
            layoutHeightPx = 1920,
            contentDrawn = true,
            drawPassSequence = 6L,
        )
        assertTrue(fixture.controller.acceptResultHandoffEvent(
            orbOnlyMilestone(
                fixture.identity, resultGeometryVersion, ResultHandoffSubstage.RESULT_SCENE_STABLE,
                5L, 4_654L, nameStable,
                resultStableRenderReceipt = stableReceipt,
            ),
        ).accepted)
        assertTrue(fixture.controller.sceneComplete())
        assertEquals(ResultHandoffSubstage.entries.toSet(), fixture.controller.completedResultHandoffSubstagesSnapshot())
        assertFalse(fixture.controller.onOrbOnlyReturnPathAvailable(
            route.copy(attemptId = "old-attempt"), fixture.identity,
        ))
    }

    private fun orbOnlyMilestone(
        identity: RecognitionSceneIdentity,
        geometryVersion: Long,
        substage: ResultHandoffSubstage,
        sequence: Long,
        timestamp: Long,
        glyph: RecognitionGlyphReadiness,
        resultInfoRenderReceipt: RecognitionResultInfoRenderReceipt? = null,
        resultStableRenderReceipt: RecognitionResultStableRenderReceipt? = null,
    ) = RecognitionResultHandoffEvent(
        identity = identity,
        maskSha256 = null,
        maskVersion = null,
        geometryVersion = geometryVersion,
        pathId = null,
        pathGeometryVersion = null,
        pStarNormalizedSource = null,
        pathSegments = emptyList(),
        stage = when (substage) {
            ResultHandoffSubstage.NAME_STABLE -> RecognitionSceneStage.SPECIES_NAME_REVEAL
            else -> RecognitionSceneStage.RESIDUE_SETTLE
        },
        substage = substage,
        eventSequence = sequence,
        monotonicTimestampMs = timestamp,
        eventProducer = RECOGNITION_RESULT_HANDOFF_EVENT_PRODUCER,
        source = "ORBITAL_RESULT_RENDERER",
        target = "RESULT_SCENE",
        feedback = substage.name,
        progress = 1f,
        renderStatus = "READY",
        resultIdentity = "yellow_catfish",
        glyphReadiness = glyph,
        resultInfoRenderReceipt = resultInfoRenderReceipt,
        resultStableRenderReceipt = resultStableRenderReceipt,
    )

    @Test fun fullRevealRequiresRealMaskClosedContourAndBoundPStarThroughOrbReturn() {
        val fixture = stage04ReadyFixture()
        val maskSha = "a".repeat(64)
        val maskVersion = 42L
        val contact = WaterLightPathPoint(.50f, .56f)
        fixture.controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = true,
            contourValid = true,
            contourClosed = true,
            currentIdentity = fixture.identity,
            maskSha256 = maskSha,
            maskVersion = maskVersion,
        )
        val taskSplitPoint = requireNotNull(fixture.ledger.perimeterArrivalPath(fixture.arrivalFrame)).geometry.end
        val fishGeometry = requireNotNull(
            RecognitionRevealPathGeometry.fishContact(
                fixture.transform,
                contact,
                seed = fixture.identity.sessionId.hashCode() xor fixture.identity.imageId.hashCode(),
                taskSplitPoint = taskSplitPoint,
            ),
        )
        val pathFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        assertTrue(
            fixture.ledger.recordFishPath(
                frame = pathFrame,
                geometry = fishGeometry,
                trustedMask = true,
                maskSha256 = maskSha,
                maskVersion = maskVersion,
                contactPointNormalizedSource = contact,
            ),
        )
        val fishPathId = requireNotNull(fixture.ledger.pathId(pathFrame, maskSha, maskVersion, contact))
        assertTrue(
            fixture.controller.onFishContactPathAvailable(
                pathId = fishPathId,
                maskSha256 = maskSha,
                maskVersion = maskVersion,
                geometryVersion = fixture.geometryVersion,
                contactPointNormalizedSource = contact,
                currentIdentity = fixture.identity,
            ),
        )
        fixture.controller.onRevealDecision(
            RecognitionRevealDecisionState.FISH_FOCUS_READY,
            nowMs = 2_200L,
            currentIdentity = fixture.identity,
        )
        val absorbFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        val absorbEvent = requireNotNull(
            WaterLightEnergy.at(
                frame = absorbFrame,
                trustedMask = true,
                pathGeometry = fishGeometry,
                pathIdOverride = fishPathId,
                pathMaskSha256 = maskSha,
                pathMaskVersion = maskVersion,
                pathGeometryVersion = fixture.geometryVersion,
                pathContactPointNormalizedSource = contact,
            ),
        )
        assertEquals(EnergyFeedback.ABSORB, absorbEvent.feedback)
        assertTrue(fixture.controller.recordEnergyEventWithReason(absorbFrame.sceneFrame, absorbEvent).accepted)
        // The route may not leave PATH_TO_FISH until its exact FishPath snapshot is committed.
        assertEquals(RecognitionSceneStage.PATH_TO_FISH, fixture.controller.currentSceneStage(2_200L))

        val snapshotFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        val pathSnapshot = requireNotNull(
            fixture.ledger.exportRecognitionFishPathSnapshot(snapshotFrame, maskSha, maskVersion, contact),
        )
        assertTrue(pathSnapshot.isValid())
        assertTrue(fixture.controller.onFishPathSnapshot(pathSnapshot, fixture.identity))

        assertEquals(RecognitionSceneStage.CONTOUR_A, fixture.controller.currentSceneStage(2_200L))
        assertEquals(RecognitionSceneStage.CONTOUR_A, fixture.controller.currentSceneStage(2_650L))
        assertFalse(requireNotNull(
            controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_650L).sceneFrameOverride,
        ).stageEventComplete)
        assertFalse(fixture.controller.onContourRenderComplete(
            contourReceipt(fixture, maskSha, maskVersion, fishPathId, RecognitionSceneStage.CONTOUR_B, 2_650L, 1f / 3f, 1L),
            fixture.identity,
        ))
        assertTrue(fixture.controller.onContourRenderComplete(
            contourReceipt(fixture, maskSha, maskVersion, fishPathId, RecognitionSceneStage.CONTOUR_A, 2_650L, 1f / 3f, 2L),
            fixture.identity,
        ))
        assertEquals(RecognitionSceneStage.CONTOUR_B, fixture.controller.currentSceneStage(2_650L))
        assertEquals(RecognitionSceneStage.CONTOUR_B, fixture.controller.currentSceneStage(3_100L))
        assertTrue(fixture.controller.onContourRenderComplete(
            contourReceipt(fixture, maskSha, maskVersion, fishPathId, RecognitionSceneStage.CONTOUR_B, 3_100L, 2f / 3f, 3L),
            fixture.identity,
        ))
        assertEquals(RecognitionSceneStage.CONTOUR_C, fixture.controller.currentSceneStage(3_100L))
        assertTrue(fixture.controller.onContourRenderComplete(
            contourReceipt(fixture, maskSha, maskVersion, fishPathId, RecognitionSceneStage.CONTOUR_C, 3_550L, 1f, 4L),
            fixture.identity,
        ))
        assertEquals(RecognitionSceneStage.FISH_GOLD_PEAK, fixture.controller.currentSceneStage(3_550L))
        for (frameIndex in 0L..10L) {
            val presentedAt = 3_550L + frameIndex * 100L
            assertTrue(fixture.controller.onFishGoldRenderComplete(
                goldReceipt(
                    fixture = fixture,
                    maskSha = maskSha,
                    maskVersion = maskVersion,
                    fishPathId = fishPathId,
                    drawPassSequence = 5L + frameIndex,
                    presentedAtUptimeMs = presentedAt,
                    renderedProgress = frameIndex / 10f,
                ),
                fixture.identity,
            ))
            if (frameIndex < 10L) {
                assertEquals(
                    RecognitionSceneStage.FISH_GOLD_PEAK,
                    fixture.controller.currentSceneStage(presentedAt),
                )
            }
        }
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(4_550L))
        val glyphDescriptor = RecognitionGlyphPathDescriptor(
            identity = fixture.identity,
            speciesKey = "yellow_catfish",
            speciesName = "黄颡鱼",
            pathId = "glyph:${fixture.identity.attemptId}:yellow_catfish",
            geometryVersion = fixture.geometryVersion,
            expectedCharacterCount = 3,
            builtCharacterCount = 3,
            contourCount = 18,
            totalPathLengthPx = 421f,
            bounds = RecognitionGlyphBounds(0f, 0f, 120f, 42f),
        )
        fixture.controller.onGlyphPathReady(
            RecognitionGlyphReadiness(
                speciesResultReady = true,
                glyphPathReady = true,
                descriptor = glyphDescriptor,
            ),
            fixture.identity,
        )
        fixture.controller.setResultGeometryState(
            SceneGeometryState.READY,
            nowMs = 3_550L,
            currentIdentity = fixture.identity,
            geometryVersions = setOf(fixture.geometryVersion),
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(4_550L))

        val returnFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 4_900L)
        val returnEvent = requireNotNull(
            WaterLightEnergy.at(
                frame = returnFrame,
                trustedMask = true,
                successfulRevealAllowed = true,
                pathIdOverride = pathSnapshot.returnPathId,
                pathSegments = pathSnapshot.returnPathSegments,
                pathMaskSha256 = pathSnapshot.maskSha256,
                pathMaskVersion = pathSnapshot.maskVersion,
                pathGeometryVersion = pathSnapshot.geometryVersion,
                pathContactPointNormalizedSource = pathSnapshot.pStarNormalizedSource,
            ),
        )
        assertEquals(EnergyFeedback.RETURN, returnEvent.feedback)
        val renderedReturn = RecognitionOrbReturnRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.ORB_RETURN,
            pathId = pathSnapshot.returnPathId,
            maskSha256 = pathSnapshot.maskSha256,
            maskVersion = pathSnapshot.maskVersion,
            pathGeometryVersion = pathSnapshot.geometryVersion,
            resultGeometryVersion = returnEvent.geometryVersion,
            pathGeometry = returnEvent.pathGeometry,
            pathSegments = pathSnapshot.returnPathSegments,
            renderedSegmentCount = 3,
            renderedProgress = 1f,
            renderedPathLength = 500f,
            pathCanvasSubmitted = true,
            drawPassSequence = 6L,
        )
        assertTrue(fixture.controller.onOrbReturnRenderComplete(renderedReturn, fixture.identity))
        val returnFrameAfterReceipt = controllerFrame(
            fixture.controller, fixture.identity, fixture.geometryVersion, 4_900L,
        )
        val eventAfterReceipt = returnEvent.copy(
            eventSequence = returnFrameAfterReceipt.sceneFrame.eventSequence,
            monotonicTimestampMs = returnFrameAfterReceipt.sceneFrame.monotonicTimestampMs,
            referenceMs = returnFrameAfterReceipt.sceneFrame.opticalReferenceElapsedMs,
        )
        assertTrue(fixture.controller.recordEnergyEventWithReason(
            returnFrameAfterReceipt.sceneFrame,
            eventAfterReceipt,
        ).accepted)
        assertEquals(RecognitionSceneStage.ORB_TO_NAME, fixture.controller.currentSceneStage(4_900L))
        val visited = fixture.controller.stageTimelineSnapshot().map { it.stage }
        assertTrue(visited.containsAll(listOf(
            RecognitionSceneStage.PATH_TO_FISH,
            RecognitionSceneStage.CONTOUR_A,
            RecognitionSceneStage.CONTOUR_B,
            RecognitionSceneStage.CONTOUR_C,
            RecognitionSceneStage.FISH_GOLD_PEAK,
            RecognitionSceneStage.ORB_RETURN,
        )))
        assertEquals(ScenePlaybackMode.AUTO, fixture.controller.mode)
        assertEquals(6_000L, RecognitionSceneStage.entries.sumOf { it.minimumVisibleMs })
    }

    @Test fun returnRenderTimeoutDegradesOnlyTheStageWithoutSynthesizingSuccess() {
        val fixture = stage04ReadyFixture()
        fixture.controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = fixture.identity,
        )
        fixture.controller.onRevealDecision(
            RecognitionRevealDecisionState.ORB_ONLY_READY,
            nowMs = 2_075L,
            currentIdentity = fixture.identity,
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(2_200L))

        val pathFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        val route = requireNotNull(fixture.ledger.exportOrbOnlyReturnPathSnapshot(pathFrame))
        assertTrue(fixture.controller.onOrbOnlyReturnPathAvailable(route, fixture.identity))
        val resultGeometryVersion = fixture.geometryVersion + 100L
        fixture.controller.setResultGeometryState(
            SceneGeometryState.READY,
            nowMs = 2_200L,
            currentIdentity = fixture.identity,
            geometryVersions = setOf(resultGeometryVersion),
        )

        assertFalse(fixture.controller.onGateFailure(
            RecognitionGateId.RETURN_RENDER,
            "RETURN_RENDER_TIMEOUT",
            3_300L,
            RecognitionGateFailureKind.SOFT_TIMEOUT,
        ))
        assertFalse(fixture.controller.isFailed())
        assertEquals("RETURN_RENDER_TIMEOUT", fixture.controller.lastGateFailureCode())
        assertEquals(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            fixture.controller.stageOutcome(RecognitionSceneStage.ORB_RETURN),
        )
        // Timeout releases the stage wait without replacing either half of the required
        // render + EnergyEvent pair with synthetic success.
        assertEquals(RecognitionSceneStage.ORB_TO_NAME, fixture.controller.currentSceneStage(3_300L))
        assertFalse(fixture.controller.orbReturnComplete())
        assertNull(fixture.controller.orbReturnRenderReceiptSnapshot())
        assertFalse(fixture.controller.resultHostMountReady(3_600L))

        val lateReceipt = RecognitionOrbReturnRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.ORB_RETURN,
            pathId = route.pathId,
            maskSha256 = null,
            maskVersion = null,
            pathGeometryVersion = route.geometryVersion,
            resultGeometryVersion = resultGeometryVersion,
            pathGeometry = route.segment,
            pathSegments = emptyList(),
            renderedSegmentCount = 1,
            renderedProgress = 1f,
            renderedPathLength = 200f,
            pathCanvasSubmitted = true,
            drawPassSequence = 1L,
        )
        assertFalse(fixture.controller.onOrbReturnRenderComplete(lateReceipt, fixture.identity))
        assertNull(fixture.controller.orbReturnRenderReceiptSnapshot())
        assertFalse(fixture.controller.orbReturnComplete())
    }

    @Test fun validLateReturnReceiptIsAcceptedOnlyWhileItsStageIsStillCurrent() {
        val fixture = stage04ReadyFixture()
        fixture.controller.setResultDeliveryMode(RecognitionResultDeliveryMode.LEGACY_GLYPH_REVEAL)
        fixture.controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = fixture.identity,
        )
        fixture.controller.onRevealDecision(
            RecognitionRevealDecisionState.ORB_ONLY_READY,
            nowMs = 2_075L,
            currentIdentity = fixture.identity,
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(2_200L))

        val pathFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        val route = requireNotNull(fixture.ledger.exportOrbOnlyReturnPathSnapshot(pathFrame))
        assertTrue(fixture.controller.onOrbOnlyReturnPathAvailable(route, fixture.identity))
        val resultGeometryVersion = fixture.geometryVersion + 100L
        fixture.controller.setResultGeometryState(
            SceneGeometryState.READY,
            nowMs = 2_200L,
            currentIdentity = fixture.identity,
            geometryVersions = setOf(resultGeometryVersion),
        )

        assertFalse(fixture.controller.onGateFailure(
            RecognitionGateId.RETURN_RENDER,
            "RETURN_RENDER_TIMEOUT",
            3_300L,
            RecognitionGateFailureKind.SOFT_TIMEOUT,
        ))
        val receipt = RecognitionOrbReturnRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.ORB_RETURN,
            pathId = route.pathId,
            maskSha256 = null,
            maskVersion = null,
            pathGeometryVersion = route.geometryVersion,
            resultGeometryVersion = resultGeometryVersion,
            pathGeometry = route.segment,
            pathSegments = emptyList(),
            renderedSegmentCount = 1,
            renderedProgress = 1f,
            renderedPathLength = 200f,
            pathCanvasSubmitted = true,
            drawPassSequence = 1L,
        )
        assertTrue(fixture.controller.onOrbReturnRenderComplete(receipt, fixture.identity))
        assertFalse(fixture.controller.orbReturnComplete()) // The matching RETURN EnergyEvent is still required.
        assertEquals(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            fixture.controller.stageOutcome(RecognitionSceneStage.ORB_RETURN),
        )
        assertEquals(RecognitionSceneStage.ORB_TO_NAME, fixture.controller.currentSceneStage(3_301L))
        assertFalse(fixture.controller.onOrbReturnRenderComplete(receipt.copy(drawPassSequence = 2L), fixture.identity))
    }

    @Test fun directResultModeHoldsAtOrbReturnAndSkipsGlyphRevealStages() {
        val fixture = stage04ReadyFixture()
        // DIRECT_RESULT_MODE_V1: pause only the orb-disassembly / particle-glyph transition.
        fixture.controller.setResultDeliveryMode(RecognitionResultDeliveryMode.DIRECT_RESULT_MODE_V1)
        fixture.controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = fixture.identity,
        )
        fixture.controller.onRevealDecision(
            RecognitionRevealDecisionState.ORB_ONLY_READY,
            nowMs = 2_075L,
            currentIdentity = fixture.identity,
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(2_200L))

        val pathFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        val route = requireNotNull(fixture.ledger.exportOrbOnlyReturnPathSnapshot(pathFrame))
        assertTrue(fixture.controller.onOrbOnlyReturnPathAvailable(route, fixture.identity))
        val resultGeometryVersion = fixture.geometryVersion + 100L
        fixture.controller.setResultGeometryState(
            SceneGeometryState.READY,
            nowMs = 2_200L,
            currentIdentity = fixture.identity,
            geometryVersions = setOf(resultGeometryVersion),
        )

        // Direct-result mode cannot report visual readiness until the actual return pair is accepted.
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(2_600L))
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(4_000L))
        assertFalse(fixture.controller.orbReturnComplete())
        // The host is ready to mount at ORB_RETURN; the transition remains blocked until the
        // Result-host render receipt and matching RETURN EnergyEvent are accepted.
        assertTrue(fixture.controller.resultHostMountReady(4_000L))
        val visited = fixture.controller.stageTimelineSnapshot().map { it.stage }
        assertFalse(visited.contains(RecognitionSceneStage.ORB_TO_NAME))
        assertFalse(visited.contains(RecognitionSceneStage.SPECIES_NAME_REVEAL))
        // Contract helpers report the skipped stages explicitly; never fake a COMPLETE/PASS.
        assertTrue(RecognitionResultDeliveryContract.isSkippedByDirectResultMode(
            RecognitionResultDeliveryMode.DIRECT_RESULT_MODE_V1, RecognitionSceneStage.ORB_TO_NAME))
        assertFalse(RecognitionResultDeliveryContract.isSkippedByDirectResultMode(
            RecognitionResultDeliveryMode.LEGACY_GLYPH_REVEAL, RecognitionSceneStage.ORB_TO_NAME))
    }

    /** A missing return receipt degrades Stage10 and still permits the glyph stages to run. */
    @Test fun returnRenderTimeoutAdvancesToGlyphStagesAndRejectsLateReceipt() {
        val fixture = stage04ReadyFixture()
        fixture.controller.setResultDeliveryMode(RecognitionResultDeliveryMode.LEGACY_GLYPH_REVEAL)
        fixture.controller.updateModelJoin(
            detectorReady = true,
            classifierReady = true,
            magicTouchTerminal = true,
            maskTrusted = false,
            contourValid = false,
            contourClosed = false,
            currentIdentity = fixture.identity,
        )
        fixture.controller.onRevealDecision(
            RecognitionRevealDecisionState.ORB_ONLY_READY,
            nowMs = 2_075L,
            currentIdentity = fixture.identity,
        )
        assertEquals(RecognitionSceneStage.ORB_RETURN, fixture.controller.currentSceneStage(2_200L))

        val pathFrame = controllerFrame(fixture.controller, fixture.identity, fixture.geometryVersion, 2_200L)
        val route = requireNotNull(fixture.ledger.exportOrbOnlyReturnPathSnapshot(pathFrame))
        assertTrue(fixture.controller.onOrbOnlyReturnPathAvailable(route, fixture.identity))
        val resultGeometryVersion = fixture.geometryVersion + 100L
        fixture.controller.setResultGeometryState(
            SceneGeometryState.READY,
            nowMs = 2_200L,
            currentIdentity = fixture.identity,
            geometryVersions = setOf(resultGeometryVersion),
        )

        // This is only Result-host mount readiness. The real return pair is still absent.
        assertTrue(fixture.controller.resultHostMountReady(2_600L))
        assertFalse(fixture.controller.orbReturnComplete())
        assertNull(fixture.controller.orbReturnRenderReceiptSnapshot())

        // The app's RETURN_RENDER deadline is 800ms after the stage-completion Gate is armed.
        assertFalse(fixture.controller.onGateFailure(
            RecognitionGateId.RETURN_RENDER,
            "RETURN_RENDER_TIMEOUT",
            3_300L,
            RecognitionGateFailureKind.SOFT_TIMEOUT,
        ))
        assertFalse(fixture.controller.isFailed())
        assertEquals("RETURN_RENDER_TIMEOUT", fixture.controller.lastGateFailureCode())
        assertFalse(fixture.controller.orbReturnComplete())
        assertTrue(fixture.controller.resultHostMountReady(3_301L))
        assertEquals(
            RecognitionSceneStageOutcome.DEGRADED_TIMEOUT,
            fixture.controller.stageOutcome(RecognitionSceneStage.ORB_RETURN),
        )
        assertEquals(RecognitionSceneStage.ORB_TO_NAME, fixture.controller.currentSceneStage(3_301L))

        val lateReceipt = RecognitionOrbReturnRenderReceipt(
            identity = fixture.identity,
            stage = RecognitionSceneStage.ORB_RETURN,
            pathId = route.pathId,
            maskSha256 = null,
            maskVersion = null,
            pathGeometryVersion = route.geometryVersion,
            resultGeometryVersion = resultGeometryVersion,
            pathGeometry = route.segment,
            pathSegments = emptyList(),
            renderedSegmentCount = 1,
            renderedProgress = 1f,
            renderedPathLength = 200f,
            pathCanvasSubmitted = true,
            drawPassSequence = 1L,
        )
        assertFalse(fixture.controller.onOrbReturnRenderComplete(lateReceipt, fixture.identity))
        assertNull(fixture.controller.orbReturnRenderReceiptSnapshot())
        assertFalse(fixture.controller.orbReturnComplete())

        val lateFrame = controllerFrame(
            fixture.controller, fixture.identity, resultGeometryVersion, 3_301L,
        )
        val lateReturnEvent = requireNotNull(
            WaterLightEnergy.at(
                frame = lateFrame,
                trustedMask = false,
                successfulRevealAllowed = true,
                orbOnlyRevealAllowed = true,
                pathGeometry = route.segment,
                pathIdOverride = route.pathId,
                pathGeometryVersion = route.geometryVersion,
                pathSegments = emptyList(),
            ),
        )
        val rejectedLateEvent = fixture.controller.recordEnergyEventWithReason(
            lateFrame.sceneFrame,
            lateReturnEvent,
        )
        assertFalse(rejectedLateEvent.accepted)
        assertEquals(EnergyEventRejectionReason.EVENT_NOT_AT_STAGE_COMPLETION, rejectedLateEvent.rejectionReason)
        assertFalse(fixture.controller.orbReturnComplete())
        assertEquals(RecognitionSceneStage.ORB_TO_NAME, fixture.controller.currentSceneStage(3_301L))
    }

    private data class Fixture(
        val controller: RecognitionSceneAnimationController,
        val identity: RecognitionSceneIdentity,
        val geometryVersion: Long,
        val ledger: WaterLightPathLedger,
        val transform: RecognitionImageTransform,
        val arrivalFrame: WaterLightFrame,
    )

    private fun stage04ReadyFixture(): Fixture {
        val controller = RecognitionSceneAnimationController()
        val identity = RecognitionSceneIdentity(
            sessionId = "session-stage04",
            attemptId = "attempt-stage04",
            imageId = "image-stage04",
            photoSha256 = "b".repeat(64),
            photoContentVersion = 4L,
        )
        val geometryVersion = 37L
        val ledger = WaterLightPathLedger()
        val transform = RecognitionImageTransform(
            sourceWidthPx = 1_000,
            sourceHeightPx = 800,
            viewportWidthPx = 500f,
            viewportHeightPx = 600f,
            contentScaleMode = RecognitionContentScaleMode.FIT,
            scale = .5f,
            translationX = 0f,
            translationY = 100f,
            drawnWidth = 500f,
            drawnHeight = 400f,
            visibleSourceRect = NormalizedSourceRect(0f, 0f, 1f, 1f),
        )
        val detectorBox = NormalizedFishBox(.30f, .20f, .70f, .80f)
        controller.beginNewSession(identity, debugBuild = false, nowMs = 1_000L)
        assertTrue(controller.markPhotoFirstFramePresented(identity, 1_000L))
        controller.onPhotoTransformAvailable(true, identity, geometryVersion)
        controller.onOrbAnchorAvailable(true, identity)
        controller.onDetectorTargetAvailable(true, identity)

        assertEquals(RecognitionSceneStage.ORB_WAKE, controller.currentSceneStage(1_000L))
        assertEquals(RecognitionSceneStage.ORB_RELEASE, controller.currentSceneStage(1_350L))
        // Stage 03 holds the full authored 600ms visible floor before handing over to Stage 04.
        assertEquals(RecognitionSceneStage.ORB_RELEASE, controller.currentSceneStage(1_950L))

        val releaseFrame = controllerFrame(controller, identity, geometryVersion, 1_950L)
        val releasePath = WaterLightPathGeometryFactory.between(
            WaterLightPathPoint(250f, 550f),
            WaterLightPathPoint(250f, 500f),
            seed = 11,
        )!!
        assertTrue(ledger.recordRelease(releaseFrame, releasePath))
        val releaseEvent = requireNotNull(
            WaterLightEnergy.at(releaseFrame, trustedMask = false, pathGeometry = releasePath),
        )
        assertEquals(EnergyFeedback.RELEASE, releaseEvent.feedback)
        assertTrue(controller.recordEnergyEventWithReason(releaseFrame.sceneFrame, releaseEvent).accepted)
        assertEquals(RecognitionSceneStage.PERIMETER_ARRIVAL, controller.currentSceneStage(1_950L))

        val arrivalFrame = controllerFrame(controller, identity, geometryVersion, 2_075L)
        val arrivalGeometry = requireNotNull(
            RecognitionRevealPathGeometry.perimeterArrival(
                transform = transform,
                detectorBox = detectorBox,
                releaseEndpoint = requireNotNull(ledger.releasePath(arrivalFrame)).end,
                seed = 12,
            ),
        )
        assertTrue(ledger.recordPerimeterArrivalPath(arrivalFrame, arrivalGeometry))
        val arrival = requireNotNull(ledger.perimeterArrivalPath(arrivalFrame))
        assertTrue(arrival.isValid())
        val photo = transform.photoContentRect
        assertTrue(
            "Arrival must terminate at the photo boundary, not inside the detector box",
            kotlin.math.abs(arrival.geometry.end.x - photo.left) < .01f ||
                kotlin.math.abs(arrival.geometry.end.x - photo.right) < .01f ||
                kotlin.math.abs(arrival.geometry.end.y - photo.top) < .01f ||
                kotlin.math.abs(arrival.geometry.end.y - photo.bottom) < .01f,
        )
        assertTrue(controller.onPerimeterArrivalPathAvailable(
            pathId = arrival.pathId,
            pathGeometry = arrival.geometry,
            geometryVersion = arrival.geometryVersion,
            currentIdentity = identity,
        ))
        val arriveEvent = requireNotNull(
            WaterLightEnergy.at(
                frame = arrivalFrame,
                trustedMask = false,
                pathGeometry = arrival.geometry,
                pathIdOverride = arrival.pathId,
            ),
        )
        assertEquals(EnergyFeedback.ARRIVE, arriveEvent.feedback)
        assertEquals(EnergyAnchor.PHOTO_PERIMETER, arriveEvent.source)
        assertEquals(EnergyAnchor.PHOTO_PATH, arriveEvent.target)
        assertNull(arriveEvent.pathMaskSha256)
        assertNull(arriveEvent.pathMaskVersion)
        assertNull(arriveEvent.pathContactPointNormalizedSource)
        val rejected = controller.recordEnergyEventWithReason(
            arrivalFrame.sceneFrame,
            arriveEvent.copy(pathId = "${arrival.pathId}:stale"),
        )
        assertEquals(EnergyEventRejectionReason.EVENT_PATH_INVALID, rejected.rejectionReason)
        assertEquals(EnergyEventRejectionReason.EVENT_PATH_INVALID, controller.lastRejectedEnergyEvent?.reason)
        assertTrue(controller.recordEnergyEventWithReason(arrivalFrame.sceneFrame, arriveEvent).accepted)
        assertEquals(EnergyEventRejectionReason.EVENT_PATH_INVALID, controller.lastRejectedEnergyEvent?.reason)
        assertEquals(RecognitionSceneStage.PATH_TO_FISH, controller.currentSceneStage(2_075L))
        return Fixture(controller, identity, geometryVersion, ledger, transform, arrivalFrame)
    }

    private fun controllerFrame(
        controller: RecognitionSceneAnimationController,
        identity: RecognitionSceneIdentity,
        geometryVersion: Long,
        nowMs: Long,
    ): WaterLightFrame {
        val scene = controller.currentFrame(identity, nowMs, geometryVersion)
        return WaterLightFrame(
            sessionId = identity.sessionId,
            photoSha256 = identity.photoSha256,
            elapsedMs = scene.sceneElapsedMs,
            opticalReferenceElapsedMs = scene.opticalReferenceElapsedMs,
            phase = WaterLightPhase.PROCESSING,
            completion = .5f,
            reducedMotion = false,
            geometryVersion = geometryVersion,
            attemptId = identity.attemptId,
            imageId = identity.imageId,
            photoContentVersion = identity.photoContentVersion,
            eventSequence = scene.eventSequence,
            sceneFrameOverride = scene,
        )
    }

    private fun contourReceipt(
        fixture: Fixture,
        maskSha: String,
        maskVersion: Long,
        fishPathId: String,
        stage: RecognitionSceneStage,
        nowMs: Long,
        renderedProgress: Float,
        drawPassSequence: Long,
    ) = RecognitionContourRenderReceipt(
        identity = fixture.identity,
        stage = stage,
        maskSha256 = maskSha,
        maskVersion = maskVersion,
        geometryVersion = fixture.geometryVersion,
        fishPathId = fishPathId,
        stageProgress = controllerFrame(
            fixture.controller, fixture.identity, fixture.geometryVersion, nowMs,
        ).sceneFrame.stageProgress,
        renderedContourProgress = renderedProgress,
        contourStrokeDrawn = true,
        drawPassSequence = drawPassSequence,
        fishPathHash = requireNotNull(fixture.controller.fishPathSnapshotContentHash()),
        renderer = "STAGE045_GLES_RENDERER",
        drawCallId = "${fixture.identity.attemptId}:${stage.name}:$drawPassSequence:test-contour",
        frameId = drawPassSequence,
        renderThreadName = "Stage045EnergyGlThread",
        drawStartedAtUptimeMs = nowMs,
        drawCompletedAtUptimeMs = nowMs + 1L,
        presentedAtUptimeMs = nowMs + 2L,
        surfaceWidthPx = 1080,
        surfaceHeightPx = 2400,
        glVendor = "test-vendor",
        glRenderer = "test-renderer",
        glVersion = "OpenGL ES 3.2 test",
        gpuSubmitted = true,
        drawCallCount = 5,
    )

    private fun goldReceipt(
        fixture: Fixture,
        maskSha: String,
        maskVersion: Long,
        fishPathId: String,
        drawPassSequence: Long,
        presentedAtUptimeMs: Long,
        renderedProgress: Float,
    ) = RecognitionFishGoldRenderReceipt(
        identity = fixture.identity,
        stage = RecognitionSceneStage.FISH_GOLD_PEAK,
        maskSha256 = maskSha,
        maskVersion = maskVersion,
        geometryVersion = fixture.geometryVersion,
        fishPathId = fishPathId,
        renderedProgress = renderedProgress,
        contourDrawn = true,
        goldCoreDrawn = true,
        softGlowDrawn = true,
        outerHaloDrawn = true,
        glintDrawn = true,
        drawPassSequence = drawPassSequence,
        fishPathHash = requireNotNull(fixture.controller.fishPathSnapshotContentHash()),
        renderer = "STAGE045_GLES_RENDERER",
        drawCallId = "${fixture.identity.attemptId}:FISH_GOLD_PEAK:$drawPassSequence:test-gold",
        frameId = drawPassSequence,
        renderThreadName = "Stage045EnergyGlThread",
        drawStartedAtUptimeMs = presentedAtUptimeMs,
        drawCompletedAtUptimeMs = presentedAtUptimeMs,
        presentedAtUptimeMs = presentedAtUptimeMs,
        surfaceWidthPx = 1080,
        surfaceHeightPx = 2400,
        glVendor = "test-vendor",
        glRenderer = "test-renderer",
        glVersion = "OpenGL ES 3.2 test",
        gpuSubmitted = true,
        drawCallCount = 5,
    )
}
