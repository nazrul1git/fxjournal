package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.presentation.JournalState
import com.nazrul.fxjournal.presentation.JournalViewModel
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

private val tabs = listOf(Res.string.tab_trades, Res.string.tab_orders, Res.string.tab_cash, Res.string.tab_accounts)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JournalScreen(state: JournalState, viewModel: JournalViewModel, wide: Boolean) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // The trade to open after a limit order is filled.
    var openTrade by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { index, title ->
                FilterChip(selected = tab == index, onClick = { tab = index }, label = { Text(stringResource(title)) })
            }
        }
        if (tab != 3) AccountFilter(state, viewModel)
        HorizontalDivider()
        when (tab) {
            0 -> TradesTab(state, viewModel, wide, openTrade) { openTrade = null }
            1 -> OrdersTab(state, viewModel) { openTrade = it; tab = 0 }
            2 -> CashTab(state, viewModel)
            else -> AccountsTab(state, viewModel)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountFilter(state: JournalState, viewModel: JournalViewModel) {
    if (state.data.accounts.size < 2) return
    FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.status.accountFilter == null,
            onClick = { viewModel.filterByAccount(null) },
            label = { Text(stringResource(Res.string.all_accounts)) },
        )
        state.data.accounts.forEach { account ->
            FilterChip(
                selected = state.status.accountFilter == account.id,
                onClick = { viewModel.filterByAccount(account.id) },
                label = { Text(account.name) },
            )
        }
    }
}

/** A list with an add button above it and an empty state. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> RecordList(
    items: List<T>,
    addLabel: String,
    emptyText: String,
    canAdd: Boolean,
    onAdd: () -> Unit,
    header: (@Composable () -> Unit)? = null,
    reset: (@Composable () -> Unit)? = null,
    row: @Composable (T) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(if (header == null) 8.dp else 0.dp),
    ) {
        item {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (canAdd) Button(onClick = onAdd) { Text(addLabel) } else Text(stringResource(Res.string.need_account))
                reset?.invoke()
            }
        }
        if (items.isEmpty()) {
            if (canAdd) item { Text(emptyText, Modifier.padding(vertical = 24.dp).fillMaxWidth()) }
        } else {
            if (header != null) item { header() }
            items(items) { row(it) }
        }
    }
}
