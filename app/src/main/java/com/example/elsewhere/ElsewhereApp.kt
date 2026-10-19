package com.example.elsewhere

import android.app.Application
import com.example.elsewhere.background.BeaconNotifications
import com.example.elsewhere.background.BeaconServiceStarter
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ElsewhereApp : Application() {

    @Inject lateinit var notifications: BeaconNotifications

    @Inject lateinit var beaconServiceStarter: BeaconServiceStarter

    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
        beaconServiceStarter.start()
    }
}
