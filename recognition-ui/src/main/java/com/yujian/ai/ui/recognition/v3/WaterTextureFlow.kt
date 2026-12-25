package com.yujian.ai.ui.recognition.v3

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin

/** Shared state contract for continuous water fold texture displacement (RC-05). */
enum class WaterFlowState(val ampMultiplier: Float, val speedMultiplier: Float) {
    IDLE(ampMultiplier = 1.0f, speedMultiplier = 1.0f),
    ACTIVATED(ampMultiplier = 1.48f, speedMultiplier = 1.38f),
    DECAYING(ampMultiplier = 1.18f, speedMultiplier = 1.12f),
    REDUCE_MOTION(ampMultiplier = 0.0f, speedMultiplier = 0.0f),
    BACKGROUND(ampMultiplier = 0.0f, speedMultiplier = 0.0f),
}

/**
 * Pure-Kotlin water texture displacement & refraction kernel shared identically across:
 * 1) Hardware API 33+ AGSL [RuntimeShader] per-pixel displacement (`WaterTextureFlow.draw`),
 * 2) Compatibility `drawBitmapMesh` grid displacement on API 24–32 / software Canvas, and
 * 3) Deterministic JVM pixel buffer tests (`renderDisplacedArgb`).
 */
object WaterTextureFlowKernel {
    const val BASE_AMP_U = 0.0082f
    const val BASE_AMP_V = 0.0054f
    const val REFRACTION_STRENGTH = 0.055f

    private const val TWO_PI = (PI * 2.0).toFloat()

    /**
     * Smooth edge-clamping envelope `E(u, v) ∈ [0, 1]` that anchors the water horizon seam
     * ([waterTopNorm]), left/right screen borders, and bottom edge so displaced folds never
     * tear or expose out-of-bounds pixels.
     */
    fun edgeWeight(u: Float, v: Float, waterTopNorm: Float): Float {
        val top = waterTopNorm.coerceIn(0f, 0.96f)
        val topSpan = ((1f - top) * 0.22f).coerceIn(0.03f, 0.12f)
        val topFade = smoothstep(top, (top + topSpan).coerceAtMost(0.99f), v)
        val botFade = 1f - smoothstep(0.93f, 1.0f, v)
        val sideFade = smoothstep(0.0f, 0.055f, u) * (1f - smoothstep(0.945f, 1.0f, u))
        return (topFade * botFade * sideFade).coerceIn(0f, 1f)
    }

    /** Multi-frequency continuous UV displacement `(dx, dy)` in normalized `[0, 1]` texture space. */
    fun displacement(
        u: Float,
        v: Float,
        timeSec: Float,
        waterTopNorm: Float,
        state: WaterFlowState = WaterFlowState.IDLE,
        strength: Float = 1f,
    ): Pair<Float, Float> {
        val gain = (strength.coerceIn(0f, 1.5f) * state.ampMultiplier)
        if (gain <= 0.0001f) return 0f to 0f
        val env = edgeWeight(u, v, waterTopNorm)
        if (env <= 0.0001f) return 0f to 0f
        val t = timeSec * state.speedMultiplier
        // Three incommensurate frequencies create natural non-repeating water fold drift.
        val wx = 0.55f * sin(TWO_PI * (1.7f * u - 0.22f * t) + 3.1f * v) +
            0.30f * sin(TWO_PI * (3.1f * u + 0.15f * t) - 5.4f * v) +
            0.15f * cos(TWO_PI * (0.9f * u + 0.09f * t) + 8.3f * v)
        val wy = 0.58f * sin(TWO_PI * (2.4f * v - 0.25f * t) + 2.2f * u) +
            0.28f * cos(TWO_PI * (4.3f * v + 0.17f * t) - 4.7f * u) +
            0.14f * sin(TWO_PI * (1.2f * v + 0.11f * t) + 6.9f * u)
        return (env * BASE_AMP_U * gain * wx) to (env * BASE_AMP_V * gain * wy)
    }

