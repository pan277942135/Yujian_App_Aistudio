package com.yujian.ai.ui.recognition.realm

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * The immutable scene binding stored with one catch (V3.2 R2 §08/§09 + V2.2 pose metadata).
 *
 * Stores identity + crop window + verified cutout placement (never a random seed), so later pool
 * changes cannot repaint an old catch and Detail's layered flip can match the exact B end pose.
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
 * Local store for the per-catch B face and tight real cutout used by Detail's layered flip.
 */
object FishRealmPersistence {
    private const val PREFS = "fish_realm_bindings_v1"
    private const val KEY_PREFIX = "catch:"
    private const val DIR = "fish_realm_b"

    fun bind(
        context: Context,
        catchId: String,
        binding: FishRealmBinding,
        bFaceFile: String?,
        attemptId: String?,
        cutoutFile: String? = null,
        standaloneOk: Boolean = false,
        bFaceSha256: String? = null,
        targetW: Int = 1080,
        targetH: Int = 760,
        cutoutDstLeft: Float = 0f,
        cutoutDstTop: Float = 0f,
        cutoutDstRight: Float = 0f,
        cutoutDstBottom: Float = 0f,
    ) {
        if (catchId.isBlank()) return
        val json = binding.toJson().apply {
            put("attemptId", attemptId.orEmpty())
            put("bFaceFile", bFaceFile.orEmpty())
            put("cutoutFile", cutoutFile.orEmpty())
            put("standaloneOk", standaloneOk)
            put("bFaceSha256", bFaceSha256.orEmpty())
            put("targetW", targetW)
            put("targetH", targetH)
            put("cutoutDstLeft", cutoutDstLeft.toDouble())
            put("cutoutDstTop", cutoutDstTop.toDouble())
            put("cutoutDstRight", cutoutDstRight.toDouble())
            put("cutoutDstBottom", cutoutDstBottom.toDouble())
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
                "${binding.crop.width.toInt()}x${binding.crop.height.toInt()}] " +
                "bFace=${bFaceFile != null} standaloneOk=$standaloneOk",
        )
    }

    fun read(context: Context, catchId: String): FishRealmBinding? {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PREFIX + catchId, null) ?: return null
        return runCatching { FishRealmBinding.from(JSONObject(raw)) }.getOrNull()
    }

    fun readRawJson(context: Context, catchId: String): JSONObject? {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PREFIX + catchId, null) ?: return null
        return runCatching { JSONObject(raw) }.getOrNull()
    }

    fun readBFacePath(context: Context, catchId: String): String? {
        val path = readRawJson(context, catchId)?.optString("bFaceFile").orEmpty()
        return path.takeIf { it.isNotBlank() && File(it).exists() }
    }

    fun readCutoutPath(context: Context, catchId: String): String? {
        val path = readRawJson(context, catchId)?.optString("cutoutFile").orEmpty()
        return path.takeIf { it.isNotBlank() && File(it).exists() }
    }

    fun bFaceFile(context: Context, catchId: String): File = privateFile(context, "b", catchId)

    fun cutoutFile(context: Context, catchId: String): File = privateFile(context, "cutout", catchId)

    private fun privateFile(context: Context, prefix: String, catchId: String): File {
        val dir = File(context.applicationContext.filesDir, DIR).apply { mkdirs() }
        val safe = buildString {
            for (ch in catchId.take(96)) append(if (ch.isLetterOrDigit() || ch == '-') ch else '_')
        }.ifEmpty { "unknown" }
        return File(dir, "${prefix}_$safe.png")
    }

    fun markBFaceUnavailable(context: Context, catchId: String, reason: String) {
        android.util.Log.w("YujianV3Reveal", "V32_SCENE_BFACE_UNAVAILABLE catch=$catchId reason=$reason")
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PREFIX + catchId + ":bface", reason)
            .apply()
    }

    fun deleteFor(context: Context, catchId: String) {
        if (catchId.isBlank()) return
        runCatching { bFaceFile(context, catchId).delete() }
        runCatching { cutoutFile(context, catchId).delete() }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_PREFIX + catchId)
            .remove(KEY_PREFIX + catchId + ":bface")
            .apply()
    }

    fun clearForTest(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
