package com.yujian.ai.ui.waterlight

import com.yujian.ai.ui.waterlight.core.WaterLightFrame
import com.yujian.ai.ui.waterlight.core.WaterLightPerimeterArrivalSnapshot
import com.yujian.ai.ui.waterlight.core.WaterLightPathGeometryFactory
import com.yujian.ai.ui.waterlight.core.WaterLightPathLedger
import com.yujian.ai.ui.waterlight.core.WaterLightPathPoint
import com.yujian.ai.ui.waterlight.core.WaterLightPhase
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionImageTransform
import com.yujian.ai.ui.recognition.reveal.RecognitionRevealPathGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WaterLightPathLedgerTest {
    private val maskShaA = "a".repeat(64)
    private val maskShaB = "b".repeat(64)
    private val contactA = WaterLightPathPoint(.42f, .61f)
    private val contactB = WaterLightPathPoint(.44f, .63f)

    private fun frame(attempt: String = "attempt-1", geometryVersion: Long = 7L) = WaterLightFrame(
        sessionId = "session-1",
        photoSha256 = "photo-hash-1",
        elapsedMs = 1_800L,
        opticalReferenceElapsedMs = 1_800L,
        phase = WaterLightPhase.PROCESSING,
        completion = .5f,
        reducedMotion = false,
        geometryVersion = geometryVersion,
        attemptId = attempt,
        imageId = "image-1",
        photoContentVersion = 3L,
    )

    private fun release() = WaterLightPathGeometryFactory.between(
        WaterLightPathPoint(120f, 220f),
        WaterLightPathPoint(420f, 300f),
        seed = 13,
    )!!

    private fun fish(seed: Int = 19) = WaterLightPathGeometryFactory.between(
        WaterLightPathPoint(380f, 300f),
        WaterLightPathPoint(640f, 480f),
        seed = seed,
    )!!

    private fun recordFish(
        ledger: WaterLightPathLedger,
        frame: WaterLightFrame,
        geometry: com.yujian.ai.ui.waterlight.core.WaterLightPathGeometry = fish(),
        maskSha: String = maskShaA,
        maskVersion: Long = 42L,
        contact: WaterLightPathPoint = contactA,
        trusted: Boolean = true,
    ): Boolean {
        if (ledger.perimeterArrivalPath(frame) == null) {
            val releasePath = ledger.releasePath(frame) ?: return false
            val arrival = WaterLightPathGeometryFactory.between(
                releasePath.end,
                geometry.start,
                seed = 73,
            ) ?: return false
            if (!ledger.recordPerimeterArrivalPath(frame, arrival)) return false
        }
        return ledger.recordFishPath(
            frame = frame,
            geometry = geometry,
            trustedMask = trusted,
            maskSha256 = maskSha,
            maskVersion = maskVersion,
            contactPointNormalizedSource = contact,
        )
    }

    @Test fun returnRouteReversesFishThenPerimeterThenOriginalOrb() {
        val current = frame()
        val release = release()
        val fish = fish()
        val ledger = WaterLightPathLedger()

        assertTrue(ledger.recordRelease(current, release))
        assertTrue(recordFish(ledger, current, fish))
        assertEquals(fish, ledger.fishPath(current, maskShaA, 42L, contactA))
        val route = ledger.returnRoute(current, trustedMask = true, maskShaA, 42L, contactA)

        assertNotNull(route)
        val actual = requireNotNull(route)
        val segments = actual.segments
        assertEquals(3, segments.size)
        assertEquals(fish.end, segments[0].start)
        assertEquals(fish.control2, segments[0].control1)
        assertEquals(fish.control1, segments[0].control2)
        assertEquals(fish.start, segments[0].end)
        assertEquals(segments[0].end, segments[1].start)
        assertEquals(segments[1].end, segments[2].start)
        assertEquals(release.end, segments[2].start)
        assertEquals(release.control2, segments[2].control1)
        assertEquals(release.control1, segments[2].control2)
        assertEquals(release.start, segments[2].end)
        assertTrue(actual.isValid())
        assertEquals(maskShaA, actual.maskSha256)
        assertEquals(42L, actual.maskVersion)
        assertEquals(contactA, actual.contactPointNormalizedSource)
        assertEquals(ledger.pathId(current, maskShaA, 42L, contactA), actual.id)
    }

    @Test fun changedMaskShaOrPStarCannotReusePreviousFishPathOrReturnRoute() {
        val current = frame()
        val ledger = WaterLightPathLedger()
        assertTrue(ledger.recordRelease(current, release()))
        assertTrue(recordFish(ledger, current, fish(seed = 19)))
        val firstPathId = ledger.pathId(current, maskShaA, 42L, contactA)
        assertNotNull(firstPathId)

        assertNull(ledger.fishPath(current, maskShaB, 42L, contactA))
        assertNull(ledger.returnRoute(current, trustedMask = true, maskShaB, 42L, contactA))
        assertNull(ledger.returnRoute(current, trustedMask = true, maskShaA, 42L, contactB))

        val nextFish = fish(seed = 23)
        assertTrue(recordFish(ledger, current, nextFish, maskShaB, 43L, contactB))
        val nextPathId = ledger.pathId(current, maskShaB, 43L, contactB)
        assertNotNull(nextPathId)
        assertTrue(firstPathId != nextPathId)
        val route = requireNotNull(ledger.returnRoute(current, true, maskShaB, 43L, contactB))
        assertEquals(nextFish.end, route.segments.first().start)
        assertEquals(maskShaB, route.maskSha256)
        assertEquals(43L, route.maskVersion)
        assertEquals(contactB, route.contactPointNormalizedSource)
    }

    @Test fun orbOnlyReturnUsesOnlyTheRecordedPerimeterToOrbSegment() {
        val current = frame()
        val release = release()
        val ledger = WaterLightPathLedger()
        ledger.recordRelease(current, release)
        recordFish(ledger, current, fish())

        val route = ledger.returnRoute(current, trustedMask = false)!!
        assertEquals(1, route.segments.size)
        assertEquals(release.end, route.segments.single().start)
        assertEquals(release.start, route.segments.single().end)
        assertNull(route.maskSha256)
    }

    @Test fun orbOnlyProcessingSnapshotPreservesLedgerPathIdentityWithoutMaskOrPStar() {
        val current = frame()
        val release = release()
        val ledger = WaterLightPathLedger()
        assertTrue(ledger.recordRelease(current, release))

        val snapshot = requireNotNull(ledger.exportOrbOnlyReturnPathSnapshot(current))
        assertTrue(snapshot.isValid())
        assertTrue(snapshot.matches(current))
        assertEquals(ledger.returnRoute(current, trustedMask = false)?.id, snapshot.pathId)
        assertEquals(release.end, snapshot.segment.start)
        assertEquals(release.start, snapshot.segment.end)
        assertFalse(snapshot.segment === release)
        assertTrue(snapshot.segment.coordinateSpace == "RECOGNITION_VIEWPORT_PX")
        assertFalse(snapshot.toString().contains("maskSha256"))
        assertFalse(snapshot.toString().contains("pStar"))
        assertNull(ledger.exportOrbOnlyReturnPathSnapshot(frame(attempt = "attempt-2")))
    }

    @Test fun identityChangeInvalidatesEveryStoredSegment() {
        val current = frame()
        val ledger = WaterLightPathLedger()
        assertTrue(ledger.recordRelease(current, release()))
        assertNotNull(ledger.returnRoute(current, trustedMask = false))
        assertNull(ledger.returnRoute(frame(attempt = "attempt-2"), trustedMask = false))
        assertNull(ledger.returnRoute(frame(geometryVersion = 8L), trustedMask = false))
    }

    @Test fun processingSnapshotPreservesOriginalPathMaskPStarGeometryAndReturnSegments() {
        val current = frame(geometryVersion = 11L)
        val release = release()
        val fish = fish()
        val ledger = WaterLightPathLedger()
        assertTrue(ledger.recordRelease(current, release))
        assertTrue(recordFish(ledger, current, fish))

        val snapshot = requireNotNull(
            ledger.exportRecognitionFishPathSnapshot(
                current,
                maskShaA,
                42L,
                contactA,
                modelVersion = "magictouch-fixture-v1",
            ),
        )
        val originalPathId = requireNotNull(ledger.pathId(current, maskShaA, 42L, contactA))
        val originalReturnSegments = requireNotNull(
            ledger.returnRoute(current, trustedMask = true, maskShaA, 42L, contactA),
        ).segments

        assertTrue(snapshot.isValid())
        assertEquals(current.sessionId, snapshot.sessionId)
        assertEquals(current.attemptId, snapshot.attemptId)
        assertEquals(current.imageId, snapshot.imageId)
        assertEquals(current.photoSha256, snapshot.photoSha256)
        assertEquals(current.photoContentVersion, snapshot.photoContentVersion)
        assertEquals(maskShaA, snapshot.maskSha256)
        assertEquals(42L, snapshot.maskVersion)
        assertEquals(11L, snapshot.geometryVersion)
        assertEquals(contactA, snapshot.pStarNormalizedSource)
        assertEquals(fish.end, snapshot.pStarViewport)
        assertEquals("magictouch-fixture-v1", snapshot.modelVersion)
        assertEquals(1, snapshot.snapshotVersion)
        assertEquals(originalPathId, snapshot.fishPathId)
        assertEquals(originalPathId, snapshot.returnPathId)
        assertEquals(fish, snapshot.fishPathGeometry)
        assertEquals(release, snapshot.orbReleasePath)
        assertEquals(originalReturnSegments, snapshot.returnPathSegments)
        assertEquals("RECOGNITION_VIEWPORT_PX", snapshot.sourceCoordinateSpace)
        assertEquals(snapshot.calculateContentSha256(), snapshot.snapshotSha256)
        assertTrue(snapshot.snapshotSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
    }

    @Test fun processingSnapshotRejectsChangedMaskPStarAttemptAndGeometry() {
        val current = frame()
        val ledger = WaterLightPathLedger()
        assertTrue(ledger.recordRelease(current, release()))
        assertTrue(recordFish(ledger, current))

        assertNull(ledger.exportRecognitionFishPathSnapshot(current, maskShaB, 42L, contactA))
        assertNull(ledger.exportRecognitionFishPathSnapshot(current, maskShaA, 42L, contactB))
        assertNull(ledger.exportRecognitionFishPathSnapshot(frame(attempt = "attempt-2"), maskShaA, 42L, contactA))
        assertNull(ledger.exportRecognitionFishPathSnapshot(frame(geometryVersion = 8L), maskShaA, 42L, contactA))
    }

    @Test fun untrustedMaskCannotCreateFishPath() {
        val current = frame()
        val ledger = WaterLightPathLedger()
        ledger.recordRelease(current, release())
        assertTrue(!recordFish(ledger, current, fish(), trusted = false))
        val route = ledger.returnRoute(current, trustedMask = false)!!
        assertEquals(1, route.segments.size)
    }

    @Test fun stage04ArrivalIsPhotoAndDetectorBoundWithoutMaskOrPStarIdentity() {
        val current = frame(geometryVersion = 11L)
        val release = release()
        val ledger = WaterLightPathLedger()
        assertTrue(ledger.recordRelease(current, release))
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
        val path = requireNotNull(
            RecognitionRevealPathGeometry.perimeterArrival(
                transform,
                NormalizedFishBox(.30f, .20f, .70f, .80f),
                release.end,
                seed = 99,
            ),
        )
        assertTrue(ledger.recordPerimeterArrivalPath(current, path))
        val arrival: WaterLightPerimeterArrivalSnapshot = requireNotNull(ledger.perimeterArrivalPath(current))
        assertTrue(arrival.isValid())
        assertEquals(release.end, arrival.geometry.start)
        assertTrue(arrival.geometry.end.x in 0f..500f)
        assertTrue(arrival.geometry.end.y in 100f..500f)
        assertTrue(arrival.pathId.endsWith(":arrival"))
        assertNull(ledger.fishPath(current, maskShaA, 42L, contactA))
        assertNull(ledger.pathId(current, maskShaA, 42L, contactA))
    }

    @Test fun geometryVersionMustBePositiveAndZeroOrNegativeRemainUnmeasured() {
        val measuredFrame = frame(geometryVersion = 7L)
        val ledger = WaterLightPathLedger()
        assertTrue(ledger.recordRelease(measuredFrame, release()))
        assertTrue(recordFish(ledger, measuredFrame, fish()))
        val route = ledger.returnRoute(measuredFrame, true, maskShaA, 42L, contactA)
        assertNotNull(route)
        assertEquals(7L, requireNotNull(route).geometryVersion)
        assertTrue(requireNotNull(route).isValid())

        val zeroGeometryLedger = WaterLightPathLedger()
        assertFalse(zeroGeometryLedger.recordRelease(frame(geometryVersion = 0L), release()))
        assertFalse(WaterLightPathLedger().recordRelease(frame(geometryVersion = -7L), release()))
    }

}
