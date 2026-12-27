package com.nazrul.fxjournal.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nazrul.fxjournal.domain.backup.Preferences
import com.nazrul.fxjournal.domain.calc.*

/** How dates and times are shown on this device. Screens redraw when a value changes. */
object TimeDisplay {
    var offsetMinutes by mutableStateOf(DHAKA_OFFSET_MINUTES)
        private set
    var dateFormat by mutableStateOf(DateFormat.DMY_SHORT)
        private set
    var use24Hour by mutableStateOf(false)
        private set
    /** How daylight saving moves sessions and kill zones. */
    var dstMode by mutableStateOf(DstMode.AUTO)
        private set

    private var store: Preferences? = null

    fun load(preferences: Preferences) {
        store = preferences
        dstMode = DstMode.entries.firstOrNull { it.name == preferences["time.dst"] } ?: DstMode.AUTO
        offsetMinutes = preferences["time.offset"]?.toIntOrNull() ?: DHAKA_OFFSET_MINUTES
        dateFormat = DateFormat.entries.firstOrNull { it.name == preferences["time.date"] } ?: DateFormat.DMY_SHORT
        use24Hour = preferences["time.24h"] != null
    }

    fun save(preferences: Preferences, offset: Int, format: DateFormat, hours24: Boolean) {
        preferences["time.offset"] = offset.toString()
        preferences["time.date"] = format.name
        preferences["time.24h"] = if (hours24) "1" else null
        load(preferences)
    }

    fun reset(preferences: Preferences) {
        listOf("time.offset", "time.date", "time.24h", "time.dst").forEach { preferences[it] = null }
        load(preferences)
    }

    fun saveDstMode(mode: DstMode) {
        store?.set("time.dst", mode.name)
        dstMode = mode
    }
}
