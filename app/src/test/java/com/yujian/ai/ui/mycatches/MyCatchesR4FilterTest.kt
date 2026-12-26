package com.yujian.ai.ui.mycatches

import com.yujian.ai.R
import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.ui.mycatches.filter.DateFieldFocus
import com.yujian.ai.ui.mycatches.filter.FilterAssets
import com.yujian.ai.ui.mycatches.filter.FilterDimension
import com.yujian.ai.ui.mycatches.filter.FilterEditorRoute
import com.yujian.ai.ui.mycatches.filter.FilterIndex
import com.yujian.ai.ui.mycatches.filter.FilterSessionReducer
import com.yujian.ai.ui.mycatches.filter.MeasureDimension
import com.yujian.ai.ui.mycatches.filter.MeasureFieldFocus
import com.yujian.ai.ui.mycatches.filter.applyKeypadKey
import com.yujian.ai.ui.mycatches.filter.buildR4DatePickerMonth
import com.yujian.ai.ui.mycatches.filter.countInclusiveNaturalDays
import com.yujian.ai.ui.mycatches.filter.epochMillisToIsoDate
import com.yujian.ai.ui.mycatches.filter.isMonthEntirelyInFuture
import com.yujian.ai.ui.mycatches.filter.resolveInitialSliderMax
import com.yujian.ai.ui.mycatches.filter.validateMeasureInput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class MyCatchesR4FilterTest {

    private lateinit var originalTimeZone: TimeZone
    private val shanghaiTz = TimeZone.getTimeZone("Asia/Shanghai")
    private var fixedNowMillis: Long = 0L

    @Before
    fun setUp() {
        originalTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(shanghaiTz)
        fixedNowMillis = Calendar.getInstance(shanghaiTz).apply {
            clear()
            set(2026, Calendar.DECEMBER, 26, 16, 0, 0)
        }.timeInMillis
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(originalTimeZone)
    }

    private fun kitRecords(): List<RemoteCatch> = listOf(
        rec("A1", "crucian_carp", "鲫鱼", "2026-08-01T08:00:00+08:00", 19.9f, 0.45f, "水库"),
        rec("B1", "common_carp", "鲤鱼", "2026-09-12T06:00:00+08:00", 20f, 0.5f, "水库"),
        rec("C1", "mandarin_fish", "鳜鱼", "2026-10-10T10:00:00+08:00", 40f, 1f, "水库"),
        rec("D1", "largemouth_bass", "鲈鱼", "2026-11-11T11:00:00+08:00", 60f, 3f, "水库"),
        rec("A2", "crucian_carp", "鲫鱼", "2026-12-02T11:00:00+08:00", null, null, "水库"),
        rec("E1", "snakehead", "黑鱼", "2026-12-19T07:00:00+08:00", 35f, 0.9f, "水库"),
        rec("G1", "grass_carp", "草鱼", "2026-12-20T09:00:00+08:00", 46f, 1.8f, "水库"),
        rec("G2", "grass_carp", "草鱼", "2026-12-25T13:00:00+08:00", 51f, 2.4f, "东湖"),
        rec("G3", "grass_carp", "草鱼", "2026-12-26T09:00:00+08:00", 54f, 2.9f, "水库"),
        rec("G4", "grass_carp", "草鱼", "2026-12-26T10:00:00+08:00", 62f, 3.8f, "东湖"),
        rec("H1", "topmouth_culter", "翘嘴鲌", "2026-12-26T10:20:00+08:00", 31f, 0.6f, "水库"),
        rec("Y1", "yellow_catfish", "黄颡鱼", "2026-12-26T10:30:00+08:00", 23f, 0.3f, "水库"),
        rec("K1", "black_carp", "青鱼", "2026-12-26T10:40:00+08:00", 75f, 4.6f, "水库"),
        rec("D2", "largemouth_bass", "鲈鱼", "2026-12-26T11:00:00+08:00", 49f, 2.2f, "水库"),
        rec("C2", "mandarin_fish", "鳜鱼", "2026-12-26T12:00:00+08:00", 41f, 1.5f, "水库"),
        rec("B2", "common_carp", "鲤鱼", "2026-12-26T13:00:00+08:00", 65f, 3.5f, "水库"),
        rec("A3", "crucian_carp", "鲫鱼", "2026-12-26T14:00:00+08:00", 20f, 0.5f, "水库"),
    )

    private fun rec(
        id: String,
        speciesId: String,
        speciesName: String,
        iso: String,
        lengthCm: Float?,
        weightKg: Float?,
        place: String,
    ) = RemoteCatch(
        id = id,
        imageUrl = "",
        speciesId = speciesId,
        speciesName = speciesName,
        confidence = 0.9f,
        modelVersion = "test",
        capturedAt = iso,
        createdAt = iso,
        lengthCm = lengthCm,
        weightKg = weightKg,
        location = place,
    )

    @Test
    fun all22KitScenariosMatchRealFilterAndPreviewCount() {
        val records = kitRecords()
        val index = FilterIndex.build(records, nowMillis = fixedNowMillis, timeZone = shanghaiTz)

        fun assertCase(
            caseName: String,
            filter: MyCatchesFilterState,
            expectedIds: List<String>,
            query: String = "",
        ) {
            val actual = filterAndSortCatches(records, query, filter, fixedNowMillis).map { it.id }
            assertEquals("Scenario $caseName IDs mismatch", expectedIds, actual)
            assertEquals("Scenario $caseName preview count mismatch", expectedIds.size, index.previewCount(query, filter))
        }

        // 01-06: 草鱼 + 本月
        assertCase("01-06", MyCatchesFilterState(speciesIds = setOf("grass_carp"), timeRange = CatchTimeRange.ThisMonth), listOf("G4", "G3", "G2", "G1"))
        // 02-confirmed: 草鱼, 鲫鱼 + 本月
        assertCase("02-confirmed", MyCatchesFilterState(speciesIds = setOf("grass_carp", "crucian_carp"), timeRange = CatchTimeRange.ThisMonth), listOf("A3", "G4", "G3", "G2", "G1", "A2"))
        // 03-inclusive: 草鱼 + 2026-12-20..2026-12-26
        assertCase("03-inclusive", MyCatchesFilterState(speciesIds = setOf("grass_carp"), timeRange = CatchTimeRange.Custom, customStartDate = "2026-12-20", customEndDate = "2026-12-26"), listOf("G4", "G3", "G2", "G1"))
        // 04-closed: 草鱼 + custom cm [40, 60]
        assertCase("04-closed", MyCatchesFilterState(speciesIds = setOf("grass_carp"), customLengthMinCm = 40f, customLengthMaxCm = 60f), listOf("G3", "G2", "G1"))
        // 05-closed: 草鱼 + custom kg [1.5, 3.5]
        assertCase("05-closed", MyCatchesFilterState(speciesIds = setOf("grass_carp"), customWeightMinKg = 1.5f, customWeightMaxKg = 3.5f), listOf("G3", "G2", "G1"))
        // 06-query: 草鱼 + 本月 + "草鱼 东湖"
        assertCase("06-query", MyCatchesFilterState(speciesIds = setOf("grass_carp"), timeRange = CatchTimeRange.ThisMonth), listOf("G4", "G2"), query = "草鱼 东湖")
        // 07-conjunction
        assertCase(
            "07-conjunction",
            MyCatchesFilterState(
                speciesIds = setOf("grass_carp"),
                timeRange = CatchTimeRange.ThisMonth,
                customLengthMinCm = 40f,
                customLengthMaxCm = 60f,
                customWeightMinKg = 1.5f,
                customWeightMaxKg = 3.5f,
            ),
            listOf("G2"),
            query = "东湖",
        )
        // 08-first
        assertCase("08-first", MyCatchesFilterState(speciesIds = setOf("grass_carp"), specialMarks = setOf(SpecialCatchMark.FirstSpecies)), listOf("G1"))
        // 09-first-preserved (subset excludes first catch, never re-mints FirstSpecies)
        assertCase("09-first-preserved", MyCatchesFilterState(speciesIds = setOf("grass_carp"), timeRange = CatchTimeRange.Custom, customStartDate = "2026-12-25", customEndDate = "2026-12-26", specialMarks = setOf(SpecialCatchMark.FirstSpecies)), emptyList())
        // 10-records (OR within marks)
        assertCase("10-records", MyCatchesFilterState(speciesIds = setOf("grass_carp"), specialMarks = setOf(SpecialCatchMark.Milestone, SpecialCatchMark.FirstSpecies)), listOf("G4", "G1"))
        // 11-marks-overlap
        assertCase("11-marks-overlap", MyCatchesFilterState(speciesIds = setOf("grass_carp"), specialMarks = setOf(SpecialCatchMark.Longest, SpecialCatchMark.Heaviest, SpecialCatchMark.Milestone)), listOf("G4"))
        // 12-preset: 鳜鱼, 鲈鱼 + preset [40, 60) excludes D1(60)
        assertCase("12-preset", MyCatchesFilterState(speciesIds = setOf("mandarin_fish", "largemouth_bass"), lengthRange = CatchLengthRange.From40To60), listOf("C2", "D2", "C1"))
        // 13-endpoint: 鳜鱼, 鲈鱼 + custom [40, 60] includes D1(60)
        assertCase("13-endpoint", MyCatchesFilterState(speciesIds = setOf("mandarin_fish", "largemouth_bass"), customLengthMinCm = 40f, customLengthMaxCm = 60f), listOf("C2", "D2", "D1", "C1"))
        // 14-single: 鲈鱼 + kg [3, 3]
        assertCase("14-single", MyCatchesFilterState(speciesIds = setOf("largemouth_bass"), customWeightMinKg = 3f, customWeightMaxKg = 3f), listOf("D1"))
        // 15-min: 草鱼 + cm [50, null]
        assertCase("15-min", MyCatchesFilterState(speciesIds = setOf("grass_carp"), customLengthMinCm = 50f), listOf("G4", "G3", "G2"))
        // 16-max: 草鱼 + kg [null, 1.8]
        assertCase("16-max", MyCatchesFilterState(speciesIds = setOf("grass_carp"), customWeightMaxKg = 1.8f), listOf("G1"))
        // 17-preset-weight: 鲈鱼, 鳜鱼 + preset [1, 3) excludes D1(3)
        assertCase("17-preset-weight", MyCatchesFilterState(speciesIds = setOf("largemouth_bass", "mandarin_fish"), weightRange = CatchWeightRange.FromOneToThree), listOf("C2", "D2", "C1"))
        // 18-missing: 鲫鱼 + 本月 + cm >= 20 excludes A2(null)
        assertCase("18-missing", MyCatchesFilterState(speciesIds = setOf("crucian_carp"), timeRange = CatchTimeRange.ThisMonth, customLengthMinCm = 20f), listOf("A3"))
        // 19-no-range: 鲫鱼 + 本月 keeps A2(null)
        assertCase("19-no-range", MyCatchesFilterState(speciesIds = setOf("crucian_carp"), timeRange = CatchTimeRange.ThisMonth), listOf("A3", "A2"))
        // 20-zero: 草鱼 + kg [0.1, 0.5]
        assertCase("20-zero", MyCatchesFilterState(speciesIds = setOf("grass_carp"), customWeightMinKg = 0.1f, customWeightMaxKg = 0.5f), emptyList())
        // 21-day: 草鱼 + single day 2026-12-26
        assertCase("21-day", MyCatchesFilterState(speciesIds = setOf("grass_carp"), timeRange = CatchTimeRange.Custom, customStartDate = "2026-12-26", customEndDate = "2026-12-26"), listOf("G4", "G3"))
        // 22-empty: full unfiltered archive
        assertCase(
            "22-empty",
            MyCatchesFilterState(),
            listOf("A3", "B2", "C2", "D2", "K1", "Y1", "H1", "G4", "G3", "G2", "G1", "E1", "A2", "D1", "C1", "B1", "A1"),
        )
    }

    @Test
    fun threeTierSessionIsolationAndSubEditorValidation() {
        val records = kitRecords()
        val index = FilterIndex.build(records, nowMillis = fixedNowMillis, timeZone = shanghaiTz)
        val applied = MyCatchesFilterState(speciesIds = setOf("grass_carp"), timeRange = CatchTimeRange.ThisMonth)

        var session = FilterSessionReducer.openSheet(applied, index)
        assertTrue(session.isOpen)
        assertEquals(applied, session.draft)

        // Species editor clear-then-back leaves draft intact
        session = FilterSessionReducer.openSpeciesEditor(session)
        val speciesEd = session.editor as FilterEditorRoute.Species
        session = session.copy(editor = speciesEd.copy(localSelected = emptySet()))
        session = FilterSessionReducer.navigateBack(session)
        assertEquals(setOf("grass_carp"), session.draft.speciesIds)

        // Species editor clear-then-confirm updates draft only
        session = FilterSessionReducer.openSpeciesEditor(session)
        session = session.copy(editor = (session.editor as FilterEditorRoute.Species).copy(localSelected = emptySet()))
        session = FilterSessionReducer.confirmSpeciesEditor(session, index)
        assertEquals(emptySet<String>(), session.draft.speciesIds)
        assertEquals(setOf("grass_carp"), applied.speciesIds) // applied untouched

        // Date editor blocks single incomplete endpoint
        val todayIso = epochMillisToIsoDate(fixedNowMillis, shanghaiTz)
        session = FilterSessionReducer.openDateEditor(session, todayIso)
        val dateEd = FilterSessionReducer.tapDateInEditor(session.editor as FilterEditorRoute.Dates, "2026-12-20", todayIso)
        session = session.copy(editor = dateEd)
        assertEquals(DateFieldFocus.END, (session.editor as FilterEditorRoute.Dates).focus)
        val blocked = FilterSessionReducer.confirmDateEditor(session)
        assertTrue(blocked.editor is FilterEditorRoute.Dates)

        // Completing end date confirms to draft
        val completed = FilterSessionReducer.tapDateInEditor(blocked.editor as FilterEditorRoute.Dates, "2026-12-26", todayIso)
        session = FilterSessionReducer.confirmDateEditor(blocked.copy(editor = completed))
        assertTrue(session.editor is FilterEditorRoute.Overview)
        assertEquals(CatchTimeRange.Custom, session.draft.timeRange)
        assertEquals("2026-12-20", session.draft.customStartDate)
        assertEquals("2026-12-26", session.draft.customEndDate)

        // Measure editor blocks invalid input and preserves opposite dimension
        session = FilterSessionReducer.openMeasureEditor(session, MeasureDimension.LENGTH)
        val badMin = (session.editor as FilterEditorRoute.Measure).copy(minText = "60", maxText = "40")
        assertFalse(validateMeasureInput(badMin.minText, badMin.maxText).isValid)
        assertTrue(FilterSessionReducer.confirmMeasureEditor(session.copy(editor = badMin)).editor is FilterEditorRoute.Measure)

        val validLen = badMin.copy(minText = "40", maxText = "60")
        session = FilterSessionReducer.confirmMeasureEditor(session.copy(editor = validLen))
        assertEquals(40f, session.draft.customLengthMinCm)
        assertEquals(60f, session.draft.customLengthMaxCm)

        // Weight tab switch preserves length bounds
        session = FilterSessionReducer.openMeasureEditor(session, MeasureDimension.WEIGHT)
        val validWeight = (session.editor as FilterEditorRoute.Measure).copy(minText = "1.5", maxText = "3.5", focus = MeasureFieldFocus.MAX)
        session = FilterSessionReducer.confirmMeasureEditor(session.copy(editor = validWeight))
        assertEquals(40f, session.draft.customLengthMinCm)
        assertEquals(1.5f, session.draft.customWeightMinKg)
    }

    @Test
    fun keypadAndLargeFishSliderBoundsBehaveSafely() {
        assertEquals("0.", applyKeypadKey("", "."))
        assertEquals("1.5", applyKeypadKey("1.5", ".")) // duplicate dot ignored
        assertEquals("1.25", applyKeypadKey("1.25", "9", maxDecimals = 2))
        assertEquals("5", applyKeypadKey("0", "5"))
        assertEquals("12", applyKeypadKey("123", "BACKSPACE"))
        assertFalse(validateMeasureInput("12.", "").isValid)
        assertTrue(validateMeasureInput("3", "3").isValid)

        assertEquals(100f, resolveInitialSliderMax(MeasureDimension.LENGTH, 40f, 60f))
        assertEquals(160f, resolveInitialSliderMax(MeasureDimension.LENGTH, null, 142f))
        assertEquals(5f, resolveInitialSliderMax(MeasureDimension.WEIGHT, 1.5f, 3.5f))
        assertEquals(13f, resolveInitialSliderMax(MeasureDimension.WEIGHT, null, 12.5f))
    }

    @Test
    fun assetsAndBadgeDisplayMappingMatchCanonicalClassMap() {
        assertEquals(R.drawable.mc4_bass, FilterAssets.speciesDrawableRes("largemouth_bass", "加州鲈"))
        assertEquals(R.drawable.mc4_mandarin, FilterAssets.speciesDrawableRes("mandarin_fish", "鳜鱼"))
        assertEquals(R.drawable.mc4_culter, FilterAssets.speciesDrawableRes("topmouth_culter", "翘嘴鲌"))
        assertEquals(R.drawable.mc4_yellow_catfish, FilterAssets.speciesDrawableRes("yellow_catfish", "黄骨鱼"))
        assertNull(FilterAssets.speciesDrawableRes("tilapia", "罗非鱼"))
        assertNull(FilterAssets.speciesDrawableRes("silver_carp", "鲢鱼"))
        assertNull(FilterAssets.speciesDrawableRes("unknown_species", "神秘鱼"))

        assertEquals("初获", FilterAssets.markDisplayLabel(SpecialCatchMark.FirstSpecies))
        val firstMark = GrowthMark(GrowthMarkType.FirstSpecies, "首条草鱼")
        assertEquals("初获草鱼", FilterAssets.toArchiveR4Badge(firstMark).text)
        val longest = GrowthMark(GrowthMarkType.Longest, "最长记录")
        assertEquals("最长记录", FilterAssets.toArchiveR4Badge(longest).text)
    }

    @Test
    fun calendarMathAndSummaryChipsAreAccurate() {
        assertEquals(7, countInclusiveNaturalDays("2026-12-20", "2026-12-26", shanghaiTz))
        assertEquals(1, countInclusiveNaturalDays("2026-12-26", "2026-12-26", shanghaiTz))
        assertEquals(3, countInclusiveNaturalDays("2024-02-28", "2024-03-01", shanghaiTz))

        val dec2026 = buildR4DatePickerMonth(2026, 12, "2026-12-26", shanghaiTz)
        assertEquals("2026-11-30", dec2026.first().isoDate) // Monday-first leading cell
        assertFalse(dec2026.first { it.isoDate == "2026-12-26" }.isFuture)
        assertTrue(dec2026.first { it.isoDate == "2026-12-27" }.isFuture)
        assertTrue(isMonthEntirelyInFuture(2027, 1, "2026-12-26"))
        assertFalse(isMonthEntirelyInFuture(2026, 12, "2026-12-26"))

        val index = FilterIndex.build(kitRecords(), nowMillis = fixedNowMillis, timeZone = shanghaiTz)
        val fullFilter = MyCatchesFilterState(
            speciesIds = setOf("grass_carp", "crucian_carp"),
            timeRange = CatchTimeRange.ThisMonth,
            customLengthMinCm = 40f,
            customLengthMaxCm = 60f,
            weightRange = CatchWeightRange.FromOneToThree,
            specialMarks = setOf(SpecialCatchMark.FirstSpecies, SpecialCatchMark.Milestone),
        )
        assertEquals(5, FilterIndex.activeDimensionCount(fullFilter))
        val chips = index.buildSummaryChips(fullFilter)
        assertEquals(
            listOf(
                FilterDimension.SPECIES,
                FilterDimension.TIME,
                FilterDimension.LENGTH,
                FilterDimension.WEIGHT,
                FilterDimension.MARKS,
            ),
            chips.map { it.dimension },
        )
        assertEquals("草鱼等2种", chips[0].label)
        assertEquals("本月", chips[1].label)
        assertEquals("40–60 cm", chips[2].label)
        assertEquals("1–3 kg", chips[3].label)
        assertEquals("初获等2项", chips[4].label)

        // Quick picks prioritize selected species first, then count desc
        val picks = index.quickPickSpecies(setOf("black_carp"), maxItems = 3)
        assertNotNull(picks.firstOrNull { it.key == "black_carp" })
        assertEquals("black_carp", picks.first().key)
    }

    @Test
    fun invalidMeasurementsArePreservedUnfilteredAndExcludedWhenConstrained() {
        val records = listOf(
            rec("n1", "grass_carp", "草鱼", "2026-12-26T10:00:00+08:00", null, null, "水库"),
            rec("n2", "grass_carp", "草鱼", "2026-12-26T09:00:00+08:00", 0f, -1f, "水库"),
            rec("n3", "grass_carp", "草鱼", "2026-12-26T08:00:00+08:00", Float.NaN, Float.POSITIVE_INFINITY, "水库"),
            rec("ok", "grass_carp", "草鱼", "2026-12-26T07:00:00+08:00", 30f, 1.2f, "水库"),
        )
        assertEquals(4, filterAndSortCatches(records, "", MyCatchesFilterState(), fixedNowMillis).size)
        assertEquals(listOf("ok"), filterAndSortCatches(records, "", MyCatchesFilterState(customLengthMinCm = 10f), fixedNowMillis).map { it.id })
        assertEquals(listOf("ok"), filterAndSortCatches(records, "", MyCatchesFilterState(customWeightMaxKg = 2f), fixedNowMillis).map { it.id })
    }
}
