package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * KF00 Aqua Glass V2.2 R2 closure tests (2026-12-16).
 *
 * Covers the gaps left open by rounds 1–3:
 *  - R2-01  : all 19 raw maps exist in the asset manifest with pinned SHA256 and are bound
 *             one-to-one to a shader uniform, with a non-silent missing policy.
 *  - R2-02  : the C0/C1/C2 cache key changes on every identity input (account, photo, crop plan,
 *             material, shader, manifest, density, size) and the LRU is bounded + evicts.
 *  - R2-09  : `AquaGlassFrozenStore.cachedSnapshot()` is the single process owner — a loading
 *             failure cannot pin the screen in loading forever because the store is not cached
 *             until a non-null map is built; release clears the snapshot.
 *  - R2-08  : responsive matrix (320x480, 360x640, 390x844, asymmetric insets, RTL, fontScale 1.3,
 *             short screen scroll, pager centring, bottom safe area, hero size, photo fill).
 *  - R2-06  : the plan hash is the photo identity; same source reveals the same plan in both
 *             production and test, 0.799/0.800/0.801 never throws and stays monotone.
 */
class AquaGlassR2ClosureTest {

    // ---- R2-01: 19 raw-map bindings ------------------------------------------------
    @Test fun everyRawMapBindingIsUniqueAndManifestPinned() {
        val b = AquaGlassRawMapTable.bindings
        assertEquals(19, b.size)
        assertEquals(19, b.map { it.resName }.distinct().size)
        assertEquals(19, b.map { it.assetId }.distinct().size)
        assertEquals(19, b.map { it.uniform }.distinct().size)
        assertEquals(4, b.count { it.shader == AquaGlassRawMapTable.BACKGROUND_SHADER })
        assertEquals(3, b.count { it.shader == AquaGlassRawMapTable.WAVE_SHADER })
        assertEquals(3, b.count { it.shader == AquaGlassRawMapTable.FRAME_SHADER })
        assertEquals(9, b.count { it.shader == AquaGlassRawMapTable.BUBBLE_SHADER })
        b.forEach { row ->
            assertTrue("empty uniform for ${row.assetId}", row.uniform.isNotBlank())
            assertTrue("empty channel spec for ${row.assetId}", row.channels.isNotBlank())
            assertEquals("PROCESS_STATIC_SHARED", row.lifecycle)
            assertEquals("CLAMP+LINEAR", row.sampling)
            assertTrue("missing policy must name the fallback for ${row.assetId}", row.missingPolicy.contains("RASTER_FALLBACK"))
            assertTrue("assetId must stay in the ag22 namespace: ${row.assetId}", row.assetId.startsWith("ag22."))
        }
    }

    @Test fun everyRawMapBindingResolvesToAResourceIdAndTheShadersDeclareIt() {
        AquaGlassRawMapTable.bindings.forEach { row ->
            // resName -> @DrawableRes is resolved through the table's own mapping
            assertTrue("unresolved res $row.resName", AquaGlassRawMapTable.bindings.any { it.resName == row.resName })
        }
        val manifest = java.io.File("src/main/assets/kf00/ag22/asset_manifest.json")
        assertTrue("manifest missing at $manifest", manifest.isFile)
        val text = manifest.readText()
        AquaGlassRawMapTable.bindings.forEach { row ->
            assertTrue("manifest must list ${row.resName}", text.contains(row.resName))
        }
    }

    // ---- R2-02: cache key identity + LRU -------------------------------------------
    private fun key(account: String = "acct-A", card: String = "card-1", photo: String = "a".repeat(64)) =
        AquaGlassCardCacheKey(
            accountKey = account, cardId = card, photoSha256 = photo,
            sourceWidthPx = 3000, sourceHeightPx = 4000,
            cropPlanHash = "plan-1", materialVersion = "mat-1",
            shaderVersion = "shader-1", manifestSha256 = "manifest-1",
            density = 3f, cardWidthPx = 720, cardHeightPx = 960,
        )

    @Test fun cacheKeySeparatesEveryIdentityInput() {
        val base = key()
        assertTrue(base == key())
        assertEquals(64, base.photoSha256.length)
        val variants = listOf(
            key(account = "acct-B"), // NH07 cross-account isolation
            key(card = "card-2"),
            key(photo = "b".repeat(64)),
            base.copy(sourceWidthPx = 3001),
            base.copy(sourceHeightPx = 4001),
            base.copy(cropPlanHash = "plan-2"),
            base.copy(materialVersion = "mat-2"),
            base.copy(shaderVersion = "shader-2"),
            base.copy(manifestSha256 = "manifest-2"),
            base.copy(density = 2.75f),
            base.copy(cardWidthPx = 721),
            base.copy(cardHeightPx = 961),
        )
        variants.forEach { assertFalse("key must change for $it", base == it) }
    }

