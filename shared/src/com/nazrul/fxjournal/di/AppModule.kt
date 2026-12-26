package com.nazrul.fxjournal.di

import com.nazrul.fxjournal.domain.data.LocalJournalRepository
import com.nazrul.fxjournal.domain.repository.JournalRepository
import com.nazrul.fxjournal.presentation.BackupViewModel
import com.nazrul.fxjournal.presentation.JournalViewModel
import com.nazrul.fxjournal.presentation.newId
import com.nazrul.fxjournal.presentation.now
import com.nazrul.fxjournal.domain.backup.BackupManager
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

/** How this device is shown in the list of backups. */
data class DeviceName(val value: String)

private val commonModule = module {
    single<JournalRepository> { LocalJournalRepository(get()) }
    viewModel { JournalViewModel(get()) }
    single { BackupManager(get(), get(), get(), get(), get<DeviceName>().value, ::now, ::newId) }
    viewModel { BackupViewModel(get(), get(), get(), get()) }
}

fun initKoin(platformModule: Module) {
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return
    startKoin { modules(commonModule, platformModule) }
}
