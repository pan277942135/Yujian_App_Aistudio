package com.yujian.ai.ui.recorddetail

import android.content.Context
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.v3.FishBox
import com.yujian.ai.ui.recognition.v3.ImmersiveWindow
import com.yujian.ai.ui.recognition.v3.PhotoCompositionSpec
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan
import com.yujian.ai.ui.recognition.v3.RealmMaster
import com.yujian.ai.ui.recognition.v3.ScanOwner
import com.yujian.ai.ui.recognition.v3.toRect
import org.json.JSONObject
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest

/** A derived cache. Never stores a photo path or participates in business-save success. */
object ResultPhotoCompositionStore {
    private const val PREFS = "result_photo_composition_v1"
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).hex()
    private fun key(owner: String, record: String, client: String?) =
        "v2."+digest(listOf(owner,record,client.orEmpty()).joinToString { "${it.length}:$it" })

    internal fun content(file: File): String {
        require(file.isAbsolute && file.isFile && file.length() > 0)
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(32768)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                hash.update(buffer,0,n)
            }
        }
        return hash.digest().hex()
    }

    private fun JSONObject.box(name: String): FishBox? {
        if (isNull(name)) return null
        val a = getJSONArray(name)
        require(a.length() == 4)
        return FishBox(a.getDouble(0),a.getDouble(1),a.getDouble(2),a.getDouble(3))
    }

    // Both callers are on Dispatchers.IO. Bind only after the repository confirms this save.
    fun save(context: Context, owner: String, recordId: String, clientRecordId: String?,
             sourceVersion: String, identity: ScanOwner, original: File, plan: PhotoDisplayPlan) {
        val o = plan.immersive ?: return
        if (!o.valid() || owner.isBlank() || recordId.isBlank() || sourceVersion.isBlank() ||
            plan.photoIdentity != identity.image || plan.photoVersion != identity.version ||
            identity.sha.isBlank() || identity.attempt.isBlank() || identity.session.isBlank()) return
        val id = key(owner,recordId,clientRecordId)
        val guest = owner.startsWith("guest:")
        val bytes = if (guest) content(File(sourceVersion.removePrefix("file://"))) else identity.sha
        if (guest && bytes != content(original)) return
        val payload = JSONObject().put("schema",2).put("id",id)
            .put("media",bytes).put("identity",digest(identity.image)).put("version",identity.version)
            .put("plan",plan.planId).put("source",plan.protectedSubjectGeometry.source.name)
            .put("orientation",plan.exifOrientation).put("width",o.width).put("height",o.height)
            .put("primary",o.primary?.let { JSONArray(it.values()) })
            .put("extra",o.extra?.let { JSONArray(it.values()) })
            .put("level",o.level).put("p",o.p).put("s",o.s).put("x",o.x).put("y",o.y)
            .put("crop",JSONArray(o.crop.values())).toString()
        context.applicationContext.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
            .edit().putString(id,digest(payload)+payload).commit().also { check(it) }
        android.util.Log.i("Realm29","A committed schema=2")
    }

    fun load(context: Context, owner: String, recordId: String, clientRecordId: String?,
             sourceVersion: String, onVerifiedLocal: ((String) -> Unit)? = null): PhotoCompositionSpec? = runCatching {
        if (owner.isBlank() || recordId.isBlank() || sourceVersion.isBlank()) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
        val id = key(owner,recordId,clientRecordId)
        val raw = prefs.getString(id,null)
        if (raw == null) {
            android.util.Log.i("Realm29","A schema=2 miss")
            // V1 has no owner or media digest. Only a verified archive can establish that binding.
            val legacy = prefs.getString("$recordId|${clientRecordId.orEmpty()}",null) ?: return null
            val old = JSONObject(legacy)
            val bound = RealmMaster.archive(context).resolve(owner,recordId,clientRecordId,sourceVersion) ?: return null
            if (old.getString("recordId") != recordId || old.getString("clientRecordId") != clientRecordId.orEmpty() ||
                old.getString("sourceVersion") != sourceVersion || old.getString("photoIdentity") != bound.spec.owner.image ||
                old.getLong("photoVersion") != bound.spec.owner.version) return null
            return PhotoCompositionSpec(old.getDouble("heroAspect").toFloat(),Rect(
                old.getDouble("left").toFloat(),old.getDouble("top").toFloat(),
                old.getDouble("right").toFloat(),old.getDouble("bottom").toFloat())).takeIf { it.isValid }
        }
        val payload = raw.substring(64)
        require(raw.take(64) == digest(payload))
        val row = JSONObject(payload)
        require(row.getInt("schema") == 2 && row.getString("id") == id)
        require(row.getInt("orientation") in 0..8 && row.getString("plan").isNotBlank())
        if (owner.startsWith("guest:")) {
            require(row.getString("media") == content(File(sourceVersion.removePrefix("file://"))))
        } else {
            val binding = RealmMaster.archive(context).resolve(owner,recordId,clientRecordId,sourceVersion)
                ?.spec?.owner ?: return null
            require(row.getString("media") == binding.sha && row.getString("identity") == digest(binding.image)
                && row.getLong("version") == binding.version)
        }
        val window = ImmersiveWindow(row.getInt("width"),row.getInt("height"),row.box("primary"),row.box("extra"),
            row.getString("level"),row.getDouble("p"),row.getDouble("s"),row.getDouble("x"),row.getDouble("y"))
        require(window.valid()) { "INVALID_PLAN" }
        val stored = requireNotNull(row.box("crop"))
        // JSONObject normalizes negative zero on Android. Compare numeric values, never relax
        // the geometry check by accepting a similar rectangle.
        require(stored.values().zip(window.crop.values()).all { (a,b) -> a - b == 0.0 }) { "CROP" }
        android.util.Log.i("Realm29","A hit schema=2 exact=${stored == window.crop}")
        PhotoCompositionSpec((393/window.p).toFloat(),window.crop.toRect(),window).also {
            // The schema, owner, file contents and crop all matched above.
            if (owner.startsWith("guest:")) onVerifiedLocal?.invoke(row.getString("media"))
        }
    }.onFailure {
        android.util.Log.w("Realm29","A rejected " + when(it.message) {
            "CROP", "INVALID_PLAN" -> it.message
            else -> it.javaClass.simpleName
        })
    }.getOrNull()
}
