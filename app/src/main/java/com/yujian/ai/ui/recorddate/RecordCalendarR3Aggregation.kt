package com.yujian.ai.ui.recorddate

import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.catches.confirmedSpecies
import com.yujian.ai.presentation.presentationSpeciesName
import com.yujian.ai.presentation.sanitizeOptionalText
import com.yujian.ai.ui.mycatches.formatCatchMeasurements
import com.yujian.ai.ui.mycatches.resolveCatchTimestamp
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Pure aggregation layer for RecordCalendar R3.
 * Enforces unique-id deduplication, confirmed-species-only ranking/counts,
 * first-appearance tie-breaking (dates ASC, intra-day time DESC, id ASC),
 * latest-date/month peak tie-breaking, and deterministic cover/fan ordering.
 */
data class R3CatchRecord(
    val id: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val millis: Long?,
    val isKnownDate: Boolean,
    val confirmedSpeciesKey: String?,
    val speciesName: String,
    val rawImageRef: String?,
    val lengthCm: Float?,
    val weightKg: Float?,
    val location: String?,
    val timeText: String,
    val measurementText: String?,
) {
    val dayKey: String get() = "%04d-%02d-%02d".format(Locale.US, year, month, day)
    val yearMonthKey: String get() = "%04d-%02d".format(Locale.US, year, month)
    val hasValidImage: Boolean get() = !rawImageRef.isNullOrBlank()
    val isConfirmedSpecies: Boolean get() = !confirmedSpeciesKey.isNullOrBlank()
}

data class R3SpeciesRankEntry(
    val speciesKey: String,
    val speciesName: String,
    val count: Int,
    val avatarRecordId: String?,
    val avatarImageRef: String?,
)

data class R3PeriodStats(
    val days: Int,
    val catches: Int,
    val confirmedSpecies: Int,
)

data class R3DayPile(
    val year: Int,
    val month: Int,
    val day: Int,
    val dayKey: String,
    val records: List<R3CatchRecord>,
    val frontCover: R3CatchRecord?,
    val backCover: R3CatchRecord?,
    val isPeak: Boolean,
) {
    val count: Int get() = records.size
    val overflowLabel: String?
        get() = when {
            count <= 1 -> null
            count - 1 > 99 -> "99+"
            else -> "+${count - 1}"
        }
}

data class R3PeakEnvelope(
    val enabled: Boolean,
    val dateLabel: String,
    val subtitle: String,
    val count: Int,
    val targetYear: Int,
    val targetMonth: Int,
    val targetDay: Int?,
    val fanRecords: List<R3CatchRecord>,
)

data class R3MonthHeatCell(
    val month: Int,
    val dayCounts: Map<Int, Int>,
    val totalCatches: Int,
    val isPeak: Boolean,
    val daysInMonth: Int,
    val leadingMonOffset: Int,
)

data class R3PeriodSnapshot(
    val mode: RecordCalendarViewMode,
    val year: Int,
    val month: Int,
    val stats: R3PeriodStats,
    val topSpecies: List<R3SpeciesRankEntry>,
    val peak: R3PeakEnvelope,
    val dayPiles: Map<Int, R3DayPile>,
    val recordedDaysAscending: List<Int>,
    val yearMonths: List<R3MonthHeatCell>,
    val peakMonth: Int?,
)

data class R3CalendarDataset(
    val ownerKey: String,
    val scopeKey: String,
    val dataVersion: Int,
    val timeZoneId: String,
    val recordsByDayKey: Map<String, List<R3CatchRecord>>,
    val recordsByYearMonth: Map<String, List<R3CatchRecord>>,
    val totalUniqueRecords: Int,
    val unknownDateCount: Int,
) {
    fun recordsForDay(year: Int, month: Int, day: Int): List<R3CatchRecord> =
        recordsByDayKey["%04d-%02d-%02d".format(Locale.US, year, month, day)].orEmpty()

    fun hasMonthRecords(year: Int, month: Int): Boolean =
        !recordsByYearMonth["%04d-%02d".format(Locale.US, year, month)].isNullOrEmpty()

    fun latestRecordedDayInMonth(year: Int, month: Int): Int? =
        recordsByYearMonth["%04d-%02d".format(Locale.US, year, month)]
            ?.maxOfOrNull { it.day }
}

private val UNCONFIRMED_TOKENS = setOf(
    "pending", "unknown", "unconfirmed", "unidentified", "待确认", "未识别",
)

