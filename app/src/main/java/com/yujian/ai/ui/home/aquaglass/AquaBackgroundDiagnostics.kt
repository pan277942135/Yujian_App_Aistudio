package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import com.yujian.ai.visualdiagnostics.BackgroundAssetSpec
import com.yujian.ai.visualdiagnostics.BackgroundDiagnosticProbe
import com.yujian.ai.visualdiagnostics.DiagnosticChannels
import com.yujian.ai.visualdiagnostics.DiagnosticStatus
import com.yujian.ai.visualdiagnostics.ShaderStageStates
import com.yujian.ai.visualdiagnostics.VisualDiagnostics
import java.lang.ref.WeakReference
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Read-only bridge between the frozen Aqua Glass background production path and the
 * VisualDiagnostics module.
 *
 * The hub only records state transitions and keeps weak references. It never changes uniforms,
 * drives frames, recycles B0 or alters the production algorithm. L0-L2 are rendered by a separate
 * diagnostic AGSL ([DIAG_LAYER_SHADER]) because the frozen production shader has no stage output
 * and its SHA-pinned source must not be modified; L3 is always the real materialised B0.
 */
internal object AquaBackgroundDiagnosticHub {
    const val DIAG_LAYER_SHADER = "diagnostics/shaders/diag_v6_layers.agsl"

    @Volatile var shaderSource: String? = null
    @Volatile var sourceSha: String? = null
    @Volatile var instanceId: String? = null
    @Volatile var compileStatus: DiagnosticStatus = DiagnosticStatus.NOT_EXECUTED
    @Volatile var renderPath: String = "UNKNOWN"

    private val bindings = LinkedHashMap<String, String>()
    private val uniforms = LinkedHashMap<String, Any?>()
    private val bindLogged = AtomicBoolean(false)
    private val firstDrawLogged = AtomicBoolean(false)
    private val b0FailLogged = AtomicBoolean(false)
    private val uniformLogged = AtomicBoolean(false)

    @Volatile private var programRef: WeakReference<AquaGlassBackgroundProgram>? = null
    @Volatile private var mapsRef: WeakReference<AquaGlassFrozenMaps>? = null
    @Volatile private var viewportW: Int = 0
    @Volatile private var viewportH: Int = 0
    @Volatile private var density: Float = 0f
    @Volatile private var timeSeconds: Float = 0f

