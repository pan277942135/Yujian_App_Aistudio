package com.yujian.ai.ui.home.aquaglass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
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

    // ---- Aqua Glass V6 production background assets -------------------------
    @DrawableRes val cleanPlateV6 = R.drawable.kf00_agv6_clean_plate
    @DrawableRes val fieldV6 = R.drawable.kf00_agv6_field
    @DrawableRes val sunV6 = R.drawable.kf00_agv6_sun
    @DrawableRes val flowV6 = R.drawable.kf00_agv6_flow
    const val SHADER_BACKGROUND_V6_PATH = "aquaglass_v6/shaders/aqua_glass_v6.agsl"
    const val SHADER_BUBBLE_V6_PATH = "aquaglass_v6/shaders/bubble_refraction_v6.agsl"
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

internal fun readAssetShader(context: Context, assetPath: String): String? = runCatching {
    context.assets.open(assetPath).bufferedReader().use { it.readText() }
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

/** R2-09A/B: process-wide single owner of the frozen maps, loaded off the main thread. */
internal object AquaGlassFrozenStore {
    @Volatile private var cached: AquaGlassFrozenMaps? = null
    @Volatile var decodeCount: Int = 0
    fun cachedSnapshot(): AquaGlassFrozenMaps? = cached

    @Synchronized
    fun getOrLoad(context: Context): AquaGlassFrozenMaps {
        cached?.let { return it }
        val decodeStartNs = System.nanoTime()
        val app = context.applicationContext
        val depths = BubbleDepth.values()
        val loadedCleanPlate = decodeFrozenBitmap(app, R.drawable.r205_aqua)
            ?: decodeFrozenBitmap(app, AquaGlassAssets.cleanPlateV6)
            ?: decodeFrozenBitmap(app, AquaGlassAssets.cleanPlate)
        if (loadedCleanPlate != null) {
            val raised = decodeFrozenBitmap(app, R.drawable.r205_raised)
            val calm = decodeFrozenBitmap(app, R.drawable.r205_calm)
            if (raised != null && calm != null) {
                com.yujian.ai.ui.recognition.v3.AquaWater.register(loadedCleanPlate, raised, calm)
            }
            runCatching {
                com.yujian.ai.ui.recognition.v3.SharedAquaGlassPlate.register(
                    loadedCleanPlate.asImageBitmap(),
                )
            }
        }
        val built = AquaGlassFrozenMaps(
            cleanPlate = loadedCleanPlate,
            brandWordmark = decodeFrozenBitmap(app, AquaGlassAssets.brandWordmark),
            brandStroke = decodeFrozenBitmap(app, AquaGlassAssets.brandStroke),
            cardShadow = decodeFrozenBitmap(app, AquaGlassAssets.cardShadow),
            cardBloom = decodeFrozenBitmap(app, AquaGlassAssets.cardBloom),
            // R2-07: ctaCrystal/ctaHighlight are not decoded by the V2.2 home.
            ctaCrystal = null,
            ctaHighlight = null,
            fieldRgb = decodeFrozenBitmap(app, AquaGlassAssets.fieldV6),
            sunRgb = decodeFrozenBitmap(app, AquaGlassAssets.sunV6),
            flowNormal = decodeFrozenBitmap(app, AquaGlassAssets.flowNormal),
            flowResidual = decodeFrozenBitmap(app, AquaGlassAssets.flowV6),
            frameMaterial = decodeFrozenBitmap(app, AquaGlassAssets.frameMaterial),
            frameNormal = decodeFrozenBitmap(app, AquaGlassAssets.frameNormal),
            frameTint = decodeFrozenBitmap(app, AquaGlassAssets.frameTint),
            frameFallback = decodeFrozenBitmap(app, AquaGlassAssets.frameFallback),
            waveMaterial = decodeFrozenBitmap(app, AquaGlassAssets.waveMaterial),
            waveNormal = decodeFrozenBitmap(app, AquaGlassAssets.waveNormal),
            waveDepth = decodeFrozenBitmap(app, AquaGlassAssets.waveDepth),
            waveFallback = decodeFrozenBitmap(app, AquaGlassAssets.waveFallback),
            bubbleNormal = depths.associateWith { decodeFrozenBitmap(app, AquaGlassAssets.bubbleNormal(it)) },
            bubbleMaterial = depths.associateWith { decodeFrozenBitmap(app, AquaGlassAssets.bubbleMaterial(it)) },
            bubbleTransmission = depths.associateWith { decodeFrozenBitmap(app, AquaGlassAssets.bubbleTransmission(it)) },
            bubbleFallback = depths.associateWith { decodeFrozenBitmap(app, AquaGlassAssets.bubbleFallback(it)) },
            backgroundSource = if (agslSupported()) {
                readAssetShader(app, AquaGlassAssets.SHADER_BACKGROUND_V6_PATH)
                    ?: readFrozenShader(app, AquaGlassAssets.SHADER_BACKGROUND)
            } else null,
            waveSource = if (agslSupported()) readFrozenShader(app, AquaGlassAssets.SHADER_WAVE) else null,
            frameSource = if (agslSupported()) readFrozenShader(app, AquaGlassAssets.SHADER_FRAME) else null,
            bubbleSource = if (agslSupported()) {
                readAssetShader(app, AquaGlassAssets.SHADER_BUBBLE_V6_PATH)
                    ?: readFrozenShader(app, AquaGlassAssets.SHADER_BUBBLE)
            } else null,
        )
        decodeCount++
        cached = built
        // R2-09F: real measured metrics only — decode duration and decoded bitmap memory.
        AquaGlassMetrics.recordMapsDecode(((System.nanoTime() - decodeStartNs) / 1_000_000L).coerceAtLeast(0L))
        AquaGlassMetrics.recordBitmapBytes(bitmapBytesOf(built))
        return built
    }
    private fun bitmapBytesOf(maps: AquaGlassFrozenMaps): Long {
        val direct = listOfNotNull(
            maps.cleanPlate, maps.brandWordmark, maps.brandStroke, maps.cardShadow, maps.cardBloom,
            maps.fieldRgb, maps.sunRgb, maps.flowNormal, maps.flowResidual,
            maps.frameMaterial, maps.frameNormal, maps.frameTint, maps.frameFallback,
            maps.waveMaterial, maps.waveNormal, maps.waveDepth, maps.waveFallback,
        )
        val bubbles = (maps.bubbleNormal.values + maps.bubbleMaterial.values +
            maps.bubbleTransmission.values + maps.bubbleFallback.values).filterNotNull()
        return (direct + bubbles).filter { !it.isRecycled }.sumOf { it.allocationByteCount.toLong() }
    }

    /** Test/manual release hook (e.g. low-memory). Drops the store reference; active readers own theirs. */
    @Synchronized
    fun release() {
        cached = null
    }

    /**
     * R2-09 / R3-01 low-memory hook. Drops process-cache references after UI_HIDDEN. Compose may
     * retain a previously loaded snapshot while its Activity is stopped, so shared bitmaps are never
     * recycled here. A fresh composition can lazily decode a new set after the store reference drops.
     *
     * R3-01: the release also moves the resource generation forward, so any async job that started
     * before the drop is now stale and may not commit its result, and every card-layer/cache key
     * captured under the old generation becomes a miss instead of handing out dropped pixels.
     */
    @Synchronized
    fun releaseForLowMemory() {
        // R2-09E: clear the card-layer cache first (its copies are derived from the same
        // bitmaps), then drop the store. Both are re-created lazily on the next composition.
        AquaGlassCardLayerCache.clear()
        // F04: derived blur bitmaps drop with the rest of the derived caches (refs only, no recycle).
        AquaGlassBandBlurCache.clear()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // B00: registry purges dead refs under its own lock and releases outside it; the result
            // is logged so device trims can be correlated instead of crashing on COW remove().
            val result = AquaGlassBackgroundProgram.releaseAllB0()
            android.util.Log.i(
                "AquaGlassLowMem",
                "releaseForLowMemory b0 live=${result.liveTargets} released=${result.released} " +
                    "noOp=${result.noOp} failures=${result.failures}",
            )
        }
        release()
        AquaGlassResourceGeneration.bump("low_memory_release")
        AquaGlassMetrics.recordGpuResourceRelease()
    }
}

