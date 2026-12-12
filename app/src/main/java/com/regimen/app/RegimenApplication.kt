package com.regimen.app

import android.app.Application
import com.regimen.app.alarms.NotificationHelper

class RegimenApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        NotificationHelper.ensureChannel(this)
    }
}
