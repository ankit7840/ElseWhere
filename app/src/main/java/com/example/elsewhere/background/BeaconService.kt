package com.example.elsewhere.background

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.di.ApplicationScope
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "BeaconService"

/**
 * Keeps the app alive while a Beacon is live or a chat is open, so advertising, the GATT server
 * and chat connections carry on with the screen off or another app in front. The Bluetooth work
 * itself stays in [BeaconRepository]; this only holds the process in the foreground, shows the
 * ongoing notification and posts message notifications. It stops itself when nothing is active.
 */
@AndroidEntryPoint
class BeaconService : Service() {

    @Inject lateinit var repository: BeaconRepository

    @Inject lateinit var notifications: BeaconNotifications

    @Inject lateinit var screens: ChatScreenTracker

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        val info = OngoingInfo.of(repository.liveBeacon.value, repository.openChats.value)
        try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0
            ServiceCompat.startForeground(this, BeaconNotifications.ONGOING_ID, notifications.ongoing(info), type)
        } catch (e: Exception) {
            // Android 14+ refuses connectedDevice services without the Bluetooth permissions.
            Log.w(TAG, "Couldn't run in the foreground", e)
            stopSelf()
            return
        }

        scope.launch {
            combine(repository.liveBeacon, repository.openChats, OngoingInfo::of)
                .distinctUntilChanged()
                .collect { current ->
                    if (current.isActive) notifications.update(current) else stopSelf()
                }
        }
        scope.launch {
            repository.chatEvents.collect { event ->
                if (!screens.isShown(ChatScreenTracker.keyOf(event))) notifications.showMessage(event)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            scope.launch {
                repository.stop()
                repository.openChats.value.forEach(repository::closeChat)
            }
        }
        // The Beacon and chats live in memory, so a restarted process has nothing to resume.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_STOP = "com.example.elsewhere.STOP_BEACON"
    }
}

/** Starts [BeaconService] whenever a Beacon goes live or a chat opens. */
@Singleton
class BeaconServiceStarter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: BeaconRepository,
    @ApplicationScope private val scope: CoroutineScope,
) {
    fun start() {
        scope.launch {
            combine(repository.liveBeacon, repository.openChats, OngoingInfo::of)
                .map { it.isActive }
                .distinctUntilChanged()
                .filter { it }
                .collect {
                    // Both happen from a tap in the app, so starting a foreground service is allowed.
                    runCatching { ContextCompat.startForegroundService(context, Intent(context, BeaconService::class.java)) }
                        .onFailure { Log.w(TAG, "Couldn't start BeaconService", it) }
                }
        }
    }
}
