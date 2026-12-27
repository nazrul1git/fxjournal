package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.InputError
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

@Composable
fun AnalysisForm(
    row: Analysis?,
    date: LocalDate,
    pair: String,
    timeframe: String,
    settings: AppSettings,
    viewModel: JournalViewModel,
    onClose: () -> Unit,
) {
    var trend by remember { mutableStateOf(row?.trend) }
    var marketState by remember { mutableStateOf(row?.marketState) }
    var zone by remember { mutableStateOf(row?.premiumDiscount) }
    var keyLevel by remember { mutableStateOf(row?.keyLevel.orEmpty()) }
    var liquidity by remember { mutableStateOf(row?.liquidity.orEmpty()) }
    var orderBlock by remember { mutableStateOf(row?.orderBlockFvg.orEmpty()) }
    var bos by remember { mutableStateOf(row?.bosMss.orEmpty()) }
    var action by remember { mutableStateOf(row?.action) }
    var chart by remember { mutableStateOf(row?.chartUrl.orEmpty()) }
    var notes by remember { mutableStateOf(row?.notes.orEmpty()) }
    var error by remember { mutableStateOf<InputError?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormDialog(
        title = "$pair $timeframe · ${dateText(date)}",
        error = error,
        onDismiss = onClose,
        onSave = {
            val saved = Analysis(
                id = row?.id ?: newId(), updatedAt = now(), date = date, pair = pair, timeframe = timeframe,
                trend = trend, marketState = marketState, premiumDiscount = zone, keyLevel = keyLevel.trim(),
                liquidity = liquidity.trim(), orderBlockFvg = orderBlock.trim(), bosMss = bos.trim(),
                action = action, chartUrl = chart.trim().ifEmpty { null }, notes = notes.trim(),
            )
            viewModel.saveAnalysis(saved) { if (it == null) onClose() else error = it }
        },
    ) {
        ListChoices(stringResource(Res.string.trend), settings.trends, trend, optional = true) { trend = it }
        ListChoices(stringResource(Res.string.market_state), settings.marketStates, marketState, optional = true) { marketState = it }
        ListChoices(stringResource(Res.string.premium_discount), settings.premiumDiscount, zone, optional = true) { zone = it }
        ListChoices(stringResource(Res.string.action), settings.actions, action, optional = true) { action = it }
        Field(stringResource(Res.string.key_level), keyLevel) { keyLevel = it }
        Field(stringResource(Res.string.liquidity), liquidity) { liquidity = it }
        Field(stringResource(Res.string.ob_fvg), orderBlock) { orderBlock = it }
        Field(stringResource(Res.string.bos_mss), bos) { bos = it }
        Field(stringResource(Res.string.chart_link), chart) { chart = it }
        Field(stringResource(Res.string.notes), notes, lines = 3) { notes = it }
        if (row != null) TextButton(onClick = { confirmDelete = true }) { Text(stringResource(Res.string.delete)) }
    }
    if (confirmDelete && row != null) {
        ConfirmDialog(stringResource(Res.string.confirm_delete), { confirmDelete = false }) {
            viewModel.deleteAnalysis(row.id)
            onClose()
        }
    }
}

/** High and low typed side by side. */
private class RangeFields(initial: PriceRange) {
    var high by mutableStateOf(initial.high?.toString().orEmpty())
    var low by mutableStateOf(initial.low?.toString().orEmpty())
    val valid: Boolean get() = isNumberOrEmpty(high) && isNumberOrEmpty(low)
    fun toRange() = PriceRange(numberOrNull(high), numberOrNull(low))
}

@Composable
private fun RangeInput(highLabel: String, lowLabel: String, fields: RangeFields) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { Field(highLabel, fields.high) { fields.high = it } }
        Box(Modifier.weight(1f)) { Field(lowLabel, fields.low) { fields.low = it } }
    }
}

