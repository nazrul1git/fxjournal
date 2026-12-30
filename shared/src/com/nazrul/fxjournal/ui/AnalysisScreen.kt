package com.nazrul.fxjournal.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.domain.model.*
import com.nazrul.fxjournal.domain.repository.DataGroup
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** Pairs from Settings, plus any that only exist in saved records. */
private fun allPairs(data: AppData): List<String> =
    (data.settings.pairs + data.analyses.map { it.pair } + data.dailyPlans.map { it.pair }).distinct()

private val tabs = listOf(Res.string.tab_pairs, Res.string.tab_diary, Res.string.tab_summary)

@Composable
fun AnalysisScreen(state: JournalState, viewModel: JournalViewModel, wide: Boolean) {
    var tab by rememberSaveable { mutableStateOf(0) }
    var pair by rememberSaveable {
        mutableStateOf(state.data.settings.lastPair ?: state.data.settings.pairs.firstOrNull().orEmpty())
    }
    var day by rememberSaveable { mutableStateOf(today().toEpochDays().toInt()) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            tabs.forEachIndexed { index, title ->
                FilterChip(selected = tab == index, onClick = { tab = index }, label = { Text(stringResource(title)) })
            }
        }
        HorizontalDivider()
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (tab) {
                0 -> PairsTab(state.data, wide) { pair = it; tab = 1 }
                1 -> DiaryTab(
                    state.data, viewModel, pair, LocalDate.fromEpochDays(day),
                    onPair = { pair = it },
                    onDate = { day = it.toEpochDays().toInt() },
                )
                else -> SummaryTab(state.data, wide)
            }
        }
    }
}

