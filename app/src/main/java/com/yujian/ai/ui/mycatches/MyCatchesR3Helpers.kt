package com.yujian.ai.ui.mycatches

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yujian.ai.catches.RemoteCatch
import java.util.Calendar
import java.util.Locale

/** Width-responsive rail and card geometry aligned to R3 `visual/tokens.json`. */
data class MyCatchesRailMetrics(
    val isCompact: Boolean,
    val railCenterX: Dp,
    val cardStartX: Dp,
    val cardEndInset: Dp,
    val photoWidth: Dp,
    val photoHeight: Dp,
    val nameFontSizeSp: Float,
    val measureFontSizeSp: Float,
    val unitFontSizeSp: Float,
) {
    val dateColumnWidth: Dp get() = (railCenterX - 16.dp).coerceAtLeast(30.dp)
    val dateStartPadding: Dp get() = (railCenterX - dateColumnWidth - 10.dp).coerceAtLeast(4.dp)
    val dateToCardGap: Dp get() = (cardStartX - dateStartPadding - dateColumnWidth).coerceAtLeast(14.dp)
}

fun resolveMyCatchesRailMetrics(
    containerWidthDp: Float,
    fontScale: Float = 1f,
): MyCatchesRailMetrics {
    val compact = containerWidthDp < 360f
    val fontExtraDp = ((fontScale - 1f).coerceAtLeast(0f) * 14f).coerceAtMost(8f)
    return if (compact) {
        MyCatchesRailMetrics(
            isCompact = true,
            railCenterX = 48.dp + fontExtraDp.dp,
            cardStartX = 58.dp + fontExtraDp.dp,
            cardEndInset = 10.dp,
            photoWidth = 78.dp,
            photoHeight = 64.dp,
            nameFontSizeSp = 16f,
            measureFontSizeSp = 14f,
            unitFontSizeSp = 12f,
        )
    } else {
        MyCatchesRailMetrics(
            isCompact = false,
            railCenterX = 68.dp + fontExtraDp.dp,
            cardStartX = 79.dp + fontExtraDp.dp,
            cardEndInset = 12.dp,
            photoWidth = 104.dp,
            photoHeight = 82.dp,
            nameFontSizeSp = 18f,
            measureFontSizeSp = 15f,
            unitFontSizeSp = 13f,
        )
    }
}

/** Resolved day-rail display values; never emits English month abbreviations or fake weekdays. */
data class DayRailDateDisplay(
    val dayText: String,
    val weekdayText: String?,
    val accessibilityLabel: String,
)

fun resolveDayRailDate(day: MyCatchesDayGroup): DayRailDateDisplay {
    val timestamp = day.catches.firstOrNull()?.let(::resolveCatchTimestamp)
    if (timestamp == null || !timestamp.isKnown) {
        return DayRailDateDisplay(
            dayText = "—",
            weekdayText = null,
            accessibilityLabel = "日期未知",
        )
    }
    val dayOfWeek = Calendar.getInstance().apply { timeInMillis = timestamp.millis ?: 0L }.get(Calendar.DAY_OF_WEEK)
    val weekday = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")[dayOfWeek - 1]
    return DayRailDateDisplay(
        dayText = "%02d".format(Locale.US, timestamp.day),
        weekdayText = weekday,
        accessibilityLabel = "${timestamp.year}年${timestamp.month}月${timestamp.day}日 $weekday",
    )
}

/** Formats a trusted catch time (HH:mm), returning null when the catch timestamp is unknown. */
fun trustedCatchTimeLabel(record: RemoteCatch): String? {
    val timestamp = resolveCatchTimestamp(record)
    val millis = timestamp.takeIf { it.isKnown }?.millis ?: return null
    val calendar = Calendar.getInstance().apply { timeInMillis = millis }
    return "%02d:%02d".format(
        Locale.US,
        calendar.get(Calendar.HOUR_OF_DAY),
        calendar.get(Calendar.MINUTE),
    )
}

/** Secondary line plan for an archive row card without duplicate day location or orphan separators. */
data class ArchiveCardSecondaryLines(
    val measurement: String?,
    val location: String?,
    val timeFallback: String?,
)

fun resolveArchiveCardSecondaryLines(
    presentation: FishRecordPresentation,
    sharedDayLocation: String?,
    timeFallback: String?,
): ArchiveCardSecondaryLines {
    val nonDuplicateLocation = presentation.location?.takeUnless { loc ->
        sharedDayLocation != null && loc.equals(sharedDayLocation, ignoreCase = true)
    }
    val measurement = presentation.measurementLabel?.takeIf(String::isNotBlank)
    return if (measurement != null) {
        ArchiveCardSecondaryLines(
            measurement = measurement,
            location = nonDuplicateLocation,
            timeFallback = null,
        )
    } else if (nonDuplicateLocation != null) {
        ArchiveCardSecondaryLines(
            measurement = null,
            location = nonDuplicateLocation,
            timeFallback = null,
        )
    } else {
        ArchiveCardSecondaryLines(
            measurement = null,
            location = null,
            timeFallback = timeFallback?.takeIf(String::isNotBlank),
        )
    }
}

