package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.yujian.ai.BuildConfig
import com.yujian.ai.ui.designsystem.motion.rememberYuJianReduceMotion
import com.yujian.ai.visualdiagnostics.findActivity
import java.io.DataInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Scoped to the populated home only. Never publish this plate to the shared camera store. */
internal data class HomeR3Optics(
    val clean: Bitmap? = null,
    val focus: Bitmap? = null,
    val water: String? = null,
    val bubble: String? = null,
    val glass: String? = null,
    val tint: FloatArray = floatArrayOf(.66f, .897f, .877f),
    val still: Boolean = false,
    val bubbles: Boolean = true,
) {
    val snapshotActivity = CarouselSnapshotActivity()
}

internal val LocalHomeR3 = staticCompositionLocalOf<HomeR3Optics?> { null }

@Composable
internal fun rememberHomeR3Optics(field: Bitmap?, reduceMotion: Boolean): HomeR3Optics {
    val context = LocalContext.current
    val app = context.applicationContext
    val intent = if (BuildConfig.DEBUG) context.findActivity()?.intent else null
    val shaders = Build.VERSION.SDK_INT >= 33 && LocalView.current.isHardwareAccelerated &&
        intent?.getBooleanExtra("home_r3_no_shader", false) != true
    val still = rememberYuJianReduceMotion() || reduceMotion || intent?.getBooleanExtra("home_r3_static", false) == true
    val bubbles = intent?.getBooleanExtra("home_r3_no_bubbles", false) != true
    val generation = AquaGlassResourceGeneration.current()
    val assets by key(app, generation, shaders) {
        produceState(HomeR3Optics()) {
            val clean = withContext(Dispatchers.IO) { decodeFrozenBitmap(app, AquaGlassAssets.cleanPlateV6) }
            if (!AquaGlassResourceGeneration.isCurrentGeneration(generation)) return@produceState
            value = HomeR3Optics(clean = clean)
            if (shaders) {
                val loaded = withContext(Dispatchers.IO) {
                    val focus = runCatching { loadFocus(app) }
                        .onFailure { Log.w("HomeR3", "Using clean water plate", it) }.getOrNull()
                    HomeR3Optics(
                        clean = clean, focus = focus,
                        water = focus?.let { readAssetShader(app, "home_r3/HomeR3Water.agsl") },
                        bubble = readAssetShader(app, "home_r3/HomeR3Bubble.agsl"),
                        glass = readAssetShader(app, "home_r3/HomeR3Glass.agsl"),
                    )
                }
                if (AquaGlassResourceGeneration.isCurrentGeneration(generation)) value = loaded
            }
        }
    }
    val tint = remember(field) {
        // Low frequency V6 field around the panel, before caustics. No GPU readback.
        if (field == null || field.isRecycled) floatArrayOf(.66f, .897f, .877f) else {
            val result = FloatArray(3)
            for (x in 1..5) for (y in 66..70 step 2) {
                val c = field.getPixel(field.width * x / 6, field.height * y / 100)
                for (i in 0..2) result[i] += ((c shr (16 - 8 * i)) and 255) / (15f * 255f)
            }
            result
        }
    }
    return remember(assets, still, bubbles, tint) { assets.copy(still = still, bubbles = bubbles, tint = tint) }
}

internal fun loadFocus(context: Context): Bitmap {
    val data = ByteArray(1024 * 640)
    // Android packaging expands .gz assets and strips that suffix.
    val asset = "home_r3/home_r3_focus_1024x640.u8"
    val stream = try {
        context.assets.open(asset)
    } catch (_: java.io.FileNotFoundException) {
        GZIPInputStream(context.assets.open("$asset.gz"))
    }
    DataInputStream(stream).use {
        it.readFully(data)
        require(it.read() == -1)
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
    check(digest == "7441e7a563ee563c8b68dc98522a51e8a1e043efd817ad9c61c52a1621344d7f")
    val pixels = IntArray(data.size) { -0x1000000 or ((data[it].toInt() and 255) * 0x010101) }
    return Bitmap.createBitmap(pixels, 1024, 640, Bitmap.Config.ARGB_8888)
}

/** One buffer per water canvas, shared by the analytical and raster paths. */
internal class HomeR3Bubbles(maps: AquaGlassFrozenMaps) : HomeR3Motion.Sink {
    private class Slot {
        var x = 0f
        var y = 0f
        var radius = 0f
        var alpha = 0f
        var depth = BubbleDepth.FAR
    }
    private val slots = Array(20) { Slot() }
    private val depths = BubbleDepth.values()
    private val fallback = maps.bubbleFallback.mapValues { it.value?.asImageBitmap() }
    private val trace = BuildConfig.DEBUG && Log.isLoggable("YJHomeR3", Log.DEBUG)

    override fun draw(lane: Int, index: Int, x: Float, y: Float, r: Float, opacity: Float, depth: Int) {
        val slot = slots[lane * 5 + index]
        slot.x = x
        slot.y = y
        slot.radius = r
        slot.alpha = opacity
        slot.depth = depths[depth]
    }

    fun render(
        scope: DrawScope,
        maps: AquaGlassFrozenMaps,
        programs: Map<BubbleDepth, AquaGlassBubbleProgram?>,
        background: android.graphics.Shader?,
        seconds: Float,
        topInsetPx: Float,
        bottomInsetPx: Float,
    ) = with(scope) {
        for (slot in slots) slot.alpha = 0f
        HomeR3Motion.bubbles(seconds.toDouble(), size.width, size.height, this@HomeR3Bubbles)
        for ((i, slot) in slots.withIndex()) {
            if (slot.alpha <= 0f) continue
            val r = slot.radius
            val x = slot.x
            val y = slot.y
            val clearance = minOf(y - topInsetPx, size.height - y - bottomInsetPx) - r
            val alpha = slot.alpha * (clearance / (r + 2f)).coerceIn(0f, 1f)
            if (alpha <= 0f) continue
            val program = programs[slot.depth]
            if (trace) Log.d("YJHomeR3", "t=$seconds lane=${i / 5} index=${i % 5} x=$x y=$y r=$r alpha=$alpha b0=${background != null}")
            if (Build.VERSION.SDK_INT >= 33 && background != null && program != null &&
                program.bind(maps, slot.depth, background, Offset(x, y), r, bubbleRefractDp(slot.depth) * density, alpha) &&
                program.draw(this, Rect(x - r, y - r, x + r, y + r))
            ) continue
            val image = fallback[slot.depth] ?: continue
            val diameter = (r * 2f).roundToInt().coerceAtLeast(1)
            drawImage(
                image, dstOffset = IntOffset((x - r).roundToInt(), (y - r).roundToInt()),
                dstSize = IntSize(diameter, diameter), alpha = alpha,
            )
        }
    }
}
