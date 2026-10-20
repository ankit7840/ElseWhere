package com.example.elsewhere.data.ble

import com.example.elsewhere.data.ble.BeaconProtocol.ChatEntry
import com.example.elsewhere.domain.model.BeaconChat
import com.example.elsewhere.domain.model.ChatMessage

/**
 * The owner's private chats on one live Beacon, one per guest ID. Synchronized because GATT
 * server callbacks arrive on Binder threads while the UI replies from coroutines.
 */
internal class HostChats {

    private class Thread(val label: String) {
        val entries = mutableListOf<ChatEntry>()
        var readUpTo = 0
        var lastActivity = 0L
    }

    private val threads = mutableMapOf<String, Thread>()
    private val blocked = mutableSetOf<String>()
    private var guestCount = 0
    private var activity = 0L

    /**
     * A replier's line. Returns false if it was dropped (blocked, empty, too long, or a resend of
     * a [clientId] already stored).
     */
    @Synchronized
    fun receive(guestId: String, text: String, clientId: Int = 0): Boolean {
        val line = text.trim()
        if (guestId in blocked || line.isEmpty() || line.length > ChatMessage.MAX_TEXT_LENGTH) return false
        val existing = threads[guestId]
        if (clientId != 0 && existing?.entries?.any { !it.fromOwner && it.clientId == clientId } == true) return false
        val thread = existing ?: Thread("Guest ${++guestCount}").also { threads[guestId] = it }
        thread.add(fromOwner = false, line, clientId)
        return true
    }

    /** The owner's line. Returns false if there is no chat with [guestId]. */
    @Synchronized
    fun reply(guestId: String, text: String): Boolean {
        val line = text.trim()
        val thread = threads[guestId] ?: return false
        if (line.isEmpty() || line.length > ChatMessage.MAX_TEXT_LENGTH) return false
        thread.add(fromOwner = true, line)
        thread.readUpTo = thread.entries.last().seq
        return true
    }

    @Synchronized
    fun entries(guestId: String): List<ChatEntry> = threads[guestId]?.entries?.toList().orEmpty()

    @Synchronized
    fun markRead(guestId: String) {
        val thread = threads[guestId] ?: return
        thread.readUpTo = thread.entries.lastOrNull()?.seq ?: 0
    }

    @Synchronized
    fun block(guestId: String) {
        blocked += guestId
        threads.remove(guestId)
    }

    @Synchronized
    fun snapshot(): List<BeaconChat> = threads.entries
        .sortedByDescending { it.value.lastActivity }
        .map { (guestId, thread) ->
            BeaconChat(
                guestId = guestId,
                label = thread.label,
                messages = thread.entries.map { ChatMessage(it.seq, it.text, fromMe = it.fromOwner) },
                unread = thread.entries.count { !it.fromOwner && it.seq > thread.readUpTo },
            )
        }

    private fun Thread.add(fromOwner: Boolean, text: String, clientId: Int = 0) {
        entries += ChatEntry(seq = entries.size + 1, fromOwner = fromOwner, text = text, clientId = clientId)
        lastActivity = ++activity
    }
}
