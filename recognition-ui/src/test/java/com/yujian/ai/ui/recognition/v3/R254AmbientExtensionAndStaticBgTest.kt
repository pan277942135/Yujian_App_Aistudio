package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R25.4 contract verification:
 *  - P0-01: Static Aqua Glass backdrop across Result, Detail, and incoming flights (no separator
 *    water wave / foreground membrane draw entries; reactive plateFlow fallback).
 *  - P0-02: Restored 01046ee ScanProjection safe-fit framing across ratios/resolutions and
 *    subject-aware AmbientPhotoExtension excluding masked and unmasked foreground edge outliers.
 */
class R254AmbientExtensionAndStaticBgTest {
    private val owner = ScanOwner("sess", "att", "img-r254", "sha-r254", 1L)

    @Test
    fun safeFitRestoresA01AndPreservesCompletePhotoAcrossSevenRatiosAndResolutions() {
        // Exact historical A01 safe-fit geometry in 420x935 viewport.
        val a01View = ScanViewport(420f, 935f)
        val a01 = ScanProjection.create(owner, a01View, 941, 1672)
        assertEquals(16.397f, a01.photo.left, 0.02f)
        assertEquals(0f, a01.photo.top, 0.01f)
        assertEquals(403.603f, a01.photo.right, 0.02f)
        assertEquals(688f, a01.photo.bottom, 0.01f)
        assertEquals(688f, a01.fadeStart, 0.01f)
        assertEquals(724f, a01.fadeEnd, 0.01f)

        val ratios = listOf(
            21 to 9,
            16 to 9,
            4 to 3,
            1 to 1,
            3 to 4,
            9 to 16,
            1 to 4,
        )
        val viewports = listOf(
            ScanViewport(420f, 935f),
            ScanViewport(720f, 1592f, safeTop = 64f, safeLeft = 12f, safeRight = 12f),
            ScanViewport(1280f, 2832f, safeTop = 108f),
        )
        for (vp in viewports) {
            val area = vp.protection
            val sy = vp.height / 935f
            val expectedBase = (minOf(724f * sy, area.bottom) - 36f * sy).coerceAtLeast(sy)
            for ((rw, rh) in ratios) {
                val pending = ScanProjection.preserve(vp, rw * 100, rh * 100)
                val final = ScanProjection.create(owner, vp, rw * 100, rh * 100)
                assertEquals("pending & final must share identical plane", pending, final.plane)
                assertTrue(final.photo.left >= area.left - 0.01f)
                assertTrue(final.photo.right <= area.right + 0.01f)
                assertTrue(final.photo.top >= area.top - 0.01f)
                assertTrue(final.photo.bottom <= expectedBase + 0.02f)
                assertEquals(
                    rw.toFloat() / rh.toFloat(),
                    final.photo.width / final.photo.height,
                    0.002f,
                )
                assertTrue(final.fadeStart < final.fadeEnd)
                assertEquals(0f, final.opacity(final.fadeEnd), 0.001f)
            }
        }
    }

    @Test
    fun ambientExtensionExcludesMaskedAndUnmaskedForegroundOutliersWithoutCopyingSubject() {
        val w = 64
        val h = 128
        val ambientR = 110
        val ambientG = 165
        val ambientB = 180
        val ambientColor = (0xFF shl 24) or (ambientR shl 16) or (ambientG shl 8) or ambientB
        val redFish = (0xFF shl 24) or (235 shl 16) or (25 shl 8) or 20
        val pixels = IntArray(w * h) { ambientColor }
        val mask = ByteArray(w * h)

        // Place a bright red foreground patch touching the LEFT edge (y in 40..84).
        for (y in 40..84) {
            for (x in 0..16) {
                pixels[y * w + x] = redFish
                mask[y * w + x] = 1
            }
        }

        val vp = ScanViewport(420f, 935f)
        val stage = ScanProjection.create(owner, vp, 941, 1672) // left & right exterior strips exist

        // Case A: with real fish mask.
        val maskedExt = AmbientPhotoExtension(pixels, w, h, mask, w, h)
        // Sample outside the left edge directly opposite the red patch (x = 4, y = 330).
        val maskedPx = maskedExt.sample(stage.plane, 4f, 330f)
        assertTrue((maskedPx ushr 24) > 200)
        val mr = (maskedPx ushr 16) and 255
        val mg = (maskedPx ushr 8) and 255
        val mb = maskedPx and 255
        assertTrue("Masked extension must not copy red fish (r=$mr,g=$mg,b=$mb)", abs(mr - ambientR) < 18)
        assertTrue("Masked extension must preserve ambient green (g=$mg)", abs(mg - ambientG) < 18)
        assertTrue("Masked extension must preserve ambient blue (b=$mb)", abs(mb - ambientB) < 18)

        // Case B: WITHOUT mask (simulates unmasked person/rod/clothing touching edge).
        val unmaskedExt = AmbientPhotoExtension(pixels, w, h)
        val unmaskedPx = unmaskedExt.sample(stage.plane, 4f, 330f)
        val ur = (unmaskedPx ushr 16) and 255
        val ug = (unmaskedPx ushr 8) and 255
        val ub = unmaskedPx and 255
        assertTrue("Outlier guard must reject unmasked red stripe (r=$ur,g=$ug,b=$ub)", ur < 155)
        assertTrue("Outlier guard must stay near ambient green/blue (g=$ug,b=$ub)", ug > 130 && ub > 140)
    }

