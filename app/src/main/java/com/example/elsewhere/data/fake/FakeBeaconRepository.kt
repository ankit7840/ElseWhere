package com.example.elsewhere.data.fake

import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.data.ble.HostChats
import com.example.elsewhere.di.ApplicationScope
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconException
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.ChatEvent
import com.example.elsewhere.domain.model.ChatMessage
import com.example.elsewhere.domain.model.ChatStatus
import com.example.elsewhere.domain.model.Closeness
import com.example.elsewhere.domain.model.LiveBeacon
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.domain.model.ReplyChat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * In-memory stand-in for the Bluetooth layer. Simulates receivers viewing, waving at and
 * replying to the user's live Beacon, and a fixed set of Beacons in range whose owners answer.
 */
@Singleton
class FakeBeaconRepository @Inject constructor(
    @ApplicationScope private val scope: CoroutineScope,
) : BeaconRepository {

    private val _liveBeacon = MutableStateFlow<LiveBeacon?>(null)
    override val liveBeacon: StateFlow<LiveBeacon?> = _liveBeacon.asStateFlow()

    private val _nearbyBeacons = MutableStateFlow(sampleNearby)
    override val nearbyBeacons: StateFlow<List<NearbyBeacon>> = _nearbyBeacons.asStateFlow()

    private var broadcastJob: Job? = null
    private var hostChats = HostChats()
    private val replies = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())

    override fun startScanning() = Unit

    override fun stopScanning() = Unit

    override suspend fun goLive(draft: BeaconDraft): LiveBeacon {
        require(draft.canGoLive) { "Beacon needs a message and a valid duration" }
        val now = System.currentTimeMillis()
        val beacon = LiveBeacon(
            id = UUID.randomUUID().toString(),
            text = draft.text.trim(),
            category = draft.category,
            range = draft.range,
            startedAtMillis = now,
            endsAtMillis = now + draft.durationMinutes * 60_000L,
            views = 0,
            waves = 0,
        )
        hostChats = HostChats()
        _liveBeacon.value = beacon
        broadcastJob?.cancel()
        broadcastJob = scope.launch { simulateAudience(beacon.endsAtMillis) }
        return beacon
    }

    override suspend fun stop() {
        broadcastJob?.cancel()
        broadcastJob = null
        _liveBeacon.value = null
    }

    override suspend fun toggleWave(beaconId: String) {
        _nearbyBeacons.update { list ->
            list.map { if (it.id == beaconId) it.copy(wavedByMe = !it.wavedByMe) else it }
        }
    }

    override suspend fun report(beaconId: String) {
        _nearbyBeacons.update { list -> list.filterNot { it.id == beaconId } }
    }

    override suspend fun replyAsOwner(guestId: String, text: String) {
        if (_liveBeacon.value == null) throw BeaconException("Your Beacon has ended.")
        if (!hostChats.reply(guestId, text)) throw BeaconException("Couldn't send that reply.")
        publishChats()
    }

    override fun markChatRead(guestId: String) {
        hostChats.markRead(guestId)
        publishChats()
    }

    override fun blockGuest(guestId: String) {
        hostChats.block(guestId)
        publishChats()
    }

    private val _openChats = MutableStateFlow<Set<String>>(emptySet())
    override val openChats: StateFlow<Set<String>> = _openChats.asStateFlow()

    private val _chatEvents = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 16)
    override val chatEvents: SharedFlow<ChatEvent> = _chatEvents.asSharedFlow()

    override fun openChat(beaconId: String) {
        _openChats.update { it + beaconId }
    }

    override fun closeChat(beaconId: String) {
        _openChats.update { it - beaconId }
    }

    // Simulated outbox: each line shows as pending for a moment before it is "delivered".
    private val pending = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private var nextPendingId = 1

    override fun replyChat(beaconId: String): Flow<ReplyChat> = combine(_openChats, replies, pending) { open, all, waiting ->
        ReplyChat(
            if (beaconId in open) ChatStatus.Connected else ChatStatus.Closed,
            all[beaconId].orEmpty() + waiting[beaconId].orEmpty(),
        )
    }

    override fun sendReply(beaconId: String, text: String) {
        openChat(beaconId)
        val line = ChatMessage(0, text.trim(), fromMe = true, pendingId = nextPendingId++)
        pending.update { it + (beaconId to it[beaconId].orEmpty() + line) }
        scope.launch {
            delay(Random.nextLong(1_000, 2_000))
            if (pending.value[beaconId].orEmpty().none { it.pendingId == line.pendingId }) return@launch
            deletePending(beaconId, line.pendingId!!)
            addReply(beaconId, line.text, fromMe = true)
            delay(Random.nextLong(1_500, 3_000))
            val answer = ownerAnswers.random()
            addReply(beaconId, answer, fromMe = false)
            _chatEvents.tryEmit(ChatEvent.FromOwner(beaconId, answer))
        }
    }

    override fun deletePending(beaconId: String, pendingId: Int) {
        pending.update { all -> all + (beaconId to all[beaconId].orEmpty().filterNot { it.pendingId == pendingId }) }
    }

    private fun addReply(beaconId: String, text: String, fromMe: Boolean) {
        replies.update { all ->
            val thread = all[beaconId].orEmpty()
            all + (beaconId to thread + ChatMessage(thread.size + 1, text, fromMe))
        }
    }

    // Simulated guests who walked out of range, with when they left.
    private val awayGuests = mutableMapOf<String, Long>()

    private fun chatsWithPresence() =
        hostChats.snapshot().map { it.copy(outOfRangeSinceMillis = awayGuests[it.guestId]) }

    private fun publishChats() {
        _liveBeacon.update { it?.copy(chats = chatsWithPresence()) }
    }

    private suspend fun simulateAudience(endsAtMillis: Long) {
        awayGuests.clear()
        while (scope.isActive && System.currentTimeMillis() < endsAtMillis) {
            delay(Random.nextLong(2_000, 5_000))
            val guestId = "guest${Random.nextInt(3)}"
            val line = guestLines.random()
            if (guestId !in awayGuests && Random.nextInt(4) == 0 && hostChats.receive(guestId, line)) {
                hostChats.snapshot().find { it.guestId == guestId }?.let {
                    _chatEvents.tryEmit(ChatEvent.FromGuest(guestId, it.label, line))
                }
            }
            // Now and then a guest walks out of range, or comes back.
            hostChats.snapshot().takeIf { Random.nextInt(6) == 0 }?.randomOrNull()?.let { chat ->
                val cameBack = awayGuests.remove(chat.guestId) != null
                if (!cameBack) awayGuests[chat.guestId] = System.currentTimeMillis()
                _chatEvents.tryEmit(ChatEvent.GuestRange(chat.guestId, chat.label, inRange = cameBack))
            }
            _liveBeacon.update { live ->
                live?.copy(
                    views = live.views + 1,
                    waves = live.waves + if (Random.nextInt(3) == 0) 1 else 0,
                    chats = chatsWithPresence(),
                )
            }
        }
        _liveBeacon.value = null
    }

    private companion object {
        val guestLines = listOf("Where exactly?", "Is this still on?", "On my way!", "Can I bring a friend?")
        val ownerAnswers = listOf("Yes, still here!", "Near the main entrance.", "Come by, I'll wave.", "Thanks!")

        val sampleNearby = listOf(
            NearbyBeacon(
                "b1", "Free chai at the Music Club stall till 6. Come say hi!",
                BeaconCategory.Event, BeaconRange.Room, Closeness.VeryClose, wavedByMe = false,
            ),
            NearbyBeacon(
                "b2", "Anyone have a spare phone charger (USB-C)? Back row, hall B.",
                BeaconCategory.Help, BeaconRange.Room, Closeness.Nearby, wavedByMe = false,
            ),
            NearbyBeacon(
                "b3", "Found a blue water bottle near the entrance. Left it at the help desk.",
                BeaconCategory.LostFound, BeaconRange.Room, Closeness.InThisArea, wavedByMe = false,
            ),
            NearbyBeacon(
                "b4", "Quiz starts in 15 min in the main hall. Teams of 2.",
                BeaconCategory.Info, BeaconRange.Room, Closeness.InThisArea, wavedByMe = false,
            ),
        )
    }
}
