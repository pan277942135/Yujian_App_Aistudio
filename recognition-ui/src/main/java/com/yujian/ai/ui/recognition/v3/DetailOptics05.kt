package com.yujian.ai.ui.recognition.v3

import android.content.ComponentCallbacks2
import android.content.res.AssetManager
import android.content.res.Configuration
import android.graphics.*
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.recognition.ui.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.*

private fun trace051(message: String) {
    if (BuildConfig.DEBUG) Log.d("Detail051", "$message up=${SystemClock.uptimeMillis()}")
}

private data class Geometry051(
    val identity: Any, val orientation: Int, val window: ImmersiveWindow,
    val crop: Rect, val image: Rect, val width: Float, val height: Int,
    val boxes: List<Rect>, val revision: String = "water_submerged/04",
)
private data class Sheet051(val geometry: Geometry051, val mask: String?, val cut: Rect?,
                            val preview: Boolean, val realm: Boolean)

internal class Layer051(val sheet: WaterSheet04, val scale: Float, val bytes: Int) {
    fun paint(canvas: Canvas, alpha: Float) {
        val mark = canvas.save()
        canvas.scale(scale, scale)
        sheet.draw(canvas, alpha)
        canvas.restoreToCount(mark)
    }
}

/** Only retain derived pixels. Never hold an Activity, source photo or RealmMaster here.
 * Eviction drops this reference only, since a display list can still borrow a layer. */
private object Plates051 {
    private val cache = object : LruCache<Sheet051, Layer051>(24 * 1024 * 1024) {
        override fun sizeOf(key: Sheet051, value: Layer051) = value.bytes
        override fun entryRemoved(evicted: Boolean, key: Sheet051, oldValue: Layer051, newValue: Layer051?) {
            trace051("drop bytes=${oldValue.bytes} evicted=$evicted")
        }
    }
    private val lock = Mutex()

    suspend fun obtain(key: Sheet051, build: () -> Layer051): Layer051 = withContext(Dispatchers.Default) {
        lock.withLock {
            ensureActive()
            cache.get(key)?.let {
                trace051("hit preview=${key.preview} back=${key.realm} bytes=${cache.size()}")
                return@withLock it
            }
            val start = SystemClock.elapsedRealtime()
            val cpu = SystemClock.currentThreadTimeMillis()
            val value = build()
            ensureActive()
            cache.put(key, value)
            trace051("made preview=${key.preview} back=${key.realm} exact=${value.sheet.precise} " +
                "wall=${SystemClock.elapsedRealtime()-start} cpu=${SystemClock.currentThreadTimeMillis()-cpu} bytes=${cache.size()}")
            value
        }
    }

    fun trim() = cache.evictAll()
}

private fun sheet051(assets: AssetManager, key: Sheet051, plan: PhotoDisplayPlan,
                     photo: Bitmap?, mask: Bitmap?): Layer051 {
    val geometry = key.geometry
    val ratio = if (key.preview) min(1f, 196f / geometry.width) else 1f
    val width = geometry.width * ratio
    val height = (geometry.height * ratio).roundToInt().coerceAtLeast(1)
    // WaterSheet04 uses the 393-unit window for all UVs and guards. Only the raster
    // and the upright cut in pixel coordinates change resolution.
    val mapped = key.cut?.let { b ->
        val image = geometry.image
        val x = image.width / plan.uprightWidthPx
        val y = image.height / plan.uprightHeightPx
        Rect((image.left+b.left*x)*ratio, (image.top+b.top*y)*ratio,
            (image.left+b.right*x)*ratio, (image.top+b.bottom*y)*ratio)
    }
    val blank = if (photo == null) Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) else null
    try {
        val layer = WaterSheet04.create(assets, plan.copy(viewportWidthPx = width),
            photo ?: requireNotNull(blank), mask, mapped, height)
        val bytes = min(786, width.roundToInt()) * min(2400, ceil(layer.area.height()).toInt() + 1) * 4
        return Layer051(layer, 1f / ratio, bytes)
    } finally {
        blank?.recycle()
    }
}

/** Both clips use this immutable snapshot. Sum premultiplied layers on a transparent
 * local buffer, then composite the result once. No double exposure of the photo. */