    @Test
    fun ambientExtensionHandlesEntirelyMaskedEdgeAndZeroAlphaBeyondFadeEnd() {
        val w = 32
        val h = 64
        val bg = (0xFF shl 24) or (95 shl 16) or (155 shl 8) or 175
        val red = (0xFF shl 24) or (240 shl 16) or (20 shl 8) or 20
        val pixels = IntArray(w * h) { bg }
        val mask = ByteArray(w * h)
        // Entire left edge masked & bright red.
        for (y in 0 until h) {
            for (x in 0..5) {
                pixels[y * w + x] = red
                mask[y * w + x] = 1
            }
        }
        val stage = ScanProjection.create(owner, ScanViewport(420f, 935f), 941, 1672)
        val ext = AmbientPhotoExtension(pixels, w, h, mask, w, h)
        val raster = ext.raster(stage.plane, 105, 234)
        for (j in 0 until 234) {
            val y = (j + 0.5f) * 935f / 234f
            for (i in 0 until 105) {
                val c = raster[j * 105 + i]
                if (y >= stage.fadeEnd) {
                    assertEquals("Extension alpha must be 0 at/below fadeEnd", 0, c ushr 24)
                }
            }
        }
        // Opposite the fully-occluded left edge, fallback should stay near ambient blue-teal, never red.
        val leftSample = ext.sample(stage.plane, 4f, 320f)
        val lr = (leftSample ushr 16) and 255
        val lb = leftSample and 255
        assertTrue("Fully masked edge must fall back conservatively (r=$lr,b=$lb)", lr < 130 && lb > 140)
    }

    @Test
    fun verifiedViewOptInAndLateMaskRejectionRemainIntact() {
        val vp = ScanViewport(420f, 935f)
        val safe = ScanProjection.create(owner, vp, 941, 1672)
        assertEquals("PRESERVE_SOURCE", safe.reason)
        val validProof = ScanProtection(owner, vp, Rect(0.05f, 0.35f, 0.95f, 0.65f), -14f)
        val verified = ScanProjection.create(owner, vp, 941, 1672, validProof)
        assertEquals("VERIFIED_VIEW", verified.reason)
        assertEquals(0f, verified.photo.left, 0.001f)
        assertEquals(420f, verified.photo.width, 0.001f)

        val staleOwnerProof = validProof.copy(owner = owner.copy(attempt = "stale"))
        assertEquals(safe.plane, ScanProjection.create(owner, vp, 941, 1672, staleOwnerProof).plane)
    }

    @Test
    fun staticPagesKeepOneBackdropAndOnlySaveFlightTransfersWater() {
        val root = locateRepoRoot()
        val bgSurface = File(root, "recognition-ui/src/main/java/com/yujian/ai/ui/screens/BgContentSurface.kt").readText()
        assertTrue(bgSurface.contains("SharedAquaGlassPlate.plateFlow.collectAsState()"))
        assertFalse("BgContentSurface must not fall back to morning lake", bgSurface.contains("YuJianMorningLakeBackground"))

        val resultScreen = File(root, "recognition-result-ui/src/main/java/com/yujian/ai/ui/screens/RecognitionResultScreen.kt").readText()
        assertTrue(resultScreen.contains("BgContentSurface(seamYPx = lockedResultSeamYPx)"))
        assertTrue(resultScreen.contains("enableForegroundWaterMembrane = false"))
        assertFalse(resultScreen.contains("AquaWater.drawAnchored("))

        val detailScreen = File(root, "app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordDetailScreen.kt").readText()
        assertTrue(detailScreen.contains("BgContentSurface("))
        assertTrue(detailScreen.contains("enableForegroundWaterMembrane = false"))
        assertFalse(detailScreen.contains("AquaWater.drawAnchored("))

        val homeScreen = File(root, "app/src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHomeScreen.kt").readText()
        assertTrue(homeScreen.contains("if (detail)"))

        val saveFlight = File(root, "app/src/main/java/com/yujian/ai/ui/home/aquaglass/SavedPhotoFlight.kt").readText()
        // The saved photo departs with its own feathered edge. SavedPhotoFlightTest
        // verifies the transfer envelope and FlowSaveMatrixTest exercises both destinations.
        assertTrue(saveFlight.substringAfter("fun SavedPhotoOverlay").contains("drawWithBottomFade("))
        assertTrue(saveFlight.substringAfter("fun SavedPhotoOverlay").contains("drawFlightWaterMembrane("))

        val catchFlight = File(root, "app/src/main/java/com/yujian/ai/ui/home/aquaglass/CatchDetailTransition.kt").readText()
        assertFalse(
            "CatchSharedPhotoOverlay must not draw flight water membrane",
            catchFlight.substringAfter("fun CatchSharedPhotoOverlay").contains("drawFlightWaterMembrane("),
        )
    }

    private fun locateRepoRoot(): File {
        var cur = File(System.getProperty("user.dir") ?: ".").canonicalFile
        repeat(5) {
            if (File(cur, "settings.gradle.kts").isFile) return cur
            cur = cur.parentFile ?: return@repeat
        }
        error("Could not locate repo root from user.dir")
    }
}
