package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas

/**
 * Aqua Glass V2.2 optics: the four frozen AGSL programs plus their frozen RGBA fallbacks.
 *
 * Every program is fed exactly the uniforms declared in `08_ANDROID_CONTRACT/shader_bindings_v22.json`:
 *  - background `aqua_glass_v22`: uField/uSun/uFlow/uNormals (+ uViewportPx, uDensity, uTime);
 *  - card frame `hero_optics_v22`: uUnder/uFrameMaterial/uFrameNormal/uFrameTint (+ uSize, uRefractPx);
 *  - wave panel `wave_frost_v22`: uUnder/uWaveMaterial/uWaveNormal/uWaveDepth (+ origin/size/refract/blur);
 *  - bubble `bubble_refraction_v22`: uBackground/uNormal/uMaterial/uTransmissionDark (+ centre/radius/refract/fade).
 *
 * `uUnder` is the card's own composited under-layer (photo + band fusion), snapshotted once per
 * settled page through a Compose graphics layer. When a program cannot be created, the frozen RGBA
 * map is drawn instead and the capability reports `RASTER_FALLBACK` — never a silent claim of shader
 * evidence.
 */
@RequiresApi(33)
internal class AquaGlassBackgroundProgram(source: String) {
    private val shader = RuntimeShader(source)
    private val paint = Paint().apply { isAntiAlias = false }

