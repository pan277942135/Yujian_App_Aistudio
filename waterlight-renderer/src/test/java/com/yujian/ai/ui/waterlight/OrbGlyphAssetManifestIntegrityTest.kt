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
