package com.nazrul.fxjournal.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.nazrul.fxjournal.data.local.FxDatabase
import com.nazrul.fxjournal.domain.repository.StorageProbe
import kotlinx.coroutines.Dispatchers
import org.koin.dsl.module

fun initAndroidKoin(context: Context) {
    val app = context.applicationContext
    initKoin(
        module {
            single {
                Room.databaseBuilder<FxDatabase>(app, app.getDatabasePath("fxjournal.db").absolutePath)
                    .setDriver(BundledSQLiteDriver())
                    .setQueryCoroutineContext(Dispatchers.IO)
                    .build()
            }
            single<StorageProbe> {
                val database = get<FxDatabase>()
                StorageProbe { "Room works, ${database.setupDao().accountCount()} accounts" }
            }
        },
    )
}
