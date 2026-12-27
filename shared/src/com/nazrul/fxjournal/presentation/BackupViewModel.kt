package com.nazrul.fxjournal.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nazrul.fxjournal.domain.backup.BackupManager
import com.nazrul.fxjournal.domain.backup.BackupState
import com.nazrul.fxjournal.domain.backup.decodeBackup
import com.nazrul.fxjournal.domain.backup.Preferences
import com.nazrul.fxjournal.domain.calc.monthKey
import com.nazrul.fxjournal.domain.calc.monthStart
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

private const val SNAPSHOT_DELAY_MS = 60_000L
private const val CLEANUP_OFF = "cleanup.off"
private const val CLEANUP_DONE = "cleanup.done"

data class CleanupSettings(val enabled: Boolean, val doneMonth: String)

data class BackupUi(
    /** The snapshot the user is about to restore. */
    val preview: Backup? = null,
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

    init {
        platform.onHidden { takeSnapshot() }
        attempt { manager.refreshSnapshots() }
        // About a minute after the last change; a new change restarts the wait, never a running upload.
        viewModelScope.launch {
            repository.data.drop(1).collectLatest {
                delay(SNAPSHOT_DELAY_MS)
                takeSnapshot()
            }
        }
    }

    private val cleanupState = MutableStateFlow(
        CleanupSettings(
            enabled = preferences[CLEANUP_OFF] == null,
            // The first clean-up is on the 1st after the app is first opened with this feature.
            doneMonth = preferences[CLEANUP_DONE] ?: monthKey(today()).also { preferences[CLEANUP_DONE] = it },
        ),
    )
    val cleanup: StateFlow<CleanupSettings> = cleanupState.asStateFlow()

    fun setCleanupEnabled(enabled: Boolean) {
        preferences[CLEANUP_OFF] = if (enabled) null else "1"
        // Turning it back on must not delete at once.
        if (enabled) markCleanupDone()
        cleanupState.value = cleanupState.value.copy(enabled = enabled)
    }

    /** Saves the full backup and a CSV file of every group that has records; returns how many files. */
    fun downloadAll(): Int {
        val data = repository.data.value
        val groups = DataGroup.entries.filter { exportCsv(it, data).trim().lines().size > 1 }
        downloadBackup()
        groups.forEach { export(it, "fxjournal-${it.name.lowercase()}-${today()}.csv") }
        return groups.size + 1
    }

    fun cleanOldRecords() = attempt {
        manager.cleanBefore(monthStart(today()))
        markCleanupDone()
    }

    private fun markCleanupDone() {
        val month = monthKey(today())
        preferences[CLEANUP_DONE] = month
        cleanupState.value = cleanupState.value.copy(doneMonth = month)
    }

    fun preview(snapshot: Backup) {
        uiState.value = uiState.value.copy(preview = snapshot)
    }

    fun closePreview() {
        uiState.value = uiState.value.copy(preview = null)
    }

    fun restore(backup: Backup) = attempt {
        manager.restore(backup)
        uiState.value = uiState.value.copy(preview = null)
    }

    private fun takeSnapshot() {
        viewModelScope.launch { manager.run() }
    }

    fun reset(group: DataGroup, onDone: () -> Unit) = attempt {
        manager.reset(group)
        onDone()
    }

    fun export(group: DataGroup, fileName: String) = platform.saveTextFile(fileName, exportCsv(group, repository.data.value))

    fun pickCsv(onText: (String) -> Unit) = platform.pickTextFile(".csv,text/csv", onText)

    fun downloadBackup() = platform.saveTextFile("fxjournal-backup-${today()}.json", manager.exportFile())

    /** The file is checked first; nothing changes until the user confirms the preview. */
    fun restoreFromFile() = platform.pickTextFile(".json,application/json") { text ->
        attempt { preview(decodeBackup(text)) }
    }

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
