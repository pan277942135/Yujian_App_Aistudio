package com.yujian.ai.ai

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RecognitionClassifierClassMapTest {
    @Test
    fun chineseSpeciesNamesComeFromTheFrozenClassifierClassMap() {
        val classMapFile = listOf(
            File("../app/src/main/assets/${FishRecognitionEngine.MODEL_CLASS_MAP_FILE}"),
            File("app/src/main/assets/${FishRecognitionEngine.MODEL_CLASS_MAP_FILE}"),
        ).firstOrNull(File::isFile)
        assertTrue("Frozen classifier class map asset must exist", classMapFile != null)

        val classes = JSONObject(requireNotNull(classMapFile).readText(Charsets.UTF_8)).getJSONArray("classes")
        assertTrue("Classifier class map must contain real species entries", classes.length() > 0)
        val resolved = (0 until classes.length()).map { index ->
            val item = classes.getJSONObject(index)
            ProductionModelClass(
                classIndex = item.getInt("class_index"),
                speciesKey = item.getString("species_key"),
                displayName = item.getString("common_name_zh"),
            )
        }
        assertEquals(classes.length(), resolved.map { it.speciesKey }.distinct().size)
        resolved.forEach { entry ->
            assertTrue("speciesKey must not be blank", entry.speciesKey.isNotBlank())
            assertTrue("displayName must not be blank", entry.displayName.isNotBlank())
            assertTrue(
                "displayName for ${entry.speciesKey} must contain Chinese characters",
                entry.displayName.any { ch -> Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.HAN },
            )
        }
    }
}
