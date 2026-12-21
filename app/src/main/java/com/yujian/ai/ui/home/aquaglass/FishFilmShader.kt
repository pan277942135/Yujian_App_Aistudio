package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import androidx.annotation.RequiresApi
import com.yujian.ai.R
import com.yujian.ai.ui.recognition.v3.FishVisualGeometrySnapshot
import kotlin.math.cos
import kotlin.math.sin

/**
 * Cached 512x512 repeating caustics texture (`res/drawable-nodpi/fish_film_caustics.png`).
 */
object FishFilmCausticsTexture {
    @Volatile
    private var cached: Bitmap? = null

    fun get(context: Context): Bitmap? {
        cached?.takeIf { !it.isRecycled }?.let { return it }
        return synchronized(this) {
            cached?.takeIf { !it.isRecycled } ?: runCatching {
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                BitmapFactory.decodeResource(context.applicationContext.resources, R.drawable.fish_film_caustics, opts)
                    ?.also { cached = it }
            }.getOrNull()
        }
    }
}

/**
 * Builds and caches an anti-aliased single-channel contour alpha mask mapped through the exact
 * photo cover/fit matrix (`upright -> local photo view px`), with ~0.75dp soft inner feather.
 */
object FishContourMaskBuilder {
    private val maskCache = object : LruCache<String, Bitmap>(12) {}

    fun buildPath(pathBytes: ByteArray, scaleX: Float, scaleY: Float, offsetX: Float, offsetY: Float): Path? {
        val floats = FishVisualGeometrySnapshot.decodeSegments(pathBytes) ?: return null
        val segs = floats.size / 8
        if (segs <= 0) return null
        val path = Path()
        path.moveTo(offsetX + floats[0] * scaleX, offsetY + floats[1] * scaleY)
        for (i in 0 until segs) {
            val o = i * 8
            path.cubicTo(
                offsetX + floats[o + 2] * scaleX,
                offsetY + floats[o + 3] * scaleY,
                offsetX + floats[o + 4] * scaleX,
                offsetY + floats[o + 5] * scaleY,
                offsetX + floats[o + 6] * scaleX,
                offsetY + floats[o + 7] * scaleY,
            )
        }
        path.close()
        return path
    }

    fun getOrCreateMask(
        contourSha256: String,
        pathBytes: ByteArray,
        widthPx: Int,
        heightPx: Int,
        uprightW: Int,
        uprightH: Int,
        featherPx: Float = 1.5f,
    ): Bitmap? {
        if (widthPx <= 1 || heightPx <= 1 || uprightW <= 0 || uprightH <= 0) return null
        val key = "$contourSha256|${widthPx}x$heightPx"
        maskCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }

        val coverScale = maxOf(widthPx.toFloat() / uprightW, heightPx.toFloat() / uprightH)
        val drawW = uprightW * coverScale
        val drawH = uprightH * coverScale
        val offsetX = (widthPx - drawW) * 0.5f
        val offsetY = (heightPx - drawH) * 0.49f
        val path = buildPath(pathBytes, drawW, drawH, offsetX, offsetY) ?: return null

        val bmp = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ALPHA_8)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            if (featherPx > 0.25f) {
                maskFilter = BlurMaskFilter(featherPx, BlurMaskFilter.Blur.INNER)
            }
        }
        canvas.drawPath(path, paint)
        maskCache.put(key, bmp)
        return bmp
    }
}

/**
 * Water-film caustics renderer (`AIStudio_KF00_V22_FINAL.md` §03).
 *
 * - API 33+: isolated `RuntimeShader` matching `dev/FishFilm.agsl` (premultiplied alpha).
 * - Pre-API 33: cached `BitmapShader` caustics + contour clip + wet/warm-white highlight gradient
 *   (no displacement/blur, preserves mask confinement, direction, and pacing).
 */
object FishFilmRenderer {
    private const val FISH_FILM_AGSL = """
uniform shader photo;
uniform shader mask;
uniform shader caustics;
uniform float2 center;
uniform float imageWidth;
uniform float vertical;
uniform float strength;
uniform float phase;
uniform float direction;
half4 main(float2 p) {
    half4 base = photo.eval(p);
    float m = float(mask.eval(p).a);
    if (m <= 0.001 || strength <= 0.001) return base;
    float w = max(1.0, imageWidth);
    float u = direction * (phase - 0.48);
    float2 q = (p - center) / w - mix(float2(0.64, -0.087), float2(0.09, -0.54), vertical) * u;
    float angle = mix(0.33, -0.19, vertical);
    float2 z = float2(cos(angle) * q.x - sin(angle) * q.y, sin(angle) * q.x + cos(angle) * q.y);
    z /= mix(float2(1.0, 0.70), float2(0.68, 1.0), vertical);
    float r = length(z) / mix(0.35, 0.29, vertical);
    float gate = 1.0 - smoothstep(0.30, 1.19, r);
    float2 a = (p - center) / w - float2(0.29 * u, -0.2 * (phase - 0.5));
    float b = 0.41 - u * 0.2;
    float2 uv = float2(cos(b) * a.x - sin(b) * a.y, sin(b) * a.x + cos(b) * a.y) / float2(1.5, 1.035);
    float ca = float(caustics.eval(fract(uv) * 512.0).a);
    float offset = direction * (2.25 * sin(q.y * 28.0 + phase * 6.0) + 1.05 * cos(q.y * 65.0 - phase * 5.0)) * exp(-9.0 * q.y * q.y);
    float2 pp = p + float2(offset * min(1.0, w / 540.0), 0.0);
    float3 rgb = mix(float3(base.rgb), float3(photo.eval(pp).rgb), 0.72 * float(mask.eval(pp).a));
    float3 wet = mix(rgb, float3(0.03, 0.35, 0.46) * float(base.a), 0.23 * (1.0 - gate));
    float shine = min(0.86, gate * (ca * 0.85 + 0.21));
    float3 col = mix(wet, float3(1.0, 0.985, 0.845) * float(base.a), shine);
    return half4(half3(mix(float3(base.rgb), col, clamp(m * strength, 0.0, 1.0))), base.a);
}
"""

