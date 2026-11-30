package com.example.elsewhere.data.lan

import android.annotation.SuppressLint
import android.content.Context
import android.net.wifi.WifiManager
import android.util.Base64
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
import dagger.hilt.android.qualifiers.ApplicationContext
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val LAN_PORT = 47831
private const val MULTICAST_ADDRESS = "239.2.8.31"
private const val DISCOVERY_SECONDS = 3_000L

/**
 * Same-Wi-Fi-LAN Beacon transport.
 *
 * Devices discover and broadcast Beacons over encrypted UDP packets on the local network.
 * A Wi-Fi multicast/broadcast packet can only reach phones on the same routed network or
 * multicast domain; it does not require an internet server.
 */
@Singleton
class LanBeaconRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) : BeaconRepository {

    private val _liveBeacon = MutableStateFlow<LiveBeacon?>(null)
    override val liveBeacon: StateFlow<LiveBeacon?> = _liveBeacon.asStateFlow()

    private val _nearbyBeacons = MutableStateFlow<List<NearbyBeacon>>(emptyList())
    override val nearbyBeacons: StateFlow<List<NearbyBeacon>> = _nearbyBeacons.asStateFlow()

    private val _openChats = MutableStateFlow<Set<String>>(emptySet())
    override val openChats: StateFlow<Set<String>> = _openChats.asStateFlow()

