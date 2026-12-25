package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class R254ContinuationWaterlightTest {

    private fun readRepoFile(path: String): String {
        val candidates = listOf(File(path), File("..", path))
        val target = candidates.firstOrNull { it.isFile }
            ?: error("Missing file: $path (cwd=${File(".").absolutePath})")
        return target.readText()
    }

    @Test
    fun heroCardRestoresOuterWaterEdgeGatedOnVisibleDrawnPhoto() {
        val hero = readRepoFile("app/src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHeroCard.kt")
        val outerWaterEdgeIdx = hero.indexOf(".waterEdge(")
        val clipBoxIdx = hero.indexOf(".clip(RoundedCornerShape((geometry.radius / density.density).dp))")
        assertTrue("AquaGlassHeroCard must re-attach .waterEdge(...)", outerWaterEdgeIdx > 0)
        assertTrue(".waterEdge must sit strictly outside the rounded clip container", outerWaterEdgeIdx < clipBoxIdx)
        assertTrue("waterEdge must use designWidth = 270f", hero.contains("designWidth = 270f"))
        assertTrue("waterEdge must gate on !suppressPhoto && !inFlight", hero.contains("centered && !suppressPhoto && !inFlight"))
        assertTrue("waterEdge must gate on actual drawn photo receipt", hero.contains("finalPhotoReceipt.get() != null"))
    }

    @Test
    fun landingStartsOnceAfterVisibleDrawAndDoesNotReplay() {
        val key = SaveDestinationKey("tok", "user:1", "rec1", "v1", home = true)
        val stamp = CardStamp(0, "geom1")
        val landing = Landing(key, stamp, createdAtMs = 1_000L)

        assertFalse(landing.started)
        assertFalse(landing.tick(1_050L))
        assertEquals(0L, landing.elapsed)

        assertTrue(landing.ensureStarted(1_100L))
        assertTrue(landing.started)
        assertTrue(landing.tick(1_240L))
        assertEquals(140L, landing.elapsed)
        assertEquals(1f, ArrivalMotion.light(landing.elapsed), 0.0001f)

        // Second ensureStarted must never rewind the clock.
        assertTrue(landing.ensureStarted(1_500L))
        assertTrue(landing.tick(1_680L))
        assertEquals(580L, landing.elapsed)
        assertEquals(0f, ArrivalMotion.light(landing.elapsed), 0.0001f)
        assertTrue("Waterlight must settle cleanly within 900ms", ArrivalMotion.WATER_EDGE_DURATION_MS <= 900L)

        // Completed landing never matches or restarts on recomposition / refresh.
        landing.complete()
        assertFalse(landing.matches("user:1", "rec1", "v1", true, stamp))
        assertFalse(landing.ensureStarted(2_000L))
        assertFalse(landing.tick(2_100L))

        val cancelled = Landing(key, stamp, createdAtMs = 2_500L)
        cancelled.cancelled = true
        assertFalse(cancelled.matches("user:1", "rec1", "v1", true, stamp))
        assertFalse(cancelled.ensureStarted(3_000L))
    }

    @Test
    fun homeBottomWaterWaveAndR254StaticBackdropRemainIntact() {
        val home = readRepoFile("app/src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHomeScreen.kt")
        assertTrue(
            "Home bottom wave must stay on its independent 540ms decay",
            home.contains("(1f - landing.elapsed / 540f).coerceIn(0f, 1f)"),
        )
        val liveCrystal = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/LiveCrystal.kt")
        assertFalse("Hardcoded 0.69f looping bright white ring must be removed", liveCrystal.contains(", .69f, false"))
        assertTrue("LiveCrystal must read ShutterWaterWaveController", liveCrystal.contains("ShutterWaterWaveController.fineRippleSample"))

        val reveal = readRepoFile("recognition-ui/src/main/java/com/yujian/ai/ui/recognition/v3/FishScanRevealOverlay.kt")
        assertTrue("Formal reveal shutter must use frozen R24FineRipple", reveal.contains("R24FineRipple.sample("))
        assertFalse("Formal reveal shutter must not pass thick WaterRelief.Spec", reveal.contains("WaterRelief.Spec"))
    }
}
