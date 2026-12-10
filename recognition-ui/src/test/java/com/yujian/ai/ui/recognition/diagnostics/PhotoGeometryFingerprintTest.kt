package com.yujian.ai.ui.recognition.diagnostics

import com.yujian.ai.ui.identify.NormalizedSourceRect
import com.yujian.ai.ui.identify.RecognitionContentScaleMode
import com.yujian.ai.ui.identify.RecognitionImageTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Photo geometry fingerprint is a single folded Long, so Evidence alone cannot tell a real
 * layout change from two different hosts (Processing vs Result Hero) publishing their own numbers
 * into one attempt. These tests pin the decomposition that makes the distinction machine-checkable.
 */
class PhotoGeometryFingerprintTest {

    private fun transform(
        viewportWidth: Float = 1080f,
        viewportHeight: Float = 2400f,
        scale: Float = 0.25f,
        translationX: Float = 40f,
        translationY: Float = 180f,
        drawnWidth: Float = 864f,
        drawnHeight: Float = 1152f,
    ) = RecognitionImageTransform(
        sourceWidthPx = 3456,
        sourceHeightPx = 4608,
        viewportWidthPx = viewportWidth,
        viewportHeightPx = viewportHeight,
        contentScaleMode = RecognitionContentScaleMode.FIT,
        scale = scale,
        translationX = translationX,
        translationY = translationY,
        drawnWidth = drawnWidth,
        drawnHeight = drawnHeight,
        visibleSourceRect = NormalizedSourceRect(0f, 0f, 1f, 1f),
    )

    @Test
    fun identicalTransformsReportNoChangedFields() {
        val first = PhotoGeometryFingerprint.ofProcessing(1234L, transform())
        val second = PhotoGeometryFingerprint.ofProcessing(1234L, transform())
        assertTrue(PhotoGeometryFingerprint.changedFields(first, second).isEmpty())
    }

    @Test
    fun subQuantizationJitterIsNotAChange() {
        val stable = PhotoGeometryFingerprint.ofProcessing(1L, transform(translationX = 40f))
        val jittered = PhotoGeometryFingerprint.ofProcessing(2L, transform(translationX = 40.2f))
        assertTrue(PhotoGeometryFingerprint.changedFields(stable, jittered).isEmpty())
    }

    @Test
    fun viewportResizeIsReportedAsViewportSizeChange() {
        // A width-only change keeps the right edge below the viewport, so CONTENT_RIGHT is stable
        // and only the viewport itself moves. This is the assertion that proves the fields are
        // compared independently instead of one combined hash.
        val before = PhotoGeometryFingerprint.ofProcessing(1L, transform(viewportWidth = 1080f))
        val after = PhotoGeometryFingerprint.ofProcessing(2L, transform(viewportWidth = 1220f))
        assertEquals(listOf("VIEWPORT_SIZE"), PhotoGeometryFingerprint.changedFields(before, after))
    }

    @Test
    fun translationShiftIsReportedFieldByField() {
        // Shifting translation also moves the clamped content rectangle, so all four content edges
        // on the shifted axes move together. Anything less would mean a silently dropped field.
        val before = PhotoGeometryFingerprint.ofProcessing(1L, transform(translationX = 40f, translationY = 180f))
        val after = PhotoGeometryFingerprint.ofProcessing(2L, transform(translationX = 96f, translationY = 240f))
        assertEquals(
            listOf("TRANSLATION_X", "TRANSLATION_Y", "CONTENT_LEFT", "CONTENT_TOP", "CONTENT_RIGHT", "CONTENT_BOTTOM"),
            PhotoGeometryFingerprint.changedFields(before, after),
        )
    }

    @Test
    fun processingAndResultFingerprintsStayInSeparateNamespaces() {
        val processing = PhotoGeometryFingerprint.ofProcessing(11L, transform())
        val result = PhotoGeometryFingerprint.ofResult(22L, transform())
        assertEquals(PhotoGeometryFingerprint.PROCESSING_NAMESPACE, processing.namespace)
        assertEquals(PhotoGeometryFingerprint.RESULT_NAMESPACE, result.namespace)
        assertNotEquals(processing.namespace, result.namespace)
        // Same layout measured by two hosts must not claim a geometry regression.
        assertTrue(PhotoGeometryFingerprint.changedFields(processing, result).isEmpty())
    }

    @Test
    fun payloadCarriesEveryDecomposedField() {
        val payload = PhotoGeometryFingerprint.ofProcessing(7L, transform()).toPayload()
        assertEquals(
            setOf(
                "version", "namespace", "source", "viewport", "scaleMilli",
                "translation", "drawn", "contentRect",
            ),
            payload.keys,
        )
        assertFalse(payload.containsKey("maskSha256"))
    }
}
