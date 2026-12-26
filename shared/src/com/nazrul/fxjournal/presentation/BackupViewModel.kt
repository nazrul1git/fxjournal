package com.nazrul.fxjournal.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nazrul.fxjournal.GOOGLE_CLIENT_ID
import com.nazrul.fxjournal.domain.backup.BackupManager
import com.nazrul.fxjournal.domain.backup.BackupState
import com.nazrul.fxjournal.domain.backup.Preferences
import com.nazrul.fxjournal.domain.backup.RemoteBackup
import com.nazrul.fxjournal.domain.csv.ImportResult
import com.nazrul.fxjournal.domain.csv.exportCsv
import com.nazrul.fxjournal.domain.model.Backup
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.domain.repository.JournalRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

private const val AUTO_BACKUP_DELAY_MS = 60_000L
private const val CLIENT_ID_KEY = "google.clientId"

/** A backup the user is about to restore. [remote] is null for a local snapshot. */
data class RestorePreview(val backup: Backup, val remote: RemoteBackup?)

data class BackupUi(
    val remote: List<RemoteBackup>? = null,
    val preview: RestorePreview? = null,
    val message: String? = null,
)

class BackupViewModel(
    private val manager: BackupManager,
    private val repository: JournalRepository,
    private val preferences: Preferences,
    private val platform: Platform,
) : ViewModel() {
    val state: StateFlow<BackupState> = manager.status
    private val uiState = MutableStateFlow(BackupUi())
    val ui: StateFlow<BackupUi> = uiState.asStateFlow()

    val clientId: String get() = preferences[CLIENT_ID_KEY] ?: GOOGLE_CLIENT_ID

    init {
        platform.prepareSignIn()
        platform.onHidden { backupNow() }
        attempt { manager.refreshSnapshots() }
        // About a minute after the last change; a new change restarts the wait, never a running upload.
        viewModelScope.launch {
            repository.data.drop(1).collectLatest {
                delay(AUTO_BACKUP_DELAY_MS)
                backupNow()
            }
        }
    }

    fun setClientId(value: String) {
        preferences[CLIENT_ID_KEY] = value.trim().ifEmpty { null }
    }

    fun backupNow() {
        viewModelScope.launch { manager.run() }
    }

    fun signIn() = attempt { manager.signIn(clientId) }

    fun signOut() {
        manager.signOut()
        uiState.value = BackupUi()
    }

    fun keepDeviceData() = attempt { manager.keepDeviceData() }

    fun loadRemote() = attempt { uiState.value = uiState.value.copy(remote = manager.remoteBackups()) }

    fun preview(remote: RemoteBackup) = attempt {
        uiState.value = uiState.value.copy(preview = RestorePreview(manager.fetch(remote), remote))
    }

    fun preview(snapshot: Backup) {
        uiState.value = uiState.value.copy(preview = RestorePreview(snapshot, null))
    }

    fun closePreview() {
        uiState.value = uiState.value.copy(preview = null)
    }

    fun restore(preview: RestorePreview) = attempt {
        manager.restore(preview.backup, preview.remote)
        uiState.value = uiState.value.copy(preview = null)
    }

    fun reset(group: DataGroup, onDone: () -> Unit) = attempt {
        manager.reset(group)
        onDone()
    }

    fun export(group: DataGroup, fileName: String) = platform.saveTextFile(fileName, exportCsv(group, repository.data.value))

    fun pickFile(onText: (String) -> Unit) = platform.pickTextFile(onText)

    /** A snapshot is saved before the import changes anything. */
    fun import(result: ImportResult, onDone: () -> Unit) = attempt {
        manager.snapshot()
        repository.addAll(result.additions)
        onDone()
    }

    fun clearMessage() {
        uiState.value = uiState.value.copy(message = null)
    }

    private fun attempt(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState.value = uiState.value.copy(message = e.message ?: "Something went wrong")
            }
        }
    }
}
