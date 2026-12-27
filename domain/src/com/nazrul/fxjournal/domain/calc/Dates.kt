package com.nazrul.fxjournal.domain.calc

import kotlinx.datetime.DateTimeUnit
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

enum class DateFormat { YMD, DMY, MDY, D_MON_Y }

private val shortMonths = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

private fun two(value: Int) = value.toString().padStart(2, '0')

fun formatDate(date: LocalDate, format: DateFormat): String = when (format) {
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

data class KillZone(val name: String, val start: LocalTime, val end: LocalTime)

/** Kill zones are fixed in Bangladesh time and converted to [offsetMinutes]. */
fun killZones(date: LocalDate, offsetMinutes: Int = DHAKA_OFFSET_MINUTES, autoDst: Boolean = true): List<KillZone> {
    // Without auto DST sync the winter (standard) times are used all year.
    val shift = if (autoDst && isUsSummerTime(date)) 1 else 0
    fun at(hour: Int): LocalTime {
        val minutes = ((hour - shift) * 60 + offsetMinutes - DHAKA_OFFSET_MINUTES).mod(24 * 60)
        return LocalTime(minutes / 60, minutes % 60)
    }
    fun zone(name: String, start: Int, end: Int) = KillZone(name, at(start), at(end))
    return listOf(
        zone("Asian KZ", 7, 11),
        zone("London KZ", 13, 16),
        zone("NY KZ", 18, 21),
        zone("London Close", 21, 23),
    )
}
