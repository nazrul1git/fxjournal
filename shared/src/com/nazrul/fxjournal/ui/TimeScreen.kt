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
    var auto by remember { mutableStateOf(TimeDisplay.autoOffset) }
    var saved by remember { mutableStateOf(false) }
    val minutes = if (auto) TimeDisplay.deviceOffsetMinutes() else parseGmtOffset(offset)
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
    // Applied at once, so the Dashboard times change as soon as it is tapped.
    Choices(
        stringResource(Res.string.dst_mode),
        listOf(
            DstMode.AUTO.name to stringResource(Res.string.dst_auto),
            DstMode.SUMMER.name to stringResource(Res.string.dst_summer),
            DstMode.WINTER.name to stringResource(Res.string.dst_winter),
        ),
        TimeDisplay.dstMode.name,
    ) { TimeDisplay.saveDstMode(DstMode.valueOf(it)) }
    Text(
        "US: ${stringResource(if (isUsSummerTime(date)) Res.string.dst_summer else Res.string.dst_winter)} · " +
            "UK: ${stringResource(if (isUkSummerTime(date)) Res.string.dst_summer else Res.string.dst_winter)}",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(stringResource(Res.string.dst_hint), style = MaterialTheme.typography.bodySmall)
    Choices(
        stringResource(Res.string.gmt_mode),
        listOf("auto" to stringResource(Res.string.gmt_auto), "manual" to stringResource(Res.string.gmt_manual)),
        if (auto) "auto" else "manual",
    ) {
        auto = it == "auto"
        saved = false
    }
    if (!auto) {
        Field(stringResource(Res.string.gmt_offset), offset) {
            offset = it
            saved = false
        }
    }
    Text(stringResource(if (minutes == null) Res.string.gmt_wrong else Res.string.gmt_hint))
    if (minutes != null) {
        Text("${formatGmtOffset(minutes)}: ${formatDate(localDate(now(), minutes), format)} ${formatTime(localTime(now(), minutes), hours24)}")
    }
    Button(
        enabled = minutes != null,
        onClick = {
            viewModel.saveTimeDisplay(if (auto) null else minutes, format, hours24)
            saved = true
        },
    ) { Text(stringResource(Res.string.save)) }
    if (saved) Text(stringResource(Res.string.saved))
}
