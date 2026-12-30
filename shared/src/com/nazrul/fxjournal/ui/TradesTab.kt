package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.nazrul.fxjournal.domain.calc.TradeResult
import com.nazrul.fxjournal.domain.calc.result
import com.nazrul.fxjournal.domain.calc.toUsd
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.stringResource

/** The record being edited; a null record means a new one. */
data class Editing<T>(val record: T?)

@Composable
fun resultText(trade: Trade): String = stringResource(
    when (trade.result()) {
        TradeResult.WIN -> Res.string.win
        TradeResult.LOSS -> Res.string.loss
        TradeResult.BREAKEVEN -> Res.string.breakeven
        null -> Res.string.open
    },
)

@Composable
fun TradesTab(
    state: JournalState,
    viewModel: JournalViewModel,
    wide: Boolean,
    openId: String?,
    onOpened: () -> Unit,
) {
    val data = state.data
    val accounts = data.accounts.associateBy { it.id }
    val trades = data.trades
        .filter { state.status.accountFilter == null || it.plan.accountId == state.status.accountFilter }
        .sortedWith(compareByDescending<Trade> { it.plan.date }.thenByDescending { it.createdAt })
    var editing by remember { mutableStateOf<Editing<Trade>?>(null) }
    // The filled trade appears once it has been saved.
    LaunchedEffect(openId, data.trades) {
        data.trades.find { it.id == openId }?.let {
            editing = Editing(it)
            onOpened()
        }
    }

    fun usd(trade: Trade): Decimal? {
        val account = accounts[trade.plan.accountId] ?: return null
        return trade.profitLoss?.toUsd(account.type)
    }

    val headings = listOf(
        stringResource(Res.string.date), stringResource(Res.string.account), stringResource(Res.string.pair),
        stringResource(Res.string.direction), stringResource(Res.string.planned_rr), stringResource(Res.string.profit_loss_short),
    )
    val buy = stringResource(Res.string.buy)
    val sell = stringResource(Res.string.sell)

    RecordList(
        items = trades,
        addLabel = stringResource(Res.string.add_trade),
        emptyText = stringResource(Res.string.empty_trades),
        canAdd = data.accounts.isNotEmpty(),
        onAdd = { editing = Editing(null) },
        reset = { ResetAll(DataGroup.TRADES, data.trades.isNotEmpty()) },
        header = if (wide) ({ TableRow(headings, header = true) }) else null,
    ) { trade ->
        val plan = trade.plan
        val profit = usd(trade)
        val amount = "${resultText(trade)} ${profit?.let(::signedUsd).orEmpty()}".trim()
        val color = profitColor(profit ?: Decimal.ZERO)
        val direction = if (trade.direction == Direction.BUY) buy else sell
        val account = accounts[plan.accountId]?.name.orEmpty()
        val open = { editing = Editing(trade) }
        if (wide) {
            TableRow(
                listOf(dateText(plan.date), account, "${plan.pair} ${plan.timeframe}", direction, riskRewardText(plan.entry, plan.stopLoss, plan.takeProfit), amount),
                lastColor = color,
                onClick = open,
            )
        } else {
            RecordCard(onClick = open) {
                Text("${plan.pair} ${plan.timeframe} · $direction", style = MaterialTheme.typography.titleMedium)
                Text("${dateText(plan.date)} · $account · R:R ${riskRewardText(plan.entry, plan.stopLoss, plan.takeProfit)}")
                Text(amount, color = color)
            }
        }
    }

    editing?.let { TradeForm(it.record, state, viewModel) { editing = null } }
}

@Composable
private fun TradeForm(trade: Trade?, state: JournalState, viewModel: JournalViewModel, onClose: () -> Unit) {
    val fields = remember { PlanFields(trade?.plan, state.data, state.status.accountFilter) }
    var direction by remember { mutableStateOf(trade?.direction ?: Direction.BUY) }
    var profit by remember { mutableStateOf(trade?.profitLoss?.toString().orEmpty()) }
    var error by remember { mutableStateOf<InputError?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormDialog(
        title = stringResource(if (trade == null) Res.string.add_trade else Res.string.edit_trade),
        error = error,
        onDismiss = onClose,
        onDelete = if (trade != null) ({ confirmDelete = true }) else null,
        onSave = {
            val plan = fields.toPlan()
            if (plan == null || !isNumberOrEmpty(profit)) {
                error = InputError.BAD_NUMBER
            } else {
                val saved = Trade(
                    id = trade?.id ?: newId(),
                    updatedAt = now(),
                    plan = plan,
                    direction = direction,
                    createdAt = trade?.createdAt ?: now(),
                    profitLoss = numberOrNull(profit),
                )
                viewModel.saveTrade(saved) { if (it == null) onClose() else error = it }
            }
        },
    ) {
        Choices(
            stringResource(Res.string.direction),
            listOf(Direction.BUY.name to stringResource(Res.string.buy), Direction.SELL.name to stringResource(Res.string.sell)),
            direction.name,
        ) { direction = Direction.valueOf(it) }
        Field(stringResource(Res.string.profit_loss), profit) { profit = it }
        if (state.data.accounts.firstOrNull { it.id == fields.accountId }?.type == AccountType.CENT) {
            Text(stringResource(Res.string.cent_hint))
        }
        PlanInputs(fields, state.data)
    }
    if (confirmDelete && trade != null) {
        ConfirmDialog(stringResource(Res.string.confirm_delete), { confirmDelete = false }) {
            viewModel.deleteTrade(trade.id)
            onClose()
        }
    }
}
