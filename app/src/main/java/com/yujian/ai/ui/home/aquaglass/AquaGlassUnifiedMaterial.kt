package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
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

/** Cross-API material shader contract; concrete implementation lives in an API 33+ class. */
internal interface AquaGlassMaterialProgram {
    val paint: Paint
    fun prepare(
        fullResolution: Bitmap,
        lowFrequency: Bitmap?,
        geometry: AquaGlassCardGeometryPx,
        homeTint: FloatArray?,
    ): Boolean
    fun setR3Light(light: HomeR3Motion.Light)
}

/** C0 photo snapshot -> one panel composite (C1) -> one SDF glass edge composite (C2). */
@Composable
internal fun AquaGlassUnifiedMaterial(
    c0: Bitmap?,
    geometry: AquaGlassCardGeometryPx,
    light: HomeR3Motion.Light,
) {
    val home = LocalHomeR3.current
    val sourceCode = if (home == null) PROGRAM else home.glass
    val program: AquaGlassMaterialProgram? = remember(sourceCode) {
        if (Build.VERSION.SDK_INT >= 33 && sourceCode != null) {
            AquaGlassMaterialShaderFactory33.createOrNull(sourceCode)
        } else null
    }
    val images by produceState<PreparedMaterialImages?>(null, c0, geometry.width, geometry.height) {
        value = null
        val source = c0
        if (source == null || source.isRecycled) return@produceState
        value = withContext(Dispatchers.Default) {
            prepareMaterialImages(source, geometry)
        }
    }
    val activeImages = images?.takeIf { it.source === c0 }
    val prepared = remember(program, activeImages, geometry, home?.tint) {
        if (Build.VERSION.SDK_INT < 33 || program == null || activeImages == null) false
        else {
            // The recorded C0 ends at the photo slot. CLAMP extends its last valid
            // pixels behind the waterline without stretching the whole photograph.
            program.prepare(
                fullResolution = activeImages.fullResolution,
                lowFrequency = activeImages.lowFrequency,
                geometry = geometry,
                homeTint = home?.tint,
            )
        }
    }
    val fallback = remember(geometry, home?.tint) { AquaGlassCanvasFallback(geometry, home?.tint) }
    val shaderPaint = program?.paint
    val hardwareReported = remember(c0, geometry) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val fallbackReported = remember(c0, geometry) { java.util.concurrent.atomic.AtomicBoolean(false) }
    LaunchedEffect(program, prepared, c0, geometry) {
        android.util.Log.i("KF00AquaGlass", "material_prepare sdk=${Build.VERSION.SDK_INT} " +
            "compile=${program != null} bind=$prepared c0=${c0 != null} " +
            "geometry=${geometry.width}x${geometry.height}@${geometry.panelTop}")
    }
    // Keep just the transparent optical overlay in its own render layer. Stationary
    // cards can reuse it while the water, photograph or fish underneath is animated.
    ComposeCanvas(Modifier.fillMaxSize().graphicsLayer {
        compositingStrategy = CompositingStrategy.Offscreen
    }.testTag("aqua-home-unified-material")) {
        drawIntoCanvas { composeCanvas ->
            val native = composeCanvas.nativeCanvas
            // A hardware RuntimeShader is never sent to a software bitmap canvas.
            if (shaderPaint != null && program != null &&
                aquaGlassMaterialPass(prepared, native.isHardwareAccelerated).path == AquaGlassMaterialPath.AGSL
            ) {
                val ok = runCatching {
                    if (Build.VERSION.SDK_INT >= 33 && home != null) {
                        program.setR3Light(light)
                    }
                    val saveCount = native.save()
                    try {
                        if (Build.VERSION.SDK_INT >= 33 && home != null) {
                            // The cubic waterline lies inside its control hull (minimum -24s).
                            // Exclude only the guaranteed transparent interior of HomeR3Glass.
                            val w = geometry.width.toFloat()
                            val s = w / 620f
                            val inset = kotlin.math.ceil(maxOf(geometry.radius, 1.58f * maxOf(1f, geometry.edge), 10f * s)) + 1f
                            val end = minOf(geometry.height - inset, geometry.panelTop - 29f * s - 2f)
                            if (w > 2f * inset && end > inset) {
                                native.clipOutRect(inset, inset, w - inset, end)
                            }
                        }
                        native.drawRect(0f, 0f, geometry.width.toFloat(), geometry.height.toFloat(), shaderPaint)
                    } finally {
                        native.restoreToCount(saveCount)
                    }
                }.isSuccess
                if (ok) {
                    if (hardwareReported.compareAndSet(false, true)) {
                        android.util.Log.i("KF00AquaGlass", "material_draw=AGSL panel=${geometry.panelVisible} edge=1")
                    }
                    return@drawIntoCanvas
                }
            }
            fallback.draw(native, activeImages?.lowFrequency, activeImages?.fullResolution, light)
            if (fallbackReported.compareAndSet(false, true)) {
                val reason = when {
                    Build.VERSION.SDK_INT < 33 -> "API_LT_33"
                    program == null -> "SHADER_COMPILE"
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
    val targetMaxEdge = maxOf(geometry.width, geometry.height).coerceAtMost(96)
    val scale = targetMaxEdge.toFloat() / maxOf(source.width, source.height)
    val lowFrequency = blurInput?.let { input ->
        val width = (input.width * scale).toInt().coerceAtLeast(1)
        val height = (input.height * scale).toInt().coerceAtLeast(1)
        runCatching { // Cascaded reductions integrate a 2-D footprint instead of sampling isolated stripes.
            val targetWidth = maxOf(2, width / 8)
            val targetHeight = maxOf(2, height / 8)
            var sample = input
            while (sample.width > targetWidth || sample.height > targetHeight) {
                sample = Bitmap.createScaledBitmap(
                    sample, maxOf(targetWidth, sample.width / 2),
                    maxOf(targetHeight, sample.height / 2), true,
                )
            }
            Bitmap.createScaledBitmap(sample, width, height, true)
        }.getOrNull()
    }
    blurInput?.takeIf { it !== full && it !== source && it !== lowFrequency && !it.isRecycled }?.recycle()
    return PreparedMaterialImages(source, full, lowFrequency)
}

private class AquaGlassCanvasFallback(private val g: AquaGlassCardGeometryPx, tint: FloatArray?) {
    private val s = g.width / AquaGlassReference.HERO_W_PX
    private val card = Path().apply {
        addRoundRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), g.radius, g.radius, Path.Direction.CW)
    }
    private fun wavePath(yShift: Float = 0f): Path = Path().apply {
        moveTo(0f, g.waveY(0f) + yShift)
        val steps = 48
        for (i in 1..steps) {
            val x = g.width * i / steps.toFloat()
            lineTo(x, g.waveY(x) + yShift)
        }
    }
    private val panel = Path().apply {
        moveTo(0f, g.waveY(0f))
        val steps = 48
        for (i in 1..steps) {
            val x = g.width * i / steps.toFloat()
            lineTo(x, g.waveY(x))
        }
        lineTo(g.width.toFloat(), g.height.toFloat())
        lineTo(0f, g.height.toFloat())
        close()
    }
    private val crestShadow = wavePath(-2f * s)
    private val crestBright = wavePath(0f)
    private val crestInner = wavePath(4f * s)
    private val photoRect = android.graphics.Rect(0, 0, g.width, g.height)
    private val backdropPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 239 }
    private val bottomStrip = android.graphics.Rect()
    private val crestBand = RectF(0f, g.panelTop - s, g.width.toFloat(), g.panelTop + 35f * s)
    private val water = tint?.let {
        android.graphics.Color.argb(192, (85 + 92 * it[0]).toInt(), (100 + 106 * it[1]).toInt(), (103 + 103 * it[2]).toInt())
    } ?: 0xC095C1C0.toInt()
    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, g.panelTop, 0f, g.height.toFloat(),
            intArrayOf(
                0xC395B9B6.toInt(),
                water,
                0xC294B6B5.toInt(),
                0xC5B9CFCA.toInt(),
                0xD1D5E8E4.toInt(),
            ),
            floatArrayOf(0f, 0.15f, 0.57f, 0.94f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            g.width * .14f, g.panelTop, g.width * .57f, g.height.toFloat() + g.panelHeight * .53f,
            intArrayOf(
                0x20175362,
                0x06175362,
                0x58FFF7D7,
                0x0BFFFFEF,
                0x38FFFFEF,
            ),
            floatArrayOf(0f, 0.29f, 0.53f, 0.77f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    private val crestShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (7f * s).coerceAtLeast(1.2f)
        color = 0x29045562
    }
    private val crestBrightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (4f * s).coerceAtLeast(1f)
        color = 0xEDFFFFFF.toInt()
    }
    private val crestInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (2f * s).coerceAtLeast(0.8f)
        color = 0x7AFFFFFF
    }
    private val edgeBand = Path().apply {
        fillType = Path.FillType.EVEN_ODD
        addRoundRect(0f, 0f, g.width.toFloat(), g.height.toFloat(), g.radius, g.radius, Path.Direction.CW)
        val inset = (g.edge * 1.55f).coerceAtMost(minOf(g.width, g.height) / 3f)
        val innerRadius = (g.radius - inset).coerceAtLeast(0f)
        addRoundRect(inset, inset, g.width - inset, g.height - inset,
            innerRadius, innerRadius, Path.Direction.CW)
    }
    private val edgeTintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, g.height.toFloat(), g.width.toFloat(), 0f,
            intArrayOf(0xBA11454C.toInt(), 0x82CDF0EE.toInt(), 0xCCFFF4DC.toInt()),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP)
    }
    private val innerGroovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (2f * s).coerceAtLeast(0.8f)
        color = 0x940D4448.toInt()
    }
    private val innerCatchlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = (1.6f * s).coerceAtLeast(0.7f)
        color = 0xADE1FFFF.toInt()
    }
    private val refractionPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        alpha = 0x6E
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

    private fun topOfPanel() = (g.minWaveY() - 8f * s).toInt()

    private val glint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = maxOf(1f, 4.5f * s)
        shader = android.graphics.RadialGradient(0f, 0f, g.width * .105f,
            0xFFFFF8DD.toInt(), 0x00FFF8DD, Shader.TileMode.CLAMP)
    }
    private val local = android.graphics.Matrix()

    fun draw(canvas: Canvas, lowFrequency: Bitmap?, source: Bitmap?, light: HomeR3Motion.Light) {
        canvas.save()
        if (g.panelVisible) {
            canvas.clipPath(card)
            // The curved crest dips below the rectangular photo slot. Continue the
            // same diffuse sample through that narrow gap before clipping the panel.
            if (lowFrequency != null && !lowFrequency.isRecycled) {
                val h = lowFrequency.height
                bottomStrip.set(0, (h * .89f).toInt(), lowFrequency.width, h)
                canvas.drawBitmap(lowFrequency, bottomStrip, crestBand, backdropPaint)
            }
            canvas.clipPath(panel)
            if (lowFrequency != null && !lowFrequency.isRecycled) {
                val h = lowFrequency.height
                bottomStrip.set(0, (h * .71f).toInt(), lowFrequency.width, (h * .97f).toInt())
                photoRect.top = topOfPanel()
                canvas.drawBitmap(lowFrequency, bottomStrip, photoRect, backdropPaint)
                photoRect.top = 0
            }
            val topY = g.minWaveY() - 8f * s
            canvas.drawRect(0f, topY, g.width.toFloat(), g.height.toFloat(), panelPaint)
            canvas.drawRect(0f, topY, g.width.toFloat(), g.height.toFloat(), sheenPaint)
        }
        canvas.restore()
        if (g.panelVisible) {
            canvas.save()
            canvas.clipPath(card)
            canvas.drawPath(crestShadow, crestShadowPaint)
            canvas.drawPath(crestBright, crestBrightPaint)
            canvas.drawPath(crestInner, crestInnerPaint)
            canvas.restore()
        }
        val refractionSource = source?.takeUnless {
            it.isRecycled || (Build.VERSION.SDK_INT >= 26 && it.config == Bitmap.Config.HARDWARE)
        }
            ?: lowFrequency?.takeUnless { it.isRecycled }
        if (refractionSource != null) {
            val shift = g.edge * 0.65f
            val midX = g.width / 2f
            val midY = g.height / 2f
            drawRefraction(canvas, refractionSource, shift, shift, RectF(0f, 0f, midX, midY))
            drawRefraction(canvas, refractionSource, -shift, shift, RectF(midX, 0f, g.width.toFloat(), midY))
            drawRefraction(canvas, refractionSource, shift, -shift, RectF(0f, midY, midX, g.height.toFloat()))
            drawRefraction(canvas, refractionSource, -shift, -shift,
                RectF(midX, midY, g.width.toFloat(), g.height.toFloat()))
        }
        canvas.drawPath(edgeBand, edgeTintPaint)
        val groovePad = 4f * s
        canvas.drawRoundRect(
            groovePad, groovePad, g.width - groovePad, g.height - groovePad,
            (g.radius - groovePad).coerceAtLeast(0f), (g.radius - groovePad).coerceAtLeast(0f),
            innerGroovePaint,
        )
        val lightPad = 7f * s
        canvas.drawRoundRect(
            lightPad, lightPad, g.width - lightPad, g.height - lightPad,
            (g.radius - lightPad).coerceAtLeast(0f), (g.radius - lightPad).coerceAtLeast(0f),
            innerCatchlightPaint,
        )
        local.setTranslate(g.width * light.x, 0f)
        glint.shader.setLocalMatrix(local)
        glint.alpha = (255 * light.power).toInt()
        canvas.drawRoundRect(2*s, 2*s, g.width-2*s, g.height-2*s, g.radius-2*s, g.radius-2*s, glint)
        local.setTranslate(g.width.toFloat(), g.height * light.y)
        glint.shader.setLocalMatrix(local)
        glint.alpha = (185 * light.power).toInt()
        canvas.drawRoundRect(2*s, 2*s, g.width-2*s, g.height-2*s, g.radius-2*s, g.radius-2*s, glint)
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

float hash21(float2 p) {
    p = fract(p * float2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}

// Exact V3.2 cubic Bezier wave: P0(-10,0), P1(135,-24), P2(335,35), P3(630,-8) scaled by uSize.x / 620.
float waveOffsetBezier(float x, float width) {
    float s = width / 620.0;
    float targetX = clamp(x, 0.0, width);
    float p0x = -10.0 * s;
    float p1x = 135.0 * s;
    float p2x = 335.0 * s;
    float p3x = 630.0 * s;
    float lo = 0.0;
    float hi = 1.0;
    for (int i = 0; i < 10; i++) {
        float mid = (lo + hi) * 0.5;
        float inv = 1.0 - mid;
        float bx = inv * inv * inv * p0x + 3.0 * inv * inv * mid * p1x + 3.0 * inv * mid * mid * p2x + mid * mid * mid * p3x;
        if (bx < targetX) { lo = mid; } else { hi = mid; }
    }
    float t = (lo + hi) * 0.5;
    float inv = 1.0 - t;
    return inv * inv * inv * (0.0 * s) + 3.0 * inv * inv * t * (-24.0 * s) + 3.0 * inv * t * t * (35.0 * s) + t * t * t * (-8.0 * s);
}

half4 main(float2 p) {
    float d = sdf(p);
    float inside = 1.0 - smoothstep(-0.6, 0.6, d);
    if (inside <= 0.0) return half4(0.0);

    float s = uSize.x / 620.0;
    float wave = uPanelTop + waveOffsetBezier(p.x, uSize.x);
    float panelMask = uPanelVisible * smoothstep(wave - 1.2, wave + 1.2, p.y) * inside;

    // HTML Lab V3.2 vertical pearlescent gradient: #FFFFFFEB -> #EBFFFFE8 -> #BCF2F1E0 -> #B6EFEFDC -> #FFFFFFFD
    float v = clamp((p.y - uPanelTop) / max(uSize.y - uPanelTop, 1.0), 0.0, 1.0);
    half3 c0 = half3(1.0, 1.0, 1.0);
    half3 c1 = half3(0.922, 1.0, 1.0);
    half3 c2 = half3(0.737, 0.949, 0.945);
    half3 c3 = half3(0.714, 0.937, 0.937);
    half3 c4 = half3(1.0, 1.0, 1.0);
    half3 gradRgb = c0;
    float gradA = 0.922;
    if (v < 0.15) {
        float t = v / 0.15;
        gradRgb = mix(c0, c1, half(t));
        gradA = mix(0.922, 0.910, t);
    } else if (v < 0.57) {
        float t = (v - 0.15) / 0.42;
        gradRgb = mix(c1, c2, half(t));
        gradA = mix(0.910, 0.878, t);
    } else if (v < 0.94) {
        float t = (v - 0.57) / 0.37;
        gradRgb = mix(c2, c3, half(t));
        gradA = mix(0.878, 0.863, t);
    } else {
        float t = (v - 0.94) / 0.06;
        gradRgb = mix(c3, c4, half(t));
        gradA = mix(0.863, 0.992, t);
    }

    // Horizontal sheen overlay: #FFFFFFB5 -> #FFFFFF30 -> #FFFFFF05 -> #FFFFFF20 -> #FFFFFFAA
    float u = clamp(p.x / max(uSize.x, 1.0), 0.0, 1.0);
    float sheenA = 0.02;
    if (u < 0.05) {
        sheenA = mix(0.710, 0.188, u / 0.05);
    } else if (u < 0.55) {
        sheenA = mix(0.188, 0.020, (u - 0.05) / 0.50);
    } else if (u < 0.92) {
        sheenA = mix(0.020, 0.125, (u - 0.55) / 0.37);
    } else {
        sheenA = mix(0.125, 0.667, (u - 0.92) / 0.08);
    }

    // Subtle frosted transmission from blurred underlying photo + delicate micro-frost grain.
    half3 blurred = uBlur.eval(clamp(p, float2(0.0), uSize - 1.0) * uBlurScale).rgb;
    float blurLuma = dot(blurred, half3(0.299, 0.587, 0.114));
    float lumaLift = (blurLuma - 0.5) * 0.09 * clamp(uBlurMix * 7.0, 0.0, 1.0);
    half3 pearl = clamp(gradRgb + half3(half(lumaLift)), half3(0.0), half3(1.0));
    pearl = mix(pearl, half3(1.0), half(sheenA * 0.52));
    float microFrost = (hash21(floor(p)) - 0.5) * 0.012;
    pearl = clamp(pearl + half3(half(microFrost)), half3(0.0), half3(1.0));

    // Triple meniscus wave crest: (-2s, w=7s, #04556229), (0, w=4s, #FFFFFFED), (+4s, w=2s, #FFFFFF7A).
    float shadowLine = uPanelVisible * (1.0 - smoothstep(0.0, max(3.5 * s, 1.0), abs(p.y - (wave - 2.0 * s)))) * inside * 0.16;
    float mainCrest = uPanelVisible * (1.0 - smoothstep(0.0, max(2.0 * s, 0.85), abs(p.y - wave))) * inside * 0.93;
    float innerCrest = uPanelVisible * (1.0 - smoothstep(0.0, max(1.0 * s, 0.6), abs(p.y - (wave + 4.0 * s)))) * inside * 0.48;

    float basePanelA = panelMask * clamp(gradA + sheenA * 0.18, 0.0, 0.992);
    half3 panelRgb = mix(pearl, half3(0.016, 0.333, 0.384), half(shadowLine * 0.72));
    panelRgb = mix(panelRgb, half3(1.0, 1.0, 1.0), half(clamp(mainCrest + innerCrest * 0.65, 0.0, 1.0)));
    half panelAlpha = half(clamp(max(basePanelA, max(shadowLine, max(mainCrest, innerCrest))), 0.0, 1.0));

    // 3D Optical Liquid-Glass Bezel (SDF refraction + chromatic dispersion + continuous inner rings).
    float bezelW = max(uEdge, 1.0);
    float outerBand = smoothstep(-bezelW * 1.55, -bezelW * 0.20, d) * (1.0 - smoothstep(-0.6, 0.4, d));
    float innerGroove = (1.0 - smoothstep(0.0, max(1.0 * s, 0.6), abs(d + 4.0 * s))) * inside;
    float innerCatch = (1.0 - smoothstep(0.0, max(0.8 * s, 0.55), abs(d + 6.0 * s))) * inside;
    float2 normal = normalize(float2(
        sdf(p + float2(1.0, 0.0)) - sdf(p - float2(1.0, 0.0)),
        sdf(p + float2(0.0, 1.0)) - sdf(p - float2(0.0, 1.0))) + 0.0001);

    float2 refrBase = p - normal * outerBand * bezelW * 0.80;
    float2 dispOffset = normal * outerBand * 0.50;
    half refrR = uUnder.eval(clamp(refrBase + dispOffset, float2(0.0), uSize - 1.0) * uUnderScale).r;
    half refrG = uUnder.eval(clamp(refrBase, float2(0.0), uSize - 1.0) * uUnderScale).g;
    half refrB = uUnder.eval(clamp(refrBase - dispOffset, float2(0.0), uSize - 1.0) * uUnderScale).b;
    half3 refracted = half3(refrR, refrG, refrB);

    float sunSpec = max(dot(normal, normalize(float2(0.72, -0.68))), 0.0);
    float bounceSpec = max(dot(normal, normalize(float2(-0.68, 0.72))), 0.0);
    half3 aquaBody = mix(half3(0.74, 0.945, 0.945), half3(0.96, 1.0, 0.998), half(0.35 + 0.65 * sunSpec));
    half3 glassBezel = mix(refracted, aquaBody, half(0.42 + 0.28 * sunSpec + 0.16 * bounceSpec));

    float hairline = (1.0 - smoothstep(0.0, 2.0, abs(d + 0.75))) * inside;
    float bezelAlpha = clamp(outerBand * (0.34 + 0.22 * sunSpec + 0.14 * bounceSpec), 0.0, 0.90);
    // Keep RGB strictly straight (unpremultiplied) through every mix so premultiplication occurs once.
    half3 finalRgb = mix(panelRgb, glassBezel, half(bezelAlpha));
    half finalA = half(clamp(max(float(panelAlpha), bezelAlpha), 0.0, 1.0));

    // Inner recessed teal groove (#3C868B40) + crisp inner highlight (#FFFFFFB0).
    float grooveA = innerGroove * 0.25;
    finalRgb = mix(finalRgb, half3(0.235, 0.525, 0.545), half(grooveA));
    finalA = half(clamp(max(float(finalA), grooveA), 0.0, 1.0));
    float catchA = innerCatch * 0.69;
    finalRgb = mix(finalRgb, half3(1.0, 1.0, 1.0), half(catchA));
    finalA = half(clamp(max(float(finalA), catchA), 0.0, 1.0));

    // Crisp outer edge catchlight.
    float rimStrength = hairline * (0.62 + 0.34 * pow(sunSpec, 1.35) + 0.14 * bounceSpec);
    half3 rimColor = mix(half3(0.88, 0.99, 0.99), half3(1.0, 0.998, 0.99), half(sunSpec));
    finalRgb = mix(finalRgb, rimColor, half(clamp(rimStrength, 0.0, 0.96)));
    finalA = half(clamp(max(float(finalA), rimStrength), 0.0, 1.0));

    return half4(finalRgb * finalA, finalA);
}
"""

private const val PEARL_COLOR = 0xFFF0FBF9.toInt()
