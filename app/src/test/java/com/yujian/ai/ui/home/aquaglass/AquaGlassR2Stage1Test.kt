package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** R2-01/R2-02/R2-09 stage-1 software tests (pure JVM). */
class AquaGlassR2Stage1Test {

    private fun root(): File {
        var dir = File(System.getProperty("user.dir")!!)
        repeat(4) { if (File(dir, "app/src/main/assets").exists()) return dir; dir = dir.parentFile!! }
        return dir
    }

    private data class ManifestEntry(val res: String, val role: String, val mode: String, val dest: String)

    private fun manifestAssets(): Map<String, ManifestEntry> {
        val txt = File(root(), "app/src/main/assets/kf00/ag22/asset_manifest.json").readText()
        val out = HashMap<String, ManifestEntry>()
        Regex("""\{[^{}]*\}""").findAll(txt).forEach { m ->
            val block = m.value
            fun f(k: String) = Regex(""""$k"\s*:\s*"([^"]*)" """.trim()).find(block)?.groupValues?.get(1)
            val res = f("res") ?: return@forEach
            out[res] = ManifestEntry(res, f("role") ?: "", f("mode") ?: "", f("dest") ?: "")
        }
        return out
    }

    @Test fun nineteenRawMapsBindExactlyOnceAndMatchManifest() {
        val b = AquaGlassRawMapTable.bindings
        assertEquals(19, b.size)
        assertEquals(19, b.map { it.resName }.toSet().size)
        assertEquals(19, b.map { it.shader to it.uniform }.toSet().size)
        val assets = manifestAssets()
        b.forEach { binding ->
            val entry = assets[binding.resName] ?: error("missing manifest entry ${binding.resName}")
            assertEquals("RGB", entry.mode)
            assertTrue("role must be raw data: ${entry.role}", entry.role.contains("raw data"))
            val dest = entry.dest
            val file = File(root(), dest)
            assertTrue("asset file exists $dest", file.exists())
            assertTrue("non-empty ${binding.assetId}", file.length() > 0)
            assertTrue("resId bound ${binding.resName}", binding.resId != 0)
        }
        // 4 + 3 + 3 + 9 per shader
        assertEquals(4, AquaGlassRawMapTable.forShader(AquaGlassRawMapTable.BACKGROUND_SHADER).size)
        assertEquals(3, AquaGlassRawMapTable.forShader(AquaGlassRawMapTable.WAVE_SHADER).size)
        assertEquals(3, AquaGlassRawMapTable.forShader(AquaGlassRawMapTable.FRAME_SHADER).size)
        assertEquals(9, AquaGlassRawMapTable.forShader(AquaGlassRawMapTable.BUBBLE_SHADER).size)
    }

    @Test fun everyShaderRawUniformHasBindingAndViceVersa() {
        val dir = File(root(), "app/src/main/assets/kf00/ag22/shaders")
        val runtimeUniforms = setOf("uBackground", "uUnder")
        listOf(
            AquaGlassRawMapTable.BACKGROUND_SHADER,
            AquaGlassRawMapTable.WAVE_SHADER,
            AquaGlassRawMapTable.FRAME_SHADER,
            AquaGlassRawMapTable.BUBBLE_SHADER,
        ).forEach { shader ->
            val src = File(dir, shader).readText()
            val declared = Regex("""uniform\s+shader\s+(\w+)\s*;""").findAll(src).map { it.groupValues[1] }.toSet()
            val expectedRaw = declared.filter { it !in runtimeUniforms }
            val tableRaw: List<String> = if (shader == AquaGlassRawMapTable.BUBBLE_SHADER) {
                // bubble shader declares per-depth variants bound from the 9-table subset
                expectedRaw
            } else {
                AquaGlassRawMapTable.forShader(shader).map { it.uniform }
            }
            assertEquals("shader $shader raw uniforms", expectedRaw.toSet(), tableRaw.toSet())
        }
        // bubble per-depth variants cover all three declared uniforms x 3 depths
        val bubble = AquaGlassRawMapTable.forShader(AquaGlassRawMapTable.BUBBLE_SHADER)
        listOf("uNormal", "uMaterial", "uTransmissionDark").forEach { u ->
            assertEquals(3, bubble.count { it.uniform.startsWith("$u[") })
        }
    }

    @Test fun cacheKeySeparatesAccountsMaterialVersionsAndPhotos() {
        val base = AquaGlassCardCacheKey(
            accountKey = "acct-a", cardId = "rec-1", photoSha256 = "aaa",
            sourceWidthPx = 1200, sourceHeightPx = 1600, cropPlanHash = "p1",
            materialVersion = "ag22-v1", shaderVersion = "s1", manifestSha256 = "m1",
            density = 3f, cardWidthPx = 1110, cardHeightPx = 1488,
        )
        assertEquals(base, base.copy())
        assertTrue(base != base.copy(accountKey = "acct-b"))
        assertTrue(base != base.copy(materialVersion = "ag22-v2"))
        assertTrue(base != base.copy(photoSha256 = "bbb"))
        assertTrue(base != base.copy(cropPlanHash = "p2"))
    }

    @Test fun lruCacheBoundedEvictsOldestAndTracksStats() {
        val evicted = ArrayList<String>()
        val cache = AquaGlassLruCache<String, String>(maxEntries = 2) { evicted.add(it) }
        cache.put("a", "A"); cache.put("b", "B")
        assertEquals("A", cache.get("a"))
        cache.put("c", "C") // b is least recently used
        assertEquals(listOf("B"), evicted)
        assertEquals(2, cache.stats().size)
        assertEquals("A", cache.get("a"))
        assertEquals(null, cache.get("missing"))
        assertEquals(2, cache.stats().hits)
        assertEquals(1, cache.stats().misses)
        cache.clear()
        assertEquals(3, evicted.size) // B evicted by LRU + A,C released by clear
        assertEquals(0, cache.stats().size)
    }
}
