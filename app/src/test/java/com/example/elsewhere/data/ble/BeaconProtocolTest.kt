package com.example.elsewhere.data.ble

import com.example.elsewhere.domain.model.BeaconCategory
import com.example.elsewhere.domain.model.BeaconDraft
import com.example.elsewhere.domain.model.BeaconRange
import com.example.elsewhere.domain.model.ChatMessage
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

    @Test
    fun `chat write round-trips guest id, cursor, client id and text`() {
        val guest = byteArrayOf(1, 2, 3, 4, 5, 6, 7, -1)
        val write = BeaconProtocol.decodeChatWrite(
            BeaconProtocol.encodeChatWrite(guest, afterSeq = 300, clientId = BeaconProtocol.MAX_CLIENT_ID, text = "कहाँ हो?"),
        )!!

        assertEquals("01020304050607ff", write.guestId)
        assertEquals(300, write.afterSeq)
        assertEquals(BeaconProtocol.MAX_CLIENT_ID, write.clientId)
        assertEquals("कहाँ हो?", write.text)
        assertNull(BeaconProtocol.decodeChatWrite(ByteArray(4)))
    }

    @Test
    fun `chat page holds only entries after the cursor, oldest first`() {
        val entries = listOf(
            BeaconProtocol.ChatEntry(2, fromOwner = true, text = "Stall 4"),
            BeaconProtocol.ChatEntry(1, fromOwner = false, text = "Where?", clientId = 1),
            BeaconProtocol.ChatEntry(3, fromOwner = false, text = "Thanks", clientId = 2),
        )
        val page = BeaconProtocol.decodeChatPage(BeaconProtocol.encodeChatPage(entries, afterSeq = 1))!!

        assertEquals(listOf(2, 3), page.entries.map { it.seq })
        assertTrue(page.entries[0].fromOwner)
        assertEquals("Stall 4", page.entries[0].text)
        // The client ID comes back so the replier can mark its line delivered.
        assertEquals(listOf(0, 2), page.entries.map { it.clientId })
        assertFalse(page.more)
    }

    @Test
    fun `long chats are paged within one characteristic value`() {
        // Longest replies in Devanagari: 450 bytes each, so only one fits per page.
        val text = "क".repeat(ChatMessage.MAX_TEXT_LENGTH)
        val entries = (1..3).map { BeaconProtocol.ChatEntry(it, fromOwner = false, text = text) }

        val first = BeaconProtocol.encodeChatPage(entries, afterSeq = 0)
        val page = BeaconProtocol.decodeChatPage(first)!!

        assertTrue(first.size <= BeaconProtocol.MAX_PART_BYTES)
        assertEquals(listOf(1), page.entries.map { it.seq })
        assertTrue(page.more)
        assertEquals(text, page.entries[0].text)
    }

    @Test
    fun `longest reply fits one write after a 517 MTU`() {
        val write = BeaconProtocol.encodeChatWrite(
            ByteArray(BeaconProtocol.GUEST_ID_BYTES),
            afterSeq = 0,
            clientId = 1,
            text = "क".repeat(ChatMessage.MAX_TEXT_LENGTH),
        )
        assertTrue(write.size <= BeaconProtocol.PREFERRED_MTU - 3)
    }

    @Test
    fun `truncated chat pages are rejected`() {
        val page = BeaconProtocol.encodeChatPage(listOf(BeaconProtocol.ChatEntry(1, false, "Hello")), 0)
        assertNull(BeaconProtocol.decodeChatPage(page.copyOfRange(0, page.size - 2)))
        assertNull(BeaconProtocol.decodeChatPage(ByteArray(0)))
    }
}
