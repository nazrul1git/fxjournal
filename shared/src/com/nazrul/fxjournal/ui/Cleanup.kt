package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nazrul.fxjournal.domain.calc.cleanedBefore
import com.nazrul.fxjournal.domain.calc.monthKey
import com.nazrul.fxjournal.domain.calc.monthStart
import com.nazrul.fxjournal.domain.model.AppData
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

/** Asked once a month, when there are records from earlier months. Nothing is deleted without a tap. */
@Composable
fun CleanupDialog(data: AppData, viewModel: BackupViewModel) {
    val settings by viewModel.cleanup.collectAsStateWithLifecycle()
    var later by remember { mutableStateOf(false) }
    var files by remember { mutableStateOf<Int?>(null) }
    val date = today()
    val due = settings.enabled && settings.doneMonth < monthKey(date) &&
        remember(data, date) { data.cleanedBefore(monthStart(date), 0) != data }
    if (!due || later) return

    AlertDialog(
        onDismissRequest = { later = true },
        title = { Text(stringResource(Res.string.cleanup_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.cleanup_text))
                files?.let { Text("${stringResource(Res.string.cleanup_check)} $it") }
                TextButton(onClick = { viewModel.setCleanupEnabled(false) }) { Text(stringResource(Res.string.cleanup_turn_off)) }
            }
        },
        confirmButton = {
            if (files == null) {
                Button(onClick = { files = viewModel.downloadAll() }) { Text(stringResource(Res.string.cleanup_download)) }
            } else {
                Button(onClick = {
                    viewModel.cleanOldRecords()
                    files = null
                }) { Text(stringResource(Res.string.cleanup_delete)) }
            }
        },
        dismissButton = { TextButton(onClick = { later = true }) { Text(stringResource(Res.string.cleanup_later)) } },
    )
}

@Composable
fun CleanupSwitch(viewModel: BackupViewModel) {
    val settings by viewModel.cleanup.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(Res.string.cleanup_setting), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(checked = settings.enabled, onCheckedChange = viewModel::setCleanupEnabled)
    }
    Text(stringResource(Res.string.cleanup_hint), style = MaterialTheme.typography.bodySmall)
    HorizontalDivider()
}