class DetailOptics05 internal constructor(
    private val from: Layer051, private val to: Layer051?, private val mix: Float,
    private val back: Layer051?, private val width: Float, private val height: Float,
) {
    private val add = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private var first = true

    fun draw(canvas: Canvas, realm: Boolean, opacity: Float) {
        if (opacity <= 0f) return
        val current = if (realm) back ?: return else to ?: from
        if (first) {
            first = false
            trace051("paint back=$realm exact=${current.sheet.precise} mix=$mix opacity=$opacity")
        }
        if (realm || to == null || mix >= 1f || to === from) return current.paint(canvas, opacity)
        if (mix <= 0f) return from.paint(canvas, opacity)
        val top = min(from.sheet.area.top * from.scale, to.sheet.area.top * to.scale)
        val mark = canvas.saveLayer(0f, top, width, height, null)
        from.paint(canvas, opacity * (1f - mix))
        val plus = canvas.saveLayer(0f, top, width, height, add)
        to.paint(canvas, opacity * mix)
        canvas.restoreToCount(plus)
        canvas.restoreToCount(mark)
    }
}

@Composable
fun rememberDetailOptics05(
    identity: Any, plan: PhotoDisplayPlan?, photo: Bitmap?, verified: RealmMaster?,
    height: Int, resolved: Boolean, reduceMotion: Boolean, showingRealm: Boolean,
): DetailOptics05? {
    val window = plan?.immersive ?: return null
    if (height <= 0 || photo?.isRecycled == true) return null
    val application = LocalContext.current.applicationContext
    val assets = application.assets
    DisposableEffect(application) {
        val watcher = object : ComponentCallbacks2 {
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            override fun onLowMemory() = Plates051.trim()
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) Plates051.trim()
            }
        }
        application.registerComponentCallbacks(watcher)
        onDispose {
            application.unregisterComponentCallbacks(watcher)
            trace051("disposed")
        }
    }
    val geometry = Geometry051(identity, plan.exifOrientation, window, plan.sourceCropRect,
        plan.imageDrawRect, plan.viewportWidthPx, height, plan.protectedSubjectGeometry.memberBoundsNorm)
    val spec = verified?.spec
    val alpha = verified?.raw?.takeIf { mask ->
        spec != null && spec.uprightWidth == plan.uprightWidthPx && spec.uprightHeight == plan.uprightHeightPx &&
            !mask.isRecycled && mask.hasAlpha() && mask.width > 1 && mask.height > 1 &&
            abs(mask.width * spec.cut.height / (mask.height * spec.cut.width) - 1f) < .025f
    }
    val front = Sheet051(geometry, spec?.maskSha.takeIf { alpha != null },
        spec?.cut.takeIf { alpha != null }, preview = false, realm = false)
    val realm = Sheet051(geometry, null, null, preview = false, realm = true)
    var preview by remember(geometry) { mutableStateOf<Layer051?>(null) }
    var detailed by remember(front) { mutableStateOf<Layer051?>(null) }
    var moving by remember(geometry) { mutableStateOf<Layer051?>(null) }
    val mix = remember(front) { Animatable(0f) }
    // A verified save flight already carries its alpha. Browsing may resolve it later.
    val firstKey = remember(geometry) { front.copy(preview = true) }
    // A late mask must not replace a different verified cut in the same slot.
    val firstMatches = firstKey.mask == null || firstKey.mask == front.mask && firstKey.cut == front.cut
    val fast = if (firstMatches) firstKey else front.copy(preview = true)
    suspend fun load(key: Sheet051, raw: Bitmap?): Layer051? = try {
        Plates051.obtain(key) { sheet051(assets, key, plan, photo, raw) }
    } catch (e: CancellationException) {
        trace051("cancel preview=${key.preview}")
        throw e
    } catch (_: OutOfMemoryError) {
        Plates051.trim()
        trace051("degraded memory")
        null
    } catch (e: RuntimeException) {
        trace051("degraded ${e.javaClass.simpleName}")
        null
    }
    LaunchedEffect(fast) {
        preview = load(fast, alpha.takeIf { fast.mask != null }) ?: Layer051(WaterSheet04.fallback(window, geometry.width, height), 1f, 0)
    }
    LaunchedEffect(front, preview, resolved || alpha != null) {
        if (preview == null || (!resolved && alpha == null)) return@LaunchedEffect
        val full = load(front, alpha) ?: return@LaunchedEffect
        ensureActive()
        detailed = full
        if (reduceMotion) mix.snapTo(1f) else mix.animateTo(1f, tween(120))
    }
    LaunchedEffect(realm, preview, showingRealm || firstKey.mask != null) {
        if (preview == null || moving != null) return@LaunchedEffect
        if (showingRealm || firstKey.mask != null) moving = load(realm, null)
    }
    val first = preview ?: return null
    val back = moving ?: first.takeUnless { it.sheet.precise }
    val fraction = mix.value
    return remember(first, detailed, fraction, back) {
        DetailOptics05(first, detailed, fraction, back, geometry.width, height.toFloat())
    }
}
