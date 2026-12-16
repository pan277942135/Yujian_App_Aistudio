package com.yujian.ai.ui.home.aquaglass

import com.yujian.ai.catches.CatchStatistics
import com.yujian.ai.catches.RemoteCatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Achievement album selection contract (Data.md).
 *
 * Titles must follow the evidence level: only a proven full history may say "我的最大鱼获"; a capped
 * or lagging snapshot must state its scope and flag the history block.
 */
class HomeAchievementSelectorTest {

    private fun catch(
        id: String,
        weightKg: Float? = null,
        lengthCm: Float? = null,
        species: String = "鳜鱼",
        capturedAt: String = "2026-12-10T10:00:00+08:00",
        location: String? = "苏州",
    ) = RemoteCatch(
        id = id,
        imageUrl = "https://example.test/$id.jpg",
        speciesId = species,
        speciesName = species,
        confidence = 0.93f,
        modelVersion = "v3",
        capturedAt = capturedAt,
        createdAt = capturedAt,
        lengthCm = lengthCm,
        weightKg = weightKg,
        location = location,
    )

    @Test
    fun `full history picks heaviest longest species best and latest`() {
        val catches = listOf(
            catch("a", weightKg = 1.2f, lengthCm = 30f),
            catch("b", weightKg = 3.86f, lengthCm = 52f, species = "草鱼"),
            catch("c", weightKg = 0.8f, lengthCm = 61f, species = "鳜鱼"),
            catch("d", weightKg = 2.1f, lengthCm = 41f, species = "草鱼"),
        )
        val selection = selectHomeAchievements(catches, AchievementCoverage.FULL_VERIFIED)
        assertFalse(selection.historyBlocked)
        assertTrue(selection.items.size in 1..8)
        val heaviest = selection.items.first { it.primaryKind == AchievementKind.HEAVIEST }
        assertEquals("b", heaviest.recordId)
        assertEquals("我的最大鱼获", heaviest.title)
        assertEquals(3.86, heaviest.primaryMetric!!, 0.001)
        assertEquals("kg", heaviest.unit)
        val longest = selection.items.first { it.primaryKind == AchievementKind.LONGEST }
        assertEquals("c", longest.recordId)
        assertEquals("我的最长鱼获", longest.title)
        // every card keeps its own record id so navigation opens the right detail
        assertTrue(selection.items.all { it.recordId.isNotBlank() })
        assertEquals(selection.items.size, selection.items.map { it.recordId }.distinct().size)
    }

    @Test
    fun `one fish with several achievements becomes a single card`() {
        val catches = listOf(catch("solo", weightKg = 4.2f, lengthCm = 68f))
        val selection = selectHomeAchievements(catches, AchievementCoverage.FULL_VERIFIED)
        assertEquals(1, selection.items.size)
        val item = selection.items.single()
        assertEquals("solo", item.recordId)
        assertTrue(item.kinds.contains(AchievementKind.HEAVIEST))
        assertTrue(item.kinds.contains(AchievementKind.LONGEST))
    }

    @Test
    fun `partial history never claims all-history titles`() {
        val catches = (1..100).map { catch("c$it", weightKg = 0.5f + it / 100f) }
        val selection = selectHomeAchievements(
            catches = catches,
            coverage = AchievementCoverage.PARTIAL,
            statistics = CatchStatistics(totalCatches = 240, speciesCount = 12, recordDays = 40),
        )
        assertTrue(selection.historyBlocked)
        assertTrue(selection.reason.startsWith("ACHIEVEMENT_HISTORY_BLOCKED"))
        assertTrue(selection.items.none { it.title == "我的最大鱼获" })
        assertTrue(selection.items.first { it.primaryKind == AchievementKind.RECENT_PICK }.title.contains("前 100 条"))
        // caps at the frozen 8 card budget
        assertTrue(selection.items.size <= 8)
    }

    @Test
    fun `capped fetch limit is partial even when totals look consistent`() {
        val coverage = resolveAchievementCoverage(
            isLoggedIn = true,
            isResolving = false,
            recentCount = 100,
            statistics = CatchStatistics(totalCatches = 100, speciesCount = 4, recordDays = 7),
        )
        assertEquals(AchievementCoverage.PARTIAL, coverage)
    }

    @Test
    fun `guest local archive counts as a complete snapshot`() {
        assertEquals(
            AchievementCoverage.FULL_VERIFIED,
            resolveAchievementCoverage(false, false, 4, CatchStatistics()),
        )
        assertEquals(
            AchievementCoverage.UNKNOWN,
            resolveAchievementCoverage(true, true, 4, CatchStatistics()),
        )
        assertEquals(
            AchievementCoverage.UNKNOWN,
            resolveAchievementCoverage(true, false, 0, CatchStatistics()),
        )
        assertEquals(
            AchievementCoverage.FULL_VERIFIED,
            resolveAchievementCoverage(true, false, 6, CatchStatistics(totalCatches = 6, speciesCount = 3, recordDays = 4)),
        )
    }

    @Test
    fun `invalid measurements are ignored instead of becoming zero`() {
        val catches = listOf(
            catch("nan", weightKg = Float.NaN, lengthCm = Float.POSITIVE_INFINITY),
            catch("zero", weightKg = 0f, lengthCm = 0f),
            catch("real", weightKg = 1.5f, lengthCm = 40f),
        )
        val selection = selectHomeAchievements(catches, AchievementCoverage.FULL_VERIFIED)
        val heaviest = selection.items.first { it.primaryKind == AchievementKind.HEAVIEST }
        assertEquals("real", heaviest.recordId)
        assertTrue(selection.items.all { (it.primaryMetric ?: 1.0) > 0.0 })
    }

    @Test
    fun `empty album is reported, never faked`() {
        val selection = selectHomeAchievements(emptyList(), AchievementCoverage.UNKNOWN)
        assertTrue(selection.isEmpty)
        assertTrue(selection.historyBlocked)
        assertEquals("NO_RECORDS", selection.reason)
    }

    @Test
    fun `ties break on newer timestamp then id`() {
        val catches = listOf(
            catch("b", weightKg = 2.0f, capturedAt = "2026-12-01T10:00:00+08:00"),
            catch("a", weightKg = 2.0f, capturedAt = "2026-12-05T10:00:00+08:00"),
            catch("c", weightKg = 2.0f, capturedAt = "2026-12-05T10:00:00+08:00"),
        )
        val selection = selectHomeAchievements(catches, AchievementCoverage.FULL_VERIFIED)
        assertEquals("a", selection.items.first { it.primaryKind == AchievementKind.HEAVIEST }.recordId)
    }

    @Test
    fun `missing location and date are omitted not invented`() {
        val item = selectHomeAchievements(
            listOf(catch("x", weightKg = 1f, capturedAt = "", location = "  ")),
            AchievementCoverage.FULL_VERIFIED,
        ).items.first()
        assertEquals(null, item.metadataLine)
        assertEquals(null, item.timestampMillis)
    }
}