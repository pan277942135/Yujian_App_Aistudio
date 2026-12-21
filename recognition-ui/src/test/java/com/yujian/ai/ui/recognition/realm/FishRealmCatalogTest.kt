package com.yujian.ai.ui.recognition.realm

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The pool must be data-driven: adding a background is a file + one entry, and a bad entry can
 * never reach the reveal. These tests pin the manifest contract (V3.2 R2 §04/§09).
 */
class FishRealmCatalogTest {

    private fun manifest(vararg scenes: JSONObject): String = JSONObject().apply {
        put("schemaVersion", 1)
        put("poolVersion", 1)
        put("scenes", JSONArray(scenes.toList()))
    }.toString()

    private fun scene(
        id: String = "shallows",
        version: Int = 1,
        sha: String = "b101869495d4e939399c7841e27b82dbd4caa54d1a804257a881d708544ba348",
        weight: Int = 1,
        enabled: Boolean = true,
        anchorX: Double = 0.41,
        anchorY: Double = 0.46,
    ): JSONObject = JSONObject().apply {
        put("id", id)
        put("version", version)
        put("title", id)
        put("file", "assets/${id}_v$version.webp")
        put("sha256", sha)
        put("width", 1122)
        put("height", 1402)
        put("enabled", enabled)
        put("weight", weight)
        put("anchor", JSONArray(listOf(anchorX, anchorY)))
        put("light", "upper_left")
        put("tone", "light")
    }

    @Test
    fun parsesThePackagedPair() {
        val catalog = FishRealmCatalogParser.parse(
            manifest(
                scene(id = "shallows"),
                scene(id = "deep", anchorX = 0.34),
            ),
        ).getOrThrow()
        assertEquals(1, catalog.schemaVersion)
        assertEquals(1, catalog.poolVersion)
        assertEquals(2, catalog.scenes.size)
        val deep = catalog.scenes.first { it.id == "deep" }
        assertEquals(0.34f, deep.anchorX, 1e-6f)
        assertEquals(1, deep.weight)
        assertTrue(catalog.rejected.isEmpty())
    }

    @Test
    fun rejectsDisabledZeroWeightAndBadSha() {
        val catalog = FishRealmCatalogParser.parse(
            manifest(
                scene(id = "shallows", sha = "not-a-sha"),
                scene(id = "deep", enabled = false),
                scene(id = "pond", weight = 0),
                scene(id = "ok"),
            ),
        ).getOrThrow()
        assertEquals(listOf("ok"), catalog.scenes.map { it.id })
        assertEquals(3, catalog.rejected.size)
        assertTrue(catalog.rejected.any { it.contains("sha256") })
    }

    @Test
    fun dropsDuplicateIdVersionInsteadOfDoubleWeighting() {
        val catalog = FishRealmCatalogParser.parse(
            manifest(scene(id = "shallows"), scene(id = "shallows")),
        ).getOrThrow()
        assertEquals(1, catalog.scenes.size)
        assertEquals(1, catalog.rejected.size)
        assertTrue(catalog.rejected.first().contains("duplicate"))
    }

    @Test
    fun anEmptyOrUnsupportedPoolIsAFailureNotAnEmptyPool() {
        val empty = FishRealmCatalogParser.parse(manifest())
        assertTrue(empty.isFailure)
        val wrongSchema = runCatching {
            FishRealmCatalogParser.parse(
                JSONObject().put("schemaVersion", 9).put("poolVersion", 1).put("scenes", JSONArray()).toString(),
            ).getOrThrow()
        }
        assertTrue(wrongSchema.isFailure)
    }

    @Test
    fun aThirdSceneIsPureConfiguration() {
        val catalog = FishRealmCatalogParser.parse(
            manifest(scene(id = "shallows"), scene(id = "deep", anchorX = 0.34), scene(id = "reef", weight = 2)),
        ).getOrThrow()
        assertEquals(3, catalog.scenes.size)
        assertEquals(2, catalog.scenes.first { it.id == "reef" }.weight)
        assertFalse(catalog.scenes.isEmpty())
    }
}
