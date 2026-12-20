package com.rangam.fahrtenbuch

import android.app.Application
import com.rangam.fahrtenbuch.detection.Notifications
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class FahrtenbuchApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
    }
}
