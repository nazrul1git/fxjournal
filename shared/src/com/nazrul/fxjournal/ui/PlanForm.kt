package com.nazrul.fxjournal.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.nazrul.fxjournal.domain.calc.plannedRiskReward
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.presentation.today
import com.nazrul.fxjournal.res.*
import kotlin.math.roundToLong
import org.jetbrains.compose.resources.stringResource

fun riskRewardText(entry: Decimal?, stopLoss: Decimal?, takeProfit: Decimal?): String {
    val ratio = plannedRiskReward(entry, stopLoss, takeProfit) ?: return "—"
    val hundredths = (ratio * 100).roundToLong()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

/** Empty text is a valid "no value"; anything else must be a number. */
fun numberOrNull(text: String): Decimal? = Decimal.parse(text.trim())

fun isNumberOrEmpty(text: String): Boolean = text.isBlank() || numberOrNull(text) != null

/** Editable planning fields shared by trades and limit orders. */
class PlanFields(initial: Plan?, data: AppData, accountFilter: String?) {
    private val settings = data.settings
    var date by mutableStateOf(initial?.date ?: today())
    var accountId by mutableStateOf(
        initial?.accountId
            ?: accountFilter
            ?: settings.lastAccountId?.takeIf { id -> data.accounts.any { it.id == id } }
            ?: data.accounts.firstOrNull()?.id.orEmpty(),
    )
    var pair by mutableStateOf(initial?.pair ?: settings.lastPair ?: settings.pairs.firstOrNull().orEmpty())
    var timeframe by mutableStateOf(initial?.timeframe ?: "1H")
    var session by mutableStateOf(initial?.session)
    var entry by mutableStateOf(initial?.entry?.toString().orEmpty())
    var stopLoss by mutableStateOf(initial?.stopLoss?.toString().orEmpty())
    var takeProfit by mutableStateOf(initial?.takeProfit?.toString().orEmpty())
    var lotSize by mutableStateOf(initial?.lotSize?.toString().orEmpty())
    var setup by mutableStateOf(initial?.setup.orEmpty())
    var mistakeTag by mutableStateOf(initial?.mistakeTag)
    var notes by mutableStateOf(initial?.notes.orEmpty())
    var screenshotUrl by mutableStateOf(initial?.screenshotUrl.orEmpty())

    /** null if a number field holds something that is not a number. */
    fun toPlan(): Plan? {
        if (!listOf(entry, stopLoss, takeProfit, lotSize).all(::isNumberOrEmpty)) return null
        return Plan(
            date = date,
            accountId = accountId,
            pair = pair,
            timeframe = timeframe,
            session = session,
            entry = numberOrNull(entry),
            stopLoss = numberOrNull(stopLoss),
            takeProfit = numberOrNull(takeProfit),
            lotSize = numberOrNull(lotSize),
            setup = setup.trim(),
            mistakeTag = mistakeTag,
            notes = notes.trim(),
            screenshotUrl = screenshotUrl.trim().ifEmpty { null },
        )
    }
}

@Composable
fun PlanInputs(fields: PlanFields, data: AppData) {
    val settings = data.settings
    DateField(fields.date) { fields.date = it }
    Choices(stringResource(Res.string.account), data.accounts.map { it.id to it.name }, fields.accountId) { fields.accountId = it }
    ListChoices(stringResource(Res.string.pair), settings.pairs, fields.pair) { fields.pair = it.orEmpty() }
    ListChoices(stringResource(Res.string.timeframe), settings.tradeTimeframes, fields.timeframe) { fields.timeframe = it.orEmpty() }
    ListChoices(stringResource(Res.string.session), settings.sessions, fields.session, optional = true) { fields.session = it }
    Field(stringResource(Res.string.entry), fields.entry) { fields.entry = it }
    Field(stringResource(Res.string.stop_loss), fields.stopLoss) { fields.stopLoss = it }
    Field(stringResource(Res.string.take_profit), fields.takeProfit) { fields.takeProfit = it }
    Text("${stringResource(Res.string.planned_rr)}: ${riskRewardText(numberOrNull(fields.entry), numberOrNull(fields.stopLoss), numberOrNull(fields.takeProfit))}")
    Field(stringResource(Res.string.lot_size), fields.lotSize) { fields.lotSize = it }
    Field(stringResource(Res.string.setup), fields.setup) { fields.setup = it }
    ListChoices(stringResource(Res.string.mistake), settings.mistakeTags, fields.mistakeTag, optional = true) { fields.mistakeTag = it }
    Field(stringResource(Res.string.notes), fields.notes, lines = 2) { fields.notes = it }
    Field(stringResource(Res.string.screenshot), fields.screenshotUrl) { fields.screenshotUrl = it }
}
