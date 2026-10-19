package com.example.elsewhere.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.util.Log
import com.example.elsewhere.data.BeaconRepository
import com.example.elsewhere.data.ble.BeaconProtocol.toHex
import com.example.elsewhere.di.ApplicationScope
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconException
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.LiveBeacon
import com.example.elsewhere.domain.model.NearbyBeacon
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import java.util.Collections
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

    // Android allows few GATT client connections at once; fetches and waves take turns.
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
        liveAdvertId = null
        _liveBeacon.value = null
    }

    private suspend fun openGattServer(message: Pair<ByteArray, ByteArray>) {
        val (partA, partB) = message
        val serviceAdded = CompletableDeferred<Boolean>()
        val callback = object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, service: BluetoothGattService) {
                serviceAdded.complete(status == BluetoothGatt.GATT_SUCCESS)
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
                    else -> null
                }
                if (value == null || offset > value.size) {
                    server.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
                    return
                }
                // A first read of part A means this phone has received the message.
                if (characteristic.uuid == BeaconProtocol.MESSAGE_PART_A_UUID && offset == 0) {
                    viewers.add(device.address)
                    publishCounts()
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
                if (characteristic.uuid == BeaconProtocol.WAVE_UUID && value != null && value.isNotEmpty()) {
                    if (value[0].toInt() == 1) wavers.add(device.address) else wavers.remove(device.address)
                    publishCounts()
                }
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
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
        }
        server.addService(service)
        val added = runCatching { withTimeout(5_000) { serviceAdded.await() } }.getOrDefault(false)
        if (!added) throw BeaconException("Couldn't start Bluetooth. Try turning it off and on.")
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

    private fun publishCounts() {
        _liveBeacon.update { it?.copy(views = viewers.size, waves = wavers.size) }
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

    private var scanCallback: ScanCallback? = null
    private var pruneJob: Job? = null

    override fun startScanning() {
        if (scanCallback != null) return
        val scanner = bluetoothManager?.adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = onAdvert(result)

            override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::onAdvert)

            override fun onScanFailed(errorCode: Int) {
                Log.w(TAG, "Scan failed: $errorCode")
                scanCallback = null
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

    override fun stopScanning() {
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

    private companion object {
        const val PRUNE_INTERVAL_MS = 5_000L
        const val OUT_OF_RANGE_AFTER_MS = 30_000L
        const val RETRY_AFTER_MS = 10_000L
        const val RSSI_SMOOTHING = 0.3
    }
}
