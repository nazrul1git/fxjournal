package com.nazrul.fxjournal.presentation

/** What the screens need from the browser. */
interface Platform {
    /** Called when the app goes to the background. */
    fun onHidden(action: () -> Unit)
    /** CSV files get a byte order mark so spreadsheets read Bangla correctly. */
    fun saveTextFile(name: String, text: String)

    /** [accept] is a file type filter such as ".csv". */
    fun pickTextFile(accept: String, onText: (String) -> Unit)
}
