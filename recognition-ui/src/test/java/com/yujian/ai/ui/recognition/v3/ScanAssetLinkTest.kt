package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ai.subject.MaskGridToPhotoTransform
import com.yujian.ai.ai.subject.PixelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.security.MessageDigest

class ScanAssetLinkTest {
    private val data = "encoded bytes".toByteArray()
    private val roi = PixelBox(0, 0, 60, 80)
    private val key = ScanOwner("session", "current", "upright", "a".repeat(64), 2)
    private val contour = FishSubjectContourGeometry(
        6, 8, "v1", 10, true, "RETURNED_TO_START", "b".repeat(64), "c".repeat(64), emptyList(),
    )
    private val meta = MaskGeometryMetadata(
        key.session, key.attempt, key.image, key.sha, 60, 80, roi, 8, 6, 8, 0, 0, 0, 0, 6, 8,
        MaskGridToPhotoTransform.forRoi(roi, 6, 8), "edge", .5f, "v1", "d".repeat(64),
        maskSha256 = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) },
        canonicalMaskContentSha256 = contour.canonicalMaskContentSha256,
        contourContentSha256 = contour.contourContentSha256,
    )

    // This test covers only the ownership and digest preflight. No image is decoded or rendered.
    @Test fun distinguishesFirstBrokenLinkBeforeTheBitmapFactory() {
        fun issue(m: MaskGeometryMetadata?, bytes: ByteArray? = data) =
            ScanAssetLink.firstFailure(m, bytes, key, 60, 80, contour)
        assertNull(issue(meta))
        assertEquals("METADATA", issue(null, null))
        assertEquals("PNG_BYTES", issue(meta.copy(sessionId = "other"), null))
        assertEquals("SESSION", issue(meta.copy(sessionId = "other", attemptId = "old")))
        assertEquals("ATTEMPT", issue(meta.copy(attemptId = "old")))
        assertEquals("IMAGE", issue(meta.copy(imageId = "other")))
        assertEquals("PHOTO_SHA", issue(meta.copy(photoSha256 = "f".repeat(64))))
        assertEquals("WIDTH", issue(meta.copy(canonicalWidth = 59)))
        assertEquals("HEIGHT", issue(meta.copy(canonicalHeight = 81)))
        assertEquals("GRID_WIDTH", issue(meta.copy(maskGridWidth = 7)))
        assertEquals("GRID_HEIGHT", issue(meta.copy(maskGridHeight = 9)))
        assertEquals("CONTOUR_SHA", issue(meta.copy(contourContentSha256 = meta.maskSha256)))
        assertEquals("BINARY_SHA", issue(meta.copy(canonicalMaskContentSha256 = meta.maskSha256)))
        assertEquals("PNG_SHA", issue(meta, data.reversedArray()))
        assertEquals("ROI", issue(meta.copy(roiPx = roi.copy(x1 = 1))))
        assertEquals("CONTOUR_VERSION", issue(meta.copy(contourVersion = "previous")))
        assertEquals("TRANSFORM", issue(meta.copy(
            modelToPhotoTransform = meta.modelToPhotoTransform.copy(translateY = 1f),
        )))
    }
}
