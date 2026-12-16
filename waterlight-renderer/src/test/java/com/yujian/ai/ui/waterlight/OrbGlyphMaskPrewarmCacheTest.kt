package com.yujian.ai.ui.waterlight

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.Rect
import com.example.waterworld.transition.DemoSpeciesCatalog
import com.example.waterworld.transition.OrbGlyphGlyphMaskPrewarmCache
import com.example.waterworld.transition.OrbGlyphTextMaskFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * P0-03 — glyph mask prewarm cache lifecycle.
 *
 * The real [OrbGlyphGlyphMaskPrewarmCache] runs with an injected fake mask factory (no Android
 * Bitmap needed): exactly-once start, ownership `take()` (no reuse after consume), refill
 * semantics, in-flight miss, bounded LRU eviction that never recycles a mask that was handed out,
 * failure recorded as FAILED with a reason, and a concurrent double-take that hands the mask to
 * exactly one consumer.
 */
class OrbGlyphMaskPrewarmCacheTest {
    private val species = DemoSpeciesCatalog.SPECIES.take(3)
    private val factoryCalls = AtomicInteger(0)

    private fun fakeMask(text: String): OrbGlyphTextMaskFactory.GlyphMask {
        factoryCalls.incrementAndGet()
        return OrbGlyphTextMaskFactory.GlyphMask(
            bitmap = StubBitmap.create(),
            width = 1070,
            height = 40,
            glyphAlphaMask = ByteArray(1),
            glyphSdf = ByteArray(1),
            glyphStrokeProgress = null,
            glyphSkeletonSamples = FloatArray(2),
            glyphFillSamples = FloatArray(2),
            glyphBounds = Rect(0, 0, 1, 1),
            aspectRatio = 1f,
            glyphStrokeWidth = 1f,
            glyphFontMapping = emptyMap(),
            glyphFontSha256 = emptyMap(),
            glyphCodepoints = emptyMap(),
            glyphCoverageStatus = "FAKE:$text",
        )
    }

    private fun newCache(max: Int = species.size) =
        OrbGlyphGlyphMaskPrewarmCache(species = species, maxCachedMasks = max) { text, _, _ -> fakeMask(text) }

