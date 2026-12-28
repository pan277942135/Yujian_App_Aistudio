package com.yujian.ai.ui.home.aquaglass

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R25.6 verification of strict Landing identity locking (RC-04), camera shutter box elimination
 * & unified unclipped ripple ownership (RC-02), and Detail A original photo viewer wiring (§08.2).
 */
class R256IdentityAndShutterClosureTest {

    private fun readRepoFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        val target = candidates.firstOrNull { it.isFile }
            ?: error("Missing file: $path (cwd=${File(".").absolutePath})")
        return target.readText()
    }

    @Test
    fun rc04_nonFlightLandingLocksFirstVisibleStampAndInstanceStrictly() {
        val key = SaveDestinationKey("tok-1", "user:1", "rec1", "v1", home = true)
        val landing = Landing(key, stamp = null, createdAtMs = 1_000L)
        val page0GeomA = CardStamp(0, "geomA")
        val page1GeomA = CardStamp(1, "geomA")
        val page0GeomB = CardStamp(0, "geomB")

        // Before first visible draw, exact identity matches (token checked strictly).
        assertTrue(landing.matches("user:1", "rec1", "v1", true, page0GeomA, transitionToken = "tok-1", cardInstanceId = 101))
        assertFalse(landing.matches("user:1", "rec1", "v1", true, page0GeomA, transitionToken = "tok-stale", cardInstanceId = 101))

        // First visible draw locks BOTH stamp and card instance atomically.
        assertTrue(landing.ensureStarted(nowMs = 1_200L, actualStamp = page0GeomA, cardInstanceId = 101))
        assertEquals(page0GeomA, landing.boundStamp)
        assertEquals(101, landing.boundCardInstance)

        // Same locked card continues matching.
        assertTrue(landing.matches("user:1", "rec1", "v1", true, page0GeomA, transitionToken = "tok-1", cardInstanceId = 101))

        // Any other physical page, layout version, card instance, or token is strictly rejected.
        assertFalse(landing.matches("user:1", "rec1", "v1", true, page1GeomA, transitionToken = "tok-1", cardInstanceId = 101))
        assertFalse(landing.matches("user:1", "rec1", "v1", true, page0GeomB, transitionToken = "tok-1", cardInstanceId = 101))
        assertFalse(landing.matches("user:1", "rec1", "v1", true, page0GeomA, transitionToken = "tok-1", cardInstanceId = 202))
        assertFalse(landing.ensureStarted(nowMs = 1_300L, actualStamp = page1GeomA, cardInstanceId = 101))
        assertFalse(landing.ensureStarted(nowMs = 1_300L, actualStamp = page0GeomA, cardInstanceId = 202))
    }

    @Test
    fun rc02_shutterEliminatesSquareIndicationAndUsesUnclippedViewportRipple() {
        val shutter = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/designsystem/components/YuJianCaptureButton.kt")
        assertTrue("YuJianCaptureButton must explicitly pass indication = null", shutter.contains("indication = null"))
        assertTrue("YuJianCaptureButton must supply MutableInteractionSource", shutter.contains("MutableInteractionSource()"))

        val identify = readRepoFile("app/src/main/java/com/yujian/ai/ui/screens/IdentifyScreen.kt")
        assertTrue("IdentifyScreen must render unclipped full-viewport R24 ripple", identify.contains("drawR24FineRipple("))
        assertTrue("GalleryCrystal shell inside shutter Box must disable nested clipped ripple", identify.contains("drawRipple = false"))

        val liveCrystal = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/LiveCrystal.kt")
        assertTrue("GalleryPreview must use PhotoEdgeFeather compositing", liveCrystal.contains("PhotoEdgeFeather.drawFeatheredPhoto("))
    }

    @Test
    fun rc01_rc05_andOriginalViewerContractsStayIntact() {
        val resultHero = readRepoFile("recognition-result-components/src/main/java/com/yujian/ai/ui/screens/RecognitionResultHeroABFlip.kt")
        assertTrue("Result A must apply HeroEdgeBlendBand", resultHero.contains("HeroEdgeBlendBand.drawWithBottomFade("))

        val detailHero = readRepoFile("app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordHeroCard.kt")
        assertTrue("Detail A must apply HeroEdgeBlendBand", detailHero.contains("HeroEdgeBlendBand.drawWithBottomFade("))
        assertTrue("Detail A tap must open original photo viewer instead of flipping", detailHero.contains("if (!showBside && !heroFlipRunning && onOpenOriginal != null)"))

        val detailScreen = readRepoFile("app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordDetailScreen.kt")
        val archive = com.yujian.ai.ui.recorddetail.detailMedia(
            back = false, hasMaster = true, bsideUrl = "realm",
            resolvedSourceUrl = "full-archive", hasLivePreview = true,
        )
        assertEquals(com.yujian.ai.ui.recorddetail.DetailMedia.Url("full-archive"), archive)
        assertTrue(detailScreen.contains("resolvedSourceUrl = resolvedSourceUrl,"))
        assertTrue(detailScreen.contains("url = media.value,"))

        val aquaWater = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/AquaWater.kt")
        assertFalse("Discrete overlapping band() slices must be removed from AquaWater.draw()", aquaWater.contains("bottom*h+.5f"))
        assertTrue("AquaWater.drawAmbientFlow must delegate to WaterTextureFlow", aquaWater.contains("WaterTextureFlow.drawFullViewport("))

        val resultScreen = readRepoFile("recognition-result-ui/src/main/java/com/yujian/ai/ui/screens/RecognitionResultScreen.kt")
        assertFalse("Result screen must remain strictly static (no WaterTextureFlow)", resultScreen.contains("WaterTextureFlow"))
        assertFalse("Detail screen must remain strictly static (no WaterTextureFlow)", detailScreen.contains("WaterTextureFlow"))
    }
}