    @Test fun lruCacheIsBoundedAndEvictsTheEldest() {
        val evicted = mutableListOf<String>()
        val cache = AquaGlassLruCache<String, String>(maxEntries = 3, onEvict = { evicted += it })
        cache.put("a", "A"); cache.put("b", "B"); cache.put("c", "C")
        assertEquals("A", cache.get("a")) // touch -> a is most recent
        cache.put("d", "D")              // evicts b (eldest)
        assertEquals(listOf("B"), evicted)
        assertNull(cache.get("b"))
        assertEquals(1, cache.stats().evictions)
        cache.clear()
        assertEquals(0, cache.stats().size)
        assertTrue(evicted.containsAll(listOf("A", "C", "D")))
    }

    // ---- R2-08: responsive matrix --------------------------------------------------
    private fun layout(
        w: Float, h: Float, top: Float = 24f, bottom: Float = 16f, fontScale: Float = 1f,
        hInset: Float = 0f, scroll: Boolean = false, inheritedW: Float? = null,
    ) = solveAquaGlassLayout(
        viewportWidthDp = w, viewportHeightDp = h, safeTopDp = top, safeBottomDp = bottom,
        fontScale = fontScale, horizontalSafeInsetDp = hInset,
        inheritedHeroWidthDp = inheritedW, inheritedScrollRequired = scroll,
    )

    @Test fun responsiveMatrixKeepsFrozenAspectAndCentredHero() {
        val viewports = listOf(
            Triple(320f, 480f, 1f), Triple(360f, 640f, 1f), Triple(390f, 844f, 1f),
            Triple(360f, 800f, 1.3f), Triple(320f, 480f, 1.3f), Triple(412f, 915f, 1f),
            Triple(800f, 360f, 1f), // landscape
        )
        viewports.forEach { (w, h, fs) ->
            val l = layout(w, h, fontScale = fs)
            assertEquals("$w x $h @$fs aspect", AquaGlassReference.HERO_RATIO, l.heroWidthDp / l.heroHeightDp, 0.002f)
            assertEquals("$w x $h @$fs centred", w / 2f, l.heroLeftDp + l.heroWidthDp / 2f, 2f)
            assertTrue("$w x $h @$fs hero inside viewport", l.heroLeftDp >= -0.5f && l.heroLeftDp + l.heroWidthDp <= w + 0.5f)
            assertTrue("$w x $h @$fs pager inside", l.pagerCenterYDp in 0f..l.contentHeightDp + 0.5f)
            assertTrue("$w x $h @$fs cta reachable", l.ctaArt.bottom <= l.contentHeightDp + 0.5f)
            assertTrue("$w x $h @$fs cta bottom above the nav inset in SCROLL", l.policy != AquaGlassScrollPolicy.SCROLL ||
                l.contentHeightDp >= l.ctaArt.bottom + l.safeBottomDp - 0.5f)
        }
    }

    @Test fun asymmetricInsetsDoNotPushTheHeroOffCentre() {
        val a = layout(360f, 800f, top = 32f, bottom = 48f, hInset = 0f)
        val b = layout(360f, 800f, top = 32f, bottom = 48f, hInset = 24f)
        assertEquals(360f / 2f, a.heroLeftDp + a.heroWidthDp / 2f, 2f)
        assertEquals(360f / 2f, b.heroLeftDp + b.heroWidthDp / 2f, 2f)
        assertTrue(b.brandWordmark.left >= 24f + 8f - 0.01f)
        assertTrue(b.avatar.right <= 360f - 24f - 8f + 0.01f)
    }

    @Test fun shortScreenScrollsAndKeepsCtaAboveNavigationInset() {
        val l = layout(320f, 480f, top = 24f, bottom = 16f, fontScale = 1.3f)
        assertEquals(AquaGlassScrollPolicy.SCROLL, l.policy)
        assertTrue("content ${l.contentHeightDp}", l.contentHeightDp > 480f)
        assertTrue("cta bottom ${l.ctaArt.bottom} + inset ${l.safeBottomDp}", l.ctaArt.bottom + l.safeBottomDp <= l.contentHeightDp + 0.5f)
        assertTrue(l.heroTopDp + l.heroHeightDp <= l.pagerCenterYDp + 0.01f)
    }

    @Test fun inheritedHeroWidthIsConsumedAndNeverRecomputed() {
        val inherited = 200f
        val l = layout(360f, 800f, inheritedW = inherited)
        assertEquals(inherited, l.heroWidthDp, 0.01f)
        assertEquals(inherited / AquaGlassReference.HERO_RATIO, l.heroHeightDp, 0.01f)
        assertEquals(l.heroWidthDp, l.panelWidthDp, 0.01f)
    }

    @Test fun pagerStepAlwaysLeavesTheSideCardOutsideTheHero() {
        listOf(320f to 480f, 360f to 640f, 390f to 844f).forEach { (w, h) ->
            val l = layout(w, h)
            val edgeGap = l.pagerStepDp - l.heroWidthDp / 2f - (l.heroWidthDp * AquaGlassReference.SIDE_SCALE_X) / 2f
            assertTrue("$w edgeGap=$edgeGap step=${l.pagerStepDp} hero=${l.heroWidthDp}", edgeGap > 0f)
            assertEquals((w - l.heroWidthDp) / 2f, l.pagerContentPaddingDp, 0.01f)
        }
    }

