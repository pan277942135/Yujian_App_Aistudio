package com.yujian.ai.ai.subject

import android.graphics.Matrix
import android.graphics.Rect
import com.yujian.ai.recognition.domain.PhotoIdentity
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.subject.segmentation.SegmentationPhaseTimings
import com.yujian.ai.ai.subject.segmentation.SegmentationPoint

enum class FishSubjectQuality { GOOD, WARNING, INVALID }

data class FishSubjectResult(
    val status: SubjectStatus,
    val bitmapPath: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val exceptionClass: String? = null,
    val mlKitErrorCode: Int? = null,
    val rootCause: String? = null,
    /** ONNX input/output names, dtypes and shapes when runtime validation fails. */
    val tensorMetadata: String? = null,
    val processingMs: Long = 0L,
    val roiWidth: Int = 0,
    val roiHeight: Int = 0,
    /** Foreground pixel count from the selected binary LCC mask. */
    val maskSize: Int = 0,
    /** Number of pixels in the emitted ROI image. */
    val expectedMaskSize: Int = 0,
    val maskAreaRatio: Float = 0f,
    val quality: FishSubjectQuality? = null,
    /** Mean probability of the actual Float32 foreground pixels, when available. */
    val foregroundMeanProbability: Float? = null,
    val contourRawPointCount: Int = 0,
    val contourTerminationReason: String = BoundaryTerminationReason.INVALID_INPUT.name,
    /** SHA-256 of the actual transparent PNG emitted for this attempt. */
    val maskSha256: String = "",
    /** Immutable one-time PNG encoding used by UI verification and asynchronous Evidence writes. */
    val maskPngBytes: ImmutableMaskBytes? = null,
    /** Immutable largest-component bytes from the same real Float32 Mask as the trusted contour. */
    val immutableBinaryMask: ImmutableMaskBytes? = null,
    /** Immutable contour already derived from this attempt's validated MagicTouch mask. */
    val trustedContourGeometry: FishSubjectContourGeometry? = null,
    /** Runtime generation that produced this real mask. */
    val runtimeGeneration: Long = 0L,
    /** Actual inference geometry, never reconstructed from a later detector BBox. */
    val geometry: MaskGeometryMetadata? = null,
    /** Real production inference and mask evidence; null for terminal failures before inference. */
    val productionEvidence: SubjectSegmentationEvidence? = null,
)

/** Defensive immutable byte ownership for Mask data that crosses UI/background boundaries. */
class ImmutableMaskBytes(bytes: ByteArray) {
    private val content = bytes.copyOf()
    val size: Int get() = content.size
    fun copyToByteArray(): ByteArray = content.copyOf()
}

data class SubjectSegmentationEvidence(
    val selectedEngine: String = "MAGIC_TOUCH_V2",
    val modelSha256: String,
    val detectorBbox: NormalizedFishBox,
    val detectorConfidence: Float,
    val promptSource: String,
    val promptPoints: List<SegmentationPoint>,
    val coordinateSpace: String,
    val inputWidth: Int,
    val inputHeight: Int,
    val maskGridWidth: Int,
    val maskGridHeight: Int,
    val floatMaskSha256: String,
    val threshold: Float,
    val maskCoverage: Float,
    val maskMajorSpan: Float,
    val postProcessingMs: Long = 0L,
    val qualityGateMs: Long = 0L,
    val inferenceCompletedAtUptimeMs: Long = 0L,
    val runtimeInstancesCreated: Int = 0,
    val runtimeInstancesReleased: Int = 0,
    val internalBitmapsCreated: Int = 0,
    val internalBitmapsReleased: Int = 0,
    val inputMpImagesCreated: Int = 0,
    val inputMpImagesReleased: Int = 0,
    val maskMpImagesCreated: Int = 0,
    val maskMpImagesReleased: Int = 0,
    val maskBuffersCreated: Int = 0,
    val maskBuffersReleased: Int = 0,
    val activeNativeCalls: Int = 0,
    val timings: SegmentationPhaseTimings,
    /** SHA-256 of normalized binary largest-component bytes, distinct from the PNG file SHA. */
    val canonicalMaskContentSha256: String = "",
    /** SHA-256 of the normalized, simplified contour segments. */
    val contourContentSha256: String = "",
    val runtimeGeneration: Long = 0L,
)

