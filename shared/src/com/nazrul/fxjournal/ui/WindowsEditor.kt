package com.nazrul.fxjournal.ui

import com.nazrul.fxjournal.domain.model.dstRuleFor
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nazrul.fxjournal.domain.calc.parseTime
import com.nazrul.fxjournal.domain.model.DstRule
import com.nazrul.fxjournal.domain.model.TimeWindow
import com.nazrul.fxjournal.res.*
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.stringResource

class WindowDraft(window: TimeWindow) {
    var name by mutableStateOf(window.name)
    var start by mutableStateOf(timeText(LocalTime(window.start / 60, window.start % 60)))
    var end by mutableStateOf(timeText(LocalTime(window.end / 60, window.end % 60)))
    private val dst = window.dst

    /** null while the name or a time is not usable. */
    fun toWindow(): TimeWindow? {
        val from = parseTime(start) ?: return null
        val to = parseTime(end) ?: return null
        return if (name.isBlank()) null else TimeWindow(name.trim(), from, to, if (dst == DstRule.NONE) dstRuleFor(name) else dst)
    }
}

/** Name, start and end of each session. New rows get [newRule]. */
@Composable
fun WindowsEditor(title: String, rows: MutableList<WindowDraft>, newRule: DstRule) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    rows.forEach { row ->
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Field(stringResource(Res.string.name), row.name) { row.name = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { Field(stringResource(Res.string.start_time), row.start) { row.start = it } }
                Box(Modifier.weight(1f)) { Field(stringResource(Res.string.end_time), row.end) { row.end = it } }
            }
            TextButton(onClick = { rows.remove(row) }) { Text(stringResource(Res.string.delete)) }
        }
    }
    OutlinedButton(onClick = { rows.add(WindowDraft(TimeWindow("", 0, 0, newRule))) }) { Text(stringResource(Res.string.add_row)) }
}
