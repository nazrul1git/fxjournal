package com.nazrul.fxjournal.presentation

/** What the screens need from the browser. */
interface Platform {
    /** The device's own time zone, in minutes from GMT. Needs no location permission. */
    fun gmtOffsetMinutes(): Int

    /** Called when the app goes to the background. */
    fun onHidden(action: () -> Unit)
    /** CSV files get a byte order mark so spreadsheets read Bangla correctly. */
    fun saveTextFile(name: String, text: String)

    /** [accept] is a file type filter such as ".csv". */
    fun pickTextFile(accept: String, onText: (String) -> Unit)

    /** Opens the screen that passes a backup straight to another browser. An empty [backup] can only receive. */
    /** Gives the transfer's Merge screen a way to read and write the data. */
    fun bindSync(read: () -> String, apply: (String, String, Boolean) -> Unit)

    fun openLockSettings()

    /** Asks for a password and downloads [backup] encrypted with it. */
    fun saveEncrypted(backup: String, name: String)

    /** True when the app was opened from a transfer QR code. */
    fun openedFromTransferLink(): Boolean

    fun directTransfer(backup: String, onReceived: (String) -> Unit)
}