@Composable
private fun PairsTab(data: AppData, wide: Boolean, onOpen: (String) -> Unit) {
    val timeframes = data.settings.analysisTimeframes
    val date = today()
    val rows = remember(data, date) {
        allPairs(data).map { pairOverview(data.analyses, data.dailyPlans, it, timeframes, date) }
    }
    Text(stringResource(Res.string.pairs_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (wide) {
        TableRow(
            listOf(stringResource(Res.string.pair)) + timeframes + listOf(
                stringResource(Res.string.confluence), stringResource(Res.string.latest_action), stringResource(Res.string.htf_bias),
                stringResource(Res.string.plan_a), stringResource(Res.string.invalidation), stringResource(Res.string.last_update),
                stringResource(Res.string.filled_today),
            ),
            header = true,
        )
        rows.forEach { row ->
            TableRow(
                listOf(row.pair) + timeframes.map { row.trends[it] ?: "-" } + listOf(
                    row.confluence.label, row.latestAction ?: "-", row.htfBias ?: "-", row.planA.ifBlank { "-" },
                    row.invalidation.ifBlank { "-" }, row.lastUpdate?.let(::dateText) ?: "-", "${row.filledToday}/${timeframes.size}",
                ),
                onClick = { onOpen(row.pair) },
            )
        }
    } else {
        rows.forEach { row ->
            RecordCard(onClick = { onOpen(row.pair) }) {
                Text("${row.pair} · ${row.confluence.label}", style = MaterialTheme.typography.titleMedium)
                Text(timeframes.joinToString("  ") { "$it: ${row.trends[it] ?: "-"}" })
                Text("${stringResource(Res.string.filled_today)}: ${row.filledToday}/${timeframes.size}")
                if (row.lastUpdate != null) {
                    Text("${stringResource(Res.string.latest_action)}: ${row.latestAction ?: "-"}")
                    Text("${stringResource(Res.string.htf_bias)}: ${row.htfBias ?: "-"}")
                    if (row.planA.isNotBlank()) Text("${stringResource(Res.string.plan_a)}: ${row.planA}")
                    if (row.invalidation.isNotBlank()) Text("${stringResource(Res.string.invalidation)}: ${row.invalidation}")
                    Text("${stringResource(Res.string.last_update)}: ${dateText(row.lastUpdate!!)}")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DiaryTab(
    data: AppData,
    viewModel: JournalViewModel,
    pair: String,
    date: LocalDate,
    onPair: (String) -> Unit,
    onDate: (LocalDate) -> Unit,
) {
    var editingTimeframe by remember { mutableStateOf<String?>(null) }
    var editingPlan by remember { mutableStateOf(false) }
    val rows = data.analyses.filter { it.date == date && it.pair == pair }.associateBy { it.timeframe }
    val plan = data.dailyPlans.firstOrNull { it.date == date && it.pair == pair }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ResetAll(DataGroup.ANALYSES, data.analyses.isNotEmpty())
        ResetAll(DataGroup.DAILY_PLANS, data.dailyPlans.isNotEmpty())
    }
    DateField(date, onDate)
    ListChoices(stringResource(Res.string.pair), allPairs(data), pair) { onPair(it.orEmpty()) }
    if (data.settings.analysisTimeframes.any { it !in rows }) {
        Button(onClick = { viewModel.newDay(date, pair) }) { Text(stringResource(Res.string.new_day)) }
    }
    Text("${stringResource(Res.string.alignment)}: ${timeframeAlignment(data.analyses, pair, date)}")

    data.settings.analysisTimeframes.forEach { timeframe ->
        val row = rows[timeframe]
        RecordCard(onClick = { editingTimeframe = timeframe }) {
            val trend = row?.trend ?: if (row?.isFilled == true) "-" else stringResource(Res.string.not_filled)
            Text("$timeframe · $trend", style = MaterialTheme.typography.titleMedium)
            val details = listOfNotNull(row?.marketState, row?.premiumDiscount, row?.action)
            if (details.isNotEmpty()) Text(details.joinToString(" · "))
            if (!row?.notes.isNullOrBlank()) Text(row!!.notes, maxLines = 3)
        }
    }

    RecordCard(onClick = { editingPlan = true }) {
        Text(stringResource(Res.string.daily_plan), style = MaterialTheme.typography.titleMedium)
        Text("${stringResource(Res.string.htf_bias)}: ${plan?.htfBias ?: "-"}")
        if (!plan?.planA.isNullOrBlank()) Text("${stringResource(Res.string.plan_a)}: ${plan!!.planA}")
        if (!plan?.invalidation.isNullOrBlank()) Text("${stringResource(Res.string.invalidation)}: ${plan!!.invalidation}")
        if (plan?.review != null) Text("${stringResource(Res.string.review)}: ${plan.review}")
        TextButton(onClick = { editingPlan = true }) { Text(stringResource(Res.string.edit_plan)) }
    }

    editingTimeframe?.let { timeframe ->
        AnalysisForm(rows[timeframe], date, pair, timeframe, data.settings, viewModel) { editingTimeframe = null }
    }
    if (editingPlan) PlanDayForm(plan, date, pair, data.settings, viewModel) { editingPlan = false }
}

@Composable
private fun SummaryTab(data: AppData, wide: Boolean) {
    var monthly by rememberSaveable { mutableStateOf(false) }
    var offset by rememberSaveable { mutableStateOf(0) }
    val date = today()
    val start = if (monthly) {
        LocalDate(date.year, date.month.number, 1).plus(offset, DateTimeUnit.MONTH)
    } else {
        date.startOfWeek().plus(offset * 7, DateTimeUnit.DAY)
    }
    val next = if (monthly) start.plus(1, DateTimeUnit.MONTH) else start.plus(7, DateTimeUnit.DAY)
    val end = next.minus(1, DateTimeUnit.DAY)
    val months = stringArrayResource(Res.array.month_names)
    val title = if (monthly) "${months.getOrElse(start.month.number - 1) { "" }} ${start.year}" else "${dateText(start)} – ${dateText(end)}"

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!monthly, { monthly = false; offset = 0 }, { Text(stringResource(Res.string.week)) })
        FilterChip(monthly, { monthly = true; offset = 0 }, { Text(stringResource(Res.string.month)) })
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { offset -= 1 }) { Text(stringResource(Res.string.previous)) }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        TextButton(onClick = { offset += 1 }) { Text(stringResource(Res.string.next)) }
    }

    val summaries = allPairs(data)
        .map { it to planSummary(data.dailyPlans, it, start, end) }
        .filter { it.second.daysPlanned > 0 }
    if (summaries.isEmpty()) {
        Text(stringResource(Res.string.empty_summary))
        return
    }
    val labels = listOf(
        stringResource(Res.string.days_planned), stringResource(Res.string.correct), stringResource(Res.string.partial),
        stringResource(Res.string.wrong), stringResource(Res.string.accuracy), stringResource(Res.string.bullish_days),
        stringResource(Res.string.bearish_days),
    )
    fun values(s: PlanSummary) = listOf(
        s.daysPlanned.toString(), s.correct.toString(), s.partial.toString(), s.wrong.toString(),
        percentText(s.accuracy), s.bullishDays.toString(), s.bearishDays.toString(),
    )
    if (wide) {
        TableRow(listOf(stringResource(Res.string.pair)) + labels, header = true)
        summaries.forEach { (pair, summary) -> TableRow(listOf(pair) + values(summary)) }
    } else {
        summaries.forEach { (pair, summary) ->
            RecordCard(onClick = {}) {
                Text(pair, style = MaterialTheme.typography.titleMedium)
                labels.zip(values(summary)).forEach { (label, value) -> Text("$label: $value") }
            }
        }
    }
}
