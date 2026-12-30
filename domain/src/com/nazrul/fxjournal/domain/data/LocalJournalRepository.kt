package com.nazrul.fxjournal.domain.data

import com.nazrul.fxjournal.domain.calc.cleanedBefore
import com.nazrul.fxjournal.domain.model.*
import kotlinx.datetime.LocalDate
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.domain.repository.InputException
import com.nazrul.fxjournal.domain.repository.JournalRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

private const val MAX_ACCOUNTS = 10
private const val SETTINGS_ID = "settings"

class LocalJournalRepository(private val store: LocalStore) : JournalRepository {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val state = MutableStateFlow(AppData())
    private val mutex = Mutex()
    override val data: StateFlow<AppData> = state.asStateFlow()

    override suspend fun load() = mutex.withLock {
        state.value = AppData(
            accounts = json.decodeFromString<List<Account>>(store.readAll(Stores.ACCOUNTS)),
            trades = json.decodeFromString<List<Trade>>(store.readAll(Stores.TRADES)),
            orders = json.decodeFromString<List<LimitOrder>>(store.readAll(Stores.ORDERS)),
            cashFlows = json.decodeFromString<List<CashFlow>>(store.readAll(Stores.CASH_FLOWS)),
            analyses = json.decodeFromString<List<Analysis>>(store.readAll(Stores.ANALYSES)),
            dailyPlans = json.decodeFromString<List<DailyPlan>>(store.readAll(Stores.DAILY_PLANS)),
            settings = loadSettings(),
        )
    }

    private suspend fun loadSettings(): AppSettings {
        val row = json.parseToJsonElement(store.readAll(Stores.SETTINGS)).jsonArray.firstOrNull()?.jsonObject
            ?: return AppSettings()
        val settings = json.decodeFromJsonElement<AppSettings>(row)
        // Settings saved before 1m was dropped from the trade timeframes. Saving adds marketSessions.
        val current = if ("marketSessions" in row) settings
        else settings.copy(tradeTimeframes = settings.tradeTimeframes - "1m")
        // The first default for Sydney was an hour late. A row the user changed is left alone.
        val oldSydney = TimeWindow("Sydney", 4 * 60, 13 * 60, DstRule.AUSTRALIA)
        // The first default had twelve pairs. A list the user changed is left alone.
        val oldPairs = listOf(
            "XAUUSD", "EURUSD", "GBPUSD", "BTCUSD", "USDJPY", "XAGUSD",
            "NASDAQ", "USDCHF", "AUDUSD", "USDCAD", "NZDUSD", "GBPJPY",
        )
        return current.copy(
            pairs = if (current.pairs == oldPairs) AppSettings().pairs else current.pairs,
            marketSessions = current.marketSessions.map {
                val row = if (it == oldSydney) it.copy(start = 3 * 60, end = 12 * 60) else it
                // A session added again by hand was saved without its daylight saving rule.
                if (row.dst == DstRule.NONE) row.copy(dst = dstRuleFor(row.name)) else row
            },
        )
    }

    override suspend fun saveAccount(account: Account) = change { data ->
        val others = data.accounts.filterNot { it.id == account.id }
        val name = account.name.trim()
        check(name.isNotEmpty(), InputError.NAME_REQUIRED)
        check(others.none { it.name.equals(name, ignoreCase = true) }, InputError.NAME_TAKEN)
        check(others.size < MAX_ACCOUNTS, InputError.ACCOUNT_LIMIT)
        val saved = account.copy(name = name)
        listOf(put(Stores.ACCOUNTS, saved)) to data.copy(accounts = others + saved)
    }

    override suspend fun deleteAccount(id: String) = change { data ->
        val used = data.trades.any { it.plan.accountId == id } ||
            data.orders.any { it.plan.accountId == id } ||
            data.cashFlows.any { it.accountId == id }
        check(!used, InputError.ACCOUNT_IN_USE)
        listOf(remove(Stores.ACCOUNTS, id)) to data.copy(accounts = data.accounts.filterNot { it.id == id })
    }

