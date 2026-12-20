package com.iris.reader

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class IrisReaderApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LocalCrashLogger.install(this)
    }
}
