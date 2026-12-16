package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.yujian.ai.R

/**
 * Frozen Aqua Glass V2.2 runtime resources (37 admitted candidates).
 *
 * Every entry is a byte-identical copy of the frozen pack; see
 * `app/src/main/assets/kf00/ag22/asset_manifest.json` for source path, SHA256, role and
 * destination. Nothing here is recompressed, recoloured or re-cropped.
 *
 * Maps that feed an AGSL uniform are loaded as `ARGB_8888` with scaling disabled so the code values
 * the shader expects are preserved (`drawable-nodpi` + `inScaled = false`).
 */
internal object AquaGlassAssets {
    // ---- brand --------------------------------------------------------------
    @DrawableRes val brandWordmark = R.drawable.kf00_ag22_brand_wordmark
    @DrawableRes val brandStroke = R.drawable.kf00_ag22_brand_stroke

    // ---- background ---------------------------------------------------------
    @DrawableRes val cleanPlate = R.drawable.kf00_ag22_clean_plate
    @DrawableRes val field = R.drawable.kf00_ag22_field
    @DrawableRes val sun = R.drawable.kf00_ag22_sun
    @DrawableRes val flowNormal = R.drawable.kf00_ag22_flow_normal
    @DrawableRes val flowResidual = R.drawable.kf00_ag22_flow_residual

    // ---- hero card ----------------------------------------------------------
    @DrawableRes val cardBloom = R.drawable.kf00_ag22_card_bloom
    @DrawableRes val cardShadow = R.drawable.kf00_ag22_card_shadow
    @DrawableRes val frameMaterial = R.drawable.kf00_ag22_frame_material
    @DrawableRes val frameNormal = R.drawable.kf00_ag22_frame_normal
    @DrawableRes val frameTint = R.drawable.kf00_ag22_frame_tint
    @DrawableRes val frameFallback = R.drawable.kf00_ag22_frame_fallback
    @DrawableRes val waveMaterial = R.drawable.kf00_ag22_wave_material
    @DrawableRes val waveNormal = R.drawable.kf00_ag22_wave_normal
    @DrawableRes val waveDepth = R.drawable.kf00_ag22_wave_depth
    @DrawableRes val waveFallback = R.drawable.kf00_ag22_wave_fallback
    @DrawableRes val waveOcclusion = R.drawable.kf00_ag22_wave_occlusion

    // ---- capture ------------------------------------------------------------
    @DrawableRes val ctaCrystal = R.drawable.kf00_ag22_cta_crystal
    @DrawableRes val ctaHighlight = R.drawable.kf00_ag22_cta_highlight

    @DrawableRes
    fun bubbleMaterial(depth: BubbleDepth): Int = when (depth) {
        BubbleDepth.NEAR -> R.drawable.kf00_ag22_bub_near_material
        BubbleDepth.MID -> R.drawable.kf00_ag22_bub_mid_material
        BubbleDepth.FAR -> R.drawable.kf00_ag22_bub_far_material
    }

    @DrawableRes
    fun bubbleNormal(depth: BubbleDepth): Int = when (depth) {
        BubbleDepth.NEAR -> R.drawable.kf00_ag22_bub_near_normal
        BubbleDepth.MID -> R.drawable.kf00_ag22_bub_mid_normal
        BubbleDepth.FAR -> R.drawable.kf00_ag22_bub_far_normal
    }

    @DrawableRes
    fun bubbleTransmission(depth: BubbleDepth): Int = when (depth) {
        BubbleDepth.NEAR -> R.drawable.kf00_ag22_bub_near_transmission
        BubbleDepth.MID -> R.drawable.kf00_ag22_bub_mid_transmission
        BubbleDepth.FAR -> R.drawable.kf00_ag22_bub_far_transmission
    }

    @DrawableRes
    fun bubbleFallback(depth: BubbleDepth): Int = when (depth) {
        BubbleDepth.NEAR -> R.drawable.kf00_ag22_bub_near_fallback
        BubbleDepth.MID -> R.drawable.kf00_ag22_bub_mid_fallback
        BubbleDepth.FAR -> R.drawable.kf00_ag22_bub_far_fallback
    }

