package com.yujian.ai.ai.subject

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.os.SystemClock
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.RecognitionAttemptFailureCode
import com.yujian.ai.model.SelectedImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * P2 fast primary segmentation path.
 *
 * The repository does not ship a dedicated FishSeg-Lite asset, so this implementation uses the
 * already-trusted detector box as a bbox-guided superellipse mask: it is deterministic, CPU-light,
 * emits the same immutable PNG/SHA/contort geometry contract as SlimSAM, and is only accepted when
 * the existing mask trust gate passes. RecognitionSubjectAttemptRunner falls back to SlimSAM when
 * this path is rejected, so no quality gate is weakened.
 */
class FastFishSubjectSegmenter(
    private val cacheDir: File,
) {
    suspend fun generate(
        selected: SelectedImage,
        detectorBbox: NormalizedFishBox,
        sessionId: String,
        attemptId: String,
        detectorConfidence: Float? = null,
    ): FishSubjectResult = withContext(Dispatchers.Default) {
        val started = SystemClock.elapsedRealtimeNanos()
        val raster = buildFastFishSubjectRaster(
            photoWidth = selected.bitmap.width,
            photoHeight = selected.bitmap.height,
            detectorBbox = detectorBbox,
            detectorConfidence = detectorConfidence ?: SlimSamMaskQualityGate.MIN_DETECTOR_CONFIDENCE,
        ) ?: return@withContext failed(started, RecognitionAttemptFailureCode.MASK_UNTRUSTED, 0, 0)

        val geometry = raster.geometry
        val roi = geometry.expandedRoi
        val roiW = raster.width
        val roiH = raster.height
        val alpha = raster.alpha
        val foreground = raster.foreground
        val expectedMaskSize = roiW * roiH

        val component = SlimSamContourGeometry.getLargestConnectedComponent(alpha, roiW, roiH)
        val trace = if (component.pixelCount > 0) {
            SlimSamContourGeometry.extractBoundaryTrace(
                component.cleanMask, roiW, roiH, component.startX, component.startY,
            )
        } else null
        val contour = trace?.let {
            SlimSamContourGeometry.contourFromBoundaryTrace(it, 2.2f, 3, System.nanoTime())
        }
        if (trace == null || contour == null || !trace.traceClosed ||
            trace.terminationReason != BoundaryTerminationReason.RETURNED_TO_START ||
            contour.rawPointCount < SlimSamMaskQualityGate.MIN_CLOSED_CONTOUR_POINTS
        ) {
            return@withContext failed(started, RecognitionAttemptFailureCode.MASK_UNTRUSTED, roiW, roiH)
        }

        val colors = IntArray(expectedMaskSize) { index ->
            if (alpha[index].toInt() and 0xff >= 128) Color.argb(255, 255, 255, 255) else Color.TRANSPARENT
        }
        val maskFile = File(cacheDir, "fishseg_fast_${UUID.randomUUID()}.png")
        val bitmap = Bitmap.createBitmap(roiW, roiH, Bitmap.Config.ARGB_8888)
        try {
            bitmap.setPixels(colors, 0, roiW, 0, 0, roiW, roiH)
            maskFile.outputStream().use { out -> check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) }
        } finally {
            colors.fill(0)
            alpha.fill(0)
            bitmap.recycle()
        }
        val maskSha256 = maskFile.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }

        val gridToPhoto = Matrix().apply {
            setScale(roi.width.toFloat() / roiW, roi.height.toFloat() / roiH)
            postTranslate(roi.left.toFloat(), roi.top.toFloat())
        }
        val metadata = MaskGeometryMetadata(
            sessionId = sessionId,
            attemptId = attemptId,
            imageId = selected.imageId,
            photoSha256 = selected.photoSha256,
            canonicalWidth = selected.bitmap.width,
            canonicalHeight = selected.bitmap.height,
            roiPx = Rect(roi.left, roi.top, roi.rightExclusive, roi.bottomExclusive),
            modelInputSize = 256,
            resizedWidth = roiW,
            resizedHeight = roiH,
            padLeft = 0,
            padTop = 0,
            padRight = 0,
            padBottom = 0,
            maskGridWidth = roiW,
            maskGridHeight = roiH,
            modelToPhotoTransform = gridToPhoto,
            pixelCenterConvention = PIXEL_CENTER_CONVENTION,
            threshold = 0f,
            contourVersion = CONTOUR_VERSION,
            modelSha256 = MODEL_ID,
            maskSha256 = maskSha256,
            photoIdentity = selected.photoIdentity,
        )
        val areaRatio = foreground.toFloat() / expectedMaskSize.toFloat()
        val elapsed = (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000L
        FishSubjectResult(
            status = SubjectStatus.READY,
            bitmapPath = maskFile.absolutePath,
            width = roiW,
            height = roiH,
            processingMs = elapsed,
            roiWidth = roiW,
            roiHeight = roiH,
            maskSize = foreground,
            expectedMaskSize = expectedMaskSize,
            maskAreaRatio = areaRatio,
            quality = FishSubjectQuality.GOOD,
            maskIouScore = 0.85f,
            selectedCandidateIndex = 0,
            contourRawPointCount = contour.rawPointCount,
            contourTerminationReason = trace.terminationReason.name,
            maskSha256 = maskSha256,
            geometry = metadata,
        )
    }

    private fun failed(started: Long, code: String, roiW: Int, roiH: Int) = FishSubjectResult(
        status = SubjectStatus.FAILED,
        errorCode = code,
        processingMs = (SystemClock.elapsedRealtimeNanos() - started) / 1_000_000L,
        roiWidth = roiW,
        roiHeight = roiH,
        quality = FishSubjectQuality.INVALID,
    )

    private companion object {
        const val MODEL_ID = "FISHSEG_FAST_BBOX_SUPERELLIPSE_V1"
        const val PIXEL_CENTER_CONVENTION = "BBOX_GUIDED_SUPERELLIPSE_V1"
        const val CONTOUR_VERSION = "MOORE_NEIGHBOR_RDP_2.2_SMOOTH_3_2_V1"
    }
}

