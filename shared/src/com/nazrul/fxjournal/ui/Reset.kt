package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

/** Deletes all records of one group, after saving a snapshot. */
val LocalReset = staticCompositionLocalOf<(DataGroup) -> Unit> { {} }

/** A "Reset all …" button that asks for the word RESET first. */
@Composable
fun ResetAll(group: DataGroup, enabled: Boolean) {
    val reset = LocalReset.current
    var asking by remember { mutableStateOf(false) }
    val label = stringResource(
        when (group) {
            DataGroup.TRADES -> Res.string.reset_trades
            DataGroup.ORDERS -> Res.string.reset_orders
            DataGroup.CASH_FLOWS -> Res.string.reset_cash
            DataGroup.ANALYSES -> Res.string.reset_analyses
            DataGroup.DAILY_PLANS -> Res.string.reset_plans
        },
    )
    OutlinedButton(onClick = { asking = true }, enabled = enabled) {
        Text(label, color = if (enabled) MaterialTheme.colorScheme.error else LocalContentColor.current)
    }
    if (asking) {
        var typed by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(Res.string.reset_hint))
                    Text(stringResource(Res.string.reset_type))
                    Field("RESET", typed) { typed = it }
                }
            },
            confirmButton = {
                Button(enabled = typed == "RESET", onClick = {
                    reset(group)
                    asking = false
                }) { Text(stringResource(Res.string.reset)) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(Res.string.cancel)) } },
        )
    }
}
