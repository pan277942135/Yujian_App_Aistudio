package com.yujian.ai.catches

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest

/**
 * KF00 V2.0: lightweight, backwards-compatible presentation metadata for Home catch cards.
 *
 * This is *display-only* geometry describing where the trusted detection sits inside the
 * already-oriented photo. It never feeds the detector/classifier and never replaces the
 * archived photo. Absence of this record is a normal state: the presentation layer must fall
 * back to the full-frame natural-fusion mode.
 *
 * Coordinates are normalized 0..1 and expressed in the displayed (EXIF-applied) photo space.
 */
data class CatchCompositionHint(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float,
    val ambiguous: Boolean = false,
    val coordinateSpace: String = COORDINATE_SPACE_DISPLAY,
    val exifOrientation: Int = 1,
    val version: String = BBOX_VERSION,
) {
    /** True only when the numbers can be used for a safe crop without inventing geometry. */
    val isValid: Boolean
        get() = listOf(left, top, right, bottom, confidence).all { it.isFinite() } &&
            left >= 0f && top >= 0f && right <= 1f && bottom <= 1f &&
            left < right && top < bottom && confidence in 0f..1f

    fun toJson(): JSONObject = JSONObject()
        .put("left", left.toDouble())
        .put("top", top.toDouble())
        .put("right", right.toDouble())
        .put("bottom", bottom.toDouble())
        .put("confidence", confidence.toDouble())
        .put("ambiguous", ambiguous)
        .put("coordinate_space", coordinateSpace)
        .put("exif_orientation", exifOrientation)
        .put("version", version)

    companion object {
        const val COORDINATE_SPACE_DISPLAY = "DISPLAY_ORIENTED"
        const val COORDINATE_SPACE_EXIF = "RAW_EXIF_SOURCE"
        const val BBOX_VERSION = "detector-bbox-v1"
        /** Presentation confidence floor. Mirrors FishPhotoCropPlanner; never a classification gate. */
        const val DISPLAY_CONFIDENCE_FLOOR = 0.65f

        fun fromJson(json: JSONObject?): CatchCompositionHint? {
            if (json == null) return null
            val left = json.optDouble("left", Double.NaN)
            val top = json.optDouble("top", Double.NaN)
            val right = json.optDouble("right", Double.NaN)
            val bottom = json.optDouble("bottom", Double.NaN)
            val confidence = json.optDouble("confidence", Double.NaN)
            if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite() || !confidence.isFinite()) {
                return null
            }
            return CatchCompositionHint(
                left = left.toFloat(),
                top = top.toFloat(),
                right = right.toFloat(),
                bottom = bottom.toFloat(),
                confidence = confidence.toFloat(),
                ambiguous = json.optBoolean("ambiguous", false),
                coordinateSpace = json.optString("coordinate_space", COORDINATE_SPACE_DISPLAY),
                exifOrientation = json.optInt("exif_orientation", 1),
                version = json.optString("version", BBOX_VERSION),
            ).takeIf { it.isValid }
        }
    }
}

/**
 * Parses the detector payload that already exists on the save path (`CatchSaveDraft.detectorResult`)
 * and the optional wire field a compatible backend may return. No inference is run here.
 */
object CatchCompositionHintParser {
    fun fromDetectorResult(detectorResult: JSONObject?): CatchCompositionHint? {
        if (detectorResult == null) return null
        readBox(detectorResult)?.let { return it }
        // Accept a `detections` array by taking the highest-confidence entry; ambiguity is
        // reported so the presentation layer can fall back instead of guessing a subject.
        val detections = detectorResult.optJSONArray("detections") ?: return null
        val candidates = (0 until detections.length()).mapNotNull { index ->
            runCatching { readBox(detections.getJSONObject(index)) }.getOrNull()
        }
        if (candidates.isEmpty()) return null
        val best = candidates.maxByOrNull { it.confidence } ?: return null
        return best.copy(ambiguous = candidates.size > 1)
    }

