package com.nazrul.fxjournal.ui

import kotlinx.datetime.LocalTime
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.domain.model.Account
import com.nazrul.fxjournal.domain.model.Decimal
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.domain.model.AppSettings
import com.nazrul.fxjournal.domain.model.TimeWindow
import kotlinx.datetime.LocalDate
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import com.nazrul.fxjournal.res.*
import kotlin.math.roundToLong
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** 0.125 becomes "12.5%". */
fun percentText(value: Double?): String {
    if (value == null) return "—"
    val tenths = (value * 1000).roundToLong()
    val absolute = kotlin.math.abs(tenths)
    return "${if (tenths < 0) "-" else ""}${absolute / 10}.${absolute % 10}%"
}

private fun decimalText(value: Double?): String {
    if (value == null) return "—"
    val hundredths = (value * 100).roundToLong()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

private fun plainUsd(value: Decimal) = signedUsd(value).removePrefix("+")

fun selectedAccounts(state: JournalState): List<Account> =
    state.data.accounts.filter { state.status.accountFilter == null || it.id == state.status.accountFilter }

@Composable
fun DashboardScreen(state: JournalState, viewModel: JournalViewModel, wide: Boolean) {
    var reports by rememberSaveable { mutableStateOf(false) }
    val data = state.data
    val accounts = selectedAccounts(state)
    val trades = remember(data.trades, accounts) { closedTrades(data.trades, accounts) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!reports, { reports = false }, { Text(stringResource(Res.string.tab_overview)) })
            FilterChip(reports, { reports = true }, { Text(stringResource(Res.string.tab_reports)) })
        }
        AccountFilter(state, viewModel)
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (reports) Reports(trades, wide) else Overview(state, accounts, trades, wide)
        }
    }
}

private data class Kpi(val label: String, val value: String, val color: Color)

@Composable
private fun Overview(state: JournalState, accounts: List<Account>, trades: List<ClosedTrade>, wide: Boolean) {
    val stats = statistics(trades)
    val current = balance(accounts, state.data.trades, state.data.cashFlows)
    val plain = MaterialTheme.colorScheme.onSurface
    val kpis = listOf(
        Kpi(stringResource(Res.string.net_profit), signedUsd(stats.netProfit), profitColor(stats.netProfit)),
        Kpi(stringResource(Res.string.win_rate), percentText(stats.winRate), plain),
        Kpi(stringResource(Res.string.profit_factor), decimalText(stats.profitFactor), plain),
        Kpi(stringResource(Res.string.current_balance), plainUsd(current), plain),
        Kpi(stringResource(Res.string.max_drawdown), plainUsd(stats.maxDrawdown), plain),
        Kpi(stringResource(Res.string.closed_trades), stats.trades.toString(), plain),
        Kpi(stringResource(Res.string.return_pct), percentText(returnOnStart(stats.netProfit, accounts)), plain),
        Kpi(stringResource(Res.string.average_win), stats.averageWin?.let(::plainUsd) ?: "—", plain),
        Kpi(stringResource(Res.string.average_loss), stats.averageLoss?.let(::plainUsd) ?: "—", plain),
        Kpi(stringResource(Res.string.average_rr), decimalText(stats.averageRiskReward), plain),
        Kpi(stringResource(Res.string.win_streak), stats.maxWinStreak.toString(), plain),
        Kpi(stringResource(Res.string.loss_streak), stats.maxLossStreak.toString(), plain),
    )
    val columns = if (wide) 6 else 2
    kpis.chunked(columns).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { kpi ->
                Card(Modifier.weight(1f)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(kpi.label, style = MaterialTheme.typography.labelMedium)
                        Text(kpi.value, style = MaterialTheme.typography.titleLarge, color = kpi.color)
                    }
                }
            }
        }
    }

    if (trades.isEmpty()) {
        Text(stringResource(Res.string.no_closed_trades))
    } else {
        Heading(stringResource(Res.string.equity_curve))
        LineChart(equityCurve(trades).map { it.cumulativeProfit })
        Heading(stringResource(Res.string.daily_pl))
        BarChart(trades.groupBy { it.date }.map { (_, day) -> day.map { it.profit }.total() }.takeLast(30))
        val none = stringResource(Res.string.none)
        GroupTable(stringResource(Res.string.by_pair), statisticsBy(trades) { it.trade.plan.pair })
        GroupTable(stringResource(Res.string.by_session), statisticsBy(trades) { it.trade.plan.session ?: none })
        GroupTable(stringResource(Res.string.by_mistake), statisticsBy(trades) { it.trade.plan.mistakeTag ?: none })
    }
    SessionsCard(state.data.settings)
}

@Composable
private fun Heading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
private fun GroupTable(title: String, groups: Map<String, Stats>) {
    Column {
        Heading(title)
        TableRow(
            listOf("", stringResource(Res.string.trades_short), stringResource(Res.string.win_rate), stringResource(Res.string.net_profit)),
            header = true,
        )
        groups.entries.sortedByDescending { it.value.netProfit }.forEach { (name, stats) ->
            TableRow(
                listOf(name, stats.trades.toString(), percentText(stats.winRate), signedUsd(stats.netProfit)),
                lastColor = profitColor(stats.netProfit),
            )
        }
    }
}

