package com.example.elsewhere.data.ble

import android.bluetooth.le.AdvertiseSettings
import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.Closeness
import java.io.ByteArrayOutputStream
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

    /**
     * Private chats (read, write, notify). A replier writes [guest ID][after seq][client ID][text]
     * to tie the connection to their chat and optionally send a line; empty text only moves the
     * cursor. A read then returns [more flag] followed by that chat's entries after the cursor,
     * oldest first, each [seq][from owner][client ID][length][text]. The owner notifies a single
     * byte when a chat changes and the replier reads again. The guest ID is random per Beacon and
     * never broadcast, so it doubles as the key to the chat.
     *
     * The client ID is the replier's own number for a line (0 for the owner's lines). The owner
     * stores a line once per client ID, so a replier can safely resend after a dropped link, and
     * seeing its client ID come back is how the replier knows the line was delivered.
     */
    val CHAT_UUID: UUID = UUID.fromString("5e1f0b6a-3c2d-4e8f-9a71-0c4be5e1e0a5")

    /** Standard Client Characteristic Configuration descriptor, for turning notifications on. */
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val ID_BYTES = 6
    const val GUEST_ID_BYTES = 8
    const val MAX_PART_BYTES = 512
    const val PREFERRED_MTU = 517

    /** Client IDs run 1..65535; 0 means "no line" (a cursor-only write, or an owner's line). */
    const val MAX_CLIENT_ID = 0xffff

    private const val CHAT_WRITE_HEADER = GUEST_ID_BYTES + 4
    private const val ENTRY_HEADER = 7

    data class ChatWrite(val guestId: String, val afterSeq: Int, val clientId: Int, val text: String)

    data class ChatEntry(val seq: Int, val fromOwner: Boolean, val text: String, val clientId: Int = 0)

    data class ChatPage(val entries: List<ChatEntry>, val more: Boolean)

    fun encodeChatWrite(guestId: ByteArray, afterSeq: Int, clientId: Int = 0, text: String = ""): ByteArray {
        require(guestId.size == GUEST_ID_BYTES)
        require(clientId in 0..MAX_CLIENT_ID)
        return guestId + afterSeq.toU16() + clientId.toU16() + text.encodeToByteArray()
    }

    fun decodeChatWrite(data: ByteArray): ChatWrite? {
        if (data.size < CHAT_WRITE_HEADER) return null
        return ChatWrite(
            guestId = data.copyOfRange(0, GUEST_ID_BYTES).toHex(),
            afterSeq = data.readU16(GUEST_ID_BYTES),
            clientId = data.readU16(GUEST_ID_BYTES + 2),
            text = data.copyOfRange(CHAT_WRITE_HEADER, data.size).decodeToString(),
        )
    }

    /** Entries after [afterSeq], oldest first, as many as fit in one characteristic value. */
    fun encodeChatPage(entries: List<ChatEntry>, afterSeq: Int): ByteArray {
        val pending = entries.filter { it.seq > afterSeq }.sortedBy { it.seq }
        val out = ByteArrayOutputStream()
        var size = 1
        var written = 0
        for (entry in pending) {
            val text = entry.text.encodeToByteArray()
            if (size + ENTRY_HEADER + text.size > MAX_PART_BYTES) break
            out.write(entry.seq.toU16())
            out.write(if (entry.fromOwner) 1 else 0)
            out.write(entry.clientId.toU16())
            out.write(text.size.toU16())
            out.write(text)
            size += ENTRY_HEADER + text.size
            written++
        }
        val more: Byte = if (written < pending.size) 1 else 0
        return byteArrayOf(more) + out.toByteArray()
    }

    fun decodeChatPage(data: ByteArray): ChatPage? {
        if (data.isEmpty()) return null
        val entries = mutableListOf<ChatEntry>()
        var i = 1
        while (i < data.size) {
            if (i + ENTRY_HEADER > data.size) return null
            val seq = data.readU16(i)
            val fromOwner = data[i + 2].toInt() == 1
            val clientId = data.readU16(i + 3)
            val length = data.readU16(i + 5)
            val start = i + ENTRY_HEADER
            if (start + length > data.size) return null
            entries += ChatEntry(seq, fromOwner, data.copyOfRange(start, start + length).decodeToString(), clientId)
            i = start + length
        }
        return ChatPage(entries, more = data[0].toInt() == 1)
    }

    private fun Int.toU16(): ByteArray = byteArrayOf((this shr 8).toByte(), this.toByte())

    private fun ByteArray.readU16(at: Int): Int = ((this[at].toInt() and 0xff) shl 8) or (this[at + 1].toInt() and 0xff)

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
