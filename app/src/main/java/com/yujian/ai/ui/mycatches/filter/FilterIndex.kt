package com.yujian.ai.ui.mycatches.filter

import com.yujian.ai.catches.RemoteCatch
import com.yujian.ai.presentation.presentationSpeciesName
import com.yujian.ai.ui.mycatches.CatchLengthRange
import com.yujian.ai.ui.mycatches.CatchTimeRange
import com.yujian.ai.ui.mycatches.CatchWeightRange
import com.yujian.ai.ui.mycatches.GrowthMark
import com.yujian.ai.ui.mycatches.GrowthMarkResolver
import com.yujian.ai.ui.mycatches.MyCatchesFilterState
import com.yujian.ai.ui.mycatches.SpecialCatchMark
import com.yujian.ai.ui.mycatches.matchesCatchFilter
import com.yujian.ai.ui.mycatches.matchesCatchSearch
import com.yujian.ai.ui.mycatches.resolveCatchTimestamp
import com.yujian.ai.ui.mycatches.CatchTimestamp
import com.yujian.ai.ui.mycatches.isValidCatchDate
import com.yujian.ai.ui.mycatches.speciesKey
import java.text.DecimalFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** One personal species candidate derived from the complete user archive. */
data class SpeciesCandidate(
    val key: String,
    val name: String,
    val count: Int,
    val latestMillis: Long,
)

enum class FilterDimension {
    SPECIES,
    TIME,
    LENGTH,
    WEIGHT,
    MARKS,
}

data class AppliedSummaryChip(
    val dimension: FilterDimension,
    val label: String,
    val accessibilityLabel: String,
)

/**
 * Immutable read-only index built once per archive version / clock / timezone.
 * Reuses existing `GrowthMarkResolver`, `speciesKey()`, and `matchesCatchFilter()` so preview
 * counts and final applied timeline results are strictly equivalent.
 */
