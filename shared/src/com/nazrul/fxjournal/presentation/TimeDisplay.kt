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
    var dateFormat by mutableStateOf(DateFormat.D_MON_Y)
        private set
    var use24Hour by mutableStateOf(false)
        private set
    /** Move kill zones by an hour while US summer time is in effect. */
    var autoDst by mutableStateOf(true)
        private set

    private var store: Preferences? = null

    fun load(preferences: Preferences) {
        store = preferences
        autoDst = preferences["time.dstOff"] == null
        offsetMinutes = preferences["time.offset"]?.toIntOrNull() ?: DHAKA_OFFSET_MINUTES
        dateFormat = DateFormat.entries.firstOrNull { it.name == preferences["time.dateFormat"] } ?: DateFormat.D_MON_Y
        use24Hour = preferences["time.24h"] != null
    }

    fun save(preferences: Preferences, offset: Int, format: DateFormat, hours24: Boolean) {
        preferences["time.offset"] = offset.toString()
        preferences["time.dateFormat"] = format.name
        preferences["time.24h"] = if (hours24) "1" else null
        load(preferences)
    }

    fun saveAutoDst(on: Boolean) {
        store?.set("time.dstOff", if (on) null else "1")
        autoDst = on
    }
}
