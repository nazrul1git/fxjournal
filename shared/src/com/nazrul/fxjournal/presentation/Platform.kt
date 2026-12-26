package com.nazrul.fxjournal.presentation

/** What the screens need from the browser. */
interface Platform {
    /** Called when the app goes to the background. */
    fun onHidden(action: () -> Unit)
    fun prepareSignIn()
    fun saveTextFile(name: String, text: String)
    fun pickTextFile(onText: (String) -> Unit)
}
