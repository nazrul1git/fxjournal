package com.nazrul.fxjournal.domain.csv

import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.DataGroup
import kotlinx.datetime.LocalDate

/** How to read dates like 03/04/2026. ISO dates are always accepted. */
enum class DateOrder { DAY_FIRST, MONTH_FIRST }

private val planColumns = listOf("Date", "Account", "Pair", "Timeframe", "Session", "Entry", "Stop loss", "Take profit", "Lot size", "Setup", "Mistake tag", "Notes", "Screenshot")
private val rangeNames = listOf("PMH", "PML", "PWH", "PWL", "PDH", "PDL", "Asia high", "Asia low", "London high", "London low", "NY high", "NY low")

fun columnsOf(group: DataGroup): List<String> = when (group) {
    DataGroup.TRADES -> planColumns + listOf("Direction", "Profit/Loss")
    DataGroup.ORDERS -> planColumns + listOf("Order type", "Status")
    DataGroup.CASH_FLOWS -> listOf("Date", "Account", "Type", "Amount")
    DataGroup.ANALYSES -> listOf("Date", "Pair", "Timeframe", "Trend", "Market state", "Premium/Discount", "Key level", "Liquidity", "OB/FVG", "BOS/MSS", "Action", "Chart link", "Notes")
    DataGroup.DAILY_PLANS -> listOf("Date", "Pair", "HTF bias") + rangeNames + listOf("News", "DXY bias", "SMT", "Plan A", "Plan B", "Invalidation", "Review", "Lesson")
}

fun requiredColumns(group: DataGroup): List<String> = when (group) {
    DataGroup.TRADES -> listOf("Date", "Pair", "Direction")
    DataGroup.ORDERS -> listOf("Date", "Pair", "Order type")
    DataGroup.CASH_FLOWS -> listOf("Date", "Type", "Amount")
    DataGroup.ANALYSES -> listOf("Date", "Pair", "Timeframe")
    DataGroup.DAILY_PLANS -> listOf("Date", "Pair")
}