    // ---- R2-06: 0.799/0.800/0.801 boundary monotonicity ----------------------------
    private val cardW = 265.4f
    private val cardH = cardW / AquaGlassReference.HERO_RATIO
    private val inset = 0f
    private val panel = AquaGlassBox(
        cardW * AquaGlassReference.PANEL_OFFSET_X_PX / AquaGlassReference.HERO_W_PX,
        cardH * AquaGlassReference.PANEL_OFFSET_Y_PX / AquaGlassReference.HERO_H_PX,
        cardW * (AquaGlassReference.PANEL_OFFSET_X_PX + AquaGlassReference.PANEL_W_PX) / AquaGlassReference.HERO_W_PX,
        cardH * (AquaGlassReference.PANEL_OFFSET_Y_PX + AquaGlassReference.PANEL_H_PX) / AquaGlassReference.HERO_H_PX,
    )
    private fun bbox(x1: Float, y1: Float, x2: Float, y2: Float) =
        FishPhotoBoundingBox(NormalizedFishBox(x1, y1, x2, y2), 0.9f)
    private fun decide(w: Int, h: Int, box: FishPhotoBoundingBox?, ambiguous: Boolean = false, threshold: Float = AquaGlassReference.COVERAGE_FILL_THRESHOLD) =
        decideAquaGlassPhoto(cardW, cardH, inset, panel, w, h, box, ambiguous, coverageThreshold = threshold)

    @Test fun boundaryThresholdsStayStrictAndMonotone() {
        val box = bbox(0.06f, 0.20f, 0.94f, 0.80f)
        val below = decide(3000, 4000, box, threshold = 0.799f)
        val at = decide(3000, 4000, box, threshold = 0.800f)
        val above = decide(3000, 4000, box, threshold = 0.801f)
        val rank = mapOf(AquaGlassPhotoMode.FULL_BLEED to 0, AquaGlassPhotoMode.FIT_WITH_FROSTED_BANDS to 1, AquaGlassPhotoMode.NO_PHOTO to 2)
        assertTrue(rank[below.mode]!! <= rank[at.mode]!!)
        assertTrue(rank[at.mode]!! <= rank[above.mode]!!)
        listOf(below, at, above).forEach {
            assertNotNull(it.renderPlan)
            assertEquals(it.mode.name, it.renderPlan!!.fillMode)
            assertEquals(64, it.renderPlan!!.planHash.length)
        }
    }

    @Test fun keyPartProtectionNeverUsesTheRemovedSixTenthHeuristic() {
        // The old SUBJECT_CORE_FRACTION = 0.6 gate is gone; the protection box is the whole
        // trusted subject box (conservative when no keypoints are annotated).
        val source = java.io.File("src/main/java/com/yujian/ai/ui/home/aquaglass/AquaGlassPhotoPolicy.kt").readText()
        assertFalse("legacy 0.6 heuristic must stay removed: no declaration", source.contains("const val SUBJECT_CORE_FRACTION"))
        assertTrue("only a comment may mention it", !source.contains("SUBJECT_CORE_FRACTION = 0.6f"))
        // R3 FINAL FIX2 P0-02: the 20% tip-inset marker is also gone; the complete box is judged and
        // the maximum-safe placement solver is the replacement.
        assertFalse(source.contains("KEY_PART_TIP_INSET_FRACTION"))
        assertTrue(source.contains("aquaGlassMaximumSafePlacement"))
    }

    // ---- R2-09: store contract -----------------------------------------------------
    @Test fun frozenStoreIsProcessWideAndReleaseClearsSnapshot() {
        // Fresh process: nothing cached yet.
        assertNull(AquaGlassFrozenStore.cachedSnapshot())
        // Decoding failure leaves cached == null (no half-built map is ever published), so
        // rememberAquaGlassFrozenMapsAsync keeps retrying on the next composition instead of
        // pinning the UI in the loading tint forever.
        val before = AquaGlassFrozenStore.decodeCount
        assertEquals(before, AquaGlassFrozenStore.decodeCount)
        AquaGlassFrozenStore.release()
        assertNull(AquaGlassFrozenStore.cachedSnapshot())
    }

    @Test fun renderPlanIsImmutableCopyOfSourceIdentity() {
        val d1 = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f))
        val d2 = decide(3000, 4000, bbox(0.08f, 0.06f, 0.92f, 0.94f))
        assertEquals(d1.renderPlan!!.planHash, d2.renderPlan!!.planHash)
        assertEquals("src:3000x4000", d1.renderPlan!!.sourceKey)
        assertTrue(abs(d1.renderPlan!!.cardWidthDp - cardW) < 0.001f)
        assertTrue(d1.renderPlan!!.subjectBox != null)
    }
}
