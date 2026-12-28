package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.subject.BoundaryTerminationReason
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.FishSubjectContourSegment
import com.yujian.ai.ui.recognition.realm.FishRealmCropRect
import com.yujian.ai.ui.recognition.v3.FishDrawReceiptCollector
import com.yujian.ai.ui.recognition.v3.FishVisualGeometrySnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FishFilmV22Test {

    private fun validRectContour(
        left: Float = 0.2f,
        top: Float = 0.3f,
        right: Float = 0.8f,
        bottom: Float = 0.7f,
        closed: Boolean = true,
        handleOffset: Float = 0f,
    ): FishSubjectContourGeometry {
        val endX = if (closed) left else left + 0.05f
        val segs = listOf(
            FishSubjectContourSegment(left, top, right, top, left - handleOffset, top, right, top, true, false),
            FishSubjectContourSegment(right, top, right, bottom, right, top, right, bottom, false, false),
            FishSubjectContourSegment(right, bottom, left, bottom, right, bottom, left, bottom, false, false),
            FishSubjectContourSegment(left, bottom, endX, top, left, bottom, endX, top, false, closed),
        )
        val sha = "a".repeat(64)
        return FishSubjectContourGeometry(
            maskGridWidth = 256,
            maskGridHeight = 256,
            contourAlgorithmVersion = "v1",
            rawPointCount = 12,
            contourClosed = closed,
            terminationReason = BoundaryTerminationReason.RETURNED_TO_START.name,
            canonicalMaskContentSha256 = sha,
            contourContentSha256 = "b".repeat(64),
            segments = segs,
        )
    }

    private fun validRecord(
        ownerScope: String = "auth:u1",
        recordId: String = "rec-1",
        clientRecordId: String = "cli-1",
        sourceSha: String = "s".repeat(64),
        committed: Boolean = true,
        trusted: Boolean = true,
        complete: Boolean = true,
        closed: Boolean = true,
        accepted: Boolean = true,
        pass1Valid: Boolean = true,
        pass2Valid: Boolean = true,
        pass1EarlyAlpha: Float = 0.9f,
        pass2EarlyAlpha: Float = 0.9f,
        attemptId: String = "att-1",
        standaloneOk: Boolean = true,
        sceneId: String? = "shallows_v1",
        sceneSha: String? = "c".repeat(64),
        crop: FishRealmCropRect? = FishRealmCropRect(0f, 0f, 1f, 1f),
    ) = CatchVisualGeometryRecord(
        schema = FishVisualGeometrySnapshot.SCHEMA_VERSION,
        ownerScope = ownerScope,
        clientRecordId = clientRecordId,
        recordId = recordId,
        generation = 1L,
        imageId = "img-1",
        attemptId = attemptId,
        sourceVersion = sourceSha,
        sourceSha256 = sourceSha,
        uprightWidthPx = 1000,
        uprightHeightPx = 800,
        exifOrientation = 1,
        pathFileName = "path_test.bin",
        segmentCount = 4,
        pathSha256 = "p".repeat(64),
        contourSha256 = "k".repeat(64),
        centroidX = 0.5f,
        centroidY = 0.5f,
        isVerticalFish = false,
        trusted = trusted,
        complete = complete,
        closed = closed,
        accepted = accepted,
        committed = committed,
        pass1Valid = pass1Valid,
        pass2Valid = pass2Valid,
        pass1EarlyAlpha = pass1EarlyAlpha,
        pass2EarlyAlpha = pass2EarlyAlpha,
        pass1Peak = 1f,
        pass2Peak = 1f,
        standaloneOk = standaloneOk,
        sceneId = sceneId,
        sceneVersion = 1,
        sceneSha256 = sceneSha,
        sceneCrop = crop,
        bFaceFilePath = "/tmp/b.png",
        bFaceSha256 = "f".repeat(64),
        cutoutFilePath = "/tmp/cut.png",
        targetW = 1080,
        targetH = 1440,
        cutoutWidthPx = 400,
        cutoutHeightPx = 220,
        cutoutDstLeft = 100f,
        cutoutDstTop = 400f,
        cutoutDstRight = 900f,
        cutoutDstBottom = 840f,
        algorithmVersion = FishVisualGeometrySnapshot.ALGORITHM_VERSION,
    )

    private fun runTwoLoopFrames(
        collector: FishDrawReceiptCollector,
        key: String,
        samplesPerPass: Int,
        alpha: Float = 0.9f,
        includePass2: Boolean = true,
    ) {
        var seq = 1L
        for (i in 0 until samplesPerPass) {
            val p = (0.05f + 0.95f * (i.toFloat() / (samplesPerPass - 1))).coerceIn(0f, 1f)
            collector.issued(key, seq++, 1, p, alpha, true)
        }
        if (includePass2) {
            for (i in 0 until samplesPerPass) {
                val p = (0.05f + 0.95f * (i.toFloat() / (samplesPerPass - 1))).coerceIn(0f, 1f)
                collector.issued(key, seq++, 2, p, alpha, true)
            }
        }
    }

    // ---- FishDrawReceiptCollector --------------------------------------------------------------

    @Test
    fun collectorAcceptsValidTwoLoopsAcrossRefreshRates() {
        for (hz in listOf(30, 60, 90, 120)) {
            val key = "att-$hz|img|sha|ctr"
            val c = FishDrawReceiptCollector(key)
            val perPass = (hz * 0.5).toInt().coerceAtLeast(3)
            runTwoLoopFrames(c, key, perPass)
            val receipt = c.seal(key, 1000L)
            assertNotNull("Expected valid receipt at ${hz}Hz", receipt)
            assertTrue(receipt!!.isValid())
            assertTrue(receipt.pass1.lastFrame < receipt.pass2.firstFrame)
            assertNull("Duplicate seal must return null", c.seal(key, 1001L))
        }
    }

    @Test
    fun collectorRejectsMissingPass1Pass2ZeroAlphaAndKeyMismatch() {
        val key = "k1"

        val missingP1 = FishDrawReceiptCollector(key)
        missingP1.issued(key, 1L, 2, 0.1f, 0.9f, true)
        missingP1.issued(key, 2L, 2, 0.5f, 0.9f, true)
        missingP1.issued(key, 3L, 2, 1.0f, 0.9f, true)
        assertNull(missingP1.seal(key, 100L))
        assertEquals("OUT_OF_ORDER", missingP1.lastRejectReason)

        val incompleteP1 = FishDrawReceiptCollector(key)
        incompleteP1.issued(key, 1L, 1, 0.2f, 0.9f, true)
        incompleteP1.issued(key, 2L, 1, 0.5f, 0.9f, true)
        assertNull(incompleteP1.seal(key, 100L))
        assertEquals("PASS1_MISSING", incompleteP1.lastRejectReason)

        val missingP2 = FishDrawReceiptCollector(key)
        runTwoLoopFrames(missingP2, key, 6, includePass2 = false)
        assertNull(missingP2.seal(key, 100L))
        assertEquals("PASS2_MISSING", missingP2.lastRejectReason)

        val zeroAlpha = FishDrawReceiptCollector(key)
        runTwoLoopFrames(zeroAlpha, key, 6, alpha = 0.0f)
        assertNull(zeroAlpha.seal(key, 100L))

        val mismatchKey = FishDrawReceiptCollector(key)
        runTwoLoopFrames(mismatchKey, key, 6)
        assertNull(mismatchKey.seal("wrong", 100L))
        assertEquals("KEY_MISMATCH", mismatchKey.lastRejectReason)
    }

    @Test
    fun collectorRejectsOutOfOrderRegressionSameFramePassJumpAndCancel() {
        val key = "k2"

        val outOfOrder = FishDrawReceiptCollector(key)
        outOfOrder.issued(key, 5L, 1, 0.2f, 0.9f, true)
        outOfOrder.issued(key, 4L, 1, 0.5f, 0.9f, true)
        assertTrue(outOfOrder.isInvalid)
        assertEquals("OUT_OF_ORDER", outOfOrder.lastRejectReason)

        val regress = FishDrawReceiptCollector(key)
        regress.issued(key, 1L, 1, 0.6f, 0.9f, true)
        regress.issued(key, 2L, 1, 0.4f, 0.9f, true)
        assertTrue(regress.isInvalid)
        assertEquals("PROGRESS_REGRESSION", regress.lastRejectReason)

        val sameFrameJump = FishDrawReceiptCollector(key)
        sameFrameJump.issued(key, 1L, 1, 0.2f, 0.9f, true)
        sameFrameJump.issued(key, 1L, 2, 0.2f, 0.9f, true)
        assertTrue(sameFrameJump.isInvalid)
        assertEquals("SAME_FRAME_PASS_JUMP", sameFrameJump.lastRejectReason)

        val cancelled = FishDrawReceiptCollector(key)
        runTwoLoopFrames(cancelled, key, 6)
        cancelled.cancel("INTERRUPTED")
        assertNull(cancelled.seal(key, 200L))
    }

    // ---- FishVisualGeometrySnapshot ------------------------------------------------------------

    @Test
    fun snapshotRoundTripsValidContourAndComputesOrientation() {
        val hSnap = FishVisualGeometrySnapshot.capture(
            contour = validRectContour(0.1f, 0.35f, 0.9f, 0.65f),
            attemptId = "a1", imageId = "i1", sourceVersion = "v1",
            uprightWidthPx = 1200, uprightHeightPx = 800, exifOrientation = 1,
            roiLeft = 0.1f, roiTop = 0.35f, roiRight = 0.9f, roiBottom = 0.65f,
        )
        assertNotNull(hSnap)
        assertFalse(hSnap!!.isVerticalFish)
        assertTrue(FishVisualGeometrySnapshot.validatePathBytes(hSnap.pathBytes))
        assertEquals(hSnap.pathSha256, FishVisualGeometrySnapshot.sha256Hex(hSnap.pathBytes))

        val decoded = FishVisualGeometrySnapshot.decodeSegments(hSnap.pathBytes)
        assertNotNull(decoded)
        assertEquals(4 * 8, decoded!!.size)

        val vSnap = FishVisualGeometrySnapshot.capture(
            contour = validRectContour(0.35f, 0.1f, 0.65f, 0.9f),
            attemptId = "a2", imageId = "i2", sourceVersion = "v1",
            uprightWidthPx = 800, uprightHeightPx = 1200, exifOrientation = 6,
            roiLeft = 0.35f, roiTop = 0.1f, roiRight = 0.65f, roiBottom = 0.9f,
        )
        assertNotNull(vSnap)
        assertTrue(vSnap!!.isVerticalFish)
    }

    @Test
    fun snapshotRejectsOpenSeamHandleMarginZeroAreaAndTooManySegments() {
        val open = validRectContour(closed = false)
        assertNull(FishVisualGeometrySnapshot.capture(open, "a", "i", "v", 100, 100, 1, 0f, 0f, 1f, 1f))

        val badHandle = validRectContour(handleOffset = 0.30f)
        assertNull(FishVisualGeometrySnapshot.capture(badHandle, "a", "i", "v", 100, 100, 1, 0f, 0f, 1f, 1f))

        val zeroArea = validRectContour(0.5f, 0.5f, 0.5f, 0.5f)
        assertNull(FishVisualGeometrySnapshot.capture(zeroArea, "a", "i", "v", 100, 100, 1, 0f, 0f, 1f, 1f))

        val nanSeg = FishSubjectContourSegment(Float.NaN, 0.2f, 0.8f, 0.2f, 0.3f, 0.2f, 0.7f, 0.2f, true, false)
        val nanContour = validRectContour().copy(segments = listOf(nanSeg))
        assertNull(FishVisualGeometrySnapshot.capture(nanContour, "a", "i", "v", 100, 100, 1, 0f, 0f, 1f, 1f))

        val tooMany = validRectContour().copy(
            segments = List(FishVisualGeometrySnapshot.MAX_SEGMENTS + 1) {
                FishSubjectContourSegment(0.2f, 0.2f, 0.2f, 0.2f, 0.2f, 0.2f, 0.2f, 0.2f, it == 0, it == FishVisualGeometrySnapshot.MAX_SEGMENTS)
            },
        )
        assertNull(FishVisualGeometrySnapshot.capture(tooMany, "a", "i", "v", 100, 100, 1, 0f, 0f, 1f, 1f))
    }

    // ---- FishFilmDecisionEngine ----------------------------------------------------------------

    @Test
    fun decisionEngineCoversAllElevenRejectReasonsAndValidModes() {
        val src = "s".repeat(64)
        fun eval(
            rec: CatchVisualGeometryRecord? = validRecord(),
            expectedOwner: String = "auth:u1",
            expectedRecord: String = "rec-1",
            expectedSha: String? = src,
            pathValid: Boolean = true,
            bExists: Boolean = true,
            reduceMotion: Boolean = false,
        ) = FishFilmDecisionEngine.decide(
            expectedOwner, expectedRecord, expectedSha, rec, pathValid, bExists, reduceMotion,
        )

        assertEquals(FishFilmDecision.HOME_AND_FLIP to FishFilmRejectReason.NONE, eval())
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.REDUCE_MOTION, eval(reduceMotion = true))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.NO_RECORD, eval(rec = null))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.NOT_READY, eval(rec = validRecord(committed = false)))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.BAD_PATH, eval(pathValid = false))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.PASS1_MISSING, eval(rec = validRecord(pass1Valid = false)))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.PASS2_MISSING, eval(rec = validRecord(pass2Valid = false)))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.ZERO_ALPHA, eval(rec = validRecord(pass1EarlyAlpha = 0f)))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.SOURCE_CHANGED, eval(expectedSha = "x".repeat(64)))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.ATTEMPT_MISMATCH, eval(expectedOwner = "auth:other"))
        assertEquals(FishFilmDecision.OFF to FishFilmRejectReason.ATTEMPT_MISMATCH, eval(rec = validRecord(attemptId = "")))
        assertEquals(FishFilmDecision.HOME_ONLY to FishFilmRejectReason.B_POSE_MISSING, eval(rec = validRecord(standaloneOk = false)))
        assertEquals(FishFilmDecision.HOME_ONLY to FishFilmRejectReason.B_POSE_MISSING, eval(bExists = false))
        assertEquals(FishFilmDecision.HOME_ONLY to FishFilmRejectReason.SCENE_MISMATCH, eval(rec = validRecord(sceneId = null)))
    }

    // ---- FishFilmMotion & FishFilmRenderer.poolCenter ------------------------------------------

    @Test
    fun motionDragMatchesFrozenContractAndSymmetry() {
        val zero = FishFilmMotion.drag(0f)
        assertEquals(0f, zero.gain, 1e-6f)
        val nan = FishFilmMotion.drag(Float.NaN)
        assertEquals(0f, nan.gain, 1e-6f)

        val d20Pos = FishFilmMotion.drag(0.20f)
        val d20Neg = FishFilmMotion.drag(-0.20f)
        assertEquals(0, d20Pos.relativePage)
        assertEquals(-1, d20Pos.direction)
        assertEquals(1, d20Neg.direction)
        assertEquals(d20Pos.gain, d20Neg.gain, 1e-5f)
        assertTrue(d20Pos.gain > 0.75f && d20Pos.gain <= 0.83f)

        val swap = FishFilmMotion.drag(0.39f)
        assertEquals(1, swap.relativePage)
        assertEquals(1, swap.direction)

        val high = FishFilmMotion.drag(0.88f)
        assertEquals(1, high.relativePage)
        assertEquals(1f, high.gain, 1e-5f)
    }

    @Test
    fun motionTailGlassSettleAndFlipEndpointsMatchContract() {
        val t0 = FishFilmMotion.tail(0f, 1)
        val tEnd = FishFilmMotion.tail(FishFilmMotion.TAIL_DURATION_MS.toFloat(), 1)
        assertEquals(1f, t0.gain, 1e-5f)
        assertEquals(0f, tEnd.gain, 1e-5f)

        assertEquals(0f, FishFilmMotion.glassEdgeReflect(0f), 1e-6f)
        assertEquals(0.86f, FishFilmMotion.glassEdgeReflect(0.5f), 1e-4f)
        assertEquals(0f, FishFilmMotion.glassEdgeReflect(1f), 1e-6f)

        assertEquals(FishFilmMotion.SETTLE_SHORT_MS, FishFilmMotion.settleDurationMs(0.84f))
        assertEquals(FishFilmMotion.SETTLE_LONG_MS, FishFilmMotion.settleDurationMs(0.85f))

        val pStart = FishFilmMotion.flipFromLocalT(0f)
        val pMid = FishFilmMotion.flipFromLocalT(FishFilmMotion.FLIP_SIDE_SWITCH_LOCAL_T)
        val pEnd = FishFilmMotion.flipFromLocalT(FishFilmMotion.FLIP_LOCAL_MS)
        assertFalse(pStart.showBLabel)
        assertTrue(pMid.showBLabel)
        assertTrue(pEnd.showBLabel)
        assertEquals(1f, pStart.oldRoomAlpha, 1e-5f)
        assertEquals(0f, pEnd.oldRoomAlpha, 1e-5f)
        assertEquals(0f, pStart.lift, 1e-5f)
        assertEquals(0f, pEnd.lift, 1e-5f)

        val fwd = FishFilmMotion.flip(220f, reverse = false)
        val rev = FishFilmMotion.flip(FishFilmMotion.FLIP_WALL_MS - 220f, reverse = true)
        assertTrue(abs(fwd.localT - rev.localT) < 1e-3f)
        assertTrue(abs(fwd.wingAngleYDeg - rev.wingAngleYDeg) < 1e-3f)
    }

    @Test
    fun poolCenterDiffersForHorizontalAndVerticalFish() {
        val h = FishFilmRenderer.poolCenter(500f, 400f, 1000f, isVertical = false, phase = 0.98f, direction = 1)
        val v = FishFilmRenderer.poolCenter(500f, 400f, 1000f, isVertical = true, phase = 0.98f, direction = 1)
        assertTrue("Horizontal pool should sweep primarily in X", abs(h.first - 500f) > abs(h.second - 400f))
        assertTrue("Vertical pool should sweep primarily in Y", abs(v.second - 400f) > abs(v.first - 500f))
    }

    @Test fun homeGoldBindsBothEligibleDecisionsToExactDecodedMediaOrSameFlight() {
        val sha="a".repeat(64)
        val page=GoldPage("auth:u1","rec-1","cli-1","remote-image",301)
        for(standalone in listOf(false,true)) {
            val record=validRecord(sourceSha=sha,standaloneOk=standalone)
            val (decision,reason)=FishFilmDecisionEngine.decide(
                page.owner,page.record,sha,record,true,true,false)
            val verification=FishFilmVerification(decision,reason,record,byteArrayOf(1))
            assertTrue(goldBound(page,verification,sha,null,false))
            assertFalse(goldBound(page,verification,null,null,false))
            assertFalse(goldBound(page,verification,"b".repeat(64),null,false))
            assertFalse(goldBound(page.copy(owner="guest"),verification,sha,null,false))
            assertFalse(goldBound(page.copy(client="different"),verification,sha,null,false))
            assertFalse(goldBound(page,verification,sha,null,true))
            assertFalse(goldBound(page,verification.copy(pathBytes=byteArrayOf()),sha,null,false))
            assertFalse(goldBound(page,verification.copy(decision=FishFilmDecision.OFF),sha,null,false))
            val flight=SaveDestinationKey("flight",page.owner,page.record,page.version,true,record.attemptId,page.client)
            assertTrue(goldBound(page,verification,null,flight,false))
            assertFalse(goldBound(page,verification,null,flight.copy(attempt="other"),false))
        }
    }
}
