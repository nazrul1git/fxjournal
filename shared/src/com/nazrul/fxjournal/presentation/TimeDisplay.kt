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
    var dateFormat by mutableStateOf(DateFormat.YMD)
        private set
    var use24Hour by mutableStateOf(true)
        private set

    fun load(preferences: Preferences) {
        offsetMinutes = preferences["time.offset"]?.toIntOrNull() ?: DHAKA_OFFSET_MINUTES
        dateFormat = DateFormat.entries.firstOrNull { it.name == preferences["time.dateFormat"] } ?: DateFormat.YMD
        use24Hour = preferences["time.12h"] == null
    }

    fun save(preferences: Preferences, offset: Int, format: DateFormat, hours24: Boolean) {
        preferences["time.offset"] = offset.toString()
        preferences["time.dateFormat"] = format.name
        preferences["time.12h"] = if (hours24) null else "1"
        load(preferences)
    }
}
