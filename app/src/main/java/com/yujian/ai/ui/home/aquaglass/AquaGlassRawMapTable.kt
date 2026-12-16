package com.yujian.ai.ui.home.aquaglass

/**
 * R2-01A: formal binding table for the 19 frozen raw optical maps.
 *
 * Raw maps are DATA, not colours: RGB code values are consumed verbatim by the AGSL programs as
 * vectors (normals, signed residuals, coverage/depth/spec channels). They are decoded with
 * `inScaled=false, inDensity=0, inTargetDensity=0`, ARGB_8888, and bound as CLAMP + LINEAR
 * BitmapShaders — no wrapping, no colour-space conversion, no resampling.
 *
 * This table is the single source consumed by unit tests and by [aquaGlassRawMapForRes].
 * Static fallbacks, brand art, CTA art, shadows and shaders are intentionally NOT part of it.
 */
internal data class AquaGlassRawMapBinding(
    val assetId: String,
    val resName: String,
    val shader: String,
    val uniform: String,
    val channels: String,
    val semantics: String,
    val sampling: String = "CLAMP+LINEAR",
    val lifecycle: String = "PROCESS_STATIC_SHARED",
    val missingPolicy: String,
) {
    val resId: Int get() = aquaGlassResId(resName)
}

private fun aquaGlassResId(name: String): Int = when (name) {
    "kf00_ag22_field" -> AquaGlassAssets.field
    "kf00_ag22_sun" -> AquaGlassAssets.sun
    "kf00_ag22_flow_normal" -> AquaGlassAssets.flowNormal
    "kf00_ag22_flow_residual" -> AquaGlassAssets.flowResidual
    "kf00_ag22_wave_material" -> AquaGlassAssets.waveMaterial
    "kf00_ag22_wave_normal" -> AquaGlassAssets.waveNormal
    "kf00_ag22_wave_depth" -> AquaGlassAssets.waveDepth
    "kf00_ag22_frame_material" -> AquaGlassAssets.frameMaterial
    "kf00_ag22_frame_normal" -> AquaGlassAssets.frameNormal
    "kf00_ag22_frame_tint" -> AquaGlassAssets.frameTint
    "kf00_ag22_bub_near_material" -> AquaGlassAssets.bubbleMaterial(BubbleDepth.NEAR)
    "kf00_ag22_bub_near_normal" -> AquaGlassAssets.bubbleNormal(BubbleDepth.NEAR)
    "kf00_ag22_bub_near_transmission" -> AquaGlassAssets.bubbleTransmission(BubbleDepth.NEAR)
    "kf00_ag22_bub_mid_material" -> AquaGlassAssets.bubbleMaterial(BubbleDepth.MID)
    "kf00_ag22_bub_mid_normal" -> AquaGlassAssets.bubbleNormal(BubbleDepth.MID)
    "kf00_ag22_bub_mid_transmission" -> AquaGlassAssets.bubbleTransmission(BubbleDepth.MID)
    "kf00_ag22_bub_far_material" -> AquaGlassAssets.bubbleMaterial(BubbleDepth.FAR)
    "kf00_ag22_bub_far_normal" -> AquaGlassAssets.bubbleNormal(BubbleDepth.FAR)
    "kf00_ag22_bub_far_transmission" -> AquaGlassAssets.bubbleTransmission(BubbleDepth.FAR)
    else -> 0
}

internal object AquaGlassRawMapTable {
    const val BACKGROUND_SHADER = "aqua_glass_v22.agsl"
    const val WAVE_SHADER = "wave_frost_v22.agsl"
    const val FRAME_SHADER = "hero_optics_v22.agsl"
    const val BUBBLE_SHADER = "bubble_refraction_v22.agsl"

    private fun missing(p: String) = "layer falls back to frozen RGBA map for that frame ($p); capability logged as RASTER_FALLBACK if required input absent"

