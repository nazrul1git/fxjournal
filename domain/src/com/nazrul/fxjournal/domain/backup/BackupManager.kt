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

private const val MAX_SNAPSHOTS = 10

/** A backup file in the user's Drive folder, as described by its metadata. */
data class RemoteBackup(
    val id: String,
    val createdAt: Long,
    val deviceId: String,
    val deviceName: String,
    val records: Int,
    val checksum: String,
)

class SignInNeeded : Exception("Google sign-in is needed")

interface DriveRemote {
    /** True while an access token is held in memory. */
    val hasToken: Boolean
    suspend fun signIn(clientId: String)
    fun signOut()
    suspend fun list(): List<RemoteBackup>
    suspend fun upload(info: RemoteBackup, content: String)
    suspend fun download(id: String): String
    suspend fun delete(id: String)
}

/** Small device settings that are never part of a backup. Never holds a token. */
interface Preferences {
    operator fun get(key: String): String?
    operator fun set(key: String, value: String?)
}

data class BackupState(
    val connected: Boolean = false,
    val running: Boolean = false,
    val lastBackupAt: Long? = null,
    /** There are changes that Drive has not confirmed yet. */
    val pending: Boolean = false,
    val needsSignIn: Boolean = false,
    val error: String? = null,
    /** Set while auto backup is paused until the user decides. */
    val conflict: RemoteBackup? = null,
    val snapshots: List<Backup> = emptyList(),
)

class BackupManager(
    private val repository: JournalRepository,
    private val store: LocalStore,
    private val drive: DriveRemote,
    private val preferences: Preferences,
    private val deviceName: String,
    private val now: () -> Long,
    private val newId: () -> String,
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow(
        BackupState(
            connected = preferences[CONNECTED] != null,
            lastBackupAt = preferences[LAST_BACKUP]?.toLongOrNull(),
        ),
    )
    val status: StateFlow<BackupState> = state.asStateFlow()

    private val deviceId: String
        get() = preferences[DEVICE_ID] ?: newId().also { preferences[DEVICE_ID] = it }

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

    /** Local snapshot, then upload when signed in. Safe to call at any time. */
    suspend fun run() = mutex.withLock {
        try {
            snapshot()
            if (state.value.connected) upload()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SignInNeeded) {
            state.update { it.copy(needsSignIn = true) }
        } catch (e: Exception) {
            state.update { it.copy(error = e.message ?: "Backup failed") }
        } finally {
            state.update { it.copy(running = false) }
        }
    }

    private suspend fun upload() {
        val data = repository.data.value
        val checksum = checksumOf(data)
        val changed = !data.isEmpty && checksum != preferences[UPLOADED]
        state.update { it.copy(pending = changed, error = null) }
        if (!drive.hasToken) {
            state.update { it.copy(needsSignIn = true) }
            return
        }
        state.update { it.copy(running = true, needsSignIn = false) }

        val remote = drive.list()
        val newest = remote.maxByOrNull { it.createdAt }
        val seen = preferences[SEEN]?.toLongOrNull()
        if (newest != null && newest.checksum == checksum) {
            confirmed(newest.createdAt, checksum)
            return
        }
        // Never merge or overwrite silently: a first sign-in or a newer file from elsewhere waits for the user.
        if (newest != null && (seen == null || (newest.deviceId != deviceId && newest.createdAt > seen))) {
            state.update { it.copy(conflict = newest) }
            return
        }
        state.update { it.copy(conflict = null) }
        if (!changed) return

        val time = now()
        val info = RemoteBackup("", time, deviceId, deviceName, data.recordCounts().values.sum(), checksum)
        drive.upload(info, encodeBackup(data, time, deviceName))
        confirmed(time, checksum)
        // Old files are removed only after the new one is safe. A failure here is not a failed backup.
        runCatching {
            backupsToDelete(drive.list(), time, { it.createdAt }).forEach { drive.delete(it.id) }
        }
    }

    private fun confirmed(time: Long, checksum: String) {
        preferences[SEEN] = time.toString()
        preferences[UPLOADED] = checksum
        preferences[LAST_BACKUP] = time.toString()
        state.update { it.copy(lastBackupAt = time, pending = false, conflict = null) }
    }

    suspend fun signIn(clientId: String) {
        try {
            drive.signIn(clientId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state.update { it.copy(error = e.message ?: "Sign-in failed") }
            return
        }
        preferences[CONNECTED] = "1"
        state.update { it.copy(connected = true, needsSignIn = false, error = null) }
        run()
    }

    fun signOut() {
        drive.signOut()
        preferences[CONNECTED] = null
        preferences[SEEN] = null
        preferences[UPLOADED] = null
        state.update { it.copy(connected = false, pending = false, needsSignIn = false, conflict = null, error = null) }
    }

    suspend fun keepDeviceData() {
        val conflict = state.value.conflict ?: return
        preferences[SEEN] = conflict.createdAt.toString()
        // Upload even if nothing changed here, so this device's data becomes the newest backup.
        preferences[UPLOADED] = null
        state.update { it.copy(conflict = null) }
        run()
    }

    suspend fun remoteBackups(): List<RemoteBackup> = drive.list().sortedByDescending { it.createdAt }

    suspend fun fetch(remote: RemoteBackup): Backup = decodeBackup(drive.download(remote.id))

    /** Replaces everything on this device. A snapshot of the current data is saved first. */
    suspend fun restore(backup: Backup, from: RemoteBackup? = null) {
        mutex.withLock {
            snapshot()
            repository.replaceAll(backup.data)
            if (from != null) {
                preferences[SEEN] = maxOf(from.createdAt, preferences[SEEN]?.toLongOrNull() ?: 0).toString()
                state.update { it.copy(conflict = null) }
            }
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

    private companion object {
        const val CONNECTED = "drive.connected"
        const val SEEN = "drive.seen"
        const val UPLOADED = "drive.uploaded"
        const val LAST_BACKUP = "drive.lastBackup"
        const val DEVICE_ID = "deviceId"
    }
}
