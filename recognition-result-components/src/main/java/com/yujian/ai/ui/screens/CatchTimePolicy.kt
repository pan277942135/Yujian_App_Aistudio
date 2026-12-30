package com.yujian.ai.ui.screens

import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

enum class TimeAxis { DAY, HOUR, MINUTE, YEAR, MONTH }
enum class TimeQuick(val label: String) { PHOTO("拍摄时间"), NOW("现在"), YESTERDAY("昨天") }
enum class TimePane { CLOCK, DAYS, YEARS }

fun trustedPhotoTime(source: String?, time: Long?): Long? = when (source) {
    "EXIF_DATETIME_ORIGINAL_OFFSET", "EXIF_DATETIME_ORIGINAL_DEVICE_ZONE",
    "CAMERA_CAPTURE_CALLBACK" -> time?.takeIf { it > 0 }
    else -> null
}

/** Wall fields, not an instant. UI months are always one-based. */
data class CatchMinute(val year: Int, val month: Int, val day: Int, val hour: Int, val minute: Int) :
    Comparable<CatchMinute> {
    val index get() = year * 12 + month - 1
    val dayCount get() = when (month) {
        2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }
    private val valid get() = year >= 1900 && month in 1..12 && day in 1..dayCount &&
        hour in 0..23 && minute in 0..59
    fun allowed(now: CatchMinute) = valid && this <= now
    override fun compareTo(other: CatchMinute) =
        compareValuesBy(this, other, { it.index }, { it.day }, { it.hour }, { it.minute })

    private fun civil() = GregorianCalendar(utc, Locale.US).apply {
        clear()
        isLenient = false
        set(year, month - 1, day, hour, minute, 0)
    }
    val weekday get() = (civil().get(Calendar.DAY_OF_WEEK) + 5) % 7
    val firstColumn get() = copy(day = 1).weekday
    val weeks get() = (firstColumn + dayCount + 6) / 7
    val dateKey get() = "%04d-%02d-%02d".format(Locale.US, year, month, day)
    fun sameDay(other: CatchMinute) = index == other.index && day == other.day

    /** UTC is only used for Gregorian field arithmetic. Resolve a real offset at commit.
     * A spring gap has no match. An overlap may have two, so try the input offset first. */
    fun instant(zone: TimeZone, preferred: Int? = null): Long? {
        if (!valid) return null
        val wall = civil().timeInMillis
        val near = wall - zone.rawOffset
        return listOfNotNull(preferred, zone.getOffset(near), zone.getOffset(near - 36 * 3600000L),
            zone.getOffset(near + 36 * 3600000L)).distinct()
            .firstOrNull { zone.getOffset(wall - it) == it }?.let { wall - it }
    }

    fun withMonth(i: Int): CatchMinute {
        val m = copy(year = i / 12, month = i % 12 + 1)
        return m.copy(day = minOf(day, m.dayCount))
    }

    fun shifted(axis: TimeAxis, count: Int): CatchMinute = when (axis) {
        TimeAxis.DAY -> fromCivil(civil().apply { add(Calendar.DAY_OF_MONTH, count) })
        TimeAxis.HOUR -> copy(hour = Math.floorMod(hour + count, 24))
        TimeAxis.MINUTE -> copy(minute = Math.floorMod(minute + count, 60))
        TimeAxis.MONTH -> withMonth(index + count)
        TimeAxis.YEAR -> withMonth(index + 12 * count)
    }

    fun move(axis: TimeAxis, count: Int, now: CatchMinute): CatchMinute {
        if (count == 0) return this
        val result = shifted(axis, count)
        if (result.year < 1900) return copy(year = 1900, month = 1, day = 1)
        return minOf(result, now)
    }

    fun quick(key: TimeQuick, now: CatchMinute, photo: CatchMinute?): CatchMinute = when (key) {
        TimeQuick.NOW -> now
        TimeQuick.PHOTO -> photo?.takeIf { it.allowed(now) } ?: this
        TimeQuick.YESTERDAY -> now.shifted(TimeAxis.DAY, -1).copy(hour = hour, minute = minute)
    }

    companion object {
        const val FIRST_MONTH = 1900 * 12
        private val utc = TimeZone.getTimeZone("UTC")
        private fun fromCivil(c: Calendar) = CatchMinute(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1,
            c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
        fun from(epoch: Long, zone: TimeZone) =
            fromCivil(GregorianCalendar(zone, Locale.US).apply { timeInMillis = epoch })
    }
}

data class TimeDraft(
    val value: CatchMinute,
    val visible: Int = value.index,
    val pane: TimePane = TimePane.CLOCK,
    val quick: TimeQuick? = null,
) {
    val canConfirm get() = visible == value.index && pane != TimePane.YEARS
    fun choose(time: CatchMinute, shortcut: TimeQuick? = null) = TimeDraft(time, time.index, pane, shortcut)
    fun browse(change: Int, now: CatchMinute) = copy(pane = TimePane.DAYS,
        visible = (visible + change).coerceIn(CatchMinute.FIRST_MONTH, now.index))
    fun enterYears(now: CatchMinute) = choose(minOf(value.withMonth(visible), now)).copy(pane = TimePane.YEARS)
}

class WheelTicket {
    private var generation = 0L
    fun start() = ++generation
    fun claim(ticket: Long): Boolean {
        if (generation != ticket) return false
        ++generation
        return true
    }
}

fun projectedSteps(rows: Float, rowsPerMs: Float, idleMs: Long): Int =
    (rows + if (idleMs < 85) (110 * rowsPerMs).coerceIn(-8f, 8f) else 0f).roundToInt()
