package com.yujian.ai.ui.mycatches

import androidx.compose.ui.unit.dp
import com.yujian.ai.ai.NormalizedFishBox
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.imagery.FishPhotoBoundingBox
import com.yujian.ai.ui.imagery.FishPhotoCropPlanner
import com.yujian.ai.ui.imagery.FishPhotoDisplayMode
import com.yujian.ai.ui.recorddate.buildRecordDayMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MyCatchesR3Test {
    @Test
    fun railMetricsMatchStandardAndCompactTokens() {
        val standard = resolveMyCatchesRailMetrics(containerWidthDp = 390f, fontScale = 1f)
        assertFalse(standard.isCompact)
        assertEquals(68.dp, standard.railCenterX)
        assertEquals(79.dp, standard.cardStartX)
        assertEquals(12.dp, standard.cardEndInset)
        assertEquals(104.dp, standard.photoWidth)
        assertEquals(82.dp, standard.photoHeight)
        assertEquals(18f, standard.nameFontSizeSp, 0.001f)
        assertEquals(15f, standard.measureFontSizeSp, 0.001f)
        assertEquals(13f, standard.unitFontSizeSp, 0.001f)

        val compact = resolveMyCatchesRailMetrics(containerWidthDp = 340f, fontScale = 1f)
        assertTrue(compact.isCompact)
        assertEquals(48.dp, compact.railCenterX)
        assertEquals(58.dp, compact.cardStartX)
        assertEquals(10.dp, compact.cardEndInset)
        assertEquals(78.dp, compact.photoWidth)
        assertEquals(64.dp, compact.photoHeight)
        assertEquals(16f, compact.nameFontSizeSp, 0.001f)
        assertEquals(14f, compact.measureFontSizeSp, 0.001f)

        val largeFont = resolveMyCatchesRailMetrics(containerWidthDp = 390f, fontScale = 1.3f)
        assertTrue(largeFont.railCenterX > standard.railCenterX)
        assertTrue(largeFont.cardStartX > standard.cardStartX)
    }

    @Test
    fun dayRailDateHidesFakeWeekdayAndNeverEmitsEnglishMonth() {
        val valid = MyCatchesDayGroup(
            key = "2026-12-16",
            label = "12月16日",
            summary = "1条鱼获 · 1种鱼",
            catches = listOf(catchRecord("c1", iso = "2026-12-16T10:30:00+08:00")),
        )
        val validDisplay = resolveDayRailDate(valid)
        assertEquals("16", validDisplay.dayText)
        assertNotNull(validDisplay.weekdayText)
        assertFalse(validDisplay.accessibilityLabel.contains("DEC"))
        assertTrue(validDisplay.accessibilityLabel.contains("2026年12月16日"))

        val unknown = MyCatchesDayGroup(
            key = "unknown",
            label = "日期未知",
            summary = "1条鱼获 · 1种鱼",
            catches = listOf(catchRecord("c2", iso = "bad-date")),
        )
        val unknownDisplay = resolveDayRailDate(unknown)
        assertEquals("—", unknownDisplay.dayText)
        assertNull(unknownDisplay.weekdayText)
        assertEquals("日期未知", unknownDisplay.accessibilityLabel)
    }

    @Test
    fun secondaryLinesFollowPriorityAndNeverDuplicateSharedDayLocation() {
        val both = catchRecord("1", length = 62f, weight = 3.8f, location = "千岛湖")
            .toFishRecordPresentation(null)
        val withSharedLoc = resolveArchiveCardSecondaryLines(both, sharedDayLocation = "千岛湖", timeFallback = "10:30")
        assertEquals("62 cm · 3.8 kg", withSharedLoc.measurement)
        assertNull(withSharedLoc.location)
        assertNull(withSharedLoc.timeFallback)

        val withUniqueLoc = resolveArchiveCardSecondaryLines(both, sharedDayLocation = null, timeFallback = "10:30")
        assertEquals("62 cm · 3.8 kg", withUniqueLoc.measurement)
        assertEquals("千岛湖", withUniqueLoc.location)

        val onlyLength = catchRecord("2", length = 62f, weight = 0f, location = "千岛湖")
            .toFishRecordPresentation(null)
        assertEquals("62 cm", onlyLength.measurementLabel)

        val onlyWeight = catchRecord("3", length = Float.NaN, weight = 3.8f)
            .toFishRecordPresentation(null)
        assertEquals("3.8 kg", onlyWeight.measurementLabel)

        val noMeasureWithUniqueLoc = catchRecord("4", location = "太湖").toFishRecordPresentation(null)
        val locFallback = resolveArchiveCardSecondaryLines(noMeasureWithUniqueLoc, sharedDayLocation = "千岛湖", timeFallback = "10:30")
        assertNull(locFallback.measurement)
        assertEquals("太湖", locFallback.location)
        assertNull(locFallback.timeFallback)

        val noMeasureSharedLoc = catchRecord("5", location = "千岛湖").toFishRecordPresentation(null)
        val timeFallback = resolveArchiveCardSecondaryLines(noMeasureSharedLoc, sharedDayLocation = "千岛湖", timeFallback = "10:30")
        assertNull(timeFallback.measurement)
        assertNull(timeFallback.location)
        assertEquals("10:30", timeFallback.timeFallback)
    }

    @Test
    fun monthGroupingSortsYearsDescendingAndSeparatesUnknownLast() {
        val catches = listOf(
            catchRecord("a", iso = "2024-05-01T10:00:00+08:00"),
            catchRecord("b", iso = "2026-12-01T10:00:00+08:00"),
            catchRecord("c", iso = "2026-01-01T10:00:00+08:00"),
            catchRecord("d", iso = "invalid"),
        )
        val groups = groupCatchesByMonthAndDay(catches)
        val sections = groupMonthsByYearDescending(groups)

        assertEquals(listOf("2026年", "2024年", null), sections.map { it.yearLabel })
        assertEquals(listOf("2026-12", "2026-01"), sections[0].months.map { it.key })
        assertEquals(listOf("unknown"), sections[2].months.map { it.key })
    }

    @Test
    fun monthJumpExpandsVisibleCountAndResolvesExactHeaderIndex() {
        val catches = listOf(
            catchRecord("m1", iso = "2026-12-10T10:00:00+08:00"),
            catchRecord("m1b", iso = "2026-12-09T10:00:00+08:00"),
            catchRecord("m2", iso = "2026-11-10T10:00:00+08:00"),
            catchRecord("m3", iso = "2026-10-10T10:00:00+08:00"),
            catchRecord("m4", iso = "2026-09-10T10:00:00+08:00"),
            catchRecord("m5", iso = "2026-08-10T10:00:00+08:00"),
        )
        val allMonths = groupCatchesByMonthAndDay(catches)
        val required = resolveRequiredVisibleMonthCount(allMonths, currentVisibleCount = 3, targetMonthKey = "2026-08")
        assertEquals(5, required)

        val visible = allMonths.take(required!!)
        // Leading item (e.g. filter-panel) = 1
        // m1: header + 2 days (indices 1,2,3)
        // m2: header + 1 day (4,5)
        // m3: header + 1 day (6,7)
        // m4: header + 1 day (8,9)
        // m5: header (10)
        assertEquals(10, resolveScrollIndexForMonthKey(leadingItemCount = 1, visibleMonthGroups = visible, targetMonthKey = "2026-08"))

        val orderedKeys = buildArchiveListItemKeys(listOf("filter-panel"), visible)
        assertEquals(10, resolveRestoreScrollIndex(orderedKeys, savedKey = "month-2026-08", fallbackIndex = 0))
        assertEquals(orderedKeys.lastIndex, resolveRestoreScrollIndex(orderedKeys, savedKey = "deleted-key", fallbackIndex = 999))
    }

    @Test
    fun fullDatasetGrowthMarksPreventSubsetFromReMintingFirstSpecies() {
        val full = listOf(
            catchRecord("earliest", speciesId = "bass", speciesName = "鲈鱼", iso = "2026-01-01T10:00:00+08:00"),
            catchRecord("later", speciesId = "bass", speciesName = "鲈鱼", iso = "2026-12-16T10:00:00+08:00"),
        )
        val fullMarks = GrowthMarkResolver.resolve(full)
        val subsetMarks = GrowthMarkResolver.resolve(listOf(full[1]))

        assertNull(fullMarks["later"].orEmpty().firstOrNull { it.type == GrowthMarkType.FirstSpecies })
        // Proves why day detail must resolve against full dataset, not subset:
        assertNotNull(subsetMarks["later"].orEmpty().firstOrNull { it.type == GrowthMarkType.FirstSpecies })
    }

    @Test
    fun scopedCalendarSelectsWithinScopeAndNeverLeaksOutside() {
        val scopedRecords = listOf(
            catchRecord("s1", iso = "2026-09-12T08:00:00+08:00"),
            catchRecord("s2", iso = "2026-08-03T08:00:00+08:00"),
        )
        val dayMap = buildRecordDayMap(scopedRecords)

        val anchorHit = resolveScopedCalendarInitialDay(
            dayMap,
            MyCatchesCalendarScope(2026, 9, setOf("s1", "s2"), isFiltered = true, anchorDayKey = "2026-08-03"),
        )
        assertEquals(Triple(2026, 8, 3), anchorHit)

        val monthFallback = resolveScopedCalendarInitialDay(
            dayMap,
            MyCatchesCalendarScope(2026, 9, setOf("s1", "s2"), isFiltered = true, anchorDayKey = "2026-09-99"),
        )
        assertEquals(Triple(2026, 9, 12), monthFallback)

        val nearestFallback = resolveScopedCalendarInitialDay(
            dayMap,
            MyCatchesCalendarScope(2026, 12, setOf("s1", "s2"), isFiltered = true, anchorDayKey = null),
        )
        assertEquals(Triple(2026, 9, 12), nearestFallback)

        val emptyScope = resolveScopedCalendarInitialDay(
            emptyMap(),
            MyCatchesCalendarScope(2026, 12, emptySet(), isFiltered = true),
        )
        assertNull(emptyScope)
    }

    @Test
    fun archiveThumbnailRetentionOneKeepsWholeFishOrFallsBackToFusion() {
        // Wide photo with fish spanning 90% width inside a 104:82 thumbnail: cannot fit whole fish with cover crop.
        val wideFish = FishPhotoBoundingBox(
            box = NormalizedFishBox(0.05f, 0.25f, 0.95f, 0.75f),
            confidence = 0.95f,
        )
        val widePlan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 2000,
            sourceHeightPx = 1000,
            targetAspectRatio = 104f / 82f,
            boundingBox = wideFish,
            subjectRetentionThreshold = 1.0f,
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_KEEP, widePlan.mode)
        assertNull(widePlan.cropRect)

        // Centered fish with plenty of margin fits whole box at 100% retention.
        val centeredFish = FishPhotoBoundingBox(
            box = NormalizedFishBox(0.25f, 0.25f, 0.75f, 0.75f),
            confidence = 0.95f,
        )
        val centeredPlan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 1600,
            sourceHeightPx = 1000,
            targetAspectRatio = 104f / 82f,
            boundingBox = centeredFish,
            subjectRetentionThreshold = 1.0f,
        )
        assertEquals(FishPhotoDisplayMode.SUBJECT_SAFE_FILL, centeredPlan.mode)
        assertNotNull(centeredPlan.cropRect)
        assertEquals(1.0f, centeredPlan.subjectRetention, 0.0001f)

        // Ambiguous multi-fish falls back cleanly.
        val ambiguousPlan = FishPhotoCropPlanner.plan(
            sourceWidthPx = 1600,
            sourceHeightPx = 1000,
            targetAspectRatio = 104f / 82f,
            boundingBox = centeredFish,
            primaryAmbiguous = true,
            subjectRetentionThreshold = 1.0f,
        )
        assertEquals(FishPhotoDisplayMode.FALLBACK_SAFE_FUSION, ambiguousPlan.mode)
    }

    private fun catchRecord(
        id: String,
        speciesId: String = "grass",
        speciesName: String = "草鱼",
        iso: String = "2026-12-16T10:30:00+08:00",
        length: Float? = null,
        weight: Float? = null,
        location: String? = null,
    ) = RemoteCatch(
        id = id,
        imageUrl = "",
        speciesId = speciesId,
        speciesName = speciesName,
        confidence = 0.9f,
        modelVersion = "test",
        capturedAt = iso,
        createdAt = iso,
        lengthCm = length,
        weightKg = weight,
        location = location,
    )
}
