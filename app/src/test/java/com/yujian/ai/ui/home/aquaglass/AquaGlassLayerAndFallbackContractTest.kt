package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * KF00 V2.2 R2 — layer/fallback contracts that are provable without a device:
 *  - R2-03 : B0 is materialised once per valid render cycle; B1–B3 read the materialised result;
 *            a bubble never re-runs the full background shader while B0 exists.
 *  - R2-02 : the wave plate and the outer frame are each drawn exactly once per composed card;
 *            a shader compile failure or a missing raw map degrades to ONE fallback, never a
 *            double-drawn stack (shader output + fallback at the same time).
 */
class AquaGlassLayerAndFallbackContractTest {

    // ---- R2-03: B0→B3 policy ---------------------------------------------------------
    @Test fun bubbleSamplesMaterialisedBaseAndNeverReRunsBackground() {
        // B0 exists: bubbles sample it; the legacy direct-background run is forbidden.
        assertTrue(AquaGlassLayerPolicy.bubbleSamplesMaterialisedBase(true, true))
        assertFalse(AquaGlassLayerPolicy.bubbleMayReRunBackground(true, true))
        // B0 absent but shader compiled: legacy direct path is the explicit fallback only.
        assertFalse(AquaGlassLayerPolicy.bubbleSamplesMaterialisedBase(true, false))
        assertTrue(AquaGlassLayerPolicy.bubbleMayReRunBackground(true, false))
        // No compiled background shader: bubble draws its RGBA map, no shader run at all.
        assertFalse(AquaGlassLayerPolicy.bubbleSamplesMaterialisedBase(false, false))
        assertFalse(AquaGlassLayerPolicy.bubbleMayReRunBackground(false, false))
    }

    @Test fun b0IsMaterialisedExactlyOncePerRenderCycle() {
        assertTrue(AquaGlassLayerPolicy.materialisesOncePerRenderCycle(1L))
        assertFalse(AquaGlassLayerPolicy.materialisesOncePerRenderCycle(0L))
        assertFalse(AquaGlassLayerPolicy.materialisesOncePerRenderCycle(2L))
        val programs = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassOptics.kt",
        ).readText()
        // One background pass per draw() call: the counter increments once inside draw().
        assertEquals(1, Regex("b0RenderPasses\\+\\+").findAll(programs).count())
        val backdrop = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHomeScreen.kt",
        ).readText()
        // The production backdrop asks the policy, so the "never re-run" contract is enforced
        // in the real bubble loop (not only asserted in a test).
        assertTrue(backdrop.contains("AquaGlassLayerPolicy.bubbleSamplesMaterialisedBase("))
    }

    @Test fun productionBubbleLoopSamplesTheShaderReturnedByTheSingleBackgroundPass() {
        val backdrop = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHomeScreen.kt",
        ).readText()
        // The bubble loop must consume `backgroundShader` (the materialised B0) — the exact shader
        // returned by program.draw — not re-invoke a per-bubble background configure/draw.
        assertTrue(backdrop.contains("program.bind("))
        assertTrue(backdrop.contains("background = backgroundShader"))
        // `program.draw(this, viewport)` (the single background pass) appears exactly once.
        assertEquals(1, Regex("program\\.draw\\(this, viewport\\)").findAll(backdrop).count())
        // No second background configure inside the bubble forEach body.
        val bubbleLoop = backdrop.substringAfter("AquaGlassBubbles.forEach").substringBefore("internal fun Bitmap")
        assertFalse(bubbleLoop.contains("program.configure("))
    }

    // ---- R2-02: single wave plate + single outer frame + one fallback -----------------
    @Test fun heroCardDrawsWavePlateOnceAndFrameOncePerComposedLayer() {
        for (ready in listOf(false, true)) {
            for (accelerated in listOf(false, true)) {
                val pass = aquaGlassMaterialPass(ready, accelerated)
                assertEquals(1, pass.commands.count { it == AquaGlassMaterialCommand.PANEL })
                assertEquals(1, pass.commands.count { it == AquaGlassMaterialCommand.EDGE })
            }
        }
    }

    @Test fun shaderFailureOrMissingMapDegradesToExactlyOneFallback() {
        assertEquals(AquaGlassMaterialPath.CANVAS, aquaGlassMaterialPass(false, true).path)
        assertEquals(AquaGlassMaterialPath.CANVAS, aquaGlassMaterialPass(true, false).path)
        assertEquals(AquaGlassMaterialPath.AGSL, aquaGlassMaterialPass(true, true).path)
    }

    @Test fun missingRawMapPolicyAlwaysDegradesToARasterFallbackNeverSilently() {
        AquaGlassRawMapTable.bindings.forEach { row ->
            assertTrue(
                "missing policy for ${row.assetId} must name its fallback",
                row.missingPolicy.contains("RASTER_FALLBACK"),
            )
        }
    }

    // ---- R3 card info: location removed; chevron stays a real vector ----------------------
    @Test fun r3RemovesLocationUiButKeepsFormalChevron() {
        // The frozen location asset may remain in the pack, but the hero card must no longer wire it.
        val chevron = java.io.File("src/main/res/drawable/all_chevron_v12.xml")
        assertTrue("all_chevron_v12.xml must exist", chevron.isFile)
        val hero = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHeroCard.kt",
        ).readText()
        assertFalse("R3 deletes the location icon call site", hero.contains("location_dot_v12"))
        assertFalse("R3 deletes the location test tag", hero.contains("aqua-home-hero-location-dot"))
        assertFalse("R3 deletes the location text slot", hero.contains("aqua-home-hero-metadata"))
        assertFalse("R3 does not render an achievement badge row", hero.contains("aqua-home-hero-badge"))
        // Weight/length symmetric columns and the date remain.
        assertTrue(hero.contains("\"aqua-home-hero-weight\""))
        assertTrue(hero.contains("\"aqua-home-hero-length\""))
        assertTrue(hero.contains("\"aqua-home-hero-date\""))
        val screen = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHomeScreen.kt",
        ).readText()
        assertTrue(screen.contains("R.drawable.all_chevron_v12"))
    }
}