    override suspend fun saveTrade(trade: Trade) = change { data ->
        checkPlan(data, trade.plan)
        listOf(put(Stores.TRADES, trade)) to data.copy(trades = data.trades.replacing(trade))
    }

    override suspend fun deleteTrade(id: String) = change { data ->
        listOf(remove(Stores.TRADES, id)) to data.copy(trades = data.trades.filterNot { it.id == id })
    }

    override suspend fun saveOrder(order: LimitOrder) = change { data ->
        checkPlan(data, order.plan)
        listOf(put(Stores.ORDERS, order)) to data.copy(orders = data.orders.replacing(order))
    }

    override suspend fun deleteOrder(id: String) = change { data ->
        listOf(remove(Stores.ORDERS, id)) to data.copy(orders = data.orders.filterNot { it.id == id })
    }

    override suspend fun fillOrder(orderId: String, trade: Trade) = change { data ->
        check(data.orders.any { it.id == orderId }, InputError.ORDER_GONE)
        listOf(put(Stores.TRADES, trade), remove(Stores.ORDERS, orderId)) to data.copy(
            trades = data.trades.replacing(trade),
            orders = data.orders.filterNot { it.id == orderId },
        )
    }

    override suspend fun saveCashFlow(cashFlow: CashFlow) = change { data ->
        check(data.accounts.any { it.id == cashFlow.accountId }, InputError.ACCOUNT_REQUIRED)
        check(cashFlow.amount > Decimal.ZERO, InputError.AMOUNT_NOT_POSITIVE)
        listOf(put(Stores.CASH_FLOWS, cashFlow)) to data.copy(cashFlows = data.cashFlows.replacing(cashFlow))
    }

    override suspend fun deleteCashFlow(id: String) = change { data ->
        listOf(remove(Stores.CASH_FLOWS, id)) to data.copy(cashFlows = data.cashFlows.filterNot { it.id == id })
    }

    override suspend fun saveSettings(settings: AppSettings) = change { data ->
        listOf(settingsRow(settings)) to data.copy(settings = settings)
    }

    override suspend fun replaceAll(next: AppData) = change { data ->
        val removals = DataGroup.entries.flatMap { removeGroup(data, it) } +
            data.accounts.map { remove(Stores.ACCOUNTS, it.id) }
        (removals + puts(next) + settingsRow(next.settings)) to next
    }

    override suspend fun addAll(additions: AppData) = change { data ->
        puts(additions) to data.copy(
            accounts = data.accounts + additions.accounts,
            trades = data.trades + additions.trades,
            orders = data.orders + additions.orders,
            cashFlows = data.cashFlows + additions.cashFlows,
            analyses = data.analyses + additions.analyses,
            dailyPlans = data.dailyPlans + additions.dailyPlans,
        )
    }

    override suspend fun cleanBefore(cutoff: LocalDate, now: Long) = change { data ->
        val next = data.cleanedBefore(cutoff, now)
        fun <T : Record> removed(store: String, before: List<T>, after: List<T>): List<WriteOp> {
            val kept = after.map { it.id }.toSet()
            return before.filterNot { it.id in kept }.map { remove(store, it.id) }
        }
        val ops = removed(Stores.TRADES, data.trades, next.trades) +
            removed(Stores.ORDERS, data.orders, next.orders) +
            removed(Stores.CASH_FLOWS, data.cashFlows, next.cashFlows) +
            removed(Stores.ANALYSES, data.analyses, next.analyses) +
            removed(Stores.DAILY_PLANS, data.dailyPlans, next.dailyPlans) +
            next.accounts.filterNot { it in data.accounts }.map { put(Stores.ACCOUNTS, it) }
        ops to next
    }

    override suspend fun reset(group: DataGroup) = change { data ->
        removeGroup(data, group) to when (group) {
            DataGroup.TRADES -> data.copy(trades = emptyList())
            DataGroup.ORDERS -> data.copy(orders = emptyList())
            DataGroup.CASH_FLOWS -> data.copy(cashFlows = emptyList())
            DataGroup.ANALYSES -> data.copy(analyses = emptyList())
            DataGroup.DAILY_PLANS -> data.copy(dailyPlans = emptyList())
        }
    }

