package com.example.elsewhere.background

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.elsewhere.MainActivity
import com.example.elsewhere.R
import com.example.elsewhere.domain.model.ChatEvent
import com.example.elsewhere.domain.model.LiveBeacon
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** What the ongoing notification shows; only changes here update it. */
data class OngoingInfo(
    val endsAtMillis: Long?,
    val chats: Int,
    val unread: Int,
    val openChats: Int,
) {
    val isActive: Boolean get() = endsAtMillis != null || openChats > 0

    companion object {
        fun of(live: LiveBeacon?, openChats: Set<String>) = OngoingInfo(
            endsAtMillis = live?.endsAtMillis,
            chats = live?.chats?.size ?: 0,
            unread = live?.chats?.sumOf { it.unread } ?: 0,
            openChats = openChats.size,
        )
    }
}

@Singleton
class BeaconNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL_ONGOING, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("Live Beacon and open chats")
                    .setDescription("Shown while Elsewhere uses Bluetooth in the background.")
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_MESSAGES, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName("Beacon chat messages")
                    .build(),
            ),
        )
    }

    fun ongoing(info: OngoingInfo): Notification {
        val live = info.endsAtMillis != null
        val title = if (live) "Your Beacon is live" else "Chat open with a nearby Beacon"
        val text = when {
            live && info.unread > 0 -> "${info.unread} unread ${if (info.unread == 1) "reply" else "replies"}"
            live && info.chats > 0 -> "${info.chats} ${if (info.chats == 1) "chat" else "chats"}"
            live -> "Visible to people nearby"
            else -> "You'll be notified when they reply"
        }
        return NotificationCompat.Builder(context, CHANNEL_ONGOING)
            .setSmallIcon(R.drawable.ic_stat_beacon)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(if (live) ChatScreenTracker.LIVE_BEACON else null))
            .addAction(0, if (live) "Stop Beacon" else "End chat", stopIntent())
            .apply {
                if (info.endsAtMillis != null) {
                    setWhen(info.endsAtMillis)
                    setShowWhen(true)
                    setUsesChronometer(true)
                    setChronometerCountDown(true)
                }
            }
            .build()
    }

    // Both notify calls are guarded by canNotify(), which lint can't follow.
    @SuppressLint("MissingPermission")
    fun update(info: OngoingInfo) {
        if (canNotify()) manager.notify(ONGOING_ID, ongoing(info))
    }

    @SuppressLint("MissingPermission")
    fun showMessage(event: ChatEvent) {
        if (!canNotify()) return
        val key = ChatScreenTracker.keyOf(event)
        val title = when (event) {
            is ChatEvent.FromGuest -> "${event.label} replied to your Beacon"
            is ChatEvent.FromOwner -> "The Beacon owner replied"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_stat_beacon)
            .setContentTitle(title)
            .setContentText(event.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.text))
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openApp(key))
            .build()
        manager.notify(key, MESSAGE_ID, notification)
    }

    /** Clears a chat's message notification once the chat is on screen. */
    fun cancelMessages(key: String) = manager.cancel(key, MESSAGE_ID)

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(target: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .apply { if (target != null) putExtra(EXTRA_OPEN, target) }
        return PendingIntent.getActivity(
            context,
            target.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun stopIntent(): PendingIntent = PendingIntent.getService(
        context,
        0,
        Intent(context, BeaconService::class.java).setAction(BeaconService.ACTION_STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val ONGOING_ID = 1
        private const val MESSAGE_ID = 2
        private const val CHANNEL_ONGOING = "beacon_ongoing"
        private const val CHANNEL_MESSAGES = "beacon_messages"

        /** Intent extra naming the screen a notification opens; see [ChatScreenTracker] keys. */
        const val EXTRA_OPEN = "com.example.elsewhere.OPEN"
    }
}
