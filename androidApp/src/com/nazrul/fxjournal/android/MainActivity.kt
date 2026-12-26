package com.nazrul.fxjournal.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.nazrul.fxjournal.di.initAndroidKoin
import com.nazrul.fxjournal.ui.App

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initAndroidKoin(applicationContext)
        setContent { App() }
    }
}