    fun drawFallbackFilm(
        canvas: Canvas,
        maskPath: Path,
        caustics: Bitmap?,
        widthPx: Float,
        heightPx: Float,
        centerX: Float,
        centerY: Float,
        isVertical: Boolean,
        strength: Float,
        phase: Float,
        direction: Int,
    ) {
        if (strength <= 0.002f || widthPx <= 1f || heightPx <= 1f) return
        val dir = if (direction < 0) -1f else 1f
        val u = dir * (phase - 0.48f)
        val xx = centerX + widthPx * (if (isVertical) 0.09f else 0.64f) * u
        val yy = centerY - widthPx * (if (isVertical) 0.54f else 0.087f) * u
        val q = widthPx * (if (isVertical) 0.29f else 0.35f)

        val save = canvas.save()
        canvas.clipPath(maskPath)

        // Subtle cyan-to-warm-white wet gradient tint strictly inside fish silhouette.
        val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                xx - widthPx * 0.32f,
                yy - widthPx * 0.26f,
                xx + widthPx * 0.28f,
                yy + widthPx * 0.29f,
                intArrayOf(
                    Color.argb((0x40 * strength).toInt().coerceIn(0, 255), 3, 44, 87),
                    Color.argb((0x77 * strength).toInt().coerceIn(0, 255), 5, 102, 140),
                    Color.argb((0x1A * strength).toInt().coerceIn(0, 255), 103, 224, 229),
                    Color.argb((0x38 * strength).toInt().coerceIn(0, 255), 255, 247, 204),
                    Color.argb((0x50 * strength).toInt().coerceIn(0, 255), 8, 119, 138),
                ),
                floatArrayOf(0f, 0.26f, 0.47f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, widthPx, heightPx, tintPaint)

        // Warm-white sun pool.
        val poolPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                xx,
                yy,
                q.coerceAtLeast(1f),
                intArrayOf(
                    Color.argb((0x54 * strength).toInt().coerceIn(0, 255), 255, 246, 199),
                    Color.argb((0x30 * strength).toInt().coerceIn(0, 255), 255, 233, 174),
                    Color.argb((0x20 * strength).toInt().coerceIn(0, 255), 117, 233, 242),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 0.77f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, widthPx, heightPx, poolPaint)

        // Repeating caustics alpha texture clipped strictly to the fish silhouette.
        if (caustics != null && !caustics.isRecycled) {
            val mat = Matrix().apply {
                val sx = (widthPx * 1.5f) / 512f
                val sy = (widthPx * 1.035f) / 512f
                postScale(sx, sy)
                postRotate(((-0.41f + u * 0.2f) * 180f / Math.PI).toFloat())
                postTranslate(centerX + widthPx * u * 0.29f, centerY - widthPx * (phase - 0.5f) * 0.2f)
            }
            val caPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(caustics, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
                    setLocalMatrix(mat)
                }
                alpha = (0.72f * strength * 255f).toInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
            }
            canvas.drawRect(0f, 0f, widthPx, heightPx, caPaint)
        }

        canvas.restoreToCount(save)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun buildShaderOrNull(): RuntimeShader? = runCatching {
        RuntimeShader(FISH_FILM_AGSL)
    }.getOrNull()

    /** Computes the highlight pool center (local px) for unit tests and overlay inspection. */
    fun poolCenter(
        centerX: Float,
        centerY: Float,
        imageWidth: Float,
        isVertical: Boolean,
        phase: Float,
        direction: Int,
    ): Pair<Float, Float> {
        val dir = if (direction < 0) -1f else 1f
        val u = dir * (phase - 0.48f)
        val xx = centerX + imageWidth * (if (isVertical) 0.09f else 0.64f) * u
        val yy = centerY - imageWidth * (if (isVertical) 0.54f else 0.087f) * u
        return xx to yy
    }

    @Suppress("unused")
    private fun unusedMath() = sin(0.0) + cos(0.0)
}