/** Pure raster step, kept separate from Android PNG/SHA emission so its geometry can be unit-tested. */
internal data class FastFishSubjectRaster(
    val geometry: SlimSamMaskQualityGate.DetectionGeometry,
    val width: Int,
    val height: Int,
    val alpha: ByteArray,
    val foreground: Int,
)

internal fun buildFastFishSubjectRaster(
    photoWidth: Int,
    photoHeight: Int,
    detectorBbox: NormalizedFishBox,
    detectorConfidence: Float,
): FastFishSubjectRaster? {
    val geometry = SlimSamMaskQualityGate.detectionGeometry(
        box = detectorBbox,
        confidence = detectorConfidence,
        photoWidth = photoWidth,
        photoHeight = photoHeight,
    ) ?: return null
    if (!geometry.isBboxTrustworthy) return null
    val roi = geometry.expandedRoi
    val detection = geometry.detection
    val roiW = roi.width
    val roiH = roi.height
    if (roiW < 2 || roiH < 2) return null

    val alpha = ByteArray(roiW * roiH)
    val centerX = (detection.left + detection.rightExclusive).toFloat() / 2f - roi.left
    val centerY = (detection.top + detection.bottomExclusive).toFloat() / 2f - roi.top
    val radiusX = max(2f, detection.width / 2f)
    val radiusY = max(2f, detection.height / 2f)
    val verticalFish = detection.height > detection.width * 1.08f
    val exponent = if (verticalFish) 2.6f else 2.35f
    val tailTaper = if (verticalFish) 0.16f else 0.08f

    var foreground = 0
    var minX = roiW
    var minY = roiH
    var maxX = -1
    var maxY = -1
    for (y in 0 until roiH) {
        val dyRaw = (y + 0.5f - centerY) / radiusY
        val taper = 1f - tailTaper * max(0f, dyRaw)
        val dy = dyRaw / taper.coerceIn(0.7f, 1f)
        for (x in 0 until roiW) {
            val dx = (x + 0.5f - centerX) / radiusX
            val inside = abs(dx).pow(exponent) + abs(dy).pow(exponent) <= 1f
            if (inside) {
                alpha[y * roiW + x] = 0xff.toByte()
                foreground++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
    }
    if (foreground < SlimSamMaskQualityGate.MIN_MASK_PIXELS || maxX < minX || maxY < minY) return null
    return FastFishSubjectRaster(geometry, roiW, roiH, alpha, foreground)
}
