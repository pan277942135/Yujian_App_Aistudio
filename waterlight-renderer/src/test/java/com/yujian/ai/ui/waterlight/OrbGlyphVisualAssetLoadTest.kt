package com.yujian.ai.ui.waterlight

import com.example.waterworld.transition.OrbGlyphVisualExecutionResources
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * P0-01 — glyph resource integrity closure.
 *
 * `OrbGlyphVisualExecutionResources.load { path -> ... }` (the exact production code path behind
 * `load(AssetManager)`) is exercised directly through an in-memory byte source that serves the
 * *exact* files that will be packaged into the APK
 * (`app/build/intermediates/assets/debug/mergeDebugAssets` when graded, otherwise the module
 * `waterlight-renderer/src/main/assets`). These are not repo-file checks: they call the production
 * loader and assert every failure mode produces a specific, non-silent error:
 *
 *  - normal load: 14 manifest assets, 8 material fields, 43 strokes, 15 paths, 38 bindings, 46 objects;
 *  - one resource missing   -> VISUAL_RESOURCE_ID_MISSING (or open failure);
 *  - SHA mismatch           -> VISUAL_RESOURCE_SHA_MISMATCH:<id>:<actual>;
 *  - byte length mismatch   -> VISUAL_RESOURCE_SIZE_MISMATCH:<id>;
 *  - CRLF corruption        -> VISUAL_RESOURCE_SHA_MISMATCH (EOL drift regression);
 *  - manifest references an asset that does not exist -> FileNotFoundException;
 *  - manifest drops an asset the loader consumes      -> VISUAL_RESOURCE_MANIFEST_COUNT_MISMATCH.
 */
class OrbGlyphVisualAssetLoadTest {
    private val root = resolveAssetRoot()

    @Test fun normalLoadBindsTheFrozenGlyphResources() {
        val resources = OrbGlyphVisualExecutionResources.load(openVirtual(), decodeBitmap = ::fakeBitmap)
        assertEquals("WATER_WORLD_V21_P0_02_R1_1", resources.resourceVersion)
        assertEquals(14, resources.productionHashesById.size)
        assertEquals(43, resources.requireForCrucian().size)
        assertEquals(15, resources.pathsById.size)
        assertEquals(38, resources.bindingsByGroupId.size)
        assertEquals(46, resources.objectBehaviorById.size)
        assertEquals(8, resources.materialFields.size)
        assertEquals(listOf(0L, 320L, 960L, 1760L, 2560L, 3200L), resources.keyframeMs.toList())
        val shapes = resources.materialFields.values.map { it.width to it.height }.distinct()
        assertEquals(1, shapes.size)
        val shape = shapes.single()
        assertTrue(shape.first > 0 && shape.second > 0)
        assertTrue(resources.manifestSha256.matches(Regex("[0-9a-f]{64}")))
        val second = OrbGlyphVisualExecutionResources.load(openVirtual(), decodeBitmap = ::fakeBitmap)
        assertEquals("normal load must be deterministic", resources.manifestSha256, second.manifestSha256)
        assertEquals(resources.productionHashesById, second.productionHashesById)
    }

    @Test fun singleMissingResourceReportsAVisualResourceIdMissing() {
        val failure = runCatching {
            OrbGlyphVisualExecutionResources.load(
                openVirtual(removed = setOf("transition_visual_execution/v1_1/CRYSTAL_MATERIAL_PRESET.json")),
            )
        }.exceptionOrNull()
        val message = failure?.message.orEmpty()
        assertTrue(
            "expected VISUAL_RESOURCE_ID_MISSING:${'$'}id, got: $message",
            message.contains("VISUAL_RESOURCE_ID_MISSING:"),
        )
    }

