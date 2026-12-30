package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OrdersTab(state: JournalState, viewModel: JournalViewModel, onFilled: (tradeId: String) -> Unit) {
    val data = state.data
    val accounts = data.accounts.associateBy { it.id }
    val orders = data.orders
        .filter { state.status.accountFilter == null || it.plan.accountId == state.status.accountFilter }
        .sortedByDescending { it.plan.date }
    var editing by remember { mutableStateOf<Editing<LimitOrder>?>(null) }
    var filling by remember { mutableStateOf<LimitOrder?>(null) }
    var removing by remember { mutableStateOf<LimitOrder?>(null) }

    RecordList(
        items = orders,
        addLabel = stringResource(Res.string.add_order),
        emptyText = stringResource(Res.string.empty_orders),
        canAdd = data.accounts.isNotEmpty(),
        onAdd = { editing = Editing(null) },
        reset = { ResetAll(DataGroup.ORDERS, data.orders.isNotEmpty()) },
    ) { order ->
        val plan = order.plan
        val type = stringResource(if (order.type == OrderType.BUY_LIMIT) Res.string.buy_limit else Res.string.sell_limit)
        RecordCard(onClick = { editing = Editing(order) }) {
            Text("${plan.pair} ${plan.timeframe} · $type", style = MaterialTheme.typography.titleMedium)
            Text("${dateText(plan.date)} · ${accounts[plan.accountId]?.name.orEmpty()} · R:R ${riskRewardText(plan.entry, plan.stopLoss, plan.takeProfit)}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { filling = order }) { Text(stringResource(Res.string.fill)) }
                TextButton(onClick = { removing = order }) { Text(stringResource(Res.string.cancel_order)) }
                TextButton(onClick = { removing = order }) { Text(stringResource(Res.string.expire_order)) }
            }
        }
    }

    editing?.let { OrderForm(it.record, state, viewModel) { editing = null } }
    filling?.let { order ->
        ConfirmDialog(stringResource(Res.string.confirm_fill), { filling = null }) { onFilled(viewModel.fillOrder(order)) }
    }
    removing?.let { order ->
        ConfirmDialog(stringResource(Res.string.confirm_remove_order), { removing = null }) { viewModel.removeOrder(order) }
    }
}

@Composable
private fun OrderForm(order: LimitOrder?, state: JournalState, viewModel: JournalViewModel, onClose: () -> Unit) {
    val fields = remember { PlanFields(order?.plan, state.data, state.status.accountFilter) }
    var type by remember { mutableStateOf(order?.type ?: OrderType.BUY_LIMIT) }
    var error by remember { mutableStateOf<InputError?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormDialog(
        title = stringResource(if (order == null) Res.string.add_order else Res.string.edit_order),
        error = error,
        onDismiss = onClose,
        onDelete = if (order != null) ({ confirmDelete = true }) else null,
        onSave = {
            val plan = fields.toPlan()
            if (plan == null) {
                error = InputError.BAD_NUMBER
            } else {
                val saved = LimitOrder(order?.id ?: newId(), now(), plan, type)
                viewModel.saveOrder(saved) { if (it == null) onClose() else error = it }
            }
        },
    ) {
        Choices(
            stringResource(Res.string.order_type),
            listOf(
                OrderType.BUY_LIMIT.name to stringResource(Res.string.buy_limit),
                OrderType.SELL_LIMIT.name to stringResource(Res.string.sell_limit),
            ),
            type.name,
        ) { type = OrderType.valueOf(it) }
        PlanInputs(fields, state.data)
    }
    if (confirmDelete && order != null) {
        ConfirmDialog(stringResource(Res.string.confirm_delete), { confirmDelete = false }) {
            viewModel.removeOrder(order)
            onClose()
        }
    }
}
