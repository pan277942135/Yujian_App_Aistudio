package com.yujian.ai.ui.waterlight.mask

import com.yujian.ai.ai.subject.BoundaryTerminationReason
import com.yujian.ai.ai.subject.FishContourGeometry
import com.yujian.ai.ai.subject.MaskGeometryMetadata
import com.yujian.ai.ai.subject.MaskGridToPhotoTransform
import com.yujian.ai.ai.subject.PixelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RealMaskPhotoCoordinateMappingTest {
    @Test
    fun closedMagicTouchMaskMapsFromItsGridThroughRoiToTheSelectedPhoto() {
        val gridWidth = 64
        val gridHeight = 48
        val mask = ByteArray(gridWidth * gridHeight)
        val fish = listOf(
            9f to 23f, 19f to 13f, 39f to 15f, 54f to 23f,
            42f to 26f, 51f to 37f, 30f to 33f, 17f to 39f,
        )
        for (y in 0 until gridHeight) for (x in 0 until gridWidth) {
            if (insidePolygon(x + .5f, y + .5f, fish)) mask[y * gridWidth + x] = 0xff.toByte()
        }

        val component = FishContourGeometry.getLargestConnectedComponent(mask, gridWidth, gridHeight)
        val trace = FishContourGeometry.extractBoundaryTrace(
            component.cleanMask,
            gridWidth,
            gridHeight,
            component.startX,
            component.startY,
        )
        val maskSha = sha256(component.cleanMask)
        val trustedContour = requireNotNull(
            FishContourGeometry.buildTrustedContourGeometry(
                width = gridWidth,
                height = gridHeight,
                trace = trace,
                canonicalMaskContentSha256 = maskSha,
                simplificationTolerance = .4f,
                smoothingPasses = 1,
            ),
        )
        assertTrue(trustedContour.isComplete())
        assertEquals(BoundaryTerminationReason.RETURNED_TO_START.name, trustedContour.terminationReason)

        val photoWidth = 1280
        val photoHeight = 720
        val roi = PixelBox(240, 100, 900, 600)
        val photoSha = "a".repeat(64)
        val metadata = MaskGeometryMetadata(
            sessionId = "session-real-mask",
            attemptId = "attempt-real-mask",
            imageId = "selected-image",
            photoSha256 = photoSha,
            canonicalWidth = photoWidth,
            canonicalHeight = photoHeight,
            roiPx = roi,
            modelInputSize = 64,
            resizedWidth = gridWidth,
            resizedHeight = gridHeight,
            padLeft = 0,
            padTop = 0,
            padRight = 0,
            padBottom = 0,
            maskGridWidth = gridWidth,
            maskGridHeight = gridHeight,
            modelToPhotoTransform = MaskGridToPhotoTransform.forRoi(roi, gridWidth, gridHeight),
            pixelCenterConvention = "TOP_LEFT_ZERO_BASED",
            threshold = .5f,
            contourVersion = trustedContour.contourAlgorithmVersion,
            modelSha256 = "b".repeat(64),
            maskSha256 = "c".repeat(64),
            canonicalMaskContentSha256 = maskSha,
            contourContentSha256 = trustedContour.contourContentSha256,
        )

        assertTrue(metadata.matches("session-real-mask", "attempt-real-mask", "selected-image", photoSha, photoWidth, photoHeight))
        assertFalse(metadata.matches("session-real-mask", "attempt-real-mask", "selected-image", "d".repeat(64), photoWidth, photoHeight))

        val photoContour = WaterLightMaskAdapter.toPhotoSpace(metadata, trustedContour)
        assertEquals(trustedContour.segments.size, photoContour.size)
        assertTrue(photoContour.first().beginsContour)
        assertTrue(photoContour.last().closesContour)

        val source = trustedContour.segments.first()
        val projected = photoContour.first()
        val expectedStart = metadata.modelToPhotoTransform.mapGridPoint(
            source.startX * gridWidth,
            source.startY * gridHeight,
        )
        assertEquals(expectedStart.x / photoWidth, projected.startX, 0.00001f)
        assertEquals(expectedStart.y / photoHeight, projected.startY, 0.00001f)
        assertEquals((roi.x1 + source.startX * roi.width) / photoWidth, projected.startX, 0.00001f)
        assertEquals((roi.y1 + source.startY * roi.height) / photoHeight, projected.startY, 0.00001f)

        val normalizedRoi = metadata.normalizedRoi()
        photoContour.flatMap { segment ->
            listOf(segment.startX, segment.endX, segment.control1X, segment.control2X) to
                listOf(segment.startY, segment.endY, segment.control1Y, segment.control2Y)
        }.forEach { (xs, ys) ->
            xs.forEach { assertTrue(it in (normalizedRoi.x1 - .01f)..(normalizedRoi.x2 + .01f)) }
            ys.forEach { assertTrue(it in (normalizedRoi.y1 - .01f)..(normalizedRoi.y2 + .01f)) }
        }
    }

    private fun insidePolygon(x: Float, y: Float, vertices: List<Pair<Float, Float>>): Boolean {
        var inside = false
        var previous = vertices.last()
        for (current in vertices) {
            val crosses = (current.second > y) != (previous.second > y) &&
                x < (previous.first - current.first) * (y - current.second) /
                (previous.second - current.second) + current.first
            if (crosses) inside = !inside
            previous = current
        }
        return inside
    }

    private fun sha256(bytes: ByteArray): String = java.security.MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
}