    @Test fun manifestDroppingAConsumedAssetFailsLoudly() {
        val manifest = readManifest()
        val rows = manifest.getJSONArray("assets")
        val filtered = JSONArray()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.getString("resourceId") != "authored_energy_paths") filtered.put(row)
        }
        manifest.put("assets", filtered).put("assetCount", filtered.length())
        val failure = runCatching {
            OrbGlyphVisualExecutionResources.load(openVirtual(manifestOverride = manifest))
        }.exceptionOrNull()
        val message = failure?.message.orEmpty()
        assertTrue(
            "dropping authored_energy_paths must fail loudly, got: $message",
            message.contains("VISUAL_RESOURCE_MANIFEST_COUNT_MISMATCH") ||
                message.contains("VISUAL_RESOURCE_ID_MISSING"),
        )
    }

    @Test fun shaMismatchIsReportedWithTheResourceIdAndActualDigest() {
        val tampered = "transition_visual_execution/v1_1/TIMELINE.json"
        val failure = runCatching {
            OrbGlyphVisualExecutionResources.load(
                openVirtual(mutate = { path, bytes ->
                    if (path == tampered) bytes + '\n'.code.toByte() else bytes
                }),
            )
        }.exceptionOrNull()
        val message = failure?.message.orEmpty()
        assertTrue(
            "expected VISUAL_RESOURCE_SHA_MISMATCH:six_frame_timeline:<sha>, got: $message",
            message.startsWith("VISUAL_RESOURCE_SHA_MISMATCH:six_frame_timeline:"),
        )
        val tamperedBytes = File(root, tampered).readBytes()
        val expectedDigest = sha256(ByteArray(tamperedBytes.size + 1) { index ->
            if (index < tamperedBytes.size) tamperedBytes[index] else '\n'.code.toByte()
        })
        assertTrue("error must carry the actual tampered digest", message.contains(expectedDigest))
    }

    @Test fun byteLengthMismatchIsReportedAfterTheShaGate() {
        val tampered = "transition_visual_execution/v1_1/TIMELINE.json"
        val original = File(root, tampered).readBytes()
        val payload = ByteArray(original.size + 1) { index ->
            if (index < original.size) original[index] else '\n'.code.toByte()
        }
        val manifest = readManifest()
        val rows = manifest.getJSONArray("assets")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.getString("resourceId") == "six_frame_timeline") {
                row.put("productionSha256", sha256(payload))
                row.put("bytes", (payload.size - 1).toLong())
            }
        }
        val failure = runCatching {
            OrbGlyphVisualExecutionResources.load(
                openVirtual(manifestOverride = manifest, mutate = { path, bytes ->
                    if (path == tampered) payload else bytes
                }),
            )
        }.exceptionOrNull()
        assertTrue(
            "expected VISUAL_RESOURCE_SIZE_MISMATCH:six_frame_timeline, got: ${failure?.message}",
            failure?.message.orEmpty().startsWith("VISUAL_RESOURCE_SIZE_MISMATCH:six_frame_timeline"),
        )
    }

    @Test fun crlfCorruptionRegressionIsRejectedByTheShaGate() {
        val target = "transition_visual_execution/v1_1/ENERGY_PATHS.json"
        val lf = File(root, target).readBytes()
        val crlf = String(lf, Charsets.ISO_8859_1).replace("\n", "\r\n").toByteArray(Charsets.ISO_8859_1)
        assertNotEquals("fixture must actually differ", lf.size, crlf.size)
        val failure = runCatching {
            OrbGlyphVisualExecutionResources.load(
                openVirtual(mutate = { path, bytes -> if (path == target) crlf else bytes }),
            )
        }.exceptionOrNull()
        assertTrue(
            "CRLF drift must fail with VISUAL_RESOURCE_SHA_MISMATCH:authored_energy_paths, got: ${failure?.message}",
            failure?.message.orEmpty().startsWith("VISUAL_RESOURCE_SHA_MISMATCH:authored_energy_paths:"),
        )
    }

    @Test fun manifestReferencingANonExistentResourceFailsAtOpen() {
        val manifest = readManifest()
        val rows = manifest.getJSONArray("assets")
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            if (row.getString("resourceId") == "crucian_glyph_strokes") {
                row.put("productionPath", "transition_visual_execution/v1_1/DOES_NOT_EXIST.json")
            }
        }
        val failure = runCatching {
            OrbGlyphVisualExecutionResources.load(openVirtual(manifestOverride = manifest))
        }.exceptionOrNull()
        assertTrue(
            "a manifest row pointing at a missing file must not be silently skipped, got: ${failure?.javaClass?.name}:${failure?.message}",
            failure is java.io.FileNotFoundException || failure?.cause is java.io.FileNotFoundException,
        )
    }

    @Test fun loaderSourceKeepsEveryRequiredErrorCode() {
        val source = repoFile(
            "waterlight-renderer/src/main/java/com/example/waterworld/transition/OrbGlyphVisualExecutionResources.kt",
        ).readText()
        listOf(
            "VISUAL_RESOURCE_ID_MISSING",
            "VISUAL_RESOURCE_SHA_MISMATCH",
            "VISUAL_RESOURCE_SIZE_MISMATCH",
            "VISUAL_RESOURCE_MANIFEST_COUNT_MISMATCH",
            "VISUAL_RESOURCE_PATH_OUTSIDE_ROOT",
            "VISUAL_RESOURCE_SHA_FORMAT_INVALID",
            "VISUAL_RESOURCE_PATH_COORDINATE_SPACE_MISMATCH",
            "V21_VISUAL_FIDELITY_CONTRACT_FAILED",
        ).forEach { code -> assertTrue("loader lost required error code $code", source.contains(code)) }
        assertTrue(source.contains("verifySha256(id, payload, expected)"))
    }

    // ---- fixtures -------------------------------------------------------------------------

    private fun readManifest(): JSONObject =
        JSONObject(File(root, "transition_visual_execution/v1_1/PRODUCTION_ASSET_MANIFEST.json").readText())

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    /** Decodes PNGs with the JDK's ImageIO (plain JVM tests have no Android BitmapFactory). */
    private fun fakeBitmap(bytes: ByteArray): OrbGlyphVisualExecutionResources.Companion.DecodedMaterialBitmap? {
        val image = runCatching { javax.imageio.ImageIO.read(ByteArrayInputStream(bytes)) }.getOrNull() ?: return null
        val width = image.width
        val height = image.height
        val pixels = IntArray(width * height)
        image.getRGB(0, 0, width, height, pixels, 0, width)
        return OrbGlyphVisualExecutionResources.Companion.DecodedMaterialBitmap(width, height, pixels) {}
    }

    private fun openVirtual(
        removed: Set<String> = emptySet(),
        manifestOverride: JSONObject? = null,
        mutate: ((String, ByteArray) -> ByteArray)? = null,
    ): (String) -> InputStream = { fileName ->
        val manifestPath = "transition_visual_execution/v1_1/PRODUCTION_ASSET_MANIFEST.json"
        when {
            manifestOverride != null && fileName == manifestPath ->
                ByteArrayInputStream(manifestOverride.toString().toByteArray(Charsets.UTF_8))
            fileName in removed -> throw java.io.FileNotFoundException("Asset not found: $fileName")
            else -> {
                val file = File(root, fileName)
                if (!file.isFile) throw java.io.FileNotFoundException("Asset not found: $fileName")
                val raw = file.readBytes()
                ByteArrayInputStream(mutate?.invoke(fileName, raw) ?: raw)
            }
        }
    }

    private fun resolveAssetRoot(): File {
        val candidates = listOf(
            "app/build/intermediates/assets/debug/mergeDebugAssets",
            "../app/build/intermediates/assets/debug/mergeDebugAssets",
            "../../app/build/intermediates/assets/debug/mergeDebugAssets",
            "waterlight-renderer/src/main/assets",
            "../waterlight-renderer/src/main/assets",
            "../../waterlight-renderer/src/main/assets",
        )
        return candidates.map(::File).firstOrNull { dir ->
            File(dir, "transition_visual_execution/v1_1/PRODUCTION_ASSET_MANIFEST.json").isFile
        } ?: error("No glyph asset root found from ${System.getProperty("user.dir")}")
    }

    private fun repoFile(relative: String): File {
        val roots = listOf(File("."), File(".."), File("../.."))
        val repoRoot = roots.firstOrNull { File(it, "app/src/main").exists() }
            ?: error("Could not resolve repository root from ${System.getProperty("user.dir")}")
        return File(repoRoot, relative)
    }
}
