package com.yujian.ai.ui.recognition.v3

import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ai.subject.MaskGridToPhotoTransform
import com.yujian.ai.ai.subject.PixelBox
import java.security.MessageDigest

/** Preflight provenance before touching the decoder. Never log the mismatched identities. */
internal object ScanAssetLink {
    fun firstFailure(
        meta: MaskGeometryMetadata?,
        png: ByteArray?,
        owner: ScanOwner,
        width: Int,
        height: Int,
        contour: FishSubjectContourGeometry,
    ): String? = when {
        meta == null -> "METADATA"
        png == null -> "PNG_BYTES"
        meta.sessionId != owner.session -> "SESSION"
        meta.attemptId != owner.attempt -> "ATTEMPT"
        meta.imageId != owner.image -> "IMAGE"
        meta.photoSha256 != owner.sha -> "PHOTO_SHA"
        meta.canonicalWidth != width -> "WIDTH"
        meta.canonicalHeight != height -> "HEIGHT"
        meta.maskGridWidth != contour.maskGridWidth -> "GRID_WIDTH"
        meta.maskGridHeight != contour.maskGridHeight -> "GRID_HEIGHT"
        meta.contourContentSha256 != contour.contourContentSha256 -> "CONTOUR_SHA"
        meta.canonicalMaskContentSha256 != contour.canonicalMaskContentSha256 -> "BINARY_SHA"
        sha256(png) != meta.maskSha256 -> "PNG_SHA"
        meta.roiPx != PixelBox(0, 0, width, height) -> "ROI"
        meta.contourVersion != contour.contourAlgorithmVersion -> "CONTOUR_VERSION"
        width < 2 || height < 2 || meta.maskGridWidth < 2 || meta.maskGridHeight < 2 -> "DIMENSIONS"
        meta.modelToPhotoTransform != MaskGridToPhotoTransform.forRoi(
            meta.roiPx, meta.maskGridWidth, meta.maskGridHeight,
        ) -> "TRANSFORM"
        meta.photoIdentity != null && meta.photoIdentity?.photoContentVersion != owner.version -> "VERSION"
        !meta.matches(owner.session, owner.attempt, owner.image, owner.sha, width, height) -> "IDENTITY"
        else -> null
    }

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
