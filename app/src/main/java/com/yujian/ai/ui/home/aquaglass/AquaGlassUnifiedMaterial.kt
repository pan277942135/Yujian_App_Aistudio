package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class AquaGlassMaterialPath { AGSL, CANVAS }
internal enum class AquaGlassMaterialCommand { PANEL, EDGE }
internal data class AquaGlassMaterialPass(
    val path: AquaGlassMaterialPath,
    val commands: List<AquaGlassMaterialCommand> = listOf(
        AquaGlassMaterialCommand.PANEL, AquaGlassMaterialCommand.EDGE,
    ),
)

private val AGSL_PASS = AquaGlassMaterialPass(AquaGlassMaterialPath.AGSL)
private val CANVAS_PASS = AquaGlassMaterialPass(AquaGlassMaterialPath.CANVAS)
internal fun aquaGlassMaterialPass(programReady: Boolean, accelerated: Boolean): AquaGlassMaterialPass =
    if (programReady && accelerated) AGSL_PASS else CANVAS_PASS

private data class PreparedMaterialImages(
    val source: Bitmap,
    val fullResolution: Bitmap,
    val lowFrequency: Bitmap?,
)

/** C0 photo snapshot -> one panel composite (C1) -> one SDF glass edge composite (C2). */
@Composable
internal fun AquaGlassUnifiedMaterial(c0: Bitmap?, geometry: AquaGlassCardGeometryPx) {
    val shader = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { RuntimeShader(PROGRAM) }.getOrNull() else null }
    val images by produceState<PreparedMaterialImages?>(null, c0, geometry.width, geometry.height) {
        value = null
        val source = c0
        if (source == null || source.isRecycled) return@produceState
        value = withContext(Dispatchers.Default) {
            prepareMaterialImages(source, geometry)
        }
    }
    val activeImages = images?.takeIf { it.source === c0 }
    val prepared = remember(shader, activeImages, geometry) {
        if (Build.VERSION.SDK_INT < 33 || shader == null || activeImages == null) false
        else runCatching {
            shader.setInputShader("uUnder", BitmapShader(
                activeImages.fullResolution, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP,
            ))
            val blur = activeImages.lowFrequency ?: activeImages.fullResolution
            shader.setInputShader("uBlur", BitmapShader(blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            shader.setFloatUniform("uUnderScale",
                activeImages.fullResolution.width / geometry.width.toFloat(),
                activeImages.fullResolution.height / geometry.height.toFloat())
            shader.setFloatUniform("uBlurScale",
                blur.width / geometry.width.toFloat(), blur.height / geometry.height.toFloat())
            shader.setFloatUniform("uBlurMix", if (activeImages.lowFrequency != null) 0.14f else 0f)
            shader.setFloatUniform("uSize", geometry.width.toFloat(), geometry.height.toFloat())
            shader.setFloatUniform("uRadius", geometry.radius)
            shader.setFloatUniform("uEdge", geometry.edge)
            shader.setFloatUniform("uPanelTop", geometry.panelTop)
            shader.setFloatUniform("uWaveAmp", geometry.waveAmplitude)
            shader.setFloatUniform("uPanelVisible", if (geometry.panelVisible) 1f else 0f)
            true
        }.getOrDefault(false)
    }
    val fallback = remember(geometry) { AquaGlassCanvasFallback(geometry) }
    val shaderPaint = remember(shader) {
        if (Build.VERSION.SDK_INT >= 33 && shader != null) hardwarePaint(shader) else null
    }
    val hardwareReported = remember(c0, geometry) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val fallbackReported = remember(c0, geometry) { java.util.concurrent.atomic.AtomicBoolean(false) }
    LaunchedEffect(shader, prepared, c0, geometry) {
        android.util.Log.i("KF00AquaGlass", "material_prepare sdk=${Build.VERSION.SDK_INT} " +
            "compile=${shader != null} bind=$prepared c0=${c0 != null} " +
            "geometry=${geometry.width}x${geometry.height}@${geometry.panelTop}")
    }
    ComposeCanvas(Modifier.fillMaxSize().testTag("aqua-home-unified-material")) {
        drawIntoCanvas { composeCanvas ->
            val native = composeCanvas.nativeCanvas
            // A hardware RuntimeShader is never sent to a software bitmap canvas.
            if (shaderPaint != null &&
                aquaGlassMaterialPass(prepared, native.isHardwareAccelerated).path == AquaGlassMaterialPath.AGSL
            ) {
                val ok = runCatching {
                    native.drawRect(0f, 0f, geometry.width.toFloat(), geometry.height.toFloat(), shaderPaint)
                }.isSuccess
                if (ok) {
                    if (hardwareReported.compareAndSet(false, true)) {
                        android.util.Log.i("KF00AquaGlass", "material_draw=AGSL panel=${geometry.panelVisible} edge=1")
                    }
                    return@drawIntoCanvas
                }
            }
            fallback.draw(native, activeImages?.lowFrequency, activeImages?.fullResolution)
            if (fallbackReported.compareAndSet(false, true)) {
                val reason = when {
                    Build.VERSION.SDK_INT < 33 -> "API_LT_33"
                    shader == null -> "SHADER_COMPILE"
                    activeImages == null || !prepared -> "SHADER_BIND_OR_C0"
                    !native.isHardwareAccelerated -> "SOFTWARE_CANVAS"
                    else -> "SHADER_DRAW"
                }
                android.util.Log.i("KF00AquaGlass", "material_draw=CANVAS reason=$reason panel=${geometry.panelVisible} edge=1")
            }
        }
    }
}

private fun prepareMaterialImages(source: Bitmap, geometry: AquaGlassCardGeometryPx): PreparedMaterialImages? {
    if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
    val full = if (Build.VERSION.SDK_INT >= 26 && source.config == Bitmap.Config.HARDWARE) {
        runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: source
    } else source
    val blurInput = if (Build.VERSION.SDK_INT >= 26 && full.config == Bitmap.Config.HARDWARE) {
        runCatching { full.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
    } else full
    val targetMaxEdge = maxOf(geometry.width, geometry.height).coerceAtMost(64)
    val scale = targetMaxEdge.toFloat() / maxOf(source.width, source.height)
    val lowFrequency = blurInput?.let { input ->
        val width = (input.width * scale).toInt().coerceAtLeast(1)
        val height = (input.height * scale).toInt().coerceAtLeast(1)
        runCatching { Bitmap.createScaledBitmap(input, width, height, true) }.getOrNull()
    }
    blurInput?.takeIf { it !== full && it !== source && it !== lowFrequency && !it.isRecycled }?.recycle()
    return PreparedMaterialImages(source, full, lowFrequency)
}

@RequiresApi(33)
private fun hardwarePaint(shader: RuntimeShader): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    this.shader = shader
}

private class AquaGlassCanvasFallback(private val g: AquaGlassCardGeometryPx) {
    private val card = Path().apply {
        addRoundRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), g.radius, g.radius, Path.Direction.CW)
    }
    private val panel = Path().apply {
        moveTo(0f, g.waveY(0f))
        for (i in 1..32) {
            val x = g.width * i / 32f
            lineTo(x, g.waveY(x))
        }
        lineTo(g.width.toFloat(), g.height.toFloat())
        lineTo(0f, g.height.toFloat())
        close()
    }
    private val crest = Path().apply {
        moveTo(0f, g.waveY(0f))
        for (i in 1..32) {
            val x = g.width * i / 32f
            lineTo(x, g.waveY(x))
        }
    }
    private val photoRect = android.graphics.Rect(0, 0, g.width, g.height)
    private val backdropPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 149 }
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        alpha = 200
        color = PEARL_COLOR
    }
    private val crestPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        shader = LinearGradient(0f, 0f, g.width.toFloat(), 0f,
            0x33FFFFFF, 0x1FD6FBF2, Shader.TileMode.MIRROR)
    }
    private val edgeBand = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        addRoundRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), g.radius, g.radius, Path.Direction.CW)
        val inset = (g.edge * 2f).coerceAtMost(minOf(g.width, g.height) / 3f)
        val innerRadius = (g.radius - inset).coerceAtLeast(0f)
        addRoundRect(inset, inset, g.width - inset, g.height - inset,
            innerRadius, innerRadius, Path.Direction.CW)
    }
    private val edgeTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, g.height.toFloat(), g.width.toFloat(), 0f,
            intArrayOf(0x14D8FFFF, 0x2CFFFFFF, 0x40FFFFFF),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }
    private val refractionPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 0x66
    }
    private val cardRect = RectF(0f, 0f, g.width.toFloat(), g.height.toFloat())
    private val refractedRect = RectF()

    private fun drawRefraction(canvas: Canvas, bitmap: Bitmap, dx: Float, dy: Float, clip: RectF) {
        canvas.save()
        canvas.clipPath(edgeBand)
        canvas.clipRect(clip)
        refractedRect.set(cardRect)
        refractedRect.offset(dx, dy)
        canvas.drawBitmap(bitmap, null, refractedRect, refractionPaint)
        canvas.restore()
    }

    fun draw(canvas: Canvas, lowFrequency: Bitmap?, source: Bitmap?) {
        canvas.save()
        if (g.panelVisible) {
            canvas.clipPath(card)
            canvas.clipPath(panel)
            if (lowFrequency != null && !lowFrequency.isRecycled) {
                canvas.drawBitmap(lowFrequency, null, photoRect, backdropPaint)
            }
            canvas.drawRect(0f, g.panelTop, g.width.toFloat(), g.height.toFloat(), panelPaint)
        }
        canvas.restore()
        if (g.panelVisible) canvas.drawPath(crest, crestPaint)
        val refractionSource = source?.takeUnless {
            it.isRecycled || (Build.VERSION.SDK_INT >= 26 && it.config == Bitmap.Config.HARDWARE)
        }
            ?: lowFrequency?.takeUnless { it.isRecycled }
        if (refractionSource != null) {
            val shift = g.edge * 0.78f
            val midX = g.width / 2f
            val midY = g.height / 2f
            drawRefraction(canvas, refractionSource, shift, shift, RectF(0f, 0f, midX, midY))
            drawRefraction(canvas, refractionSource, -shift, shift, RectF(midX, 0f, g.width.toFloat(), midY))
            drawRefraction(canvas, refractionSource, shift, -shift, RectF(0f, midY, midX, g.height.toFloat()))
            drawRefraction(canvas, refractionSource, -shift, -shift,
                RectF(midX, midY, g.width.toFloat(), g.height.toFloat()))
        }
        canvas.drawPath(edgeBand, edgeTintPaint)
    }
}