    /** Clamped source UV coordinate `(u', v')` after displacement. */
    fun displacedUv(
        u: Float,
        v: Float,
        timeSec: Float,
        waterTopNorm: Float,
        state: WaterFlowState = WaterFlowState.IDLE,
        strength: Float = 1f,
    ): Pair<Float, Float> {
        val (dx, dy) = displacement(u, v, timeSec, waterTopNorm, state, strength)
        return (u + dx).coerceIn(0f, 1f) to (v + dy).coerceIn(0f, 1f)
    }

    /**
     * Subtle local caustic refraction term coupled directly to the wave slope derivative.
     * Positive = compressed bright fold crest; negative = expanded subtle trough.
     */
    fun refractionShade(
        u: Float,
        v: Float,
        timeSec: Float,
        waterTopNorm: Float,
        state: WaterFlowState = WaterFlowState.IDLE,
        strength: Float = 1f,
    ): Float {
        val gain = (strength.coerceIn(0f, 1.5f) * state.ampMultiplier)
        if (gain <= 0.0001f) return 0f
        val env = edgeWeight(u, v, waterTopNorm)
        if (env <= 0.0001f) return 0f
        val eps = 0.008f
        val (dxR, _) = displacement((u + eps).coerceAtMost(1f), v, timeSec, waterTopNorm, state, strength)
        val (dxL, _) = displacement((u - eps).coerceAtLeast(0f), v, timeSec, waterTopNorm, state, strength)
        val (_, dyD) = displacement(u, (v + eps).coerceAtMost(1f), timeSec, waterTopNorm, state, strength)
        val (_, dyU) = displacement(u, (v - eps).coerceAtLeast(0f), timeSec, waterTopNorm, state, strength)
        val divergence = ((dxR - dxL) + (dyD - dyU)) / (2f * eps)
        return (-divergence * REFRACTION_STRENGTH * env).coerceIn(-0.08f, 0.08f)
    }

    /** Piecewise-linear continuous mapping from source normalized rows to destination normalized rows. */
    fun mapRowNormalized(srcNorm: Float, srcKnots: FloatArray, dstKnots: FloatArray): Float {
        val s = srcNorm.coerceIn(0f, 1f)
        val n = srcKnots.size.coerceAtMost(dstKnots.size)
        if (n < 2) return s
        if (s <= srcKnots[0]) return dstKnots[0]
        for (i in 0 until n - 1) {
            val a = srcKnots[i]
            val b = srcKnots[i + 1]
            if (s <= b) {
                val span = (b - a).coerceAtLeast(1e-6f)
                val t = ((s - a) / span).coerceIn(0f, 1f)
                return dstKnots[i] + (dstKnots[i + 1] - dstKnots[i]) * t
            }
        }
        return dstKnots[n - 1]
    }