fun buildR3CalendarDataset(
    catches: List<RemoteCatch>,
    filteredIds: Set<String>?,
    ownerKey: String,
    scopeKey: String,
    dataVersion: Int,
    timeZone: TimeZone = TimeZone.getDefault(),
): R3CalendarDataset {
    val seenIds = HashSet<String>(catches.size)
    val uniqueRecords = ArrayList<R3CatchRecord>(catches.size)
    var unknownDateCount = 0

    for (raw in catches) {
        if (filteredIds != null && raw.id !in filteredIds) continue
        if (!seenIds.add(raw.id)) continue
        val ts = resolveCatchTimestamp(raw)
        if (!ts.isKnown) {
            unknownDateCount++
            continue
        }
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = ts.millis ?: 0L }
        val confirmed = raw.confirmedSpecies
        val rawImg = raw.imageUrl.trim().takeIf { it.isNotEmpty() }
        val displaySpecies = presentationSpeciesName(raw.speciesName)
        uniqueRecords.add(
            R3CatchRecord(
                id = raw.id,
                year = cal.get(Calendar.YEAR),
                month = cal.get(Calendar.MONTH) + 1,
                day = cal.get(Calendar.DAY_OF_MONTH),
                millis = ts.millis,
                isKnownDate = true,
                confirmedSpeciesKey = confirmed,
                speciesName = displaySpecies,
                rawImageRef = rawImg,
                lengthCm = raw.lengthCm?.takeIf { it.isFinite() && it > 0f },
                weightKg = raw.weightKg?.takeIf { it.isFinite() && it > 0f },
                location = sanitizeOptionalText(raw.location),
                timeText = if (ts.millis != null) {
                    "%02d:%02d".format(
                        Locale.US,
                        cal.get(Calendar.HOUR_OF_DAY),
                        cal.get(Calendar.MINUTE),
                    )
                } else "--:--",
                measurementText = formatCatchMeasurements(raw.lengthCm, raw.weightKg),
            ),
        )
    }

    return buildR3DatasetFromNormalized(
        records = uniqueRecords,
        ownerKey = ownerKey,
        scopeKey = scopeKey,
        dataVersion = dataVersion,
        timeZoneId = timeZone.id,
        unknownDateCount = unknownDateCount,
    )
}

/** Direct builder for unit tests and fixture verification. */
fun buildR3DatasetFromNormalized(
    records: List<R3CatchRecord>,
    ownerKey: String = "",
    scopeKey: String = "default",
    dataVersion: Int = 0,
    timeZoneId: String = TimeZone.getDefault().id,
    unknownDateCount: Int = 0,
): R3CalendarDataset {
    val seen = HashSet<String>(records.size)
    val valid = records.filter { it.isKnownDate && seen.add(it.id) }
    val intraDayComparator = compareByDescending<R3CatchRecord> { it.millis ?: Long.MIN_VALUE }
        .thenBy { it.id }

    val byDay = valid.groupBy { it.dayKey }
        .mapValues { (_, list) -> list.sortedWith(intraDayComparator) }

    val byYearMonth = valid.groupBy { it.yearMonthKey }
        .mapValues { (_, list) ->
            list.sortedWith(
                compareBy<R3CatchRecord> { it.day }
                    .thenByDescending { it.millis ?: Long.MIN_VALUE }
                    .thenBy { it.id },
            )
        }

    return R3CalendarDataset(
        ownerKey = ownerKey,
        scopeKey = scopeKey,
        dataVersion = dataVersion,
        timeZoneId = timeZoneId,
        recordsByDayKey = byDay,
        recordsByYearMonth = byYearMonth,
        totalUniqueRecords = valid.size,
        unknownDateCount = unknownDateCount,
    )
}

fun buildR3PeriodSnapshot(
    dataset: R3CalendarDataset,
    mode: RecordCalendarViewMode,
    year: Int,
    month: Int,
): R3PeriodSnapshot {
    return if (mode == RecordCalendarViewMode.YEAR) {
        buildYearSnapshot(dataset, year, month)
    } else {
        buildMonthSnapshot(dataset, year, month)
    }
}

