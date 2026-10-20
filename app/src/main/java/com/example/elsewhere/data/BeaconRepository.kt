package com.example.elsewhere.data

import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.ChatEvent
import com.example.elsewhere.domain.model.LiveBeacon
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.domain.model.ReplyChat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface BeaconRepository {
    /** The user's own Beacon while broadcasting, or null. */
    val liveBeacon: StateFlow<LiveBeacon?>

    /** Beacons in range, closest first (BCN-2). */
    val nearbyBeacons: StateFlow<List<NearbyBeacon>>

    /** Starts listening for Beacons in range. Needs Bluetooth permissions; safe to call repeatedly. */
    fun startScanning()

    fun stopScanning()

    /** @throws com.example.elsewhere.domain.model.BeaconException if this phone can't broadcast. */
    suspend fun goLive(draft: BeaconDraft): LiveBeacon

    /** Ends the broadcast early (BCN-6). It also ends on its own when time runs out. */
    suspend fun stop()

    /** One wave per Beacon (BCN-4); calling again takes it back. */
    suspend fun toggleWave(beaconId: String)

    suspend fun report(beaconId: String)

    // ---- Private chats: one per replier, between them and the Beacon owner ----

    /** Owner: replies in the chat with [guestId] on the live Beacon. */
    suspend fun replyAsOwner(guestId: String, text: String)

    /** Owner: clears the unread count while the chat is on screen. */
    fun markChatRead(guestId: String)

    /** Owner: hides the chat and ignores anything more from this replier. */
    fun blockGuest(guestId: String)

    /** Replier: Beacons whose chats are being kept open, on screen or in the background. */
    val openChats: StateFlow<Set<String>>

    /**
     * Replier: connects to a nearby Beacon's owner and keeps the chat open, reconnecting while the
     * Beacon is in range, until [closeChat] or until it has been out of range for a while.
     * Safe to call again for a chat that is already open.
     */
    fun openChat(beaconId: String)

    fun closeChat(beaconId: String)

    /** Replier: the state of the chat with a nearby Beacon's owner. Observing it does not open it. */
    fun replyChat(beaconId: String): Flow<ReplyChat>

    /** New lines from the other person in any chat, for notifications. */
    val chatEvents: SharedFlow<ChatEvent>

    /**
     * Replier: queues a message in the outbox and opens the chat if needed. It shows as pending
     * until the owner's phone has it, and is sent automatically whenever the Beacon is in range.
     */
    fun sendReply(beaconId: String, text: String)

    /** Replier: removes a message that hasn't been delivered yet. */
    fun deletePending(beaconId: String, pendingId: Int)
}
