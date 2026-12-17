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
        val source = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHeroCard.kt",
        ).readText()
        // Wave plate: exactly one composeWave per miss (it is the only call that writes the panel).
        assertEquals(1, Regex("programs\\.composeWave\\(").findAll(source).count())
        // F01: the wave program samples C0 (the pure photo snapshot) on BOTH paths — the cache-hit
        // path must never feed C1 back into the wave, which is what caused the double refraction.
        assertEquals(1, Regex("prepareWaveHardware\\(").findAll(source).count())
        assertTrue(source.contains("prepareWaveHardware(maps, c0Snap"))
        assertFalse(source.contains("prepareWaveHardware(maps, cached.c1"))
        // Frame: exactly one call site applies the frame shader (inside bindOptics), reached once per
        // composed layer — hit path and miss path each call it a single time, never twice for one C1.
        assertEquals(1, Regex("programs\\.prepareFrame\\(").findAll(source).count())
        assertEquals(1, Regex("fun bindOptics\\(").findAll(source).count())
        assertEquals(2, Regex("= bindOptics\\(").findAll(source).count())
        // The frame shader Canvas draws through drawFrame once per composition.
        assertEquals(1, Regex("cardPrograms!!\\.drawFrame\\(").findAll(source).count())
    }

    @Test fun shaderFailureOrMissingMapDegradesToExactlyOneFallback() {
        val source = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHeroCard.kt",
        ).readText()
        // A failed frame shader draws the frozen RGBA frame once in the same Canvas, and the
        // non-shader branch also draws it once — the two branches are mutually exclusive
        // (`if (drawFrameShader) ... else ...`) so a frame is never double-drawn.
        assertTrue(source.contains("if (!ok) {"))
        assertTrue(source.contains("if (drawFrameShader) {"))
        // The C1 (wave output) branch and the C0 fallback branch are an if/else pair: a card is
        // either showing the composed C1 or the frozen wave fallback, never both.
        val c1BranchIndex = source.indexOf("val c1 = c1Bitmap")
        val elseIndex = source.indexOf("// C0 not snapshotted yet", c1BranchIndex)
        assertTrue("C0 fallback must live in the else branch of the C1 check", elseIndex > c1BranchIndex)
        assertTrue(source.contains("testTag(\"aqua-home-wave-fallback\")"))
        // Programs are constructed inside runCatching: a compile failure yields null programs and
        // takes the single fallback path (`programs == null` -> c1 = c0 -> frameBound = false).
        assertTrue(source.contains("runCatching { AquaGlassCardPrograms("))
        assertTrue(source.contains("if (programs == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {"))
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