private fun buildMonthSnapshot(
    dataset: R3CalendarDataset,
    year: Int,
    month: Int,
): R3PeriodSnapshot {
    val ymKey = "%04d-%02d".format(Locale.US, year, month)
    val monthRecords = dataset.recordsByYearMonth[ymKey].orEmpty()
    val groupedByDay = monthRecords.groupBy { it.day }.toSortedMap()

    // Peak day: highest count; ties choose LATEST day.
    var peakDay: Int? = null
    var peakCount = 0
    for ((d, list) in groupedByDay) {
        if (list.size >= peakCount && list.isNotEmpty()) {
            peakCount = list.size
            peakDay = d
        }
    }

    val piles = LinkedHashMap<Int, R3DayPile>(groupedByDay.size)
    for ((d, list) in groupedByDay) {
        val withImage = list.filter { it.hasValidImage }
        val front = withImage.firstOrNull()
        val back = withImage.firstOrNull { it.id != front?.id }
        piles[d] = R3DayPile(
            year = year,
            month = month,
            day = d,
            dayKey = "%04d-%02d-%02d".format(Locale.US, year, month, d),
            records = list,
            frontCover = front,
            backCover = back,
            isPeak = (d == peakDay && peakCount > 0),
        )
    }

    val speciesAgg = aggregateConfirmedSpecies(monthRecords)
    val stats = R3PeriodStats(
        days = groupedByDay.size,
        catches = monthRecords.size,
        confirmedSpecies = speciesAgg.totalUniqueConfirmed,
    )

    val peakEnvelope = if (peakDay != null && peakCount > 0) {
        val peakRecords = groupedByDay.getValue(peakDay)
        val fan = peakRecords.filter { it.hasValidImage }.distinctBy { it.id }.take(3)
        R3PeakEnvelope(
            enabled = true,
            dateLabel = "${month}月${peakDay}日",
            subtitle = "当月鱼获最多",
            count = peakCount,
            targetYear = year,
            targetMonth = month,
            targetDay = peakDay,
            fanRecords = fan,
        )
    } else {
        R3PeakEnvelope(
            enabled = false,
            dateLabel = "${month}月",
            subtitle = "本月暂无鱼获",
            count = 0,
            targetYear = year,
            targetMonth = month,
            targetDay = null,
            fanRecords = emptyList(),
        )
    }

    return R3PeriodSnapshot(
        mode = RecordCalendarViewMode.MONTH,
        year = year,
        month = month,
        stats = stats,
        topSpecies = speciesAgg.top3,
        peak = peakEnvelope,
        dayPiles = piles,
        recordedDaysAscending = groupedByDay.keys.toList(),
        yearMonths = emptyList(),
        peakMonth = null,
    )
}

private fun buildYearSnapshot(
    dataset: R3CalendarDataset,
    year: Int,
    selectedMonth: Int,
): R3PeriodSnapshot {
    val allYearRecords = ArrayList<R3CatchRecord>()
    val monthCells = ArrayList<R3MonthHeatCell>(12)
    var peakMonth: Int? = null
    var peakCount = 0
    var activeDays = 0

    val monthDayCounts = HashMap<Int, Map<Int, Int>>(12)
    val monthRecordsMap = HashMap<Int, List<R3CatchRecord>>(12)

    for (m in 1..12) {
        val ymKey = "%04d-%02d".format(Locale.US, year, m)
        val list = dataset.recordsByYearMonth[ymKey].orEmpty()
        monthRecordsMap[m] = list
        allYearRecords.addAll(list)
        val dayCounts = list.groupingBy { it.day }.eachCount()
        monthDayCounts[m] = dayCounts
        activeDays += dayCounts.size
        // Peak month: max count; ties choose LATEST month.
        if (list.isNotEmpty() && list.size >= peakCount) {
            peakCount = list.size
            peakMonth = m
        }
    }

    for (m in 1..12) {
        val cal = Calendar.getInstance().apply {
            clear()
            set(year, m - 1, 1)
        }
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val lead = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
        monthCells.add(
            R3MonthHeatCell(
                month = m,
                dayCounts = monthDayCounts[m].orEmpty(),
                totalCatches = monthRecordsMap[m]?.size ?: 0,
                isPeak = (m == peakMonth && peakCount > 0),
                daysInMonth = daysInMonth,
                leadingMonOffset = lead,
            ),
        )
    }

    val speciesAgg = aggregateConfirmedSpecies(allYearRecords)
    val stats = R3PeriodStats(
        days = activeDays,
        catches = allYearRecords.size,
        confirmedSpecies = speciesAgg.totalUniqueConfirmed,
    )

    val peakEnvelope = if (peakMonth != null && peakCount > 0) {
        val peakRecords = monthRecordsMap[peakMonth].orEmpty()
        // For year peak envelope: prefer distinct days first, then fill with remaining distinct records.
        val withImg = peakRecords.filter { it.hasValidImage }.distinctBy { it.id }
        val chosen = ArrayList<R3CatchRecord>(3)
        val usedDays = HashSet<Int>()
        for (r in withImg) {
            if (chosen.size >= 3) break
            if (usedDays.add(r.day)) chosen.add(r)
        }
        if (chosen.size < 3) {
            val usedIds = chosen.mapTo(HashSet()) { it.id }
            for (r in withImg) {
                if (chosen.size >= 3) break
                if (usedIds.add(r.id)) chosen.add(r)
            }
        }
        R3PeakEnvelope(
            enabled = true,
            dateLabel = "${peakMonth}月",
            subtitle = "全年鱼获最多",
            count = peakCount,
            targetYear = year,
            targetMonth = peakMonth,
            targetDay = null,
            fanRecords = chosen,
        )
    } else {
        R3PeakEnvelope(
            enabled = false,
            dateLabel = "${year}年",
            subtitle = "全年暂无鱼获",
            count = 0,
            targetYear = year,
            targetMonth = selectedMonth,
            targetDay = null,
            fanRecords = emptyList(),
        )
    }

    return R3PeriodSnapshot(
        mode = RecordCalendarViewMode.YEAR,
        year = year,
        month = selectedMonth,
        stats = stats,
        topSpecies = speciesAgg.top3,
        peak = peakEnvelope,
        dayPiles = emptyMap(),
        recordedDaysAscending = emptyList(),
        yearMonths = monthCells,
        peakMonth = peakMonth,
    )
}

