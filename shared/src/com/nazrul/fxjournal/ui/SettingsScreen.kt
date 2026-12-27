package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.model.AppData
import com.nazrul.fxjournal.domain.model.AppSettings
import com.nazrul.fxjournal.domain.model.DstRule
import com.nazrul.fxjournal.presentation.BackupViewModel
import com.nazrul.fxjournal.presentation.JournalViewModel
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

private val tabs = listOf(Res.string.lists, Res.string.tab_backup, Res.string.tab_time)

@Composable
fun SettingsScreen(data: AppData, viewModel: JournalViewModel, backup: BackupViewModel, tab: Int, onTab: (Int) -> Unit) {
    var confirmDefaults by remember { mutableStateOf(false) }
    var restored by remember { mutableStateOf(0) }
    if (confirmDefaults) {
        ConfirmDialog(
            stringResource(Res.string.restore_defaults_confirm),
            onDismiss = { confirmDefaults = false },
            onConfirm = { backup.restoreDefaultSettings { restored++ } },
        )
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { index, title ->
                FilterChip(selected = tab == index, onClick = { onTab(index) }, label = { Text(stringResource(title)) })
            }
        }
        HorizontalDivider()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // A new key makes the forms read the settings again after they are restored.
            key(restored) {
                when (tab) {
                    0 -> ListsTab(data.settings, viewModel)
                    1 -> BackupTab(data, backup)
                    else -> TimeTab(backup)
                }
            }
            HorizontalDivider()
            OutlinedButton(onClick = { confirmDefaults = true }) { Text(stringResource(Res.string.restore_defaults)) }
            if (restored > 0) Text(stringResource(Res.string.defaults_restored))
            Credit()
        }
    }
}

private fun items(text: String) = text.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()

@Composable
private fun ListsTab(settings: AppSettings, viewModel: JournalViewModel) {
    var pairs by remember { mutableStateOf(settings.pairs.joinToString(", ")) }
    var timeframes by remember { mutableStateOf(settings.tradeTimeframes.joinToString(", ")) }
    val marketSessions = remember { settings.marketSessions.map(::WindowDraft).toMutableStateList() }
    val killZones = remember { settings.killZones.map(::WindowDraft).toMutableStateList() }
    var mistakes by remember { mutableStateOf(settings.mistakeTags.joinToString(", ")) }
    var marketStates by remember { mutableStateOf(settings.marketStates.joinToString(", ")) }
    var actions by remember { mutableStateOf(settings.actions.joinToString(", ")) }
    var zones by remember { mutableStateOf(settings.premiumDiscount.joinToString(", ")) }
    var message by remember { mutableStateOf<String?>(null) }

    val saved = stringResource(Res.string.saved)
    val badTime = stringResource(Res.string.error_window)
    val empty = stringResource(Res.string.error_list_empty)
    val failed = stringResource(Res.string.error_storage)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(Res.string.lists), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(Res.string.lists_hint))
        Field(stringResource(Res.string.list_pairs), pairs, lines = 2) { pairs = it }
        Field(stringResource(Res.string.list_trade_timeframes), timeframes) { timeframes = it }
        Field(stringResource(Res.string.list_mistakes), mistakes, lines = 2) { mistakes = it }
        Field(stringResource(Res.string.list_market_states), marketStates, lines = 2) { marketStates = it }
        Field(stringResource(Res.string.list_actions), actions) { actions = it }
        Field(stringResource(Res.string.list_premium_discount), zones) { zones = it }
        HorizontalDivider()
        Text(stringResource(Res.string.windows_hint), style = MaterialTheme.typography.bodySmall)
        WindowsEditor(stringResource(Res.string.sessions), marketSessions, DstRule.NONE)
        HorizontalDivider()
        WindowsEditor(stringResource(Res.string.kill_zones), killZones, DstRule.US)
        Button(onClick = {
            val sessionRows = marketSessions.mapNotNull { it.toWindow() }
            val zoneRows = killZones.mapNotNull { it.toWindow() }
            if (sessionRows.size != marketSessions.size || zoneRows.size != killZones.size) {
                message = badTime
                return@Button
            }
            val next = settings.copy(
                pairs = items(pairs),
                tradeTimeframes = items(timeframes),
                // The trade form's Session choices are the kill zone names.
                sessions = zoneRows.map { it.name }.distinct(),
                marketSessions = sessionRows,
                killZones = zoneRows,
                mistakeTags = items(mistakes),
                marketStates = items(marketStates),
                actions = items(actions),
                premiumDiscount = items(zones),
            )
            val lists = listOf(next.pairs, next.tradeTimeframes, next.sessions, next.mistakeTags, next.marketStates, next.actions, next.premiumDiscount)
            if (lists.any { it.isEmpty() }) {
                message = empty
            } else {
                viewModel.saveSettings(next) { message = if (it == null) saved else failed }
            }
        }) { Text(stringResource(Res.string.save)) }
        message?.let { Text(it) }
    }
}