    const val SHADER_DIR = "kf00/ag22/shaders"
    const val SHADER_BACKGROUND = "aqua_glass_v22.agsl"
    const val SHADER_WAVE = "wave_frost_v22.agsl"
    const val SHADER_FRAME = "hero_optics_v22.agsl"
    const val SHADER_BUBBLE = "bubble_refraction_v22.agsl"
}

/** Which optics path is actually running; recorded in logs and in the delivery report. */
internal enum class AquaGlassOpticsMode(val tag: String) {
    /** API 33+ with all four AGSL programs compiled and their uniforms accepted. */
    SHADER_RUNTIME("SHADER_RUNTIME"),
    /** Everything falls back to the frozen RGBA maps; never claims shader evidence. */
    RASTER_FALLBACK("RASTER_FALLBACK"),
}

internal data class AquaGlassCapability(
    val mode: AquaGlassOpticsMode,
    val reason: String,
)

internal fun decodeFrozenBitmap(context: Context, @DrawableRes id: Int): Bitmap? = runCatching {
    val options = BitmapFactory.Options().apply {
        inPreferredConfig = Bitmap.Config.ARGB_8888
        inScaled = false
        inDensity = 0
        inTargetDensity = 0
    }
    BitmapFactory.decodeResource(context.resources, id, options)
}.getOrNull()

internal fun readFrozenShader(context: Context, name: String): String? = runCatching {
    context.assets.open("${AquaGlassAssets.SHADER_DIR}/$name").bufferedReader().use { it.readText() }
}.getOrNull()

/** True when this device can run AGSL at all (RuntimeShader is API 33+). */
internal fun agslSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

/**
 * Loads the frozen maps once per screen. Bitmaps are shared by the background pass, the card optics
 * and the bubble field; nothing is uploaded to a second copy per card.
 */
internal class AquaGlassFrozenMaps(
    val cleanPlate: Bitmap?,
    val brandWordmark: Bitmap?,
    val brandStroke: Bitmap?,
    val cardShadow: Bitmap?,
    val cardBloom: Bitmap?,
    val ctaCrystal: Bitmap?,
    val ctaHighlight: Bitmap?,
    val fieldRgb: Bitmap?,
    val sunRgb: Bitmap?,
    val flowNormal: Bitmap?,
    val flowResidual: Bitmap?,
    val frameMaterial: Bitmap?,
    val frameNormal: Bitmap?,
    val frameTint: Bitmap?,
    val frameFallback: Bitmap?,
    val waveMaterial: Bitmap?,
    val waveNormal: Bitmap?,
    val waveDepth: Bitmap?,
    val waveFallback: Bitmap?,
    val bubbleNormal: Map<BubbleDepth, Bitmap?>,
    val bubbleMaterial: Map<BubbleDepth, Bitmap?>,
    val bubbleTransmission: Map<BubbleDepth, Bitmap?>,
    val bubbleFallback: Map<BubbleDepth, Bitmap?>,
    val backgroundSource: String?,
    val waveSource: String?,
    val frameSource: String?,
    val bubbleSource: String?,
) {
    val hasBackgroundProgram: Boolean get() = backgroundSource != null
    val hasCardPrograms: Boolean get() = waveSource != null && frameSource != null
    val hasBubbleProgram: Boolean get() = bubbleSource != null

    /** All raw maps needed for a runtime program are present. */
    val backgroundMapsReady: Boolean
        get() = fieldRgb != null && sunRgb != null && flowNormal != null && flowResidual != null
    val cardMapsReady: Boolean
        get() = frameMaterial != null && frameNormal != null && frameTint != null &&
            waveMaterial != null && waveNormal != null && waveDepth != null
}

