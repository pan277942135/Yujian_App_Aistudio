package com.yujian.ai.ui.recognition.realm

import org.json.JSONObject

/**
 * One水下鱼境 scene in the pool (V3.2 R2 §04/§09).
 *
 * The catalog is data, never code: a new background only needs the immutable file plus one entry.
 * `sha256` is the identity of the pixels, `version` is the identity of the artwork, and the
 * `anchor` is the cover-crop focus (upper light source is the first thing a centre crop kills).
 */
data class FishRealmScene(
    val id: String,
    val version: Int,
    val title: String,
    val file: String,
    val sha256: String,
    val width: Int,
    val height: Int,
    val weight: Int,
    val anchorX: Float,
    val anchorY: Float,
    val light: String,
    val tone: String,
) {
    val key: String get() = "$id@$version"
}

data class FishRealmCatalog(
    val schemaVersion: Int,
    val poolVersion: Int,
    val scenes: List<FishRealmScene>,
    val rejected: List<String>,
) {
    val poolKey: String get() = "v$poolVersion"
}

/**
 * Parses `fish_realm.json` (the packaged manifest).
 *
 * Hard rule: an entry that cannot be trusted is dropped with a reason instead of silently entering
 * the pool — a half-valid scene would show a wrong crop or a corrupt image on a saved catch.
 */
object FishRealmCatalogParser {
    const val SUPPORTED_SCHEMA = 1

    fun parse(raw: String): Result<FishRealmCatalog> = runCatching {
        val root = JSONObject(raw)
        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion == SUPPORTED_SCHEMA) { "unsupported schemaVersion=$schemaVersion" }
        val poolVersion = root.optInt("poolVersion", -1)
        require(poolVersion > 0) { "poolVersion must be positive" }
        val array = root.optJSONArray("scenes") ?: error("missing scenes array")
        val accepted = ArrayList<FishRealmScene>(array.length())
        val rejected = ArrayList<String>(2)
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: run {
                rejected += "#$i not an object"
                null
            } ?: continue
            val scene = runCatching { readScene(item) }.getOrElse { error ->
                rejected += "#$i ${error.message}"
                null
            } ?: continue
            if (!seen.add(scene.key)) {
                rejected += "${scene.key} duplicate id+version"
                continue
            }
            accepted += scene
        }
        require(accepted.isNotEmpty()) { "no usable scene in the pool" }
        FishRealmCatalog(schemaVersion, poolVersion, accepted, rejected)
    }

    private fun readScene(item: JSONObject): FishRealmScene {
        val id = item.getString("id").trim()
        require(id.isNotEmpty()) { "scene id is empty" }
        require(id.all { it.isLetterOrDigit() || it == '_' || it == '-' }) { "scene id '$id' is not stable" }
        val version = item.getInt("version")
        require(version > 0) { "$id version must be positive" }
        val file = item.getString("file").trim()
        require(file.isNotEmpty()) { "$id file is empty" }
        val sha = item.getString("sha256").lowercase()
        require(sha.length == 64 && sha.all { it in '0'..'9' || it in 'a'..'f' }) { "$id sha256 is invalid" }
        val width = item.getInt("width")
        val height = item.getInt("height")
        require(width > 0 && height > 0) { "$id size is invalid" }
        val weight = item.optInt("weight", 0)
        val enabled = item.optBoolean("enabled", true)
        val anchor = item.optJSONArray("anchor")
        val anchorX = anchor?.optDouble(0, 0.5)?.toFloat() ?: 0.5f
        val anchorY = anchor?.optDouble(1, 0.5)?.toFloat() ?: 0.5f
        require(anchorX in 0f..1f && anchorY in 0f..1f) { "$id anchor must be 0..1" }
        return FishRealmScene(
            id = id,
            version = version,
            title = item.optString("title", id),
            file = file,
            sha256 = sha,
            width = width,
            height = height,
            weight = weight.coerceAtLeast(0),
            anchorX = anchorX,
            anchorY = anchorY,
            light = item.optString("light", "upper_left"),
            tone = item.optString("tone", "light"),
        ).also { scene ->
            if (!enabled) throw IllegalArgumentException("${scene.key} disabled")
            require(scene.weight > 0) { "${scene.key} weight must be positive" }
        }
    }
}
