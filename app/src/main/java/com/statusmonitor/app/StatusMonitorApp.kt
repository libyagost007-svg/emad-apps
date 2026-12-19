package com.statusmonitor.app

import android.app.Application
import com.statusmonitor.app.notifications.NotificationHelper

class StatusMonitorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
    }
}
