package com.nazrul.fxjournal.data.local

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase

// Decimal values are stored as their raw Long. Dates are ISO text (yyyy-MM-dd).

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey val id: String,
    val updatedAt: Long,
    val name: String,
    val startingBalance: Long,
    val type: String,
)

@Entity(tableName = "trades", indices = [Index("accountId"), Index("date")])
data class TradeEntity(
    @PrimaryKey val id: String,
    val updatedAt: Long,
    val date: String,
    val accountId: String,
    val pair: String,
    val timeframe: String,
    val direction: String,
    val session: String?,
    val entry: Long?,
    val stopLoss: Long?,
    val takeProfit: Long?,
    val lotSize: Long?,
    val profitLoss: Long?,
    val setup: String,
    val mistakeTag: String?,
    val notes: String,
    val screenshotUrl: String?,
)

@Entity(tableName = "limit_orders", indices = [Index("accountId")])
data class LimitOrderEntity(
    @PrimaryKey val id: String,
    val updatedAt: Long,
    val date: String,
    val accountId: String,
    val pair: String,
    val timeframe: String,
    val type: String,
    val status: String,
    val session: String?,
    val entry: Long?,
    val stopLoss: Long?,
    val takeProfit: Long?,
    val lotSize: Long?,
    val setup: String,
    val mistakeTag: String?,
    val notes: String,
    val screenshotUrl: String?,
)

@Entity(tableName = "cash_flows", indices = [Index("accountId"), Index("date")])
data class CashFlowEntity(
    @PrimaryKey val id: String,
    val updatedAt: Long,
    val date: String,
    val accountId: String,
    val type: String,
    val amount: Long,
)

@Entity(tableName = "analyses", indices = [Index(value = ["date", "pair", "timeframe"], unique = true)])
data class AnalysisEntity(
    @PrimaryKey val id: String,
    val updatedAt: Long,
    val date: String,
    val pair: String,
    val timeframe: String,
    val trend: String?,
    val marketState: String?,
    val premiumDiscount: String?,
    val keyLevel: String,
    val liquidity: String,
    val orderBlockFvg: String,
    val bosMss: String,
    val action: String?,
    val chartUrl: String?,
    val notes: String,
)

@Entity(tableName = "daily_plans", indices = [Index(value = ["date", "pair"], unique = true)])
data class DailyPlanEntity(
    @PrimaryKey val id: String,
    val updatedAt: Long,
    val date: String,
    val pair: String,
    val htfBias: String?,
    val pmh: Long?, val pml: Long?,
    val pwh: Long?, val pwl: Long?,
    val pdh: Long?, val pdl: Long?,
    val asiaHigh: Long?, val asiaLow: Long?,
    val londonHigh: Long?, val londonLow: Long?,
    val newYorkHigh: Long?, val newYorkLow: Long?,
    val news: String,
    val dxyBias: String?,
    val smt: String?,
    val planA: String,
    val planB: String,
    val invalidation: String,
    val review: String?,
    val lesson: String,
)

/** A single row (id = 0) holding the settings as JSON. */
@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 0,
    val json: String,
)

@Dao
interface SetupDao {
    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun accountCount(): Int
}

@Database(
    entities = [
        AccountEntity::class, TradeEntity::class, LimitOrderEntity::class, CashFlowEntity::class,
        AnalysisEntity::class, DailyPlanEntity::class, SettingsEntity::class,
    ],
    version = 1,
)
abstract class FxDatabase : RoomDatabase() {
    abstract fun setupDao(): SetupDao
}
