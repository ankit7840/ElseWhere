package com.example.elsewhere.data.ble

import com.example.elsewhere.domain.model.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HostChatsTest {

    @Test
    fun `each guest gets their own labelled chat`() {
        val chats = HostChats()
        chats.receive("a", "Where?")
        chats.receive("b", "Still on?")
        chats.receive("a", "Hello?")

        val snapshot = chats.snapshot()
        // Most recent activity first.
        assertEquals(listOf("a", "b"), snapshot.map { it.guestId })
        assertEquals("Guest 1", snapshot[0].label)
        assertEquals("Guest 2", snapshot[1].label)
        assertEquals(listOf("Where?", "Hello?"), snapshot[0].messages.map { it.text })
        assertEquals(2, snapshot[0].unread)
    }

    @Test
    fun `owner replies go only to that guest and clear unread`() {
        val chats = HostChats()
        chats.receive("a", "Where?")
        chats.receive("b", "Hi")

        assertTrue(chats.reply("a", "Stall 4"))

        assertEquals(listOf(false, true), chats.entries("a").map { it.fromOwner })
        assertEquals(1, chats.entries("b").size)
        assertEquals(0, chats.snapshot().first { it.guestId == "a" }.unread)
        // The owner can't start a chat; only answer one.
        assertFalse(chats.reply("nobody", "Hi"))
    }

    @Test
    fun `blocked guests are removed and ignored`() {
        val chats = HostChats()
        chats.receive("a", "Spam")
        chats.block("a")

        assertFalse(chats.receive("a", "More spam"))
        assertTrue(chats.snapshot().isEmpty())
        assertTrue(chats.entries("a").isEmpty())
    }

    @Test
    fun `a resent line is stored once`() {
        val chats = HostChats()
        assertTrue(chats.receive("a", "Where?", clientId = 7))
        // The link dropped before the replier saw it delivered, so it sends again.
        assertFalse(chats.receive("a", "Where?", clientId = 7))
        assertTrue(chats.receive("a", "Hello?", clientId = 8))
        // Client IDs are per replier.
        assertTrue(chats.receive("b", "Hi", clientId = 7))

        assertEquals(listOf(7, 8), chats.entries("a").map { it.clientId })
        assertEquals(1, chats.entries("b").size)
    }

    @Test
    fun `empty and oversized lines are dropped`() {
        val chats = HostChats()
        assertFalse(chats.receive("a", "   "))
        assertFalse(chats.receive("a", "x".repeat(ChatMessage.MAX_TEXT_LENGTH + 1)))
        assertTrue(chats.snapshot().isEmpty())
    }
}
