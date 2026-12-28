package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RuntimeShader
import androidx.annotation.RequiresApi
import com.yujian.ai.visualdiagnostics.DiagnosticChannels
import com.yujian.ai.visualdiagnostics.DiagnosticStatus
import com.yujian.ai.visualdiagnostics.VisualDiagnostics

/**
 * Isolated API 33+ diagnostic layer rasterizer so [AquaBackgroundDiagnosticHub]
 * has zero direct bytecode references to `android.graphics.RuntimeShader` on API 24-32.
 */
@RequiresApi(33)
internal object AquaDiagnosticShader33 {
    fun renderLayer(
        source: String,
        field: Bitmap,
        sun: Bitmap,
        flow: Bitmap,
        normals: Bitmap,
        width: Int,
        height: Int,
        density: Float,
        timeSeconds: Float,
        stage: Int,
    ): Bitmap? = runCatching {
        val runtime = RuntimeShader(source)
        if (!AquaGlassRawBinding.bindRaw(runtime, "uField", field)) return@runCatching null
        if (!AquaGlassRawBinding.bindRaw(runtime, "uSun", sun)) return@runCatching null
        if (!AquaGlassRawBinding.bindRaw(runtime, "uFlow", flow)) return@runCatching null
        if (!AquaGlassRawBinding.bindRaw(runtime, "uNormals", normals)) return@runCatching null
        runtime.setFloatUniform("uViewportPx", width.toFloat(), height.toFloat())
        runtime.setFloatUniform("uDensity", density)
        runtime.setFloatUniform("uTime", timeSeconds)
        runtime.setIntUniform("uStage", stage)
        val paint = Paint().apply {
            isAntiAlias = false
            shader = runtime
        }
        val result = HardwareShaderRasterizer.render(width, height, paint, "DiagLayer_$stage")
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
