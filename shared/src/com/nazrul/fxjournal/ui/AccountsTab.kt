package com.nazrul.fxjournal.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.nazrul.fxjournal.domain.calc.balance
import com.nazrul.fxjournal.domain.calc.toUsd
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun AccountsTab(state: JournalState, viewModel: JournalViewModel) {
    val data = state.data
    var editing by remember { mutableStateOf<Editing<Account>?>(null) }

    RecordList(
        items = data.accounts.sortedBy { it.name.lowercase() },
        addLabel = stringResource(Res.string.add_account),
        emptyText = stringResource(Res.string.empty_accounts),
        canAdd = true,
        onAdd = { editing = Editing(null) },
    ) { account ->
        val current = balance(listOf(account), data.trades, data.cashFlows)
        RecordCard(onClick = { editing = Editing(account) }) {
            val type = stringResource(if (account.type == AccountType.CENT) Res.string.cent else Res.string.usd)
            Text("${account.name} · $type", style = MaterialTheme.typography.titleMedium)
            Text("${stringResource(Res.string.starting_balance)}: ${signedUsd(account.startingBalance.toUsd(account.type)).removePrefix("+")}")
            Text("${stringResource(Res.string.balance)}: ${signedUsd(current).removePrefix("+")}")
        }
    }

    editing?.let { AccountForm(it.record, viewModel) { editing = null } }
}

@Composable
private fun AccountForm(account: Account?, viewModel: JournalViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf(account?.name.orEmpty()) }
    var start by remember { mutableStateOf(account?.startingBalance?.toString().orEmpty()) }
    var type by remember { mutableStateOf(account?.type ?: AccountType.USD) }
    var error by remember { mutableStateOf<InputError?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormDialog(
        title = stringResource(if (account == null) Res.string.add_account else Res.string.edit_account),
        error = error,
        onDismiss = onClose,
        onSave = {
            val value = numberOrNull(start)
            if (value == null) {
                error = InputError.BAD_NUMBER
            } else {
                val saved = Account(account?.id ?: newId(), now(), name, value, type)
                viewModel.saveAccount(saved) { if (it == null) onClose() else error = it }
            }
        },
    ) {
        Field(stringResource(Res.string.name), name) { name = it }
        Choices(
            stringResource(Res.string.type),
            listOf(AccountType.USD.name to stringResource(Res.string.usd), AccountType.CENT.name to stringResource(Res.string.cent)),
            type.name,
        ) { type = AccountType.valueOf(it) }
        if (type == AccountType.CENT) Text(stringResource(Res.string.cent_hint))
        Field(stringResource(Res.string.starting_balance), start) { start = it }
        if (account != null) TextButton(onClick = { confirmDelete = true }) { Text(stringResource(Res.string.delete)) }
    }
    if (confirmDelete && account != null) {
        ConfirmDialog(stringResource(Res.string.confirm_delete), { confirmDelete = false }) {
            viewModel.deleteAccount(account.id)
            onClose()
        }
    }
}
