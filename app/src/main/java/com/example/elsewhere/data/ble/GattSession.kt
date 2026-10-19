package com.example.elsewhere.data.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.io.IOException
import java.util.UUID

/**
 * One short-lived GATT client connection to a Beacon sender. Each call waits for its callback,
 * so operations run one at a time as Android requires. Callers must hold Bluetooth permissions.
 */
@SuppressLint("MissingPermission")
internal class GattSession private constructor(
    private val context: Context,
    private val device: BluetoothDevice,
) : BluetoothGattCallback() {

    private var gatt: BluetoothGatt? = null

    @Volatile
    private var pending: CompletableDeferred<Any>? = null

    suspend fun connect() {
        await<Unit> {
            gatt = device.connectGatt(context, false, this, BluetoothDevice.TRANSPORT_LE)
            gatt != null
        }
    }

    suspend fun requestMtu(mtu: Int): Int = await { requireGatt().requestMtu(mtu) }

    suspend fun discoverServices() {
        await<Unit> { requireGatt().discoverServices() }
    }

    suspend fun read(uuid: UUID): ByteArray {
        val characteristic = characteristic(uuid)
        return await { requireGatt().readCharacteristic(characteristic) }
    }

    @Suppress("DEPRECATION")
    suspend fun write(uuid: UUID, value: ByteArray) {
        val characteristic = characteristic(uuid)
        val writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        await<Unit> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requireGatt().writeCharacteristic(characteristic, value, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                characteristic.writeType = writeType
                characteristic.value = value
                requireGatt().writeCharacteristic(characteristic)
            }
        }
    }

    private fun close() {
        gatt?.disconnect()
        gatt?.close()
        gatt = null
    }

    private fun requireGatt(): BluetoothGatt = gatt ?: throw IOException("Not connected")

    private fun characteristic(uuid: UUID): BluetoothGattCharacteristic =
        gatt?.getService(BeaconProtocol.SERVICE_UUID)?.getCharacteristic(uuid)
            ?: throw IOException("Beacon service not found on device")

    private suspend fun <T> await(start: () -> Boolean): T {
        val deferred = CompletableDeferred<Any>()
        pending = deferred
        if (!start()) {
            pending = null
            throw IOException("GATT operation could not start")
        }
        @Suppress("UNCHECKED_CAST")
        return withTimeout(OPERATION_TIMEOUT_MS) { deferred.await() } as T
    }

    private fun complete(value: Any) {
        pending?.complete(value)
    }

    private fun fail(message: String) {
        pending?.completeExceptionally(IOException(message))
    }

    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
        if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
            complete(Unit)
        } else {
            fail("Connection lost (status $status)")
        }
    }

    override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) = complete(mtu)

    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
        if (status == BluetoothGatt.GATT_SUCCESS) complete(Unit) else fail("Service discovery failed ($status)")
    }

    // Android 13+ calls the overload with the value; older versions call this one.
    @Deprecated("Used on Android 12 and lower")
    @Suppress("DEPRECATION")
    override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onRead(status, characteristic.value ?: ByteArray(0))
        }
    }

    override fun onCharacteristicRead(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        status: Int,
    ) = onRead(status, value)

    private fun onRead(status: Int, value: ByteArray) {
        if (status == BluetoothGatt.GATT_SUCCESS) complete(value) else fail("Read failed ($status)")
    }

    override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
        if (status == BluetoothGatt.GATT_SUCCESS) complete(Unit) else fail("Write failed ($status)")
    }

    companion object {
        private const val OPERATION_TIMEOUT_MS = 10_000L

        suspend fun <T> use(context: Context, device: BluetoothDevice, block: suspend GattSession.() -> T): T {
            val session = GattSession(context, device)
            try {
                return session.block()
            } finally {
                session.close()
            }
        }
    }
}
