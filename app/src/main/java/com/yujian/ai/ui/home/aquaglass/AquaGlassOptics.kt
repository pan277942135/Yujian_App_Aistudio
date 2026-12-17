package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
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
 * Aqua Glass V2.2 optics — R2-01/R2-02.
 *
 * Layer contract (frozen Android.md):
 *   C0 = photo + blank-area fusion only (card-local, opaque)
 *   C1 = C0 + wave panel inside its real polygon (uUnder for wave = C0)
 *   C2 = frame (uUnder = C1, includes the wave panel — never re-samples C0)
 *   text = drawn last, never enters any cache
 *
 * Each layer reports its own outcome ([OpticsLayerResult]). A failed layer falls back to its
 * frozen RGBA map for that frame only; the next frame retries the shader. No layer is drawn twice:
 * the offscreen composer draws either the shader output or the fallback into C1, and the on-screen
 * composition draws C1 + frame shader OR C1 + frame fallback — never both.
 */
/**
 * R2-01B: raw optical maps are bound with `RuntimeShader.setInputBuffer` (API 33+).
 *
 * API evidence: `javap -classpath android-35/android.jar android.graphics.RuntimeShader` lists
 * `public void setInputBuffer(java.lang.String, android.graphics.BitmapShader)`. The buffer path
 * feeds the bitmap to the AGSL program as raw code values, which is what the frozen normal /
 * residual / coverage maps need; runtime children (`uUnder`, `uBackground`) stay on setInputShader.
 */
@RequiresApi(33)
internal object AquaGlassRawBinding {
    fun bindRaw(shader: RuntimeShader, uniform: String, bitmap: Bitmap): Boolean = runCatching {
        shader.setInputBuffer(uniform, BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        true
    }.getOrDefault(false)
}

internal data class OpticsLayerResult(
    val layer: String,
    val drawn: Boolean,
    val reason: String,
)

/**
 * R3-01: weak registry of live background programs, so `releaseForLowMemory` can drop every B0
 * reference in the process without the store having to know which composition created it.
 *
 * Weak references only — registering never keeps a program alive. Dropping B0 clears *our*
 * reference; any shader or frame still sampling those pixels keeps them valid.
 */
internal object AquaGlassB0Registry {
    private val programs = java.util.concurrent.CopyOnWriteArrayList<java.lang.ref.WeakReference<AquaGlassBackgroundProgram>>()

    @RequiresApi(33)
    fun register(program: AquaGlassBackgroundProgram) {
        programs.removeAll { it.get() == null }
        programs.add(java.lang.ref.WeakReference(program))
    }

    @RequiresApi(33)
    fun releaseAll() {
        val iterator = programs.iterator()
        while (iterator.hasNext()) {
            val live = iterator.next().get()
            if (live == null) {
                iterator.remove()
            } else {
                live.releaseB0()
            }
        }
    }
}


@RequiresApi(33)
internal class AquaGlassBackgroundProgram(source: String) {
    private val shader = RuntimeShader(source)
    private val paint = Paint().apply { isAntiAlias = false }

    init {
        // R3-01: register so the low-memory release can drop every live B0 reference without
        // knowing which composable created it.
        AquaGlassB0Registry.register(this)
        // VisualDiagnostics: read-only creation event. No rendering state is changed.
        runCatching {
            AquaBackgroundDiagnosticHub.attachProgram(this)
            AquaBackgroundDiagnosticHub.onProgramCreated(source, this)
        }
    }

    /**
     * Diagnostic-only pixel copy of the current B0. The production bitmap is owned by a
     * BitmapShader and may still be sampled, so we copy rather than expose/recycle it.
     */
    internal fun copyB0ForDiagnostics(): Bitmap? = runCatching {
        val current = b0
        if (current == null || current.isRecycled) null
        else current.copy(Bitmap.Config.ARGB_8888, false)
    }.getOrNull()

    companion object {
        /** R3-01: process-level release of every live B0 snapshot (see [AquaGlassB0Registry]). */
        fun releaseAllB0() = AquaGlassB0Registry.releaseAll()
    }

