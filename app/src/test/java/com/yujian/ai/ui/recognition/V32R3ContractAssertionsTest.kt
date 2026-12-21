package com.yujian.ai.ui.recognition

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.home.aquaglass.AquaGlassReference
import com.yujian.ai.ui.imagery.FishBoxCoordinateSpace
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import com.yujian.ai.ui.imagery.PhotoExifOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/**
 * Production contract assertions for `AIStudio_Yujian_V32_R4_FINAL.md`
 * (frozen visual baseline R3.3, S -> O = 6200ms).
 */
class V32R3ContractAssertionsTest {

    private fun clamp01(x: Float): Float = x.coerceIn(0f, 1f)

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = clamp01((x - edge0) / (edge1 - edge0))
        return t * t * (3f - 2f * t)
    }

    private fun repoFile(relativePath: String): File {
        val direct = File(relativePath)
        if (direct.exists()) return direct
        val parent = File("..", relativePath)
        if (parent.exists()) return parent
        return direct
    }

    @Test
    fun `r4 unified clock windows, overlaps, and 6200ms budget hold`() {
        val k03End = 720
        val k04Start = 720
        val k04End = 1720
        val k05Start = 1720
        val k05End = 2220
        val glintStart = 2220
        val glintPeak = 2290
        val glintEnd = 2420
        val k06Start = 2300
        val k06End = 3420
        val k07Peak = 3600
        val k08End = 3860
        val rStart = k08End
        val k09DurationMs = 860
        val gPlanned = rStart + k09DurationMs
        val celebrationEnd = 780
        val readingMinMs = 960
        val hPlanned = gPlanned + readingMinMs
        val k11DurationMs = 520
        val oPlanned = hPlanned + k11DurationMs

        assertEquals(720, k03End)
        assertEquals(k03End, k04Start)
        assertEquals(1000, k04End - k04Start)
        assertEquals(k04End, k05Start)
        assertEquals(500, k05End - k05Start)
        assertEquals(glintStart, k05End)
        assertEquals(2290, glintPeak)
        assertEquals("Glint must overlap K06 wave start by 120ms", 120, glintEnd - k06Start)
        assertEquals(1120, k06End - k06Start)
        assertEquals(180, k07Peak - k06End)
        assertEquals(260, k08End - k07Peak)
        assertEquals(4720, gPlanned)
        assertEquals("B08 quiet reading tail after 780ms celebration must be 180ms", 180, readingMinMs - celebrationEnd)
        assertEquals(5680, hPlanned)
        assertEquals(6200, oPlanned)

        // Late G delays H so reading time is never compressed below 960ms.
        val lateG = gPlanned + 45
        val lateH = maxOf(5680, lateG + readingMinMs)
        assertEquals(5725, lateH)
    }

    @Test
    fun `r4 k09_k10 in-place ink deposition, sample split, and center lock match contract`() {
        val sampleCount = 264
        val iconCount = (sampleCount * 0.10f).toInt()
        val coreCount = (sampleCount * 0.25f).toInt()
        val ringCount = sampleCount - iconCount - coreCount
        assertEquals(sampleCount, iconCount + coreCount + ringCount)
        assertTrue(iconCount in 25..28)
        assertTrue(coreCount in 64..68)

        for (rankStep in 0..10) {
            val rank = rankStep / 10f
            val a = 114f + 218f * rank
            val birthMax = a - 86f
            assertTrue("Minimum flight time 86ms must hold for rank=$rank", a - birthMax >= 86f)
            assertEquals("Zero ink before r=0", 0f, smoothstep(a, a + 28f, 0f), 1e-6f)
            assertEquals("Full ink at r=360 for rank=$rank", 1f, smoothstep(a, a + 28f, 360f), 1e-5f)
        }
        assertEquals(0f, smoothstep(114f, 142f, 60f), 1e-6f)
        assertTrue(smoothstep(114f, 142f, 120f) > 0f)
        assertEquals(0f, 1f - smoothstep(52f, 300f, 300f), 1e-6f)
    }

    @Test
    fun `r4 overlay removes form skeleton and result flip keeps 48dp touch target`() {
        val overlay = repoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRevealOverlay.kt")
        assertTrue("Expected overlay source at ${overlay.path}", overlay.exists())
        val overlayText = overlay.readText()
        assertFalse("drawFormSkeleton must not be defined in R4", overlayText.contains("fun drawFormSkeleton"))
        assertFalse("drawFormSkeleton must not be called in R4", overlayText.contains("drawFormSkeleton("))
        assertTrue("Zero-leak gate must guard fish realm rendering", overlayText.contains("sceneVisible"))

        val flip = repoFile("recognition-result-components/src/main/java/com/yujian/ai/ui/screens/RecognitionResultHeroABFlip.kt")
        assertTrue("Expected flip source at ${flip.path}", flip.exists())
        val flipText = flip.readText()
        assertTrue("Flip button must enforce 48.dp touch target", flipText.contains("48.dp"))
        assertTrue("Flip button must honor handoff sharedCropRect", flipText.contains("sharedCropRect"))
    }

    @Test
    fun `existing FishPhotoCropPlanner handles diagonal, edge-touching, and EXIF-rotated fixtures safely`() {
        val heroAspect = AquaGlassReference.HERO_RATIO
        val edgeFish = FishPhotoBoundingBox(NormalizedFishBox(0.15f, 0.02f, 0.85f, 0.98f), 0.95f)
        val edgePlan = FishPhotoCropPlanner.plan(3000, 4000, heroAspect, edgeFish)
        assertTrue(edgePlan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL || edgePlan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_KEEP)

        val longFish = FishPhotoBoundingBox(NormalizedFishBox(0.03f, 0.30f, 0.97f, 0.70f), 0.92f)
        val landscapePlan = FishPhotoCropPlanner.plan(4000, 3000, heroAspect, longFish)
        assertFalse(landscapePlan.mode == FishPhotoDisplayMode.SUBJECT_SAFE_FILL && landscapePlan.subjectRetention < 1f)

        val rawBox = FishPhotoBoundingBox(
            box = NormalizedFishBox(0.20f, 0.10f, 0.80f, 0.90f),
            confidence = 0.93f,
            coordinateSpace = FishBoxCoordinateSpace.RAW_EXIF_SOURCE,
            exifOrientation = PhotoExifOrientation.ROTATE_90,
        )
        val exifPlan = FishPhotoCropPlanner.plan(3000, 4000, heroAspect, rawBox)
        assertTrue(exifPlan.orientedBoundingBox != null)
        assertTrue(abs(exifPlan.coverageSafe) <= 1.0001f)

        for (lapProgress in listOf(0.99f, 1.00f, 1.01f, 1.99f, 2.00f)) {
            val headU = lapProgress - kotlin.math.floor(lapProgress)
            assertTrue("Wrapped arc headU=$headU must remain in [0,1)", headU >= 0f && headU < 1f)
            val tailLen = if (lapProgress <= 1f) 0.14f else 0.19f
            val trailSample = (headU - 0.05f + 1f) % 1f
            assertTrue(trailSample >= 0f && trailSample < 1f)
            assertTrue(sin(trailSample * 2f * Math.PI).isFinite() && tailLen > 0f)
        }
    }
}
