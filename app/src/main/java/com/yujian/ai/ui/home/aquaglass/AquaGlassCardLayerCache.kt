package com.yujian.ai.ui.home.aquaglass

import android.graphics.Bitmap
import java.security.MessageDigest

/**
 * R2-02B — production owner of the per-card C0→C1 optical cache.
 *
 * `AquaGlassHeroCard` composes C0 (photo under-layer snapshot) → C1 (wave shader output, or its
 * single frozen fallback drawn into C1) once per render identity. This cache keeps that C1 so an
 * unchanged identity (same account, card, photo, crop plan, material/shader/manifest version,
 * density and card size) reuses it instead of re-running the wave shader; any identity change is a
 * miss and recomposes exactly once.
 *
 * Ownership rule: the LRU stores a **copy** of C1. A cache hit shares that immutable snapshot with
 * Compose, so eviction and clear only drop the cache's reference. Android reclaims the bitmap when
 * the last Compose/cache reference is gone; calling Bitmap.recycle() here can invalidate a frame
 * that is still being drawn after a scroll, resize, or background transition.
 *
 * Eviction is O(1): one copy per new key. The LRU cap bounds cache-held copies; a frame still held
 * by Compose remains valid until that consumer releases it.
 */
internal data class AquaGlassCachedCardLayer(
    val key: AquaGlassCardCacheKey,
    val c1: Bitmap,
    val waveDrawn: Boolean,
    val waveReason: String,
    val frameShaderReady: Boolean,
)

internal object AquaGlassCardLayerCache {
    const val MAX_ENTRIES = 4
    const val MATERIAL_VERSION = "aqua-glass-material-v22"
    const val SHADER_VERSION = "aqua-glass-agsl-v22"

    private val lru = AquaGlassLruCache<AquaGlassCardCacheKey, AquaGlassCachedCardLayer>(maxEntries = MAX_ENTRIES)

    /**
     * Returns the cached layer for [key]. The returned immutable bitmap may be held by Compose
     * after this entry is evicted or the cache is cleared. Neither the cache nor callers recycle it.
     *
     * R3-01: an entry computed under an older resource generation is never returned, even when the
     * low-memory release only moved the generation forward without a synchronous clear.
     */
    @Synchronized
    fun get(key: AquaGlassCardCacheKey): AquaGlassCachedCardLayer? {
        if (key.resourceGeneration != AquaGlassResourceGeneration.current()) return null
        val hit = lru.get(key) ?: return null
        return if (hit.c1.isRecycled) null else hit
    }

    /**
     * Stores an immutable copy of [c1] under [key]. The caller keeps ownership of the original
     * bitmap (it may still be on screen); the cache copy can be shared with Compose and is reclaimed
     * by the runtime after all references are released.
     */
    @Synchronized
    fun put(key: AquaGlassCardCacheKey, c1: Bitmap, waveDrawn: Boolean, waveReason: String, frameShaderReady: Boolean) {
        if (c1.isRecycled) return
        val copy = runCatching { c1.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return
        lru.put(key, AquaGlassCachedCardLayer(key, copy, waveDrawn, waveReason, frameShaderReady))
    }

    /**
     * R3-01: commit an async C1 result only while its render token is still current.
     *
     * A slow request A that resolves after a fast request B (or after a low-memory release, or after
     * an account switch) is dropped here instead of painting stale pixels over the live frame.
     * Returns true when the entry was stored.
     */
    @Synchronized
    fun putIfCurrent(
        token: AquaGlassRenderToken,
        key: AquaGlassCardCacheKey,
        c1: Bitmap,
        waveDrawn: Boolean,
        waveReason: String,
        frameShaderReady: Boolean,
        /**
         * F01: arbitration lane. Defaults to the logical card (account + card id), so a slow
         * request for an old plan key cannot overwrite a newer plan's frame in the same card.
         */
        scope: String = "layer:${key.accountKey}|${key.cardId}",
    ): Boolean {
        if (token.isStale) return false
        if (key.resourceGeneration != AquaGlassResourceGeneration.current()) return false
        if (c1.isRecycled) return false
        // F01: same generation is not enough — the requestId ordering decides slow-vs-fast.
        if (!AquaGlassRequestArbiter.tryCommit(token, scope)) return false
        put(key, c1, waveDrawn, waveReason, frameShaderReady)
        return true
    }

    @Synchronized
    fun clear() = lru.clear()

    @Synchronized
    fun stats(): AquaGlassCacheStats = lru.stats()

    /** Stable cache key for one card render from the same inputs the renderer consumes. */
    fun keyFor(
        accountKey: String,
        cardId: String,
        photoKey: String,
        sourceWidthPx: Int,
        sourceHeightPx: Int,
        cropPlanHash: String,
        materialVersion: String = MATERIAL_VERSION,
        shaderVersion: String = SHADER_VERSION,
        manifestSha256: String = AquaGlassReference.FROZEN_PACK_SHA256,
        density: Float,
        cardWidthPx: Int,
        cardHeightPx: Int,
        /** R3-01: captured generation; pass the token's value for async work. */
        resourceGeneration: Long = AquaGlassResourceGeneration.current(),
        /** R3-02/R3-04: the solved geometry version this layer belongs to. */
        geometryVersion: String = "no-geometry",
    ): AquaGlassCardCacheKey = AquaGlassCardCacheKey(
        accountKey = accountKey,
        cardId = cardId,
        photoSha256 = photoKey,
        sourceWidthPx = sourceWidthPx,
        sourceHeightPx = sourceHeightPx,
        cropPlanHash = cropPlanHash,
        materialVersion = materialVersion,
        shaderVersion = shaderVersion,
        manifestSha256 = manifestSha256,
        density = density,
        cardWidthPx = cardWidthPx,
        cardHeightPx = cardHeightPx,
        resourceGeneration = resourceGeneration,
        geometryVersion = geometryVersion,
    )

    /** SHA-256 of the cache's photo identity string, independent of the render layer. */
    fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}

/** Manifest identity of the frozen V2.2 pack: [AquaGlassReference.FROZEN_PACK_SHA256]. */
internal fun AquaGlassFrozenMaps.manifestFingerprint(): String = AquaGlassReference.FROZEN_PACK_SHA256
