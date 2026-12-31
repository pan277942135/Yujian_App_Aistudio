package com.yujian.ai

import android.content.Context
import android.graphics.Point
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.log2
import kotlin.math.roundToInt
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import com.yujian.ai.recognition.result.components.R as LocationRes
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.amap.api.maps.*
import com.amap.api.maps.model.*
import com.amap.api.services.core.LatLonPoint
import com.amap.api.services.core.ServiceSettings
import com.amap.api.services.geocoder.GeocodeSearch
import com.amap.api.services.geocoder.RegeocodeQuery
import com.amap.api.services.poisearch.PoiSearchV2
import com.yujian.ai.ui.recognition.result.*
import com.yujian.ai.ui.screens.PlaceMapHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// A factory alone never initializes the SDK. Only an explicit, disclosed map
// request inside the picker can invoke it. Location permission is independent.
internal fun locationMapFactory(context: Context): (() -> PlaceMapHost?)? {
    val key = BuildConfig.LOCATION_MAP_KEY
    if (key.isBlank()) return null
    return {
        val app = context.applicationContext
        MapsInitializer.updatePrivacyShow(app, true, true)
        MapsInitializer.updatePrivacyAgree(app, true)
        ServiceSettings.updatePrivacyShow(app, true, true)
        ServiceSettings.updatePrivacyAgree(app, true)
        MapsInitializer.setProtocol(MapsInitializer.HTTPS)
        ServiceSettings.getInstance().setProtocol(ServiceSettings.HTTPS)
        MapsInitializer.setApiKey(key)
        ServiceSettings.getInstance().setApiKey(key)
        AmapHost(context)
    }
}

private fun PlacePoint.project(context: Context): LatLng {
    val raw = LatLng(latitude, longitude)
    return when (crs) {
        PlaceCrs.GCJ02 -> raw
        PlaceCrs.WGS84 -> CoordinateConverter(context).from(CoordinateConverter.CoordType.GPS).coord(raw).convert()
    }
}

private fun <T> service(call: () -> T): T = try {
    call()
} catch (error: com.amap.api.services.core.AMapException) {
    val stage = when (error.errorCode) {
        in 1001..1013 -> FixStage.AUTH_ERROR
        in 1800..1806 -> FixStage.NETWORK
        else -> FixStage.REVERSE_EMPTY
    }
    if (BuildConfig.DEBUG) android.util.Log.d("Location07", stage.name)
    throw MapServiceFailure(stage)
}

private class AmapPlaces(private val app: Context) : PlaceProvider {
    override suspend fun search(query: String): List<RecognitionPlace> = withContext(Dispatchers.IO) {
        val request = PoiSearchV2.Query(query, "", "").apply { pageSize = 12 }
        val result = service { requireNotNull(PoiSearchV2(app, request).searchPOI()) }
        result.pois.orEmpty().mapNotNull { poi ->
            val p = poi.latLonPoint ?: return@mapNotNull null
            val title = poi.title?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            if (p.latitude !in -90.0..90.0 || p.longitude !in -180.0..180.0) return@mapNotNull null
            val secondary = listOfNotNull(poi.cityName, poi.adName, poi.snippet)
                .filter(String::isNotBlank).distinct().joinToString(" ")
            RecognitionPlace(title, secondary,
                PlacePoint(p.latitude, p.longitude, PointSource.SEARCH, PlaceCrs.GCJ02), poi.poiId)
        }.distinctBy { it.poiId to it.point }
    }

    override suspend fun reverse(point: PlacePoint): RecognitionPlace? = withContext(Dispatchers.IO) {
        val p = point.project(app)
        val request = RegeocodeQuery(LatLonPoint(p.latitude,p.longitude), 150f, GeocodeSearch.AMAP)
        val address = service { GeocodeSearch(app).getFromLocation(request) } ?: return@withContext null
        val label = listOfNotNull(address.building, address.neighborhood, address.township, address.district)
            .firstOrNull(String::isNotBlank) ?: return@withContext null
        RecognitionPlace(label, address.formatAddress.orEmpty(), point)
    }
}

private class AmapHost(private val context: Context) : PlaceMapHost {
    override val places = AmapPlaces(context.applicationContext)
    override val satelliteAvailable = true
    override var loaded by mutableStateOf(false)
        private set
    private val view = TextureMapView(context)
    private val map: AMap
    private var closed = false
    private var resumed = false
    private var gesture = 0L
    private var dragging = false
    private var marker: Marker? = null

    init {
        try {
            view.onCreate(null)
            map = requireNotNull(view.map)
            map.uiSettings.apply {
                isZoomControlsEnabled = false
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                setZoomInByScreenCenter(true)
            }
        } catch (error: Throwable) {
            runCatching { view.onDestroy() }
            throw error
        }
    }

    private fun resume(active: Boolean) {
        if (closed || resumed == active) return
        if (active) view.onResume() else view.onPause()
        resumed = active
    }

