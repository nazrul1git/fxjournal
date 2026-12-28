package com.nazrul.fxjournal.domain.calc

import kotlinx.datetime.DateTimeUnit
import com.nazrul.fxjournal.domain.model.DstRule
import com.nazrul.fxjournal.domain.model.TimeWindow
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** Bangladesh, GMT+6: the default time zone. */
const val DHAKA_OFFSET_MINUTES = 360

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

/** The calendar date at [offsetMinutes] from GMT. */
fun localDate(epochMillis: Long, offsetMinutes: Int = DHAKA_OFFSET_MINUTES): LocalDate =
    LocalDate.fromEpochDays((epochMillis + offsetMinutes * 60_000L).floorDiv(DAY_MILLIS).toInt())

fun localTime(epochMillis: Long, offsetMinutes: Int): LocalTime {
    val minutes = (epochMillis + offsetMinutes * 60_000L).mod(DAY_MILLIS) / 60_000L
    return LocalTime((minutes / 60).toInt(), (minutes % 60).toInt())
}

enum class DateFormat { DMY_SHORT, YMD, DMY, MDY, D_MON_Y }

private val shortMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

private fun two(value: Int) = value.toString().padStart(2, '0')

fun formatDate(date: LocalDate, format: DateFormat): String = when (format) {
    DateFormat.DMY_SHORT -> "${two(date.day)}/${two(date.month.number)}/${two(date.year % 100)}"
    DateFormat.YMD -> date.toString()
    DateFormat.DMY -> "${two(date.day)}/${two(date.month.number)}/${date.year}"
    DateFormat.MDY -> "${two(date.month.number)}/${two(date.day)}/${date.year}"
    DateFormat.D_MON_Y -> "${date.day} ${shortMonths[date.month.number - 1]} ${date.year}"
}

fun formatTime(time: LocalTime, use24Hour: Boolean): String = if (use24Hour) {
    "${two(time.hour)}:${two(time.minute)}"
} else {
    "${(time.hour + 11) % 12 + 1}:${two(time.minute)} ${if (time.hour < 12) "AM" else "PM"}"
}

/** "+6", "6", "-3.5" or "+5:30" (an optional "GMT" in front) as minutes; null if not a GMT offset. */
fun parseGmtOffset(text: String): Int? {
    val clean = text.trim().uppercase().removePrefix("GMT").removePrefix("UTC").trim()
    val match = Regex("([+-]?)(\\d{1,2})(?:([:.])(\\d{1,2}))?").matchEntire(clean) ?: return null
    val (sign, hours, separator, rest) = match.destructured
    val extra = when (separator) {
        ":" -> rest.toInt().takeIf { it < 60 } ?: return null
        "." -> "0.$rest".toDouble().times(60).toInt()
        else -> 0
    }
    val minutes = (hours.toInt() * 60 + extra) * if (sign == "-") -1 else 1
    return minutes.takeIf { it in -720..840 }
}

fun formatGmtOffset(minutes: Int): String {
    val size = if (minutes < 0) -minutes else minutes
    val rest = if (size % 60 == 0) "" else ":${two(size % 60)}"
    return "GMT${if (minutes < 0) "-" else "+"}${size / 60}$rest"
}