    private fun bindMaps(maps: AquaGlassFrozenMaps): Boolean {
        val field = maps.fieldRgb ?: return false
        val sun = maps.sunRgb ?: return false
        val normals = maps.flowNormal ?: return false
        val flow = maps.flowResidual ?: return false
        shader.setInputShader("uField", BitmapShader(field, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        shader.setInputShader("uSun", BitmapShader(sun, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        shader.setInputShader("uFlow", BitmapShader(flow, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        shader.setInputShader("uNormals", BitmapShader(normals, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        paint.shader = shader
        return true
    }

    fun configure(maps: AquaGlassFrozenMaps, viewportPx: Size, density: Float, timeSeconds: Float): Boolean {
        if (!runCatching { bindMaps(maps) }.getOrDefault(false)) return false
        runCatching {
            shader.setFloatUniform("uViewportPx", viewportPx.width, viewportPx.height)
            shader.setFloatUniform("uDensity", density)
            shader.setFloatUniform("uTime", timeSeconds)
        }.onFailure { return false }
        return true
    }

    /** Draws one full-viewport background pass. Returns the shader for downstream samplers. */
    fun draw(scope: DrawScope, viewportPx: Size): RuntimeShader? {
        if (paint.shader == null) return null
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, viewportPx.width, viewportPx.height, paint)
        }
        return shader
    }

    val inputShader: Shader? get() = paint.shader
}

@RequiresApi(33)
internal class AquaGlassBubbleProgram(source: String) {
    private val shader = RuntimeShader(source)
    private val paint = Paint().apply { isAntiAlias = true }

    init {
        paint.shader = shader
    }

    fun bind(
        maps: AquaGlassFrozenMaps,
        depth: BubbleDepth,
        background: Shader?,
        centerPx: Offset,
        radiusPx: Float,
        refractPx: Float,
        fade: Float,
    ): Boolean {
        val normal = maps.bubbleNormal[depth] ?: return false
        val material = maps.bubbleMaterial[depth] ?: return false
        val transmission = maps.bubbleTransmission[depth] ?: return false
        val bg = background ?: return false
        return runCatching {
            shader.setInputShader("uBackground", bg)
            shader.setInputShader("uNormal", BitmapShader(normal, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            shader.setInputShader("uMaterial", BitmapShader(material, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            shader.setInputShader(
                "uTransmissionDark",
                BitmapShader(transmission, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP),
            )
            shader.setFloatUniform("uCenterPx", centerPx.x, centerPx.y)
            shader.setFloatUniform("uRadiusPx", radiusPx)
            shader.setFloatUniform("uRefractPx", refractPx)
            shader.setFloatUniform("uFade", fade)
            true
        }.getOrDefault(false)
    }

    fun draw(scope: DrawScope, rect: androidx.compose.ui.geometry.Rect) {
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, paint)
        }
    }
}

@RequiresApi(33)
internal class AquaGlassCardPrograms(waveSource: String, frameSource: String) {
    private val waveShader = RuntimeShader(waveSource)
    private val frameShader = RuntimeShader(frameSource)
    private val wavePaint = Paint().apply { shader = waveShader; isAntiAlias = true }
    private val framePaint = Paint().apply { shader = frameShader; isAntiAlias = true }

    fun drawWave(
        scope: DrawScope,
        maps: AquaGlassFrozenMaps,
        under: Bitmap,
        panelOriginPx: Offset,
        panelSizePx: Size,
        refractPx: Float,
        blurPx: Float,
    ): Boolean = runCatching {
        val material = maps.waveMaterial ?: return false
        val normal = maps.waveNormal ?: return false
        val depth = maps.waveDepth ?: return false
        waveShader.setInputShader("uUnder", BitmapShader(under, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        waveShader.setInputShader("uWaveMaterial", BitmapShader(material, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        waveShader.setInputShader("uWaveNormal", BitmapShader(normal, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        waveShader.setInputShader("uWaveDepth", BitmapShader(depth, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        waveShader.setFloatUniform("uPanelOrigin", panelOriginPx.x, panelOriginPx.y)
        waveShader.setFloatUniform("uPanelSize", panelSizePx.width, panelSizePx.height)
        waveShader.setFloatUniform("uRefractPx", refractPx)
        waveShader.setFloatUniform("uBlurPx", blurPx)
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(
                panelOriginPx.x,
                panelOriginPx.y,
                panelOriginPx.x + panelSizePx.width,
                panelOriginPx.y + panelSizePx.height,
                wavePaint,
            )
        }
        true
    }.getOrDefault(false)

    fun drawFrame(
        scope: DrawScope,
        maps: AquaGlassFrozenMaps,
        under: Bitmap,
        sizePx: Size,
        refractPx: Float,
    ): Boolean = runCatching {
        val material = maps.frameMaterial ?: return false
        val normal = maps.frameNormal ?: return false
        val tint = maps.frameTint ?: return false
        frameShader.setInputShader("uUnder", BitmapShader(under, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        frameShader.setInputShader("uFrameMaterial", BitmapShader(material, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        frameShader.setInputShader("uFrameNormal", BitmapShader(normal, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        frameShader.setInputShader("uFrameTint", BitmapShader(tint, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        frameShader.setFloatUniform("uSize", sizePx.width, sizePx.height)
        frameShader.setFloatUniform("uRefractPx", refractPx)
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, sizePx.width, sizePx.height, framePaint)
        }
        true
    }.getOrDefault(false)
}

/** Reference refraction values from `Android.md` / shader bindings, in reference px. */
internal const val WAVE_REFRACT_REF_PX = 3.2f
internal const val WAVE_BLUR_REF_PX = 5.0f
internal const val FRAME_REFRACT_REF_PX = 2.4f

/** Frozen RGBA fallbacks, drawn when a program is unavailable. */
internal fun DrawScope.drawFrozenMap(bitmap: Bitmap?, widthPx: Float, heightPx: Float, left: Float = 0f, top: Float = 0f) {
    if (bitmap == null || widthPx <= 0f || heightPx <= 0f) return
    drawImage(
        image = bitmap.asImageBitmap(),
        srcOffset = androidx.compose.ui.unit.IntOffset.Zero,
        srcSize = androidx.compose.ui.unit.IntSize(bitmap.width, bitmap.height),
        dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
        dstSize = androidx.compose.ui.unit.IntSize(widthPx.toInt().coerceAtLeast(1), heightPx.toInt().coerceAtLeast(1)),
    )
}

/** Snapshot bitmap for the card under-layer; `null` means "shader path not ready". */
internal fun androidx.compose.ui.graphics.ImageBitmap.toAndroidBitmapOrNull(): Bitmap? =
    runCatching { asAndroidBitmap() }.getOrNull()