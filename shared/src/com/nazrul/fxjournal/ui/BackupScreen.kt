package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nazrul.fxjournal.domain.backup.BackupState
import com.nazrul.fxjournal.domain.backup.recordCounts
import com.nazrul.fxjournal.domain.calc.dhakaDate
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

private const val SITE = "https://nazrul1git.github.io/fxjournal/"
private const val GUIDE = "https://github.com/nazrul1git/fxjournal/blob/main/docs/GOOGLE_SETUP.md"
private const val REMIND_AFTER_MS = 7 * 86_400_000L

/** Date and time in Dhaka. */
fun dateTimeText(time: Long): String {
    val minutes = (((time + 6 * 3_600_000L) % 86_400_000L) / 60_000L).toInt()
    return "${dhakaDate(time)} ${(minutes / 60).toString().padStart(2, '0')}:${(minutes % 60).toString().padStart(2, '0')}"
}

/** One line that is always visible, so a backup problem cannot go unnoticed. */
@Composable
fun BackupStatusBar(state: BackupState, hasData: Boolean, viewModel: BackupViewModel, onOpen: () -> Unit) {
    val last = state.lastBackupAt
    val stale = hasData && (last == null || now() - last > REMIND_AFTER_MS)
    val (text, problem) = when {
        state.conflict != null -> stringResource(Res.string.status_paused) to true
        state.running -> stringResource(Res.string.status_uploading) to false
        state.error != null -> "${stringResource(Res.string.status_failed)}: ${state.error}" to true
        state.connected && state.needsSignIn -> stringResource(Res.string.status_reconnect) to true
        state.pending -> stringResource(Res.string.status_pending) to true
        state.connected && last != null -> "${stringResource(Res.string.status_backed_up)} ${dateTimeText(last)}" to stale
        last != null -> "${stringResource(Res.string.status_last)} ${dateTimeText(last)}" to stale
        else -> stringResource(Res.string.status_none) to stale
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(
            text,
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = if (problem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.connected && state.needsSignIn) {
            TextButton(onClick = viewModel::signIn) { Text(stringResource(Res.string.reconnect)) }
        } else {
            TextButton(onClick = onOpen) { Text(stringResource(Res.string.tab_backup)) }
        }
    }
}

/** Restore choice and confirmation, shown over any screen. */
@Composable
fun BackupDialogs(viewModel: BackupViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var later by remember { mutableStateOf<String?>(null) }

    ui.message?.let { MessageDialog(it, viewModel::clearMessage) }

    val preview = ui.preview
    val conflict = state.conflict
    if (preview != null) {
        val backup = preview.backup
        val counts = backup.data.recordCounts().entries.joinToString("\n") { "${it.key}: ${it.value}" }
        ConfirmDialog(
            "${stringResource(Res.string.restore_confirm)}\n\n${dateTimeText(backup.createdAt)} · ${backup.deviceName}\n$counts",
            viewModel::closePreview,
        ) { viewModel.restore(preview) }
    } else if (conflict != null && later != conflict.id) {
        AlertDialog(
            onDismissRequest = { later = conflict.id },
            title = { Text(stringResource(Res.string.conflict_title)) },
            text = { Text("${dateTimeText(conflict.createdAt)} · ${conflict.deviceName} · ${conflict.records} ${stringResource(Res.string.records)}\n\n${stringResource(Res.string.conflict_text)}") },
            confirmButton = { Button(onClick = { viewModel.preview(conflict) }) { Text(stringResource(Res.string.restore)) } },
            dismissButton = { TextButton(onClick = viewModel::keepDeviceData) { Text(stringResource(Res.string.keep_device)) } },
        )
    }
}

@Composable
fun BackupTab(viewModel: BackupViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    var clientId by remember { mutableStateOf(viewModel.clientId) }
    val links = LocalUriHandler.current

    Text(stringResource(Res.string.data_warning), color = MaterialTheme.colorScheme.error)
    Text(stringResource(Res.string.google_backup), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(Res.string.google_hint))
    if (!state.connected) {
        Field(stringResource(Res.string.client_id), clientId) {
            clientId = it
            viewModel.setClientId(it)
        }
        Button(onClick = viewModel::signIn) { Text(stringResource(Res.string.sign_in)) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { if (state.needsSignIn) viewModel.signIn() else viewModel.backupNow() }) {
                Text(stringResource(if (state.needsSignIn) Res.string.reconnect else Res.string.backup_now))
            }
            OutlinedButton(onClick = viewModel::signOut) { Text(stringResource(Res.string.sign_out)) }
        }
        state.conflict?.let { conflict ->
            Text(stringResource(Res.string.conflict_text))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.preview(conflict) }) { Text(stringResource(Res.string.restore)) }
                OutlinedButton(onClick = viewModel::keepDeviceData) { Text(stringResource(Res.string.keep_device)) }
            }
        }
        OutlinedButton(onClick = viewModel::loadRemote) { Text(stringResource(Res.string.show_drive_backups)) }
        ui.remote?.let { list ->
            if (list.isEmpty()) Text(stringResource(Res.string.no_backups))
            list.forEach { item ->
                RecordCard(onClick = { viewModel.preview(item) }) {
                    Text(dateTimeText(item.createdAt))
                    Text("${item.deviceName} · ${item.records} ${stringResource(Res.string.records)}")
                }
            }
        }
    }

    Text(stringResource(Res.string.snapshots), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(Res.string.snapshots_hint))
    if (state.snapshots.isEmpty()) Text(stringResource(Res.string.no_backups))
    state.snapshots.forEach { snapshot ->
        RecordCard(onClick = { viewModel.preview(snapshot) }) {
            Text(dateTimeText(snapshot.createdAt))
            Text("${snapshot.recordCounts.values.sum()} ${stringResource(Res.string.records)}")
        }
    }

    TextButton(onClick = { links.openUri(GUIDE) }) { Text(stringResource(Res.string.setup_guide)) }
    TextButton(onClick = { links.openUri(SITE + "privacy.html") }) { Text(stringResource(Res.string.privacy_policy)) }
}
