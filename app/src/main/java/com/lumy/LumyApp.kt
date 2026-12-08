package com.lumy

import android.app.Application
import com.lumy.brain.Brain
import com.lumy.data.ExtraSettings
import com.lumy.data.Settings
import com.lumy.service.DeviceMonitor

class LumyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        ExtraSettings.init(this)
        Brain.init(this)
        Thread { runCatching { com.lumy.data.Checkpoints.migrateLegacy(this) } }.start()
        DeviceMonitor.start(this)
    }
}