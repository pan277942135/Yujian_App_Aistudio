package com.yujian.ai.ui.recognition.result

import android.content.Context
import android.location.Location
import com.yujian.ai.privacy.DeltaPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class PointSource { DEVICE, SEARCH, MAP }
enum class PlaceCrs { WGS84, GCJ02 }

/** Session data only. The map adapter converts WGS84 at its boundary when necessary. */
data class PlacePoint(val latitude: Double, val longitude: Double, val source: PointSource, val crs: PlaceCrs) {
    init {
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
    }

    companion object {
        fun valid(lat: Double, lon: Double, source: PointSource): PlacePoint? =
            if (lat in -90.0..90.0 && lon in -180.0..180.0) PlacePoint(lat, lon, source, PlaceCrs.WGS84) else null
    }
}

interface PlaceProvider {
    suspend fun search(query: String): List<RecognitionPlace>?
    suspend fun reverse(point: PlacePoint): RecognitionPlace?
}

class SystemPlaces(context: Context, private val lookup: (Context, Location) -> android.location.Address?) : PlaceProvider {
    private val app = context.applicationContext
    override suspend fun search(query: String) = searchRecognitionPlaces(app, query)
    override suspend fun reverse(point: PlacePoint): RecognitionPlace? = withContext(Dispatchers.IO) {
        if (point.crs != PlaceCrs.WGS84) return@withContext null
        val fix = Location("map").apply {
            latitude = point.latitude
            longitude = point.longitude
        }
        lookup(app, fix)?.toRecognitionPlace()?.copy(point = point)
    }
}

/** One per open sheet. All transitions and deliveries run on the UI thread.
 * Invalidate synchronously, before cancelling even a non-interruptible geocoder. */
class PlaceSelection(initial: RecognitionPlace?) {
    data class Request internal constructor(val serial: Long, val query: String?, val target: PlacePoint?)
    private var serial = 0L
    private var pending: Request? = null
    var candidate: RecognitionPlace? = initial?.takeIf { it.point != null }
        private set
    var target = candidate?.point
        private set
    fun invalidate() {
        ++serial
        pending = null
    }
    fun search(query: String): Request {
        invalidate()
        return Request(serial, query, null).also { pending = it }
    }
    fun moving() {
        invalidate()
        target = null
        candidate = null
    }
    fun idle(point: PlacePoint): Request {
        moving()
        target = point
        return Request(serial, null, point).also { pending = it }
    }
    fun preview(place: RecognitionPlace): Boolean {
        val point = place.point ?: return false
        invalidate()
        target = point
        candidate = place
        return true
    }
    fun acceptSearch(request: Request, query: String): Boolean {
        if (request !== pending || request.query != query) return false
        invalidate()
        return true
    }
    fun acceptAddress(request: Request, response: RecognitionPlace?): Boolean {
        if (request !== pending || request.target == null || request.target != target) return false
        invalidate()
        if (response == null || response.point != target || response.name.isBlank()) return false
        candidate = response
        return true
    }
    fun confirmed(): RecognitionPlace? = candidate?.takeIf {
        it.point == target && target != null && pending == null && DeltaPlace.valid(it.name)
    }
}
