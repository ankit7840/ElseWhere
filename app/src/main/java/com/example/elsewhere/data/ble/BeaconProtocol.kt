package com.example.elsewhere.data.ble

import android.bluetooth.le.AdvertiseSettings
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.Closeness
import java.util.UUID

/**
 * Over-the-air format for Beacons.
 *
 * The advertisement carries only service data under [SERVICE_UUID]: a 6-byte Beacon ID, the
 * category and the range (8 bytes, keeping the packet under the 31-byte legacy limit).
 * The message itself is read over a short GATT connection. A characteristic value can be at
 * most 512 bytes and 280 characters can take up to 840 bytes of UTF-8, so the message is split
 * across two characteristics.
 */
object BeaconProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("5e1f0b6a-3c2d-4e8f-9a71-0c4be5e1e0a1")
    val MESSAGE_PART_A_UUID: UUID = UUID.fromString("5e1f0b6a-3c2d-4e8f-9a71-0c4be5e1e0a2")
    val MESSAGE_PART_B_UUID: UUID = UUID.fromString("5e1f0b6a-3c2d-4e8f-9a71-0c4be5e1e0a3")

    /** Receivers write 1 to wave and 0 to take a wave back. */
    val WAVE_UUID: UUID = UUID.fromString("5e1f0b6a-3c2d-4e8f-9a71-0c4be5e1e0a4")

    const val ID_BYTES = 6
    const val MAX_PART_BYTES = 512
    const val PREFERRED_MTU = 517

    data class Advert(val id: String, val category: BeaconCategory, val range: BeaconRange)

    fun encodeAdvert(id: ByteArray, category: BeaconCategory, range: BeaconRange): ByteArray {
        require(id.size == ID_BYTES)
        return id + byteArrayOf(category.ordinal.toByte(), range.ordinal.toByte())
    }

    fun decodeAdvert(data: ByteArray): Advert? {
        if (data.size != ID_BYTES + 2) return null
        val category = BeaconCategory.entries.getOrNull(data[ID_BYTES].toInt()) ?: return null
        val range = BeaconRange.entries.getOrNull(data[ID_BYTES + 1].toInt()) ?: return null
        return Advert(data.copyOfRange(0, ID_BYTES).toHex(), category, range)
    }

    fun splitMessage(text: String): Pair<ByteArray, ByteArray> {
        val bytes = text.encodeToByteArray()
        require(bytes.size <= 2 * MAX_PART_BYTES) { "Message too long for a Beacon" }
        val split = minOf(bytes.size, MAX_PART_BYTES)
        return bytes.copyOfRange(0, split) to bytes.copyOfRange(split, bytes.size)
    }

    /** Part B is only read when part A came back full. */
    fun needsPartB(partA: ByteArray): Boolean = partA.size >= MAX_PART_BYTES

    fun joinMessage(partA: ByteArray, partB: ByteArray): String = (partA + partB).decodeToString()

    fun txPower(range: BeaconRange): Int = when (range) {
        BeaconRange.Room -> AdvertiseSettings.ADVERTISE_TX_POWER_LOW
        BeaconRange.Venue -> AdvertiseSettings.ADVERTISE_TX_POWER_HIGH
    }

    // Starting guesses. Calibrate with real phones in a hall: note the RSSI shown on Nearby
    // cards (debug builds) at ~15 m and ~40 m and put those values here.
    fun rssiCutoff(range: BeaconRange): Int = when (range) {
        BeaconRange.Room -> -80
        BeaconRange.Venue -> -95
    }

    fun closeness(rssi: Int): Closeness = when {
        rssi >= -60 -> Closeness.VeryClose
        rssi >= -75 -> Closeness.Nearby
        else -> Closeness.InThisArea
    }

    fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
