package com.nazrul.fxjournal.di

import com.nazrul.fxjournal.data.BrowserPlatform
import com.nazrul.fxjournal.data.BrowserPreferences
import com.nazrul.fxjournal.data.GoogleDrive
import com.nazrul.fxjournal.data.IndexedDbStore
import com.nazrul.fxjournal.data.deviceName
import com.nazrul.fxjournal.domain.backup.DriveRemote
import com.nazrul.fxjournal.domain.backup.Preferences
import com.nazrul.fxjournal.domain.data.LocalStore
import com.nazrul.fxjournal.presentation.Platform
import org.koin.dsl.module

fun initWebKoin() {
    initKoin(
        module {
            single<LocalStore> { IndexedDbStore() }
            single<DriveRemote> { GoogleDrive() }
            single<Preferences> { BrowserPreferences() }
            single<Platform> { BrowserPlatform() }
            single { DeviceName(deviceName()) }
        },
    )
}