    /** Reads only a small, documented subset of a catch payload. Unknown shapes are ignored. */
    fun fromCatchPayload(catch: JSONObject?): CatchCompositionHint? {
        if (catch == null) return null
        readBox(catch)?.let { return it }
        catch.optJSONObject("fish_bbox")?.let { return readBox(it) }
        catch.optJSONObject("detector_bbox")?.let { return readBox(it) }
        catch.optJSONObject("detector_result")?.let { return fromDetectorResult(it) }
        return null
    }

    private fun readBox(container: JSONObject): CatchCompositionHint? {
        val box = container.optJSONObject("box") ?: container.optJSONObject("bbox") ?: container
        val x1 = box.optDouble("x1", Double.NaN)
        val y1 = box.optDouble("y1", Double.NaN)
        val x2 = box.optDouble("x2", Double.NaN)
        val y2 = box.optDouble("y2", Double.NaN)
        if (!x1.isFinite() || !y1.isFinite() || !x2.isFinite() || !y2.isFinite()) return null
        val confidence = container.optDouble("confidence", box.optDouble("confidence", Double.NaN))
        if (!confidence.isFinite()) return null
        val hint = CatchCompositionHint(
            left = x1.toFloat(),
            top = y1.toFloat(),
            right = x2.toFloat(),
            bottom = y2.toFloat(),
            confidence = confidence.toFloat(),
        )
        return hint.takeIf { it.isValid }
    }
}

/**
 * Bounded, app-private store for composition hints that the current backend does not return yet.
 *
 * Entries are keyed by the stable `clientRecordId` (guest ids are derived from it, and guest
 * migration keeps the same value), so a guest record keeps its composition after migrating to
 * an account. Reads are cheap and never block first paint.
 */
class CatchCompositionStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    fun record(clientRecordId: String?, imageUrl: String?, hint: CatchCompositionHint?) {
        val key = keyFor(clientRecordId, imageUrl) ?: return
        if (hint == null || !hint.isValid) return
        synchronized(preferences) {
            val current = readAll().toMutableMap()
            current[key] = hint.toJson().toString()
            // Bounded: keep the newest MAX_ENTRIES records by insertion order.
            val trimmed = if (current.size > MAX_ENTRIES) {
                current.entries.drop(current.size - MAX_ENTRIES).associate { it.key to it.value }
            } else {
                current
            }
            val encoded = JSONObject()
            trimmed.forEach { (storedKey, storedJson) ->
                runCatching { encoded.put(storedKey, JSONObject(storedJson)) }
            }
            runCatching {
                preferences.edit().putString(KEY_HINTS, encoded.toString()).commit()
            }
        }
    }

    fun hintFor(clientRecordId: String?, imageUrl: String?): CatchCompositionHint? {
        val key = keyFor(clientRecordId, imageUrl) ?: return null
        val raw = synchronized(preferences) { readAll()[key] } ?: return null
        return runCatching { CatchCompositionHint.fromJson(JSONObject(raw)) }.getOrNull()
    }

    private fun readAll(): Map<String, String> = runCatching {
        val json = JSONObject(preferences.getString(KEY_HINTS, "{}") ?: "{}")
        json.keys().asSequence().associateWith { key ->
            json.optString(key).takeIf(String::isNotBlank).orEmpty()
        }.filterValues(String::isNotBlank)
    }.getOrDefault(emptyMap())

    private fun keyFor(clientRecordId: String?, imageUrl: String?): String? {
        clientRecordId?.trim()?.takeIf(String::isNotBlank)?.let { return "r:$it" }
        imageUrl?.trim()?.takeIf(String::isNotBlank)?.let { return "u:${sha256(it).take(32)}" }
        return null
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8))
        .joinToString(separator = "") { byte -> "%02x".format(byte.toInt() and 0xff) }

    private companion object {
        const val PREFERENCES = "yujian_catch_composition"
        const val KEY_HINTS = "hints"
        const val MAX_ENTRIES = 256
    }
}