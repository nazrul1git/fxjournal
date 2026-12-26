package com.nazrul.fxjournal.domain.repository

import com.nazrul.fxjournal.domain.model.*
import kotlinx.coroutines.flow.Flow

/** Temporary Phase 1 check that the platform's local storage can be opened. */
fun interface StorageProbe {
    suspend fun check(): String
}

interface RecordRepository<T : Record> {
    fun observeAll(): Flow<List<T>>
    suspend fun upsert(record: T)
    suspend fun delete(id: String)
}

interface AccountRepository : RecordRepository<Account>
interface TradeRepository : RecordRepository<Trade>
interface CashFlowRepository : RecordRepository<CashFlow>
interface AnalysisRepository : RecordRepository<Analysis>
interface DailyPlanRepository : RecordRepository<DailyPlan>

interface LimitOrderRepository : RecordRepository<LimitOrder> {
    /** Creates the trade and removes the order in one transaction. */
    suspend fun fill(orderId: String, trade: Trade)
}

interface SettingsRepository {
    fun observe(): Flow<AppSettings>
    suspend fun save(settings: AppSettings)
}

/** Used by backup, restore and reset. */
interface DataRepository {
    suspend fun export(): AppData

    /** Replaces everything in one transaction. */
    suspend fun replaceAll(data: AppData)
}