@Composable
private fun SessionsCard(settings: AppSettings) {
    // Re-read every 15 seconds so the highlight moves on by itself.
    val time by produceState(now()) {
        while (true) {
            delay(15_000)
            value = now()
        }
    }
    val date = localDate(time, TimeDisplay.offsetMinutes)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(Res.string.sessions), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "${stringResource(Res.string.time_now)} ${timeText(localTime(time, TimeDisplay.offsetMinutes))} · " +
                    formatGmtOffset(TimeDisplay.offsetMinutes),
                style = MaterialTheme.typography.labelMedium,
            )
            if (isWeekend(time)) {
                Text(stringResource(Res.string.weekend_closed), color = MaterialTheme.colorScheme.error)
            }
            Windows(settings.marketSessions, date, time)
            Spacer(Modifier.height(8.dp))
            Text(
                "${stringResource(Res.string.key_overlaps)} (${formatGmtOffset(TimeDisplay.offsetMinutes)})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Overlaps(settings.marketSessions, date, time)
        }
    }
}

/** Every session that is running now is highlighted, however many there are. */
@Composable
private fun Windows(windows: List<TimeWindow>, date: LocalDate, time: Long) {
    windows.forEach { window ->
        val (start, end) = sessionTimes(window, date, TimeDisplay.offsetMinutes, TimeDisplay.dstMode)
        WindowRow(window.name, start, end, isRunning(window, time, TimeDisplay.dstMode))
    }
}

/** The usual short code of a session; any other name gives its first three letters. */
private fun shortName(name: String): String = when (name.trim().lowercase()) {
    "sydney" -> "SYD"
    "tokyo" -> "TKY"
    "london" -> "LDN"
    "new york" -> "NY"
    else -> name.trim().take(3).uppercase()
}

/** The hours shared by each session and the one after it, highlighted while both are running. */
@Composable
private fun Overlaps(sessions: List<TimeWindow>, date: LocalDate, time: Long) {
    fun shown(window: TimeWindow) = sessionTimes(window, date, TimeDisplay.offsetMinutes, TimeDisplay.dstMode)
    sessions.zipWithNext().forEach { (first, second) ->
        val (start, end) = overlapTimes(shown(first), shown(second)) ?: return@forEach
        val running = isRunning(first, time, TimeDisplay.dstMode) && isRunning(second, time, TimeDisplay.dstMode)
        WindowRow(
            "${shortName(first.name)} – ${shortName(second.name)}", start, end, running,
            // A second colour, so a running overlap stands apart from a running session.
            highlight = Color(0xFFB45309), onHighlight = Color.White,
        )
    }
}

@Composable
private fun WindowRow(
    name: String,
    start: LocalTime,
    end: LocalTime,
    running: Boolean,
    highlight: Color = MaterialTheme.colorScheme.primary,
    onHighlight: Color = MaterialTheme.colorScheme.onPrimary,
) {
    val color = if (running) onHighlight else Color.Unspecified
    val weight = if (running) FontWeight.Bold else null
    Row(
        Modifier.fillMaxWidth()
            .background(if (running) highlight else Color.Transparent, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            // Drawn, because the built-in font has no dot character.
            if (running) Box(Modifier.padding(end = 8.dp).size(10.dp).background(color, CircleShape))
            Text(name, color = color, fontWeight = weight)
        }
        Text("${timeText(start)} – ${timeText(end)}", color = color, fontWeight = weight)
    }
}

@Composable
private fun Reports(trades: List<ClosedTrade>, wide: Boolean) {
    val months = stringArrayResource(Res.array.month_names)
    val date = today()
    ReportTable(stringResource(Res.string.weekly), weeklyReport(trades, date), wide) { "${dateText(it.start)} – ${dateText(it.end)}" }
    ReportTable(stringResource(Res.string.monthly), monthlyReport(trades, date), wide) {
        // The array is empty for a moment while resources load.
        "${months.getOrElse(it.start.monthNumberValue() - 1) { "" }} ${it.start.year}"
    }
    ReportTable(stringResource(Res.string.yearly), yearlyReport(trades, date), wide) { it.start.year.toString() }
}

@Composable
private fun ReportTable(title: String, rows: List<PeriodRow>, wide: Boolean, label: (PeriodRow) -> String) {
    Column {
        Heading(title)
        val width = if (wide) Modifier.fillMaxWidth() else Modifier.width(640.dp)
        Box(if (wide) Modifier else Modifier.horizontalScroll(rememberScrollState())) {
            Column(width) {
                TableRow(
                    listOf(
                        stringResource(Res.string.period), stringResource(Res.string.trades_short),
                        stringResource(Res.string.wins_short), stringResource(Res.string.losses_short),
                        stringResource(Res.string.breakeven_short), stringResource(Res.string.win_rate),
                        stringResource(Res.string.net_profit),
                    ),
                    header = true,
                )
                // Newest first.
                rows.asReversed().forEach { row ->
                    val stats = row.stats
                    TableRow(
                        listOf(
                            label(row), stats.trades.toString(), stats.wins.toString(), stats.losses.toString(),
                            stats.breakevens.toString(), percentText(stats.winRate), signedUsd(stats.netProfit),
                        ),
                        lastColor = profitColor(stats.netProfit),
                    )
                }
            }
        }
    }
}