data class FilterIndex(
    val sourceCatches: List<RemoteCatch>,
    val growthMarks: Map<String, List<GrowthMark>>,
    val speciesCandidates: List<SpeciesCandidate>,
    val speciesNamesByKey: Map<String, String>,
    val nowMillis: Long,
    val timeZoneId: String,
    val timestamps: Map<String, CatchTimestamp>,
) {
    private val now = Calendar.getInstance(TimeZone.getTimeZone(timeZoneId)).apply { timeInMillis = nowMillis }
    private val cutoff = (now.clone() as Calendar).apply { add(Calendar.MONTH, -3) }.timeInMillis

    private fun matches(record: RemoteCatch, query: String, filter: MyCatchesFilterState): Boolean {
        val marks = growthMarks[record.id].orEmpty()
        val date = timestamps.getValue(record.id)
        return matchesCatchFilter(record, filter, marks, date, now, cutoff) &&
            matchesCatchSearch(record, query, marks, date)
    }

    fun matchingCatches(query: String, filter: MyCatchesFilterState): List<RemoteCatch> =
        sourceCatches.filter { matches(it, query, filter) }
            .sortedWith(compareByDescending<RemoteCatch> { timestamps.getValue(it.id).millis ?: Long.MIN_VALUE }.thenBy { it.id })

    fun previewCount(query: String, filter: MyCatchesFilterState): Int =
        sourceCatches.count { matches(it, query, filter) }

    fun preview(query: String, filter: MyCatchesFilterState, loading: Boolean, failed: Boolean): Int? {
        if (loading || failed) return null
        if (filter.timeRange == CatchTimeRange.Custom) {
            val start = filter.customStartDate ?: return null
            val end = filter.customEndDate ?: return null
            if (!isValidCatchDate(start) || !isValidCatchDate(end) || start > end ||
                end > epochMillisToIsoDate(nowMillis, now.timeZone)) return null
        }
        return previewCount(query, filter)
    }

    /** Quick picks for `01_Filter`: selected first, then count DESC, latestMillis DESC, key ASC. */
    fun quickPickSpecies(
        selectedKeys: Set<String>,
        maxItems: Int = 3,
    ): List<SpeciesCandidate> {
        return speciesCandidates
            .sortedWith(
                compareByDescending<SpeciesCandidate> { it.key in selectedKeys }
                    .thenByDescending { it.count }
                    .thenByDescending { it.latestMillis }
                    .thenBy { it.key },
            )
            .take(maxItems)
    }

    /** Builds ordered `06_Applied` summary chips: species -> time -> length -> weight -> marks. */
    fun buildSummaryChips(filter: MyCatchesFilterState): List<AppliedSummaryChip> = buildList {
        if (filter.speciesIds.isNotEmpty()) {
            val orderedSelected = speciesCandidates
                .filter { it.key in filter.speciesIds }
                .map { it.name }
                .ifEmpty {
                    filter.speciesIds.sorted().map { speciesNamesByKey[it] ?: it }
                }
            val label = if (orderedSelected.size == 1) {
                orderedSelected.first()
            } else {
                "${orderedSelected.first()}等${filter.speciesIds.size}种"
            }
            add(
                AppliedSummaryChip(
                    dimension = FilterDimension.SPECIES,
                    label = label,
                    accessibilityLabel = "鱼种筛选：$label",
                ),
            )
        }
        val hasTime = filter.timeRange != CatchTimeRange.All ||
            filter.customStartDate != null ||
            filter.customEndDate != null
        if (hasTime) {
            val label = if (filter.timeRange == CatchTimeRange.Custom &&
                filter.customStartDate != null && filter.customEndDate != null
            ) {
                formatShortDateRange(filter.customStartDate, filter.customEndDate)
            } else {
                filter.timeRange.label
            }
            add(
                AppliedSummaryChip(
                    dimension = FilterDimension.TIME,
                    label = label,
                    accessibilityLabel = "时间筛选：$label",
                ),
            )
        }
        val hasLength = filter.lengthRange != CatchLengthRange.All ||
            filter.customLengthMinCm != null ||
            filter.customLengthMaxCm != null
        if (hasLength) {
            val label = if (filter.customLengthMinCm != null || filter.customLengthMaxCm != null) {
                formatMeasureRangeLabel(filter.customLengthMinCm, filter.customLengthMaxCm, "cm")
            } else {
                filter.lengthRange.label
            }
            add(
                AppliedSummaryChip(
                    dimension = FilterDimension.LENGTH,
                    label = label,
                    accessibilityLabel = "长度筛选：$label",
                ),
            )
        }
        val hasWeight = filter.weightRange != CatchWeightRange.All ||
            filter.customWeightMinKg != null ||
            filter.customWeightMaxKg != null
        if (hasWeight) {
            val label = if (filter.customWeightMinKg != null || filter.customWeightMaxKg != null) {
                formatMeasureRangeLabel(filter.customWeightMinKg, filter.customWeightMaxKg, "kg")
            } else {
                filter.weightRange.label
            }
            add(
                AppliedSummaryChip(
                    dimension = FilterDimension.WEIGHT,
                    label = label,
                    accessibilityLabel = "重量筛选：$label",
                ),
            )
        }
        if (filter.specialMarks.isNotEmpty()) {
            val ordered = SpecialCatchMark.entries.filter { it in filter.specialMarks }
            val firstLabel = FilterAssets.markDisplayLabel(ordered.first())
            val label = if (ordered.size == 1) {
                firstLabel
            } else {
                "${firstLabel}等${ordered.size}项"
            }
            add(
                AppliedSummaryChip(
                    dimension = FilterDimension.MARKS,
                    label = label,
                    accessibilityLabel = "珍藏筛选：$label",
                ),
            )
        }
    }

    companion object {
        fun build(
            catches: List<RemoteCatch>,
            nowMillis: Long = System.currentTimeMillis(),
            timeZone: TimeZone = TimeZone.getDefault(),
        ): FilterIndex {
            val timestamps = catches.associate { it.id to resolveCatchTimestamp(it.capturedAt, it.createdAt, timeZone) }
            val marks = GrowthMarkResolver.resolve(catches, timestamps)
            data class Acc(
                val key: String,
                val name: String,
                var count: Int,
                var latestMillis: Long,
            )
            val grouped = LinkedHashMap<String, Acc>()
            for (record in catches) {
                val key = record.speciesKey().trim()
                if (key.isEmpty()) continue
                val displayName = presentationSpeciesName(record.speciesName).ifBlank { key }
                val millis = timestamps.getValue(record.id).millis ?: Long.MIN_VALUE
                val existing = grouped[key]
                if (existing == null) {
                    grouped[key] = Acc(key = key, name = displayName, count = 1, latestMillis = millis)
                } else {
                    existing.count += 1
                    if (millis > existing.latestMillis) existing.latestMillis = millis
                }
            }
            val candidates = grouped.values
                .map { SpeciesCandidate(it.key, it.name, it.count, it.latestMillis) }
                .sortedWith(
                    compareByDescending<SpeciesCandidate> { it.count }
                        .thenByDescending { it.latestMillis }
                        .thenBy { it.key },
                )
            return FilterIndex(
                sourceCatches = catches.toList(),
                timestamps = timestamps,
                growthMarks = marks,
                speciesCandidates = candidates,
                speciesNamesByKey = candidates.associate { it.key to it.name },
                nowMillis = nowMillis,
                timeZoneId = timeZone.id,
            )
        }

        /** Active dimension count `0..5` for the top-bar badge (`query` / open state excluded). */
        fun activeDimensionCount(filter: MyCatchesFilterState): Int {
            var count = 0
            if (filter.speciesIds.isNotEmpty()) count++
            if (filter.timeRange != CatchTimeRange.All ||
                filter.customStartDate != null ||
                filter.customEndDate != null
            ) {
                count++
            }
            if (filter.lengthRange != CatchLengthRange.All ||
                filter.customLengthMinCm != null ||
                filter.customLengthMaxCm != null
            ) {
                count++
            }
            if (filter.weightRange != CatchWeightRange.All ||
                filter.customWeightMinKg != null ||
                filter.customWeightMaxKg != null
            ) {
                count++
            }
            if (filter.specialMarks.isNotEmpty()) count++
            return count
        }

        fun clearDimension(filter: MyCatchesFilterState, dimension: FilterDimension): MyCatchesFilterState =
            when (dimension) {
                FilterDimension.SPECIES -> filter.copy(speciesIds = emptySet())
                FilterDimension.TIME -> filter.copy(
                    timeRange = CatchTimeRange.All,
                    customStartDate = null,
                    customEndDate = null,
                )
                FilterDimension.LENGTH -> filter.copy(
                    lengthRange = CatchLengthRange.All,
                    customLengthMinCm = null,
                    customLengthMaxCm = null,
                )
                FilterDimension.WEIGHT -> filter.copy(
                    weightRange = CatchWeightRange.All,
                    customWeightMinKg = null,
                    customWeightMaxKg = null,
                )
                FilterDimension.MARKS -> filter.copy(specialMarks = emptySet())
            }
    }
}

