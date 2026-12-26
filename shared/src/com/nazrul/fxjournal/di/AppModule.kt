package com.nazrul.fxjournal.di

import com.nazrul.fxjournal.domain.data.LocalJournalRepository
import com.nazrul.fxjournal.domain.repository.JournalRepository
import com.nazrul.fxjournal.presentation.JournalViewModel
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

private val commonModule = module {
    single<JournalRepository> { LocalJournalRepository(get()) }
    viewModel { JournalViewModel(get()) }
}

fun initKoin(platformModule: Module) {
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return
    startKoin { modules(commonModule, platformModule) }
}
