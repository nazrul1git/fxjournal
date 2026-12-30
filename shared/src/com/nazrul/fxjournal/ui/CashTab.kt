package com.nazrul.fxjournal.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.nazrul.fxjournal.domain.calc.toUsd
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun CashTab(state: JournalState, viewModel: JournalViewModel) {
    val data = state.data
    val accounts = data.accounts.associateBy { it.id }
    val flows = data.cashFlows
        .filter { state.status.accountFilter == null || it.accountId == state.status.accountFilter }
        .sortedByDescending { it.date }
    var editing by remember { mutableStateOf<Editing<CashFlow>?>(null) }

    RecordList(
        items = flows,
        addLabel = stringResource(Res.string.add_cash),
        emptyText = stringResource(Res.string.empty_cash),
        canAdd = data.accounts.isNotEmpty(),
        onAdd = { editing = Editing(null) },
        reset = { ResetAll(DataGroup.CASH_FLOWS, data.cashFlows.isNotEmpty()) },
    ) { flow ->
        val account = accounts[flow.accountId]
        val amount = account?.let { flow.amount.toUsd(it.type) } ?: Decimal.ZERO
        val signed = if (flow.type == CashFlowType.DEPOSIT) amount else -amount
        RecordCard(onClick = { editing = Editing(flow) }) {
            Text(
                stringResource(if (flow.type == CashFlowType.DEPOSIT) Res.string.deposit else Res.string.withdrawal),
                style = MaterialTheme.typography.titleMedium,
            )
            Text("${dateText(flow.date)} · ${account?.name.orEmpty()}")
            Text(signedUsd(signed))
        }
    }

    editing?.let { CashForm(it.record, state, viewModel) { editing = null } }
}

@Composable
private fun CashForm(flow: CashFlow?, state: JournalState, viewModel: JournalViewModel, onClose: () -> Unit) {
    var date by remember { mutableStateOf(flow?.date ?: today()) }
    var accountId by remember {
        mutableStateOf(flow?.accountId ?: state.status.accountFilter ?: state.data.accounts.firstOrNull()?.id.orEmpty())
    }
    var type by remember { mutableStateOf(flow?.type ?: CashFlowType.DEPOSIT) }
    var amount by remember { mutableStateOf(flow?.amount?.toString().orEmpty()) }
    var error by remember { mutableStateOf<InputError?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormDialog(
        title = stringResource(if (flow == null) Res.string.add_cash else Res.string.edit_cash),
        error = error,
        onDismiss = onClose,
        onDelete = if (flow != null) ({ confirmDelete = true }) else null,
        onSave = {
            val value = numberOrNull(amount)
            if (value == null) {
                error = InputError.BAD_NUMBER
            } else {
                val saved = CashFlow(flow?.id ?: newId(), now(), date, accountId, type, value)
                viewModel.saveCashFlow(saved) { if (it == null) onClose() else error = it }
            }
        },
    ) {
        DateField(date) { date = it }
        Choices(stringResource(Res.string.account), state.data.accounts.map { it.id to it.name }, accountId) { accountId = it }
        Choices(
            stringResource(Res.string.type),
            listOf(
                CashFlowType.DEPOSIT.name to stringResource(Res.string.deposit),
                CashFlowType.WITHDRAWAL.name to stringResource(Res.string.withdrawal),
            ),
            type.name,
        ) { type = CashFlowType.valueOf(it) }
        Field(stringResource(Res.string.amount), amount) { amount = it }
        if (state.data.accounts.firstOrNull { it.id == accountId }?.type == AccountType.CENT) {
            Text(stringResource(Res.string.cent_hint))
        }
    }
    if (confirmDelete && flow != null) {
        ConfirmDialog(stringResource(Res.string.confirm_delete), { confirmDelete = false }) {
            viewModel.deleteCashFlow(flow.id)
            onClose()
        }
    }
}
