package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.csv.*
import com.nazrul.fxjournal.domain.model.AppData
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

private const val PREVIEW_ROWS = 3

@Composable
private fun groupName(group: DataGroup): String = stringResource(
    when (group) {
        DataGroup.TRADES -> Res.string.group_trades
        DataGroup.ORDERS -> Res.string.group_orders
        DataGroup.CASH_FLOWS -> Res.string.group_cash
        DataGroup.ANALYSES -> Res.string.group_analyses
        DataGroup.DAILY_PLANS -> Res.string.group_plans
    },
)

@Composable
fun DataSection(data: AppData, viewModel: BackupViewModel) {
    var group by remember { mutableStateOf(DataGroup.TRADES) }
    var rows by remember { mutableStateOf<List<List<String>>>(emptyList()) }
    var mapping by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var order by remember { mutableStateOf(DateOrder.DAY_FIRST) }
    var account by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var resetting by remember { mutableStateOf(false) }

    val done = stringResource(Res.string.imported)
    val resetDone = stringResource(Res.string.reset_done)

    Text(stringResource(Res.string.csv_files), style = MaterialTheme.typography.titleLarge)
    Choices(
        stringResource(Res.string.data_group),
        DataGroup.entries.map { it.name to groupName(it) },
        group.name,
    ) {
        group = DataGroup.valueOf(it)
        rows = emptyList()
        message = null
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val chosen = group
            viewModel.pickCsv { text ->
                val parsed = parseCsv(text)
                rows = parsed
                mapping = guessMapping(chosen, parsed.firstOrNull().orEmpty())
                message = null
            }
        }) { Text(stringResource(Res.string.import_csv)) }
        OutlinedButton(onClick = { viewModel.export(group, "fxjournal-${group.name.lowercase()}-${today()}.csv") }) {
            Text(stringResource(Res.string.export_csv))
        }
    }
    Text(stringResource(Res.string.import_hint), style = MaterialTheme.typography.bodySmall)

    if (rows.size > 1) {
        val header = rows.first()
        Choices(
            stringResource(Res.string.date_order),
            listOf(
                DateOrder.DAY_FIRST.name to stringResource(Res.string.day_first),
                DateOrder.MONTH_FIRST.name to stringResource(Res.string.month_first),
            ),
            order.name,
        ) { order = DateOrder.valueOf(it) }
        if ("Account" in columnsOf(group)) {
            Choices(stringResource(Res.string.default_account), data.accounts.map { it.id to it.name }, account) { account = it }
        }

        Text(stringResource(Res.string.column_mapping), style = MaterialTheme.typography.titleMedium)
        columnsOf(group).forEach { column ->
            ColumnPicker(
                if (column in requiredColumns(group)) "$column *" else column,
                header,
                mapping[column],
            ) { index -> mapping = if (index == null) mapping - column else mapping + (column to index) }
        }

        val result = remember(group, rows, mapping, order, account, data) {
            buildImport(group, rows, mapping, order, data, account, now(), ::newId)
        }
        Text(stringResource(Res.string.preview), style = MaterialTheme.typography.titleMedium)
        rows.drop(1).take(PREVIEW_ROWS).forEach { row ->
            RecordCard(onClick = {}) {
                mapping.forEach { (column, index) -> Text("$column: ${row.getOrNull(index).orEmpty()}") }
            }
        }
        Text("${stringResource(Res.string.new_records)}: ${result.added}")
        Text("${stringResource(Res.string.duplicates)}: ${result.duplicates}")
        Text("${stringResource(Res.string.row_errors)}: ${result.errors.size}")
        result.errors.take(5).forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = result.added > 0 && requiredColumns(group).all { it in mapping },
            onClick = {
                viewModel.import(result) {
                    rows = emptyList()
                    message = "$done ${result.added}"
                }
            },
        ) { Text(stringResource(Res.string.import_now)) }
    }

    message?.let { Text(it) }

    HorizontalDivider()
    Text(stringResource(Res.string.reset), style = MaterialTheme.typography.titleLarge)
    Text(stringResource(Res.string.reset_hint))
    OutlinedButton(onClick = { resetting = true }) {
        Text("${stringResource(Res.string.reset)}: ${groupName(group)}", color = MaterialTheme.colorScheme.error)
    }

    if (resetting) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { resetting = false },
            title = { Text("${stringResource(Res.string.reset)}: ${groupName(group)}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.reset_type))
                    Field("RESET", typed) { typed = it }
                }
            },
            confirmButton = {
                Button(enabled = typed == "RESET", onClick = {
                    viewModel.reset(group) { message = resetDone }
                    resetting = false
                }) { Text(stringResource(Res.string.reset)) }
            },
            dismissButton = { TextButton(onClick = { resetting = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}

@Composable
private fun ColumnPicker(label: String, header: List<String>, selected: Int?, onSelect: (Int?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val none = stringResource(Res.string.not_in_file)
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("$label  ←  ${selected?.let { header.getOrNull(it) } ?: none}")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(none) }, onClick = { onSelect(null); open = false })
            header.forEachIndexed { index, name ->
                DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(index); open = false })
            }
        }
    }
}