    private fun removeGroup(data: AppData, group: DataGroup): List<WriteOp> = when (group) {
        DataGroup.TRADES -> data.trades.map { remove(Stores.TRADES, it.id) }
        DataGroup.ORDERS -> data.orders.map { remove(Stores.ORDERS, it.id) }
        DataGroup.CASH_FLOWS -> data.cashFlows.map { remove(Stores.CASH_FLOWS, it.id) }
        DataGroup.ANALYSES -> data.analyses.map { remove(Stores.ANALYSES, it.id) }
        DataGroup.DAILY_PLANS -> data.dailyPlans.map { remove(Stores.DAILY_PLANS, it.id) }
    }

    private fun puts(data: AppData): List<WriteOp> =
        data.accounts.map { put(Stores.ACCOUNTS, it) } +
            data.trades.map { put(Stores.TRADES, it) } +
            data.orders.map { put(Stores.ORDERS, it) } +
            data.cashFlows.map { put(Stores.CASH_FLOWS, it) } +
            data.analyses.map { put(Stores.ANALYSES, it) } +
            data.dailyPlans.map { put(Stores.DAILY_PLANS, it) }

    private fun settingsRow(settings: AppSettings): WriteOp {
        val fields = json.encodeToJsonElement(settings).jsonObject
        val row = JsonObject(fields + ("id" to JsonPrimitive(SETTINGS_ID)))
        return WriteOp(Stores.SETTINGS, SETTINGS_ID, row.toString())
    }

    override suspend fun saveAnalyses(rows: List<Analysis>) = change { data ->
        var all = data.analyses
        for (row in rows) {
            check(row.pair.isNotBlank(), InputError.PAIR_REQUIRED)
            val clash = all.any {
                it.id != row.id && it.date == row.date && it.pair == row.pair && it.timeframe == row.timeframe
            }
            check(!clash, InputError.DUPLICATE)
            all = all.replacing(row)
        }
        rows.map { put(Stores.ANALYSES, it) } to data.copy(analyses = all)
    }

    override suspend fun deleteAnalysis(id: String) = change { data ->
        listOf(remove(Stores.ANALYSES, id)) to data.copy(analyses = data.analyses.filterNot { it.id == id })
    }

    override suspend fun saveDailyPlan(plan: DailyPlan) = change { data ->
        check(plan.pair.isNotBlank(), InputError.PAIR_REQUIRED)
        val clash = data.dailyPlans.any { it.id != plan.id && it.date == plan.date && it.pair == plan.pair }
        check(!clash, InputError.DUPLICATE)
        listOf(put(Stores.DAILY_PLANS, plan)) to data.copy(dailyPlans = data.dailyPlans.replacing(plan))
    }

    override suspend fun deleteDailyPlan(id: String) = change { data ->
        listOf(remove(Stores.DAILY_PLANS, id)) to data.copy(dailyPlans = data.dailyPlans.filterNot { it.id == id })
    }

    private suspend fun change(block: (AppData) -> Pair<List<WriteOp>, AppData>) = mutex.withLock {
        val (ops, next) = block(state.value)
        store.write(ops)
        state.value = next
    }

    private inline fun <reified T : Record> put(store: String, record: T) =
        WriteOp(store, record.id, json.encodeToString(record))

    private fun remove(store: String, id: String) = WriteOp(store, id, null)

    private fun <T : Record> List<T>.replacing(record: T): List<T> = filterNot { it.id == record.id } + record

    private fun check(condition: Boolean, error: InputError) {
        if (!condition) throw InputException(error)
    }

    private fun checkPlan(data: AppData, plan: Plan) {
        check(data.accounts.any { it.id == plan.accountId }, InputError.ACCOUNT_REQUIRED)
        check(plan.pair.isNotBlank(), InputError.PAIR_REQUIRED)
    }
}
