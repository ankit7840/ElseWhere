package com.example.elsewhere.background

import com.example.elsewhere.domain.model.ChatEvent
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Which chat is on screen, so its messages don't also pop up as notifications. Keys also name
 * the chat in notification tap intents.
 */
@Singleton
class ChatScreenTracker @Inject constructor() {

    private val shown = MutableStateFlow<String?>(null)

    fun onShown(key: String) {
        shown.value = key
    }

    fun onHidden(key: String) {
        shown.compareAndSet(key, null)
    }

    fun isShown(key: String): Boolean = shown.value == key

    companion object {
        private const val OWNER_PREFIX = "owner:"
        private const val REPLY_PREFIX = "reply:"
        const val LIVE_BEACON = "live"

        fun ownerKey(guestId: String) = OWNER_PREFIX + guestId

        fun replyKey(beaconId: String) = REPLY_PREFIX + beaconId

        fun keyOf(event: ChatEvent): String = when (event) {
            is ChatEvent.FromGuest -> ownerKey(event.guestId)
            is ChatEvent.FromOwner -> replyKey(event.beaconId)
            is ChatEvent.GuestRange -> ownerKey(event.guestId)
            is ChatEvent.OwnerRange -> replyKey(event.beaconId)
        }

        fun guestIdOf(key: String): String? = key.removePrefix(OWNER_PREFIX).takeIf { key.startsWith(OWNER_PREFIX) }

        fun beaconIdOf(key: String): String? = key.removePrefix(REPLY_PREFIX).takeIf { key.startsWith(REPLY_PREFIX) }
    }
}
