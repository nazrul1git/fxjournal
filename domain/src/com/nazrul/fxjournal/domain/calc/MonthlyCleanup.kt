package com.nazrul.fxjournal.domain.calc

import com.nazrul.fxjournal.domain.model.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

/** "2026-12". Text order is date order. */
fun monthKey(date: LocalDate): String = "${date.year}-${date.month.number.toString().padStart(2, '0')}"

fun monthStart(date: LocalDate): LocalDate = LocalDate(date.year, date.month.number, 1)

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
