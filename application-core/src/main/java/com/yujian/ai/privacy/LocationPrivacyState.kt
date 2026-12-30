package com.yujian.ai.privacy

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.provider.Settings
import com.yujian.ai.session.UserSessionManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Tri-state per-owner auto-fill preference shared across Result P09/P11 and Settings A12. */
enum class LocationAutoFillMode {
    UNASKED,
    DISABLED,
    ENABLED,
}

enum class LocationPermissionStatus {
    NOT_REQUESTED,
    DENIED,
    PERMANENTLY_DENIED,
    GRANTED_PERSISTENT_OR_SESSION,
    GRANTED_ONE_TIME_AMBIGUOUS,
    SERVICES_DISABLED,
}

data class LocationPermissionSnapshot(
    val fineGranted: Boolean,
    val coarseGranted: Boolean,
    val servicesEnabled: Boolean,
    val askedBefore: Boolean,
    val permanentlyDenied: Boolean,
    val status: LocationPermissionStatus,
    val settingsLabel: String,
    val detailExplanation: String,
) {
    val hasAnyGrant: Boolean get() = fineGranted || coarseGranted
    val canLocateNow: Boolean get() = hasAnyGrant && servicesEnabled

    fun autoFillExplanation(mode: LocationAutoFillMode): String = when {
        mode != LocationAutoFillMode.ENABLED -> "你可以自己填，也可以点‘用当前位置’。"
        canLocateNow -> "记录鱼获时，用当前位置填入钓点。你手动填的地点不会被改动。"
        else -> "暂时无法定位，请手动填写钓点。"
    }
}

data class LocationInputValidationResult(
    val normalizedText: String,
    val codePointCount: Int,
    val exceededLimit: Boolean,
    val truncated: Boolean,
)

object LocationInputValidator {
    const val MAX_CODE_POINTS = 40

    fun normalizeSingleLine(raw: String): String =
        raw.replace(Regex("\\R+"), " ")

    fun codePointCount(text: String): Int =
        text.codePointCount(0, text.length)

    /** Truncates cleanly on Unicode scalar boundaries so surrogate pairs (emoji/CJK ext) are never split. */
    fun takeUnicodeCodePoints(raw: String, maxCodePoints: Int = MAX_CODE_POINTS): String {
        if (maxCodePoints <= 0 || raw.isEmpty()) return ""
        var offset = 0
        var count = 0
        while (offset < raw.length && count < maxCodePoints) {
            val cp = Character.codePointAt(raw, offset)
            offset += Character.charCount(cp)
            count++
        }
        return if (offset >= raw.length) raw else raw.substring(0, offset)
    }

    fun validateAndLimit(
        raw: String,
        maxCodePoints: Int = MAX_CODE_POINTS,
    ): LocationInputValidationResult {
        val singleLine = normalizeSingleLine(raw)
        val total = codePointCount(singleLine)
        val limited = takeUnicodeCodePoints(singleLine, maxCodePoints)
        return LocationInputValidationResult(
            normalizedText = limited,
            codePointCount = total,
            exceededLimit = total > maxCodePoints,
            truncated = limited.length < singleLine.length,
        )
    }

    fun cleanForSave(raw: String, maxCodePoints: Int = MAX_CODE_POINTS): String? =
        validateAndLimit(raw, maxCodePoints).normalizedText.trim().takeIf(String::isNotBlank)
}

data class SavedPlaceEntry(
    val name: String,
    val secondaryAddress: String = "",
)

/**
 * Isolated per `(owner, local)` store for catch-location auto-fill preference,
 * permission prompt history, and confirmed-on-save recent locations.
 */