    @Composable override fun Map(
        modifier: Modifier, target: PlacePoint?, device: PlacePoint?, satellite: Boolean,
        onMoving: (Long) -> Unit, onIdle: (Long, PlacePoint) -> Unit, onFailure: () -> Unit,
    ) {
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        val moving by rememberUpdatedState(onMoving)
        val atRest by rememberUpdatedState(onIdle)
        val failure by rememberUpdatedState(onFailure)
        val ready = loaded
        var settle by remember { mutableLongStateOf(0L) }
        fun start() {
            if (!dragging) {
                dragging = true
                moving(++gesture)
            }
        }
        fun finish() {
            if (!dragging || closed || view.width == 0 || view.height == 0) return
            dragging = false
            val center = map.projection.fromScreenLocation(Point(view.width/2,view.height/2))
            if (center == null || center.latitude !in -90.0..90.0 || center.longitude !in -180.0..180.0) {
                failure()
                return
            }
            atRest(gesture, PlacePoint(center.latitude, center.longitude, PointSource.MAP, PlaceCrs.GCJ02))
        }
        DisposableEffect(lifecycle) {
            val observer = LifecycleEventObserver { _, _ ->
                resume(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
            }
            lifecycle.addObserver(observer)
            map.setOnMapLoadedListener { if (!closed) loaded = true }
            onDispose { lifecycle.removeObserver(observer); resume(false) }
        }
        // TextureMapView in a scrollable Compose dialog can lose its input
        // stream. Own the stream only inside the map, below the overlay controls.
        // All projection, camera movement and rendering still use the SDK.
        Box(modifier) {
            AndroidView(factory = { view }, modifier = Modifier.matchParentSize())
            Box(Modifier.matchParentSize().pointerInput(ready, view) {
                if (!ready) return@pointerInput
                awaitEachGesture {
                    val first = awaitFirstDown(false, PointerEventPass.Initial)
                    first.consume()
                    var pan = Offset.Zero
                    var pinch = false
                    var moved = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val delta = event.calculatePan()
                        pinch = pinch || event.changes.size > 1
                        if (pinch) {
                            val factor = event.calculateZoom()
                            if (factor.isFinite() && factor > 0f && factor != 1f) {
                                map.moveCamera(CameraUpdateFactory.zoomBy(log2(factor)))
                            }
                        } else {
                            pan += delta
                            if (moved || pan.getDistance() > viewConfiguration.touchSlop) {
                                if (!moved) {
                                    settle = 0
                                    dragging = false
                                    start()
                                    moved = true
                                }
                                map.moveCamera(CameraUpdateFactory.scrollBy(-pan.x, -pan.y))
                                pan = Offset.Zero
                            }
                        }
                        event.changes.forEach { it.consume() }
                    } while (event.changes.any { it.pressed })
                    if (!pinch && !moved) {
                        val pos = first.position
                        val hit = map.projection.fromScreenLocation(Point(pos.x.roundToInt(), pos.y.roundToInt()))
                        if (hit != null) {
                            dragging = false
                            start()
                            map.moveCamera(CameraUpdateFactory.newLatLng(hit))
                            moved = true
                        }
                    }
                    if (moved) settle = gesture
                }
            })
        }
        // Wait for stable rendered geometry after a tap or pan. Never deliver
        // an older gesture, or an address for a transient viewport.
        LaunchedEffect(settle) {
            val request = settle
            if (request == 0L) return@LaunchedEffect
            var last: Triple<Int, Int, LatLng>? = null
            var stable = 0
            repeat(90) {
                withFrameNanos { }
                if (closed || !dragging || request != gesture) return@LaunchedEffect
                val frame = Triple(view.width, view.height, map.cameraPosition.target)
                stable = if (frame == last) stable + 1 else 0
                last = frame
                if (stable >= 4 && frame.first > 0 && frame.second > 0) {
                    finish()
                    return@LaunchedEffect
                }
            }
            if (!closed && request == gesture) failure()
        }
        LaunchedEffect(ready) {
            if (!ready) {
                delay(12000)
                if (!closed && !ready) failure()
            }
        }
        LaunchedEffect(ready, target, satellite) {
            if (!ready || closed || (dragging && target == null)) return@LaunchedEffect
            dragging = false
            runCatching {
                map.mapType = if (satellite) AMap.MAP_TYPE_SATELLITE else AMap.MAP_TYPE_NORMAL
                target?.let { map.moveCamera(CameraUpdateFactory.newLatLng(it.project(context))) }
            }.onFailure { failure() }
        }
        LaunchedEffect(ready, device) {
            if (!ready || closed) return@LaunchedEffect
            marker?.remove()
            marker = device?.takeIf { it.source == PointSource.DEVICE }?.let {
                map.addMarker(MarkerOptions().position(it.project(context)).anchor(.5f,.5f)
                    .icon(BitmapDescriptorFactory.fromBitmap(requireNotNull(
                        ContextCompat.getDrawable(context, LocationRes.drawable.yj_loc31_dot)
                    ).toBitmap())))
            }
        }
    }

    override fun zoomBy(levels: Int) {
        if (!closed) map.moveCamera(CameraUpdateFactory.zoomBy(levels.toFloat()))
    }

    override fun close() {
        if (closed) return
        resume(false)
        closed = true
        map.setOnMapLoadedListener(null)
        marker?.remove()
        view.onDestroy()
    }
}
