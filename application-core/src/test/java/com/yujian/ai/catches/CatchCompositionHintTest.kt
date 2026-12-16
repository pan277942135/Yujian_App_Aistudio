package com.yujian.ai.catches

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KF00 V2.0 composition-metadata contract.
 *
 * These cases pin the rules that make the Home smart crop honest: only real detector geometry is
 * accepted, ambiguity is surfaced instead of guessed, and no confidence from a classifier can
 * masquerade as subject-location confidence.
 */
class CatchCompositionHintTest {

    private fun detector(box: JSONObject, confidence: Double) =
        JSONObject().put("confidence", confidence).put("box", box)

    private fun box(x1: Double, y1: Double, x2: Double, y2: Double) = JSONObject()
        .put("x1", x1).put("y1", y1).put("x2", x2).put("y2", y2)

    @Test
    fun readsTheDetectorPayloadTheSavePathAlreadyProduces() {
        val hint = CatchCompositionHintParser.fromDetectorResult(detector(box(0.2, 0.3, 0.8, 0.9), 0.87))
        assertNotNull(hint)
        requireNotNull(hint)
        assertEquals(0.2f, hint.left, 1e-5f)
        assertEquals(0.9f, hint.bottom, 1e-5f)
        assertEquals(0.87f, hint.confidence, 1e-5f)
        assertEquals(CatchCompositionHint.COORDINATE_SPACE_DISPLAY, hint.coordinateSpace)
        assertFalse(hint.ambiguous)
        assertTrue(hint.isValid)
    }

    @Test
    fun missingOrEmptyDetectorPayloadYieldsNullInsteadOfAFabricatedBox() {
        assertNull(CatchCompositionHintParser.fromDetectorResult(null))
        assertNull(CatchCompositionHintParser.fromDetectorResult(JSONObject()))
        assertNull(CatchCompositionHintParser.fromDetectorResult(JSONObject().put("confidence", 0.9)))
    }

    @Test
    fun outOfRangeOrInvertedBoxesAreRejected() {
        assertNull(CatchCompositionHintParser.fromDetectorResult(detector(box(0.8, 0.3, 0.2, 0.9), 0.9)))
        assertNull(CatchCompositionHintParser.fromDetectorResult(detector(box(-0.1, 0.3, 0.2, 0.9), 0.9)))
        assertNull(CatchCompositionHintParser.fromDetectorResult(detector(box(0.2, 0.3, 1.2, 0.9), 0.9)))
        assertNull(CatchCompositionHintParser.fromDetectorResult(detector(box(0.2, 0.3, 0.2, 0.9), 0.9)))
    }

    @Test
    fun multipleDetectionsAreMarkedAmbiguousAndNeverSilentlyPicked() {
        val detections = org.json.JSONArray()
            .put(detector(box(0.1, 0.1, 0.4, 0.5), 0.72))
            .put(detector(box(0.5, 0.3, 0.9, 0.8), 0.93))
        val hint = CatchCompositionHintParser.fromDetectorResult(JSONObject().put("detections", detections))
        assertNotNull(hint)
        requireNotNull(hint)
        assertTrue("multiple subjects must be reported as ambiguous", hint.ambiguous)
        assertEquals(0.93f, hint.confidence, 1e-5f)
    }

    @Test
    fun jsonRoundTripKeepsEveryFieldThatAffectsTheCrop() {
        val original = CatchCompositionHint(
            left = 0.11f, top = 0.22f, right = 0.66f, bottom = 0.77f,
            confidence = 0.81f, ambiguous = true,
            coordinateSpace = CatchCompositionHint.COORDINATE_SPACE_EXIF,
            exifOrientation = 6,
        )
        val restored = CatchCompositionHint.fromJson(JSONObject(original.toJson().toString()))
        assertEquals(original, restored)
    }

    @Test
    fun backendPayloadIsAcceptedOnlyThroughDocumentedFields() {
        // The detection confidence lives inside the box payload. A catch-level classification
        // confidence must never be reused as subject-location confidence.
        val payload = JSONObject().put("id", "catch-1")
            .put(
                "fish_bbox",
                box(0.2, 0.2, 0.7, 0.6).put("confidence", 0.8),
            )
            .put("confidence", 0.99)
            .put("diagnostics", JSONObject().put("box", box(0.9, 0.9, 0.95, 0.95)).put("confidence", 0.9))
        val hint = CatchCompositionHintParser.fromCatchPayload(payload)
        assertNotNull(hint)
        requireNotNull(hint)
        assertEquals(0.2f, hint.left, 1e-5f)
        assertEquals(0.7f, hint.right, 1e-5f)
    }

    @Test
    fun aBoxWithoutItsOwnDetectionConfidenceIsNotPromotedFromTheCatchConfidence() {
        val payload = JSONObject().put("id", "catch-2")
            .put("fish_bbox", box(0.2, 0.2, 0.7, 0.6))
            .put("confidence", 0.99)
        assertNull(CatchCompositionHintParser.fromCatchPayload(payload))
    }

    @Test
    fun aPayloadWithoutAnyDocumentedGeometryStaysNull() {
        assertNull(CatchCompositionHintParser.fromCatchPayload(JSONObject().put("id", "catch-1")))
        assertNull(CatchCompositionHintParser.fromCatchPayload(null))
    }

    @Test
    fun presentationConfidenceFloorIsAFrozenContract() {
        assertEquals(0.65f, CatchCompositionHint.DISPLAY_CONFIDENCE_FLOOR, 1e-6f)
    }
}