class OwnerLocationPreferences internal constructor(
    private val preferences: SharedPreferences,
    private val resolveOwnerKey: () -> String,
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE),
        { resolveCanonicalOwnerKey(context.applicationContext) },
    )

    fun currentOwnerKey(): String = resolveOwnerKey()

    fun getAutoFillMode(ownerKey: String = resolveOwnerKey()): LocationAutoFillMode {
        val raw = preferences.getString(keyAutoFill(ownerKey), null) ?: return LocationAutoFillMode.UNASKED
        return runCatching { LocationAutoFillMode.valueOf(raw) }.getOrDefault(LocationAutoFillMode.UNASKED)
    }

    fun setAutoFillMode(mode: LocationAutoFillMode, ownerKey: String = resolveOwnerKey()) {
        preferences.edit().putString(keyAutoFill(ownerKey), mode.name).apply()
    }

    fun wasPermissionAsked(ownerKey: String = resolveOwnerKey()): Boolean =
        preferences.getBoolean(keyAsked(ownerKey), false)

    fun markPermissionAsked(ownerKey: String = resolveOwnerKey()) {
        preferences.edit().putBoolean(keyAsked(ownerKey), true).apply()
    }

    fun readAllRecents(ownerKey: String = resolveOwnerKey()): List<SavedPlaceEntry> = runCatching {
        val array = JSONArray(preferences.getString(keyRecents(ownerKey), "[]") ?: "[]")
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            item.optString("name").trim().takeIf(String::isNotBlank)?.let { name ->
                SavedPlaceEntry(
                    name = name,
                    secondaryAddress = item.optString("address").trim(),
                )
            }
        }.distinctBy { normalizePlaceKey(it.name) }.take(MAX_STORED_RECENTS)
    }.getOrDefault(emptyList())

    fun visibleRecents(
        currentPlaceName: String? = null,
        maxVisible: Int = MAX_VISIBLE_RECENTS,
        ownerKey: String = resolveOwnerKey(),
    ): List<SavedPlaceEntry> {
        if (maxVisible <= 0) return emptyList()
        val excludeKey = currentPlaceName?.let(::normalizePlaceKey)?.takeIf(String::isNotEmpty)
        return readAllRecents(ownerKey)
            .filterNot { excludeKey != null && normalizePlaceKey(it.name) == excludeKey }
            .take(maxVisible)
    }

    /** Persist only after save/selection confirmation so unconfirmed auto-fills never pollute recents. */
    fun commitRecentOnSave(
        place: SavedPlaceEntry,
        ownerKey: String = resolveOwnerKey(),
    ): List<SavedPlaceEntry> {
        if (ownerKey != currentOwnerKey()) return emptyList()
        if (!DeltaPlace.valid(place.name)) return readAllRecents(ownerKey)
        val cleanName = DeltaPlace.clean(place.name)
        // Never persist the address or coordinates from the picker session.
        val cleanEntry = SavedPlaceEntry(cleanName)
        val targetKey = normalizePlaceKey(cleanName)
        val updated = (listOf(cleanEntry) + readAllRecents(ownerKey)
            .filterNot { normalizePlaceKey(it.name) == targetKey })
            .take(MAX_STORED_RECENTS)
        val array = JSONArray().apply {
            updated.forEach { entry ->
                put(JSONObject().put("name", entry.name))
            }
        }
        preferences.edit().putString(keyRecents(ownerKey), array.toString()).apply()
        return updated
    }

    fun observeMode(ownerKey: String, changed: (LocationAutoFillMode) -> Unit): () -> Unit {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == keyAutoFill(ownerKey)) changed(getAutoFillMode(ownerKey))
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        return { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    fun clearRecents(ownerKey: String = resolveOwnerKey()) {
        if (ownerKey != currentOwnerKey()) return
        preferences.edit().remove(keyRecents(ownerKey)).apply()
    }

    private fun keyAutoFill(ownerKey: String) = "autofill_mode:$ownerKey"
    private fun keyAsked(ownerKey: String) = "permission_asked:$ownerKey"
    private fun keyRecents(ownerKey: String) = "recent_places:$ownerKey"

    companion object {
        const val PREFERENCES_NAME = "yujian_owner_location_r2_v1"
        const val MAX_STORED_RECENTS = 5
        const val MAX_VISIBLE_RECENTS = 3

        fun resolveCanonicalOwnerKey(context: Context): String {
            val state = UserSessionManager(context.applicationContext).state()
            return if (state.isLogin && !state.userId.isNullOrBlank()) {
                "account:${state.userId}"
            } else {
                "guest:${state.guestId}"
            }
        }

        fun normalizePlaceKey(value: String): String = Normalizer.normalize(
            value.trim().lowercase(Locale.ROOT),
            Normalizer.Form.NFD,
        ).replace(Regex("\\p{M}+"), "").filter(Char::isLetterOrDigit)
    }
}

