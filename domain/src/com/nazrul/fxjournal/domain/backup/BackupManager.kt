package com.nazrul.fxjournal.domain.backup

import com.nazrul.fxjournal.domain.data.LocalStore
import com.nazrul.fxjournal.domain.data.Stores
import com.nazrul.fxjournal.domain.data.WriteOp
import com.nazrul.fxjournal.domain.model.Backup
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.domain.repository.JournalRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray

private const val MAX_SNAPSHOTS = 3

/** Small device settings that are never part of a backup. */
interface Preferences {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String?)
}

data class BackupState(val snapshots: List<Backup> = emptyList(), val error: String? = null)

class BackupManager(
    private val repository: JournalRepository,
    private val store: LocalStore,
    private val deviceName: String,
    private val now: () -> Long,
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(BackupState())
    val status: StateFlow<BackupState> = state.asStateFlow()

    suspend fun refreshSnapshots() {
        val rows = Json.parseToJsonElement(store.readAll(Stores.SNAPSHOTS)).jsonArray
        val snapshots = rows.mapNotNull { runCatching { decodeBackup(it.toString()) }.getOrNull() }
            .sortedByDescending { it.createdAt }
        state.update { it.copy(snapshots = snapshots) }
    }

    /** Saves a local copy when the data differs from the newest one. */
    suspend fun snapshot() {
        val data = repository.data.value
        if (data.isEmpty) return
        refreshSnapshots()
        val existing = state.value.snapshots
        if (existing.firstOrNull()?.checksum == checksumOf(data)) return
        val time = maxOf(now(), (existing.firstOrNull()?.createdAt ?: 0) + 1)
        val ops = mutableListOf(WriteOp(Stores.SNAPSHOTS, time.toString(), encodeBackup(data, time, deviceName)))
        existing.drop(MAX_SNAPSHOTS - 1).forEach { ops += WriteOp(Stores.SNAPSHOTS, it.createdAt.toString(), null) }
        store.write(ops)
        refreshSnapshots()
    }

    /** Keeps only the newest snapshot. */
    suspend fun deleteOlderSnapshots() = mutex.withLock {
        refreshSnapshots()
        val older = status.value.snapshots.drop(1)
        if (older.isNotEmpty()) {
            store.write(older.map { WriteOp(Stores.SNAPSHOTS, it.createdAt.toString(), null) })
            refreshSnapshots()
        }
    }

    /** The whole app data as one backup file. */
    fun exportFile(): String = encodeBackup(repository.data.value, now(), deviceName)

    /** Saves a snapshot and records a failure instead of throwing. Safe to call at any time. */
    suspend fun run() = mutex.withLock {
        try {
            snapshot()
            state.update { it.copy(error = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.update { it.copy(error = e.message ?: "Snapshot failed") }
        }
    }

    /** Replaces everything on this device. A snapshot of the current data is saved first. */
    suspend fun restore(backup: Backup) {
        mutex.withLock {
            snapshot()
            repository.replaceAll(backup.data)
        }
    }

    /** Takes merged data, unless it changed here since [expected] was read. */
    suspend fun apply(expected: String, next: String, keepSnapshot: Boolean) {
        mutex.withLock {
            if (encodeData(repository.data.value) != expected.let { encodeData(decodeData(it)) }) return
            if (keepSnapshot) snapshot()
            repository.replaceAll(decodeData(next))
        }
    }

    /** A snapshot of everything is saved before the older records go. */
    suspend fun cleanBefore(cutoff: LocalDate) {
        mutex.withLock {
            snapshot()
            repository.cleanBefore(cutoff, now())
        }
    }

    suspend fun reset(group: DataGroup) {
        mutex.withLock {
            snapshot()
            repository.reset(group)
        }
    }
}