/** Groups available archive months by year descending; unknown-date bucket is placed last. */
data class ArchiveYearMonthSection(
    val yearLabel: String?,
    val months: List<MyCatchesMonthGroup>,
)

fun groupMonthsByYearDescending(monthGroups: List<MyCatchesMonthGroup>): List<ArchiveYearMonthSection> {
    if (monthGroups.isEmpty()) return emptyList()
    val known = monthGroups.filter { it.key != "unknown" && it.key.length >= 4 }
    val unknown = monthGroups.filter { it.key == "unknown" || it.key.length < 4 }
    val sections = known
        .groupBy { it.key.substring(0, 4) }
        .entries
        .sortedByDescending { it.key }
        .map { (year, months) ->
            ArchiveYearMonthSection(
                yearLabel = "${year}年",
                months = months.sortedByDescending { it.key },
            )
        }
        .toMutableList()
    if (unknown.isNotEmpty()) {
        sections += ArchiveYearMonthSection(yearLabel = null, months = unknown)
    }
    return sections
}

/** Exact list item index for a given month header key, accounting for leading non-month items. */
fun resolveScrollIndexForMonthKey(
    leadingItemCount: Int,
    visibleMonthGroups: List<MyCatchesMonthGroup>,
    targetMonthKey: String,
): Int? {
    var cursor = leadingItemCount
    visibleMonthGroups.forEach { month ->
        if (month.key == targetMonthKey) return cursor
        cursor += 1 + month.days.size
    }
    return null
}

/** Returns how many months must be visible to include [targetMonthKey], or null if missing. */
fun resolveRequiredVisibleMonthCount(
    allMonthGroups: List<MyCatchesMonthGroup>,
    currentVisibleCount: Int,
    targetMonthKey: String,
): Int? {
    val index = allMonthGroups.indexOfFirst { it.key == targetMonthKey }
    if (index < 0) return null
    return maxOf(currentVisibleCount, index + 1)
}

/** Builds ordered LazyColumn item keys matching [MyScreen]'s main list layout. */
fun buildArchiveListItemKeys(
    leadingKeys: List<String>,
    visibleMonthGroups: List<MyCatchesMonthGroup>,
): List<String> = buildList {
    addAll(leadingKeys)
    visibleMonthGroups.forEach { month ->
        add("month-${month.key}")
        month.days.forEach { day -> add("day-${day.key}") }
    }
}

/** Resolves a saved (key, offset) back to a valid index after exiting search or changing filters. */
fun resolveRestoreScrollIndex(
    orderedKeys: List<String>,
    savedKey: String?,
    fallbackIndex: Int,
): Int {
    if (orderedKeys.isEmpty()) return 0
    if (savedKey != null) {
        val exact = orderedKeys.indexOf(savedKey)
        if (exact >= 0) return exact
    }
    return fallbackIndex.coerceIn(0, orderedKeys.lastIndex)
}

/** Optional scope passed from MyCatches to RecordCalendarScreen without changing Home default. */
data class MyCatchesCalendarScope(
    val year: Int,
    val month: Int,
    val filteredIds: Set<String>?,
    val isFiltered: Boolean,
    val anchorDayKey: String? = null,
    val anchorMonthKey: String? = null,
)

/** In-memory navigation bridge avoiding huge ID arrays inside Compose Navigation routes. */
object MyCatchesCalendarBridge {
    @Volatile
    private var pendingScope: MyCatchesCalendarScope? = null

    fun set(scope: MyCatchesCalendarScope?) {
        pendingScope = scope
    }

    fun current(): MyCatchesCalendarScope? = pendingScope

    fun clear() {
        pendingScope = null
    }
}

/** Selects the initial day for a scoped calendar view without ever leaking outside [dayMap]. */
fun resolveScopedCalendarInitialDay(
    dayMap: Map<String, List<RemoteCatch>>,
    scope: MyCatchesCalendarScope,
): Triple<Int, Int, Int>? {
    scope.anchorDayKey?.takeIf { it in dayMap }?.let { key ->
        return parseDayKey(key)
    }
    val monthPrefix = "%04d-%02d".format(Locale.US, scope.year, scope.month)
    dayMap.keys.filter { it.startsWith(monthPrefix) }.maxOrNull()?.let { key ->
        return parseDayKey(key)
    }
    return dayMap.keys.maxOrNull()?.let(::parseDayKey)
}

private fun parseDayKey(key: String): Triple<Int, Int, Int>? {
    val parts = key.split('-')
    if (parts.size != 3) return null
    val y = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    val d = parts[2].toIntOrNull() ?: return null
    return Triple(y, m, d)
}
