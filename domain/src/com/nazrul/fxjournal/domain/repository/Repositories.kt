package com.nazrul.fxjournal.domain.repository

import com.nazrul.fxjournal.domain.model.*
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDate

/** The record groups that can be imported, exported and reset on their own. */
enum class DataGroup { TRADES, ORDERS, CASH_FLOWS, ANALYSES, DAILY_PLANS }

enum class InputError {
    NAME_REQUIRED, NAME_TAKEN, ACCOUNT_LIMIT, ACCOUNT_IN_USE, ACCOUNT_REQUIRED,
    PAIR_REQUIRED, BAD_NUMBER, AMOUNT_NOT_POSITIVE, ORDER_GONE, DUPLICATE, STORAGE,
}

class InputException(val error: InputError) : Exception(error.name)

/** Each write is saved on the device before [data] changes. Rule breaks throw [InputException]. */
interface JournalRepository {
    val data: StateFlow<AppData>
    suspend fun load()
    suspend fun saveAccount(account: Account)
    suspend fun deleteAccount(id: String)
    suspend fun saveTrade(trade: Trade)
    suspend fun deleteTrade(id: String)
    suspend fun saveOrder(order: LimitOrder)
    suspend fun deleteOrder(id: String)

    /** Creates the trade and removes the order in one transaction. */
    suspend fun fillOrder(orderId: String, trade: Trade)
    suspend fun saveCashFlow(cashFlow: CashFlow)
    suspend fun deleteCashFlow(id: String)
    suspend fun saveSettings(settings: AppSettings)

    /** All rows are saved together or not at all. */
    suspend fun saveAnalyses(rows: List<Analysis>)
    suspend fun deleteAnalysis(id: String)
    suspend fun saveDailyPlan(plan: DailyPlan)
    suspend fun deleteDailyPlan(id: String)

    /** Restore: swaps every record and the settings in one transaction. */
    suspend fun replaceAll(next: AppData)

    /** Import: adds records in one transaction. Settings are not touched. */
    suspend fun addAll(additions: AppData)

    /** Monthly clean-up: carries balances forward and removes older records in one transaction. */
    suspend fun cleanBefore(cutoff: LocalDate, now: Long)

    /** Deletes one group of records. Settings and accounts stay. */
    suspend fun reset(group: DataGroup)
}