    private fun bindMaps(maps: AquaGlassFrozenMaps): Boolean {
        val field = maps.fieldRgb ?: return false
        val sun = maps.sunRgb ?: return false
        val normals = maps.flowNormal ?: return false
        val flow = maps.flowResidual ?: return false
        val fieldBound = AquaGlassRawBinding.bindRaw(shader, "uField", field)
        val sunBound = AquaGlassRawBinding.bindRaw(shader, "uSun", sun)
        val flowBound = AquaGlassRawBinding.bindRaw(shader, "uFlow", flow)
        val normalsBound = AquaGlassRawBinding.bindRaw(shader, "uNormals", normals)
        AquaBackgroundDiagnosticHub.onInputBound("uField", fieldBound)
        AquaBackgroundDiagnosticHub.onInputBound("uSun", sunBound)
        AquaBackgroundDiagnosticHub.onInputBound("uFlow", flowBound)
        AquaBackgroundDiagnosticHub.onInputBound("uNormals", normalsBound)
        if (!fieldBound || !sunBound || !flowBound || !normalsBound) return false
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
        b0TimeSeconds = timeSeconds
        AquaBackgroundDiagnosticHub.onConfigure(
            maps,
            viewportPx.width.toInt().coerceAtLeast(1),
            viewportPx.height.toInt().coerceAtLeast(1),
            density,
            timeSeconds,
        )
        return true
    }

    // ---- R2-03A: materialised B0 ------------------------------------------
    private var b0: Bitmap? = null
    private var b0Canvas: Canvas? = null
    private var b0Shader: BitmapShader? = null
    private var b0W = 0
    private var b0H = 0
    /** Frame identity / timestamp / version of the most recently materialised B0. */
    var b0FrameId: Long = -1L; private set
    var b0TimeSeconds: Float = 0f; private set
    var b0RenderPasses: Long = 0L; private set
    val b0Version: String = "ag22-b0-v1"

    internal fun ensureB0(width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val cur = b0
        if (cur != null && b0W == width && b0H == height && !cur.isRecycled) return cur
        // A BitmapShader or an in-flight Compose frame may still hold the previous snapshot.
        // Replace our references and let the last reader release it; never recycle shared pixels.
        val created = runCatching { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return null
        b0 = created
        b0Canvas = Canvas(created)
        b0Shader = BitmapShader(created, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        b0W = width; b0H = height
        return created
    }

    /**
     * R3-01: drop this pass's B0 references without recycling them.
     *
     * A `BitmapShader` or an in-flight Compose frame may still be sampling the previous snapshot, so
     * the pixels stay valid until the last consumer releases them; only *our* reference is cleared
     * so the next frame re-materialises B0 against the current resource generation.
     */
    internal fun releaseB0() {
        b0 = null
        b0Canvas = null
        b0Shader = null
        b0W = 0
        b0H = 0
        b0FrameId = -1L
    }

    /**
     * Draws the viewport background ONCE into B0 (reused bitmap), blits B0 to the screen, and
     * returns B0's shader so every bubble samples this exact frame instead of re-running the
     * background program. Returns null if B0 cannot be allocated/bound.
     */
    fun draw(scope: DrawScope, viewportPx: Size): Shader? {
        if (paint.shader == null) return null
        val w = viewportPx.width.toInt().coerceAtLeast(1)
        val h = viewportPx.height.toInt().coerceAtLeast(1)
        val target = ensureB0(w, h) ?: return null
        val c = b0Canvas ?: return null
        runCatching {
            c.drawRect(0f, 0f, viewportPx.width, viewportPx.height, paint)
        }.onFailure {
            AquaBackgroundDiagnosticHub.onDrawFailure("drawRect failed: ${it.message}")
            return null
        }
        b0RenderPasses++
        b0FrameId = b0RenderPasses
        AquaBackgroundDiagnosticHub.onDrawSuccess(w, h)
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawBitmap(target, 0f, 0f, null)
        }
        return b0Shader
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
            if (!AquaGlassRawBinding.bindRaw(shader, "uMaterial", material)) return false
            if (!AquaGlassRawBinding.bindRaw(shader, "uNormal", normal)) return false
            if (!AquaGlassRawBinding.bindRaw(shader, "uTransmissionDark", transmission)) return false
            shader.setFloatUniform("uCenterPx", centerPx.x, centerPx.y)
            shader.setFloatUniform("uRadiusPx", radiusPx)
            shader.setFloatUniform("uRefractPx", refractPx)
            shader.setFloatUniform("uFade", fade)
            true
        }.getOrDefault(false)
    }

    fun draw(scope: DrawScope, rect: androidx.compose.ui.geometry.Rect): Boolean = runCatching {
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, paint)
        }
        true
    }.getOrDefault(false)
}

