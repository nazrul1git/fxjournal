package com.nazrul.fxjournal.domain.calc

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

private const val DHAKA_OFFSET_MILLIS = 6 * 60 * 60 * 1000L
private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

/** Bangladesh is UTC+6 all year. */
fun dhakaDate(epochMillis: Long): LocalDate =
    LocalDate.fromEpochDays((epochMillis + DHAKA_OFFSET_MILLIS).floorDiv(DAY_MILLIS).toInt())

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

/** Kill zones in Bangladesh time. */
fun killZones(date: LocalDate): List<KillZone> {
    val shift = if (isUsSummerTime(date)) 1 else 0
    fun zone(name: String, start: Int, end: Int) = KillZone(name, LocalTime(start - shift, 0), LocalTime(end - shift, 0))
    return listOf(
        zone("Asian KZ", 7, 11),
        zone("London KZ", 13, 16),
        zone("NY KZ", 18, 21),
        zone("London Close", 21, 23),
    )
}