private fun key(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

/** Matches file headers to columns by name, ignoring case, spaces and punctuation. */
fun guessMapping(group: DataGroup, header: List<String>): Map<String, Int> =
    columnsOf(group).mapNotNull { column ->
        val index = header.indexOfFirst { key(it) == key(column) }
        if (index >= 0) column to index else null
    }.toMap()

fun exportCsv(group: DataGroup, data: AppData): String {
    val accounts = data.accounts.associate { it.id to it.name }
    fun text(value: Any?) = value?.toString().orEmpty()
    fun plan(p: Plan) = listOf(
        p.date.toString(), accounts[p.accountId].orEmpty(), p.pair, p.timeframe, text(p.session), text(p.entry), text(p.stopLoss),
        text(p.takeProfit), text(p.lotSize), p.setup, text(p.mistakeTag), p.notes, text(p.screenshotUrl),
    )
    fun words(name: String) = name.split("_").joinToString(" ") { it.lowercase().replaceFirstChar(Char::uppercase) }
    val rows = when (group) {
        DataGroup.TRADES -> data.trades.sortedBy { it.plan.date }
            .map { plan(it.plan) + listOf(words(it.direction.name), text(it.profitLoss)) }
        DataGroup.ORDERS -> data.orders.sortedBy { it.plan.date }
            .map { plan(it.plan) + listOf(words(it.type.name), words(it.status.name)) }
        DataGroup.CASH_FLOWS -> data.cashFlows.sortedBy { it.date }
            .map { listOf(it.date.toString(), accounts[it.accountId].orEmpty(), words(it.type.name), it.amount.toString()) }
        DataGroup.ANALYSES -> data.analyses.sortedBy { it.date }.map {
            listOf(it.date.toString(), it.pair, it.timeframe, text(it.trend), text(it.marketState), text(it.premiumDiscount), it.keyLevel,
                it.liquidity, it.orderBlockFvg, it.bosMss, text(it.action), text(it.chartUrl), it.notes)
        }
        DataGroup.DAILY_PLANS -> data.dailyPlans.sortedBy { it.date }.map { p ->
            val ranges = listOf(p.previousMonth, p.previousWeek, p.previousDay, p.asia, p.london, p.newYork)
                .flatMap { listOf(text(it.high), text(it.low)) }
            listOf(p.date.toString(), p.pair, text(p.htfBias)) + ranges +
                listOf(p.news, text(p.dxyBias), text(p.smt), p.planA, p.planB, p.invalidation, text(p.review), p.lesson)
        }
    }
    return writeCsv(listOf(columnsOf(group)) + rows)
}

private val monthNames = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

fun parseDate(text: String, order: DateOrder): LocalDate? {
    val parts = text.trim().split("-", "/", ".", " ", ",").filter { it.isNotEmpty() }
    if (parts.size != 3) return null
    fun month(part: String) = part.toIntOrNull() ?: (monthNames.indexOf(part.take(3).lowercase()) + 1).takeIf { it > 0 }
    fun year(part: String) = part.toIntOrNull()?.let { if (part.length <= 2) 2000 + it else it }
    val (a, b, c) = parts
    val (y, m, d) = when {
        a.length == 4 -> Triple(year(a), month(b), c.toIntOrNull())
        a.toIntOrNull() == null -> Triple(year(c), month(a), b.toIntOrNull())
        b.toIntOrNull() == null || order == DateOrder.DAY_FIRST -> Triple(year(c), month(b), a.toIntOrNull())
        else -> Triple(year(c), month(a), b.toIntOrNull())
    }
    if (y == null || m == null || d == null) return null
    return runCatching { LocalDate(y, m, d) }.getOrNull()
}

/** Accepts "$1,234.50" and "(12.5)" for a negative number. */
fun parseNumber(text: String): Decimal? {
    var clean = text.filterNot { it == '$' || it == ',' || it == '¢' || it.isWhitespace() }
    if (clean.startsWith("(") && clean.endsWith(")")) clean = "-" + clean.drop(1).dropLast(1)
    return Decimal.parse(clean)
}

data class ImportResult(val additions: AppData, val added: Int, val duplicates: Int, val errors: List<String>)

private class RowError(message: String) : Exception(message)

/**
 * Turns file rows (header first) into new records. A row that matches a saved record is
 * skipped as a duplicate; identical rows are skipped only as often as they are already saved.
 * Analysis and daily plan rows are unique by date and pair (and timeframe).
 */
fun buildImport(
    group: DataGroup,
    rows: List<List<String>>,
    mapping: Map<String, Int>,
    order: DateOrder,
    data: AppData,
    defaultAccountId: String?,
    now: Long,
    newId: () -> String,
): ImportResult {
    val errors = mutableListOf<String>()
    var duplicates = 0
    val trades = mutableListOf<Trade>()
    val orders = mutableListOf<LimitOrder>()
    val cashFlows = mutableListOf<CashFlow>()
    val analyses = mutableListOf<Analysis>()
    val plans = mutableListOf<DailyPlan>()

    fun tradeKey(t: Trade) = listOf(t.plan.date, t.plan.accountId, t.plan.pair, t.plan.timeframe, t.direction, t.plan.entry, t.plan.lotSize, t.profitLoss)
    fun orderKey(o: LimitOrder) = listOf(o.plan.date, o.plan.accountId, o.plan.pair, o.plan.timeframe, o.type, o.plan.entry, o.plan.lotSize)
    fun cashKey(c: CashFlow) = listOf(c.date, c.accountId, c.type, c.amount)

    val saved: MutableMap<List<Any?>, Int> = when (group) {
        DataGroup.TRADES -> data.trades.map(::tradeKey)
        DataGroup.ORDERS -> data.orders.map(::orderKey)
        DataGroup.CASH_FLOWS -> data.cashFlows.map(::cashKey)
        DataGroup.ANALYSES -> data.analyses.map { listOf(it.date, it.pair, it.timeframe) }
        DataGroup.DAILY_PLANS -> data.dailyPlans.map { listOf(it.date, it.pair) }
    }.groupingBy { it }.eachCount().toMutableMap()

    fun isDuplicate(key: List<Any?>): Boolean {
        val left = saved[key] ?: 0
        if (left == 0) return false
        saved[key] = left - 1
        return true
    }

    rows.drop(1).forEachIndexed { index, row ->
        fun text(column: String): String = mapping[column]?.let { row.getOrNull(it) }?.trim().orEmpty()
        fun optional(column: String) = text(column).ifEmpty { null }
        fun required(column: String) = optional(column) ?: throw RowError("$column is empty")
        fun number(column: String): Decimal? =
            optional(column)?.let { parseNumber(it) ?: throw RowError("$column is not a number: $it") }
        fun date() = parseDate(required("Date"), order) ?: throw RowError("Date is not readable: ${text("Date")}")
        fun pair() = required("Pair").uppercase()
        fun account(): String {
            val name = text("Account")
            if (name.isEmpty()) return defaultAccountId ?: throw RowError("Choose an account for rows without one")
            return data.accounts.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                ?: throw RowError("No account named $name (add it first)")
        }
        fun <E : Enum<E>> choice(column: String, values: List<E>): E {
            val value = required(column)
            return values.firstOrNull { key(it.name) == key(value) } ?: throw RowError("Unknown $column: $value")
        }
        fun plan() = Plan(
            date = date(), accountId = account(), pair = pair(), timeframe = text("Timeframe"), session = optional("Session"),
            entry = number("Entry"), stopLoss = number("Stop loss"), takeProfit = number("Take profit"), lotSize = number("Lot size"),
            setup = text("Setup"), mistakeTag = optional("Mistake tag"), notes = text("Notes"), screenshotUrl = optional("Screenshot"),
        )

        try {
            when (group) {
                DataGroup.TRADES -> {
                    val trade = Trade(newId(), now, plan(), choice("Direction", Direction.entries), now + index, number("Profit/Loss"))
                    if (isDuplicate(tradeKey(trade))) duplicates++ else trades.add(trade)
                }
                DataGroup.ORDERS -> {
                    val status = if (text("Status").isEmpty()) OrderStatus.PENDING else choice("Status", OrderStatus.entries)
                    val item = LimitOrder(newId(), now, plan(), choice("Order type", OrderType.entries), status)
                    if (isDuplicate(orderKey(item))) duplicates++ else orders.add(item)
                }
                DataGroup.CASH_FLOWS -> {
                    val amount = number("Amount") ?: throw RowError("Amount is empty")
                    if (amount <= Decimal.ZERO) throw RowError("Amount must be more than zero")
                    val item = CashFlow(newId(), now, date(), account(), choice("Type", CashFlowType.entries), amount)
                    if (isDuplicate(cashKey(item))) duplicates++ else cashFlows.add(item)
                }
                DataGroup.ANALYSES -> {
                    val item = Analysis(
                        newId(), now, date(), pair(), required("Timeframe").uppercase(), optional("Trend"), optional("Market state"),
                        optional("Premium/Discount"), text("Key level"), text("Liquidity"), text("OB/FVG"), text("BOS/MSS"),
                        optional("Action"), optional("Chart link"), text("Notes"),
                    )
                    val key = listOf(item.date, item.pair, item.timeframe)
                    if (key in saved) duplicates++ else { saved[key] = 1; analyses.add(item) }
                }
                DataGroup.DAILY_PLANS -> {
                    fun range(high: String, low: String) = PriceRange(number(high), number(low))
                    val item = DailyPlan(
                        newId(), now, date(), pair(), optional("HTF bias"), range("PMH", "PML"), range("PWH", "PWL"), range("PDH", "PDL"),
                        range("Asia high", "Asia low"), range("London high", "London low"), range("NY high", "NY low"), text("News"),
                        optional("DXY bias"), optional("SMT"), text("Plan A"), text("Plan B"), text("Invalidation"), optional("Review"),
                        text("Lesson"),
                    )
                    val key = listOf(item.date, item.pair)
                    if (key in saved) duplicates++ else { saved[key] = 1; plans.add(item) }
                }
            }
        } catch (e: RowError) {
            errors.add("Row ${index + 2}: ${e.message}")
        }
    }

    return ImportResult(
        AppData(trades = trades, orders = orders, cashFlows = cashFlows, analyses = analyses, dailyPlans = plans),
        trades.size + orders.size + cashFlows.size + analyses.size + plans.size,
        duplicates,
        errors,
    )
}
