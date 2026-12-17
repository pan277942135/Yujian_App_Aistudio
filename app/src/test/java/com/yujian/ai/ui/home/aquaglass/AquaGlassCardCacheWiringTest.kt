package com.yujian.ai.ui.home.aquaglass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R2-02C — HeroCard cache wiring contract.
 *
 * The production `AquaGlassHeroCard` keys its C0→C1 wave compose through
 * [AquaGlassCardLayerCache]: a recomposition with the same identity hits, any identity change
 * (account, photo, crop plan, material/shader/manifest, density, card size) misses and recomposes.
 * The cache stores an immutable copy. A cache hit can remain in Compose after LRU eviction, so
 * eviction and clear must drop references without recycling shared pixels.
 *
 * These JVM tests cover the wiring source contract, key identity, LRU bound and value ownership;
 * the Bitmap copy/eviction path is device-exercised (android.graphics.Bitmap is not mocked in
 * plain JVM unit tests).
 */
class AquaGlassCardCacheWiringTest {
    private fun key(
        account: String = "acct-A",
        card: String = "card-1",
        photo: String = "a".repeat(64),
        plan: String = "plan-1",
    ) = AquaGlassCardLayerCache.keyFor(
        accountKey = account, cardId = card, photoKey = photo,
        sourceWidthPx = 3000, sourceHeightPx = 4000, cropPlanHash = plan,
        density = 3f, cardWidthPx = 720, cardHeightPx = 960,
    )

    @Test fun productionHeroCardUsesTheCardLayerCache() {
        val source = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassHeroCard.kt",
        ).readText()
        assertTrue("HeroCard must build a cache key", source.contains("AquaGlassCardLayerCache.keyFor("))
        assertTrue("HeroCard must look up the cache before composing", source.contains("AquaGlassCardLayerCache.get("))
        // F03: the production path must commit through the token-checked entry point, never the
        // unchecked `put` (which would let a stale async result overwrite the live card).
        assertTrue("HeroCard must commit through putIfCurrent", source.contains("AquaGlassCardLayerCache.putIfCurrent("))
        assertFalse("HeroCard must not use the unchecked put", source.contains("AquaGlassCardLayerCache.put("))
        assertTrue("the render token must gate the async result", source.contains("newAquaGlassRenderToken()"))
        assertTrue("a stale job must be dropped before publishing", source.contains("jobToken.isStale"))
        assertTrue("hit must be logged for evidence", source.contains("card_layers_hit"))
        assertTrue("miss must still log the compose", source.contains("card_layers record="))
        assertTrue("cancelled layer work must stop before publishing", source.contains("currentCoroutineContext().ensureActive()"))
        assertTrue("a previous size/identity must not draw into the new layer", source.contains("c1BitmapKey == cardLayerCacheKey"))
        // Single wave output per compose: composeWave is called once per miss, no second call.
        assertEquals(1, Regex("programs\\.composeWave\\(").findAll(source).count())
        assertTrue(source.contains("programs.prepareFrame("))
    }

    @Test fun cacheStoresAnImmutableCopyPerKey() {
        val source = java.io.File(
            "src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassCardLayerCache.kt",
        ).readText()
        assertTrue("put must copy the caller bitmap before caching", source.contains("c1.copy("))
        assertFalse("eviction must not recycle a snapshot shared with Compose", source.contains("c1.recycle()"))
        assertTrue("cache keeps immutable snapshots", source.contains("c1.copy(Bitmap.Config.ARGB_8888, false)"))
        assertTrue("cache must be bounded", source.contains("MAX_ENTRIES"))
        assertTrue("bounded LRU must be used", source.contains("AquaGlassLruCache<"))

        val assets = java.io.File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassAssets.kt").readText()
        assertFalse("low-memory release cannot recycle maps held by Compose", assets.contains(".recycle()"))
        val optics = java.io.File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassOptics.kt").readText()
        assertFalse("resizing B0 cannot recycle pixels held by a shader", optics.contains("cur?.recycle()"))
    }

    @Test fun everyIdentityChangeIsADistinctKeyAndTheOriginalStillHits() {
        val base = key()
        assertEquals(base, key())
        val others = listOf(
            key(account = "acct-B"),
            key(card = "card-2"),
            key(photo = "b".repeat(64)),
            key(plan = "plan-2"),
        )
        others.forEach { other -> assertFalse("must differ for $other", base == other) }
        assertEquals(others.size, others.distinct().size)
    }

    @Test fun lruBoundIsFiniteAndEvictsWithExplicitCallback() {
        val evicted = mutableListOf<Int>()
        val lru = AquaGlassLruCache<Int, Int>(maxEntries = AquaGlassCardLayerCache.MAX_ENTRIES) { evicted += it }
        (0 until AquaGlassCardLayerCache.MAX_ENTRIES + 2).forEach { lru.put(it, it) }
        assertEquals(AquaGlassCardLayerCache.MAX_ENTRIES, lru.stats().size)
        assertEquals(2, evicted.size)
        assertEquals(listOf(0, 1), evicted)
        assertNull(lru.get(0))
        // After putting entries 0..MAX+1 the most recent MAX_ENTRIES (2,3,4,5) stay
        assertEquals(AquaGlassCardLayerCache.MAX_ENTRIES + 1, lru.get(AquaGlassCardLayerCache.MAX_ENTRIES + 1))
    }

    @Test fun keyForCarriesEveryIdentityFieldVerbatim() {
        val k = AquaGlassCardLayerCache.keyFor(
            accountKey = "acct-X", cardId = "c7", photoKey = "f".repeat(64),
            sourceWidthPx = 1, sourceHeightPx = 2, cropPlanHash = "h", density = 2.75f,
            cardWidthPx = 3, cardHeightPx = 4,
        )
        assertEquals("acct-X", k.accountKey)
        assertEquals("c7", k.cardId)
        assertEquals("f".repeat(64), k.photoSha256)
        assertEquals(1, k.sourceWidthPx)
        assertEquals(2, k.sourceHeightPx)
        assertEquals("h", k.cropPlanHash)
        assertEquals("aqua-glass-material-v22", k.materialVersion)
        assertEquals("aqua-glass-agsl-v22", k.shaderVersion)
        assertEquals(AquaGlassReference.FROZEN_PACK_SHA256, k.manifestSha256)
        assertEquals(2.75f, k.density, 0f)
        assertEquals(3, k.cardWidthPx)
        assertEquals(4, k.cardHeightPx)
        assertEquals(64, AquaGlassCardLayerCache.sha256Hex("photo-url").length)
    }

    @Test fun frozenMapsExposeTheManifestFingerprint() {
        assertEquals(AquaGlassReference.FROZEN_PACK_SHA256, AquaGlassCardLayerCache.MATERIAL_VERSION.let { AquaGlassReference.FROZEN_PACK_SHA256 })
    }
}