private data class SpeciesAggregation(
    val totalUniqueConfirmed: Int,
    val top3: List<R3SpeciesRankEntry>,
)

/**
 * Walks records in frozen order (already sorted by day ASC, intra-day millis DESC, id ASC).
 * Counts confirmed species only; tie-break by earliest appearance in that exact order.
 */
private fun aggregateConfirmedSpecies(recordsAscDayDescTime: List<R3CatchRecord>): SpeciesAggregation {
    data class Acc(
        val speciesKey: String,
        val speciesName: String,
        var count: Int,
        val firstOrder: Int,
        var avatarId: String?,
        var avatarRef: String?,
    )

    val map = LinkedHashMap<String, Acc>()
    var order = 0
    for (r in recordsAscDayDescTime) {
        val key = r.confirmedSpeciesKey?.trim()?.takeIf {
            it.isNotEmpty() && it.lowercase(Locale.ROOT) !in UNCONFIRMED_TOKENS
        } ?: continue
        val existing = map[key]
        if (existing == null) {
            map[key] = Acc(
                speciesKey = key,
                speciesName = r.speciesName,
                count = 1,
                firstOrder = order++,
                avatarId = r.id.takeIf { r.hasValidImage },
                avatarRef = r.rawImageRef,
            )
        } else {
            existing.count += 1
            if (existing.avatarRef == null && r.hasValidImage) {
                existing.avatarId = r.id
                existing.avatarRef = r.rawImageRef
            }
        }
    }

    val top3 = map.values
        .sortedWith(compareByDescending<Acc> { it.count }.thenBy { it.firstOrder })
        .take(3)
        .map {
            R3SpeciesRankEntry(
                speciesKey = it.speciesKey,
                speciesName = it.speciesName,
                count = it.count,
                avatarRecordId = it.avatarId,
                avatarImageRef = it.avatarRef,
            )
        }

    return SpeciesAggregation(
        totalUniqueConfirmed = map.size,
        top3 = top3,
    )
}

fun shiftYearMonth(year: Int, month: Int, deltaMonths: Int): Pair<Int, Int> {
    val cal = Calendar.getInstance().apply {
        clear()
        set(year, month - 1, 1)
        add(Calendar.MONTH, deltaMonths)
    }
    return cal.get(Calendar.YEAR) to (cal.get(Calendar.MONTH) + 1)
}

fun pickDefaultDayForPeriod(
    dataset: R3CalendarDataset,
    year: Int,
    month: Int,
): Int = dataset.latestRecordedDayInMonth(year, month) ?: 1

fun isSameOrBeforeToday(year: Int, month: Int, day: Int, today: Triple<Int, Int, Int>): Boolean {
    if (year != today.first) return year < today.first
    if (month != today.second) return month < today.second
    return day <= today.third
}

fun currentTodayTriple(timeZone: TimeZone = TimeZone.getDefault()): Triple<Int, Int, Int> {
    val cal = Calendar.getInstance(timeZone)
    return Triple(
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH),
    )
}
