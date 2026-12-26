package com.nazrul.fxjournal.di

import com.nazrul.fxjournal.domain.repository.StorageProbe
import org.koin.dsl.module

fun initWebKoin() {
    initKoin(
        module {
            single { StorageProbe { "browser build works (IndexedDB arrives in Phase 3)" } }
        },
    )
}
