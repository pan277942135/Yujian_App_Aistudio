package com.yujian.ai.ui.recorddate.journal

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import com.yujian.ai.ui.recorddate.*
import java.security.MessageDigest
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

internal fun scopeDigest(parts: Iterable<String>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (value in parts) digest.update(("${value.length}:$value").toByteArray())
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal class JournalDay(dataset: R3CalendarDataset, val key: String) {
    val rows = dataset.recordsByDayKey.getValue(key)
    val first = rows.first()
    val layout = when (rows.size) { 1 -> "solo"; 2 -> "compact"; else -> "spread" }
    val species = rows.mapNotNull { it.confirmedSpeciesKey }.distinct().size
    private val dates = dataset.recordsByDayKey.keys.sorted()
    val previous = dates.lastOrNull { it < key }
    val following = dates.firstOrNull { it > key }
    val week: List<String>
    val weekday: Int
    init {
        val date = Calendar.getInstance(TimeZone.getTimeZone(dataset.timeZoneId)).apply {
            clear()
            set(first.year, first.month - 1, first.day, 12, 0)
        }
        weekday = (date.get(Calendar.DAY_OF_WEEK) + 5) % 7
        date.add(Calendar.DATE, -weekday)
        week = List(7) {
            val day = "%04d-%02d-%02d".format(Locale.US, date.get(Calendar.YEAR), date.get(Calendar.MONTH)+1, date.get(Calendar.DATE))
            date.add(Calendar.DATE, 1)
            day
        }
    }
    val rail = week.filter { it in dataset.recordsByDayKey }
    val previousWeek = dates.lastOrNull { it < week.first() }
    val nextWeek = dates.firstOrNull { it > week.last() }
    private val month = buildR3PeriodSnapshot(dataset, RecordCalendarViewMode.MONTH, first.year, first.month)
    val peak = month.dayPiles[month.peak.targetDay]?.dayKey
    val peaks = rail.map { it.take(7) }.distinct().mapNotNull { ym ->
        val date = dataset.recordsByYearMonth[ym]?.firstOrNull() ?: return@mapNotNull null
        if (ym == first.yearMonthKey) peak else {
            val other = buildR3PeriodSnapshot(dataset, RecordCalendarViewMode.MONTH, date.year, date.month)
            other.dayPiles[other.peak.targetDay]?.dayKey
        }
    }.toSet()
    val front = month.dayPiles[first.day]?.frontCover
    val fan = month.peak.fanRecords.let { it.getOrNull(1) ?: it.firstOrNull() }
    fun origin(envelope: Boolean) = if (envelope && key == peak) fan else front
    fun index(id: String?) = rows.indexOfFirst { it.id == id }.coerceAtLeast(0)
}

internal enum class Part { Photo, Sticker, Front, Fan }

internal class JournalState(val identity: String) {
    var day by mutableStateOf("")
    var original = ""
    var peak = false
    var originId = ""
    var focus = ""
    var part = Part.Photo
    var firstId = ""
    var offset = 0
    var inDetail = false
    var scene by mutableStateOf(Scene.Idle)
    var previous by mutableStateOf<JournalDay?>(null)
    var elapsed by mutableIntStateOf(0)
    val active get() = day.isNotEmpty()
    fun select(target: JournalDay, envelope: Boolean, old: JournalDay? = null) {
        if (target.key == day || (old != null && scene != Scene.Idle)) return
        if (old == null) {
            original = target.key
            peak = envelope
            originId = target.origin(peak)?.id.orEmpty()
        }
        previous = old
        focus = if (old == null) originId else ""
        day = target.key
        firstId = ""
        offset = 0
        elapsed = 0
        scene = if (old == null) Scene.Open else Scene.Switch
    }
    fun settle() {
        if (scene == Scene.Close) day = ""
        scene = Scene.Idle
        previous = null
        inDetail = false
    }
    companion object {
        fun saver(expected: String) = listSaver<JournalState, Any>(
            save = { listOf(it.identity,it.day,it.original,it.peak,it.originId,it.focus,it.part.name,it.firstId,it.offset,it.inDetail) },
            restore = { saved ->
                JournalState(expected).apply {
                    if (saved[0] == expected) {
                        day = saved[1] as String
                        original = saved[2] as String
                        peak = saved[3] as Boolean
                        originId = saved[4] as String
                        focus = saved[5] as String
                        part = Part.valueOf(saved[6] as String)
                        firstId = saved[7] as String
                        offset = saved[8] as Int
                        inDetail = saved[9] as Boolean
                    }
                }
            },
        )
    }
}
