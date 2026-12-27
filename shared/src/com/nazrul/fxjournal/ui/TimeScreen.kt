package com.nazrul.fxjournal.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.nazrul.fxjournal.domain.calc.*
import com.nazrul.fxjournal.presentation.*
import com.nazrul.fxjournal.res.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

/** A date in the format chosen under Settings. */
fun dateText(date: LocalDate): String = formatDate(date, TimeDisplay.dateFormat)

fun timeText(time: LocalTime): String = formatTime(time, TimeDisplay.use24Hour)

/** A moment (epoch milliseconds) in the chosen time zone and formats. */
fun dateTimeText(time: Long): String =
    "${dateText(localDate(time, TimeDisplay.offsetMinutes))} ${timeText(localTime(time, TimeDisplay.offsetMinutes))}"

@Composable
fun TimeTab(viewModel: BackupViewModel) {
    var format by remember { mutableStateOf(TimeDisplay.dateFormat) }
    var hours24 by remember { mutableStateOf(TimeDisplay.use24Hour) }
    var offset by remember { mutableStateOf(formatGmtOffset(TimeDisplay.offsetMinutes).removePrefix("GMT")) }
    var saved by remember { mutableStateOf(false) }
    val minutes = parseGmtOffset(offset)
    val date = today()

    Choices(
        stringResource(Res.string.date_format),
        DateFormat.entries.map { it.name to formatDate(date, it) },
        format.name,
    ) {
        format = DateFormat.valueOf(it)
        saved = false
    }
    Choices(
        stringResource(Res.string.time_format),
        listOf("24" to stringResource(Res.string.hours_24), "12" to stringResource(Res.string.hours_12)),
        if (hours24) "24" else "12",
    ) {
        hours24 = it == "24"
        saved = false
    }
    Field(stringResource(Res.string.gmt_offset), offset) {
        offset = it
        saved = false
    }
    Text(stringResource(if (minutes == null) Res.string.gmt_wrong else Res.string.gmt_hint))
    if (minutes != null) {
        Text("${formatGmtOffset(minutes)}: ${formatDate(localDate(now(), minutes), format)} ${formatTime(localTime(now(), minutes), hours24)}")
    }
    Button(
        enabled = minutes != null,
        onClick = {
            viewModel.saveTimeDisplay(minutes!!, format, hours24)
            saved = true
        },
    ) { Text(stringResource(Res.string.save)) }
    if (saved) Text(stringResource(Res.string.saved))
}