data class FishSubjectContourSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val control1X: Float,
    val control1Y: Float,
    val control2X: Float,
    val control2Y: Float,
    val beginsContour: Boolean,
    val closesContour: Boolean,
)

data class FishSubjectContourGeometry(
    val maskGridWidth: Int,
    val maskGridHeight: Int,
    val contourAlgorithmVersion: String,
    val rawPointCount: Int,
    val contourClosed: Boolean,
    val terminationReason: String,
    val canonicalMaskContentSha256: String,
    val contourContentSha256: String,
    val segments: List<FishSubjectContourSegment>,
) {
    fun isComplete(): Boolean = maskGridWidth > 1 && maskGridHeight > 1 &&
        contourAlgorithmVersion.isNotBlank() && rawPointCount >= 3 && contourClosed &&
        terminationReason == BoundaryTerminationReason.RETURNED_TO_START.name &&
        canonicalMaskContentSha256.matches(SHA256_PATTERN) && contourContentSha256.matches(SHA256_PATTERN) &&
        segments.size >= 3 && segments.first().beginsContour && segments.last().closesContour &&
        segments.drop(1).none { it.beginsContour } && segments.dropLast(1).none { it.closesContour } &&
        segments.all { segment ->
            listOf(
                segment.startX, segment.startY, segment.endX, segment.endY,
                segment.control1X, segment.control1Y, segment.control2X, segment.control2Y,
            ).all { it.isFinite() && it in 0f..1f }
        }

    companion object {
        private val SHA256_PATTERN = Regex("(?i)^[a-f0-9]{64}$")
    }
}

data class MaskGeometryMetadata(
    val sessionId: String,
    val attemptId: String,
    val imageId: String,
    val photoSha256: String,
    val canonicalWidth: Int,
    val canonicalHeight: Int,
    val roiPx: Rect,
    val modelInputSize: Int,
    val resizedWidth: Int,
    val resizedHeight: Int,
    val padLeft: Int,
    val padTop: Int,
    val padRight: Int,
    val padBottom: Int,
    val maskGridWidth: Int,
    val maskGridHeight: Int,
    /** Maps the model decoder grid to the EXIF-normalized bitmap's pixels. */
    val modelToPhotoTransform: Matrix,
    val pixelCenterConvention: String,
    val threshold: Float,
    val contourVersion: String,
    val modelSha256: String,
    /** SHA-256 of the emitted transparent PNG after mask cleanup. */
    val maskSha256: String = "",
    val photoIdentity: PhotoIdentity? = null,
    /** SHA-256 of canonical binary mask content; maskSha256 stays the PNG file hash. */
    val canonicalMaskContentSha256: String = "",
    val contourContentSha256: String = "",
    val runtimeGeneration: Long = 0L,
) {
    fun matches(session: String, attempt: String, image: String, sha: String, width: Int, height: Int): Boolean =
        sessionId == session && attemptId == attempt && imageId == image &&
            photoSha256 == sha && canonicalWidth == width && canonicalHeight == height &&
            (photoIdentity == null || photoIdentity.photoId == image) &&
            (photoIdentity == null || photoIdentity.canonicalPixelSha256 == sha) &&
            (photoIdentity == null || (photoIdentity.width == width && photoIdentity.height == height)) &&
            roiPx.left >= 0 && roiPx.top >= 0 && roiPx.right <= width && roiPx.bottom <= height &&
            roiPx.width() > 0 && roiPx.height() > 0

    fun normalizedRoi(): com.yujian.ai.ai.NormalizedFishBox = com.yujian.ai.ai.NormalizedFishBox(
        roiPx.left.toFloat() / canonicalWidth,
        roiPx.top.toFloat() / canonicalHeight,
        roiPx.right.toFloat() / canonicalWidth,
        roiPx.bottom.toFloat() / canonicalHeight,
    )
}
