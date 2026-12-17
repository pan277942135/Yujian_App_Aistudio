package com.yujian.ai.ui.home.aquaglass

/**
 * R2-02B: unambiguous cache identity for the C0/C1/C2 optical layers.
 * R2-09B: bounded LRU cache with explicit eviction notification. Callbacks must not recycle
 * values whose references can outlive the cache entry (for example, immutable Bitmaps held by Compose).
 */
internal data class AquaGlassCardCacheKey(
    val accountKey: String,
    val cardId: String,
    val photoSha256: String,
    val sourceWidthPx: Int,
    val sourceHeightPx: Int,
    val cropPlanHash: String,
    val materialVersion: String,
    val shaderVersion: String,
    val manifestSha256: String,
    val density: Float,
    val cardWidthPx: Int,
    val cardHeightPx: Int,
    /**
     * R3-01: resource generation the entry was computed against. A low-memory bump moves the
     * generation, so every older key becomes a miss instead of returning pixels that a release
     * path already dropped.
     */
    val resourceGeneration: Long = 1L,
    /** R3-04: the solved geometry version this C1 was composed for (R3-02 single geometry). */
    val geometryVersion: String = "no-geometry",
)


internal data class AquaGlassCacheStats(
    val hits: Int,
    val misses: Int,
    val puts: Int,
    val evictions: Int,
    val size: Int,
)

internal class AquaGlassLruCache<K : Any, V : Any>(
    private val maxEntries: Int,
    private val onEvict: (V) -> Unit = {},
) {
    init {
        require(maxEntries > 0) { "maxEntries must be > 0" }
    }
    private val map = LinkedHashMap<K, V>(maxEntries + 1, 0.75f, true)
    private var hits = 0
    private var misses = 0
    private var puts = 0
    private var evictions = 0

    @Synchronized
    fun get(key: K): V? {
        val v = map[key]
        if (v == null) misses++ else hits++
        return v
    }

    @Synchronized
    fun put(key: K, value: V) {
        puts++
        map.put(key, value)?.let { onEvict(it) }
        while (map.size > maxEntries) {
            val it = map.entries.iterator()
            if (!it.hasNext()) break
            val victim = it.next()
            it.remove()
            evictions++
            onEvict(victim.value)
        }
    }

    @Synchronized
    fun clear() {
        map.values.forEach(onEvict)
        evictions += map.size
        map.clear()
    }

    @Synchronized
    fun stats(): AquaGlassCacheStats = AquaGlassCacheStats(hits, misses, puts, evictions, map.size)
}