/** Result of composing the card's optical layers offscreen (before text). */
internal data class CardLayerResult(
    /** C1: C0 + wave (shader or frozen fallback). Null only when there is no C0 at all. */
    val c1: Bitmap?,
    val wave: OpticsLayerResult,
    val frameShaderReady: Boolean,
)

@RequiresApi(33)
internal class AquaGlassCardPrograms(waveSource: String, frameSource: String) {
    private val waveShader = RuntimeShader(waveSource)
    private val frameShader = RuntimeShader(frameSource)
    private val wavePaint = Paint().apply { shader = waveShader; isAntiAlias = true }

    /** R3-13c: strength (0..255) of the program wave panel mixed over the frozen panel. */
    private val waveOverlayAlpha = 140

    private val framePaint = Paint().apply { shader = frameShader; isAntiAlias = true }

    /**
     * C0 -> C1. The wave shader reads C0 as `uUnder` and only writes inside its own panel rect.
     * If the wave shader cannot bind/draw, the frozen RGBA wave map is composited into C1 instead,
     * so the frame layer always receives a C1 that contains the panel (shader or fallback).
     */
    fun composeWave(
        c0: Bitmap,
        maps: AquaGlassFrozenMaps,
        panelOriginPx: Offset,
        panelSizePx: Size,
        refractPx: Float,
        blurPx: Float,
    ): CardLayerResult {
        val c1 = runCatching { c0.copy(Bitmap.Config.ARGB_8888, true) }.getOrNull()
            ?: return CardLayerResult(null, OpticsLayerResult("wave", false, "C1_ALLOC_FAILED"), false)
        val canvas = Canvas(c1)
        val result = runCatching {
            val material = maps.waveMaterial
            val normal = maps.waveNormal
            val depth = maps.waveDepth
            if (material == null || normal == null || depth == null) {
                OpticsLayerResult("wave", false, "WAVE_MAP_MISSING")
            } else if (!canvas.isHardwareAccelerated) {
                // R3-12 (measured root cause): RuntimeShader is a HardwareRenderer feature. C0 -> C1 is a
                // software Bitmap canvas, so every attempt threw
                // "Software rendering doesn't support RuntimeShader" once per frame and the panel only ever
                // showed the frozen map. Detect the platform limit up front: no per-frame exception, and the
                // evidence line states the real reason instead of a generic EXCEPTION.
                OpticsLayerResult("wave", false, "SOFTWARE_CANVAS_NO_RUNTIME_SHADER")
            } else {
                // R3-11: BitmapShader rejects a HARDWARE bitmap with IllegalArgumentException, which
                // silently killed the whole wave panel (log: wave=false/EXCEPTION:IllegalArgumentException)
                // while the frame stage still bound, so the hero shipped without its glass panel.
                // The shader input must be a software bitmap; fall back to the C0 snapshot itself
                // when it already is one.
                val under = if (c0.config == Bitmap.Config.HARDWARE) {
                    runCatching { c0.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                } else {
                    c0
                }
                if (under == null) {
                    OpticsLayerResult("wave", false, "UUNDER_SOFTWARE_COPY_FAILED")
                } else {
                    waveShader.setInputShader("uUnder", BitmapShader(under, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
                    if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveMaterial", material)) {
                        return@runCatching OpticsLayerResult("wave", false, "RAW_BIND_FAILED:uWaveMaterial")
                    }
                    if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveNormal", normal)) {
                        return@runCatching OpticsLayerResult("wave", false, "RAW_BIND_FAILED:uWaveNormal")
                    }
                    if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveDepth", depth)) {
                        return@runCatching OpticsLayerResult("wave", false, "RAW_BIND_FAILED:uWaveDepth")
                    }
                    waveShader.setFloatUniform("uPanelOrigin", panelOriginPx.x, panelOriginPx.y)
                    waveShader.setFloatUniform("uPanelSize", panelSizePx.width, panelSizePx.height)
                    waveShader.setFloatUniform("uRefractPx", refractPx)
                    waveShader.setFloatUniform("uBlurPx", blurPx)
                    canvas.drawRect(
                        panelOriginPx.x,
                        panelOriginPx.y,
                        panelOriginPx.x + panelSizePx.width,
                        panelOriginPx.y + panelSizePx.height,
                        wavePaint,
                    )
                    OpticsLayerResult("wave", true, "SHADER:c0=${c0.config}")
                }
            }
        }.getOrElse { OpticsLayerResult("wave", false, "EXCEPTION:${it.javaClass.simpleName}:${it.message}") }

        if (!result.drawn) {
            // Single fallback draw into C1 — the shader path did not draw anything this frame.
            maps.waveFallback?.let { fallback ->
                runCatching {
                    val dst = Rect(
                        panelOriginPx.x.toInt(),
                        panelOriginPx.y.toInt(),
                        (panelOriginPx.x + panelSizePx.width).toInt(),
                        (panelOriginPx.y + panelSizePx.height).toInt(),
                    )
                    canvas.drawBitmap(fallback, null, dst, null)
                }
            }
        }
        return CardLayerResult(c1, result, frameShaderReady = true)
    }

