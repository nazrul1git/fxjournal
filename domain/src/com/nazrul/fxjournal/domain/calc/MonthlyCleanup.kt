package com.nazrul.fxjournal.domain.calc

import com.nazrul.fxjournal.domain.model.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus

/** When the clean-up runs: day [day] of every [everyMonths] months. */
data class CleanupSchedule(val day: Int = 1, val everyMonths: Int = 1) {
    init {
        require(day in 1..31 && everyMonths in 1..12)
    }

    /** Day [day] of the month [months] after [from]'s month, or its last day if it is shorter. */
    private fun dayIn(from: LocalDate, months: Int): LocalDate {
        val first = LocalDate(from.year, from.month.number, 1).plus(months, DateTimeUnit.MONTH)
        val last = first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY).day
        return LocalDate(first.year, first.month.number, minOf(day, last))
    }

    /** The first scheduled date of a run that was last done (or switched on) on [done]. */
    fun nextAfter(done: LocalDate): LocalDate =
        dayIn(done, if (dayIn(done, 0) > done) everyMonths - 1 else everyMonths)

    /** The latest scheduled day that is not after [today]. Older records are removed. */
    fun cutoff(today: LocalDate): LocalDate =
        dayIn(today, 0).let { if (it <= today) it else dayIn(today, -1) }
}

/**
 * The data after removing everything dated before [cutoff]. Each account's closing balance becomes
 * its starting balance, in the account's own unit. Open trades and pending orders are kept.
 */
fun AppData.cleanedBefore(cutoff: LocalDate, now: Long): AppData {
    val closed = trades.filter { it.profitLoss != null && it.plan.date < cutoff }.toSet()
    val oldFlows = cashFlows.filter { it.date < cutoff }.toSet()
    return copy(
        accounts = accounts.map { account ->
            val profit = closed.filter { it.plan.accountId == account.id }.mapNotNull { it.profitLoss }
            val flows = oldFlows.filter { it.accountId == account.id }
                .map { if (it.type == CashFlowType.DEPOSIT) it.amount else -it.amount }
            val change = (profit + flows).total()
            if (change == Decimal.ZERO) account
            else account.copy(startingBalance = account.startingBalance + change, updatedAt = now)
        },
        trades = trades.filterNot { it in closed },
        orders = orders.filterNot { it.plan.date < cutoff && it.status != OrderStatus.PENDING },
        cashFlows = cashFlows.filterNot { it in oldFlows },
        analyses = analyses.filterNot { it.date < cutoff },
        dailyPlans = dailyPlans.filterNot { it.date < cutoff },
    )
}
