package com.nazrul.fxjournal.presentation

import com.nazrul.fxjournal.domain.model.AppSettings
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nazrul.fxjournal.domain.backup.BackupManager
import com.nazrul.fxjournal.domain.backup.BackupState
import com.nazrul.fxjournal.domain.backup.decodeBackup
import com.nazrul.fxjournal.domain.backup.encodeData
import com.nazrul.fxjournal.domain.backup.Preferences
import com.nazrul.fxjournal.domain.calc.CleanupSchedule
import com.nazrul.fxjournal.domain.calc.DateFormat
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
import kotlinx.datetime.LocalDate

private const val SNAPSHOT_DELAY_MS = 60_000L
private const val CLEANUP_OFF = "cleanup.off"
private const val CLEANUP_DONE = "cleanup.done"
private const val CLEANUP_DAY = "cleanup.day"
private const val CLEANUP_EVERY = "cleanup.every"

/** [done] is when the clean-up last ran or was switched on. */
data class CleanupSettings(val enabled: Boolean, val schedule: CleanupSchedule, val done: LocalDate)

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
    init {
        // Before anything below asks for today's date.
        TimeDisplay.load(preferences, platform::gmtOffsetMinutes)
    }

    fun saveTimeDisplay(offset: Int?, format: DateFormat, hours24: Boolean) =
        TimeDisplay.save(preferences, offset, format, hours24)

    /** Settings go back to how a new install has them; records stay. A snapshot is saved first. */
    fun restoreDefaultSettings(onDone: () -> Unit) = attempt {
        manager.snapshot()
        val current = repository.data.value.settings
        repository.saveSettings(AppSettings(lastAccountId = current.lastAccountId, lastPair = current.lastPair))
        TimeDisplay.reset(preferences)
        onDone()
    }

    private val uiState = MutableStateFlow(BackupUi())
    val ui: StateFlow<BackupUi> = uiState.asStateFlow()

    init {
        platform.onHidden { takeSnapshot() }
        attempt { manager.refreshSnapshots() }
        if (platform.openedFromTransferLink()) directTransfer()
        // About a minute after the last change; a new change restarts the wait, never a running upload.
        viewModelScope.launch {
            repository.data.drop(1).collectLatest {
                delay(SNAPSHOT_DELAY_MS)
                takeSnapshot()
            }
        }
    }

    private val cleanupState = MutableStateFlow(readCleanup())
    val cleanup: StateFlow<CleanupSettings> = cleanupState.asStateFlow()

    private fun readCleanup(): CleanupSettings {
        // Older versions stored only the month, such as "2026-12".
        val stored = preferences[CLEANUP_DONE]?.let { if (it.length == 7) "$it-01" else it }
        val done = stored?.let(LocalDate::parse) ?: today().also { preferences[CLEANUP_DONE] = it.toString() }
        return CleanupSettings(
            enabled = preferences[CLEANUP_OFF] == null,
            schedule = CleanupSchedule(
                preferences[CLEANUP_DAY]?.toIntOrNull()?.coerceIn(1, 31) ?: 1,
                preferences[CLEANUP_EVERY]?.toIntOrNull()?.coerceIn(1, 12) ?: 1,
            ),
            done = done,
        )
    }

    fun setCleanupEnabled(enabled: Boolean) {
        preferences[CLEANUP_OFF] = if (enabled) null else "1"
        // Turning it back on must not delete at once.
        if (enabled) markCleanupDone(today())
        cleanupState.value = cleanupState.value.copy(enabled = enabled)
    }

    /** A new schedule counts from today, so saving it never deletes at once. */
    fun setCleanupSchedule(schedule: CleanupSchedule) {
        if (schedule == cleanupState.value.schedule) return
        preferences[CLEANUP_DAY] = schedule.day.toString()
        preferences[CLEANUP_EVERY] = schedule.everyMonths.toString()
        markCleanupDone(today())
        cleanupState.value = cleanupState.value.copy(schedule = schedule)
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
        val cutoff = cleanupState.value.schedule.cutoff(today())
        manager.cleanBefore(cutoff)
        markCleanupDone(cutoff)
    }

    private fun markCleanupDone(date: LocalDate) {
        preferences[CLEANUP_DONE] = date.toString()
        cleanupState.value = cleanupState.value.copy(done = date)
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

    /** Called once the stored data is loaded, so an empty start is never synced. */
    fun bindSync() = platform.bindSync(
        read = { encodeData(repository.data.value) },
        apply = { expected, next, keepSnapshot -> attempt { manager.apply(expected, next, keepSnapshot) } },
    )

    fun openSync() = platform.openSync()

    /** What arrives is checked and previewed like a restored file. An empty journal is never sent. */
    fun directTransfer() {
        val backup = if (repository.data.value.isEmpty) "" else manager.exportFile()
        platform.directTransfer(backup) { text -> attempt { preview(decodeBackup(text)) } }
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
