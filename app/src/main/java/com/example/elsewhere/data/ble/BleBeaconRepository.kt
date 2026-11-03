package com.example.elsewhere.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.data.ble.BeaconProtocol.toHex
import com.example.elsewhere.di.ApplicationScope
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconException
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.ChatEvent
import com.example.elsewhere.domain.model.ChatMessage
import com.example.elsewhere.domain.model.ChatStatus
import com.example.elsewhere.domain.model.LiveBeacon
import com.example.elsewhere.domain.model.NearbyBeacon
import com.example.elsewhere.domain.model.ReplyChat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

private const val TAG = "BleBeacons"

/**
 * Real Beacons over Bluetooth Low Energy, phone to phone with no internet (BCN-3).
 * See [BeaconProtocol] for the packet format. Callers must hold the Bluetooth permissions
 * requested by BluetoothGate; a missing permission surfaces as a [BeaconException].
 */
@SuppressLint("MissingPermission")
@Singleton
class BleBeaconRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val scope: CoroutineScope,
) : BeaconRepository {

    private val bluetoothManager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)

    // Android allows few GATT client connections at once; fetches, waves and chat setup take turns.
    private val gattClientMutex = Mutex()

    // ---- Sending ----

    private val _liveBeacon = MutableStateFlow<LiveBeacon?>(null)
    override val liveBeacon: StateFlow<LiveBeacon?> = _liveBeacon.asStateFlow()

    private var liveAdvertId: String? = null
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private var expiryJob: Job? = null
    private val viewers = Collections.synchronizedSet(mutableSetOf<String>())
    private val wavers = Collections.synchronizedSet(mutableSetOf<String>())

    // Chat state for the live Beacon, keyed by the connected device's address.
    @Volatile
    private var hostChats = HostChats()

    private data class ChatBinding(val device: BluetoothDevice, val guestId: String, val afterSeq: Int)

    private val chatBindings = ConcurrentHashMap<String, ChatBinding>()
    private val chatSubscribers: MutableSet<String> = ConcurrentHashMap.newKeySet()

    // A chat page read in several pieces must not change between pieces.
    private val chatPageSnapshots = ConcurrentHashMap<String, ByteArray>()

    // Replies longer than one packet arrive as prepared writes, applied on execute.
    private val preparedWrites = ConcurrentHashMap<String, Pair<UUID, ByteArrayOutputStream>>()

    // Which repliers still have a chat connection up, keyed by guest ID.
    private val guestPresence = PresenceTracker(OUT_OF_RANGE_GRACE_MS)

    override suspend fun goLive(draft: BeaconDraft): LiveBeacon {
        require(draft.canGoLive) { "Beacon needs a message and a valid duration" }
        stop()
        val adapter = bluetoothManager?.adapter ?: throw BeaconException("This phone has no Bluetooth.")
        if (!adapter.isEnabled) throw BeaconException("Turn on Bluetooth to go live.")
        val leAdvertiser = adapter.bluetoothLeAdvertiser
            ?: throw BeaconException("This phone can't broadcast Beacons. It can still receive them.")

        val text = draft.text.trim()
        val idBytes = Random.nextBytes(BeaconProtocol.ID_BYTES)
        try {
            openGattServer(BeaconProtocol.splitMessage(text))
            startAdvertising(leAdvertiser, BeaconProtocol.encodeAdvert(idBytes, draft.category, draft.range), draft.range)
        } catch (e: SecurityException) {
            stop()
            throw BeaconException("Allow Nearby devices permission to go live.")
        } catch (e: BeaconException) {
            stop()
            throw e
        }

        val now = System.currentTimeMillis()
        val beacon = LiveBeacon(
            id = idBytes.toHex(),
            text = text,
            category = draft.category,
            range = draft.range,
            startedAtMillis = now,
            endsAtMillis = now + draft.durationMinutes * 60_000L,
            views = 0,
            waves = 0,
        )
        liveAdvertId = beacon.id
        _liveBeacon.value = beacon
        expiryJob = scope.launch {
            delay(beacon.endsAtMillis - now)
            stop()
        }
        return beacon
    }

    override suspend fun stop() {
        expiryJob?.cancel()
        expiryJob = null
        runCatching { advertiseCallback?.let { advertiser?.stopAdvertising(it) } }
        advertiseCallback = null
        advertiser = null
        runCatching { gattServer?.close() }
        gattServer = null
        viewers.clear()
        wavers.clear()
        hostChats = HostChats()
        chatBindings.clear()
        chatSubscribers.clear()
        chatPageSnapshots.clear()
        preparedWrites.clear()
        guestPresence.clear()
        liveAdvertId = null
        _liveBeacon.value = null
    }

    override suspend fun replyAsOwner(guestId: String, text: String) {
        if (_liveBeacon.value == null) throw BeaconException("Your Beacon has ended.")
        if (!hostChats.reply(guestId, text)) throw BeaconException("Couldn't send that reply.")
        publishState()
        notifyGuest(guestId)
    }

    override fun markChatRead(guestId: String) {
        hostChats.markRead(guestId)
        publishState()
    }

    override fun blockGuest(guestId: String) {
        hostChats.block(guestId)
        guestPresence.forget(guestId)
        publishState()
    }

    /** A replier's chat connection came up, possibly after they'd been reported out of range. */
    private fun onGuestConnected(guestId: String) {
        if (guestPresence.connected(guestId, System.currentTimeMillis()) == PresenceTracker.Change.CameBack) {
            publishState()
            emitGuestRange(guestId, inRange = true)
        }
    }

    /** A replier's chat connection dropped; report them out of range if it stays down. */
    private fun onGuestDisconnected(guestId: String) {
        guestPresence.disconnected(guestId, System.currentTimeMillis())
        scope.launch {
            delay(OUT_OF_RANGE_GRACE_MS)
            if (guestPresence.expire(guestId, System.currentTimeMillis()) == PresenceTracker.Change.WentAway) {
                publishState()
                emitGuestRange(guestId, inRange = false)
            }
        }
    }

    private fun emitGuestRange(guestId: String, inRange: Boolean) {
        // Only people the owner is actually chatting with are worth a notification.
        val chat = hostChats.snapshot().find { it.guestId == guestId } ?: return
        _chatEvents.tryEmit(ChatEvent.GuestRange(guestId, chat.label, inRange))
    }

    private suspend fun openGattServer(message: Pair<ByteArray, ByteArray>) {
        val (partA, partB) = message
        val serviceAdded = CompletableDeferred<Boolean>()
        val callback = object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, service: BluetoothGattService) {
                serviceAdded.complete(status == BluetoothGatt.GATT_SUCCESS)
            }

            override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    chatBindings.remove(device.address)?.let { onGuestDisconnected(it.guestId) }
                    chatSubscribers.remove(device.address)
                    chatPageSnapshots.remove(device.address)
                    preparedWrites.remove(device.address)
                }
            }

            override fun onCharacteristicReadRequest(
                device: BluetoothDevice,
                requestId: Int,
                offset: Int,
                characteristic: BluetoothGattCharacteristic,
            ) {
                val server = gattServer ?: return
                val value = when (characteristic.uuid) {
                    BeaconProtocol.MESSAGE_PART_A_UUID -> partA
                    BeaconProtocol.MESSAGE_PART_B_UUID -> partB
                    BeaconProtocol.CHAT_UUID -> chatPage(device, offset)
                    else -> null
                }
                if (value == null || offset > value.size) {
                    server.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
                    return
                }
                // A first read of part A means this phone has received the message.
                if (characteristic.uuid == BeaconProtocol.MESSAGE_PART_A_UUID && offset == 0) {
                    viewers.add(device.address)
                    publishState()
                }
                server.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value.copyOfRange(offset, value.size))
            }

            override fun onCharacteristicWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                characteristic: BluetoothGattCharacteristic,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                if (preparedWrite) {
                    // The client checks that each prepared piece is echoed back unchanged.
                    val buffer = if (offset == 0) {
                        ByteArrayOutputStream().also { preparedWrites[device.address] = characteristic.uuid to it }
                    } else {
                        preparedWrites[device.address]?.second
                    }
                    buffer?.write(value ?: ByteArray(0))
                    if (responseNeeded) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                    }
                    return
                }
                onWrite(device, characteristic.uuid, value)
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                }
            }

            override fun onExecuteWrite(device: BluetoothDevice, requestId: Int, execute: Boolean) {
                val prepared = preparedWrites.remove(device.address)
                if (execute && prepared != null) onWrite(device, prepared.first, prepared.second.toByteArray())
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }

            override fun onDescriptorReadRequest(
                device: BluetoothDevice,
                requestId: Int,
                offset: Int,
                descriptor: BluetoothGattDescriptor,
            ) {
                val value = if (device.address in chatSubscribers) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
                }
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, value)
            }

            override fun onDescriptorWriteRequest(
                device: BluetoothDevice,
                requestId: Int,
                descriptor: BluetoothGattDescriptor,
                preparedWrite: Boolean,
                responseNeeded: Boolean,
                offset: Int,
                value: ByteArray?,
            ) {
                if (descriptor.uuid == BeaconProtocol.CCCD_UUID) {
                    if (value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)) {
                        chatSubscribers.add(device.address)
                    } else {
                        chatSubscribers.remove(device.address)
                    }
                }
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                }
            }
        }

        val server = bluetoothManager?.openGattServer(context, callback)
            ?: throw BeaconException("Couldn't start Bluetooth. Try turning it off and on.")
        gattServer = server
        val service = BluetoothGattService(BeaconProtocol.SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            listOf(BeaconProtocol.MESSAGE_PART_A_UUID, BeaconProtocol.MESSAGE_PART_B_UUID).forEach { uuid ->
                addCharacteristic(
                    BluetoothGattCharacteristic(
                        uuid,
                        BluetoothGattCharacteristic.PROPERTY_READ,
                        BluetoothGattCharacteristic.PERMISSION_READ,
                    ),
                )
            }
            addCharacteristic(
                BluetoothGattCharacteristic(
                    BeaconProtocol.WAVE_UUID,
                    BluetoothGattCharacteristic.PROPERTY_WRITE,
                    BluetoothGattCharacteristic.PERMISSION_WRITE,
                ),
            )
            addCharacteristic(
                BluetoothGattCharacteristic(
                    BeaconProtocol.CHAT_UUID,
                    BluetoothGattCharacteristic.PROPERTY_READ or
                        BluetoothGattCharacteristic.PROPERTY_WRITE or
                        BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                    BluetoothGattCharacteristic.PERMISSION_READ or BluetoothGattCharacteristic.PERMISSION_WRITE,
                ).apply {
                    addDescriptor(
                        BluetoothGattDescriptor(
                            BeaconProtocol.CCCD_UUID,
                            BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
                        ),
                    )
                },
            )
        }
        server.addService(service)
        val added = runCatching { withTimeout(5_000) { serviceAdded.await() } }.getOrDefault(false)
        if (!added) throw BeaconException("Couldn't start Bluetooth. Try turning it off and on.")
    }

    private fun onWrite(device: BluetoothDevice, uuid: UUID, value: ByteArray?) {
        when (uuid) {
            BeaconProtocol.WAVE_UUID -> if (value != null && value.isNotEmpty()) {
                if (value[0].toInt() == 1) wavers.add(device.address) else wavers.remove(device.address)
                publishState()
            }
            BeaconProtocol.CHAT_UUID -> {
                val write = value?.let(BeaconProtocol::decodeChatWrite) ?: return
                val previous = chatBindings.put(device.address, ChatBinding(device, write.guestId, write.afterSeq))
                // Every sync rebinds, so only a new connection (or a new guest on it) counts.
                if (previous?.guestId != write.guestId) {
                    previous?.let { onGuestDisconnected(it.guestId) }
                    onGuestConnected(write.guestId)
                }
                if (write.text.isNotEmpty() && hostChats.receive(write.guestId, write.text, write.clientId)) {
                    publishState()
                    notifyGuest(write.guestId)
                    hostChats.snapshot().find { it.guestId == write.guestId }?.let { chat ->
                        _chatEvents.tryEmit(ChatEvent.FromGuest(chat.guestId, chat.label, chat.messages.last().text))
                    }
                }
            }
        }
    }

    /** The page for the chat this connection wrote its guest ID to; empty until it has. */
    private fun chatPage(device: BluetoothDevice, offset: Int): ByteArray {
        if (offset > 0) chatPageSnapshots[device.address]?.let { return it }
        val binding = chatBindings[device.address]
        val page = if (binding == null) {
            BeaconProtocol.encodeChatPage(emptyList(), 0)
        } else {
            BeaconProtocol.encodeChatPage(hostChats.entries(binding.guestId), binding.afterSeq)
        }
        chatPageSnapshots[device.address] = page
        return page
    }

    @Suppress("DEPRECATION")
    private fun notifyGuest(guestId: String) {
        val server = gattServer ?: return
        val characteristic = server.getService(BeaconProtocol.SERVICE_UUID)?.getCharacteristic(BeaconProtocol.CHAT_UUID) ?: return
        chatBindings.values
            .filter { it.guestId == guestId && it.device.address in chatSubscribers }
            .forEach { binding ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(binding.device, characteristic, false, CHAT_CHANGED)
                    } else {
                        characteristic.value = CHAT_CHANGED
                        server.notifyCharacteristicChanged(binding.device, characteristic, false)
                    }
                }.onFailure { Log.w(TAG, "Chat notify failed", it) }
            }
    }

    private suspend fun startAdvertising(leAdvertiser: BluetoothLeAdvertiser, advert: ByteArray, range: BeaconRange) {
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(BeaconProtocol.txPower(range))
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addServiceData(ParcelUuid(BeaconProtocol.SERVICE_UUID), advert)
            .build()

        val started = CompletableDeferred<Int?>()
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
                started.complete(null)
            }

            override fun onStartFailure(errorCode: Int) {
                started.complete(errorCode)
            }
        }
        advertiser = leAdvertiser
        advertiseCallback = callback
        leAdvertiser.startAdvertising(settings, data, callback)
        val error = runCatching { withTimeout(5_000) { started.await() } }.getOrDefault(-1)
        if (error != null) {
            Log.w(TAG, "Advertising failed: $error")
            throw BeaconException("Couldn't start broadcasting (error $error).")
        }
    }

    private fun publishState() {
        val chats = hostChats.snapshot().map { it.copy(outOfRangeSinceMillis = guestPresence.awaySince(it.guestId)) }
        _liveBeacon.update { it?.copy(views = viewers.size, waves = wavers.size, chats = chats) }
    }

    // ---- Receiving ----

    private data class Seen(
        val id: String,
        val device: BluetoothDevice,
        val category: BeaconCategory,
        val range: BeaconRange,
        val rssi: Double,
        val lastSeenMillis: Long,
        val text: String? = null,
        val fetching: Boolean = false,
        val retryAtMillis: Long = 0,
        val wavedByMe: Boolean = false,
        val hidden: Boolean = false,
    )

    private val seen = MutableStateFlow<Map<String, Seen>>(emptyMap())

    override val nearbyBeacons: StateFlow<List<NearbyBeacon>> = seen
        .map { map ->
            map.values
                .filter { it.text != null && !it.hidden && it.rssi >= BeaconProtocol.rssiCutoff(it.range) }
                .sortedByDescending { it.rssi }
                .map {
                    val rssi = it.rssi.toInt()
                    NearbyBeacon(
                        id = it.id,
                        text = it.text.orEmpty(),
                        category = it.category,
                        range = it.range,
                        closeness = BeaconProtocol.closeness(rssi),
                        wavedByMe = it.wavedByMe,
                        rssi = rssi,
                    )
                }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val scanLock = Any()
    private var scanUsers = 0
    private var scanCallback: ScanCallback? = null
    private var pruneJob: Job? = null

    // Nearby and an open chat both scan; the scan runs while either is on screen.
    override fun startScanning() {
        synchronized(scanLock) {
            scanUsers++
            if (scanCallback == null) beginScan()
        }
    }

    override fun stopScanning() {
        synchronized(scanLock) {
            scanUsers = (scanUsers - 1).coerceAtLeast(0)
            if (scanUsers == 0) endScan()
        }
    }

    private fun beginScan() {
        val scanner = bluetoothManager?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = onAdvert(result)

            override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::onAdvert)

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "Scan failed: $errorCode")
                synchronized(scanLock) { endScan() }
            }
        }
        // An empty data/mask pair matches any service data under our UUID.
        val filter = ScanFilter.Builder()
            .setServiceData(ParcelUuid(BeaconProtocol.SERVICE_UUID), ByteArray(0), ByteArray(0))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()
        try {
            scanner.startScan(listOf(filter), settings, callback)
            scanCallback = callback
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing scan permission", e)
            return
        }
        pruneJob = scope.launch {
            while (true) {
                delay(PRUNE_INTERVAL_MS)
                val cutoff = System.currentTimeMillis() - OUT_OF_RANGE_AFTER_MS
                seen.update { map -> map.filterValues { it.lastSeenMillis >= cutoff } }
            }
        }
    }

    private fun endScan() {
        pruneJob?.cancel()
        pruneJob = null
        val callback = scanCallback ?: return
        scanCallback = null
        runCatching { bluetoothManager?.adapter?.bluetoothLeScanner?.stopScan(callback) }
    }

    private fun onAdvert(result: ScanResult) {
        val data = result.scanRecord?.getServiceData(ParcelUuid(BeaconProtocol.SERVICE_UUID)) ?: return
        val advert = BeaconProtocol.decodeAdvert(data) ?: return
        if (advert.id == liveAdvertId) return
        val now = System.currentTimeMillis()
        seen.update { map ->
            val old = map[advert.id]
            val updated = old?.copy(
                device = result.device,
                rssi = old.rssi * (1 - RSSI_SMOOTHING) + result.rssi * RSSI_SMOOTHING,
                lastSeenMillis = now,
            ) ?: Seen(
                id = advert.id,
                device = result.device,
                category = advert.category,
                range = advert.range,
                rssi = result.rssi.toDouble(),
                lastSeenMillis = now,
            )
            map + (advert.id to updated)
        }
        maybeFetchMessage(advert.id)
        // Back in range with undelivered replies: reopen the chat so they go out.
        if (!outbox.value[advert.id].isNullOrEmpty() && seen.value[advert.id]?.hidden != true) openChat(advert.id)
    }

    private fun maybeFetchMessage(id: String) {
        var target: Seen? = null
        seen.update { map ->
            val entry = map[id]
            if (entry == null || entry.text != null || entry.fetching || System.currentTimeMillis() < entry.retryAtMillis) {
                return@update map
            }
            target = entry
            map + (id to entry.copy(fetching = true))
        }
        val entry = target ?: return
        scope.launch {
            val result = gattClientMutex.withLock {
                runCatching {
                    GattSession.use(context, entry.device) {
                        connect()
                        requestMtu(BeaconProtocol.PREFERRED_MTU)
                        discoverServices()
                        val partA = read(BeaconProtocol.MESSAGE_PART_A_UUID)
                        val partB = if (BeaconProtocol.needsPartB(partA)) read(BeaconProtocol.MESSAGE_PART_B_UUID) else ByteArray(0)
                        BeaconProtocol.joinMessage(partA, partB)
                    }
                }
            }
            result.onFailure { Log.w(TAG, "Fetching Beacon $id failed", it) }
            seen.update { map ->
                val current = map[id] ?: return@update map
                map + (
                    id to current.copy(
                        text = result.getOrNull(),
                        fetching = false,
                        retryAtMillis = if (result.isFailure) System.currentTimeMillis() + RETRY_AFTER_MS else 0,
                    )
                    )
            }
        }
    }

    override suspend fun toggleWave(beaconId: String) {
        val entry = seen.value[beaconId] ?: return
        val waved = !entry.wavedByMe
        setWaved(beaconId, waved)
        scope.launch {
            val result = gattClientMutex.withLock {
                runCatching {
                    GattSession.use(context, entry.device) {
                        connect()
                        discoverServices()
                        write(BeaconProtocol.WAVE_UUID, byteArrayOf(if (waved) 1 else 0))
                    }
                }
            }
            if (result.isFailure) {
                Log.w(TAG, "Wave to $beaconId failed", result.exceptionOrNull())
                setWaved(beaconId, !waved)
            }
        }
    }

    private fun setWaved(beaconId: String, waved: Boolean) {
        seen.update { map ->
            val current = map[beaconId] ?: return@update map
            map + (beaconId to current.copy(wavedByMe = waved))
        }
    }

    override suspend fun report(beaconId: String) {
        // TODO: send the report to the backend once it exists (SAF-2).
        seen.update { map ->
            val current = map[beaconId] ?: return@update map
            map + (beaconId to current.copy(hidden = true))
        }
    }

    // ---- Replying: a private chat with a nearby Beacon's owner ----

    private class ChatLink(val session: GattSession, val guestId: ByteArray, val wake: Channel<Unit>)

    // A fresh random guest ID per Beacon, so owners can't link one person across Beacons.
    private val guestIds = ConcurrentHashMap<String, ByteArray>()
    private val chatLinks = ConcurrentHashMap<String, ChatLink>()
    private val replyMessages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())

    // Lines written but not yet seen back from the owner, oldest first. Each is resent on every
    // new link until its client ID comes back in a chat page; the owner ignores repeats.
    private data class Pending(val clientId: Int, val text: String)

    private val outbox = MutableStateFlow<Map<String, List<Pending>>>(emptyMap())
    private val clientIdCounters = ConcurrentHashMap<String, AtomicInteger>()

    // Open chats run in the app scope, so they carry on when the screen closes. BeaconService
    // keeps the process alive meanwhile.
    private val chatJobs = mutableMapOf<String, Job>()
    private val _openChats = MutableStateFlow<Set<String>>(emptySet())
    override val openChats: StateFlow<Set<String>> = _openChats.asStateFlow()
    private val replyStatus = MutableStateFlow<Map<String, ChatStatus>>(emptyMap())

    private val _chatEvents = MutableSharedFlow<ChatEvent>(extraBufferCapacity = 16)
    override val chatEvents: SharedFlow<ChatEvent> = _chatEvents.asSharedFlow()

    // Whether the link to each Beacon owner is up, keyed by Beacon ID; the map mirrors it for the UI.
    private val ownerPresence = PresenceTracker(OUT_OF_RANGE_GRACE_MS)
    private val ownerAwaySince = MutableStateFlow<Map<String, Long>>(emptyMap())

    override fun openChat(beaconId: String) {
        synchronized(chatJobs) {
            if (chatJobs[beaconId]?.isActive == true) return
            setReplyStatus(beaconId, ChatStatus.Connecting)
            _openChats.update { it + beaconId }
            chatJobs[beaconId] = scope.launch {
                // Keep scanning so the Beacon's address stays fresh for reconnects.
                startScanning()
                try {
                    keepChatOpen(beaconId)
                } finally {
                    stopScanning()
                    val self = coroutineContext.job
                    // A reopen while this one was ending has already replaced it.
                    synchronized(chatJobs) {
                        if (chatJobs[beaconId] === self) {
                            chatJobs.remove(beaconId)
                            _openChats.update { it - beaconId }
                            setReplyStatus(beaconId, ChatStatus.Closed)
                            // A closed chat no longer tracks the owner, so no "out of range" later.
                            ownerPresence.forget(beaconId)
                            ownerAwaySince.update { it - beaconId }
                        }
                    }
                }
            }
        }
    }

    override fun closeChat(beaconId: String) {
        synchronized(chatJobs) { chatJobs[beaconId] }?.cancel()
    }

    override fun replyChat(beaconId: String): Flow<ReplyChat> = combine(
        replyStatus.map { it[beaconId] ?: ChatStatus.Closed },
        replyMessages.map { it[beaconId].orEmpty() },
        outbox.map { it[beaconId].orEmpty() },
        ownerAwaySince.map { it[beaconId] },
    ) { status, delivered, pending, awaySince ->
        ReplyChat(
            status = status,
            messages = delivered + pending.map { ChatMessage(0, it.text, fromMe = true, pendingId = it.clientId) },
            ownerOutOfRangeSinceMillis = awaySince,
        )
    }.distinctUntilChanged()

    private fun onOwnerConnected(beaconId: String) {
        if (ownerPresence.connected(beaconId, System.currentTimeMillis()) == PresenceTracker.Change.CameBack) {
            ownerAwaySince.update { it - beaconId }
            emitOwnerRange(beaconId, inRange = true)
        }
    }

    private fun onOwnerDisconnected(beaconId: String) {
        ownerPresence.disconnected(beaconId, System.currentTimeMillis())
        scope.launch {
            delay(OUT_OF_RANGE_GRACE_MS)
            if (ownerPresence.expire(beaconId, System.currentTimeMillis()) == PresenceTracker.Change.WentAway) {
                ownerPresence.awaySince(beaconId)?.let { since -> ownerAwaySince.update { it + (beaconId to since) } }
                emitOwnerRange(beaconId, inRange = false)
            }
        }
    }

    private fun emitOwnerRange(beaconId: String, inRange: Boolean) {
        // Only worth a notification once there's a conversation, not for a chat just peeked at.
        val talking = !replyMessages.value[beaconId].isNullOrEmpty() || !outbox.value[beaconId].isNullOrEmpty()
        if (talking) _chatEvents.tryEmit(ChatEvent.OwnerRange(beaconId, inRange))
    }

    /**
     * Reconnects while the Beacon is in range; returns once it has been gone for a while. With
     * messages still waiting to be delivered it keeps trying for much longer.
     */
    private suspend fun keepChatOpen(beaconId: String) {
        var outOfRangeSince: Long? = null
        while (true) {
            val device = seen.value[beaconId]?.takeIf { !it.hidden }?.device
            if (device == null) {
                setReplyStatus(beaconId, ChatStatus.OutOfRange)
                val since = outOfRangeSince ?: System.currentTimeMillis().also { outOfRangeSince = it }
                val giveUpAfter = if (outbox.value[beaconId].isNullOrEmpty()) CHAT_GIVE_UP_AFTER_MS else CHAT_PENDING_GIVE_UP_AFTER_MS
                if (System.currentTimeMillis() - since > giveUpAfter) return
            } else {
                outOfRangeSince = null
                setReplyStatus(beaconId, ChatStatus.Connecting)
                try {
                    runChat(beaconId, device) { setReplyStatus(beaconId, ChatStatus.Connected) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Chat with $beaconId dropped", e)
                }
            }
            delay(RECONNECT_AFTER_MS)
        }
    }

    private fun setReplyStatus(beaconId: String, status: ChatStatus) {
        replyStatus.update { it + (beaconId to status) }
    }

    /** Holds a connection open, syncing on each notification until the link drops. */
    private suspend fun runChat(beaconId: String, device: BluetoothDevice, onConnected: () -> Unit) {
        val guestId = guestIds.getOrPut(beaconId) { Random.nextBytes(BeaconProtocol.GUEST_ID_BYTES) }
        val wake = Channel<Unit>(Channel.CONFLATED)
        GattSession.use(context, device) {
            gattClientMutex.withLock {
                connect()
                requestMtu(BeaconProtocol.PREFERRED_MTU)
                discoverServices()
            }
            enableNotifications(BeaconProtocol.CHAT_UUID) { wake.trySend(Unit) }
            val link = ChatLink(this, guestId, wake)
            chatLinks[beaconId] = link
            // Client IDs already written on this link; a new link resends whatever is still pending.
            val sentOnLink = mutableSetOf<Int>()
            onOwnerConnected(beaconId)
            try {
                onConnected()
                while (true) {
                    flushOutbox(beaconId, link, sentOnLink)
                    syncChat(beaconId, link)
                    // Notifications can be dropped, so also poll now and then.
                    withTimeoutOrNull(CHAT_POLL_MS) { wake.receive() }
                    if (disconnected.isCompleted) throw IOException("Disconnected")
                }
            } finally {
                chatLinks.remove(beaconId, link)
                onOwnerDisconnected(beaconId)
            }
        }
    }

    private suspend fun flushOutbox(beaconId: String, link: ChatLink, sentOnLink: MutableSet<Int>) {
        for (pending in outbox.value[beaconId].orEmpty()) {
            if (pending.clientId in sentOnLink) continue
            link.session.write(
                BeaconProtocol.CHAT_UUID,
                BeaconProtocol.encodeChatWrite(link.guestId, lastSeq(beaconId), pending.clientId, pending.text),
            )
            sentOnLink += pending.clientId
        }
    }

    private suspend fun syncChat(beaconId: String, link: ChatLink) {
        repeat(MAX_PAGES_PER_SYNC) {
            link.session.write(BeaconProtocol.CHAT_UUID, BeaconProtocol.encodeChatWrite(link.guestId, lastSeq(beaconId)))
            val page = BeaconProtocol.decodeChatPage(link.session.read(BeaconProtocol.CHAT_UUID))
                ?: throw IOException("Malformed chat page")
            mergeReplies(beaconId, page.entries)
            if (!page.more) return
        }
    }

    override fun sendReply(beaconId: String, text: String) {
        val line = text.trim()
        require(line.isNotEmpty() && line.length <= ChatMessage.MAX_TEXT_LENGTH)
        val counter = clientIdCounters.getOrPut(beaconId) { AtomicInteger() }
        val clientId = (counter.getAndIncrement() % BeaconProtocol.MAX_CLIENT_ID) + 1
        outbox.update { it + (beaconId to it[beaconId].orEmpty() + Pending(clientId, line)) }
        // Sends right away if connected; otherwise the open chat delivers it when back in range.
        openChat(beaconId)
        chatLinks[beaconId]?.wake?.trySend(Unit)
    }

    override fun deletePending(beaconId: String, pendingId: Int) {
        outbox.update { all -> all + (beaconId to all[beaconId].orEmpty().filterNot { it.clientId == pendingId }) }
    }

    private fun lastSeq(beaconId: String): Int = replyMessages.value[beaconId]?.lastOrNull()?.seq ?: 0

    private fun mergeReplies(beaconId: String, entries: List<BeaconProtocol.ChatEntry>) {
        if (entries.isEmpty()) return
        val known = replyMessages.value[beaconId].orEmpty().map { it.seq }.toSet()
        entries
            .filter { it.fromOwner && it.seq !in known }
            .forEach { _chatEvents.tryEmit(ChatEvent.FromOwner(beaconId, it.text)) }
        replyMessages.update { all ->
            val merged = (all[beaconId].orEmpty() + entries.map { ChatMessage(it.seq, it.text, fromMe = !it.fromOwner) })
                .associateBy { it.seq }
                .values
                .sortedBy { it.seq }
            all + (beaconId to merged)
        }
        // A line coming back with our client ID has reached the owner.
        val delivered = entries.filter { !it.fromOwner && it.clientId != 0 }.map { it.clientId }.toSet()
        if (delivered.isNotEmpty()) {
            outbox.update { all -> all + (beaconId to all[beaconId].orEmpty().filterNot { it.clientId in delivered }) }
        }
    }

    private companion object {
        const val PRUNE_INTERVAL_MS = 5_000L
        const val OUT_OF_RANGE_AFTER_MS = 30_000L
        const val RETRY_AFTER_MS = 10_000L
        const val RSSI_SMOOTHING = 0.3
        const val RECONNECT_AFTER_MS = 3_000L
        const val CHAT_POLL_MS = 5_000L
        const val CHAT_GIVE_UP_AFTER_MS = 2 * 60_000L
        const val CHAT_PENDING_GIVE_UP_AFTER_MS = 30 * 60_000L

        // How long a chat link must stay down before the other person counts as out of range.
        const val OUT_OF_RANGE_GRACE_MS = 20_000L
        const val MAX_PAGES_PER_SYNC = 10
        val CHAT_CHANGED = byteArrayOf(1)
    }
}