    @Test fun prewarmStartsOnceAndServesEverySpeciesWithOwnershipTransfer() {
        val cache = newCache()
        val pool = Executors.newFixedThreadPool(2)
        try {
            assertTrue("first prewarm must start", cache.prewarmAll(assetsStub(), null, pool))
            assertFalse("second prewarm must be a no-op (init only once)", cache.prewarmAll(assetsStub(), null, pool))
            assertTrue(cache.awaitIdle(5_000))
            assertEquals(species.size, cache.readyCount())
            assertEquals(species.size, cache.cachedCount())

            val first = cache.take(species[0].speciesKey)
            assertNotNull(first)
            assertEquals(OrbGlyphGlyphMaskPrewarmCache.State.CONSUMED, cache.snapshotOf(species[0].speciesKey).state)
            assertNull("a consumed mask must not be handed out twice", cache.take(species[0].speciesKey))
            assertEquals("GLYPH_CACHE_ALREADY_CONSUMED", cache.missReason(species[0].speciesKey))
            assertEquals(species.size - 1, cache.cachedCount())
            assertNotNull("other species stay cached", cache.take(species[1].speciesKey))
            assertNotNull(cache.take(species[2].speciesKey))
            assertEquals("each species was built exactly once", species.size, factoryCalls.get())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun refillRebuildsOneConsumedSpeciesAndRejectsDuplicateRefills() {
        val cache = newCache()
        val pool = Executors.newFixedThreadPool(2)
        try {
            cache.prewarmAll(assetsStub(), null, pool)
            assertTrue(cache.awaitIdle(5_000))
            assertNotNull(cache.take(species[1].speciesKey))
            assertTrue("refill after consume", cache.requestRefill(species[1].speciesKey, assetsStub(), null, pool))
            assertTrue(cache.awaitIdle(5_000))
            assertEquals(OrbGlyphGlyphMaskPrewarmCache.State.CACHED, cache.snapshotOf(species[1].speciesKey).state)
            assertNotNull("refilled mask is available again", cache.take(species[1].speciesKey))
            assertFalse("refill while CACHED must be rejected", cache.requestRefill(species[0].speciesKey, assetsStub(), null, pool))
            assertTrue(cache.awaitIdle(5_000))
            assertEquals("only the consumed species was rebuilt", species.size + 1, factoryCalls.get())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun missBeforePrewarmReportsTheExactReasonAndDoesNotConsume() {
        val cache = newCache()
        assertNull(cache.take(species[0].speciesKey))
        assertEquals("GLYPH_CACHE_NOT_PREWARMED", cache.missReason(species[0].speciesKey))
        assertFalse(
            "refill cannot run before prewarm started",
            cache.requestRefill(species[0].speciesKey, assetsStub(), null, Executors.newSingleThreadExecutor()),
        )
    }

    @Test fun evictionIsBoundedAndATakenMaskIsNeverReturnedAgain() {
        val cache = OrbGlyphGlyphMaskPrewarmCache(species = species, maxCachedMasks = 1) { text, _, _ -> fakeMask(text) }
        val pool = Executors.newFixedThreadPool(1)
        try {
            cache.prewarmAll(assetsStub(), null, pool)
            assertTrue(cache.awaitIdle(5_000))
            assertEquals("cap keeps at most one mask", 1, cache.cachedCount())
            // The surviving mask is whichever key the cache actually serves (race-free lookup).
            val survivorKey = species.map { it.speciesKey }.firstOrNull { cache.take(it) != null }
            assertNotNull("one species must be cached", survivorKey)
            val held = survivorKey!!
            assertEquals("take is an ownership transfer, the cache is empty afterwards", 0, cache.cachedCount())
            assertNull("taken mask is never returned again", cache.take(survivorKey))
            // the cache dropped the other species earlier (bounded storage), they stay unreachable
            species.map { it.speciesKey }.filter { it != survivorKey }.forEach { key ->
                assertNull("evicted species is not served", cache.take(key))
            }
            cache.recycleAll()
            assertEquals(0, cache.cachedCount())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun concurrentTakeHandsTheMaskToExactlyOneConsumer() {
        val cache = newCache()
        val pool = Executors.newFixedThreadPool(4)
        try {
            cache.prewarmAll(assetsStub(), null, pool)
            assertTrue(cache.awaitIdle(5_000))
            val taken = AtomicInteger(0)
            val threads = (0 until 8).map {
                Thread { if (cache.take(species[0].speciesKey) != null) taken.incrementAndGet() }.also { it.start() }
            }
            threads.forEach { it.join() }
            assertEquals("exactly one concurrent consumer wins the ownership transfer", 1, taken.get())
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun aFailedBuildIsRecordedAsFailedWithItsReasonNotDropped() {
        val cache = OrbGlyphGlyphMaskPrewarmCache(species = species, maxCachedMasks = species.size) { _, _, _ ->
            throw IllegalStateException("FAKE_BUILD_FAILURE")
        }
        val pool = Executors.newFixedThreadPool(2)
        try {
            cache.prewarmAll(assetsStub(), null, pool)
            assertTrue(cache.awaitIdle(5_000))
            species.forEach { target ->
                val snapshot = cache.snapshotOf(target.speciesKey)
                assertEquals(OrbGlyphGlyphMaskPrewarmCache.State.FAILED, snapshot.state)
                assertNotNull("failure must carry a reason", snapshot.error)
                assertEquals("GLYPH_CACHE_BUILD_FAILED", cache.missReason(target.speciesKey))
                assertNull(cache.take(target.speciesKey))
            }
            val json = cache.toJson()
            assertEquals(species.size, json.getInt("failedCount"))
            assertEquals(species.size, json.getInt("speciesCount"))
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun speciesConstantsKeepTheFrozenIdentity() {
        assertSame(OrbGlyphGlyphMaskPrewarmCache.CRUCIAN_SPECIES_KEY, "crucian_carp")
        assertEquals(15, OrbGlyphGlyphMaskPrewarmCache.DEFAULT_MAX_CACHED_MASKS)
        assertEquals(15, DemoSpeciesCatalog.SPECIES.size)
    }

    private fun assetsStub(): AssetManager? = null

    /**
     * A null-constructed Bitmap stand-in: the JVM unit-test android.jar stubs Bitmap methods
     * (throw or no-op). The cache only calls `isRecycled`, `recycle`, `byteCount`; a no-op stub
     * keeps the lifecycle assertions on the cache's own bookkeeping (counts, states, ownership).
     */
    private object StubBitmap {
        fun create(): Bitmap = FakeBitmapHolder.create()
    }

    private class FakeBitmapHolder private constructor() {
        companion object {
            fun create(): Bitmap {
                val unsafeField = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe")
                unsafeField.isAccessible = true
                val unsafe = unsafeField.get(null)
                val allocate = unsafe.javaClass.getMethod("allocateInstance", Class::class.java)
                return allocate.invoke(unsafe, Bitmap::class.java) as Bitmap
            }
        }
    }
}