    private val _chatEvents = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 32)
    override val chatEvents: SharedFlow<ChatEvent> = _chatEvents.asSharedFlow()

    private val replies = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private val pending = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private val guestIds = mutableMapOf<String, String>()
    private val nearbySeenAt = mutableMapOf<String, Long>()
    private val waved = mutableSetOf<String>()
    private var hostChats = HostChats()
    private var nextPendingId = 1

    private var socket: DatagramSocket? = null
    private var receiveJob: Job? = null
    private var heartbeatJob: Job? = null
    private var expiryJob: Job? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    override fun startScanning() {
        if (socket != null) return
        try {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            multicastLock = wifi.createMulticastLock("ElseWhereLanDiscovery").also {
                it.setReferenceCounted(false)
                it.acquire()
            }
            val lanSocket = DatagramSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(LAN_PORT))
                broadcast = true
            }
            socket = lanSocket
            receiveJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val buffer = ByteArray(4096)
                while (lanSocket.isBound && !lanSocket.isClosed) {
                    try {
                        val packet = DatagramPacket(buffer, buffer.size)
                        lanSocket.receive(packet)
                        handlePacket(String(packet.data, 0, packet.length, StandardCharsets.UTF_8))
                    } catch (_: Exception) {
                        if (lanSocket.isClosed) return@launch
                    }
                }
            }
            heartbeatJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                while (true) {
                    publishHeartbeat()
                    pruneNearby()
                    delay(DISCOVERY_SECONDS)
                }
            }
        } catch (e: Exception) {
            stopScanning()
        }
    }

    override fun stopScanning() {
        receiveJob?.cancel()
        heartbeatJob?.cancel()
        receiveJob = null
        heartbeatJob = null
        socket?.close()
        socket = null
        multicastLock?.release()
        multicastLock = null
        _nearbyBeacons.value = emptyList()
    }

    override suspend fun goLive(draft: BeaconDraft): LiveBeacon {
        if (!draft.canGoLive) throw BeaconException("Beacon needs a message and a valid duration.")
        stop()
        startScanning()
        val now = System.currentTimeMillis()
        val beacon = LiveBeacon(
            id = UUID.randomUUID().toString().replace("-", "").take(16),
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
        publishBeacon(beacon)
        expiryJob = scope.launch {
            delay(beacon.endsAtMillis - now)
            stop()
        }
        return beacon
    }

    override suspend fun stop() {
        val beacon = _liveBeacon.value
        if (beacon != null) send("END|${beacon.id}")
        expiryJob?.cancel()
        expiryJob = null
        hostChats = HostChats()
        guestIds.clear()
        _liveBeacon.value = null
        stopScanning()
    }

    override suspend fun toggleWave(beaconId: String) {
        if (beaconId in waved) {
            waved -= beaconId
        } else {
            waved += beaconId
        }
        _nearbyBeacons.update { list ->
            list.map { if (it.id == beaconId) it.copy(wavedByMe = beaconId in waved) else it }
        }
        send("WAVE|$beaconId|${if (beaconId in waved) 1 else 0}")
    }

    override suspend fun report(beaconId: String) {
        _nearbyBeacons.update { list -> list.filterNot { it.id == beaconId } }
    }

    override suspend fun replyAsOwner(guestId: String, text: String) {
        val beacon = _liveBeacon.value ?: throw BeaconException("Your Beacon has ended.")
        if (!hostChats.reply(guestId, text)) throw BeaconException("Couldn't send that reply.")
        val seq = hostChats.entries(guestId).last().seq
        send("CHAT|${beacon.id}|$guestId|1|$seq|0|${encode(text.trim())}")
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

    override fun openChat(beaconId: String) {
        guestIds.putIfAbsent(beaconId, UUID.randomUUID().toString().replace("-", "").take(16))
        _openChats.update { it + beaconId }
        send("CHAT|$beaconId|${guestIds.getValue(beaconId)}|0|0|0|")
    }

    override fun closeChat(beaconId: String) {
        _openChats.update { it - beaconId }
    }

    override fun replyChat(beaconId: String): Flow<ReplyChat> =
        combine(_openChats, replies, pending) { open, all, waiting ->
            val status = if (beaconId in open) ChatStatus.Connected else ChatStatus.Closed
            ReplyChat(status, all[beaconId].orEmpty() + waiting[beaconId].orEmpty())
        }

    override fun sendReply(beaconId: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || clean.length > ChatMessage.MAX_TEXT_LENGTH) return
        openChat(beaconId)
        val guestId = guestIds.getValue(beaconId)
        val pendingId = nextPendingId++
        val line = ChatMessage(0, clean, fromMe = true, pendingId = pendingId)
        pending.update { it + (beaconId to it[beaconId].orEmpty() + line) }
        send("CHAT|$beaconId|$guestId|0|0|$pendingId|${encode(clean)}")
    }

    override fun deletePending(beaconId: String, pendingId: Int) {
        pending.update { all ->
            all + (beaconId to all[beaconId].orEmpty().filterNot { it.pendingId == pendingId })
        }
    }

    private fun publishBeacon(beacon: LiveBeacon) {
        val text = encode(beacon.text)
        send("HELLO|${beacon.id}|${beacon.category.ordinal}|${beacon.range.ordinal}|${beacon.endsAtMillis}|$text")
    }

    private fun publishHeartbeat() {
        _liveBeacon.value?.let(::publishBeacon)
    }

    private fun publishChats() {
        _liveBeacon.update { it?.copy(chats = hostChats.snapshot()) }
    }

    private fun pruneNearby() {
        val cutoff = System.currentTimeMillis() - 10_000L
        nearbySeenAt.entries.removeAll { it.value < cutoff }
        _nearbyBeacons.update { list -> list.filter { nearbySeenAt.containsKey(it.id) } }
    }

    private fun handlePacket(packet: String) {
        val parts = packet.split("|")
        if (parts.isEmpty()) return
        when (parts[0]) {
            "HELLO" -> if (parts.size == 6) handleHello(parts)
            "END" -> if (parts.size == 2) {
                _nearbyBeacons.update { list -> list.filterNot { it.id == parts[1] } }
                nearbySeenAt.remove(parts[1])
            }
            "CHAT" -> if (parts.size == 7) handleChat(parts)
            "ACK" -> if (parts.size == 4) handleAck(parts)
            "WAVE" -> Unit
        }
    }

    private fun handleHello(parts: List<String>) {
        val category = BeaconCategory.entries.getOrNull(parts[2].toIntOrNull() ?: -1) ?: return
        val range = BeaconRange.entries.getOrNull(parts[3].toIntOrNull() ?: -1) ?: return
        val endsAt = parts[4].toLongOrNull() ?: return
        if (endsAt <= System.currentTimeMillis()) return
        val id = parts[1]
        val text = decode(parts[5]) ?: return
        nearbySeenAt[id] = System.currentTimeMillis()
        val beacon = NearbyBeacon(
            id = id,
            text = text,
            category = category,
            range = range,
            closeness = Closeness.Nearby,
            wavedByMe = id in waved,
        )
        _nearbyBeacons.update { list ->
            (list.filterNot { it.id == id } + beacon).sortedBy { it.text }
        }
    }

    private fun handleChat(parts: List<String>) {
        val beaconId = parts[1]
        val guestId = parts[2]
        val fromOwner = parts[3] == "1"
        val seq = parts[4].toIntOrNull() ?: 0
        val clientId = parts[5].toIntOrNull() ?: 0
        val text = decode(parts[6]).orEmpty()
        if (fromOwner) {
            if (text.isNotEmpty()) {
                replies.update { all ->
                    val thread = all[beaconId].orEmpty()
                    all + (beaconId to thread + ChatMessage(seq, text, fromMe = false))
                }
                _chatEvents.tryEmit(ChatEvent.FromOwner(beaconId, text))
            }
        } else if (text.isNotEmpty()) {
            val live = _liveBeacon.value
            if (live == null || live.id != beaconId) return
            if (hostChats.receive(guestId, text, clientId)) {
                publishChats()
                val receivedSeq = hostChats.entries(guestId).lastOrNull()?.seq ?: 0
                send("ACK|$beaconId|$guestId|$clientId")
                send("PONG|$beaconId|$guestId|$receivedSeq")
                _chatEvents.tryEmit(ChatEvent.FromGuest(guestId, "Guest", text))
            }
        }
    }

    private fun handleAck(parts: List<String>) {
        val beaconId = parts[1]
        val clientId = parts[3].toIntOrNull() ?: return
        val waiting = pending.value[beaconId].orEmpty()
        val line = waiting.firstOrNull { it.pendingId == clientId } ?: return
        pending.update { all -> all + (beaconId to all[beaconId].orEmpty().filterNot { it.pendingId == clientId }) }
        replies.update { all ->
            val thread = all[beaconId].orEmpty()
            all + (beaconId to thread + ChatMessage(thread.size + 1, line.text, fromMe = true))
        }
    }

    private fun send(message: String) {
        val lanSocket = socket ?: return
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val bytes = message.toByteArray(StandardCharsets.UTF_8)
                val multicast = InetAddress.getByName(MULTICAST_ADDRESS)
                lanSocket.send(DatagramPacket(bytes, bytes.size, multicast, LAN_PORT))
                lanSocket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName("255.255.255.255"), LAN_PORT))
            } catch (_: Exception) {
            }
        }
    }

    private fun encode(text: String): String =
        Base64.encodeToString(text.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)

    private fun decode(text: String): String? =
        try {
            String(Base64.decode(text, Base64.NO_WRAP), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
}