object LocationPermissionInspector {
    fun isLocationServicesEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (manager != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                return runCatching { manager.isLocationEnabled }.getOrDefault(false)
            }
            val gps = runCatching { manager.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false)
            val net = runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)
            if (gps || net) return true
        }
        return runCatching {
            @Suppress("DEPRECATION")
            Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.LOCATION_MODE,
                Settings.Secure.LOCATION_MODE_OFF,
            ) != Settings.Secure.LOCATION_MODE_OFF
        }.getOrDefault(false)
    }

    fun resolve(
        context: Context,
        activity: Activity? = null,
        ownerPrefs: OwnerLocationPreferences = OwnerLocationPreferences(context),
        apiLevel: Int = Build.VERSION.SDK_INT,
    ): LocationPermissionSnapshot {
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val granted = fine || coarse
        val servicesEnabled = isLocationServicesEnabled(context)
        val askedBefore = ownerPrefs.wasPermissionAsked()
        val rationale = activity?.let {
            !granted && (
                it.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) ||
                    it.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)
                )
        } == true
        val permanentlyDenied = !granted && askedBefore && activity != null && !rationale
        return evaluateStatus(
            fineGranted = fine,
            coarseGranted = coarse,
            servicesEnabled = servicesEnabled,
            askedBefore = askedBefore,
            permanentlyDenied = permanentlyDenied,
            apiLevel = apiLevel,
        )
    }

    fun evaluateStatus(
        fineGranted: Boolean,
        coarseGranted: Boolean,
        servicesEnabled: Boolean,
        askedBefore: Boolean,
        permanentlyDenied: Boolean,
        apiLevel: Int = Build.VERSION.SDK_INT,
    ): LocationPermissionSnapshot {
        val granted = fineGranted || coarseGranted
        if (!granted) {
            return when {
                permanentlyDenied -> LocationPermissionSnapshot(
                    fineGranted = false,
                    coarseGranted = false,
                    servicesEnabled = servicesEnabled,
                    askedBefore = askedBefore,
                    permanentlyDenied = true,
                    status = LocationPermissionStatus.PERMANENTLY_DENIED,
                    settingsLabel = "未授权（请前往系统设置开启）",
                    detailExplanation = "你之前拒绝了定位权限且不再提示；可在系统设置中重新开启，仍不影响拍照识鱼与保存。",
                )
                askedBefore -> LocationPermissionSnapshot(
                    fineGranted = false,
                    coarseGranted = false,
                    servicesEnabled = servicesEnabled,
                    askedBefore = true,
                    permanentlyDenied = false,
                    status = LocationPermissionStatus.DENIED,
                    settingsLabel = "已拒绝",
                    detailExplanation = "当前未授予位置权限；开启后可在识别结果页自动填写钓获地点，拒绝不影响保存。",
                )
                else -> LocationPermissionSnapshot(
                    fineGranted = false,
                    coarseGranted = false,
                    servicesEnabled = servicesEnabled,
                    askedBefore = false,
                    permanentlyDenied = false,
                    status = LocationPermissionStatus.NOT_REQUESTED,
                    settingsLabel = "未授权",
                    detailExplanation = "尚未请求位置权限。只有当你开启自动填写或主动点选使用当前位置时才会请求。",
                )
            }
        }
        if (!servicesEnabled) {
            return LocationPermissionSnapshot(
                fineGranted = fineGranted,
                coarseGranted = coarseGranted,
                servicesEnabled = false,
                askedBefore = askedBefore,
                permanentlyDenied = false,
                status = LocationPermissionStatus.SERVICES_DISABLED,
                settingsLabel = "已允许",
                detailExplanation = "应用已有位置权限，但系统定位服务处于关闭状态；开启系统定位后即可自动获取当前位置。",
            )
        }
        // Android 11+ (API 30) intentionally hides whether the user picked "Only this time" vs "While using the app".
        return if (apiLevel >= Build.VERSION_CODES.R) {
            LocationPermissionSnapshot(
                fineGranted = fineGranted,
                coarseGranted = coarseGranted,
                servicesEnabled = true,
                askedBefore = askedBefore,
                permanentlyDenied = false,
                status = LocationPermissionStatus.GRANTED_ONE_TIME_AMBIGUOUS,
                settingsLabel = "已允许",
                detailExplanation = "填写钓点时，可以用当前位置。",
            )
        } else {
            LocationPermissionSnapshot(
                fineGranted = fineGranted,
                coarseGranted = coarseGranted,
                servicesEnabled = true,
                askedBefore = askedBefore,
                permanentlyDenied = false,
                status = LocationPermissionStatus.GRANTED_PERSISTENT_OR_SESSION,
                settingsLabel = "已允许",
                detailExplanation = "填写钓点时，可以用当前位置。",
            )
        }
    }
}

/**
 * Main-thread ticket for one draft. Manual edits cancel the ticket even when the provider
 * cannot be interrupted. Re-read preference and grant on delivery, including for cached fixes.
 */
class DraftLocationRequests(private val owner: String, private val draft: String?) {
    private var generation = 0L
    data class Ticket internal constructor(internal val generation: Long, internal val automatic: Boolean)

    fun cancel() { generation++ }

    fun current(ticket: Ticket) = ticket.generation == generation

    fun begin(automatic: Boolean, mode: LocationAutoFillMode, permission: LocationPermissionSnapshot): Ticket? {
        cancel()
        if (!permission.hasAnyGrant || !permission.servicesEnabled) return null
        if (automatic && mode != LocationAutoFillMode.ENABLED) return null
        return Ticket(generation, automatic)
    }

    fun accept(
        request: Ticket, activeOwner: String, activeDraft: String?, mode: LocationAutoFillMode,
        permission: LocationPermissionSnapshot, existing: String,
    ): Boolean {
        if (generation != request.generation || owner != activeOwner || activeDraft != draft) return false
        cancel()
        if (!permission.hasAnyGrant || !permission.servicesEnabled) return false
        return !request.automatic || (mode == LocationAutoFillMode.ENABLED && existing.isBlank())
    }
}
