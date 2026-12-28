package com.nazrul.fxjournal.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** Every stored record has a UUID and the time of its last change (epoch milliseconds, UTC). */
interface Record {
    val id: String
    val updatedAt: Long
}

@Serializable enum class AccountType { USD, CENT }
@Serializable enum class Direction { BUY, SELL }
@Serializable enum class OrderType { BUY_LIMIT, SELL_LIMIT }
@Serializable enum class OrderStatus { PENDING, FILLED, CANCELLED, EXPIRED }
@Serializable enum class CashFlowType { DEPOSIT, WITHDRAWAL }

/** Amounts are in the account's own unit: dollars for USD, cents for CENT. */
@Serializable
data class Account(
    override val id: String,
    override val updatedAt: Long,
    val name: String,
    val startingBalance: Decimal,
    val type: AccountType,
) : Record

/** Planning fields shared by trades and limit orders. */
@Serializable
data class Plan(
    val date: LocalDate,
    val accountId: String,
    val pair: String,
    val timeframe: String,
    val session: String? = null,
    val entry: Decimal? = null,
    val stopLoss: Decimal? = null,
    val takeProfit: Decimal? = null,
    val lotSize: Decimal? = null,
    val setup: String = "",
    val mistakeTag: String? = null,
    val notes: String = "",
    val screenshotUrl: String? = null,
)

@Serializable
data class Trade(
    override val id: String,
    override val updatedAt: Long,
    val plan: Plan,
    val direction: Direction,
    /** Set once. Orders trades that share a date (drawdown and streaks). */
    val createdAt: Long,
    /** null means the trade is still open. */
    val profitLoss: Decimal? = null,
) : Record

@Serializable
data class LimitOrder(
    override val id: String,
    override val updatedAt: Long,
    val plan: Plan,
    val type: OrderType,
    val status: OrderStatus = OrderStatus.PENDING,
) : Record

@Serializable
data class CashFlow(
    override val id: String,
    override val updatedAt: Long,
    val date: LocalDate,
    val accountId: String,
    val type: CashFlowType,
    /** Always greater than zero; the sign comes from [type]. */
    val amount: Decimal,
) : Record

/** One row per date, pair and timeframe. */
@Serializable
data class Analysis(
    override val id: String,
    override val updatedAt: Long,
    val date: LocalDate,
    val pair: String,
    val timeframe: String,
    val trend: String? = null,
    val marketState: String? = null,
    val premiumDiscount: String? = null,
    val keyLevel: String = "",
    val liquidity: String = "",
    val orderBlockFvg: String = "",
    val bosMss: String = "",
    val action: String? = null,
    val chartUrl: String? = null,
    val notes: String = "",
) : Record

@Serializable
data class PriceRange(val high: Decimal? = null, val low: Decimal? = null)

/** One row per date and pair. */
@Serializable
data class DailyPlan(
    override val id: String,
    override val updatedAt: Long,
    val date: LocalDate,
    val pair: String,
    val htfBias: String? = null,
    val previousMonth: PriceRange = PriceRange(),
    val previousWeek: PriceRange = PriceRange(),
    val previousDay: PriceRange = PriceRange(),
    val asia: PriceRange = PriceRange(),
    val london: PriceRange = PriceRange(),
    val newYork: PriceRange = PriceRange(),
    val news: String = "",
    val dxyBias: String? = null,
    val smt: String? = null,
    val planA: String = "",
    val planB: String = "",
    val invalidation: String = "",
    val review: String? = null,
    val lesson: String = "",
) : Record

/** Which daylight saving rule moves a session. */
@Serializable enum class DstRule { NONE, US, UK, AUSTRALIA }

/** Minutes after midnight in Bangladesh time (GMT+6), as in winter (no US or UK summer time). */
@Serializable
data class TimeWindow(val name: String, val start: Int, val end: Int, val dst: DstRule = DstRule.NONE)

/** The daylight saving rule a session of this name follows; other names keep [otherwise]. */
fun dstRuleFor(name: String, otherwise: DstRule = DstRule.NONE): DstRule = when (name.trim().lowercase()) {
    "sydney" -> DstRule.AUSTRALIA
    "london" -> DstRule.UK
    "new york" -> DstRule.US
    else -> otherwise
}

private fun window(name: String, start: Int, end: Int, dst: DstRule) = TimeWindow(name, start * 60, end * 60, dst)

/** User-editable lists and preferences. Never removed by Reset. */
@Serializable
data class AppSettings(
    val lastAccountId: String? = null,
    val lastPair: String? = null,
    val pairs: List<String> = listOf(
        "XAUUSD", "EURUSD", "GBPUSD", "BTCUSD", "USDJPY", "XAGUSD",
        "NASDAQ", "USDCHF", "AUDUSD", "USDCAD", "NZDUSD", "GBPJPY",
    ),
    val analysisTimeframes: List<String> = listOf("M", "W", "D", "4H", "1H"),
    val tradeTimeframes: List<String> = listOf("M", "W", "D", "4H", "1H", "15m", "5m"),
    val trends: List<String> = listOf("Bullish", "Bearish", "Range"),
    val marketStates: List<String> = listOf(
        "FVG", "iFVG", "Consolidation", "Possible Reversal", "Breakout", "Breaker", "Order Block",
    ),
    val actions: List<String> = listOf("Look for Buys", "Look for Sells", "Wait", "No Trade"),
    val premiumDiscount: List<String> = listOf("Premium", "Discount", "Equilibrium"),
    val smt: List<String> = listOf("Yes", "No"),
    val reviews: List<String> = listOf("Yes", "Partial", "No"),
    val mistakeTags: List<String> = listOf(
        "Good trade", "FOMO", "Early exit", "Revenge trade", "Moved SL",
        "Overtrading", "Late entry", "No setup",
    ),
    // As on myfxbook.com/market-hours. Sydney's entry is its standard time; its summer time falls in the northern winter.
    val marketSessions: List<TimeWindow> = listOf(
        window("Sydney", 3, 12, DstRule.AUSTRALIA),
        window("Tokyo", 6, 15, DstRule.NONE),
        window("London", 14, 23, DstRule.UK),
        window("New York", 19, 4, DstRule.US),
    ),
) {
    /** The trade form's Session choices. */
    val sessions: List<String> get() = marketSessions.map { it.name }.distinct()
}

/** The content of one backup file or local snapshot. */
@Serializable
data class AppData(
    val accounts: List<Account> = emptyList(),
    val trades: List<Trade> = emptyList(),
    val orders: List<LimitOrder> = emptyList(),
    val cashFlows: List<CashFlow> = emptyList(),
    val analyses: List<Analysis> = emptyList(),
    val dailyPlans: List<DailyPlan> = emptyList(),
    val settings: AppSettings = AppSettings(),
) {
    /** An empty database must never be auto-uploaded. Settings alone do not count. */
    val isEmpty: Boolean
        get() = accounts.isEmpty() && trades.isEmpty() && orders.isEmpty() &&
            cashFlows.isEmpty() && analyses.isEmpty() && dailyPlans.isEmpty()
}

@Serializable
data class Backup(
    val schemaVersion: Int,
    val createdAt: Long,
    val deviceName: String,
    val recordCounts: Map<String, Int>,
    /** SHA-256 of the encoded [data]. */
    val checksum: String,
    val data: AppData,
)
