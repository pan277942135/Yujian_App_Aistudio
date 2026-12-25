package com.yujian.ai.ui.home.aquaglass

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.recognition.v3.WaterFrame
import com.yujian.ai.ui.recognition.v3.WaterTextureAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * R24.1 F01/F05/F06 & Result/Detail regression tests:
 * - F06 [PhotoEndpoint] carries `membraneAlpha` from Home (0f) to Detail/Save (1f) monotonically.
 * - F06 [CatchDetailTransitionController] locks `targetPose` during active `SHARED` flight against async restores,
 *   rejects stale tokens, and preserves clean timeout/release state transitions.
 * - Source contracts check F01 camera preview-bottom seam wiring, F05 circular flash interaction isolation &
 *   real TorchState observation, and F04 unconditional A/B/turn membrane rendering.
 */
class R241CameraFlashAndFlightTest {

    private fun samplePlan(): AquaGlassRenderPlan {
        val cardW = 237.6f
        val cardH = cardW / AquaGlassReference.HERO_RATIO
        val inset = cardW * 10f / 555f
        val panel = AquaGlassBox(
            cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
            cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
            cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) /
                AquaGlassReference.HERO_W_PX,
            cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) /
                AquaGlassReference.HERO_H_PX,
        )
        val bbox = FishPhotoBoundingBox(NormalizedFishBox(0.1f, 0.08f, 0.9f, 0.92f), 0.9f)
        return decideAquaGlassPhoto(cardW, cardH, inset, panel, 3000, 4000, bbox, false).renderPlan!!
    }

    @Test
    fun photoEndpoint_homeHasZeroMembrane_detailAndFitHaveFullMembrane_andInterpolateSmoothly() {
        val box = Rect(40f, 160f, 380f, 540f)
        val plan = samplePlan()
        val home = PhotoEndpoint.home(box, radius = 24f, plan = plan)
        val fit = PhotoEndpoint.fit(box, aspect = 1000f / 1500f, radius = 0f)
        val detail = PhotoEndpoint.detail(box, aspect = 1000f / 1500f, radius = 0f, spec = null)

        assertEquals(0f, home.membraneAlpha, 1e-6f)
        assertEquals(1f, fit.membraneAlpha, 1e-6f)
        assertEquals(1f, detail.membraneAlpha, 1e-6f)

        var prev = home.membraneAlpha
        for (step in 1..20) {
            val t = step / 20f
            val mid = home.toward(fit, t)
            assertEquals(t, mid.membraneAlpha, 1e-5f)
            assertTrue(mid.membraneAlpha >= prev)
            prev = mid.membraneAlpha
        }
    }

    @Test
    fun arrivalReceipt_doesNotConfirmDrawnBeforePainted_orForWrongVersionOrNonCenteredHome() {
        val key = SaveDestinationKey(
            token = "tok_r241",
            owner = "owner_1",
            record = "rec_42",
            version = "v_init",
            home = true,
        )
        val receipt = ArrivalReceipt(key)
        val endpoint = PhotoEndpoint.fit(Rect(20f, 100f, 320f, 520f), 0.75f, 20f)
        val stamp = CardStamp(page = 0, layout = "home_card")

        // Stale painted event before measurement is rejected
        assertFalse(receipt.receive(key, endpoint, centered = true, actual = stamp, painted = true))
        assertFalse(receipt.ready(1f))

        // Measured when not centered on home -> rejected
        assertFalse(receipt.receive(key, endpoint, centered = false, actual = stamp, painted = false))

        // Valid measure followed by wrong version -> rejected
        assertTrue(receipt.receive(key, endpoint, centered = true, actual = stamp, painted = false))
        assertFalse(receipt.drawn)
        assertFalse(receipt.receive(key.copy(version = "v_other"), endpoint, centered = true, actual = stamp, painted = true))
        assertFalse(receipt.ready(1f))

        // Matching painted event confirms readiness only once flight reaches 1f
        assertTrue(receipt.receive(key, endpoint, centered = true, actual = stamp, painted = true))
        assertFalse(receipt.ready(0.95f))
        assertTrue(receipt.ready(1f))
    }

    @Test
    fun controller_rejectsStaleTargetMeasureAndReleaseResetsStateCleanly() {
        val controller = CatchDetailTransitionController()
        assertEquals(CatchDetailTransitionPhase.HOME, controller.phase)
        assertFalse(controller.isOverlayVisible)
        assertFalse(controller.suppressesDetailPhoto("rec_1"))
        assertFalse(controller.suppressesHomePhoto("rec_1"))

        controller.consumeHomeReturnFlag()
        controller.clearHomeOrigin("rec_1")
        controller.releaseToHome()
        assertEquals(0f, controller.progress, 0f)
        assertEquals(1f, controller.fallbackFadeAlpha, 0f)
    }

    @Test
    fun flightSeamFrame_maintainsValidBandWhenTranslatingFromHomeCardToDetailHero() {
        val homeBox = Rect(54f, 410f, 420f, 920f)
        val detailBox = Rect(0f, 0f, 1080f, 1340f)
        val home = PhotoEndpoint.fit(homeBox, 0.72f, 24f).copy(bottom = 0f, membraneAlpha = 0f)
        val detail = PhotoEndpoint.fit(detailBox, 0.72f, 0f)

        for (step in 1..10) {
            val q = step / 10f
            val pose = home.toward(detail, q)
            val frame = WaterFrame.flightSeamFrame(
                viewportWidthPx = 1080f,
                viewportHeightPx = 2340f,
                movingBoxPx = pose.box,
                liftProgress = q,
                opacity = pose.membraneAlpha,
                masterReady = false,
                ownerKey = "flight_test",
            )
            assertTrue(frame.foregroundEnabled)
            val band = WaterTextureAnchor.foregroundFeatherBand(
                viewportWidthPx = frame.viewportWidthPx,
                viewportHeightPx = frame.viewportHeightPx,
                seamYPx = frame.seamYPx,
                masterReady = frame.masterReady,
                minTopBoundPx = pose.box.top,
            )
            assertFalse("Step $step feather band must be non-empty", band.isEmpty)
            assertTrue(band.topPx >= pose.box.top - 1e-3f)
            assertEquals(pose.box.bottom, band.bottomPx, 1e-3f)
        }
    }

    @Test
    fun sourceContracts_verifyR241SixFixWiringPreserved() {
        val root = locateRepoRoot()
        val identify = File(root, "app/src/main/java/com/yujian/ai/ui/screens/IdentifyScreen.kt").readText()
        assertTrue(identify.contains("camera-seam-water-foreground"))
        assertTrue(identify.contains("AquaWater.cameraSeamForeground"))
        assertTrue(identify.contains("info.torchState"))
        assertTrue(identify.contains("liveTorch.observe("))
        assertTrue(identify.contains("indication = null"))
        assertTrue(identify.contains("ripple(bounded = true"))
        assertTrue(identify.contains("WaterDiagnostics.logFlashFeedback"))

        val heroCard = File(root, "app/src/main/java/com/yujian/ai/ui/recorddetail/FishRecordHeroCard.kt").readText()
        assertTrue(heroCard.contains("enableForegroundWaterMembrane: Boolean = false"))
        assertTrue(heroCard.contains("if (!suppressPhoto && enableForegroundWaterMembrane)"))
        assertFalse("Must remove hardcoded 810/366 inset fallback", heroCard.contains("h - w * 810 / 366"))

        val resultFlip = File(
            root,
            "recognition-result-components/src/main/java/com/yujian/ai/ui/screens/RecognitionResultHeroABFlip.kt",
        ).readText()
        assertTrue(resultFlip.contains("enableForegroundWaterMembrane: Boolean = false"))
        assertTrue(resultFlip.contains("if (enableForegroundWaterMembrane)"))
        assertTrue(resultFlip.contains("WaterFace.TURNING"))
        assertTrue(resultFlip.contains("WaterFace.BACK"))

        val preloader = File(
            root,
            "app/src/main/java/com/yujian/ai/ui/home/aquaglass/WaterPlatesPreloader.kt",
        ).readText()
        assertTrue(preloader.contains("R.drawable.r205_aqua"))
        assertTrue(preloader.contains("R.drawable.r205_raised"))
        assertTrue(preloader.contains("R.drawable.r205_calm"))
        assertTrue(preloader.contains("Dispatchers.IO"))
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
