package com.nazrul.fxjournal.domain.backup

import com.nazrul.fxjournal.domain.calc.dhakaDate
import com.nazrul.fxjournal.domain.model.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

const val SCHEMA_VERSION = 1

class BadBackupException(message: String) : Exception(message)

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Sorted by id, so the same records always give the same checksum. */
private fun AppData.sorted() = copy(
    accounts = accounts.sortedBy { it.id },
    trades = trades.sortedBy { it.id },
    orders = orders.sortedBy { it.id },
    cashFlows = cashFlows.sortedBy { it.id },
    analyses = analyses.sortedBy { it.id },
    dailyPlans = dailyPlans.sortedBy { it.id },
)

fun AppData.recordCounts(): Map<String, Int> = mapOf(
    "accounts" to accounts.size,
    "trades" to trades.size,
    "orders" to orders.size,
    "cashFlows" to cashFlows.size,
    "analyses" to analyses.size,
    "dailyPlans" to dailyPlans.size,
)

fun checksumOf(data: AppData): String = sha256(json.encodeToJsonElement(data.sorted()).toString())

fun encodeBackup(data: AppData, createdAt: Long, deviceName: String): String = json.encodeToString(
    Backup(SCHEMA_VERSION, createdAt, deviceName, data.recordCounts(), checksumOf(data), data.sorted()),
)

/** Verifies the checksum before anything is read. Older schema versions are migrated here. */
fun decodeBackup(text: String): Backup = try {
    val root = json.parseToJsonElement(text).jsonObject
    val version = root.getValue("schemaVersion").jsonPrimitive.int
    if (version > SCHEMA_VERSION) throw BadBackupException("This backup is from a newer app version.")
    if (sha256(root.getValue("data").toString()) != root.getValue("checksum").jsonPrimitive.content) {
        throw BadBackupException("The backup is damaged (checksum does not match).")
    }
    json.decodeFromJsonElement<Backup>(root)
} catch (e: BadBackupException) {
    throw e
} catch (e: Exception) {
    throw BadBackupException("This is not a readable backup.")
}

private const val DAY_MS = 86_400_000L

/** Keeps the newest [latest] backups, plus the newest of each day for the last [days] days. */
fun <T> backupsToDelete(backups: List<T>, now: Long, createdAt: (T) -> Long, latest: Int = 20, days: Int = 30): List<T> {
    val newestFirst = backups.sortedByDescending(createdAt)
    val firstDay = dhakaDate(now - (days - 1) * DAY_MS)
    val daily = newestFirst.filter { dhakaDate(createdAt(it)) >= firstDay }.distinctBy { dhakaDate(createdAt(it)) }
    val keep = (newestFirst.take(latest) + daily).toSet()
    return newestFirst.filterNot { it in keep }
}
