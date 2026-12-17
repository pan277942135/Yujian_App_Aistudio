package com.yujian.ai.visualdiagnostics

import android.graphics.Bitmap

/**
 * Read-only bridge implemented by the Aqua Glass background production code.
 *
 * The diagnostics module never drives rendering: it reads state snapshots and asks for pixel
 * copies. Implementations must not change uniforms, force recompilation, recycle production
 * bitmaps, or alter the production draw path.
 */
interface BackgroundDiagnosticProbe {
    /** Four frozen background inputs (field/sun/flow_normal/flow_residual). */
    val assetSpecs: List<BackgroundAssetSpec>

    /** Exact AGSL source handed to RuntimeShader, for 02_SHADER/production_shader.agsl. */
    val shaderSource: String?

    /** SHA-256 of the exact AGSL source string handed to RuntimeShader. */
    val shaderSourceSha256: String?

    /** Process-local instance id, e.g. identity hash of the RuntimeShader wrapper. */
    val shaderInstanceId: String?

    /** One of the SHADER_* stage states; see [ShaderStageStates]. */
    val compileStatus: DiagnosticStatus

    /** uniform/input name -> BOUND / FAILED / NOT_BOUND. */
    val inputBindings: Map<String, String>

    /** Last uniform values for the snapshot JSON. Numbers/strings/booleans only. */
    val uniformSnapshot: Map<String, Any?>

    /** PRODUCTION_SHADER_ACTIVE / CLEAN_PLATE_FALLBACK / GRADIENT_FALLBACK / UNKNOWN. */
    val renderPath: String

    /**
     * Copy of the latest materialised B0 bitmap (caller recycles), or null if unavailable.
     * Implementations must copy rather than hand back a bitmap owned by a BitmapShader.
     */
    fun copyMaterializedB0(): Bitmap?

    /**
     * Diagnostic-only staged reconstruction for L0/L1/L2 using the same frozen inputs.
     * Returns null when the diagnostic shader/offscreen target is unavailable; the exporter
     * then records NOT_EXECUTED rather than approximating with Canvas shapes.
     *
     * @param stage 0 = field, 1 = field+sun, 2 = field+sun+flow.
     */
    fun renderDiagnosticLayer(stage: Int): Bitmap?
}

object ShaderStageStates {
    const val CREATED = "SHADER_CREATED"
    const val COMPILE_PASS = "SHADER_COMPILE_PASS"
    const val COMPILE_FAILED = "SHADER_COMPILE_FAILED"
    const val INPUTS_BOUND = "SHADER_INPUTS_BOUND"
    const val DRAW_SUBMITTED = "SHADER_DRAW_SUBMITTED"
    const val OUTPUT_CAPTURED = "SHADER_OUTPUT_CAPTURED"
    const val PRESENTED = "SHADER_PRESENTED"

    const val PATH_PRODUCTION = "PRODUCTION_SHADER_ACTIVE"
    const val PATH_CLEAN_PLATE = "CLEAN_PLATE_FALLBACK_ENTERED"
    const val PATH_GRADIENT = "GRADIENT_FALLBACK"
}
