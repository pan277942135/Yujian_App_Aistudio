package com.yujian.ai.ui.waterlight

import com.example.waterworld.transition.OrbGlyphTextMaskFactory
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Regression contract for the `GLYPH_MASK_BUILD_FAILED: Frozen font coverage must route 鮰 to Noto
 * Sans SC` failure that aborted the whole Orb-to-Glyph runtime on device.
 *
 * Root cause: `loadGlyphFontMapping` hard-asserted on one character (`鮰`) that the frozen matrix
 * deliberately does not contain, so every mask build threw and every species failed prewarm.
 * A coverage gap must degrade to the wide Noto face and stay auditable, never abort the runtime.
 */
class OrbGlyphFontCoverageFallbackTest {
    @Test fun mappingNoLongerHardAssertsOnASingleCharacter() {
        val source = moduleFile(
            "waterlight-renderer/src/main/java/com/example/waterworld/transition/OrbGlyphTextMaskFactory.kt",
        ).readText()
        assertFalse(
            "the frozen-font mapping must not hard-abort on one character again",
            source.contains("require(result[\"鮰\"]"),
        )
        assertTrue(source.contains("fun resolveGlyphFont("))
        assertTrue(source.contains("const val FALLBACK_FONT"))
    }

    @Test fun everyCatalogCharacterResolvesToARealFrozenFont() {
        val mapping = matrixMapping()
        val classMap = JSONObject(moduleFile("app/src/main/assets/class_map.json").readText())
        val rows = classMap.getJSONArray("classes")
        val fallbacks = mutableListOf<String>()
        for (index in 0 until rows.length()) {
            val name = rows.getJSONObject(index).getString("common_name_zh")
            name.forEach { character ->
                val (font, usedFallback) = OrbGlyphTextMaskFactory.resolveGlyphFont(mapping, character.toString())
                if (usedFallback) fallbacks.add("$name/$character")
                assertTrue(
                    "resolved font $font for $character is not packaged",
                    moduleFile("waterlight-renderer/src/main/assets/fonts/$font").isFile,
                )
            }
        }
        assertEquals("catalog characters must come from the frozen matrix, not the fallback: $fallbacks", emptyList<String>(), fallbacks)
    }

    @Test fun unmappedCharacterFallsBackToNotoInsteadOfThrowing() {
        val mapping = matrixMapping()
        assertEquals(false, mapping.containsKey("鮰"))
        val (font, usedFallback) = OrbGlyphTextMaskFactory.resolveGlyphFont(mapping, "鮰")
        assertEquals(OrbGlyphTextMaskFactory.FALLBACK_FONT, font)
        assertTrue(usedFallback)
        assertTrue(
            "fallback font must be packaged",
            moduleFile("waterlight-renderer/src/main/assets/fonts/${OrbGlyphTextMaskFactory.FALLBACK_FONT}").isFile,
        )
    }

    @Test fun frozenFontDirectoryHoldsEveryReferencedFont() {
        val fonts = moduleFile("waterlight-renderer/src/main/assets/fonts").listFiles()
            ?.filter { it.extension == "ttf" }?.map { it.name }?.toSet() ?: emptySet()
        val referenced = matrixMapping().values.toSet()
        assertTrue("no frozen fonts found", fonts.isNotEmpty())
        referenced.forEach { font ->
            assertTrue("font $font is referenced by the matrix but missing", font in fonts)
        }
        assertTrue(OrbGlyphTextMaskFactory.FALLBACK_FONT in fonts)
    }

    private fun matrixMapping(): Map<String, String> {
        val coverage = JSONObject(
            moduleFile("waterlight-renderer/src/main/assets/transition_contracts/glyph_coverage_matrix.json").readText(),
        )
        val species = coverage.getJSONArray("species")
        val result = LinkedHashMap<String, String>()
        for (index in 0 until species.length()) {
            val characters = species.getJSONObject(index).getJSONArray("characters")
            for (characterIndex in 0 until characters.length()) {
                val row = characters.getJSONObject(characterIndex)
                result[row.getString("character")] = row.getString("selectedFont")
            }
        }
        return result
    }

    private fun moduleFile(relative: String): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
        val repoRoot = requireNotNull(candidates.firstOrNull { File(it, "app/src/main").exists() }) {
            "Could not resolve repository root from ${System.getProperty("user.dir")}"
        }
        return File(repoRoot, relative)
    }
}