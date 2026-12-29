package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import com.yujian.ai.recognition.ui.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TAG = "YJWaitGlow"
private const val COLUMNS = 308
private const val WIDTH = 1232
private const val HEIGHT = 224

/**
 * A pair of local strips, independent of both viewport and user pixels. The first half
 * of each strip packs the fine filament (1/8 px depth), the rest the soft outer bloom.
 * Only this immutable pair is shared between attempts. No shader or GPU readback needed.
 */
internal class GlowStrips(val hot: Bitmap, val cold: Bitmap) {
    companion object {
        private fun gauss(x: Double) = exp(-x * x)
        private fun rgb(r: Double, g: Double, b: Double) =
            Color.rgb(r.roundToInt().coerceIn(0, 255), g.roundToInt().coerceIn(0, 255), b.roundToInt().coerceIn(0, 255))

        private fun build(): GlowStrips {
            val hot = IntArray(WIDTH * HEIGHT)
            val cold = IntArray(hot.size)
            for (i in 0 until WIDTH) {
                val x = i + .5 - 475
                val tone = palette(x)
                val spot = gauss((x + 11) / 83)
                val glint = gauss((x - 360) / 61)
                val head = gauss((x - 65) / 240)
                val secondary = gauss((x + 35) / 158)
                val core = gauss((x + 1) / 82)
                for (j in 0 until HEIGHT) {
                    val z = if (j < 112) (j + .5) / 8 - 6 else 8 + (j + .5 - 112) * 75 / 112
                    if (z < -2.25) continue
                    val d = maxOf(0.0, z)
                    val cut = if (z < 0) gauss(z / 1.28) else 1.0
                    val outer = (.56 + .25 * spot) * gauss((d - 2) / (11 + 8 * spot)) +
                        (.225 + .10 * spot) * gauss((d - 6) / (34 + 12 * spot)) + .29 * gauss(d / 4.7)
                    val body = tone[3] * cut * outer * (1 - WaitGlow.smooth((z - 57) / 25))
                    val thin = gauss((z - .4) / 1.14) * tone[3]
                    val filament = gauss((z - 3.2 - 2.7 * spot) / (1.05 + .32 * spot)) * core
                    val front = glint * gauss((z - 1.2) / 2.5)
                    val pearl = tone[3] * (.058 * gauss((z - .8) / 3.8) + .026 * gauss(z / 8.4) * head) * cut +
                        thin * (.38 + .35 * spot + .12 * glint) + filament * .74 + front * .22
                    val shine = 1 - exp(-pearl * 2.01)
                    fun channel(c: Int): Double {
                        val value = body * tone[c]
                        return value + (255 - minOf(239.0, value)) * shine
                    }
                    val index = j * WIDTH + i
                    hot[index] = rgb(channel(0), channel(1), channel(2))
                    val blue = secondary * (.56 * gauss((d - .8) / 8.2) + .24 * gauss(d / 22)) * cut
                    val silver = secondary * gauss((z - .5) / 1.36) * 203
                    cold[index] = rgb(41 * blue + silver, 205 * blue + silver, 247 * blue + silver)
                }
            }
            fun bitmap(data: IntArray) = Bitmap.createBitmap(data, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
                .also { it.prepareToDraw() }
            return GlowStrips(bitmap(hot), bitmap(cold))
        }

        private val textures = lazy {
            try {
                build()
            } catch (failure: RuntimeException) {
                Log.w(TAG, "mode=path reason=${failure.javaClass.simpleName}")
                null
            } catch (_: OutOfMemoryError) {
                Log.w(TAG, "mode=path reason=texture_memory")
                null
            }
        }

        val cached: GlowStrips? get() = textures.value
        val ready: GlowStrips? get() = if (textures.isInitialized()) textures.value else null
    }
}

private val hues = arrayOf(
    intArrayOf(-450, 254, 111, 130, 0), intArrayOf(-295, 255, 95, 112, 17),
    intArrayOf(-212, 255, 116, 69, 61), intArrayOf(-146, 255, 202, 70, 82),
    intArrayOf(-112, 248, 240, 114, 84), intArrayOf(-73, 94, 249, 143, 88),
    intArrayOf(-12, 46, 244, 198, 100), intArrayOf(50, 53, 224, 243, 97),
    intArrayOf(136, 12, 166, 255, 95), intArrayOf(275, 18, 116, 254, 89),
    intArrayOf(446, 48, 103, 254, 68), intArrayOf(610, 80, 146, 250, 12),
    intArrayOf(723, 95, 157, 243, 0),
)

private fun palette(x: Double): DoubleArray {
    var i = 1
    while (i < hues.lastIndex && hues[i][0] < x) i++
    val a = hues[i - 1]
    val b = hues[i]
    val t = WaitGlow.smooth((x - a[0]) / (b[0] - a[0]))
    return DoubleArray(4) { j -> a[j + 1] + (b[j + 1] - a[j + 1]) * t }.also { it[3] /= 100 }
}

// Keep the mesh palette and both envelopes in arc coordinates. The shader uses
// the projected sample angles only to interpolate the colours between stops.
private const val STOP_STEP = 4
private const val LAST_STOP = COLUMNS / STOP_STEP
private val pathHot = IntArray(LAST_STOP + 1) { i ->
    val tone = palette(i * 16.0 - 475)
    Color.argb((255 * tone[3]).roundToInt(), tone[0].roundToInt(), tone[1].roundToInt(), tone[2].roundToInt())
}
private val pathCold = IntArray(LAST_STOP + 1) { i ->
    val x = (i * 16.0 - 475 + 35) / 158
    Color.argb((255 * exp(-x * x)).roundToInt(), 41, 205, 247)
}
private val pearlTint = PorterDuffColorFilter(0x70ffffff, PorterDuff.Mode.SRC_ATOP)

/** Prepare only immutable light strips. Never start an attempt, clock or photo load here. */
suspend fun prepareWaitGlowTextures() {
    if (BuildConfig.WAIT_GLOW) withContext(Dispatchers.Default) {
        GlowStrips.cached
        Unit
    }
}

@Composable
internal fun rememberWaitGlow(plate: ScanPlate): WaitGlowRenderer? {
    if (!BuildConfig.WAIT_GLOW || plate.stage.radius<=0f) return null
    val strips = produceState<GlowStrips?>(GlowStrips.ready) {
        value = withContext(Dispatchers.Default) { GlowStrips.cached }
    }
    return remember(plate, strips) { WaitGlowRenderer(plate) { strips.value } }
}

internal class WaitGlowRenderer(plate: ScanPlate, private val textures: () -> GlowStrips?) {
    private val stage = plate.stage
    val card = stage.photo
    private val radius = stage.radius
    private val track = WaitGlow(card.width.toDouble(), card.height.toDouble(), radius.toDouble())
    private val unit = track.scale.toFloat().coerceAtMost(radius / 7)
    private val token = stage.owner.attempt.hashCode().toUInt().toString(16)
    private val vertices = FloatArray((COLUMNS + 1) * 3 * 2)
    private val screen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        strokeCap = Paint.Cap.ROUND
    }
    private val ribbon = Path()
    private val rotation = Matrix()
    private val stops = FloatArray(LAST_STOP + 1)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    }
    private val clip = Path()
    private val view = stage.viewport
    private val bounds = RectF(0f, 0f, view.width, stage.fadeEnd)
    // Render the darkened, softened surround once in a tiny texture. The frozen
    // plate is a software bitmap for this attempt. Do not retain a full-size layer.
    private val washPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        val low = Bitmap.createScaledBitmap(plate.frozen, 7, 9, true)
        val wash = Bitmap.createBitmap(48, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(wash)
        val rect = RectF(0f, 0f, 48f, 96f)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(low, null, rect, p)
        p.shader = LinearGradient(0f, 82f, 0f, 96f,
            0xb003212a.toInt(), 0xb006454a.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(rect, p)
        p.shader = LinearGradient(0f, 96f * stage.fadeStart / stage.fadeEnd, 0f, 96f,
            Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        c.drawRect(rect, p)
        shader = BitmapShader(wash, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setScale(bounds.width() / 48, bounds.height() / 96) })
        }
    }
    private var fallback = false
    private var lastLog = -1L

    fun box(restore: Float): Rect = lerp(card, stage.photo, restore)

    /** One draw of the same upright bitmap. The surround never covers the shutter. */
    fun drawPhoto(canvas: Canvas, original: ScanPlate, source: Bitmap, box: Rect, restore: Float) {
        original.draw(canvas, source, box)
    }

    private val interior=Path().apply {
        // Cover the antialiased boundary samples as well as pixel centres.
        val pad=1.5f
        addRoundRect(card.left-pad,card.top-pad,card.right+pad,card.bottom+pad,
            stage.plane.clipRadius+pad,stage.plane.clipRadius+pad,Path.Direction.CW)
    }

    fun drawOutside(canvas:Canvas,elapsed:Long,alpha:Float) {
        if(radius<=0 || alpha<=0f) return
        val save=canvas.save()
        try {
            if(android.os.Build.VERSION.SDK_INT>=26) canvas.clipOutPath(interior)
            else {
                @Suppress("DEPRECATION")
                canvas.clipPath(interior,android.graphics.Region.Op.DIFFERENCE)
            }
            drawWait(canvas,elapsed,false,alpha)
        } finally { canvas.restoreToCount(save) }
    }

    fun drawWait(canvas: Canvas, elapsed: Long, reduced: Boolean, opacity: Float = 1f) {
        val light = track.lightAt(if (reduced) 0L else elapsed % 6000L)
        // SCREEN on a transparent intermediate layer darkens the full mesh tiles.
        // Fade the two sources against the existing opaque backdrop instead.
        val hotAlpha = (light.hotAlpha * opacity.coerceIn(0f,1f)).roundToInt()
        val coldAlpha = (light.coldAlpha * opacity.coerceIn(0f,1f)).roundToInt()
        val strips = textures()
        val warm = strips?.hot
        val cool = strips?.cold
        if (!fallback && warm != null && cool != null) {
            try {
                strip(canvas, warm, light.hot, hotAlpha)
                strip(canvas, cool, light.cold, coldAlpha)
            } catch (error: RuntimeException) {
                fallback = true
                Log.w(TAG, "attempt=$token mode=path reason=${error.javaClass.simpleName}")
            }
        }
        if (fallback || warm == null || cool == null) {
            path(canvas, light.hot, hotAlpha, false)
            path(canvas, light.cold, coldAlpha, true)
        }
        if (BuildConfig.DEBUG && (lastLog < 0 || elapsed >= lastLog + 50)) {
            val mode = if (fallback || warm == null || cool == null) "path" else "mesh"
            Log.d(TAG, "attempt=$token elapsed=$elapsed firstRendererFrame=${lastLog < 0} photoRect=$card radius=$radius " +
                "hot=${light.hot} cold=${light.cold} alpha=${light.hotAlpha}/${light.coldAlpha} reduced=$reduced mode=$mode")
            lastLog = elapsed
        }
    }

    /** Both strips occupy < half a lap even at maximum secondary offset. */
    private fun strip(canvas: Canvas, image: Bitmap, center: Int, alpha: Int) {
        if (alpha == 0) return
        for (i in 0..COLUMNS) point(i, center * .5 - 475 + i * 4)
        screen.alpha = alpha
        canvas.drawBitmapMesh(image, COLUMNS, 2, vertices, 0, null, 0, screen)
    }

    // Render each band as one continuous path. Independent round-capped line
    // segments accumulate SCREEN at every join and leave a row of bright dots.
    private fun path(canvas: Canvas, center: Int, alpha: Int, secondary: Boolean) {
        if (alpha == 0) return
        val cx = card.center.x
        val cy = card.center.y
        var start = 0.0
        val stride = (COLUMNS + 1) * 2
        for (i in 0..COLUMNS step 2) {
            point(i, center * .5 - 475 + i * 4)
            if (i % STOP_STEP != 0) continue
            val p = i * 2
            // Interpolate the two mesh rows at z=-6 and +8 to the real edge.
            val x = vertices[p] + (vertices[p + stride] - vertices[p]) * (6f / 14)
            val y = vertices[p+1] + (vertices[p + stride + 1] - vertices[p+1]) * (6f / 14)
            val angle = atan2((y - cy).toDouble(), (x - cx).toDouble())
            if (i == 0) start = angle
            val delta = angle - start
            stops[i / STOP_STEP] = ((if (delta < 0) delta + 2 * PI else delta) / (2 * PI)).toFloat()
        }
        // A convex, centrally symmetric card subtends less than half a turn
        // over 1232 art px. Both transparent ends stay clear of the sweep seam.
        rotation.setRotate(Math.toDegrees(start).toFloat(), cx, cy)
        stroke.shader = SweepGradient(cx, cy, if (secondary) pathCold else pathHot, stops).apply {
            setLocalMatrix(rotation)
        }
        try {
            // Depths in artwork pixels, positive outwards. Keep the spill out
            // of the image and use the same scaled normals as the full mesh.
            if (!secondary) band(canvas, alpha, 0f, 83f, .02f)
            band(canvas, alpha, 0f, 46f, if (secondary) .035f else .08f)
            band(canvas, alpha, 0f, 27f, if (secondary) .09f else .15f)
            band(canvas, alpha, 0f, 16f, if (secondary) .15f else .28f)
            band(canvas, alpha, -.25f, 8f, if (secondary) .34f else .50f)
            band(canvas, alpha, -1.25f, 3f, if (secondary) .52f else .69f)
            stroke.colorFilter = pearlTint
            band(canvas, alpha, -.75f, 1.65f, .86f)
        } finally {
            stroke.shader = null
            stroke.colorFilter = null
        }
    }

    private fun band(canvas: Canvas, alpha: Int, inner: Float, outer: Float, gain: Float) {
        val strength = (alpha * gain).roundToInt()
        if (strength == 0) return
        stroke.alpha = strength
        stroke.strokeWidth = unit * (outer - inner)
        val mix = (6f + (inner + outer) * .5f) / 14f
        val stride = (COLUMNS + 1) * 2
        ribbon.rewind()
        for (i in 0..COLUMNS step 2) {
            val p = i * 2
            val x = vertices[p] + (vertices[p + stride] - vertices[p]) * mix
            val y = vertices[p+1] + (vertices[p + stride + 1] - vertices[p+1]) * mix
            if (i == 0) ribbon.moveTo(x, y) else ribbon.lineTo(x, y)
        }
        canvas.drawPath(ribbon, stroke)
    }

    /** Inverse arc projection. Each column follows the local outward normal. */
    private fun point(i: Int, distance: Double) {
        val t = track.top
        val v = track.side
        val a = track.arc
        val d = (distance + WaitGlow.LENGTH) % WaitGlow.LENGTH
        val l = card.left + radius
        val r = card.right - radius
        val u = card.top + radius
        val b = card.bottom - radius
        when {
            d < t -> column(i, l + (d * track.scale).toFloat(), u, 0f, -1f)
            d < t+a -> bend(i, r, u, (d-t)/a-1)
            d < t+a+v -> column(i, r, u + ((d-t-a)*track.scale).toFloat(), 1f, 0f)
            d < t+2*a+v -> bend(i, r, b, (d-t-a-v)/a)
            d < 2*t+2*a+v -> column(i, r - ((d-t-2*a-v)*track.scale).toFloat(), b, 0f, 1f)
            d < 2*t+3*a+v -> bend(i, l, b, 1+(d-2*t-2*a-v)/a)
            d < 2*t+3*a+2*v -> column(i, l, b - ((d-2*t-3*a-v)*track.scale).toFloat(), -1f, 0f)
            else -> bend(i, l, u, 2+(d-2*t-3*a-2*v)/a)
        }
    }

    private fun bend(i: Int, x: Float, y: Float, quarter: Double) =
        column(i, x, y, cos(quarter * PI / 2).toFloat(), sin(quarter * PI / 2).toFloat())

    private fun column(i: Int, x: Float, y: Float, nx: Float, ny: Float) {
        var p = i * 2
        for (j in 0..2) {
            val offset = radius + unit * when (j) { 0 -> -6; 1 -> 8; else -> 83 }
            vertices[p] = x + offset * nx
            vertices[p+1] = y + offset * ny
            p += 2 * (COLUMNS + 1)
        }
    }
}
