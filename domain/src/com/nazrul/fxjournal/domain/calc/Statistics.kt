package com.nazrul.fxjournal.domain.calc

import com.nazrul.fxjournal.domain.model.Account
import com.nazrul.fxjournal.domain.model.CashFlow
import com.nazrul.fxjournal.domain.model.CashFlowType
import com.nazrul.fxjournal.domain.model.Decimal
import com.nazrul.fxjournal.domain.model.Trade
import kotlinx.datetime.LocalDate

/** A closed trade with its P/L in USD. */
data class ClosedTrade(val trade: Trade, val profit: Decimal) {
    val date: LocalDate get() = trade.plan.date
    val result: TradeResult
        get() = when {
            profit > Decimal.ZERO -> TradeResult.WIN
            profit < Decimal.ZERO -> TradeResult.LOSS
            else -> TradeResult.BREAKEVEN
        }
}

/**
 * Closed trades of the given accounts, oldest first. Open trades and trades of other accounts are left out.
 * Pass one account to filter, or all of them for "All".
 */
fun closedTrades(trades: List<Trade>, accounts: List<Account>): List<ClosedTrade> {
    val types = accounts.associate { it.id to it.type }
    return trades
        .mapNotNull { trade ->
            val type = types[trade.plan.accountId] ?: return@mapNotNull null
            val profit = trade.profitLoss ?: return@mapNotNull null
            ClosedTrade(trade, profit.toUsd(type))
        }
        .sortedWith(compareBy({ it.date }, { it.trade.createdAt }, { it.trade.id }))
}

data class Stats(
    val trades: Int,
    val wins: Int,
    val losses: Int,
    val breakevens: Int,
    val netProfit: Decimal,
    val grossProfit: Decimal,
    /** Zero or negative. */
    val grossLoss: Decimal,
    /** 0.0 to 1.0; null without closed trades. */
    val winRate: Double?,
    /** null when there is no loss. */
    val profitFactor: Double?,
    /** Zero or positive. */
    val maxDrawdown: Decimal,
    val maxWinStreak: Int,
    val maxLossStreak: Int,
    val averageWin: Decimal?,
    /** Negative. */
    val averageLoss: Decimal?,
    val averageRiskReward: Double?,
)

/** [trades] must be oldest first, as [closedTrades] returns them. */
fun statistics(trades: List<ClosedTrade>): Stats {
    val wins = trades.filter { it.result == TradeResult.WIN }.map { it.profit }
    val losses = trades.filter { it.result == TradeResult.LOSS }.map { it.profit }
    val grossProfit = wins.total()
    val grossLoss = losses.total()
    val ratios = trades.mapNotNull {
        with(it.trade.plan) { plannedRiskReward(entry, stopLoss, takeProfit) }
    }
    return Stats(
        trades = trades.size,
        wins = wins.size,
        losses = losses.size,
        breakevens = trades.size - wins.size - losses.size,
        netProfit = grossProfit + grossLoss,
        grossProfit = grossProfit,
        grossLoss = grossLoss,
        winRate = if (trades.isEmpty()) null else wins.size.toDouble() / trades.size,
        profitFactor = ratio(grossProfit, -grossLoss),
        maxDrawdown = maxDrawdown(trades.map { it.profit }),
        maxWinStreak = longestStreak(trades, TradeResult.WIN),
        maxLossStreak = longestStreak(trades, TradeResult.LOSS),
        averageWin = wins.averageOrNull(),
        averageLoss = losses.averageOrNull(),
        averageRiskReward = if (ratios.isEmpty()) null else ratios.average(),
    )
}

/** Largest drop from the running peak of cumulative P/L, measured after each trade. The peak starts at 0. */
fun maxDrawdown(profits: List<Decimal>): Decimal {
    var equity = Decimal.ZERO
    var peak = Decimal.ZERO
    var worst = Decimal.ZERO
    for (profit in profits) {
        equity += profit
        if (equity > peak) peak = equity
        if (peak - equity > worst) worst = peak - equity
    }
    return worst
}

private fun longestStreak(trades: List<ClosedTrade>, result: TradeResult): Int {
    var current = 0
    var longest = 0
    for (trade in trades) {
        current = if (trade.result == result) current + 1 else 0
        longest = maxOf(longest, current)
    }
    return longest
}

/** Starting balance + closed P/L + signed cash flows, in USD, up to and including [upTo]. */
fun balance(
    accounts: List<Account>,
    trades: List<Trade>,
    cashFlows: List<CashFlow>,
    upTo: LocalDate? = null,
): Decimal {
    val types = accounts.associate { it.id to it.type }
    val start = accounts.map { it.startingBalance.toUsd(it.type) }.total()
    val profit = closedTrades(trades, accounts).filter { upTo == null || it.date <= upTo }.map { it.profit }.total()
    val flows = cashFlows
        .filter { upTo == null || it.date <= upTo }
        .mapNotNull { flow ->
            val type = types[flow.accountId] ?: return@mapNotNull null
            val amount = flow.amount.toUsd(type)
            if (flow.type == CashFlowType.DEPOSIT) amount else -amount
        }
        .total()
    return start + profit + flows
}

/** Net P/L / starting balance; null when the starting balance is zero. Cash flows are not P/L. */
fun returnOnStart(netProfit: Decimal, accounts: List<Account>): Double? =
    ratio(netProfit, accounts.map { it.startingBalance.toUsd(it.type) }.total())

data class EquityPoint(val date: LocalDate, val cumulativeProfit: Decimal)

fun equityCurve(trades: List<ClosedTrade>): List<EquityPoint> {
    var equity = Decimal.ZERO
    return trades.map {
        equity += it.profit
        EquityPoint(it.date, equity)
    }
}

/** Rows for the pair, session and mistake tag tables. */
fun <K> statisticsBy(trades: List<ClosedTrade>, key: (ClosedTrade) -> K): Map<K, Stats> =
    trades.groupBy(key).mapValues { statistics(it.value) }
