package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nazrul.fxjournal.domain.calc.cleanedBefore
import com.nazrul.fxjournal.domain.calc.CleanupSchedule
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
    val due = settings.enabled && date >= settings.schedule.nextAfter(settings.done) &&
        remember(data, date, settings.schedule) { data.cleanedBefore(settings.schedule.cutoff(date), 0) != data }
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
    if (settings.enabled) {
        var day by remember { mutableStateOf(settings.schedule.day.toString()) }
        var every by remember { mutableStateOf(settings.schedule.everyMonths.toString()) }
        val newDay = day.trim().toIntOrNull()?.takeIf { it in 1..31 }
        val newEvery = every.trim().toIntOrNull()?.takeIf { it in 1..12 }
        NumberField(stringResource(Res.string.cleanup_every), every, newEvery == null) { every = it }
        NumberField(stringResource(Res.string.cleanup_day), day, newDay == null) { day = it }
        Button(
            enabled = newDay != null && newEvery != null,
            onClick = { viewModel.setCleanupSchedule(CleanupSchedule(newDay!!, newEvery!!)) },
        ) { Text(stringResource(Res.string.save)) }
        Text("${stringResource(Res.string.cleanup_next)}: ${dateText(settings.schedule.nextAfter(settings.done))}")
    }
    HorizontalDivider()
}

@Composable
private fun NumberField(label: String, value: String, wrong: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = wrong,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}