    fun onProgramCreated(source: String, instance: Any) {
        shaderSource = source
        sourceSha = runCatching {
            MessageDigest.getInstance("SHA-256").digest(source.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.getOrNull()
        instanceId = System.identityHashCode(instance).toString(16)
        compileStatus = DiagnosticStatus.RUNNING
        VisualDiagnostics.event(
            DiagnosticChannels.SHADER_COMPILE,
            ShaderStageStates.CREATED,
            DiagnosticStatus.RUNNING,
            "instance=$instanceId sourceSha=${sourceSha?.take(16)}",
            mapOf("shader_id" to instanceId, "source_sha256" to sourceSha),
        )
    }

    fun onCompileFailure(error: Throwable) {
        compileStatus = DiagnosticStatus.FAIL
        VisualDiagnostics.event(
            DiagnosticChannels.SHADER_COMPILE,
            ShaderStageStates.COMPILE_FAILED,
            DiagnosticStatus.FAIL,
            error.javaClass.simpleName + ": " + error.message,
        )
    }

    fun onInputBound(name: String, ok: Boolean) {
        synchronized(bindings) { bindings[name] = if (ok) "BOUND" else "FAILED" }
        if (ok && bindLogged.compareAndSet(false, true)) {
            VisualDiagnostics.event(
                DiagnosticChannels.TEXTURE_BINDING,
                ShaderStageStates.INPUTS_BOUND,
                DiagnosticStatus.PASS,
                "uField/uSun/uFlow/uNormals bound via setInputBuffer (CLAMP + FILTER_MODE_LINEAR)",
                bindings.toMap(),
            )
        }
    }

    fun onConfigure(maps: AquaGlassFrozenMaps, w: Int, h: Int, density: Float, time: Float) {
        mapsRef = WeakReference(maps)
        viewportW = w; viewportH = h; this.density = density; timeSeconds = time
        synchronized(uniforms) {
            uniforms["uViewportPx"] = listOf(w.toFloat(), h.toFloat())
            uniforms["uDensity"] = density
            uniforms["uTime_latest"] = time
        }
        if (uniformLogged.compareAndSet(false, true)) {
            VisualDiagnostics.event(
                DiagnosticChannels.UNIFORM_UPDATES,
                "UNIFORMS_INITIAL_BIND",
                DiagnosticStatus.PASS,
                "viewport=${w}x$h density=$density; uTime sampled in memory only",
                mapOf("width" to w, "height" to h, "density" to density),
            )
        }
    }

    fun onDrawSuccess(w: Int, h: Int) {
        compileStatus = DiagnosticStatus.PASS
        setRenderPath(ShaderStageStates.PATH_PRODUCTION)
        if (firstDrawLogged.compareAndSet(false, true)) {
            VisualDiagnostics.event(
                DiagnosticChannels.SHADER_COMPILE,
                ShaderStageStates.COMPILE_PASS,
                DiagnosticStatus.PASS,
                "first production V6 background draw succeeded ${w}x$h",
            )
            VisualDiagnostics.event(
                DiagnosticChannels.B0_GENERATION,
                "B0_GENERATED",
                DiagnosticStatus.PASS,
                "hardware GPU background drawn ${w}x$h; offscreen B0 materialisation armed",
                mapOf("width" to w, "height" to h, "config" to "ARGB_8888"),
            )
            VisualDiagnostics.event(
                DiagnosticChannels.RENDERING_EVENTS,
                ShaderStageStates.DRAW_SUBMITTED,
                DiagnosticStatus.PASS,
                "production AGSL drawn on hardware Canvas; bubbles sample B0/shader",
            )
            VisualDiagnostics.event(
                DiagnosticChannels.RENDERING_EVENTS,
                ShaderStageStates.PRESENTED,
                DiagnosticStatus.PASS,
                "Aqua Glass V6 background presented on Compose canvas",
            )
        }
    }

    fun onDrawFailure(reason: String) {
        if (b0FailLogged.compareAndSet(false, true)) {
            VisualDiagnostics.event(
                DiagnosticChannels.B0_GENERATION,
                "B0_GENERATION_FAILED",
                DiagnosticStatus.FAIL,
                reason,
            )
        }
    }

    fun onCleanPlateFallback(reason: String) =
        setRenderPath(ShaderStageStates.PATH_CLEAN_PLATE, reason)

    fun onGradientFallback(reason: String) =
        setRenderPath(ShaderStageStates.PATH_GRADIENT, reason)

    private var lastLoggedPath: String? = null
    private fun setRenderPath(path: String, detail: String? = null) {
        renderPath = path
        if (lastLoggedPath != path) {
            lastLoggedPath = path
            val channel = if (path == ShaderStageStates.PATH_CLEAN_PLATE) {
                DiagnosticChannels.CLEAN_PLATE_FALLBACK
            } else {
                DiagnosticChannels.RENDERING_EVENTS
            }
            VisualDiagnostics.event(
                channel,
                path,
                if (path == ShaderStageStates.PATH_PRODUCTION) DiagnosticStatus.PASS
                else DiagnosticStatus.FAIL,
                detail,
            )
        }
    }

    fun attachProgram(program: AquaGlassBackgroundProgram) {
        programRef = WeakReference(program)
    }

    fun inputBindings(): Map<String, String> = synchronized(bindings) { bindings.toMap() }
    fun uniforms(): Map<String, Any?> = synchronized(uniforms) { uniforms.toMap() }

    @androidx.annotation.RequiresApi(33)
    fun copyB0(): Bitmap? = programRef?.get()?.copyB0ForDiagnostics()

    @RequiresApi(33)
    fun renderDiagnosticLayer(stage: Int, appContext: Context): Bitmap? {
        val maps = mapsRef?.get() ?: return null
        val field = maps.fieldRgb ?: return null
        val sun = maps.sunRgb ?: return null
        val flow = maps.flowResidual ?: return null
        val normals = maps.flowNormal ?: return null
        val w = viewportW.coerceAtLeast(1)
        val h = viewportH.coerceAtLeast(1)
        val source = runCatching {
            appContext.assets.open(DIAG_LAYER_SHADER).bufferedReader().use { it.readText() }
        }.getOrNull() ?: return null

        return runCatching {
            val runtime = RuntimeShader(source)
            if (!AquaGlassRawBinding.bindRaw(runtime, "uField", field)) return@runCatching null
            if (!AquaGlassRawBinding.bindRaw(runtime, "uSun", sun)) return@runCatching null
            if (!AquaGlassRawBinding.bindRaw(runtime, "uFlow", flow)) return@runCatching null
            if (!AquaGlassRawBinding.bindRaw(runtime, "uNormals", normals)) return@runCatching null
            runtime.setFloatUniform("uViewportPx", w.toFloat(), h.toFloat())
            runtime.setFloatUniform("uDensity", density)
            runtime.setFloatUniform("uTime", timeSeconds)
            runtime.setIntUniform("uStage", stage)
            val paint = Paint().apply {
                isAntiAlias = false
                shader = runtime
            }
            val result = HardwareShaderRasterizer.render(w, h, paint, "DiagLayer_$stage")
            if (result.bitmap == null) {
                VisualDiagnostics.event(
                    DiagnosticChannels.SHADER_COMPILE,
                    "DIAG_LAYER_RENDER_FAILED",
                    DiagnosticStatus.FAIL,
                    "stage=$stage ${result.error}",
                )
            }
            result.bitmap
        }.onFailure {
            VisualDiagnostics.event(
                DiagnosticChannels.SHADER_COMPILE,
                "DIAG_LAYER_RENDER_FAILED",
                DiagnosticStatus.FAIL,
                "stage=$stage ${it.message}",
            )
        }.getOrNull()
    }
}

/** Exposes the hub to the diagnostics module without leaking Aqua types past the interface. */
class AquaBackgroundDiagnosticProbe : BackgroundDiagnosticProbe {

    override val assetSpecs: List<BackgroundAssetSpec> = listOf(
        BackgroundAssetSpec("field", "Aqua Glass V6 frosted mint base water field", AquaGlassAssets.fieldV6),
        BackgroundAssetSpec("sun", "Aqua Glass V6 upper-right warm sunlight field", AquaGlassAssets.sunV6),
        BackgroundAssetSpec("flow_normal", "water normal atlas", AquaGlassAssets.flowNormal),
        BackgroundAssetSpec("flow_residual", "Aqua Glass V6 liquid glass waves and caustics residual", AquaGlassAssets.flowV6),
    )

    override val shaderSource: String? get() = AquaBackgroundDiagnosticHub.shaderSource
    override val shaderSourceSha256: String? get() = AquaBackgroundDiagnosticHub.sourceSha
    override val shaderInstanceId: String? get() = AquaBackgroundDiagnosticHub.instanceId
    override val compileStatus: DiagnosticStatus get() = AquaBackgroundDiagnosticHub.compileStatus
    override val inputBindings: Map<String, String> get() = AquaBackgroundDiagnosticHub.inputBindings()
    override val uniformSnapshot: Map<String, Any?> get() = AquaBackgroundDiagnosticHub.uniforms()
    override val renderPath: String get() = AquaBackgroundDiagnosticHub.renderPath

    override fun copyMaterializedB0(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return AquaBackgroundDiagnosticHub.copyB0()
    }

    override fun renderDiagnosticLayer(stage: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        val context = VisualDiagnostics.applicationContext() ?: return null
        return AquaBackgroundDiagnosticHub.renderDiagnosticLayer(stage, context)
    }
}
