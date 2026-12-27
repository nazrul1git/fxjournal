package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nazrul.fxjournal.domain.backup.recordCounts
import com.nazrul.fxjournal.domain.calc.dhakaDate
import com.nazrul.fxjournal.domain.model.AppData
import com.nazrul.fxjournal.presentation.BackupViewModel
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

private const val PRIVACY = "https://nazrul1git.github.io/fxjournal/privacy.html"

/** Date and time in Dhaka. */
fun dateTimeText(time: Long): String {
    val minutes = (((time + 6 * 3_600_000L) % 86_400_000L) / 60_000L).toInt()
    return "${dhakaDate(time)} ${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
}

/** Restore confirmation and errors, shown over any screen. */
@Composable
fun BackupDialogs(viewModel: BackupViewModel) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()

    ui.message?.let { MessageDialog(it, viewModel::clearMessage) }

    ui.preview?.let { backup ->
        val counts = backup.data.recordCounts().entries.joinToString("\n") { "${it.key}: ${it.value}" }
        ConfirmDialog(
            "${stringResource(Res.string.restore_confirm)}\n\n${dateTimeText(backup.createdAt)}\n$counts",
            viewModel::closePreview,
        ) { viewModel.restore(backup) }
    }
}

@Composable
fun BackupTab(data: AppData, viewModel: BackupViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val links = LocalUriHandler.current

    Text(stringResource(Res.string.data_warning), color = MaterialTheme.colorScheme.error)
    Text(stringResource(Res.string.full_backup), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(Res.string.full_backup_hint))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { viewModel.downloadBackup() }) { Text(stringResource(Res.string.download_backup)) }
        OutlinedButton(onClick = { viewModel.restoreFromFile() }) { Text(stringResource(Res.string.restore_file)) }
    }

    HorizontalDivider()
    DataSection(data, viewModel)

    HorizontalDivider()
    CleanupSwitch(viewModel)

    Text(stringResource(Res.string.snapshots), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(Res.string.snapshots_hint))
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (state.snapshots.isEmpty()) Text(stringResource(Res.string.no_backups))
    state.snapshots.forEach { snapshot ->
        RecordCard(onClick = { viewModel.preview(snapshot) }) {
            Text(dateTimeText(snapshot.createdAt))
            Text("${snapshot.recordCounts.values.sum()} ${stringResource(Res.string.records)}")
        }
    }

    TextButton(onClick = { links.openUri(PRIVACY) }) { Text(stringResource(Res.string.privacy_policy)) }
}
