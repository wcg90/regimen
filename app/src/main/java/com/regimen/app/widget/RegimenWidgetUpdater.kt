package com.regimen.app.widget

import android.content.Context
import androidx.glance.appwidget.updateAll

object RegimenWidgetUpdater {
    suspend fun refreshAll(context: Context) {
        val appContext = context.applicationContext
        runCatching { NextUpWidget().updateAll(appContext) }
        runCatching { MedsWidget().updateAll(appContext) }
        runCatching { HabitsWidget().updateAll(appContext) }
    }
}