fun LocalDate.startOfWeek(): LocalDate = minus(dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

/** US summer time: from the second Sunday of March until the first Sunday of November. */
fun isUsSummerTime(date: LocalDate): Boolean {
    fun firstSunday(month: Int): LocalDate {
        val first = LocalDate(date.year, month, 1)
        return first.plus(DayOfWeek.SUNDAY.isoDayNumber - first.dayOfWeek.isoDayNumber, DateTimeUnit.DAY)
    }
    return date >= firstSunday(3).plus(7, DateTimeUnit.DAY) && date < firstSunday(11)
}

private fun sunday(year: Int, month: Int, number: Int): LocalDate {
    val first = LocalDate(year, month, 1)
    return first.plus((7 - first.dayOfWeek.isoDayNumber) % 7 + 7 * (number - 1), DateTimeUnit.DAY)
}

/** UK summer time: from the last Sunday of March until the last Sunday of October. */
fun isUkSummerTime(date: LocalDate): Boolean {
    fun lastSunday(month: Int) = LocalDate(date.year, month, 31).let { it.minus(it.dayOfWeek.isoDayNumber % 7, DateTimeUnit.DAY) }
    return date >= lastSunday(3) && date < lastSunday(10)
}

/** Sydney summer time: from the first Sunday of October until the first Sunday of April. */
fun isAustraliaSummerTime(date: LocalDate): Boolean =
    date >= sunday(date.year, 10, 1) || date < sunday(date.year, 4, 1)

/** AUTO follows the calendar; the others force northern summer or winter. */
enum class DstMode { AUTO, SUMMER, WINTER }

/** Minutes to add to a winter time of [rule] on [date]. */
fun dstShift(rule: DstRule, date: LocalDate, mode: DstMode): Int {
    val earlier = when (rule) {
        DstRule.NONE -> false
        DstRule.US -> mode == DstMode.SUMMER || (mode == DstMode.AUTO && isUsSummerTime(date))
        DstRule.UK -> mode == DstMode.SUMMER || (mode == DstMode.AUTO && isUkSummerTime(date))
        DstRule.AUSTRALIA -> mode == DstMode.WINTER || (mode == DstMode.AUTO && isAustraliaSummerTime(date))
    }
    return if (earlier) -60 else 0
}

/** A session's start and end on [date], shown at [offsetMinutes] from GMT. */
fun sessionTimes(window: TimeWindow, date: LocalDate, offsetMinutes: Int, mode: DstMode): Pair<LocalTime, LocalTime> {
    fun at(base: Int): LocalTime {
        val minutes = (base + dstShift(window.dst, date, mode) + offsetMinutes - DHAKA_OFFSET_MINUTES).mod(24 * 60)
        return LocalTime(minutes / 60, minutes % 60)
    }
    return at(window.start) to at(window.end)
}

/** The hours two sessions share, from their shown start and end times; null if they never meet. */
fun overlapTimes(first: Pair<LocalTime, LocalTime>, second: Pair<LocalTime, LocalTime>): Pair<LocalTime, LocalTime>? {
    val day = 24 * 60
    fun range(times: Pair<LocalTime, LocalTime>): Pair<Int, Int> {
        val start = times.first.hour * 60 + times.first.minute
        val end = times.second.hour * 60 + times.second.minute
        return start to start + (end - start).mod(day)
    }
    val (start, end) = range(first)
    val (otherStart, otherEnd) = range(second)
    // The second session may fall a day before or after the first on the clock.
    for (shift in listOf(0, day, -day)) {
        val from = maxOf(start, otherStart + shift)
        val to = minOf(end, otherEnd + shift)
        if (from < to) {
            return LocalTime(from % day / 60, from % 60) to LocalTime(to % day / 60, to % 60)
        }
    }
    return null
}

private val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)

/** The forex week: nothing that would start on a Saturday or Sunday (Bangladesh time) runs. */
fun isRunning(window: TimeWindow, epochMillis: Long, mode: DstMode): Boolean {
    val today = localDate(epochMillis)
    val now = localTime(epochMillis, DHAKA_OFFSET_MINUTES).let { it.hour * 60 + it.minute }
    // A window that runs past midnight may have started yesterday.
    return listOf(today, today.minus(1, DateTimeUnit.DAY)).any { day ->
        val shift = dstShift(window.dst, day, mode)
        val start = window.start + shift
        val length = (window.end - window.start).mod(24 * 60)
        val since = now - start + if (day == today) 0 else 24 * 60
        day.dayOfWeek !in weekend && since >= 0 && since < length
    }
}

/** True on Saturday and Sunday in Bangladesh, apart from sessions still running from Friday. */
fun isWeekend(epochMillis: Long): Boolean = localDate(epochMillis).dayOfWeek in weekend

/** "7:00 PM", "19:00" or "7" as minutes after midnight; null if it is not a time. */
fun parseTime(text: String): Int? {
    val match = Regex("(\\d{1,2})(?::(\\d{2}))? ?(AM|PM)?").matchEntire(text.trim().uppercase()) ?: return null
    val (hourText, minuteText, half) = match.destructured
    var hour = hourText.toInt()
    val minute = minuteText.ifEmpty { "0" }.toInt()
    if (half.isNotEmpty()) {
        if (hour !in 1..12) return null
        hour = hour % 12 + if (half == "PM") 12 else 0
    }
    return if (hour in 0..23 && minute in 0..59) hour * 60 + minute else null
}
