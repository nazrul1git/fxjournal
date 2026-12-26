package com.nazrul.fxjournal.domain.calc

import com.nazrul.fxjournal.domain.model.Decimal
import com.nazrul.fxjournal.domain.model.Direction
import com.nazrul.fxjournal.domain.model.LimitOrder
import com.nazrul.fxjournal.domain.model.OrderType
import com.nazrul.fxjournal.domain.model.Trade
import kotlinx.datetime.LocalDate

enum class TradeResult { WIN, LOSS, BREAKEVEN }

/** null means the trade is still open. */
fun Trade.result(): TradeResult? {
    val value = profitLoss ?: return null
    return when {
        value > Decimal.ZERO -> TradeResult.WIN
        value < Decimal.ZERO -> TradeResult.LOSS
        else -> TradeResult.BREAKEVEN
    }
}

/** |TP - entry| / |entry - SL|, or null if a price is missing or entry equals SL. */
fun plannedRiskReward(entry: Decimal?, stopLoss: Decimal?, takeProfit: Decimal?): Double? {
    if (entry == null || stopLoss == null || takeProfit == null || entry == stopLoss) return null
    return kotlin.math.abs((takeProfit - entry).raw.toDouble()) / kotlin.math.abs((entry - stopLoss).raw.toDouble())
}

/** The trade created when a limit order is filled. [today] is the date in Bangladesh. */
fun LimitOrder.toFilledTrade(tradeId: String, today: LocalDate, now: Long): Trade = Trade(
    id = tradeId,
    updatedAt = now,
    plan = plan.copy(date = today),
    direction = if (type == OrderType.BUY_LIMIT) Direction.BUY else Direction.SELL,
    createdAt = now,
)
