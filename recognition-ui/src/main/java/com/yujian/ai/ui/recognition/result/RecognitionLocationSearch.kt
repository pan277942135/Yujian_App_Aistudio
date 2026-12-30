package com.yujian.ai.ui.recognition.result

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

data class RecognitionPlace(
    val name: String,
    val secondaryAddress: String = "",
    val point: PlacePoint? = null,
    val poiId: String? = null,
)

fun updateRecognitionPlaceRecents(
    current: List<RecognitionPlace>,
    committed: RecognitionPlace,
    limit: Int = 3,
): List<RecognitionPlace> {
    if (limit <= 0 || committed.name.isBlank()) return current.take(limit.coerceAtLeast(0))
    val cleanCommit = committed.copy(name = committed.name.trim())
    val key = normalizePlaceName(cleanCommit.name)
    return (listOf(cleanCommit) + current.filter { normalizePlaceName(it.name) != key })
        .take(limit)
}

private fun normalizePlaceName(value: String): String = Normalizer.normalize(
    value.trim().lowercase(Locale.ROOT),
    Normalizer.Form.NFD,
).replace(Regex("\\p{M}+"), "").filter(Char::isLetterOrDigit)

class RecognitionPlaceRecentStore(context: Context) {
    private val owner = com.yujian.ai.session.UserSessionManager(context.applicationContext).state().let {
        if (it.isLogin) "account:${it.userId}" else "guest:${it.guestId}"
    }
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val historyKey = "$KEY_RECENT:$owner"

    fun read(): List<RecognitionPlace> = runCatching {
        val array = JSONArray(preferences.getString(historyKey, "[]"))
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            item.optString("name").takeIf(String::isNotBlank)?.let {
                RecognitionPlace(it, item.optString("address"))
            }
        }.distinctBy { normalizePlaceName(it.name) }.take(MAX_RECENTS)
    }.getOrDefault(emptyList())

    fun commit(place: RecognitionPlace): List<RecognitionPlace> {
        val updated = updateRecognitionPlaceRecents(read(), place, MAX_RECENTS)
        val array = JSONArray().apply {
            updated.forEach { put(JSONObject().put("name", it.name).put("address", it.secondaryAddress)) }
        }
        preferences.edit().putString(historyKey, array.toString()).apply()
        return updated
    }

    fun clear() {
        preferences.edit().remove(historyKey).apply()
    }

    companion object {
        private const val PREFERENCES = "recognition_result_location_v1"
        private const val KEY_RECENT = "recent_places"
        private const val MAX_RECENTS = 3
    }
}

/** Returns null when the platform geocoder is unavailable or reports an error. */
suspend fun searchRecognitionPlaces(context: Context, query: String): List<RecognitionPlace>? = withContext(Dispatchers.IO) {
    if (query.isBlank()) return@withContext emptyList()
    if (!Geocoder.isPresent()) return@withContext null
    runCatching {
        @Suppress("DEPRECATION")
        Geocoder(context.applicationContext, Locale.getDefault()).getFromLocationName(query, 8)
            ?.mapNotNull { it.toRecognitionPlace() }
            ?.distinctBy { listOf(it.poiId, it.point, it.name, it.secondaryAddress) }
            .orEmpty()
    }.getOrNull()
}

fun Address.toRecognitionPlace(): RecognitionPlace? {
    val name = featureName?.takeIf(String::isNotBlank)
        ?: subLocality?.takeIf(String::isNotBlank)
        ?: locality?.takeIf(String::isNotBlank)
        ?: subAdminArea?.takeIf(String::isNotBlank)
        ?: adminArea?.takeIf(String::isNotBlank)
        ?: return null
    val secondary = listOfNotNull(subLocality, locality, subAdminArea, adminArea, countryName)
        .map(String::trim).filter(String::isNotBlank).distinct()
        .filterNot { normalizePlaceName(it) == normalizePlaceName(name) }
        .joinToString(" · ")
    val point = if (hasLatitude() && hasLongitude())
        PlacePoint.valid(latitude, longitude, PointSource.SEARCH) else null
    return RecognitionPlace(name, secondary, point)
}

// Keep platform geocoding separate from permission checks and provider selection.
val LocalAddressLookup = androidx.compose.runtime.staticCompositionLocalOf<(Context, android.location.Location) -> Address?> {
    { context, fix ->
        if (!Geocoder.isPresent()) null else {
            @Suppress("DEPRECATION")
            Geocoder(context.applicationContext, Locale.getDefault())
                .getFromLocation(fix.latitude, fix.longitude, 1)?.firstOrNull()
        }
    }
}

/** Only use a foreground fix timestamped after this request began. */
@SuppressLint("MissingPermission")
suspend fun resolveCurrentRecognitionPlace(context: Context, lookup: (Context, android.location.Location) -> Address?,
    mapPlaces: PlaceProvider? = null,
): RecognitionPlace? = withContext(Dispatchers.IO) {
    val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null
    val hasLocationPermission =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!hasLocationPermission) return@withContext null
    try {
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { provider -> runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false) }
        val started = android.os.SystemClock.elapsedRealtimeNanos()
        val fix = requestFreshFix(manager, providers, started) ?: return@withContext null
        val point = PlacePoint.valid(fix.latitude, fix.longitude, PointSource.DEVICE)
            ?: return@withContext null
        if (mapPlaces == null) lookup(context, fix)?.toRecognitionPlace()?.copy(point = point)
        else mapPlaces.reverse(point)?.takeIf { it.point == point }
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

/** One bounded foreground request. A cached first callback must neither win
 * nor end the attempt. Remove every provider on the first fresh fix, timeout,
 * cancellation or permission change. No location is retained by the listener. */
@SuppressLint("MissingPermission")
private suspend fun requestFreshFix(
    manager: LocationManager,
    providers: List<String>,
    started: Long,
): Location? = withTimeoutOrNull(8_000L) {
    withContext(Dispatchers.Main.immediate) {
        var listener: LocationListener? = null
        try {
            suspendCancellableCoroutine { continuation ->
                val active = providers.toMutableSet()
                val receiver = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        if (!continuation.isActive || location.provider !in active) return
                        if (!com.yujian.ai.privacy.DeltaPlace.fresh(
                                started, location.elapsedRealtimeNanos, android.os.SystemClock.elapsedRealtimeNanos()
                            )) return
                        continuation.resume(location)
                    }
                    @Suppress("DEPRECATION")
                    override fun onStatusChanged(providerName: String?, status: Int, extras: android.os.Bundle?) = Unit
                    override fun onProviderEnabled(providerName: String) = Unit
                    override fun onProviderDisabled(providerName: String) {
                        active.remove(providerName)
                        if (active.isEmpty() && continuation.isActive) continuation.resume(null)
                    }
                }
                listener = receiver
                for (provider in providers) {
                    try {
                        manager.requestLocationUpdates(provider, 0L, 0f, receiver, Looper.getMainLooper())
                    } catch (_: SecurityException) {
                        active.remove(provider)
                    } catch (_: IllegalArgumentException) {
                        active.remove(provider)
                    }
                }
                if (active.isEmpty() && continuation.isActive) continuation.resume(null)
            }
        } finally {
            listener?.let { runCatching { manager.removeUpdates(it) } }
        }
    }
}
