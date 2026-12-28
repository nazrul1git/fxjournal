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
    /** True while the offset follows the device's time zone. */
    var autoOffset by mutableStateOf(true)
        private set
    var dateFormat by mutableStateOf(DateFormat.DMY_SHORT)
        private set
    var use24Hour by mutableStateOf(false)
        private set
    /** How daylight saving moves sessions. */
    var dstMode by mutableStateOf(DstMode.AUTO)
        private set

    private var store: Preferences? = null

    private var deviceOffset: () -> Int = { DHAKA_OFFSET_MINUTES }

    fun deviceOffsetMinutes(): Int = deviceOffset()

    fun load(preferences: Preferences, device: () -> Int = deviceOffset) {
        deviceOffset = device
        store = preferences
        dstMode = DstMode.entries.firstOrNull { it.name == preferences["time.dst"] } ?: DstMode.AUTO
        // Older versions saved the offset even when it was left at the default, so that counts as auto.
        val manual = when (val zone = preferences["time.zone"]) {
            null -> preferences["time.offset"]?.toIntOrNull()?.takeIf { it != DHAKA_OFFSET_MINUTES }
            else -> zone.toIntOrNull()
        }
        autoOffset = manual == null
        offsetMinutes = manual ?: deviceOffset()
        dateFormat = DateFormat.entries.firstOrNull { it.name == preferences["time.date"] } ?: DateFormat.DMY_SHORT
        use24Hour = preferences["time.24h"] != null
    }

    /** A null [offset] follows the device. */
    fun save(preferences: Preferences, offset: Int?, format: DateFormat, hours24: Boolean) {
        preferences["time.zone"] = offset?.toString() ?: "auto"
        preferences["time.date"] = format.name
        preferences["time.24h"] = if (hours24) "1" else null
        load(preferences)
    }

    fun reset(preferences: Preferences) {
        listOf("time.zone", "time.offset", "time.date", "time.24h", "time.dst").forEach { preferences[it] = null }
        load(preferences)
    }

    fun saveDstMode(mode: DstMode) {
        store?.set("time.dst", mode.name)
        dstMode = mode
    }
}