internal fun formatDecimalTrim(value: Float): String =
    DecimalFormat("0.##").format(value.toDouble()).replace(',', '.')

fun formatMeasureRangeLabel(min: Float?, max: Float?, unit: String): String = when {
    min != null && max != null && min == max -> "${formatDecimalTrim(min)} $unit"
    min != null && max != null -> "${formatDecimalTrim(min)}–${formatDecimalTrim(max)} $unit"
    min != null -> "≥${formatDecimalTrim(min)} $unit"
    max != null -> "≤${formatDecimalTrim(max)} $unit"
    else -> "不限"
}

fun formatDotDate(isoDate: String): String = isoDate.replace('-', '.')

fun formatShortDateRange(startIso: String, endIso: String): String {
    if (startIso == endIso) return formatShortMonthDay(startIso)
    val sameYear = startIso.take(4) == endIso.take(4)
    return if (sameYear) {
        "${formatShortMonthDay(startIso)}–${formatShortMonthDay(endIso)}"
    } else {
        "${formatDotDate(startIso)}–${formatDotDate(endIso)}"
    }
}

private fun formatShortMonthDay(iso: String): String {
    val parts = iso.split('-')
    if (parts.size != 3) return formatDotDate(iso)
    val m = parts[1].toIntOrNull() ?: return formatDotDate(iso)
    val d = parts[2].toIntOrNull() ?: return formatDotDate(iso)
    return "$m.$d"
}