    val bindings: List<AquaGlassRawMapBinding> = listOf(
        AquaGlassRawMapBinding("ag22.field", "kf00_ag22_field", BACKGROUND_SHADER, "uField", "RGB", "base water field code values", missingPolicy = missing("uField")),
        AquaGlassRawMapBinding("ag22.sun", "kf00_ag22_sun", BACKGROUND_SHADER, "uSun", "RGB", "sun contribution", missingPolicy = missing("uSun")),
        AquaGlassRawMapBinding("ag22.flow_residual", "kf00_ag22_flow_residual", BACKGROUND_SHADER, "uFlow", "RGB", "signed residual (v*255-128)/255, 3x2 atlas", missingPolicy = missing("uFlow")),
        AquaGlassRawMapBinding("ag22.flow_normal", "kf00_ag22_flow_normal", BACKGROUND_SHADER, "uNormals", "RG+B", "signed XY normal + reserved thickness, 3x2 atlas", missingPolicy = missing("uNormals")),
        AquaGlassRawMapBinding("ag22.wave_material", "kf00_ag22_wave_material", WAVE_SHADER, "uWaveMaterial", "RGB", "R coverage, G transmission, B edge", missingPolicy = missing("uWaveMaterial")),
        AquaGlassRawMapBinding("ag22.wave_normal", "kf00_ag22_wave_normal", WAVE_SHADER, "uWaveNormal", "RG+B", "RG signed normal, B shade", missingPolicy = missing("uWaveNormal")),
        AquaGlassRawMapBinding("ag22.wave_depth", "kf00_ag22_wave_depth", WAVE_SHADER, "uWaveDepth", "RGB", "R bevel depth, G lower glow, B diagnostic", missingPolicy = missing("uWaveDepth")),
        AquaGlassRawMapBinding("ag22.frame_material", "kf00_ag22_frame_material", FRAME_SHADER, "uFrameMaterial", "RGB", "R coverage, G bevel depth, B spec", missingPolicy = missing("uFrameMaterial")),
        AquaGlassRawMapBinding("ag22.frame_normal", "kf00_ag22_frame_normal", FRAME_SHADER, "uFrameNormal", "RG+B", "RG signed normal, B shade", missingPolicy = missing("uFrameNormal")),
        AquaGlassRawMapBinding("ag22.frame_tint", "kf00_ag22_frame_tint", FRAME_SHADER, "uFrameTint", "RGB", "R tint, G warm, B diagnostic", missingPolicy = missing("uFrameTint")),
        AquaGlassRawMapBinding("ag22.bub_near_material", "kf00_ag22_bub_near_material", BUBBLE_SHADER, "uMaterial[near]", "RGB", "near bubble material: R alpha mask, G/B highlights", missingPolicy = missing("uMaterial[near]")),
        AquaGlassRawMapBinding("ag22.bub_near_normal", "kf00_ag22_bub_near_normal", BUBBLE_SHADER, "uNormal[near]", "RG+B", "near bubble signed normal + thickness", missingPolicy = missing("uNormal[near]")),
        AquaGlassRawMapBinding("ag22.bub_near_transmission", "kf00_ag22_bub_near_transmission", BUBBLE_SHADER, "uTransmissionDark[near]", "RGB", "near R transmission, G dark rim, B alpha", missingPolicy = missing("uTransmissionDark[near]")),
        AquaGlassRawMapBinding("ag22.bub_mid_material", "kf00_ag22_bub_mid_material", BUBBLE_SHADER, "uMaterial[mid]", "RGB", "mid bubble material: R alpha mask, G/B highlights", missingPolicy = missing("uMaterial[mid]")),
        AquaGlassRawMapBinding("ag22.bub_mid_normal", "kf00_ag22_bub_mid_normal", BUBBLE_SHADER, "uNormal[mid]", "RG+B", "mid bubble signed normal + thickness", missingPolicy = missing("uNormal[mid]")),
        AquaGlassRawMapBinding("ag22.bub_mid_transmission", "kf00_ag22_bub_mid_transmission", BUBBLE_SHADER, "uTransmissionDark[mid]", "RGB", "mid R transmission, G dark rim, B alpha", missingPolicy = missing("uTransmissionDark[mid]")),
        AquaGlassRawMapBinding("ag22.bub_far_material", "kf00_ag22_bub_far_material", BUBBLE_SHADER, "uMaterial[far]", "RGB", "far bubble material: R alpha mask, G/B highlights", missingPolicy = missing("uMaterial[far]")),
        AquaGlassRawMapBinding("ag22.bub_far_normal", "kf00_ag22_bub_far_normal", BUBBLE_SHADER, "uNormal[far]", "RG+B", "far bubble signed normal + thickness", missingPolicy = missing("uNormal[far]")),
        AquaGlassRawMapBinding("ag22.bub_far_transmission", "kf00_ag22_bub_far_transmission", BUBBLE_SHADER, "uTransmissionDark[far]", "RGB", "far R transmission, G dark rim, B alpha", missingPolicy = missing("uTransmissionDark[far]")),
    )

    fun forShader(shader: String): List<AquaGlassRawMapBinding> = bindings.filter { it.shader == shader }
}
