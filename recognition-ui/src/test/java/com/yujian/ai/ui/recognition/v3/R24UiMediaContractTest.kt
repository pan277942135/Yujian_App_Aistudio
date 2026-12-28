package com.yujian.ai.ui.recognition.v3

import androidx.compose.ui.geometry.Rect
import com.yujian.ai.knowledge.FishGuideItem
import com.yujian.ai.ui.imagery.PhotoExifOrientation
import com.yujian.ai.ui.recognition.result.RecognitionSpeciesSearch
import com.yujian.ai.ui.recognition.result.SingleflightThumbnailCoordinator
import com.yujian.ai.ui.recognition.result.SpeciesSelectorSectionKind
import com.yujian.ai.ui.recognition.result.SpeciesThumbnailLoader
import com.yujian.ai.ui.recognition.result.SpeciesThumbnailRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * R24 UI / Media verification suite covering:
 * - Track 3 (§04): 9-scenario max-safe photo framing & dynamic Hero height solver matrix.
 * - Track 1 (§02): Result & Detail unified info layout policy & source visibility rules.
 * - Track 2 (§03): Species selector strict speciesId dedupe, ordering, relevance search,
 *   and singleflight/downsampled thumbnail loader behavior.
 */
class R24UiMediaContractTest {

    @Test
    fun maxSafeFraming_nineScenarioMatrix_preservesSubjectAndMaximizesClearWidth() {
        data class Case(
            val name: String,
            val request: MaxSafeFramingRequest,
            val expectFullWidth: Boolean,
        )

        val cases = listOf(
            Case(
                name = "landscape_16_9",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1920, photoHeightPx = 1080,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.10f, 0.20f, 0.90f, 0.80f),
                    protectedSource = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectFullWidth = true,
            ),
            Case(
                name = "portrait_3_4_mandarin",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1080, photoHeightPx = 1440,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.12f, 0.12f, 0.88f, 0.88f),
                    protectedSource = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectFullWidth = true,
            ),
            Case(
                name = "tall_9_16_black_carp",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1080, photoHeightPx = 1920,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.18f, 0.08f, 0.82f, 0.86f),
                    protectedSource = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectFullWidth = true,
            ),
            Case(
                name = "square_1_1",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1000, photoHeightPx = 1000,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.15f, 0.22f, 0.85f, 0.78f),
                    protectedSource = ProtectedEnvelopeSource.TRUSTED_BBOX,
                ),
                expectFullWidth = true,
            ),
            Case(
                name = "edge_touching_fish",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1080, photoHeightPx = 1440,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.02f, 0.01f, 0.98f, 0.99f),
                    protectedSource = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectFullWidth = true,
            ),
            Case(
                name = "person_holding_fish_horizontal",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1200, photoHeightPx = 1600,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.10f, 0.48f, 0.92f, 0.78f),
                    protectedSource = ProtectedEnvelopeSource.TRUSTED_BBOX,
                ),
                expectFullWidth = true,
            ),
            Case(
                name = "missing_or_invalid_mask_conservative_full",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1080, photoHeightPx = 1920,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(-0.1f, 0.2f, 1.2f, 0.8f),
                    protectedSource = ProtectedEnvelopeSource.UNCERTAIN,
                ),
                expectFullWidth = false,
            ),
            Case(
                name = "exif_rotate_90_raw_bounds",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 1600, photoHeightPx = 1200,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.15f, 0.20f, 0.85f, 0.75f),
                    protectedSource = ProtectedEnvelopeSource.TRUSTED_BBOX,
                    exifOrientation = PhotoExifOrientation.ROTATE_90,
                    boundsInRawExifSpace = true,
                ),
                expectFullWidth = true,
            ),
            Case(
                name = "extreme_aspect_1_4_panorama",
                request = MaxSafeFramingRequest(
                    photoWidthPx = 400, photoHeightPx = 1600,
                    viewportWidthPx = 420f, viewportHeightPx = 935f,
                    protectedBoundsNorm = Rect(0.10f, 0.02f, 0.90f, 0.98f),
                    protectedSource = ProtectedEnvelopeSource.REAL_MASK,
                ),
                expectFullWidth = false,
            ),
        )

        for (case in cases) {
            val result = FishResultFramingPlanner.solveMaxSafe(case.request)
            assertTrue("${case.name}: subject must be preserved", result.subjectPreserved)
            assertTrue("${case.name}: heroHeightPx must stay within viewport", result.heroHeightPx in 1f..case.request.viewportHeightPx * 0.73f)
            if (case.expectFullWidth) {
                assertEquals("${case.name}: expected 100% clear width", 1f, result.clearWidthFraction, 0.001f)
                assertEquals("${case.name}: no left fusion band", 0f, result.fusionPaddingLeftPx, 0.01f)
                assertEquals("${case.name}: no right fusion band", 0f, result.fusionPaddingRightPx, 0.01f)
                assertNotNull("${case.name}: cropRectPx must exist for full-width fill", result.cropRectPx)
            } else {
                assertNull("${case.name}: extreme/uncertain fallback must not invent crop", result.cropRectPx)
                assertTrue("${case.name}: fusion mode expected", result.mode == MaxSafeFramingMode.SAFE_HEIGHT_WITH_FUSION)
                assertTrue("${case.name}: clear width fraction must be positive", result.clearWidthFraction > 0.25f)
            }
            println(
                "R24_MATRIX case=${case.name} photo=${case.request.photoWidthPx}x${case.request.photoHeightPx} " +
                    "hero=${"%.1f".format(result.heroWidthPx)}x${"%.1f".format(result.heroHeightPx)} " +
                    "mode=${result.mode} clearWidth=${"%.1f".format(result.clearWidthFraction * 100)}% " +
                    "padL=${"%.1f".format(result.fusionPaddingLeftPx)} padR=${"%.1f".format(result.fusionPaddingRightPx)} " +
                    "preserved=${result.subjectPreserved} reason=${result.reason}",
            )
        }
    }

    @Test
    fun resultAndDetailInfoPolicy_enforcesUnifiedCopyAndSourceRules() {
        assertEquals("填写地点", ResultSurfaceInfoPolicy.locationDisplay(""))
        assertEquals("填写地点", ResultSurfaceInfoPolicy.locationDisplay("   "))
        assertEquals("千岛湖 · 淳安", ResultSurfaceInfoPolicy.locationDisplay("  千岛湖 · 淳安  "))
        assertFalse(ResultSurfaceInfoPolicy.showsResultTimeField(fromGallery = false))
        assertTrue(ResultSurfaceInfoPolicy.showsResultTimeField(fromGallery = true))
        assertEquals("钓获时间", ResultSurfaceInfoPolicy.resultTimeLabel())
        assertFalse(ResultSurfaceInfoPolicy.resultTimeLabel().contains("可改"))
    }

    @Test
    fun dynamicHeroHeight_staysBoundedOnShortAndLandscapeScreens() {
        val shortPhone = FishResultFramingPlanner.resolveHeroHeightDp(360f, 640f, 1.8f)
        val tabletLandscape = FishResultFramingPlanner.resolveHeroHeightDp(600f, 720f, 1.8f)
        assertTrue("Short screen hero ($shortPhone) must leave room for form", shortPhone <= 640f * 0.72f + 0.5f)
        assertTrue("Tablet landscape hero ($tabletLandscape) must leave room for form", tabletLandscape <= 720f * 0.72f + 0.5f)
    }

    @Test
    fun speciesSelector_dedupesStrictlyBySpeciesIdAndFollowsDefaultOrder() {
        val catalog = listOf(
            FishGuideItem("grass_carp", "草鱼", pinyin = "cao yu"),
            FishGuideItem("grass_carp", "草鱼重复ID", pinyin = "cao yu"),
            FishGuideItem("grass_carp_alt", "草鱼", pinyin = "cao yu"),
            FishGuideItem("crucian_carp", "鲫鱼", pinyin = "ji yu"),
            FishGuideItem("common_carp", "鲤鱼", pinyin = "li yu"),
            FishGuideItem("black_carp", "青鱼", pinyin = "qing yu"),
            FishGuideItem("mandarin_fish", "鳜鱼", pinyin = "gui yu"),
        )
        val sections = RecognitionSpeciesSearch.buildDefaultSections(
            species = catalog,
            selectedSpeciesId = "black_carp",
            recentIds = listOf("black_carp", "crucian_carp"),
            commonIds = listOf("grass_carp", "crucian_carp", "common_carp"),
        )
        assertEquals(SpeciesSelectorSectionKind.PINNED_SELECTED, sections[0].kind)
        assertEquals("已选择", sections[0].title)
        assertEquals(listOf("black_carp"), sections[0].items.map { it.id })

        assertEquals(SpeciesSelectorSectionKind.RECENT, sections[1].kind)
        assertEquals(listOf("crucian_carp"), sections[1].items.map { it.id })

        assertEquals(SpeciesSelectorSectionKind.COMMON, sections[2].kind)
        assertEquals(listOf("grass_carp", "common_carp"), sections[2].items.map { it.id })

        val allPlacedIds = sections.flatMap { it.items }.map { it.id }
        assertEquals("Every speciesId must appear at most once", allPlacedIds.distinct().size, allPlacedIds.size)
        assertTrue("Distinct speciesId with same Chinese name must be preserved", "grass_carp_alt" in allPlacedIds)
    }

    @Test
    fun speciesSearch_relevanceRanksExactAndAliasAheadOfSubstringAndHandlesWhitespaceCase() {
        val exact = FishGuideItem("black_carp", "青鱼", aliases = listOf("乌青"), pinyin = "qing yu")
        val prefix = FishGuideItem("silver_black", "青鳞鱼", pinyin = "qing lin yu")
        val aliasMatch = FishGuideItem("grass_carp", "草鱼", aliases = listOf("草青", "鲩鱼"), pinyin = "cao yu")
        val catalog = listOf(aliasMatch, prefix, exact)

        val cnResults = RecognitionSpeciesSearch.search(catalog, " 青鱼 ")
        assertEquals("black_carp", cnResults.first().id)

        val aliasResults = RecognitionSpeciesSearch.search(catalog, " 草青 ")
        assertEquals(listOf("grass_carp"), aliasResults.map { it.id })

        val pinyinResults = RecognitionSpeciesSearch.search(catalog, "CAO YU")
        assertEquals(listOf("grass_carp"), pinyinResults.map { it.id })

        val initialResults = RecognitionSpeciesSearch.search(catalog, " Q Y ")
        assertEquals("black_carp", initialResults.first().id)
    }

    @Test
    fun thumbnailCoordinator_deduplicatesConcurrentRequestsCachesHitsAndHandlesFailureAndCancel() = runBlocking {
        val coordinator = SingleflightThumbnailCoordinator<String>(maxEntries = 4)
        val calls = AtomicInteger(0)
        val gate = CompletableDeferred<Unit>()

        val jobs = (1..4).map {
            async {
                coordinator.load("grass_carp|v1") {
                    calls.incrementAndGet()
                    gate.await()
                    "thumb_bytes"
                }
            }
        }
        delay(20L)
        gate.complete(Unit)
        val results = jobs.awaitAll()
        assertEquals(1, calls.get())
        assertEquals(List(4) { "thumb_bytes" }, results)

        // Cached hit skips fetcher
        val hit = coordinator.load("grass_carp|v1") { error("should hit cache") }
        assertEquals("thumb_bytes", hit)

        // Failure returns null without caching failed entry
        val failAttempts = AtomicInteger(0)
        assertNull(coordinator.load("broken|v1") { failAttempts.incrementAndGet(); throw RuntimeException("net") })
        assertEquals("recovered", coordinator.load("broken|v1") { failAttempts.incrementAndGet(); "recovered" })
        assertEquals(2, failAttempts.get())

        // Cancellation cleans in-flight slot
        val cancelGate = CompletableDeferred<Unit>()
        val cancelJob = async {
            coordinator.load("cancel|v1") {
                cancelGate.await()
                "late"
            }
        }
        delay(20L)
        cancelJob.cancel(CancellationException("offscreen"))
        runCatching { cancelJob.await() }
        assertEquals("fresh", coordinator.load("cancel|v1") { "fresh" })

        // Downsample and cache key sanity (2048/8=256 >= 168, 1536/8=192 >= 120)
        assertEquals(8, SpeciesThumbnailLoader.computeInSampleSize(2048, 1536, 168, 120))
        assertEquals(1, SpeciesThumbnailLoader.computeInSampleSize(160, 120, 168, 120))
        assertNull(SpeciesThumbnailRequest("grass_carp", "  ", "v1").cacheKey)
        assertTrue(SpeciesThumbnailRequest("grass_carp", "https://example.com/a.jpg", "v2").cacheKey!!.contains("grass_carp|v2"))
    }
}
