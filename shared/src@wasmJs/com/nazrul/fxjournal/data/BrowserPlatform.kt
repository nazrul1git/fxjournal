@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.nazrul.fxjournal.data

import com.nazrul.fxjournal.domain.backup.Preferences
import com.nazrul.fxjournal.presentation.Platform

private fun readLocal(key: String): String? = js("{ try { return localStorage.getItem('fx.' + key); } catch (e) { return null; } }")

private fun writeLocal(key: String, value: String): Unit = js("{ try { localStorage.setItem('fx.' + key, value); } catch (e) {} }")

private fun removeLocal(key: String): Unit = js("{ try { localStorage.removeItem('fx.' + key); } catch (e) {} }")

class BrowserPreferences : Preferences {
    override fun get(key: String): String? = readLocal(key)
    override fun set(key: String, value: String?) {
        if (value == null) removeLocal(key) else writeLocal(key, value)
    }
}

fun deviceName(): String = js(
    """{
    const agent = navigator.userAgent;
    const browser = /Edg\//.test(agent) ? 'Edge' : /Firefox\//.test(agent) ? 'Firefox' : /Chrome\//.test(agent) ? 'Chrome' : /Safari\//.test(agent) ? 'Safari' : 'Browser';
    const system = /Android/.test(agent) ? 'Android' : /iPhone|iPad/.test(agent) ? 'iOS' : /Windows/.test(agent) ? 'Windows' : /Mac/.test(agent) ? 'Mac' : /Linux/.test(agent) ? 'Linux' : 'device';
    return browser + ' on ' + system;
}""",
)

private fun deviceOffset(): Int = js("{ return -new Date().getTimezoneOffset(); }")

private fun listenHidden(action: () -> Unit): Unit =
    js("{ document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') action(); }); }")

private fun download(name: String, text: String): Unit = js(
    """{
    const link = document.createElement('a');
    const csv = name.endsWith('.csv');
    link.href = URL.createObjectURL(new Blob([(csv ? '\uFEFF' : '') + text], { type: csv ? 'text/csv;charset=utf-8' : 'application/json' }));
    link.download = name;
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 10000);
}""",
)

private fun chooseFile(accept: String, onText: (String) -> Unit): Unit = js(
    """{
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = accept;
    input.onchange = () => { if (input.files.length) input.files[0].text().then(text => onText(text)); };
    input.click();
}""",
)

private fun transfer(backup: String, onReceived: (String) -> Unit): Unit =
    js("{ window.fxTransfer(backup, text => onReceived(text)); }")

private fun bind(read: () -> String, apply: (String, String, Boolean) -> Unit): Unit = js(
    "{ window.fxSync.bind(() => read(), (expected, next, keep) => apply(expected, next, keep)); }",
)

private fun lockSettings(): Unit = js("{ window.fxLock.settings(); }")

private fun saveLocked(backup: String, name: String): Unit = js("{ window.fxLock.save(backup, name); }")

/** Asks for the password first if the chosen file is encrypted. */
private fun unlock(text: String, onText: (String) -> Unit): Unit = js("{ window.fxLock.open(text, t => onText(t)); }")

private fun scannedLink(): Boolean = js("{ return window.fxScanned ? window.fxScanned() : false; }")

class BrowserPlatform : Platform {
    override fun bindSync(read: () -> String, apply: (String, String, Boolean) -> Unit) = bind(read, apply)
    override fun openedFromTransferLink(): Boolean = scannedLink()
    override fun gmtOffsetMinutes(): Int = deviceOffset()
    override fun onHidden(action: () -> Unit) = listenHidden(action)
    override fun saveTextFile(name: String, text: String) = download(name, text)
    override fun pickTextFile(accept: String, onText: (String) -> Unit) = chooseFile(accept) { unlock(it, onText) }
    override fun openLockSettings() = lockSettings()
    override fun saveEncrypted(backup: String, name: String) = saveLocked(backup, name)
    override fun directTransfer(backup: String, onReceived: (String) -> Unit) = transfer(backup, onReceived)
}
