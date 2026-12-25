package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.subject.BoundaryTerminationReason
import com.yujian.ai.ai.subject.FishSubjectContourGeometry
import com.yujian.ai.ai.subject.FishSubjectContourSegment
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R25.7 real pixel-compositing verification suite for static photo-to-water-fold fusion:
 * - Verifies WaterTextureAnchor registration (`0.28f..0.42f`) without global fish-bottom clamping.
 * - Composites real ARGB fish photos over textured `r205_raised` water-fold backdrops across
 *   bottom-touching fish extents (`93%`, `97.5%`, `99%`, `100%`) using real cubic MagicTouch
 *   contours AND raster masks.
 * - Verifies horizontal photos maintain wide continuous transitions without hard lines.
 * - Verifies `TRUSTED_BBOX` conservatively protects the full box with outward soft collar
 *   (no fabricated oval/polygon mask), and `NONE` uses `SAFE_FALLBACK_FEATHER_FRACTION`.
 */
class R257StaticWaterFusionPixelTest {

    private fun synthTexturedRaisedBackdrop(w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val u = x.toFloat() / w
                val v = y.toFloat() / h
                // High-contrast diagonal Aqua water-fold ridges so texture emergence is unmistakable.
                val ridge = 0.5 + 0.45 * sin((u * 14.0 + v * 7.0) * Math.PI * 2.0) *
                    sin((v * 9.0 - u * 3.0) * Math.PI * 2.0)
                val r = (35 + 115 * ridge).toInt().coerceIn(0, 255)
                val g = (145 + 95 * ridge).toInt().coerceIn(0, 255)
                val b = (165 + 80 * ridge).toInt().coerceIn(0, 255)
                out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    private fun synthFishPhoto(w: Int, h: Int, contour: FishSubjectContourGeometry): IntArray {
        val poly = (HeroSubjectProtection.resolve(
            heroWidthPx = w.toFloat(),
            heroHeightPx = h.toFloat(),
            imageDrawRectHeroPx = Rect(0f, 0f, w.toFloat(), h.toFloat()),
            contour = contour,
        ) as HeroSubjectProtection.ContourMaskPath).flattenToPolygonHeroPx(8)
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val px = x + 0.5f
                val py = y + 0.5f
                // Warm amber-orange fish body vs neutral gray-brown boat deck background
                val inFish = pointInPolygon(poly, px, py)
                out[y * w + x] = if (inFish) {
                    (0xFF shl 24) or (228 shl 16) or (118 shl 8) or 36
                } else {
                    (0xFF shl 24) or (112 shl 16) or (108 shl 8) or 104
                }
            }
        }
        return out
    }

    private fun buildClosedFishContour(bottomNorm: Float): FishSubjectContourGeometry {
        val topNorm = 0.28f
        val midY = (topNorm + bottomNorm) * 0.5f
        val segs = listOf(
            FishSubjectContourSegment(0.50f, topNorm, 0.64f, midY, 0.58f, topNorm, 0.64f, midY - 0.08f, beginsContour = true, closesContour = false),
            FishSubjectContourSegment(0.64f, midY, 0.56f, bottomNorm, 0.64f, midY + 0.10f, 0.60f, bottomNorm, beginsContour = false, closesContour = false),
            FishSubjectContourSegment(0.56f, bottomNorm, 0.44f, bottomNorm, 0.52f, bottomNorm, 0.48f, bottomNorm, beginsContour = false, closesContour = false),
            FishSubjectContourSegment(0.44f, bottomNorm, 0.36f, midY, 0.40f, bottomNorm, 0.36f, midY + 0.10f, beginsContour = false, closesContour = false),
            FishSubjectContourSegment(0.36f, midY, 0.50f, topNorm, 0.36f, midY - 0.08f, 0.42f, topNorm, beginsContour = false, closesContour = true),
        )
        return FishSubjectContourGeometry(
            maskGridWidth = 256,
            maskGridHeight = 256,
            contourAlgorithmVersion = "r4_contour_v1",
            rawPointCount = 48,
            contourClosed = true,
            terminationReason = BoundaryTerminationReason.RETURNED_TO_START.name,
            canonicalMaskContentSha256 = "a".repeat(64),
            contourContentSha256 = "b".repeat(64),
            segments = segs,
        )
    }

    private fun pointInPolygon(poly: FloatArray, px: Float, py: Float): Boolean {
        val count = poly.size / 2
        var inside = false
        var j = count - 1
        for (i in 0 until count) {
            val xi = poly[i * 2]
            val yi = poly[i * 2 + 1]
            val xj = poly[j * 2]
            val yj = poly[j * 2 + 1]
            val intersects = ((yi > py) != (yj > py)) &&
                (px < (xj - xi) * (py - yi) / ((yj - yi).let { if (abs(it) < 1e-6f) 1e-6f else it }) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    private fun rgbDiff(a: Int, b: Int): Int {
        val dr = abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF))
        val dg = abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF))
        val db = abs((a and 0xFF) - (b and 0xFF))
        return dr + dg + db
    }

    @Test
    fun bottomTouchingSubjectsAt93_975_99_100_preserveFishPixelsAndBlendTexturedBackdropWidely() {
        val w = 210
        val h = 220
        val vpW = 210f
        val vpH = 467.5f // exact 420:935 design aspect
        val drawRect = Rect(0f, 0f, w.toFloat(), h.toFloat())
        val backdrop = synthTexturedRaisedBackdrop(w, h)
        val expectedSpan = (WaterTextureAnchor.RAISED_SEAM_ROW - WaterTextureAnchor.RAISED_FEATHER_START) *
            WaterTextureAnchor.referenceHeightPx(vpW, vpH)

        for (bottomFrac in listOf(0.93f, 0.975f, 0.99f, 1.00f)) {
            val contour = buildClosedFishContour(bottomNorm = bottomFrac)
            val photo = synthFishPhoto(w, h, contour)
            val protection = HeroSubjectProtection.resolve(
                heroWidthPx = w.toFloat(),
                heroHeightPx = h.toFloat(),
                imageDrawRectHeroPx = drawRect,
                contour = contour,
            )
            assertTrue(protection is HeroSubjectProtection.ContourMaskPath)
            val band = HeroEdgeBlendBand.resolve(
                heroWidthPx = w.toFloat(),
                heroHeightPx = h.toFloat(),
                viewportWidthPx = vpW,
                viewportHeightPx = vpH,
                hasTrustedProtection = protection.hasTrustedProtection,
            )
            assertFalse("Global band must NEVER clamp at bottomFrac=$bottomFrac", band.subjectClamped)
            assertEquals("Fusion band span must stay anchored to WaterTextureAnchor", expectedSpan, band.bandSpanPx, 0.5f)
            assertTrue("Wide fusion band must start well above bottom (start=${band.fadeStartNorm})", band.fadeStartNorm in 0.65f..0.76f)

            val composite = HeroBottomEdgeBlendKernel.compositeOverBackdrop(
                photoArgb = photo,
                backdropArgb = backdrop,
                width = w,
                height = h,
                band = band,
                protection = protection,
            )

            // 1. Fish subject pixels deep inside the fusion band (including near bottom) stay alpha = 255 & exact RGB.
            val checkFishRow = ((bottomFrac - 0.04f) * h).toInt().coerceIn(0, h - 1)
            val fishCenterIdx = checkFishRow * w + (w / 2)
            assertEquals("Fish body/tail at $bottomFrac must keep alpha=255", 255, composite.effectiveAlpha255[fishCenterIdx])
            assertEquals("Fish body/tail RGB must match original photo identically", photo[fishCenterIdx], composite.argbPixels[fishCenterIdx])

            // 2. Surrounding environment left & right inside fusion band fades gradually without hard line.
            val leftEnvX = 18
            val rightEnvX = w - 18
            val envMidY = ((band.fadeStartNorm + 0.14f) * h).toInt().coerceIn(0, h - 2)
            val envBottomY = h - 1
            assertTrue(
                "Left env inside wide band must fade smoothly (${composite.effectiveAlpha255[envMidY * w + leftEnvX]})",
                composite.effectiveAlpha255[envMidY * w + leftEnvX] in 60..215,
            )
            assertTrue(
                "Right env inside wide band must fade smoothly (${composite.effectiveAlpha255[envMidY * w + rightEnvX]})",
                composite.effectiveAlpha255[envMidY * w + rightEnvX] in 60..215,
            )
            assertEquals("Bottom seam outside fish must converge to backdrop", 0, composite.effectiveAlpha255[envBottomY * w + leftEnvX])
            assertEquals("Bottom seam must expose textured backdrop directly", backdrop[envBottomY * w + leftEnvX], composite.argbPixels[envBottomY * w + leftEnvX])

            // 3. Verify underlying r205_raised water-fold spatial variation emerges (no uniform flat color).
            var minG = 255
            var maxG = 0
            val sampleRow = (0.90f * h).toInt()
            for (x in 4..44) {
                val g = (composite.argbPixels[sampleRow * w + x] ushr 8) and 0xFF
                if (g < minG) minG = g
                if (g > maxG) maxG = g
            }
            assertTrue("Textured water folds must show real spatial contrast in composited lower env (range=${maxG - minG})", maxG - minG > 25)

            // 4. Verify zero hard horizontal step across adjacent rows at fadeStartNorm.
            val topBoundaryRow = (band.fadeStartNorm * h).toInt().coerceIn(1, h - 2)
            val step = rgbDiff(
                composite.argbPixels[topBoundaryRow * w + leftEnvX],
                composite.argbPixels[(topBoundaryRow + 1) * w + leftEnvX],
            )
            assertTrue("Transition onset must be C1 smooth without horizontal line (step=$step)", step <= 12)
        }
    }

    @Test
    fun pixelMaskOverlay_protectsFullCutoutInteriorAndFeathersCollar() {
        val w = 160
        val h = 180
        val backdrop = synthTexturedRaisedBackdrop(w, h)
        val photo = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 55..105 && y in 60..172) (0xFF shl 24) or (240 shl 16) or (180 shl 8) or 50
            else (0xFF shl 24) or (95 shl 16) or (95 shl 8) or 95
        }
        val maskW = 60
        val maskH = 120
        val maskAlphas = IntArray(maskW * maskH) { 255 }
        val overlay = HeroBottomEdgeBlendKernel.PixelMaskOverlay(
            alphaValues = maskAlphas,
            maskWidth = maskW,
            maskHeight = maskH,
            dstRectHeroPx = Rect(55f, 60f, 105f, 172f),
            safetyCollarPx = 5f,
        )
        val band = HeroEdgeBlendBand.resolve(
            heroWidthPx = w.toFloat(),
            heroHeightPx = h.toFloat(),
            viewportWidthPx = w.toFloat(),
            viewportHeightPx = h * (935f / 420f),
            hasTrustedProtection = true,
        )
        val composite = HeroBottomEdgeBlendKernel.compositeOverBackdrop(
            photoArgb = photo,
            backdropArgb = backdrop,
            width = w,
            height = h,
            band = band,
            pixelMaskOverlay = overlay,
        )
        assertEquals(255, composite.effectiveAlpha255[166 * w + 80])
        assertEquals(photo[166 * w + 80], composite.argbPixels[166 * w + 80])
        assertTrue("Env far left should blend smoothly", composite.effectiveAlpha255[166 * w + 10] < 90)
    }

    @Test
    fun horizontalPhoto_keepsWideContinuousTransitionAndProtectsFish() {
        // 16:9 horizontal hero: 420 x 236 scaled by 0.5 -> 210 x 118 in 210 x 467.5 viewport
        val w = 210
        val h = 118
        val vpW = 210f
        val vpH = 467.5f
        val contour = buildClosedFishContour(bottomNorm = 0.88f)
        val photo = synthFishPhoto(w, h, contour)
        val backdrop = synthTexturedRaisedBackdrop(w, h)
        val protection = HeroSubjectProtection.resolve(
            heroWidthPx = w.toFloat(),
            heroHeightPx = h.toFloat(),
            imageDrawRectHeroPx = Rect(0f, 0f, w.toFloat(), h.toFloat()),
            contour = contour,
        )
        val band = HeroEdgeBlendBand.resolve(
            heroWidthPx = w.toFloat(),
            heroHeightPx = h.toFloat(),
            viewportWidthPx = vpW,
            viewportHeightPx = vpH,
            hasTrustedProtection = protection.hasTrustedProtection,
        )
        assertTrue("Horizontal photo must preserve wide transition (>45% of hero height)", band.spanNorm > 0.45f)
        val composite = HeroBottomEdgeBlendKernel.compositeOverBackdrop(photo, backdrop, w, h, band, protection)
        val fishY = (0.82f * h).toInt()
        assertEquals(255, composite.effectiveAlpha255[fishY * w + w / 2])
        assertTrue(composite.effectiveAlpha255[fishY * w + 12] in 20..180)
    }

    @Test
    fun trustedBBoxMode_protectsFullRectangularRegionAndAddsOutwardSoftCollarWithoutFakeOval() {
        val w = 200
        val h = 220
        val box = Rect(60f, 120f, 140f, 212f)
        val normBox = Rect(box.left / w, box.top / h, box.right / w, box.bottom / h)
        val geometry = ProtectedSubjectGeometry(
            normalizedEnvelope = normBox,
            source = ProtectedEnvelopeSource.TRUSTED_BBOX,
        )
        val protection = HeroSubjectProtection.resolve(
            heroWidthPx = w.toFloat(),
            heroHeightPx = h.toFloat(),
            imageDrawRectHeroPx = Rect(0f, 0f, w.toFloat(), h.toFloat()),
            protectedSubject = geometry,
        )
        assertTrue(protection is HeroSubjectProtection.TrustedBBoxes)
        val band = HeroEdgeBlendBand.resolve(
            heroWidthPx = w.toFloat(),
            heroHeightPx = h.toFloat(),
            viewportWidthPx = 200f,
            viewportHeightPx = 445f,
            hasTrustedProtection = true,
        )
        val photo = IntArray(w * h) { (0xFF shl 24) or (200 shl 16) or (120 shl 8) or 60 }
        val backdrop = synthTexturedRaisedBackdrop(w, h)
        val composite = HeroBottomEdgeBlendKernel.compositeOverBackdrop(photo, backdrop, w, h, band, protection)

        // All four corners INSIDE the trusted BBox must remain 255 (never clipped into a fake oval/polygon).
        assertEquals(255, composite.effectiveAlpha255[210 * w + 62])
        assertEquals(255, composite.effectiveAlpha255[210 * w + 138])
        assertEquals(255, composite.effectiveAlpha255[122 * w + 62])
        assertEquals(255, composite.effectiveAlpha255[122 * w + 138])

        // Outward collar immediately outside BBox must feather smoothly downward instead of a hard step.
        val collarJustOut = composite.effectiveAlpha255[210 * w + 58]
        val collarFurtherOut = composite.effectiveAlpha255[210 * w + 55]
        val farEnv = composite.effectiveAlpha255[210 * w + 15]
        assertTrue(
            "Outward collar must soften smoothly ($collarJustOut > $collarFurtherOut > $farEnv)",
            collarJustOut in 150..248 && collarFurtherOut in 40..collarJustOut && farEnv < collarFurtherOut,
        )
    }

    @Test
    fun noSubjectMode_usesConservativeSafeFallbackFractionWithoutExpandingBroadBlur() {
        val vpW = 420f
        val vpH = 935f
        val heroH = 440f
        val protection = HeroSubjectProtection.resolve(
            heroWidthPx = 420f,
            heroHeightPx = heroH,
            imageDrawRectHeroPx = Rect(0f, 0f, 420f, heroH),
            protectedSubject = ProtectedSubjectGeometry(source = ProtectedEnvelopeSource.NONE),
        )
        assertEquals(HeroSubjectProtection.None, protection)

        val trustedBand = HeroEdgeBlendBand.resolve(420f, heroH, vpW, vpH, hasTrustedProtection = true)
        val noneBand = HeroEdgeBlendBand.resolve(420f, heroH, vpW, vpH, hasTrustedProtection = false)
        assertEquals(WaterTextureAnchor.SAFE_FALLBACK_FEATHER_FRACTION * vpH, noneBand.bandSpanPx, 0.5f)
        assertTrue("NONE fallback must stay strictly narrower than Mask wide fusion", noneBand.bandSpanPx < trustedBand.bandSpanPx * 0.55f)
        assertEquals(1f, noneBand.alphaAt(0.78f), 0.001f)
    }
}