@Composable
internal fun rememberAquaGlassFrozenMaps(): AquaGlassFrozenMaps {
    val context = LocalContext.current
    return remember(context) {
        val depths = BubbleDepth.values()
        AquaGlassFrozenMaps(
            cleanPlate = decodeFrozenBitmap(context, AquaGlassAssets.cleanPlate),
            brandWordmark = decodeFrozenBitmap(context, AquaGlassAssets.brandWordmark),
            brandStroke = decodeFrozenBitmap(context, AquaGlassAssets.brandStroke),
            cardShadow = decodeFrozenBitmap(context, AquaGlassAssets.cardShadow),
            cardBloom = decodeFrozenBitmap(context, AquaGlassAssets.cardBloom),
            // R2-07: the V2.2 home uses HomeCameraButton + AIOrbCore; the frozen ctaCrystal /
            // ctaHighlight maps are not decoded here (files stay in the asset manifest).
            ctaCrystal = null,
            ctaHighlight = null,
            fieldRgb = decodeFrozenBitmap(context, AquaGlassAssets.field),
            sunRgb = decodeFrozenBitmap(context, AquaGlassAssets.sun),
            flowNormal = decodeFrozenBitmap(context, AquaGlassAssets.flowNormal),
            flowResidual = decodeFrozenBitmap(context, AquaGlassAssets.flowResidual),
            frameMaterial = decodeFrozenBitmap(context, AquaGlassAssets.frameMaterial),
            frameNormal = decodeFrozenBitmap(context, AquaGlassAssets.frameNormal),
            frameTint = decodeFrozenBitmap(context, AquaGlassAssets.frameTint),
            frameFallback = decodeFrozenBitmap(context, AquaGlassAssets.frameFallback),
            waveMaterial = decodeFrozenBitmap(context, AquaGlassAssets.waveMaterial),
            waveNormal = decodeFrozenBitmap(context, AquaGlassAssets.waveNormal),
            waveDepth = decodeFrozenBitmap(context, AquaGlassAssets.waveDepth),
            waveFallback = decodeFrozenBitmap(context, AquaGlassAssets.waveFallback),
            bubbleNormal = depths.associateWith { decodeFrozenBitmap(context, AquaGlassAssets.bubbleNormal(it)) },
            bubbleMaterial = depths.associateWith { decodeFrozenBitmap(context, AquaGlassAssets.bubbleMaterial(it)) },
            bubbleTransmission = depths.associateWith { decodeFrozenBitmap(context, AquaGlassAssets.bubbleTransmission(it)) },
            bubbleFallback = depths.associateWith { decodeFrozenBitmap(context, AquaGlassAssets.bubbleFallback(it)) },
            backgroundSource = if (agslSupported()) readFrozenShader(context, AquaGlassAssets.SHADER_BACKGROUND) else null,
            waveSource = if (agslSupported()) readFrozenShader(context, AquaGlassAssets.SHADER_WAVE) else null,
            frameSource = if (agslSupported()) readFrozenShader(context, AquaGlassAssets.SHADER_FRAME) else null,
            bubbleSource = if (agslSupported()) readFrozenShader(context, AquaGlassAssets.SHADER_BUBBLE) else null,
        )
    }
}

/** Decides, once, whether the shader path may be announced as running. */
internal fun resolveAquaGlassCapability(maps: AquaGlassFrozenMaps): AquaGlassCapability = when {
    !agslSupported() -> AquaGlassCapability(AquaGlassOpticsMode.RASTER_FALLBACK, "API_BELOW_33")
    !maps.backgroundMapsReady -> AquaGlassCapability(AquaGlassOpticsMode.RASTER_FALLBACK, "BACKGROUND_MAP_MISSING")
    !maps.hasBackgroundProgram -> AquaGlassCapability(AquaGlassOpticsMode.RASTER_FALLBACK, "BACKGROUND_SHADER_MISSING")
    !maps.cardMapsReady -> AquaGlassCapability(AquaGlassOpticsMode.RASTER_FALLBACK, "CARD_MAP_MISSING")
    !maps.hasCardPrograms -> AquaGlassCapability(AquaGlassOpticsMode.RASTER_FALLBACK, "CARD_SHADER_MISSING")
    !maps.hasBubbleProgram -> AquaGlassCapability(AquaGlassOpticsMode.RASTER_FALLBACK, "BUBBLE_SHADER_MISSING")
    else -> AquaGlassCapability(AquaGlassOpticsMode.SHADER_RUNTIME, "AGSL_READY")
}