package com.example.elsewhere.data.ble

import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconRange
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeaconProtocolTest {

    @Test
    fun `advert round-trips id, category and range`() {
        val id = byteArrayOf(1, 2, 3, 4, 5, -1)
        val data = BeaconProtocol.encodeAdvert(id, BeaconCategory.LostFound, BeaconRange.Venue)

        val advert = BeaconProtocol.decodeAdvert(data)!!

        assertEquals("0102030405ff", advert.id)
        assertEquals(BeaconCategory.LostFound, advert.category)
        assertEquals(BeaconRange.Venue, advert.range)
    }

    @Test
    fun `advert fits the 31-byte legacy packet`() {
        val data = BeaconProtocol.encodeAdvert(ByteArray(BeaconProtocol.ID_BYTES), BeaconCategory.Info, BeaconRange.Room)
        // Flags (3) + service data header (2) + 128-bit UUID (16) + payload.
        assertTrue(3 + 2 + 16 + data.size <= 31)
    }

    @Test
    fun `malformed adverts are ignored`() {
        assertNull(BeaconProtocol.decodeAdvert(ByteArray(3)))
        assertNull(BeaconProtocol.decodeAdvert(ByteArray(BeaconProtocol.ID_BYTES) + byteArrayOf(99, 0)))
    }

    @Test
    fun `short message fits in part A`() {
        val (a, b) = BeaconProtocol.splitMessage("Free chai")
        assertFalse(BeaconProtocol.needsPartB(a))
        assertEquals(0, b.size)
        assertEquals("Free chai", BeaconProtocol.joinMessage(a, b))
    }

    @Test
    fun `longest multi-byte message splits and rejoins intact`() {
        // 280 Devanagari characters are 840 bytes of UTF-8, over one 512-byte characteristic.
        val text = "क".repeat(BeaconDraft.MAX_TEXT_LENGTH)
        val (a, b) = BeaconProtocol.splitMessage(text)

        assertEquals(BeaconProtocol.MAX_PART_BYTES, a.size)
        assertTrue(BeaconProtocol.needsPartB(a))
        assertEquals(text, BeaconProtocol.joinMessage(a, b))
        assertArrayEquals(text.encodeToByteArray(), a + b)
    }
}