@Composable
fun PlanDayForm(
    plan: DailyPlan?,
    date: LocalDate,
    pair: String,
    settings: AppSettings,
    viewModel: JournalViewModel,
    onClose: () -> Unit,
) {
    var bias by remember { mutableStateOf(plan?.htfBias) }
    val month = remember { RangeFields(plan?.previousMonth ?: PriceRange()) }
    val week = remember { RangeFields(plan?.previousWeek ?: PriceRange()) }
    val previousDay = remember { RangeFields(plan?.previousDay ?: PriceRange()) }
    val asia = remember { RangeFields(plan?.asia ?: PriceRange()) }
    val london = remember { RangeFields(plan?.london ?: PriceRange()) }
    val newYork = remember { RangeFields(plan?.newYork ?: PriceRange()) }
    var news by remember { mutableStateOf(plan?.news.orEmpty()) }
    var dxy by remember { mutableStateOf(plan?.dxyBias) }
    var smt by remember { mutableStateOf(plan?.smt) }
    var planA by remember { mutableStateOf(plan?.planA.orEmpty()) }
    var planB by remember { mutableStateOf(plan?.planB.orEmpty()) }
    var invalidation by remember { mutableStateOf(plan?.invalidation.orEmpty()) }
    var review by remember { mutableStateOf(plan?.review) }
    var lesson by remember { mutableStateOf(plan?.lesson.orEmpty()) }
    var error by remember { mutableStateOf<InputError?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    FormDialog(
        title = "$pair · ${dateText(date)}",
        error = error,
        onDismiss = onClose,
        onSave = {
            if (!listOf(month, week, previousDay, asia, london, newYork).all { it.valid }) {
                error = InputError.BAD_NUMBER
            } else {
                val saved = DailyPlan(
                    id = plan?.id ?: newId(), updatedAt = now(), date = date, pair = pair, htfBias = bias,
                    previousMonth = month.toRange(), previousWeek = week.toRange(), previousDay = previousDay.toRange(),
                    asia = asia.toRange(), london = london.toRange(), newYork = newYork.toRange(),
                    news = news.trim(), dxyBias = dxy, smt = smt, planA = planA.trim(), planB = planB.trim(),
                    invalidation = invalidation.trim(), review = review, lesson = lesson.trim(),
                )
                viewModel.saveDailyPlan(saved) { if (it == null) onClose() else error = it }
            }
        },
    ) {
        ListChoices(stringResource(Res.string.htf_bias), settings.trends, bias, optional = true) { bias = it }
        RangeInput(stringResource(Res.string.pmh), stringResource(Res.string.pml), month)
        RangeInput(stringResource(Res.string.pwh), stringResource(Res.string.pwl), week)
        RangeInput(stringResource(Res.string.pdh), stringResource(Res.string.pdl), previousDay)
        RangeInput(stringResource(Res.string.asia_high), stringResource(Res.string.asia_low), asia)
        RangeInput(stringResource(Res.string.london_high), stringResource(Res.string.london_low), london)
        RangeInput(stringResource(Res.string.ny_high), stringResource(Res.string.ny_low), newYork)
        Field(stringResource(Res.string.news), news) { news = it }
        ListChoices(stringResource(Res.string.dxy_bias), settings.trends, dxy, optional = true) { dxy = it }
        ListChoices(stringResource(Res.string.smt), settings.smt, smt, optional = true) { smt = it }
        Field(stringResource(Res.string.plan_a), planA, lines = 2) { planA = it }
        Field(stringResource(Res.string.plan_b), planB, lines = 2) { planB = it }
        Field(stringResource(Res.string.invalidation), invalidation) { invalidation = it }
        ListChoices(stringResource(Res.string.review), settings.reviews, review, optional = true) { review = it }
        Field(stringResource(Res.string.lesson), lesson, lines = 2) { lesson = it }
        if (plan != null) TextButton(onClick = { confirmDelete = true }) { Text(stringResource(Res.string.delete)) }
    }
    if (confirmDelete && plan != null) {
        ConfirmDialog(stringResource(Res.string.confirm_delete), { confirmDelete = false }) {
            viewModel.deleteDailyPlan(plan.id)
            onClose()
        }
    }
}
