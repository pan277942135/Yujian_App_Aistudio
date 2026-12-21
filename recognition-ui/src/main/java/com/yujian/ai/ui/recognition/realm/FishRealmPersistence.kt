package com.yujian.ai.ui.recognition.realm

import android.content.Context
import org.json.JSONObject

/**
 * The immutable scene binding stored with one catch (V3.2 R2 §08/§09).
 *
 * It deliberately stores the *identity* (id + version + sha256 + crop strategy + crop window), never
 * a random seed: a later pool change, a third background or a shuffled manifest must not be able to
 * turn an old catch into different water.
 */
data class FishRealmBinding(
    val sceneId: String,
    val sceneVersion: Int,
    val poolVersion: Int,
    val assetSha256: String,
    val anchorX: Float,
    val anchorY: Float,
    val cropStrategyVersion: Int,
    val crop: FishRealmCropRect,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("sceneId", sceneId)
        put("sceneVersion", sceneVersion)
        put("poolVersion", poolVersion)
        put("assetSha256", assetSha256)
        put("anchorX", anchorX.toDouble())
        put("anchorY", anchorY.toDouble())
        put("cropStrategyVersion", cropStrategyVersion)
        put("crop", JSONObject().apply {
            put("left", crop.left.toDouble())
            put("top", crop.top.toDouble())
            put("width", crop.width.toDouble())
            put("height", crop.height.toDouble())
        })
    }

    companion object {
        fun from(json: JSONObject?): FishRealmBinding? {
            if (json == null) return null
            val crop = json.optJSONObject("crop") ?: return null
            val id = json.optString("sceneId").takeIf { it.isNotBlank() } ?: return null
            return FishRealmBinding(
                sceneId = id,
                sceneVersion = json.optInt("sceneVersion", 1),
                poolVersion = json.optInt("poolVersion", 1),
                assetSha256 = json.optString("assetSha256"),
                anchorX = json.optDouble("anchorX", 0.5).toFloat(),
                anchorY = json.optDouble("anchorY", 0.5).toFloat(),
                cropStrategyVersion = json.optInt("cropStrategyVersion", FishRealmCrop.STRATEGY_VERSION),
                crop = FishRealmCropRect(
                    left = crop.optDouble("left", 0.0).toFloat(),
                    top = crop.optDouble("top", 0.0).toFloat(),
                    width = crop.optDouble("width", 1.0).toFloat(),
                    height = crop.optDouble("height", 1.0).toFloat(),
                ),
            )
        }
    }
}

/**
 * Local store for the per-catch B face.
 *
 * The saved B face is a derived snapshot (real cutout over the locked scene) plus the binding above.
 * The original photo, the real mask and the classification are never overwritten — B is an extra
 * file next to the catch, and its absence simply keeps A.
 */
object FishRealmPersistence {
    private const val PREFS = "fish_realm_bindings_v1"
    private const val KEY_PREFIX = "catch:"
    private const val DIR = "fish_realm_b"

    fun bind(context: Context, catchId: String, binding: FishRealmBinding, bFaceFile: String?, attemptId: String?) {
        if (catchId.isBlank()) return
        val json = binding.toJson().apply {
            put("attemptId", attemptId.orEmpty())
            put("bFaceFile", bFaceFile.orEmpty())
            put("boundAtMs", System.currentTimeMillis())
        }
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFIX + catchId, json.toString())
            .apply()
        android.util.Log.i(
            "YujianV3Reveal",
            "V32_SCENE_BIND catch=$catchId scene=${binding.sceneId}@${binding.sceneVersion} " +
                "sha=${binding.assetSha256.take(12)} pool=v${binding.poolVersion} " +
                "crop=[${binding.crop.left.toInt()},${binding.crop.top.toInt()} " +
                "${binding.crop.width.toInt()}x${binding.crop.height.toInt()}] bFace=${bFaceFile != null}",
        )
    }

    fun read(context: Context, catchId: String): FishRealmBinding? {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PREFIX + catchId, null) ?: return null
        return runCatching { FishRealmBinding.from(JSONObject(raw)) }.getOrNull()
    }

    fun readBFacePath(context: Context, catchId: String): String? {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PREFIX + catchId, null) ?: return null
        val path = runCatching { JSONObject(raw).optString("bFaceFile") }.getOrNull().orEmpty()
        return path.takeIf { it.isNotBlank() && java.io.File(it).exists() }
    }

    fun bFaceFile(context: Context, catchId: String): java.io.File {
        val dir = java.io.File(context.applicationContext.filesDir, DIR).apply { mkdirs() }
        // Sanitize to a plain ASCII name: the catch id is ours, but a stray '/', ':junk' or an over-long
        // guest id would otherwise produce a name the filesystem rejects or a path that escapes the dir.
        val safe = buildString {
            for (ch in catchId.take(96)) append(if (ch.isLetterOrDigit() || ch == '-') ch else '_')
        }.ifEmpty { "unknown" }
        return java.io.File(dir, "b_$safe.png")
    }

    /** Folded A face of a stored catch: the binding is readable but the file was lost. */
    fun markBFaceUnavailable(context: Context, catchId: String, reason: String) {
        android.util.Log.w("YujianV3Reveal", "V32_SCENE_BFACE_UNAVAILABLE catch=$catchId reason=$reason")
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFIX + catchId + ":bface", reason)
            .apply()
    }

    fun clearForTest(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
