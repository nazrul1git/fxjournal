package com.nazrul.fxjournal.domain.data

object Stores {
    const val ACCOUNTS = "accounts"
    const val TRADES = "trades"
    const val ORDERS = "limitOrders"
    const val CASH_FLOWS = "cashFlows"
    const val SETTINGS = "settings"
    const val ANALYSES = "analyses"
    const val DAILY_PLANS = "dailyPlans"

    /** Keyed by the number createdAt, not by id. */
    const val SNAPSHOTS = "snapshots"
}

/** [json] null means delete. */
data class WriteOp(val store: String, val id: String, val json: String?)

interface LocalStore {
    /** Returns a JSON array of every record in the store. */
    suspend fun readAll(store: String): String

    /** Applies every operation in one transaction, or none of them. */
    suspend fun write(ops: List<WriteOp>)
}
