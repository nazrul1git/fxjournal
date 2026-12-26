package com.nazrul.fxjournal.domain.calc

import com.nazrul.fxjournal.domain.model.Decimal
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** A report row covering [start] to [end], both included. */
data class PeriodRow(val start: LocalDate, val end: LocalDate, val stats: Stats)

private fun row(trades: List<ClosedTrade>, start: LocalDate, next: LocalDate) = PeriodRow(
    start = start,
    end = next.minus(1, DateTimeUnit.DAY),
    stats = statistics(trades.filter { it.date >= start && it.date < next }),
)

/** Monday to Sunday, oldest first, ending with the week of [today]. */
fun weeklyReport(trades: List<ClosedTrade>, today: LocalDate, weeks: Int = 12): List<PeriodRow> =
    (weeks - 1 downTo 0).map {
        val start = today.startOfWeek().minus(it * 7, DateTimeUnit.DAY)
        row(trades, start, start.plus(7, DateTimeUnit.DAY))
    }

fun monthlyReport(trades: List<ClosedTrade>, today: LocalDate, months: Int = 12): List<PeriodRow> {
    val current = LocalDate(today.year, today.month.number, 1)
    return (months - 1 downTo 0).map {
        val start = current.minus(it, DateTimeUnit.MONTH)
        row(trades, start, start.plus(1, DateTimeUnit.MONTH))
    }
}

fun yearlyReport(trades: List<ClosedTrade>, today: LocalDate, years: Int = 5): List<PeriodRow> =
    (years - 1 downTo 0).map {
        val start = LocalDate(today.year - it, 1, 1)
        row(trades, start, LocalDate(start.year + 1, 1, 1))
    }

data class DayTotal(val date: LocalDate, val profit: Decimal)

data class CalendarMonth(
    /** Only days with closed trades. */
    val days: List<DayTotal>,
    /** Keyed by the Monday of the week. Only days inside the month are added. */
    val weekTotals: Map<LocalDate, Decimal>,
    val tradingDays: Int,
    val greenDays: Int,
    val redDays: Int,
    val bestDay: DayTotal?,
    val worstDay: DayTotal?,
)

fun calendarMonth(trades: List<ClosedTrade>, year: Int, month: Int): CalendarMonth {
    val days = trades
        .filter { it.date.year == year && it.date.month.number == month }
        .groupBy { it.date }
        .map { (date, list) -> DayTotal(date, list.map { it.profit }.total()) }
        .sortedBy { it.date }
    return CalendarMonth(
        days = days,
        weekTotals = days.groupBy { it.date.startOfWeek() }.mapValues { (_, list) -> list.map { it.profit }.total() },
        tradingDays = days.size,
        greenDays = days.count { it.profit > Decimal.ZERO },
        redDays = days.count { it.profit < Decimal.ZERO },
        bestDay = days.maxByOrNull { it.profit },
        worstDay = days.minByOrNull { it.profit },
    )
}
