package com.yujian.ai.ui.recorddetail

import android.content.Context
import androidx.compose.ui.geometry.Rect
import com.yujian.ai.ui.recognition.v3.PhotoCompositionSpec
import com.yujian.ai.ui.recognition.v3.PhotoDisplayPlan
import org.json.JSONObject

/**
 * R25.2-01: persisted composition handoff from the approved Result A photo.
 * Detail rebuilds exactly this normalized crop + hero aspect at its own width instead of
 * asking [com.yujian.ai.ui.recognition.v3.PhotoDisplayPlanner] to pick a new crop window.
 */
object ResultPhotoCompositionStore {
    private const val PREFS = "result_photo_composition_v1"

    fun save(
        context: Context,
        recordId: String,
        clientRecordId: String?,
        sourceVersion: String?,
        plan: PhotoDisplayPlan,
    ) {
        val spec = plan.canonicalComposition()
        if (!spec.isValid || recordId.isBlank()) return
        val payload = JSONObject()
            .put("recordId", recordId)
            .put("clientRecordId", clientRecordId.orEmpty())
            .put("sourceVersion", sourceVersion.orEmpty())
            .put("photoIdentity", plan.photoIdentity)
            .put("photoVersion", plan.photoVersion)
            .put("heroAspect", spec.heroAspect.toDouble())
            .put("left", spec.cropNorm.left.toDouble())
            .put("top", spec.cropNorm.top.toDouble())
            .put("right", spec.cropNorm.right.toDouble())
            .put("bottom", spec.cropNorm.bottom.toDouble())
            .put("planId", plan.planId)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(key(recordId, clientRecordId), payload.toString())
            .apply()
    }

    fun load(
        context: Context,
        recordId: String,
        clientRecordId: String?,
        sourceVersion: String?,
    ): PhotoCompositionSpec? {
        if (recordId.isBlank()) return null
        val json = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(key(recordId, clientRecordId), null)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return null
        val storedVersion = json.optString("sourceVersion")
        if (sourceVersion.isNullOrBlank() || storedVersion != sourceVersion) return null
        val spec = PhotoCompositionSpec(
            heroAspect = json.optDouble("heroAspect", 0.0).toFloat(),
            cropNorm = Rect(
                json.optDouble("left", 0.0).toFloat(),
                json.optDouble("top", 0.0).toFloat(),
                json.optDouble("right", 1.0).toFloat(),
                json.optDouble("bottom", 1.0).toFloat(),
            ),
        )
        return spec.takeIf { it.isValid }
    }

    private fun key(recordId: String, clientRecordId: String?) =
        "$recordId|${clientRecordId.orEmpty()}"
}