private const val PROGRAM = """
uniform shader uUnder;
uniform shader uBlur;
uniform float2 uSize;
uniform float uRadius;
uniform float uEdge;
uniform float uPanelTop;
uniform float uWaveAmp;
uniform float uPanelVisible;
uniform float uBlurMix;
uniform float2 uUnderScale;
uniform float2 uBlurScale;

float sdf(float2 p) {
    float2 q = abs(p - uSize * 0.5) - (uSize * 0.5 - uRadius);
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - uRadius;
}
half4 main(float2 p) {
    float d = sdf(p);
    float inside = 1.0 - smoothstep(-0.5, 0.5, d);
    if (inside <= 0.0) return half4(0.0);

    float wave = uPanelTop + uWaveAmp * sin(6.2831853 * p.x / uSize.x);
    float panel = uPanelVisible * smoothstep(wave - 0.8, wave + 0.8, p.y) * inside;
    half3 blurred = uBlur.eval(p * uBlurScale).rgb;
    half3 pearl = mix(half3(0.94, 0.985, 0.975), blurred, half(uBlurMix));
    float crest = uPanelVisible * (1.0 - smoothstep(0.0, 1.5, abs(p.y - wave))) * inside;
    half panelAlpha = half(clamp(panel * 0.91 + crest * 0.18, 0.0, 1.0));
    half3 panelRgb = mix(pearl, half3(1.0), half(crest * 0.12));
    half4 c1 = half4(panelRgb * panelAlpha, panelAlpha);

    float edge = (1.0 - smoothstep(-uEdge, 0.0, d)) * smoothstep(-uEdge * 2.0, -uEdge, d);
    float2 normal = normalize(float2(
        sdf(p + float2(1.0, 0.0)) - sdf(p - float2(1.0, 0.0)),
        sdf(p + float2(0.0, 1.0)) - sdf(p - float2(0.0, 1.0))) + 0.0001);
    half3 refracted = uUnder.eval(clamp(p - normal * edge * 1.6,
        float2(0.0), uSize - 1.0) * uUnderScale).rgb;
    float directional = max(dot(normal, normalize(float2(0.7, -0.7))), 0.0);
    float thickness = edge * inside;
    half3 glass = mix(refracted, half3(0.91, 1.0, 0.99), half(0.12 + 0.24 * directional));
    float edgeAlpha = thickness * (0.42 + 0.18 * directional);
    half a = half(edgeAlpha);
    return half4(glass * a + c1.rgb * (1.0 - a), a + c1.a * (1.0 - a));
}
"""

private const val PEARL_COLOR = 0xFFF0FBF9.toInt()
