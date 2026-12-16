package com.yujian.ai.magictouch.runtime

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.os.SystemClock
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ai.subject.BoundaryTerminationReason
import com.yujian.ai.ai.subject.FishContourGeometry
import com.yujian.ai.ai.subject.FishMaskQualityGate
import com.yujian.ai.ai.subject.FishSubjectQuality
import com.yujian.ai.ai.subject.FishSubjectResult
import com.yujian.ai.ai.subject.ImmutableMaskBytes
import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ai.subject.SubjectSegmentationEvidence
import com.yujian.ai.ai.subject.SubjectStatus
import com.yujian.ai.ai.subject.segmentation.SegmentationMaskBuffer
import com.yujian.ai.ai.subject.segmentation.SegmentationPhaseTimings
import com.yujian.ai.model.SelectedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest

/** Converts the real model Float32 foreground map into a closed alpha mask and source geometry. */
object MagicTouchMaskAdapter {
    fun adapt(
        mask: SegmentationMaskBuffer,
        image: SelectedImage,
        detectorBox: NormalizedFishBox,
        detectorConfidence: Float,
        sessionId: String,
        attemptId: String,
        promptSource: String,
        promptPoints: List<com.yujian.ai.ai.subject.segmentation.SegmentationPoint>,
        inputWidth: Int,
        inputHeight: Int,
        modelSha256: String,
        timings: SegmentationPhaseTimings,
        destination: File,
        runtimeGeneration: Long = 0L,
    ): FishSubjectResult {
        val startedNs = SystemClock.elapsedRealtimeNanos()
        val width = mask.width
        val height = mask.height
        val countLong = width.toLong() * height
        require(width > 1 && height > 1 && countLong <= Int.MAX_VALUE) { "MAGICTOUCH_MASK_DIMENSIONS_INVALID" }
        val postProcessStartedNs = SystemClock.elapsedRealtimeNanos()
        val values = mask.copyValues()
        require(values.size.toLong() == countLong && values.all { it.isFinite() && it in 0f..1f }) {
            "MAGICTOUCH_MASK_FLOAT32_VALIDATION_FAILED"
        }
        val binary = ByteArray(values.size) { index ->
            if (values[index] >= FishMaskQualityGate.THRESHOLD) 0xff.toByte() else 0
        }
        val lcc = FishContourGeometry.getLargestConnectedComponent(binary, width, height)
        binary.fill(0)
        if (lcc.pixelCount <= 0) {
            lcc.cleanMask.fill(0)
            values.fill(0f)
            return FishSubjectResult(
                status = SubjectStatus.FAILED,
                errorCode = "MAGICTOUCH_MASK_EMPTY_AFTER_THRESHOLD",
                processingMs = elapsedMs(startedNs),
            )
        }
        val canonicalMaskContentSha256 = sha256(lcc.cleanMask)
        val trace = FishContourGeometry.extractBoundaryTrace(lcc.cleanMask, width, height, lcc.startX, lcc.startY)
        val closed = trace.traceClosed && trace.terminationReason == BoundaryTerminationReason.RETURNED_TO_START
        val qualityGateStartedNs = SystemClock.elapsedRealtimeNanos()
        val qualityMetrics = FishMaskQualityGate.evaluate(
            values = values,
            maskWidth = width,
            maskHeight = height,
            detectorBox = detectorBox,
            detectorConfidence = detectorConfidence,
            photoWidth = image.bitmap.width,
            photoHeight = image.bitmap.height,
            foregroundPixels = lcc.pixelCount,
            foregroundBounds = lcc.bbox,
            closedContourPoints = trace.points.size,
        ) ?: throw IllegalArgumentException("MAGICTOUCH_MASK_GEOMETRY_INVALID")
        val meanProbability = values.indices.asSequence()
            .filter { lcc.cleanMask[it].toInt() != 0 }
            .map { values[it].toDouble() }
            .average()
            .toFloat()
        val qualityGateMs = elapsedMs(qualityGateStartedNs)
        val evidence = SubjectSegmentationEvidence(
            modelSha256 = modelSha256,
            detectorBbox = detectorBox,
            detectorConfidence = detectorConfidence,
            promptSource = promptSource,
            promptPoints = promptPoints,
            coordinateSpace = "CANONICAL_EXIF_NORMALIZED_PHOTO",
            inputWidth = inputWidth,
            inputHeight = inputHeight,
            maskGridWidth = width,
            maskGridHeight = height,
            floatMaskSha256 = mask.statistics.sha256,
            threshold = FishMaskQualityGate.THRESHOLD,
            maskCoverage = qualityMetrics.coverage,
            maskMajorSpan = qualityMetrics.majorSpan,
            postProcessingMs = elapsedMs(postProcessStartedNs),
            qualityGateMs = qualityGateMs,
            inferenceCompletedAtUptimeMs = 0L,
            timings = timings,
            canonicalMaskContentSha256 = canonicalMaskContentSha256,
            runtimeGeneration = runtimeGeneration,
        )
        if (qualityMetrics.quality != FishSubjectQuality.GOOD || !closed) {
            lcc.cleanMask.fill(0)
            values.fill(0f)
            return FishSubjectResult(
                status = SubjectStatus.FAILED,
                errorCode = if (!closed) "MAGICTOUCH_MASK_CONTOUR_OPEN" else "MAGICTOUCH_MASK_QUALITY_GATE_FAILED",
                processingMs = timings.totalMs + elapsedMs(startedNs),
                maskSize = lcc.pixelCount,
                expectedMaskSize = values.size,
                maskAreaRatio = qualityMetrics.coverage,
                quality = qualityMetrics.quality,
                contourRawPointCount = trace.points.size,
                contourTerminationReason = trace.terminationReason.name,
                productionEvidence = evidence,
            )
        }

        val trustedContourGeometry = FishContourGeometry.buildTrustedContourGeometry(
            width = width,
            height = height,
            trace = trace,
            canonicalMaskContentSha256 = canonicalMaskContentSha256,
        )
        if (trustedContourGeometry == null) {
            lcc.cleanMask.fill(0)
            values.fill(0f)
            return FishSubjectResult(
                status = SubjectStatus.FAILED,
                errorCode = "MAGICTOUCH_TRUSTED_CONTOUR_INVALID",
                processingMs = timings.totalMs + elapsedMs(startedNs),
                maskSize = qualityMetrics.foregroundPixels,
                expectedMaskSize = values.size,
                maskAreaRatio = qualityMetrics.coverage,
                quality = qualityMetrics.quality,
                contourRawPointCount = trace.points.size,
                contourTerminationReason = trace.terminationReason.name,
                productionEvidence = evidence,
            )
        }
        val pixels = IntArray(lcc.cleanMask.size) { index ->
            if (lcc.cleanMask[index].toInt() != 0) 0xffffffff.toInt() else 0
        }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val immutableBinaryMask = ImmutableMaskBytes(lcc.cleanMask)
        val pngBytes: ByteArray
        try {
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            pngBytes = ByteArrayOutputStream().use { output ->
                require(
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                ) { "MAGICTOUCH_MASK_PNG_ENCODE_FAILED" }
                output.toByteArray()
            }
        } finally {
            bitmap.recycle()
            pixels.fill(0)
            lcc.cleanMask.fill(0)
            values.fill(0f)
        }
        val pngSha = sha256(pngBytes)
        val immutablePng = ImmutableMaskBytes(pngBytes)
        pngBytes.fill(0)
        val completedEvidence = evidence.copy(
            postProcessingMs = elapsedMs(postProcessStartedNs),
            inferenceCompletedAtUptimeMs = SystemClock.uptimeMillis(),
            contourContentSha256 = trustedContourGeometry.contourContentSha256,
            runtimeGeneration = runtimeGeneration,
        )
        val photoWidth = image.bitmap.width
        val photoHeight = image.bitmap.height
        val gridToPhoto = Matrix().apply {
            setValues(floatArrayOf(
                photoWidth.toFloat() / width, 0f, 0f,
                0f, photoHeight.toFloat() / height, 0f,
                0f, 0f, 1f,
            ))
        }
        val geometry = MaskGeometryMetadata(
            sessionId = sessionId,
            attemptId = attemptId,
            imageId = image.imageId,
            photoSha256 = image.photoSha256,
            canonicalWidth = photoWidth,
            canonicalHeight = photoHeight,
            roiPx = Rect(0, 0, photoWidth, photoHeight),
            modelInputSize = maxOf(inputWidth, inputHeight),
            resizedWidth = inputWidth,
            resizedHeight = inputHeight,
            padLeft = 0,
            padTop = 0,
            padRight = 0,
            padBottom = 0,
            maskGridWidth = width,
            maskGridHeight = height,
            modelToPhotoTransform = gridToPhoto,
            pixelCenterConvention = "NORMALIZED_GRID_TO_CANONICAL_PHOTO_EDGE",
            threshold = FishMaskQualityGate.THRESHOLD,
            contourVersion = "FISH_CONTOUR_MOORE_LCC_v1",
            modelSha256 = modelSha256,
            maskSha256 = pngSha,
            photoIdentity = image.photoIdentity,
            canonicalMaskContentSha256 = canonicalMaskContentSha256,
            contourContentSha256 = trustedContourGeometry.contourContentSha256,
            runtimeGeneration = runtimeGeneration,
        )
        return FishSubjectResult(
            status = SubjectStatus.READY,
            bitmapPath = destination.absolutePath,
            width = width,
            height = height,
            processingMs = timings.totalMs + elapsedMs(startedNs),
            roiWidth = width,
            roiHeight = height,
            maskSize = qualityMetrics.foregroundPixels,
            expectedMaskSize = width * height,
            maskAreaRatio = qualityMetrics.coverage,
            quality = qualityMetrics.quality,
            foregroundMeanProbability = meanProbability,
            contourRawPointCount = trace.points.size,
            contourTerminationReason = trace.terminationReason.name,
            maskSha256 = pngSha,
            maskPngBytes = immutablePng,
            immutableBinaryMask = immutableBinaryMask,
            trustedContourGeometry = trustedContourGeometry,
            runtimeGeneration = runtimeGeneration,
            geometry = geometry,
            productionEvidence = completedEvidence,
        )
    }

    private fun elapsedMs(startNs: Long) = ((SystemClock.elapsedRealtimeNanos() - startNs) / 1_000_000L).coerceAtLeast(0L)

    private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
