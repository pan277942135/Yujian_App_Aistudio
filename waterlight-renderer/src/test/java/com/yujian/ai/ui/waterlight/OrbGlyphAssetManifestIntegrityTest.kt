package com.yujian.ai.ui.waterlight

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Runtime contract for the frozen glyph/visual execution assets.
 *
 * `OrbGlyphVisualExecutionResources.load` verifies every asset's exact bytes against the
 * `productionSha256` / `bytes` recorded in `PRODUCTION_ASSET_MANIFEST.json` and aborts with
 * `VISUAL_RESOURCE_SHA_MISMATCH` on any drift. A CRLF checkout is enough to break that gate,
 * which silently disables the whole Orb-to-Glyph execution path on device. These assertions fail
 * the build instead of failing at runtime.
 */
class OrbGlyphAssetManifestIntegrityTest {
    @Test fun everyManifestAssetMatchesItsPinnedBytesAndSha256() {
        val root = moduleFile("waterlight-renderer/src/main/assets")
        val manifest = JSONObject(File(root, "transition_visual_execution/v1_1/PRODUCTION_ASSET_MANIFEST.json").readText())
        assertEquals("water-world-v21-production-asset-manifest/1.0", manifest.getString("schema"))
        assertEquals("WATER_WORLD_V21_P0_02_R1_1", manifest.getString("resourceVersion"))
        val rows = manifest.getJSONArray("assets")
        assertEquals(14, rows.length())
        assertEquals(rows.length(), manifest.getInt("assetCount"))

        val seenIds = mutableSetOf<String>()
        for (index in 0 until rows.length()) {
            val row = rows.getJSONObject(index)
            val id = row.getString("resourceId")
            assertTrue("duplicate resourceId $id", seenIds.add(id))
            assertEquals("WATER_WORLD_V21_P0_02_R1_1", row.getString("resourceVersion"))
            val file = File(root, row.getString("productionPath"))
            assertTrue("missing asset $id at ${file.path}", file.isFile)
            val payload = file.readBytes()
            assertEquals("byte size drift for $id", row.getLong("bytes"), payload.size.toLong())
            assertEquals("sha256 drift for $id", row.getString("productionSha256"), sha256(payload))
            if (file.extension == "json") {
                assertFalse(
                    "CRLF bytes break the runtime SHA gate for $id",
                    payload.containsCrlf(),
                )
            }
        }
    }

    @Test fun resourceLoaderKeepsTheRuntimeShaGate() {
        val source = moduleFile(
            "waterlight-renderer/src/main/java/com/example/waterworld/transition/OrbGlyphVisualExecutionResources.kt",
        ).readText()
        assertTrue(source.contains("verifySha256(id, payload, expected)"))
        assertTrue(source.contains("VISUAL_RESOURCE_SHA_MISMATCH"))
        assertTrue(source.contains("VISUAL_RESOURCE_SIZE_MISMATCH"))
    }

    @Test fun productionClassifierMapMatchesEveryGlyphNameAndFontBinding() {
        val classifier = JSONObject(moduleFile("app/src/main/assets/class_map.json").readText())
        val classRows = classifier.getJSONArray("classes")
        val coverage = JSONObject(moduleFile("waterlight-renderer/src/main/assets/transition_contracts/glyph_coverage_matrix.json").readText())
        val speciesRows = coverage.getJSONArray("species")
        val runtimeContract = JSONObject(moduleFile("waterlight-renderer/src/main/assets/transition_contracts/orb_glyph_runtime_contract_v2.json").readText())
        val glyphContract = runtimeContract.getJSONObject("glyph")
        val hashes = glyphContract.getJSONObject("fontAssetSha256")
        val overrides = glyphContract.getJSONObject("characterFontOverride")
        assertEquals(15, classRows.length())
        assertEquals(classRows.length(), speciesRows.length())
        assertEquals(
            sha256(moduleFile("app/src/main/assets/class_map.json").readBytes()),
            coverage.getJSONObject("sourceClassMap").getString("sha256"),
        )

        for (index in 0 until classRows.length()) {
            val classifierRow = classRows.getJSONObject(index)
            val coverageRow = speciesRows.getJSONObject(index)
            val displayName = classifierRow.getString("common_name_zh")
            assertEquals(index, classifierRow.getInt("class_index"))
            assertEquals(index, coverageRow.getInt("classIndex"))
            assertEquals(classifierRow.getString("species_key"), coverageRow.getString("speciesKey"))
            assertEquals(displayName, coverageRow.getString("displayNameZh"))
            assertTrue(coverageRow.getBoolean("complete"))
            val characters = coverageRow.getJSONArray("characters")
            assertEquals(displayName.length, characters.length())
            for (characterIndex in displayName.indices) {
                val character = displayName[characterIndex].toString()
                val row = characters.getJSONObject(characterIndex)
                assertEquals(character, row.getString("character"))
                assertEquals("U+${character[0].code.toString(16).uppercase().padStart(4, '0')}", row.getString("codepoint"))
                val expectedFont = overrides.optString(character, "MaShanZheng-Regular.ttf")
                assertEquals(expectedFont, row.getString("selectedFont"))
                val fontFile = moduleFile("waterlight-renderer/src/main/assets/fonts/${row.getString("selectedFont")}")
                assertTrue("missing selected font ${fontFile.path}", fontFile.isFile)
                assertEquals(hashes.getString(row.getString("selectedFont")), sha256(fontFile.readBytes()))
            }
        }
    }

    private fun ByteArray.containsCrlf(): Boolean = String(this, Charsets.ISO_8859_1).contains("\r\n")

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun moduleFile(relative: String): File {
        val candidates = listOf(File("."), File(".."), File("../.."))
        val repoRoot = requireNotNull(candidates.firstOrNull { File(it, "app/src/main").exists() }) {
            "Could not resolve repository root from ${System.getProperty("user.dir")}"
        }
        return if (relative.isBlank()) repoRoot else File(repoRoot, relative)
    }
}
