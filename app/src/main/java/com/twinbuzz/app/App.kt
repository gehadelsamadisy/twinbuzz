package com.twinbuzz.app

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Notifs.ensureChannels(this)
    }
}