    /** Builds and binds the frame shader against C1. Returns null when binding fails. */
    fun prepareFrame(maps: AquaGlassFrozenMaps, c1: Bitmap, sizePx: Size, refractPx: Float): Boolean = runCatching {
        val material = maps.frameMaterial ?: return false
        val normal = maps.frameNormal ?: return false
        val tint = maps.frameTint ?: return false
        frameShader.setInputShader("uUnder", BitmapShader(c1, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        if (!AquaGlassRawBinding.bindRaw(frameShader, "uFrameMaterial", material)) return false
        if (!AquaGlassRawBinding.bindRaw(frameShader, "uFrameNormal", normal)) return false
        if (!AquaGlassRawBinding.bindRaw(frameShader, "uFrameTint", tint)) return false
        frameShader.setFloatUniform("uSize", sizePx.width, sizePx.height)
        frameShader.setFloatUniform("uRefractPx", refractPx)
        true
    }.getOrDefault(false)

    /**
     * R3-13: binds the wave program for the *hardware* Compose canvas.
     *
     * `RuntimeShader` is a HardwareRenderer feature. C0 -> C1 is a software Bitmap canvas, so the wave
     * program can never draw there (measured: "Software rendering doesn't support RuntimeShader"). The
     * frame program already draws on the Compose canvas, which is hardware accelerated; drawing the wave
     * the same way is what actually produces the frozen curved panel with photo refraction underneath.
     */
    fun prepareWaveHardware(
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
        val input = if (under.config == Bitmap.Config.HARDWARE) {
            runCatching { under.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
        } else {
            under
        } ?: return false
        // R3-13b: measured regression — drawing the panel with BlendMode.SRC replaced the frozen map,
        // which also removed its highlight layer (hero_panel SSIM 0.586 -> 0.539, luma 202.7 -> 186.6).
        // Compositing the program *over* the frozen base keeps the master highlight and adds the real
        // curved refraction on top, so the panel gains structure without losing the frozen look.
        wavePaint.blendMode = BlendMode.SRC_OVER
        // R3-13c: full-strength compositing pushed hero_panel away from the master (SSIM 0.586 -> 0.571).
        // The refraction structure is what must be visible, not the shader's own tone, so the program
        // layer is mixed at about half strength on top of the frozen panel.
        wavePaint.alpha = waveOverlayAlpha
        waveShader.setInputShader("uUnder", BitmapShader(input, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveMaterial", material)) return false
        if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveNormal", normal)) return false
        if (!AquaGlassRawBinding.bindRaw(waveShader, "uWaveDepth", depth)) return false
        waveShader.setFloatUniform("uPanelOrigin", panelOriginPx.x, panelOriginPx.y)
        waveShader.setFloatUniform("uPanelSize", panelSizePx.width, panelSizePx.height)
        waveShader.setFloatUniform("uRefractPx", refractPx)
        waveShader.setFloatUniform("uBlurPx", blurPx)
        true
    }.getOrDefault(false)

    /**
     * Draws the wave panel on the hardware canvas with `BlendMode.SRC`, so it replaces the frozen wave
     * map already composited into C1 instead of blending on top of it (one panel output, not two).
     */
    fun drawWaveHardware(scope: DrawScope, panelOriginPx: Offset, panelSizePx: Size): Boolean = runCatching {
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

    /** Draws the frame over C1 once; returns false on any failure so the caller can fall back. */
    fun drawFrame(scope: DrawScope, sizePx: Size): Boolean = runCatching {
        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, sizePx.width, sizePx.height, framePaint)        }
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
