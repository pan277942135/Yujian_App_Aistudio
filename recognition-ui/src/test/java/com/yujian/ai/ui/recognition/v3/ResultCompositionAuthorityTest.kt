package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import androidx.exifinterface.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/** R25.2-01/03: Result is the single photo-composition authority; recognition is full-bleed. */
class ResultCompositionAuthorityTest {
    private fun request(
        width: Float,
        height: Float,
        stage: PhotoDisplayStage,
        maxHeight: Float,
    ) = PhotoDisplayRequest(
        photoIdentity = "photo-r252",
        photoVersion = 3L,
        uprightWidthPx = 3000,
        uprightHeightPx = 4000,
        exifOrientation = ExifInterface.ORIENTATION_NORMAL,
        stage = stage,
        availableWidthPx = width,
        maxAvailableHeightPx = maxHeight,
        minHeroHeightPx = 400f,
        protectedSubject = ProtectedSubjectGeometry(
            normalizedEnvelope = Rect(0.12f, 0.08f, 0.88f, 0.86f),
            source = ProtectedEnvelopeSource.REAL_MASK,
        ),
    )

    @Test
    fun detailRebuildsExactResultNormalizedCropAndAspectWithoutReselecting() {
        val resultRequest = request(1080f, 2400f, PhotoDisplayStage.RESULT_A, 1200f)
        val result = PhotoDisplayPlanner.solve(resultRequest)
        assertNotNull(result)
        val canonical = result!!.canonicalComposition()
        val detail = PhotoDisplayPlanner.solveCanonical(
            resultRequest.copy(stage = PhotoDisplayStage.DETAIL_A, maxAvailableHeightPx = 1700f),
            canonical,
        )
        assertNotNull(detail)
        detail!!
        assertEquals(result.planId, detail.planId)
        assertEquals(result.heroRect.height, detail.heroRect.height, 0.01f)
        assertEquals(canonical.cropNorm, detail.canonicalComposition().cropNorm)
        assertEquals(result.heroRect.width / result.heroRect.height, detail.heroRect.width / detail.heroRect.height, 0.0001f)
    }

    @Test
    fun narrowerDetailWidthScalesSameCropProportionally() {
        val result = PhotoDisplayPlanner.solve(request(1080f, 2400f, PhotoDisplayStage.RESULT_A, 1200f))!!
        val detail = PhotoDisplayPlanner.solveCanonical(
            request(720f, 1500f, PhotoDisplayStage.DETAIL_A, 900f),
            result.canonicalComposition(),
        )!!
        assertEquals(720f, detail.heroRect.width, 0.01f)
        assertEquals(result.heroRect.height * 720f / 1080f, detail.heroRect.height, 0.1f)
        assertEquals(result.canonicalComposition().cropNorm, detail.canonicalComposition().cropNorm)
        assertEquals(result.sourceCropRect.width, detail.sourceCropRect.width, 0.1f)
        assertEquals(result.sourceCropRect.left, detail.sourceCropRect.left, 0.1f)
    }

    @Test
    fun recognitionPreserveFitsCompletePhotoInsideProtectionArea() {
        val viewport = ScanViewport(1080f, 2400f)
        val area = viewport.protection
        for ((w, h) in listOf(4000 to 3000, 3000 to 4000, 4000 to 1000, 1080 to 3600)) {
            val plane = ScanProjection.preserve(viewport, w, h)
            org.junit.Assert.assertTrue(plane.photo.left >= area.left - 0.01f)
            org.junit.Assert.assertTrue(plane.photo.right <= area.right + 0.01f)
            org.junit.Assert.assertTrue(plane.photo.top >= area.top - 0.01f)
            org.junit.Assert.assertTrue(plane.photo.bottom <= plane.fadeEnd - 36f * viewport.height / 935f + 0.05f)
            assertEquals(w.toFloat() / h.toFloat(), plane.photo.width / plane.photo.height, 0.001f)
        }
    }
}