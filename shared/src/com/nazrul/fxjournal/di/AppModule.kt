package com.nazrul.fxjournal.di

import com.nazrul.fxjournal.presentation.SetupViewModel
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools

private val commonModule = module {
    viewModel { SetupViewModel(get()) }
}

/** Safe to call again, e.g. when Android recreates the Activity. */
fun initKoin(platformModule: Module) {
    if (KoinPlatformTools.defaultContext().getOrNull() != null) return
    startKoin { modules(commonModule, platformModule) }
}