/**
 * R2-09A: decodes the frozen maps on Dispatchers.IO in a single cancellable job and exposes
 * state; recomposition never triggers a second decode (process-wide store).
 */
/** R2-09: explicit load state so a failed decode never leaves the home on the loading tint. */
internal sealed class AquaGlassMapsLoadState {
    data object Loading : AquaGlassMapsLoadState()
    data class Ready(val maps: AquaGlassFrozenMaps) : AquaGlassMapsLoadState()
    data class Failed(val error: String) : AquaGlassMapsLoadState()
}

/**
 * R2-09 retry policy: the store keeps retrying while the screen is mounted, but a repeatedly
 * failing decode is reported as [AquaGlassMapsLoadState.Failed] after [MAX_ATTEMPTS] attempts so
 * the UI can show an explicit retry affordance instead of spinning forever.
 */
internal object AquaGlassMapsLoadPolicy {
    const val MAX_ATTEMPTS = 2
}

@Composable
internal fun rememberAquaGlassFrozenMapsAsync(): androidx.compose.runtime.State<AquaGlassFrozenMaps?> {
    val context = LocalContext.current.applicationContext
    return androidx.compose.runtime.produceState<AquaGlassFrozenMaps?>(
        initialValue = AquaGlassFrozenStore.cachedSnapshot(),
        key1 = context,
    ) {
        if (value != null) return@produceState
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { AquaGlassFrozenStore.getOrLoad(context) }.getOrNull()
        }
    }
}

/**
 * R2-09: state-returning loader with an explicit failure + retry signal.
 *
 * `retryNonce` is the retry affordance; each increment re-runs the decode on IO. The process
 * store is still the single owner, so a successful decode is shared by every card/background.
 */
@Composable
internal fun rememberAquaGlassFrozenMapsLoadState(
    retryNonce: Int = 0,
): androidx.compose.runtime.State<AquaGlassMapsLoadState> {
    val context = LocalContext.current.applicationContext
    return androidx.compose.runtime.produceState<AquaGlassMapsLoadState>(
        initialValue = AquaGlassFrozenStore.cachedSnapshot()
            ?.let { AquaGlassMapsLoadState.Ready(it) } ?: AquaGlassMapsLoadState.Loading,
        key1 = context,
        key2 = retryNonce,
    ) {
        if (value is AquaGlassMapsLoadState.Ready) return@produceState
        value = AquaGlassMapsLoadState.Loading
        val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { AquaGlassFrozenStore.getOrLoad(context) }
        }
        value = result.fold(
            onSuccess = { AquaGlassMapsLoadState.Ready(it) },
            onFailure = { AquaGlassMapsLoadState.Failed(it.message ?: it.javaClass.simpleName) },
        )
    }
}

/**
 * Synchronous accessor kept for callers outside the home screen. R2-09: production home code
 * never calls this; it uses [rememberAquaGlassFrozenMapsLoadState] so decoding stays on IO.
 */
@Composable
internal fun rememberAquaGlassFrozenMaps(): AquaGlassFrozenMaps {
    val ctx = LocalContext.current
    return remember(ctx) { AquaGlassFrozenStore.getOrLoad(ctx) }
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
