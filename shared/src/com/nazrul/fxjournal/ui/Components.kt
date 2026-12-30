package com.nazrul.fxjournal.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.calc.format2
import com.nazrul.fxjournal.domain.model.Decimal
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.res.*
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

@Composable
fun errorText(error: InputError): String = stringResource(
    when (error) {
        InputError.NAME_REQUIRED -> Res.string.error_name_required
        InputError.NAME_TAKEN -> Res.string.error_name_taken
        InputError.ACCOUNT_LIMIT -> Res.string.error_account_limit
        InputError.ACCOUNT_IN_USE -> Res.string.error_account_in_use
        InputError.ACCOUNT_REQUIRED -> Res.string.error_account_required
        InputError.PAIR_REQUIRED -> Res.string.error_pair_required
        InputError.BAD_NUMBER -> Res.string.error_bad_number
        InputError.AMOUNT_NOT_POSITIVE -> Res.string.error_amount
        InputError.ORDER_GONE -> Res.string.error_order_gone
        InputError.DUPLICATE -> Res.string.error_duplicate
        InputError.STORAGE -> Res.string.error_storage
    },
)

@Composable
fun Centered(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center)
    }
}

/** Green or red; the sign in the text carries the same meaning. */
@Composable
fun profitColor(value: Decimal): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return when {
        value > Decimal.ZERO -> if (dark) Color(0xFF7BD88F) else Color(0xFF1B6E32)
        value < Decimal.ZERO -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
}

fun signedUsd(value: Decimal): String {
    val text = value.format2()
    return if (text.startsWith("-")) "-$" + text.drop(1) else if (value > Decimal.ZERO) "+$$text" else "$$text"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Choices(label: String, options: List<Pair<String, String>>, selected: String?, onSelect: (String) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, title) ->
                FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(title) })
            }
        }
    }
}

/** Chips for a list from Settings. A saved value that has since left the list stays selectable. */
@Composable
fun ListChoices(label: String, values: List<String>, selected: String?, optional: Boolean = false, onSelect: (String?) -> Unit) {
    val all = if (selected != null && selected !in values) values + selected else values
    Choices(label, all.map { it to it }, selected) { onSelect(if (optional && it == selected) null else it) }
}

@Composable
fun Field(label: String, value: String, lines: Int = 1, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = lines == 1,
        minLines = lines,
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(date: LocalDate, onChange: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) {
        Text("${stringResource(Res.string.date)}: ${dateText(date)}")
    }
    if (open) {
        val picker = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDays() * 86_400_000L)
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { onChange(LocalDate.fromEpochDays((it / 86_400_000L).toInt())) }
                    open = false
                }) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(Res.string.cancel)) } },
        ) { DatePicker(state = picker) }
    }
}

@Composable
fun FormDialog(
    title: String,
    error: InputError?,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    onDelete: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                content()
                if (error != null) Text(errorText(error), color = MaterialTheme.colorScheme.error)
            }
        },
        // One full-width row, so Delete sits on the left, away from Cancel and Save.
        confirmButton = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onSave) { Text(stringResource(Res.string.save)) }
            }
        },
    )
}

@Composable
fun ConfirmDialog(message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = { Button(onClick = { onConfirm(); onDismiss() }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
fun MessageDialog(message: String, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.ok)) } },
    )
}

/** A card on phones. */
@Composable
fun RecordCard(onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Panel(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

/** A row of the data table used on wide screens. */
@Composable
fun TableRow(cells: List<String>, header: Boolean = false, lastColor: Color? = null, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 10.dp),
    ) {
        cells.forEachIndexed { index, cell ->
            Text(
                cell,
                modifier = Modifier.weight(1f),
                style = if (header) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
                color = if (index == cells.lastIndex && lastColor != null) lastColor else Color.Unspecified,
            )
        }
    }
    HorizontalDivider()
}
