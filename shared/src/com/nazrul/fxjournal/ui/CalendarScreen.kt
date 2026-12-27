package com.nazrul.fxjournal.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.domain.model.Decimal
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

fun LocalDate.monthNumberValue(): Int = month.number

@Composable
fun CalendarScreen(state: JournalState, viewModel: JournalViewModel) {
    // Months counted from year 0, so moving back and forth is plain addition.
    var index by rememberSaveable { mutableStateOf(today().let { it.year * 12 + it.month.number - 1 }) }
    val year = index / 12
    val month = index % 12 + 1
    val accounts = selectedAccounts(state)
    val trades = remember(state.data.trades, accounts) { closedTrades(state.data.trades, accounts) }
    val summary = calendarMonth(trades, year, month)
    val totals = summary.days.associate { it.date to it.profit }

    val first = LocalDate(year, month, 1)
    val nextMonth = first.plus(1, DateTimeUnit.MONTH)
    val weeks = generateSequence(first.startOfWeek()) { it.plus(7, DateTimeUnit.DAY) }.takeWhile { it < nextMonth }.toList()
    val monthName = stringArrayResource(Res.array.month_names).getOrElse(month - 1) { "" }
    val weekdays = stringArrayResource(Res.array.weekday_names)

    val today = today()
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AccountFilter(state, viewModel)
        Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { index -= 1 }) { Text("‹", style = MaterialTheme.typography.headlineMedium) }
                Text(
                    "$monthName $year", Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.titleLarge,
                )
                TextButton(onClick = { index += 1 }) { Text("›", style = MaterialTheme.typography.headlineMedium) }
            }
            Row(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .padding(vertical = 8.dp),
            ) {
                (weekdays + stringResource(Res.string.week_total)).forEachIndexed { day, name ->
                    Text(
                        name, Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1,
                        style = MaterialTheme.typography.labelMedium,
                        // Saturday and Sunday are market off days.
                        color = if (day == 5 || day == 6) MaterialTheme.colorScheme.error else Color.Unspecified,
                    )
                }
            }
            weeks.forEach { monday ->
                Row {
                    for (offset in 0..6) {
                        val date = monday.plus(offset, DateTimeUnit.DAY)
                        if (date.month.number == month) {
                            DayCell(date.day.toString(), totals[date], Modifier.weight(1f), off = offset >= 5, today = date == today)
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    DayCell("", summary.weekTotals[monday], Modifier.weight(1f), week = true)
                }
            }
            val monthTotal = summary.days.map { it.profit }.total()
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SummaryLine(stringResource(Res.string.month_total), signedUsd(monthTotal), profitColor(monthTotal))
                    HorizontalDivider()
                    SummaryLine(stringResource(Res.string.trading_days), summary.tradingDays.toString())
                    SummaryLine(stringResource(Res.string.green_days), summary.greenDays.toString())
                    SummaryLine(stringResource(Res.string.red_days), summary.redDays.toString())
                    summary.bestDay?.let { SummaryLine(stringResource(Res.string.best_day), "${dateText(it.date)}  ${signedUsd(it.profit)}") }
                    summary.worstDay?.let { SummaryLine(stringResource(Res.string.worst_day), "${dateText(it.date)}  ${signedUsd(it.profit)}") }
                }
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, color: Color = Color.Unspecified) {
    Row {
        Text(label, Modifier.weight(1f))
        Text(value, color = color)
    }
}

@Composable
private fun DayCell(
    day: String,
    profit: Decimal?,
    modifier: Modifier,
    off: Boolean = false,
    today: Boolean = false,
    week: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val color = profit?.let { profitColor(it) } ?: Color.Transparent
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier
            .height(56.dp)
            .padding(2.dp)
            .background(
                when {
                    profit != null -> color.copy(alpha = 0.18f)
                    week -> colors.secondaryContainer
                    off -> colors.surfaceVariant
                    else -> Color.Transparent
                },
                shape,
            )
            .border(if (today) 2.dp else 1.dp, if (today) colors.primary else colors.outlineVariant, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (day.isNotEmpty()) {
            Text(day, style = MaterialTheme.typography.labelMedium, fontWeight = if (today) FontWeight.Bold else null)
        }
        if (profit == null && off) {
            Text(stringResource(Res.string.day_off), style = MaterialTheme.typography.labelSmall, color = colors.error)
        }
        if (profit != null) Text(profit.compact(), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1)
    }
}