/** Natural-day inclusive day count between two `yyyy-MM-dd` strings using Calendar (API 24 safe). */
fun countInclusiveNaturalDays(
    startIso: String,
    endIso: String,
    timeZone: TimeZone = TimeZone.getDefault(),
): Int {
    if (!isValidCatchDate(startIso) || !isValidCatchDate(endIso)) return 0
    val s = if (startIso <= endIso) startIso else endIso
    val e = if (startIso <= endIso) endIso else startIso
    val sp = s.split('-').map { it.toInt() }
    val ep = e.split('-').map { it.toInt() }
    val cal = Calendar.getInstance(timeZone).apply {
        clear()
        set(sp[0], sp[1] - 1, sp[2], 12, 0, 0)
    }
    var count = 0
    while (count < 4000) {
        val cy = cal.get(Calendar.YEAR)
        val cm = cal.get(Calendar.MONTH) + 1
        val cd = cal.get(Calendar.DAY_OF_MONTH)
        count++
        if (cy == ep[0] && cm == ep[1] && cd == ep[2]) return count
        cal.add(Calendar.DAY_OF_MONTH, 1)
    }
    return count
}

/** Converts millis into local `yyyy-MM-dd` using explicit timezone (API 24 safe). */
fun epochMillisToIsoDate(
    millis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
): String {
    val cal = Calendar.getInstance(timeZone).apply { timeInMillis = millis }
    return "%04d-%02d-%02d".format(
        Locale.US,
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH),
    )
}

/** Builds a Monday-first calendar month grid (trailing/leading muted cells carry null iso). */
data class R4CalendarDayCell(
    val isoDate: String,
    val dayNumber: Int,
    val inMonth: Boolean,
    val isFuture: Boolean,
)

fun buildR4DatePickerMonth(
    year: Int,
    month: Int,
    todayIso: String,
    timeZone: TimeZone = TimeZone.getDefault(),
): List<R4CalendarDayCell> {
    val cal = Calendar.getInstance(timeZone).apply {
        clear()
        set(year, month - 1, 1, 12, 0, 0)
    }
    val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    val leading = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday == 0

    val prev = Calendar.getInstance(timeZone).apply {
        clear()
        set(year, month - 1, 1, 12, 0, 0)
        add(Calendar.MONTH, -1)
    }
    val prevDays = prev.getActualMaximum(Calendar.DAY_OF_MONTH)
    val prevY = prev.get(Calendar.YEAR)
    val prevM = prev.get(Calendar.MONTH) + 1

    val next = Calendar.getInstance(timeZone).apply {
        clear()
        set(year, month - 1, 1, 12, 0, 0)
        add(Calendar.MONTH, 1)
    }
    val nextY = next.get(Calendar.YEAR)
    val nextM = next.get(Calendar.MONTH) + 1

    val out = ArrayList<R4CalendarDayCell>(42)
    for (i in 1..leading) {
        val d = prevDays - leading + i
        val iso = "%04d-%02d-%02d".format(Locale.US, prevY, prevM, d)
        out.add(R4CalendarDayCell(iso, d, inMonth = false, isFuture = iso > todayIso))
    }
    for (d in 1..daysInMonth) {
        val iso = "%04d-%02d-%02d".format(Locale.US, year, month, d)
        out.add(R4CalendarDayCell(iso, d, inMonth = true, isFuture = iso > todayIso))
    }
    var nextDay = 1
    while (out.size % 7 != 0 || out.size < 35) {
        val iso = "%04d-%02d-%02d".format(Locale.US, nextY, nextM, nextDay)
        out.add(R4CalendarDayCell(iso, nextDay, inMonth = false, isFuture = iso > todayIso))
        nextDay++
    }
    return out
}

fun isMonthEntirelyInFuture(
    year: Int,
    month: Int,
    todayIso: String,
): Boolean {
    val firstDayIso = "%04d-%02d-01".format(Locale.US, year, month)
    return firstDayIso > todayIso
}

internal class FilterConfirmation(private val shown: Int?) {
    private var consumed = false

    fun accept(current: Int?): Boolean {
        if (consumed || current == null || current <= 0 || current != shown) return false
        consumed = true
        return true
    }
}