    /**
     * Exact pure-Kotlin bilinear texture displacement renderer for deterministic JVM verification
     * and offline image assertions.
     */
    fun renderDisplacedArgb(
        src: IntArray,
        width: Int,
        height: Int,
        timeSec: Float,
        waterTopNorm: Float,
        state: WaterFlowState = WaterFlowState.IDLE,
        strength: Float = 1f,
    ): IntArray {
        require(width > 0 && height > 0 && src.size >= width * height)
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val v = (y + 0.5f) / height
            val rowOff = y * width
            for (x in 0 until width) {
                val u = (x + 0.5f) / width
                val (su, sv) = displacedUv(u, v, timeSec, waterTopNorm, state, strength)
                val px = (su * width - 0.5f).coerceIn(0f, (width - 1).toFloat())
                val py = (sv * height - 0.5f).coerceIn(0f, (height - 1).toFloat())
                val argb = sampleBilinear(src, width, height, px, py)
                val shade = refractionShade(u, v, timeSec, waterTopNorm, state, strength)
                out[rowOff + x] = applyRefractionTint(argb, shade)
            }
        }
        return out
    }

    private fun sampleBilinear(src: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        val x0 = floor(x).toInt().coerceIn(0, w - 1)
        val y0 = floor(y).toInt().coerceIn(0, h - 1)
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val fx = x - x0
        val fy = y - y0
        val c00 = src[y0 * w + x0]
        val c10 = src[y0 * w + x1]
        val c01 = src[y1 * w + x0]
        val c11 = src[y1 * w + x1]
        fun ch(shift: Int): Int {
            val v00 = (c00 ushr shift) and 0xFF
            val v10 = (c10 ushr shift) and 0xFF
            val v01 = (c01 ushr shift) and 0xFF
            val v11 = (c11 ushr shift) and 0xFF
            val top = v00 + (v10 - v00) * fx
            val bot = v01 + (v11 - v01) * fx
            return (top + (bot - top) * fy).roundToInt().coerceIn(0, 255)
        }
        return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun applyRefractionTint(argb: Int, shade: Float): Int {
        if (shade == 0f) return argb
        val a = (argb ushr 24) and 0xFF
        val delta = shade * 255f
        val r = (((argb ushr 16) and 0xFF) + delta * 0.75f).roundToInt().coerceIn(0, 255)
        val g = (((argb ushr 8) and 0xFF) + delta * 0.96f).roundToInt().coerceIn(0, 255)
        val b = ((argb and 0xFF) + delta * 1.00f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

/**
 * Shared real water-fold texture displacement renderer (RC-05).
 *
 * - On API 33+ hardware canvases: executes a single AGSL [RuntimeShader] sampling the real
 *   original water plate (`BitmapShader` linear + clamp) with smooth multi-frequency UV
 *   displacement and subtle slope-coupled refraction.
 * - On API 24–32 or software canvases: renders a continuous `drawBitmapMesh` grid displacing
 *   the **exact same original water bitmap** with the **exact same kernel equations**.
 * - On `REDUCE_MOTION` / `BACKGROUND`: draws zero displacement (strictly static plate).
 */
object WaterTextureFlow {
    private const val TWO_PI = 6.2831853f
    private const val MESH_COLS = 28
    private const val MESH_ROWS = 20

    private val AGSL_SOURCE = """
        uniform shader waterTex;
        uniform float2 uViewport;
        uniform float2 uTexSize;
        uniform float2 uDstOffset;
        uniform float2 uDstSize;
        uniform float uTime;
        uniform float uWaterTop;
        uniform float uAmpGain;
        uniform float uSpeed;

        float envWeight(float2 uv, float topNorm) {
            float tNorm = clamp(topNorm, 0.0, 0.96);
            float topSpan = clamp((1.0 - tNorm) * 0.22, 0.03, 0.12);
            float topFade = smoothstep(tNorm, min(tNorm + topSpan, 0.99), uv.y);
            float botFade = 1.0 - smoothstep(0.93, 1.0, uv.y);
            float sideFade = smoothstep(0.0, 0.055, uv.x) * (1.0 - smoothstep(0.945, 1.0, uv.x));
            return clamp(topFade * botFade * sideFade, 0.0, 1.0);
        }

        float2 disp(float2 uv, float t, float topNorm, float gain) {
            float env = envWeight(uv, topNorm);
            float wx = 0.55 * sin($TWO_PI * (1.7 * uv.x - 0.22 * t) + 3.1 * uv.y)
                     + 0.30 * sin($TWO_PI * (3.1 * uv.x + 0.15 * t) - 5.4 * uv.y)
                     + 0.15 * cos($TWO_PI * (0.9 * uv.x + 0.09 * t) + 8.3 * uv.y);
            float wy = 0.58 * sin($TWO_PI * (2.4 * uv.y - 0.25 * t) + 2.2 * uv.x)
                     + 0.28 * cos($TWO_PI * (4.3 * uv.y + 0.17 * t) - 4.7 * uv.x)
                     + 0.14 * sin($TWO_PI * (1.2 * uv.y + 0.11 * t) + 6.9 * uv.x);
            return float2(
                env * ${WaterTextureFlowKernel.BASE_AMP_U} * gain * wx,
                env * ${WaterTextureFlowKernel.BASE_AMP_V} * gain * wy
            );
        }

        half4 main(float2 fragCoord) {
            float2 safeDst = max(uDstSize, float2(1.0));
            float2 uv = clamp((fragCoord - uDstOffset) / safeDst, float2(0.0), float2(1.0));
            float t = uTime * uSpeed;
            float2 d = disp(uv, t, uWaterTop, uAmpGain);
            float2 sampleUv = clamp(uv + d, float2(0.0), float2(1.0));
            half4 col = waterTex.eval(sampleUv * uTexSize);

            float eps = 0.008;
            float dxR = disp(float2(min(uv.x + eps, 1.0), uv.y), t, uWaterTop, uAmpGain).x;
            float dxL = disp(float2(max(uv.x - eps, 0.0), uv.y), t, uWaterTop, uAmpGain).x;
            float dyD = disp(float2(uv.x, min(uv.y + eps, 1.0)), t, uWaterTop, uAmpGain).y;
            float dyU = disp(float2(uv.x, max(uv.y - eps, 0.0)), t, uWaterTop, uAmpGain).y;
            float div = ((dxR - dxL) + (dyD - dyU)) / (2.0 * eps);
            float env = envWeight(uv, uWaterTop);
            float shade = clamp(-div * ${WaterTextureFlowKernel.REFRACTION_STRENGTH} * env, -0.08, 0.08);
            half3 rgb = clamp(col.rgb + half3(shade * 0.75, shade * 0.96, shade), half3(0.0), half3(1.0));
            return half4(rgb, col.a);
        }
    """.trimIndent()

    @Volatile private var shader: RuntimeShader? = null
    @Volatile private var boundBitmap: Bitmap? = null
    @Volatile private var boundGenId: Int = -1
    private val shaderLock = Any()
    private val meshVerts = FloatArray(2 * (MESH_COLS + 1) * (MESH_ROWS + 1))

    /**
     * Draws [bitmap] mapped into [dstRect] with continuous UV texture displacement across the
     * water fold region `[waterTopNorm..1.0]`, strictly clipped to `[clipTopPx..dstRect.bottom]`.
     */
    fun draw(
        canvas: Canvas,
        bitmap: Bitmap,
        dstRect: RectF,
        viewportW: Float,
        viewportH: Float,
        timeSec: Float,
        waterTopNorm: Float,
        state: WaterFlowState = WaterFlowState.IDLE,
        strength: Float = 1f,
        alpha: Float = 1f,
        clipTopPx: Float = dstRect.top,
    ): Boolean {
        if (bitmap.isRecycled || dstRect.width() <= 0f || dstRect.height() <= 0f) return false
        val clampedAlpha = alpha.coerceIn(0f, 1f)
        if (clampedAlpha <= 0.004f) return false
        val clampedTop = waterTopNorm.coerceIn(0f, 0.96f)
        val effGain = (strength.coerceIn(0f, 1.5f) * state.ampMultiplier)
        val topClip = clipTopPx.coerceIn(0f, viewportH.coerceAtLeast(dstRect.bottom))
        val save = canvas.save()
        return try {
            canvas.clipRect(
                dstRect.left.coerceAtLeast(0f),
                topClip,
                dstRect.right.coerceAtMost(viewportW.coerceAtLeast(dstRect.right)),
                dstRect.bottom.coerceAtMost(viewportH.coerceAtLeast(dstRect.bottom)),
            )
            if (effGain <= 0.0001f) {
                val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                    this.alpha = (clampedAlpha * 255f).roundToInt().coerceIn(0, 255)
                }
                canvas.drawBitmap(bitmap, null, dstRect, p)
                return true
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && canvas.isHardwareAccelerated) {
                if (drawAgsl(canvas, bitmap, dstRect, viewportW, viewportH, timeSec, clampedTop, effGain, state.speedMultiplier, clampedAlpha)) {
                    return true
                }
            }
            drawMeshFallback(canvas, bitmap, dstRect, timeSec, clampedTop, state, strength, clampedAlpha)
        } finally {
            canvas.restoreToCount(save)
        }
    }

    /** Convenience entry point from Compose [DrawScope] covering the full canvas viewport. */
    fun drawFullViewport(
        scope: DrawScope,
        bitmap: Bitmap,
        timeSec: Float,
        waterTopNorm: Float,
        state: WaterFlowState = WaterFlowState.IDLE,
        strength: Float = 1f,
        alpha: Float = 1f,
        clipTopPx: Float = scope.size.height * waterTopNorm.coerceIn(0f, 0.96f),
    ): Boolean {
        val w = scope.size.width
        val h = scope.size.height
        if (w <= 0f || h <= 0f) return false
        return draw(
            canvas = scope.drawContext.canvas.nativeCanvas,
            bitmap = bitmap,
            dstRect = RectF(0f, 0f, w, h),
            viewportW = w,
            viewportH = h,
            timeSec = timeSec,
            waterTopNorm = waterTopNorm,
            state = state,
            strength = strength,
            alpha = alpha,
            clipTopPx = clipTopPx,
        )
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun drawAgsl(
        canvas: Canvas,
        bitmap: Bitmap,
        dstRect: RectF,
        viewportW: Float,
        viewportH: Float,
        timeSec: Float,
        waterTopNorm: Float,
        ampGain: Float,
        speed: Float,
        alpha: Float,
    ): Boolean = runCatching {
        synchronized(shaderLock) {
            val rs = shader ?: RuntimeShader(AGSL_SOURCE).also { shader = it }
            val gen = bitmap.generationId
            if (boundBitmap !== bitmap || boundGenId != gen) {
                val bs = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    filterMode = BitmapShader.FILTER_MODE_LINEAR
                }
                rs.setInputShader("waterTex", bs)
                boundBitmap = bitmap
                boundGenId = gen
            }
            rs.setFloatUniform("uViewport", viewportW, viewportH)
            rs.setFloatUniform("uTexSize", bitmap.width.toFloat(), bitmap.height.toFloat())
            rs.setFloatUniform("uDstOffset", dstRect.left, dstRect.top)
            rs.setFloatUniform("uDstSize", dstRect.width(), dstRect.height())
            rs.setFloatUniform("uTime", timeSec)
            rs.setFloatUniform("uWaterTop", waterTopNorm)
            rs.setFloatUniform("uAmpGain", ampGain)
            rs.setFloatUniform("uSpeed", speed)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.shader = rs
                this.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
            }
            canvas.drawRect(dstRect, paint)
        }
        true
    }.getOrDefault(false)

    private fun drawMeshFallback(
        canvas: Canvas,
        bitmap: Bitmap,
        dstRect: RectF,
        timeSec: Float,
        waterTopNorm: Float,
        state: WaterFlowState,
        strength: Float,
        alpha: Float,
    ): Boolean {
        val dstW = dstRect.width()
        val dstH = dstRect.height()
        synchronized(meshVerts) {
            for (j in 0..MESH_ROWS) {
                val v = j.toFloat() / MESH_ROWS
                for (i in 0..MESH_COLS) {
                    val u = i.toFloat() / MESH_COLS
                    // Inverse displacement moves mesh vertices smoothly so texture folds drift in place.
                    val (dx, dy) = WaterTextureFlowKernel.displacement(u, v, timeSec, waterTopNorm, state, strength)
                    val k = 2 * (j * (MESH_COLS + 1) + i)
                    meshVerts[k] = dstRect.left + (u - dx).coerceIn(0f, 1f) * dstW
                    meshVerts[k + 1] = dstRect.top + (v - dy).coerceIn(0f, 1f) * dstH
                }
            }
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                this.alpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
            }
            canvas.drawBitmapMesh(bitmap, MESH_COLS, MESH_ROWS, meshVerts, 0, null, 0, paint)
        }
        return true
    }
}
