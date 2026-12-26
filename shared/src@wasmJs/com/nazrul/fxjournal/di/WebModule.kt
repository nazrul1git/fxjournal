package com.nazrul.fxjournal.di

import com.nazrul.fxjournal.data.IndexedDbStore
import com.nazrul.fxjournal.domain.data.LocalStore
import org.koin.dsl.module

fun initWebKoin() {
    initKoin(module { single<LocalStore> { IndexedDbStore() } })
}
